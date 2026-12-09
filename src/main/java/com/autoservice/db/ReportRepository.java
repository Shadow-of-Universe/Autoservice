package com.autoservice.db;

import com.autoservice.db.ErrorTranslator.TranslatedException;
import com.autoservice.model.DomainModels.CarLedgerHistoryView;
import com.autoservice.model.DomainModels.ClientWithCardView;
import com.autoservice.model.DomainModels.OrderFullView;
import com.autoservice.model.DomainModels.OrderPartDetailView;
import com.autoservice.model.DomainModels.OrderServiceDetailView;
import com.autoservice.model.DomainModels.UnpaidOrderView;
import com.autoservice.model.DomainModels.WorkerStatsView;
import com.autoservice.model.UserSession;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Репозиторий аналитических отчётов и сводных выборок.
 */
public final class ReportRepository {

    private final DbConnectionManager db;

    public ReportRepository(DbConnectionManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    public List<OrderFullView> getOrdersFull(UserSession session, String searchFilter, Boolean paymentFilter) {
        Objects.requireNonNull(session, "session");
        String cleanSearch = ErrorTranslator.trimToNull(searchFilter);

        StringBuilder sql = new StringBuilder("""
                SELECT order_id, account_no, service_date, reason, defects, total_cost, payment_state,
                       car_number, car_mark, manufacture_year, ledger_no,
                       client_id, client_name, client_last_name, client_first_name, client_middle_name,
                       client_phone, is_regular,
                       worker_id, worker_fio, worker_last_name, worker_first_name, worker_middle_name,
                       worker_position, worker_experience,
                       card_id, card_no, card_holder, card_discount, card_start
                FROM public.v_orders_full
                """);

        List<Object> params = new ArrayList<>();
        List<String> conditions = new ArrayList<>();
        if (paymentFilter != null) {
            conditions.add("payment_state = ?");
            params.add(paymentFilter);
        }
        if (cleanSearch != null) {
            conditions.add("""
                    (CAST(order_id AS text) ILIKE ?
                     OR COALESCE(account_no, '') ILIKE ?
                     OR reason ILIKE ?
                     OR COALESCE(defects, '') ILIKE ?
                     OR car_number ILIKE ?
                     OR car_mark ILIKE ?
                     OR client_name ILIKE ?
                     OR worker_fio ILIKE ?)
                    """);
            String pattern = "%" + cleanSearch + "%";
            for (int i = 0; i < 8; i++) {
                params.add(pattern);
            }
        }
        if (!conditions.isEmpty()) {
            sql.append(" WHERE ").append(String.join(" AND ", conditions));
        }
        sql.append(" ORDER BY order_id DESC");

        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            bindParams(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                List<OrderFullView> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(mapOrderFullView(rs));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public List<OrderServiceDetailView> getOrderServicesDetail(UserSession session, Integer orderIdOrNull) {
        Objects.requireNonNull(session, "session");
        StringBuilder sql = new StringBuilder("""
                SELECT order_id, account_no, service_date, car_number, car_mark, client_name,
                       service_name, service_type, service_quantity, service_price, line_total
                FROM public.v_order_services_detail
                """);
        if (orderIdOrNull != null) {
            sql.append(" WHERE order_id = ?");
        }
        sql.append(" ORDER BY order_id DESC, service_name");

        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            if (orderIdOrNull != null) {
                ps.setInt(1, orderIdOrNull);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<OrderServiceDetailView> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new OrderServiceDetailView(
                            rs.getInt("order_id"),
                            rs.getString("account_no"),
                            toLocalDateTime(rs.getTimestamp("service_date")),
                            rs.getString("car_number"),
                            rs.getString("car_mark"),
                            rs.getString("client_name"),
                            rs.getString("service_name"),
                            rs.getString("service_type"),
                            rs.getInt("service_quantity"),
                            nonNullMoney(rs.getBigDecimal("service_price")),
                            nonNullMoney(rs.getBigDecimal("line_total"))
                    ));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public List<OrderPartDetailView> getOrderPartsDetail(UserSession session, Integer orderIdOrNull) {
        Objects.requireNonNull(session, "session");
        StringBuilder sql = new StringBuilder("""
                SELECT order_id, account_no, service_date, car_number, car_mark, client_name,
                       spare_part_id, spare_part_name, quantity, part_price, line_total
                FROM public.v_order_parts_detail
                """);
        if (orderIdOrNull != null) {
            sql.append(" WHERE order_id = ?");
        }
        sql.append(" ORDER BY order_id DESC, spare_part_name");

        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            if (orderIdOrNull != null) {
                ps.setInt(1, orderIdOrNull);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<OrderPartDetailView> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new OrderPartDetailView(
                            rs.getInt("order_id"),
                            rs.getString("account_no"),
                            toLocalDateTime(rs.getTimestamp("service_date")),
                            rs.getString("car_number"),
                            rs.getString("car_mark"),
                            rs.getString("client_name"),
                            rs.getInt("spare_part_id"),
                            rs.getString("spare_part_name"),
                            rs.getInt("quantity"),
                            nonNullMoney(rs.getBigDecimal("part_price")),
                            nonNullMoney(rs.getBigDecimal("line_total"))
                    ));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public List<WorkerStatsView> getWorkerStats(UserSession session) {
        Objects.requireNonNull(session, "session");
        String sql = """
                SELECT worker_id, worker_fio, position, experience, is_active,
                       total_orders, paid_orders, open_orders, total_revenue
                FROM public.v_worker_stats
                ORDER BY total_revenue DESC, total_orders DESC, worker_fio
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<WorkerStatsView> result = new ArrayList<>();
            while (rs.next()) {
                result.add(new WorkerStatsView(
                        rs.getInt("worker_id"),
                        rs.getString("worker_fio"),
                        rs.getString("position"),
                        rs.getString("experience"),
                        rs.getBoolean("is_active"),
                        rs.getLong("total_orders"),
                        rs.getLong("paid_orders"),
                        rs.getLong("open_orders"),
                        nonNullMoney(rs.getBigDecimal("total_revenue"))
                ));
            }
            return result;
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public List<UnpaidOrderView> getUnpaidOrders(UserSession session) {
        Objects.requireNonNull(session, "session");
        String sql = """
                SELECT order_id, account_no, service_date, reason, total_cost,
                       client_name, client_phone, car_number, car_mark, worker_fio, days_overdue
                FROM public.v_unpaid_orders
                ORDER BY days_overdue DESC, order_id DESC
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<UnpaidOrderView> result = new ArrayList<>();
            while (rs.next()) {
                result.add(new UnpaidOrderView(
                        rs.getInt("order_id"),
                        rs.getString("account_no"),
                        toLocalDateTime(rs.getTimestamp("service_date")),
                        rs.getString("reason"),
                        nonNullMoney(rs.getBigDecimal("total_cost")),
                        rs.getString("client_name"),
                        rs.getString("client_phone"),
                        rs.getString("car_number"),
                        rs.getString("car_mark"),
                        rs.getString("worker_fio"),
                        rs.getInt("days_overdue")
                ));
            }
            return result;
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public List<CarLedgerHistoryView> getCarLedgerHistory(UserSession session, String carNumberOrLedgerFilter) {
        Objects.requireNonNull(session, "session");
        String cleanFilter = ErrorTranslator.trimToNull(carNumberOrLedgerFilter);

        StringBuilder sql = new StringBuilder("""
                SELECT ledger_no, car_number, car_mark, manufacture_year, client_name,
                       card_no, discount_pct, order_id, service_date, reason, defects,
                       total_cost, payment_state, worker_fio
                FROM public.v_car_ledger_history
                """);
        if (cleanFilter != null) {
            sql.append("""
                     WHERE car_number ILIKE ?
                        OR CAST(ledger_no AS text) ILIKE ?
                        OR car_mark ILIKE ?
                        OR client_name ILIKE ?
                    """);
        }
        sql.append(" ORDER BY ledger_no, service_date DESC NULLS LAST, order_id DESC NULLS LAST");

        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            if (cleanFilter != null) {
                String pattern = "%" + cleanFilter + "%";
                for (int i = 1; i <= 4; i++) {
                    ps.setString(i, pattern);
                }
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<CarLedgerHistoryView> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new CarLedgerHistoryView(
                            rs.getInt("ledger_no"),
                            rs.getString("car_number"),
                            rs.getString("car_mark"),
                            rs.getInt("manufacture_year"),
                            rs.getString("client_name"),
                            getNullableInt(rs, "card_no"),
                            rs.getBigDecimal("discount_pct"),
                            getNullableInt(rs, "order_id"),
                            toLocalDateTime(rs.getTimestamp("service_date")),
                            rs.getString("reason"),
                            rs.getString("defects"),
                            rs.getBigDecimal("total_cost"),
                            getNullableBoolean(rs, "payment_state"),
                            rs.getString("worker_fio")
                    ));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public List<ClientWithCardView> getClientsWithCards(UserSession session, String searchFilter) {
        Objects.requireNonNull(session, "session");
        String cleanFilter = ErrorTranslator.trimToNull(searchFilter);

        StringBuilder sql = new StringBuilder("""
                SELECT client_id, last_name, first_name, middle_name, client_name, phone,
                       is_regular, card_id, card_no, discount_pct, card_start, cars_count
                FROM public.v_clients_with_cards
                """);
        if (cleanFilter != null) {
            sql.append("""
                     WHERE client_name ILIKE ?
                        OR COALESCE(phone, '') ILIKE ?
                        OR COALESCE(CAST(card_no AS text), '') ILIKE ?
                    """);
        }
        sql.append(" ORDER BY client_name, client_id");

        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            if (cleanFilter != null) {
                String pattern = "%" + cleanFilter + "%";
                ps.setString(1, pattern);
                ps.setString(2, pattern);
                ps.setString(3, pattern);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<ClientWithCardView> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new ClientWithCardView(
                            rs.getInt("client_id"),
                            rs.getString("last_name"),
                            rs.getString("first_name"),
                            rs.getString("middle_name"),
                            rs.getString("client_name"),
                            rs.getString("phone"),
                            rs.getBoolean("is_regular"),
                            getNullableInt(rs, "card_id"),
                            getNullableInt(rs, "card_no"),
                            rs.getBigDecimal("discount_pct"),
                            toLocalDate(rs.getDate("card_start")),
                            rs.getLong("cars_count")
                    ));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    static OrderFullView mapOrderFullView(ResultSet rs) throws SQLException {
        return new OrderFullView(
                rs.getInt("order_id"),
                rs.getString("account_no"),
                toLocalDateTime(rs.getTimestamp("service_date")),
                rs.getString("reason"),
                rs.getString("defects"),
                nonNullMoney(rs.getBigDecimal("total_cost")),
                rs.getBoolean("payment_state"),
                rs.getString("car_number"),
                rs.getString("car_mark"),
                rs.getInt("manufacture_year"),
                rs.getInt("ledger_no"),
                rs.getInt("client_id"),
                rs.getString("client_name"),
                rs.getString("client_last_name"),
                rs.getString("client_first_name"),
                rs.getString("client_middle_name"),
                rs.getString("client_phone"),
                rs.getBoolean("is_regular"),
                rs.getInt("worker_id"),
                rs.getString("worker_fio"),
                rs.getString("worker_last_name"),
                rs.getString("worker_first_name"),
                rs.getString("worker_middle_name"),
                rs.getString("worker_position"),
                rs.getString("worker_experience"),
                getNullableInt(rs, "card_id"),
                getNullableInt(rs, "card_no"),
                rs.getString("card_holder"),
                rs.getBigDecimal("card_discount"),
                toLocalDate(rs.getDate("card_start"))
        );
    }

    static void bindParams(PreparedStatement ps, List<Object> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) {
            ps.setObject(i + 1, params.get(i));
        }
    }

    static LocalDateTime toLocalDateTime(Timestamp ts) {
        return ts == null ? null : ts.toLocalDateTime();
    }

    static LocalDate toLocalDate(Date d) {
        return d == null ? null : d.toLocalDate();
    }

    static Integer getNullableInt(ResultSet rs, String col) throws SQLException {
        int val = rs.getInt(col);
        return rs.wasNull() ? null : val;
    }

    static Boolean getNullableBoolean(ResultSet rs, String col) throws SQLException {
        boolean val = rs.getBoolean(col);
        return rs.wasNull() ? null : val;
    }

    static BigDecimal nonNullMoney(BigDecimal val) {
        return val == null ? BigDecimal.ZERO : val;
    }
}
