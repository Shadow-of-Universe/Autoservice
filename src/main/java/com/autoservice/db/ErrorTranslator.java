package com.autoservice.db;

import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

import java.net.ConnectException;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Переводчик ошибок базы данных, сетевых сбоев и пользовательской валидации
 * в понятные русскоязычные бизнес-сообщения без технических терминов.
 */
public final class ErrorTranslator {

    /**
     * Исключение с уже сформированным понятным бизнес-сообщением для пользователя.
     */
    public static class TranslatedException extends RuntimeException {
        public TranslatedException(String message) {
            super(message);
        }

        public TranslatedException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * Исключение проверки корректности пользовательского ввода.
     */
    public static final class ValidationException extends TranslatedException {
        public ValidationException(String message) {
            super(message);
        }
    }

    private static final String SPECIAL_PASSWORD_CHARS = "!@#$%^&*()-_+=";
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{2,31}$");
    private static final Pattern PART_INSUFFICIENT_PATTERN = Pattern.compile(
            "Запчасти\\s+\"([^\"]+)\"\\s+недостаточно\\.\\s*На складе:\\s*(\\d+),\\s*требуется:\\s*(\\d+)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PART_UPDATE_INSUFFICIENT_PATTERN = Pattern.compile(
            "Недостаточно запчасти\\s+\"([^\"]+)\"[^\\d]*(\\d+)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Set<String> NUMERIC_CHECK_CONSTRAINTS = Set.of(
            "services_base_price_check",
            "spare_parts_unit_cost_check",
            "spare_parts_stock_qty_check",
            "service_orders_total_cost_check",
            "order_services_quantity_check",
            "order_services_unit_price_check",
            "order_spare_parts_quantity_check",
            "order_spare_parts_unit_price_check"
    );

    private static final List<String> BANNED_SUBSTRINGS = List.of(
            "транзакц", "savepoint", "view", "представлен", "триггер",
            "процедур", "crud", "таблиц", "sp_", "v_", "лр",
            "psqlexception", "sqlstate", "public.", "audit.", "app_security.",
            "as_admin", "as_operator", "as_reader", "as_auth",
            "bcrypt", "pgcrypto", "pg_dump", "pg_restore"
    );

    private static final Pattern BANNED_SQL_WORD_PATTERN = Pattern.compile(
            "\\b(SELECT|INSERT|UPDATE|DELETE|CALL|BEGIN|COMMIT|ROLLBACK)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final String GENERIC_FALLBACK =
            "Не удалось выполнить операцию. Проверьте введённые данные и повторите попытку.";
    private static final String CONNECTION_FALLBACK =
            "Не удалось подключиться к серверу базы данных. Проверьте, запущена ли служба, и повторите попытку.";

    private ErrorTranslator() {
    }

    /**
     * Переводит любое исключение в безопасное русскоязычное сообщение для отображения в интерфейсе.
     */
    public static String translate(Throwable error) {
        if (error == null) {
            return GENERIC_FALLBACK;
        }
        if (error instanceof TranslatedException translated) {
            return sanitizeOrFallback(translated.getMessage(), GENERIC_FALLBACK);
        }

        if (isNetworkCause(error)) {
            return CONNECTION_FALLBACK;
        }

        SQLException sqlEx = findSqlException(error);
        if (sqlEx != null) {
            String message = translateSqlException(sqlEx);
            return sanitizeOrFallback(message, GENERIC_FALLBACK);
        }

        return GENERIC_FALLBACK;
    }

    private static String translateSqlException(SQLException ex) {
        String state = ex.getSQLState();
        if (state == null || state.isBlank()) {
            return isNetworkCause(ex) ? CONNECTION_FALLBACK : GENERIC_FALLBACK;
        }

        String serverMsgText = extractServerMessageText(ex);
        String constraint = extractConstraintName(ex);

        if (state.startsWith("08") || "57P01".equals(state) || "57P03".equals(state)) {
            return CONNECTION_FALLBACK;
        }

        return switch (state) {
            case "42501" -> translateInsufficientPrivilege(serverMsgText);
            case "23505" -> translateUniqueViolation(constraint);
            case "23503" -> "Операция невозможна: запись связана с другими данными или связанная запись не найдена.";
            case "23514" -> translateCheckViolation(constraint);
            case "23502" -> "Заполните все обязательные поля.";
            case "22001" -> "Введённое значение слишком длинное. Сократите текст и повторите сохранение.";
            case "22003" -> "Числовое значение выходит за допустимые пределы.";
            case "22007", "22008" -> "Проверьте правильность формата даты или времени.";
            case "22P02" -> "Проверьте корректность введённых числовых значений и дат.";
            case "22023" -> translateInvalidParameter(serverMsgText);
            case "28000", "28P01" -> translateAuthFailure(serverMsgText);
            case "P0001" -> translateBusinessRule(serverMsgText);
            case "P0002" -> "Запись не найдена. Обновите список и повторите попытку.";
            case "53300" -> "Превышено число одновременных подключений к серверу. Повторите попытку позже.";
            default -> GENERIC_FALLBACK;
        };
    }

    private static String translateInsufficientPrivilege(String serverMsgText) {
        if (serverMsgText != null && serverMsgText.toLowerCase(Locale.ROOT).contains("собственный пароль")) {
            return "Можно менять только собственный пароль.";
        }
        return "Недостаточно прав для выполнения этого действия.";
    }

    private static String translateUniqueViolation(String constraint) {
        if (constraint == null) {
            return "Запись с такими данными уже существует.";
        }
        return switch (constraint.toLowerCase(Locale.ROOT)) {
            case "cars_car_number_key" -> "Автомобиль с таким госномером уже зарегистрирован.";
            case "cars_ledger_no_key" -> "Автомобиль с таким номером учётной книжки уже существует.";
            case "discount_cards_card_no_key" -> "Дисконтная карта с таким номером уже выдана.";
            case "discount_cards_client_id_key" -> "У выбранного клиента уже есть дисконтная карта.";
            case "services_service_name_key" -> "Услуга с таким названием уже есть в справочнике.";
            case "spare_parts_spare_part_name_key" -> "Запчасть с таким наименованием уже есть на складе.";
            case "service_orders_account_no_key" -> "Заказ с таким номером счёта уже существует.";
            case "order_services_order_id_service_id_key" -> "Эта услуга уже добавлена в заказ.";
            case "order_spare_parts_order_id_spare_part_id_key" -> "Эта запчасть уже добавлена в заказ.";
            case "users_username_key" -> "Пользователь с таким логином уже существует.";
            default -> "Запись с такими данными уже существует.";
        };
    }

    private static String translateCheckViolation(String constraint) {
        if (constraint == null) {
            return "Введённые значения не соответствуют допустимым ограничениям.";
        }
        String normalized = constraint.toLowerCase(Locale.ROOT);
        if ("cars_manufacture_year_check".equals(normalized)) {
            return "Укажите корректный год выпуска автомобиля (от 1900 до текущего года).";
        }
        if ("discount_cards_discount_pct_check".equals(normalized)) {
            return "Размер скидки должен быть от 0 до 100%.";
        }
        if (NUMERIC_CHECK_CONSTRAINTS.contains(normalized)) {
            return "Проверьте числовые значения: цена и остаток не могут быть отрицательными, количество должно быть больше нуля.";
        }
        if ("users_profile_check".equals(normalized)) {
            return "Указан недопустимый профиль пользователя.";
        }
        return "Введённые значения не соответствуют допустимым ограничениям.";
    }

    private static String translateInvalidParameter(String msg) {
        if (msg == null || msg.isBlank()) {
            return "Проверьте корректность введённых параметров.";
        }
        String lower = msg.toLowerCase(Locale.ROOT);
        if (lower.contains("от 12 до 64 символов")) {
            return "Пароль должен содержать от 12 до 64 символов.";
        }
        if (lower.contains("пробелы")) {
            return "Пароль не должен содержать пробелы.";
        }
        if (lower.contains("заглавную латинскую букву")) {
            return "Пароль должен содержать минимум одну заглавную латинскую букву (A-Z).";
        }
        if (lower.contains("строчную латинскую букву")) {
            return "Пароль должен содержать минимум одну строчную латинскую букву (a-z).";
        }
        if (lower.contains("одну цифру")) {
            return "Пароль должен содержать минимум одну цифру (0-9).";
        }
        if (lower.contains("спецсимвол")) {
            return "Пароль должен содержать минимум один спецсимвол (!@#$%^&*()-_+=).";
        }
        if (lower.contains("логин")) {
            return "Логин должен содержать от 3 до 32 символов (строчные латинские буквы, цифры, знак _) и начинаться с буквы.";
        }
        if (lower.contains("недопустимый профиль")) {
            return "Указан недопустимый профиль пользователя.";
        }
        if (lower.contains("менять роль или отключать")) {
            return "Нельзя менять роль или отключать защищённую учётную запись.";
        }
        if (lower.contains("удалить базовую или текущую")) {
            return "Нельзя удалить защищённую или текущую учётную запись.";
        }
        return "Проверьте корректность введённых параметров.";
    }

    private static String translateAuthFailure(String msg) {
        if (msg != null && msg.toLowerCase(Locale.ROOT).contains("текущий пароль")) {
            return "Текущий пароль указан неверно.";
        }
        return "Неверный логин или пароль.";
    }

    private static String translateBusinessRule(String msg) {
        if (msg == null || msg.isBlank()) {
            return "Операция отклонена по правилам автосервиса. Проверьте данные и повторите попытку.";
        }
        String lower = msg.toLowerCase(Locale.ROOT);
        if (lower.contains("уже оплачен и не может быть изменён")) {
            return "Оплаченный заказ нельзя изменить.";
        }
        if (lower.contains("уже оплачен")) {
            return "Заказ уже оплачен.";
        }

        Matcher partMatcher = PART_INSUFFICIENT_PATTERN.matcher(msg);
        if (partMatcher.find()) {
            return "Недостаточно запчасти «" + partMatcher.group(1) + "» на складе: доступно "
                    + partMatcher.group(2) + ", требуется " + partMatcher.group(3) + ".";
        }

        Matcher updateMatcher = PART_UPDATE_INSUFFICIENT_PATTERN.matcher(msg);
        if (updateMatcher.find()) {
            return "Недостаточно запчасти «" + updateMatcher.group(1) + "» на складе: доступно "
                    + updateMatcher.group(2) + ".";
        }

        if (lower.contains("недостаточно")) {
            return "На складе недостаточно выбранной запчасти. Уменьшите количество или выберите другую позицию.";
        }
        if (lower.contains("работник") && (lower.contains("не найден") || lower.contains("неактивен"))) {
            return "Выбранный мастер не найден или неактивен.";
        }
        if (lower.contains("автомобиль") && lower.contains("не найден")) {
            return "Выбранный автомобиль не найден.";
        }
        if (lower.contains("заказ") && lower.contains("не найден")) {
            return "Заказ не найден. Обновите список и повторите попытку.";
        }
        if (lower.contains("услуга") && lower.contains("не найдена")) {
            return "Выбранная услуга не найдена.";
        }
        if (lower.contains("запчасть") && lower.contains("не найдена")) {
            return "Выбранная запчасть не найдена на складе.";
        }

        return "Операция отклонена по правилам автосервиса. Проверьте данные и повторите попытку.";
    }

    private static String extractServerMessageText(SQLException ex) {
        if (ex instanceof PSQLException psqlEx && psqlEx.getServerErrorMessage() != null) {
            ServerErrorMessage sem = psqlEx.getServerErrorMessage();
            if (sem.getMessage() != null && !sem.getMessage().isBlank()) {
                return sem.getMessage();
            }
        }
        return ex.getMessage();
    }

    private static String extractConstraintName(SQLException ex) {
        if (ex instanceof PSQLException psqlEx && psqlEx.getServerErrorMessage() != null) {
            return psqlEx.getServerErrorMessage().getConstraint();
        }
        return null;
    }

    private static SQLException findSqlException(Throwable error) {
        Throwable cur = error;
        int depth = 0;
        while (cur != null && depth < 16) {
            if (cur instanceof SQLException sqlEx) {
                return sqlEx;
            }
            cur = cur.getCause();
            depth++;
        }
        return null;
    }

    private static boolean isNetworkCause(Throwable error) {
        Throwable cur = error;
        int depth = 0;
        while (cur != null && depth < 16) {
            if (cur instanceof ConnectException
                    || cur instanceof SocketException
                    || cur instanceof UnknownHostException) {
                return true;
            }
            cur = cur.getCause();
            depth++;
        }
        return false;
    }

    private static String sanitizeOrFallback(String candidate, String fallback) {
        if (candidate == null || candidate.isBlank() || containsBannedTerm(candidate)) {
            return fallback;
        }
        return candidate;
    }

    /**
     * Проверяет, содержит ли текст запрещённые технические термины или идентификаторы БД.
     */
    public static boolean containsBannedTerm(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (String banned : BANNED_SUBSTRINGS) {
            if (lower.contains(banned)) {
                return true;
            }
        }
        return BANNED_SQL_WORD_PATTERN.matcher(text).find();
    }

    // -------------------------------------------------------------------------
    // Помощники валидации ввода (до обращения к БД)
    // -------------------------------------------------------------------------

    public static String requireNonBlank(String value, String fieldLabel) {
        if (value == null || value.isBlank()) {
            throw new ValidationException("Поле «" + fieldLabel + "» обязательно для заполнения.");
        }
        return value.trim();
    }

    public static String requireMaxLength(String value, int maxLength, String fieldLabel) {
        if (value != null && value.length() > maxLength) {
            throw new ValidationException(
                    "Поле «" + fieldLabel + "» не должно превышать " + maxLength + " символов.");
        }
        return value;
    }

    public static String requireNonBlankMaxLength(String value, int maxLength, String fieldLabel) {
        String trimmed = requireNonBlank(value, fieldLabel);
        return requireMaxLength(trimmed, maxLength, fieldLabel);
    }

    public static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String trimToNullMaxLength(String value, int maxLength, String fieldLabel) {
        String trimmed = trimToNull(value);
        if (trimmed != null) {
            requireMaxLength(trimmed, maxLength, fieldLabel);
        }
        return trimmed;
    }

    /**
     * Проверяет соответствие пароля корпоративной политике безопасности:
     * длина 12..64 символов, без пробелов, минимум одна заглавная латинская буква,
     * одна строчная латинская буква, одна цифра и один спецсимвол из {@code !@#$%^&*()-_+=}.
     */
    public static void validatePasswordPolicy(String password) {
        if (password == null || password.length() < 12 || password.length() > 64) {
            throw new ValidationException("Пароль должен содержать от 12 до 64 символов.");
        }
        boolean hasUpper = false;
        boolean hasLower = false;
        boolean hasDigit = false;
        boolean hasSpecial = false;

        for (int i = 0; i < password.length(); i++) {
            char ch = password.charAt(i);
            if (Character.isWhitespace(ch)) {
                throw new ValidationException("Пароль не должен содержать пробелы.");
            }
            if (ch >= 'A' && ch <= 'Z') {
                hasUpper = true;
            } else if (ch >= 'a' && ch <= 'z') {
                hasLower = true;
            } else if (ch >= '0' && ch <= '9') {
                hasDigit = true;
            } else if (SPECIAL_PASSWORD_CHARS.indexOf(ch) >= 0) {
                hasSpecial = true;
            }
        }

        if (!hasUpper) {
            throw new ValidationException("Пароль должен содержать минимум одну заглавную латинскую букву (A-Z).");
        }
        if (!hasLower) {
            throw new ValidationException("Пароль должен содержать минимум одну строчную латинскую букву (a-z).");
        }
        if (!hasDigit) {
            throw new ValidationException("Пароль должен содержать минимум одну цифру (0-9).");
        }
        if (!hasSpecial) {
            throw new ValidationException("Пароль должен содержать минимум один спецсимвол (!@#$%^&*()-_+=).");
        }
    }

    /**
     * Проверяет корректность логина пользователя.
     */
    public static void validateUsername(String username) {
        if (username == null || !USERNAME_PATTERN.matcher(username.trim()).matches()) {
            throw new ValidationException(
                    "Логин должен содержать от 3 до 32 символов (строчные латинские буквы, цифры, знак _) и начинаться с буквы.");
        }
    }
}
