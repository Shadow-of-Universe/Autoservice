package com.autoservice.db;

import com.autoservice.db.ErrorTranslator.TranslatedException;
import com.autoservice.db.ErrorTranslator.ValidationException;
import com.autoservice.model.DomainModels.OrderFullView;
import com.autoservice.model.DomainModels.OrderServiceLine;
import com.autoservice.model.DomainModels.OrderSparePartLine;
import com.autoservice.model.DomainModels.PaymentAuditEntry;
import com.autoservice.model.DomainModels.SavepointCheckoutResult;
import com.autoservice.model.DomainModels.ServiceOrder;
import com.autoservice.model.UserSession;

import java.math.BigDecimal;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Репозиторий заказов на обслуживание, позиций заказа, оплаты и комплексного оформления.
 */
public final class OrderRepository {

    private final DbConnectionManager db;

    public OrderRepository(DbConnectionManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    // -------------------------------------------------------------------------
    // Чтение заказов, позиций и истории оплат
    // -------------------------------------------------------------------------

    public List<OrderFullView> listOrders(UserSession session, String searchFilter, Boolean paymentFilter) {
        return new ReportRepository(db).getOrdersFull(session, searchFilter, paymentFilter);
    }

    public Optional<OrderFullView> getOrderFullById(UserSession session, int orderId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(orderId, "Заказ");
        String sql = """
                SELECT order_id, account_no, service_date, reason, defects, total_cost, payment_state,
                       car_number, car_mark, manufacture_year, ledger_no,
                       client_id, client_name, client_last_name, client_first_name, client_middle_name,
                       client_phone, is_regular,
                       worker_id, worker_fio, worker_last_name, worker_first_name, worker_middle_name,
                       worker_position, worker_experience,
                       card_id, card_no, card_holder, card_discount, card_start
                FROM public.v_orders_full
                WHERE order_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(ReportRepository.mapOrderFullView(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public Optional<ServiceOrder> getOrderById(UserSession session, int orderId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(orderId, "Заказ");
        String sql = """
                SELECT order_id, car_id, worker_id, reason, service_date, defects, account_no,
                       total_cost, payment_state, created_at
                FROM public.service_orders
                WHERE order_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new ServiceOrder(
                        rs.getInt("order_id"),
                        rs.getInt("car_id"),
                        rs.getInt("worker_id"),
                        rs.getString("reason"),
                        ReportRepository.toLocalDateTime(rs.getTimestamp("service_date")),
                        rs.getString("defects"),
                        rs.getString("account_no"),
                        ReportRepository.nonNullMoney(rs.getBigDecimal("total_cost")),
                        rs.getBoolean("payment_state"),
                        ReportRepository.toLocalDateTime(rs.getTimestamp("created_at"))
                ));
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public List<OrderServiceLine> listOrderServices(UserSession session, int orderId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(orderId, "Заказ");
        String sql = """
                SELECT os.os_id, os.order_id, os.service_id, s.service_name, os.quantity, os.unit_price
                FROM public.order_services os
                JOIN public.services s ON s.service_id = os.service_id
                WHERE os.order_id = ?
                ORDER BY os.os_id
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                List<OrderServiceLine> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new OrderServiceLine(
                            rs.getInt("os_id"),
                            rs.getInt("order_id"),
                            rs.getInt("service_id"),
                            rs.getString("service_name"),
                            rs.getInt("quantity"),
                            ReportRepository.nonNullMoney(rs.getBigDecimal("unit_price"))
                    ));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public List<OrderSparePartLine> listOrderSpareParts(UserSession session, int orderId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(orderId, "Заказ");
        String sql = """
                SELECT osp.osp_id, osp.order_id, osp.spare_part_id, sp.spare_part_name, osp.quantity, osp.unit_price
                FROM public.order_spare_parts osp
                JOIN public.spare_parts sp ON sp.spare_part_id = osp.spare_part_id
                WHERE osp.order_id = ?
                ORDER BY osp.osp_id
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                List<OrderSparePartLine> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new OrderSparePartLine(
                            rs.getInt("osp_id"),
                            rs.getInt("order_id"),
                            rs.getInt("spare_part_id"),
                            rs.getString("spare_part_name"),
                            rs.getInt("quantity"),
                            ReportRepository.nonNullMoney(rs.getBigDecimal("unit_price"))
                    ));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public List<PaymentAuditEntry> listOrderPaymentHistory(UserSession session, int orderId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(orderId, "Заказ");
        String sql = """
                SELECT audit_id, order_id, old_state, new_state, changed_by, changed_at
                FROM public.payment_audit
                WHERE order_id = ?
                ORDER BY changed_at DESC, audit_id DESC
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                List<PaymentAuditEntry> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new PaymentAuditEntry(
                            rs.getInt("audit_id"),
                            rs.getInt("order_id"),
                            ReportRepository.getNullableBoolean(rs, "old_state"),
                            ReportRepository.getNullableBoolean(rs, "new_state"),
                            rs.getString("changed_by"),
                            ReportRepository.toLocalDateTime(rs.getTimestamp("changed_at"))
                    ));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public String getClientFullName(UserSession session, int clientId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(clientId, "Клиент");
        String sql = "SELECT public.fn_client_fullname(?)";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, clientId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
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
                return rs.next() ? rs.getString(1) : null;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    // -------------------------------------------------------------------------
    // Создание, изменение и удаление заказов
    // -------------------------------------------------------------------------

    public int createOrder(UserSession session, int carId, int workerId, String reason, String accountNo) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(carId, "Автомобиль");
        requirePositiveId(workerId, "Мастер");
        String cleanReason = ErrorTranslator.requireNonBlankMaxLength(reason, 40, "Причина обращения");
        String cleanAccountNo = ErrorTranslator.trimToNullMaxLength(accountNo, 20, "Номер счёта");

        try (Connection conn = db.openSessionConnection(session)) {
            return executeCreateOrderOnConnection(conn, carId, workerId, cleanReason, cleanAccountNo);
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void updateOrder(
            UserSession session,
            int orderId,
            int carId,
            int workerId,
            String reason,
            String defects,
            String accountNo
    ) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(orderId, "Заказ");
        requirePositiveId(carId, "Автомобиль");
        requirePositiveId(workerId, "Мастер");
        String cleanReason = ErrorTranslator.requireNonBlankMaxLength(reason, 40, "Причина обращения");
        String cleanDefects = ErrorTranslator.trimToNullMaxLength(defects, 40, "Выявленные неисправности");
        String cleanAccountNo = ErrorTranslator.trimToNullMaxLength(accountNo, 20, "Номер счёта");

        // payment_state намеренно не затрагивается, чтобы защита оплаченного заказа срабатывала на уровне БД
        String sql = """
                UPDATE public.service_orders
                SET car_id = ?, worker_id = ?, reason = ?, defects = ?, account_no = ?
                WHERE order_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, carId);
            ps.setInt(2, workerId);
            ps.setString(3, cleanReason);
            setNullableString(ps, 4, cleanDefects);
            setNullableString(ps, 5, cleanAccountNo);
            ps.setInt(6, orderId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Заказ не найден. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void deleteOrder(UserSession session, int orderId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(orderId, "Заказ");
        String sql = "DELETE FROM public.service_orders WHERE order_id = ?";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, orderId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Заказ не найден. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    // -------------------------------------------------------------------------
    // Позиции заказа: услуги и запчасти
    // -------------------------------------------------------------------------

    public void addOrSetServiceToOrder(
            UserSession session,
            int orderId,
            int serviceId,
            int quantity,
            BigDecimal unitPriceOverride
    ) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(orderId, "Заказ");
        requirePositiveId(serviceId, "Услуга");
        short validQty = requireValidQuantity(quantity);
        validateOptionalPrice(unitPriceOverride);

        try (Connection conn = db.openSessionConnection(session)) {
            executeAddServiceOnConnection(conn, orderId, serviceId, validQty, unitPriceOverride);
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void updateOrderServiceLine(UserSession session, int osId, int quantity, BigDecimal unitPrice) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(osId, "Услуга в заказе");
        short validQty = requireValidQuantity(quantity);
        BigDecimal validPrice = requireNonNegativePrice(unitPrice);

        String sql = """
                UPDATE public.order_services
                SET quantity = ?, unit_price = ?
                WHERE os_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, validQty, Types.SMALLINT);
            ps.setBigDecimal(2, validPrice);
            ps.setInt(3, osId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Позиция услуги в заказе не найдена. Обновите карточку заказа.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void removeOrderServiceLine(UserSession session, int osId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(osId, "Услуга в заказе");
        String sql = "DELETE FROM public.order_services WHERE os_id = ?";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, osId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Позиция услуги в заказе не найдена. Обновите карточку заказа.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void addOrSetPartToOrder(
            UserSession session,
            int orderId,
            int sparePartId,
            int quantity,
            BigDecimal unitPriceOverride
    ) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(orderId, "Заказ");
        requirePositiveId(sparePartId, "Запчасть");
        short validQty = requireValidQuantity(quantity);
        validateOptionalPrice(unitPriceOverride);

        try (Connection conn = db.openSessionConnection(session)) {
            executeAddPartOnConnection(conn, orderId, sparePartId, validQty, unitPriceOverride);
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void updateOrderPartLine(UserSession session, int ospId, int quantity, BigDecimal unitPrice) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(ospId, "Запчасть в заказе");
        short validQty = requireValidQuantity(quantity);
        BigDecimal validPrice = requireNonNegativePrice(unitPrice);

        // order_id и spare_part_id неизменяемы для корректного пересчёта складского остатка
        String sql = """
                UPDATE public.order_spare_parts
                SET quantity = ?, unit_price = ?
                WHERE osp_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, validQty, Types.SMALLINT);
            ps.setBigDecimal(2, validPrice);
            ps.setInt(3, ospId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Позиция запчасти в заказе не найдена. Обновите карточку заказа.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void removeOrderPartLine(UserSession session, int ospId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(ospId, "Запчасть в заказе");
        String sql = "DELETE FROM public.order_spare_parts WHERE osp_id = ?";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, ospId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Позиция запчасти в заказе не найдена. Обновите карточку заказа.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    // -------------------------------------------------------------------------
    // Закрытие (оплата) и комплексное оформление заказа
    // -------------------------------------------------------------------------

    public void closeOrder(UserSession session, int orderId, String defects) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(orderId, "Заказ");
        String cleanDefects = ErrorTranslator.trimToNullMaxLength(defects, 40, "Выявленные неисправности");

        String sql = "CALL public.sp_close_order(?, ?)";
        try (Connection conn = db.openSessionConnection(session);
             CallableStatement cs = conn.prepareCall(sql)) {
            cs.setInt(1, orderId);
            setNullableString(cs, 2, cleanDefects);
            cs.execute();
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public SavepointCheckoutResult complexOrderCheckoutWithSavepoint(
            UserSession session,
            int carId,
            int workerId,
            String reason,
            String accountNo,
            int serviceId,
            int serviceQty,
            Integer sparePartIdOrNull,
            int partQty,
            boolean rollbackPartOnErrorOrRefusal,
            boolean simulateRefusalAfterPart
    ) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(carId, "Автомобиль");
        requirePositiveId(workerId, "Мастер");
        String cleanReason = ErrorTranslator.requireNonBlankMaxLength(reason, 40, "Причина обращения");
        String cleanAccountNo = ErrorTranslator.trimToNullMaxLength(accountNo, 20, "Номер счёта");
        requirePositiveId(serviceId, "Услуга");
        short validServiceQty = requireValidQuantity(serviceQty);

        short validPartQty = 1;
        if (sparePartIdOrNull != null) {
            requirePositiveId(sparePartIdOrNull, "Запчасть");
            validPartQty = requireValidQuantity(partQty);
        }

        Connection conn = null;
        try {
            conn = db.openSessionConnection(session);
            conn.setAutoCommit(false);

            int orderId = executeCreateOrderOnConnection(conn, carId, workerId, cleanReason, cleanAccountNo);
            executeAddServiceOnConnection(conn, orderId, serviceId, validServiceQty, null);
            boolean serviceAdded = true;

            Savepoint partStepSavepoint = conn.setSavepoint("sp_part_step");
            boolean partAdded = false;
            boolean partRolledBack = false;
            String partNote = null;

            if (sparePartIdOrNull != null) {
                try {
                    executeAddPartOnConnection(conn, orderId, sparePartIdOrNull, validPartQty, null);
                    if (simulateRefusalAfterPart) {
                        conn.rollback(partStepSavepoint);
                        partRolledBack = true;
                        partNote = "клиент отказался от установки запчасти; заказ и услуга сохранены";
                    } else {
                        partAdded = true;
                        conn.releaseSavepoint(partStepSavepoint);
                    }
                } catch (SQLException partEx) {
                    if (rollbackPartOnErrorOrRefusal) {
                        conn.rollback(partStepSavepoint);
                        partRolledBack = true;
                        partNote = ErrorTranslator.translate(partEx);
                    } else {
                        throw partEx;
                    }
                }
            } else {
                conn.releaseSavepoint(partStepSavepoint);
            }

            BigDecimal finalTotalCost = fetchOrderTotalCostOnConnection(conn, orderId);
            conn.commit();

            String summaryMessage;
            if (partAdded) {
                summaryMessage = "Заказ №" + orderId + " оформлен: услуга и запчасть успешно включены. Итоговая сумма: "
                        + finalTotalCost + " руб.";
            } else if (partRolledBack) {
                summaryMessage = "Заказ №" + orderId + " оформлен без запчасти (" + partNote
                        + "). Итоговая сумма: " + finalTotalCost + " руб.";
            } else {
                summaryMessage = "Заказ №" + orderId + " оформлен с выбранной услугой. Итоговая сумма: "
                        + finalTotalCost + " руб.";
            }

            return new SavepointCheckoutResult(
                    orderId,
                    serviceAdded,
                    partAdded,
                    partRolledBack,
                    false,
                    finalTotalCost,
                    summaryMessage
            );
        } catch (SQLException ex) {
            DbConnectionManager.rollbackQuietly(conn);
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        } catch (RuntimeException ex) {
            DbConnectionManager.rollbackQuietly(conn);
            throw ex;
        } finally {
            if (conn != null) {
                try {
                    if (!conn.isClosed() && !conn.getAutoCommit()) {
                        conn.setAutoCommit(true);
                    }
                } catch (SQLException ignored) {
                    // Игнорируем ошибку восстановления режима автофиксации перед закрытием
                }
                DbConnectionManager.closeQuietly(conn);
            }
        }
    }

    private static int executeCreateOrderOnConnection(
            Connection conn,
            int carId,
            int workerId,
            String reason,
            String accountNo
    ) throws SQLException {
        try (CallableStatement cs = conn.prepareCall("CALL public.sp_create_order(?, ?, ?, ?)")) {
            cs.setInt(1, carId);
            cs.setInt(2, workerId);
            cs.setString(3, reason);
            setNullableString(cs, 4, accountNo);
            cs.execute();
        }
        String currvalSql = "SELECT currval(pg_get_serial_sequence('public.service_orders','order_id'))";
        try (PreparedStatement ps = conn.prepareStatement(currvalSql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return rs.getInt(1);
            }
            throw new TranslatedException("Не удалось получить номер созданного заказа.");
        }
    }

    private static void executeAddServiceOnConnection(
            Connection conn,
            int orderId,
            int serviceId,
            short quantity,
            BigDecimal unitPriceOverride
    ) throws SQLException {
        try (CallableStatement cs = conn.prepareCall("CALL public.sp_add_service_to_order(?, ?, ?, ?)")) {
            cs.setInt(1, orderId);
            cs.setInt(2, serviceId);
            cs.setObject(3, quantity, Types.SMALLINT);
            if (unitPriceOverride == null) {
                cs.setNull(4, Types.NUMERIC);
            } else {
                cs.setBigDecimal(4, unitPriceOverride);
            }
            cs.execute();
        }
    }

    private static void executeAddPartOnConnection(
            Connection conn,
            int orderId,
            int sparePartId,
            short quantity,
            BigDecimal unitPriceOverride
    ) throws SQLException {
        try (CallableStatement cs = conn.prepareCall("CALL public.sp_add_part_to_order(?, ?, ?, ?)")) {
            cs.setInt(1, orderId);
            cs.setInt(2, sparePartId);
            cs.setObject(3, quantity, Types.SMALLINT);
            if (unitPriceOverride == null) {
                cs.setNull(4, Types.NUMERIC);
            } else {
                cs.setBigDecimal(4, unitPriceOverride);
            }
            cs.execute();
        }
    }

    private static BigDecimal fetchOrderTotalCostOnConnection(Connection conn, int orderId) throws SQLException {
        String sql = "SELECT total_cost FROM public.service_orders WHERE order_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return ReportRepository.nonNullMoney(rs.getBigDecimal(1));
                }
                return BigDecimal.ZERO;
            }
        }
    }

    private static short requireValidQuantity(int quantity) {
        if (quantity <= 0 || quantity > Short.MAX_VALUE) {
            throw new ValidationException("Количество должно быть от 1 до " + Short.MAX_VALUE + ".");
        }
        return (short) quantity;
    }

    private static void validateOptionalPrice(BigDecimal price) {
        if (price != null && price.compareTo(BigDecimal.ZERO) < 0) {
            throw new ValidationException("Цена не может быть отрицательной.");
        }
    }

    private static BigDecimal requireNonNegativePrice(BigDecimal price) {
        if (price == null) {
            throw new ValidationException("Поле «Цена» обязательно для заполнения.");
        }
        if (price.compareTo(BigDecimal.ZERO) < 0) {
            throw new ValidationException("Цена не может быть отрицательной.");
        }
        return price;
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
