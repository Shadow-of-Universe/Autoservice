package com.autoservice.db;

import com.autoservice.db.ErrorTranslator.TranslatedException;
import com.autoservice.db.ErrorTranslator.ValidationException;
import com.autoservice.model.DomainModels.DdlAuditEntry;
import com.autoservice.model.DomainModels.DmlAuditEntry;
import com.autoservice.model.DomainModels.PaymentAuditEntry;
import com.autoservice.model.DomainModels.SecurityUser;
import com.autoservice.model.UserProfile;
import com.autoservice.model.UserSession;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Репозиторий администрирования: управление пользователями и ролями,
 * просмотр журналов изменений и полный набор операций с журналом оплат.
 */
public final class AdminRepository {

    private static final int DEFAULT_AUDIT_LIMIT = 100;
    private static final int MAX_AUDIT_LIMIT = 1000;

    private final DbConnectionManager db;

    public AdminRepository(DbConnectionManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    // -------------------------------------------------------------------------
    // Пользователи и профили доступа (app_security)
    // -------------------------------------------------------------------------

    public List<SecurityUser> listUsers(UserSession session) {
        Objects.requireNonNull(session, "session");
        String sql = """
                SELECT user_id, username, profile, db_role, full_name,
                       is_active, is_protected, created_at, last_login
                FROM app_security.users
                ORDER BY user_id
                """;
        List<SecurityUser> result = new ArrayList<>();
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(new SecurityUser(
                        rs.getInt("user_id"),
                        rs.getString("username"),
                        UserProfile.fromCode(rs.getString("profile")),
                        rs.getString("db_role"),
                        rs.getString("full_name"),
                        rs.getBoolean("is_active"),
                        rs.getBoolean("is_protected"),
                        rs.getObject("created_at", OffsetDateTime.class),
                        rs.getObject("last_login", OffsetDateTime.class)
                ));
            }
            return result;
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public int createUser(
            UserSession session,
            String username,
            String password,
            UserProfile profile,
            String fullName
    ) {
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(profile, "profile");
        ErrorTranslator.validateUsername(username);
        ErrorTranslator.validatePasswordPolicy(password);
        String cleanUsername = username.trim();
        String cleanFullName = ErrorTranslator.trimToNullMaxLength(fullName, 100, "ФИО");

        String sql = "SELECT app_security.create_user(?, ?, ?, ?)";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, cleanUsername);
            ps.setString(2, password);
            ps.setString(3, profile.name());
            ps.setString(4, cleanFullName == null ? "" : cleanFullName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
                throw new TranslatedException("Не удалось создать учётную запись пользователя.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void updateUser(
            UserSession session,
            int userId,
            UserProfile profile,
            String fullName,
            boolean isActive,
            String newPasswordOrNull
    ) {
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(profile, "profile");
        if (userId <= 0) {
            throw new ValidationException("Не указан идентификатор пользователя.");
        }
        String cleanFullName = ErrorTranslator.trimToNullMaxLength(fullName, 100, "ФИО");

        String passwordParam = null;
        if (newPasswordOrNull != null && !newPasswordOrNull.isBlank()) {
            ErrorTranslator.validatePasswordPolicy(newPasswordOrNull);
            passwordParam = newPasswordOrNull;
        }

        String sql = "SELECT app_security.update_user(?, ?, ?, ?, ?)";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setString(2, profile.name());
            ps.setString(3, cleanFullName == null ? "" : cleanFullName);
            ps.setBoolean(4, isActive);
            if (passwordParam != null) {
                ps.setString(5, passwordParam);
            } else {
                ps.setNull(5, Types.VARCHAR);
            }
            ps.execute();
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void deleteUser(UserSession session, int userId) {
        Objects.requireNonNull(session, "session");
        if (userId <= 0) {
            throw new ValidationException("Не указан идентификатор пользователя.");
        }

        String sql = "SELECT app_security.delete_user(?)";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.execute();
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    // -------------------------------------------------------------------------
    // Журнал изменений данных и структуры (audit.dml_log, audit.ddl_log)
    // -------------------------------------------------------------------------

    public List<DmlAuditEntry> listDmlAudit(
            UserSession session,
            String tableFilter,
            String operationFilter,
            int limit
    ) {
        Objects.requireNonNull(session, "session");
        int safeLimit = normalizeLimit(limit);
        String cleanTable = ErrorTranslator.trimToNull(tableFilter);
        String cleanOp = ErrorTranslator.trimToNull(operationFilter);

        StringBuilder sql = new StringBuilder("""
                SELECT event_id, happened_at, txid, username, actor_role,
                       COALESCE(application_name, '') AS application_name,
                       COALESCE(host(client_address), client_address::text, '') AS client_address,
                       schema_name, table_name, operation,
                       old_row::text AS old_row_json,
                       new_row::text AS new_row_json
                FROM audit.dml_log
                """);

        List<Object> params = new ArrayList<>();
        List<String> where = new ArrayList<>();
        if (cleanTable != null) {
            where.add("table_name = ?");
            params.add(cleanTable);
        }
        if (cleanOp != null) {
            where.add("operation = ?");
            params.add(cleanOp);
        }
        if (!where.isEmpty()) {
            sql.append(" WHERE ").append(String.join(" AND ", where));
        }
        sql.append(" ORDER BY event_id DESC LIMIT ?");
        params.add(safeLimit);

        List<DmlAuditEntry> result = new ArrayList<>();
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new DmlAuditEntry(
                            rs.getLong("event_id"),
                            rs.getObject("happened_at", OffsetDateTime.class),
                            rs.getLong("txid"),
                            rs.getString("username"),
                            rs.getString("actor_role"),
                            rs.getString("application_name"),
                            rs.getString("client_address"),
                            rs.getString("schema_name"),
                            rs.getString("table_name"),
                            rs.getString("operation"),
                            rs.getString("old_row_json"),
                            rs.getString("new_row_json")
                    ));
                }
            }
            return result;
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public List<DdlAuditEntry> listDdlAudit(UserSession session, int limit) {
        Objects.requireNonNull(session, "session");
        int safeLimit = normalizeLimit(limit);

        String sql = """
                SELECT event_id, happened_at, txid, username, actor_role,
                       command_tag, object_type, object_identity, event_kind, query_text
                FROM audit.ddl_log
                ORDER BY event_id DESC
                LIMIT ?
                """;
        List<DdlAuditEntry> result = new ArrayList<>();
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, safeLimit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new DdlAuditEntry(
                            rs.getLong("event_id"),
                            rs.getObject("happened_at", OffsetDateTime.class),
                            rs.getLong("txid"),
                            rs.getString("username"),
                            rs.getString("actor_role"),
                            rs.getString("command_tag"),
                            rs.getString("object_type"),
                            rs.getString("object_identity"),
                            rs.getString("event_kind"),
                            rs.getString("query_text")
                    ));
                }
            }
            return result;
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    // -------------------------------------------------------------------------
    // Операции оплаты (public.payment_audit — полный CRUD для администратора)
    // -------------------------------------------------------------------------

    public List<PaymentAuditEntry> listPaymentAudit(UserSession session, int limit) {
        Objects.requireNonNull(session, "session");
        int safeLimit = normalizeLimit(limit);

        String sql = """
                SELECT audit_id, order_id, old_state, new_state, changed_by, changed_at
                FROM public.payment_audit
                ORDER BY audit_id DESC
                LIMIT ?
                """;
        List<PaymentAuditEntry> result = new ArrayList<>();
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, safeLimit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(mapPaymentAuditRow(rs));
                }
            }
            return result;
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public PaymentAuditEntry createPaymentAudit(
            UserSession session,
            int orderId,
            Boolean oldState,
            Boolean newState
    ) {
        Objects.requireNonNull(session, "session");
        if (orderId <= 0) {
            throw new ValidationException("Укажите корректный номер заказа.");
        }

        String sql = """
                INSERT INTO public.payment_audit (order_id, old_state, new_state)
                VALUES (?, ?, ?)
                RETURNING audit_id, order_id, old_state, new_state, changed_by, changed_at
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, orderId);
            ps.setObject(2, oldState, Types.BOOLEAN);
            ps.setObject(3, newState, Types.BOOLEAN);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapPaymentAuditRow(rs);
                }
                throw new TranslatedException("Не удалось добавить запись об операции оплаты.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public PaymentAuditEntry updatePaymentAudit(
            UserSession session,
            int auditId,
            int orderId,
            Boolean oldState,
            Boolean newState
    ) {
        Objects.requireNonNull(session, "session");
        if (auditId <= 0) {
            throw new ValidationException("Укажите корректный идентификатор записи журнала.");
        }
        if (orderId <= 0) {
            throw new ValidationException("Укажите корректный номер заказа.");
        }

        String sql = """
                UPDATE public.payment_audit
                SET order_id = ?, old_state = ?, new_state = ?
                WHERE audit_id = ?
                RETURNING audit_id, order_id, old_state, new_state, changed_by, changed_at
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, orderId);
            ps.setObject(2, oldState, Types.BOOLEAN);
            ps.setObject(3, newState, Types.BOOLEAN);
            ps.setInt(4, auditId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapPaymentAuditRow(rs);
                }
                throw new TranslatedException("Запись не найдена. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void deletePaymentAudit(UserSession session, int auditId) {
        Objects.requireNonNull(session, "session");
        if (auditId <= 0) {
            throw new ValidationException("Укажите корректный идентификатор записи журнала.");
        }

        String sql = "DELETE FROM public.payment_audit WHERE audit_id = ?";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, auditId);
            int affected = ps.executeUpdate();
            if (affected == 0) {
                throw new TranslatedException("Запись не найдена. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    private static PaymentAuditEntry mapPaymentAuditRow(ResultSet rs) throws SQLException {
        return new PaymentAuditEntry(
                rs.getInt("audit_id"),
                rs.getInt("order_id"),
                rs.getObject("old_state", Boolean.class),
                rs.getObject("new_state", Boolean.class),
                rs.getString("changed_by"),
                rs.getObject("changed_at", LocalDateTime.class)
        );
    }

    private static int normalizeLimit(int limit) {
        if (limit <= 0) {
            return DEFAULT_AUDIT_LIMIT;
        }
        return Math.min(limit, MAX_AUDIT_LIMIT);
    }
}
