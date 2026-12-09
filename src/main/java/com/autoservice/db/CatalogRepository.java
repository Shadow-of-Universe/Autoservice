package com.autoservice.db;

import com.autoservice.db.ErrorTranslator.TranslatedException;
import com.autoservice.db.ErrorTranslator.ValidationException;
import com.autoservice.model.DomainModels.DiscountCard;
import com.autoservice.model.DomainModels.ServiceItem;
import com.autoservice.model.DomainModels.SparePart;
import com.autoservice.model.DomainModels.Worker;
import com.autoservice.model.UserSession;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Репозиторий справочников: услуги, запчасти и склад, мастера, дисконтные карты.
 */
public final class CatalogRepository {

    public record DiscountCardWithClient(
            DiscountCard card,
            String clientFullName
    ) {
    }

    private static final BigDecimal MAX_DISCOUNT_PCT = new BigDecimal("100");
    private final DbConnectionManager db;

    public CatalogRepository(DbConnectionManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    // -------------------------------------------------------------------------
    // Услуги (public.services)
    // -------------------------------------------------------------------------

    public List<ServiceItem> listServices(UserSession session, String searchFilter) {
        Objects.requireNonNull(session, "session");
        String cleanSearch = ErrorTranslator.trimToNull(searchFilter);

        StringBuilder sql = new StringBuilder("""
                SELECT service_id, service_name, service_type, base_price
                FROM public.services
                """);
        if (cleanSearch != null) {
            sql.append("""
                     WHERE service_name ILIKE ?
                        OR service_type ILIKE ?
                        OR CAST(service_id AS text) ILIKE ?
                    """);
        }
        sql.append(" ORDER BY service_name, service_id");

        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            if (cleanSearch != null) {
                String pattern = "%" + cleanSearch + "%";
                ps.setString(1, pattern);
                ps.setString(2, pattern);
                ps.setString(3, pattern);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<ServiceItem> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(mapService(rs));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public Optional<ServiceItem> getServiceById(UserSession session, int serviceId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(serviceId, "Услуга");
        String sql = """
                SELECT service_id, service_name, service_type, base_price
                FROM public.services
                WHERE service_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, serviceId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapService(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public int createService(UserSession session, String serviceName, String serviceType, BigDecimal basePrice) {
        Objects.requireNonNull(session, "session");
        String cleanName = ErrorTranslator.requireNonBlankMaxLength(serviceName, 20, "Название услуги");
        String cleanType = ErrorTranslator.requireNonBlankMaxLength(serviceType, 20, "Тип услуги");
        BigDecimal cleanPrice = requireNonNegativeMoney(basePrice, "Базовая цена");

        String sql = """
                INSERT INTO public.services (service_name, service_type, base_price)
                VALUES (?, ?, ?)
                RETURNING service_id
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, cleanName);
            ps.setString(2, cleanType);
            ps.setBigDecimal(3, cleanPrice);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
                throw new TranslatedException("Не удалось добавить услугу.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void updateService(
            UserSession session,
            int serviceId,
            String serviceName,
            String serviceType,
            BigDecimal basePrice
    ) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(serviceId, "Услуга");
        String cleanName = ErrorTranslator.requireNonBlankMaxLength(serviceName, 20, "Название услуги");
        String cleanType = ErrorTranslator.requireNonBlankMaxLength(serviceType, 20, "Тип услуги");
        BigDecimal cleanPrice = requireNonNegativeMoney(basePrice, "Базовая цена");

        String sql = """
                UPDATE public.services
                SET service_name = ?, service_type = ?, base_price = ?
                WHERE service_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, cleanName);
            ps.setString(2, cleanType);
            ps.setBigDecimal(3, cleanPrice);
            ps.setInt(4, serviceId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Услуга не найдена. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void deleteService(UserSession session, int serviceId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(serviceId, "Услуга");
        String sql = "DELETE FROM public.services WHERE service_id = ?";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, serviceId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Услуга не найдена. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    // -------------------------------------------------------------------------
    // Запчасти и склад (public.spare_parts)
    // -------------------------------------------------------------------------

    public List<SparePart> listSpareParts(UserSession session, String searchFilter) {
        Objects.requireNonNull(session, "session");
        String cleanSearch = ErrorTranslator.trimToNull(searchFilter);

        StringBuilder sql = new StringBuilder("""
                SELECT spare_part_id, spare_part_name, unit_cost, stock_qty
                FROM public.spare_parts
                """);
        if (cleanSearch != null) {
            sql.append("""
                     WHERE spare_part_name ILIKE ?
                        OR CAST(spare_part_id AS text) ILIKE ?
                    """);
        }
        sql.append(" ORDER BY spare_part_name, spare_part_id");

        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            if (cleanSearch != null) {
                String pattern = "%" + cleanSearch + "%";
                ps.setString(1, pattern);
                ps.setString(2, pattern);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<SparePart> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(mapSparePart(rs));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public Optional<SparePart> getSparePartById(UserSession session, int sparePartId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(sparePartId, "Запчасть");
        String sql = """
                SELECT spare_part_id, spare_part_name, unit_cost, stock_qty
                FROM public.spare_parts
                WHERE spare_part_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, sparePartId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapSparePart(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public int createSparePart(UserSession session, String sparePartName, BigDecimal unitCost, int stockQty) {
        Objects.requireNonNull(session, "session");
        String cleanName = ErrorTranslator.requireNonBlankMaxLength(sparePartName, 40, "Наименование запчасти");
        BigDecimal cleanCost = requireNonNegativeMoney(unitCost, "Цена за единицу");
        if (stockQty < 0) {
            throw new ValidationException("Остаток на складе не может быть отрицательным.");
        }

        String sql = """
                INSERT INTO public.spare_parts (spare_part_name, unit_cost, stock_qty)
                VALUES (?, ?, ?)
                RETURNING spare_part_id
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, cleanName);
            ps.setBigDecimal(2, cleanCost);
            ps.setInt(3, stockQty);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
                throw new TranslatedException("Не удалось добавить запчасть.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void updateSparePart(
            UserSession session,
            int sparePartId,
            String sparePartName,
            BigDecimal unitCost,
            int stockQty
    ) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(sparePartId, "Запчасть");
        String cleanName = ErrorTranslator.requireNonBlankMaxLength(sparePartName, 40, "Наименование запчасти");
        BigDecimal cleanCost = requireNonNegativeMoney(unitCost, "Цена за единицу");
        if (stockQty < 0) {
            throw new ValidationException("Остаток на складе не может быть отрицательным.");
        }

        String sql = """
                UPDATE public.spare_parts
                SET spare_part_name = ?, unit_cost = ?, stock_qty = ?
                WHERE spare_part_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, cleanName);
            ps.setBigDecimal(2, cleanCost);
            ps.setInt(3, stockQty);
            ps.setInt(4, sparePartId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Запчасть не найдена на складе. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void deleteSparePart(UserSession session, int sparePartId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(sparePartId, "Запчасть");
        String sql = "DELETE FROM public.spare_parts WHERE spare_part_id = ?";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, sparePartId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Запчасть не найдена на складе. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    // -------------------------------------------------------------------------
    // Мастера (public.workers)
    // -------------------------------------------------------------------------

    public List<Worker> listWorkers(UserSession session, boolean activeOnly) {
        return listWorkers(session, null, activeOnly);
    }

    public List<Worker> listWorkers(UserSession session, String searchFilter, boolean activeOnly) {
        Objects.requireNonNull(session, "session");
        String cleanSearch = ErrorTranslator.trimToNull(searchFilter);

        StringBuilder sql = new StringBuilder("""
                SELECT worker_id, last_name, first_name, middle_name, position, experience, is_active, hired_at
                FROM public.workers
                """);
        List<String> conditions = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (activeOnly) {
            conditions.add("is_active = TRUE");
        }
        if (cleanSearch != null) {
            conditions.add("""
                    (last_name ILIKE ?
                     OR first_name ILIKE ?
                     OR COALESCE(middle_name, '') ILIKE ?
                     OR position ILIKE ?
                     OR COALESCE(experience, '') ILIKE ?)
                    """);
            String pattern = "%" + cleanSearch + "%";
            for (int i = 0; i < 5; i++) {
                params.add(pattern);
            }
        }
        if (!conditions.isEmpty()) {
            sql.append(" WHERE ").append(String.join(" AND ", conditions));
        }
        sql.append(" ORDER BY last_name, first_name, worker_id");

        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            ReportRepository.bindParams(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                List<Worker> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(mapWorker(rs));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public Optional<Worker> getWorkerById(UserSession session, int workerId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(workerId, "Мастер");
        String sql = """
                SELECT worker_id, last_name, first_name, middle_name, position, experience, is_active, hired_at
                FROM public.workers
                WHERE worker_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, workerId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapWorker(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public String getWorkerFullName(UserSession session, int workerId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(workerId, "Мастер");
        String sql = "SELECT public.fn_worker_fullname(?)";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, workerId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString(1);
                }
                return null;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public int createWorker(
            UserSession session,
            String lastName,
            String firstName,
            String middleName,
            String position,
            String experience,
            boolean active,
            LocalDate hiredAt
    ) {
        Objects.requireNonNull(session, "session");
        String cleanLast = ErrorTranslator.requireNonBlankMaxLength(lastName, 40, "Фамилия");
        String cleanFirst = ErrorTranslator.requireNonBlankMaxLength(firstName, 40, "Имя");
        String cleanMiddle = ErrorTranslator.trimToNullMaxLength(middleName, 40, "Отчество");
        String cleanPosition = ErrorTranslator.requireNonBlankMaxLength(position, 20, "Должность");
        String cleanExperience = ErrorTranslator.trimToNullMaxLength(experience, 40, "Стаж / квалификация");
        LocalDate effectiveHiredAt = hiredAt != null ? hiredAt : LocalDate.now();

        String sql = """
                INSERT INTO public.workers (last_name, first_name, middle_name, position, experience, is_active, hired_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                RETURNING worker_id
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, cleanLast);
            ps.setString(2, cleanFirst);
            setNullableString(ps, 3, cleanMiddle);
            ps.setString(4, cleanPosition);
            setNullableString(ps, 5, cleanExperience);
            ps.setBoolean(6, active);
            ps.setDate(7, Date.valueOf(effectiveHiredAt));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
                throw new TranslatedException("Не удалось добавить мастера.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void updateWorker(
            UserSession session,
            int workerId,
            String lastName,
            String firstName,
            String middleName,
            String position,
            String experience,
            boolean active,
            LocalDate hiredAt
    ) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(workerId, "Мастер");
        String cleanLast = ErrorTranslator.requireNonBlankMaxLength(lastName, 40, "Фамилия");
        String cleanFirst = ErrorTranslator.requireNonBlankMaxLength(firstName, 40, "Имя");
        String cleanMiddle = ErrorTranslator.trimToNullMaxLength(middleName, 40, "Отчество");
        String cleanPosition = ErrorTranslator.requireNonBlankMaxLength(position, 20, "Должность");
        String cleanExperience = ErrorTranslator.trimToNullMaxLength(experience, 40, "Стаж / квалификация");
        if (hiredAt == null) {
            throw new ValidationException("Поле «Дата приёма на работу» обязательно для заполнения.");
        }

        String sql = """
                UPDATE public.workers
                SET last_name = ?, first_name = ?, middle_name = ?, position = ?, experience = ?, is_active = ?, hired_at = ?
                WHERE worker_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, cleanLast);
            ps.setString(2, cleanFirst);
            setNullableString(ps, 3, cleanMiddle);
            ps.setString(4, cleanPosition);
            setNullableString(ps, 5, cleanExperience);
            ps.setBoolean(6, active);
            ps.setDate(7, Date.valueOf(hiredAt));
            ps.setInt(8, workerId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Мастер не найден. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void deleteWorker(UserSession session, int workerId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(workerId, "Мастер");
        String sql = "DELETE FROM public.workers WHERE worker_id = ?";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, workerId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Мастер не найден. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    // -------------------------------------------------------------------------
    // Дисконтные карты (public.discount_cards)
    // -------------------------------------------------------------------------

    public List<DiscountCard> listDiscountCards(UserSession session, String searchFilter) {
        List<DiscountCardWithClient> items = listDiscountCardsWithClient(session, searchFilter);
        List<DiscountCard> cards = new ArrayList<>(items.size());
        for (DiscountCardWithClient item : items) {
            cards.add(item.card());
        }
        return cards;
    }

    public List<DiscountCardWithClient> listDiscountCardsWithClient(UserSession session, String searchFilter) {
        Objects.requireNonNull(session, "session");
        String cleanSearch = ErrorTranslator.trimToNull(searchFilter);

        StringBuilder sql = new StringBuilder("""
                SELECT dc.card_id, dc.client_id, dc.card_no, dc.card_holder, dc.discount_pct, dc.card_start,
                       public.fn_client_fullname(dc.client_id) AS client_full_name
                FROM public.discount_cards dc
                """);
        if (cleanSearch != null) {
            sql.append("""
                     WHERE dc.card_holder ILIKE ?
                        OR CAST(dc.card_no AS text) ILIKE ?
                        OR COALESCE(public.fn_client_fullname(dc.client_id), '') ILIKE ?
                    """);
        }
        sql.append(" ORDER BY dc.card_no, dc.card_id");

        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            if (cleanSearch != null) {
                String pattern = "%" + cleanSearch + "%";
                ps.setString(1, pattern);
                ps.setString(2, pattern);
                ps.setString(3, pattern);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<DiscountCardWithClient> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new DiscountCardWithClient(
                            mapDiscountCard(rs),
                            rs.getString("client_full_name")
                    ));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public Optional<DiscountCard> getDiscountCardById(UserSession session, int cardId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(cardId, "Дисконтная карта");
        String sql = """
                SELECT card_id, client_id, card_no, card_holder, discount_pct, card_start
                FROM public.discount_cards
                WHERE card_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, cardId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapDiscountCard(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public int createDiscountCard(
            UserSession session,
            int clientId,
            int cardNo,
            String cardHolder,
            BigDecimal discountPct,
            LocalDate cardStart
    ) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(clientId, "Клиент");
        if (cardNo <= 0) {
            throw new ValidationException("Номер дисконтной карты должен быть положительным числом.");
        }
        String cleanHolder = ErrorTranslator.requireNonBlankMaxLength(cardHolder, 40, "Владелец карты");
        BigDecimal cleanDiscount = validateDiscountPct(discountPct);
        LocalDate effectiveStart = cardStart != null ? cardStart : LocalDate.now();

        String sql = """
                INSERT INTO public.discount_cards (client_id, card_no, card_holder, discount_pct, card_start)
                VALUES (?, ?, ?, ?, ?)
                RETURNING card_id
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, clientId);
            ps.setInt(2, cardNo);
            ps.setString(3, cleanHolder);
            ps.setBigDecimal(4, cleanDiscount);
            ps.setDate(5, Date.valueOf(effectiveStart));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
                throw new TranslatedException("Не удалось выдать дисконтную карту.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void updateDiscountCard(
            UserSession session,
            int cardId,
            int clientId,
            int cardNo,
            String cardHolder,
            BigDecimal discountPct,
            LocalDate cardStart
    ) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(cardId, "Дисконтная карта");
        requirePositiveId(clientId, "Клиент");
        if (cardNo <= 0) {
            throw new ValidationException("Номер дисконтной карты должен быть положительным числом.");
        }
        String cleanHolder = ErrorTranslator.requireNonBlankMaxLength(cardHolder, 40, "Владелец карты");
        BigDecimal cleanDiscount = validateDiscountPct(discountPct);
        if (cardStart == null) {
            throw new ValidationException("Поле «Дата начала действия» обязательно для заполнения.");
        }

        String sql = """
                UPDATE public.discount_cards
                SET client_id = ?, card_no = ?, card_holder = ?, discount_pct = ?, card_start = ?
                WHERE card_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, clientId);
            ps.setInt(2, cardNo);
            ps.setString(3, cleanHolder);
            ps.setBigDecimal(4, cleanDiscount);
            ps.setDate(5, Date.valueOf(cardStart));
            ps.setInt(6, cardId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Дисконтная карта не найдена. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void deleteDiscountCard(UserSession session, int cardId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(cardId, "Дисконтная карта");
        String sql = "DELETE FROM public.discount_cards WHERE card_id = ?";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, cardId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Дисконтная карта не найдена. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    private static ServiceItem mapService(ResultSet rs) throws SQLException {
        return new ServiceItem(
                rs.getInt("service_id"),
                rs.getString("service_name"),
                rs.getString("service_type"),
                ReportRepository.nonNullMoney(rs.getBigDecimal("base_price"))
        );
    }

    private static SparePart mapSparePart(ResultSet rs) throws SQLException {
        return new SparePart(
                rs.getInt("spare_part_id"),
                rs.getString("spare_part_name"),
                ReportRepository.nonNullMoney(rs.getBigDecimal("unit_cost")),
                rs.getInt("stock_qty")
        );
    }

    private static Worker mapWorker(ResultSet rs) throws SQLException {
        return new Worker(
                rs.getInt("worker_id"),
                rs.getString("last_name"),
                rs.getString("first_name"),
                rs.getString("middle_name"),
                rs.getString("position"),
                rs.getString("experience"),
                rs.getBoolean("is_active"),
                ReportRepository.toLocalDate(rs.getDate("hired_at"))
        );
    }

    private static DiscountCard mapDiscountCard(ResultSet rs) throws SQLException {
        return new DiscountCard(
                rs.getInt("card_id"),
                rs.getInt("client_id"),
                rs.getInt("card_no"),
                rs.getString("card_holder"),
                ReportRepository.nonNullMoney(rs.getBigDecimal("discount_pct")),
                ReportRepository.toLocalDate(rs.getDate("card_start"))
        );
    }

    private static BigDecimal requireNonNegativeMoney(BigDecimal value, String fieldLabel) {
        if (value == null) {
            throw new ValidationException("Поле «" + fieldLabel + "» обязательно для заполнения.");
        }
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            throw new ValidationException("Поле «" + fieldLabel + "» не может быть отрицательным.");
        }
        return value;
    }

    private static BigDecimal validateDiscountPct(BigDecimal discountPct) {
        if (discountPct == null) {
            throw new ValidationException("Поле «Размер скидки (%)» обязательно для заполнения.");
        }
        if (discountPct.compareTo(BigDecimal.ZERO) < 0 || discountPct.compareTo(MAX_DISCOUNT_PCT) > 0) {
            throw new ValidationException("Размер скидки должен быть от 0 до 100%.");
        }
        return discountPct;
    }

    private static void requirePositiveId(int id, String label) {
        if (id <= 0) {
            throw new ValidationException("Не выбран корректный элемент («" + label + "»).");
        }
    }

    private static void setNullableString(PreparedStatement ps, int index, String value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.VARCHAR);
        } else {
            ps.setString(index, value);
        }
    }
}
