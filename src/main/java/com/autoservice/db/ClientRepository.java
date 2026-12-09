package com.autoservice.db;

import com.autoservice.db.ErrorTranslator.TranslatedException;
import com.autoservice.db.ErrorTranslator.ValidationException;
import com.autoservice.model.DomainModels.Car;
import com.autoservice.model.DomainModels.Client;
import com.autoservice.model.UserSession;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Репозиторий для работы с клиентами и их автомобилями.
 */
public final class ClientRepository {

    public record CarWithClient(
            Car car,
            String clientFullName
    ) {
    }

    private final DbConnectionManager db;

    public ClientRepository(DbConnectionManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    // -------------------------------------------------------------------------
    // Клиенты (public.clients)
    // -------------------------------------------------------------------------

    public List<Client> listClients(UserSession session, String searchFilter) {
        Objects.requireNonNull(session, "session");
        String cleanSearch = ErrorTranslator.trimToNull(searchFilter);

        StringBuilder sql = new StringBuilder("""
                SELECT client_id, last_name, first_name, middle_name, phone, email, is_regular, created_at
                FROM public.clients
                """);
        if (cleanSearch != null) {
            sql.append("""
                     WHERE last_name ILIKE ?
                        OR first_name ILIKE ?
                        OR COALESCE(middle_name, '') ILIKE ?
                        OR COALESCE(phone, '') ILIKE ?
                        OR COALESCE(email, '') ILIKE ?
                        OR CAST(client_id AS text) ILIKE ?
                    """);
        }
        sql.append(" ORDER BY last_name, first_name, client_id");

        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            if (cleanSearch != null) {
                String pattern = "%" + cleanSearch + "%";
                for (int i = 1; i <= 6; i++) {
                    ps.setString(i, pattern);
                }
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<Client> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(mapClient(rs));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public Optional<Client> getClientById(UserSession session, int clientId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(clientId, "Клиент");
        String sql = """
                SELECT client_id, last_name, first_name, middle_name, phone, email, is_regular, created_at
                FROM public.clients
                WHERE client_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, clientId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapClient(rs)) : Optional.empty();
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
                if (rs.next()) {
                    return rs.getString(1);
                }
                return null;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public int createClient(
            UserSession session,
            String lastName,
            String firstName,
            String middleName,
            String phone,
            String email,
            boolean regular
    ) {
        Objects.requireNonNull(session, "session");
        String cleanLast = ErrorTranslator.requireNonBlankMaxLength(lastName, 40, "Фамилия");
        String cleanFirst = ErrorTranslator.requireNonBlankMaxLength(firstName, 40, "Имя");
        String cleanMiddle = ErrorTranslator.trimToNullMaxLength(middleName, 40, "Отчество");
        String cleanPhone = ErrorTranslator.trimToNullMaxLength(phone, 20, "Телефон");
        String cleanEmail = ErrorTranslator.trimToNullMaxLength(email, 100, "Электронная почта");

        String sql = """
                INSERT INTO public.clients (last_name, first_name, middle_name, phone, email, is_regular)
                VALUES (?, ?, ?, ?, ?, ?)
                RETURNING client_id
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, cleanLast);
            ps.setString(2, cleanFirst);
            setNullableString(ps, 3, cleanMiddle);
            setNullableString(ps, 4, cleanPhone);
            setNullableString(ps, 5, cleanEmail);
            ps.setBoolean(6, regular);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
                throw new TranslatedException("Не удалось сохранить клиента.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void updateClient(
            UserSession session,
            int clientId,
            String lastName,
            String firstName,
            String middleName,
            String phone,
            String email,
            boolean regular
    ) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(clientId, "Клиент");
        String cleanLast = ErrorTranslator.requireNonBlankMaxLength(lastName, 40, "Фамилия");
        String cleanFirst = ErrorTranslator.requireNonBlankMaxLength(firstName, 40, "Имя");
        String cleanMiddle = ErrorTranslator.trimToNullMaxLength(middleName, 40, "Отчество");
        String cleanPhone = ErrorTranslator.trimToNullMaxLength(phone, 20, "Телефон");
        String cleanEmail = ErrorTranslator.trimToNullMaxLength(email, 100, "Электронная почта");

        String sql = """
                UPDATE public.clients
                SET last_name = ?, first_name = ?, middle_name = ?, phone = ?, email = ?, is_regular = ?
                WHERE client_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, cleanLast);
            ps.setString(2, cleanFirst);
            setNullableString(ps, 3, cleanMiddle);
            setNullableString(ps, 4, cleanPhone);
            setNullableString(ps, 5, cleanEmail);
            ps.setBoolean(6, regular);
            ps.setInt(7, clientId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Клиент не найден. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void deleteClient(UserSession session, int clientId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(clientId, "Клиент");
        String sql = "DELETE FROM public.clients WHERE client_id = ?";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, clientId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Клиент не найден. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    // -------------------------------------------------------------------------
    // Автомобили (public.cars)
    // -------------------------------------------------------------------------

    public List<Car> listCars(UserSession session, String searchFilter) {
        List<CarWithClient> items = listCarsWithClient(session, searchFilter);
        List<Car> cars = new ArrayList<>(items.size());
        for (CarWithClient item : items) {
            cars.add(item.car());
        }
        return cars;
    }

    public List<CarWithClient> listCarsWithClient(UserSession session, String searchFilter) {
        Objects.requireNonNull(session, "session");
        String cleanSearch = ErrorTranslator.trimToNull(searchFilter);

        StringBuilder sql = new StringBuilder("""
                SELECT c.car_id, c.client_id, c.car_number, c.car_mark, c.manufacture_year,
                       c.car_comment, c.ledger_no,
                       public.fn_client_fullname(c.client_id) AS client_full_name
                FROM public.cars c
                """);
        if (cleanSearch != null) {
            sql.append("""
                     WHERE c.car_number ILIKE ?
                        OR c.car_mark ILIKE ?
                        OR COALESCE(c.car_comment, '') ILIKE ?
                        OR CAST(c.ledger_no AS text) ILIKE ?
                        OR COALESCE(public.fn_client_fullname(c.client_id), '') ILIKE ?
                    """);
        }
        sql.append(" ORDER BY c.car_number, c.car_id");

        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            if (cleanSearch != null) {
                String pattern = "%" + cleanSearch + "%";
                for (int i = 1; i <= 5; i++) {
                    ps.setString(i, pattern);
                }
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<CarWithClient> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new CarWithClient(
                            mapCar(rs),
                            rs.getString("client_full_name")
                    ));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public List<Car> listCarsByClient(UserSession session, int clientId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(clientId, "Клиент");
        String sql = """
                SELECT car_id, client_id, car_number, car_mark, manufacture_year, car_comment, ledger_no
                FROM public.cars
                WHERE client_id = ?
                ORDER BY car_number, car_id
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, clientId);
            try (ResultSet rs = ps.executeQuery()) {
                List<Car> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(mapCar(rs));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public Optional<Car> getCarById(UserSession session, int carId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(carId, "Автомобиль");
        String sql = """
                SELECT car_id, client_id, car_number, car_mark, manufacture_year, car_comment, ledger_no
                FROM public.cars
                WHERE car_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, carId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapCar(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public int createCar(
            UserSession session,
            int clientId,
            String carNumber,
            String carMark,
            int manufactureYear,
            String carComment,
            int ledgerNo
    ) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(clientId, "Клиент");
        String cleanNumber = ErrorTranslator.requireNonBlankMaxLength(carNumber, 10, "Госномер");
        String cleanMark = ErrorTranslator.requireNonBlankMaxLength(carMark, 20, "Марка автомобиля");
        validateManufactureYear(manufactureYear);
        String cleanComment = ErrorTranslator.trimToNullMaxLength(carComment, 200, "Комментарий");
        if (ledgerNo <= 0) {
            throw new ValidationException("Номер учётной книжки должен быть положительным числом.");
        }

        String sql = """
                INSERT INTO public.cars (client_id, car_number, car_mark, manufacture_year, car_comment, ledger_no)
                VALUES (?, ?, ?, ?, ?, ?)
                RETURNING car_id
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, clientId);
            ps.setString(2, cleanNumber);
            ps.setString(3, cleanMark);
            ps.setInt(4, manufactureYear);
            setNullableString(ps, 5, cleanComment);
            ps.setInt(6, ledgerNo);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
                throw new TranslatedException("Не удалось сохранить автомобиль.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void updateCar(
            UserSession session,
            int carId,
            int clientId,
            String carNumber,
            String carMark,
            int manufactureYear,
            String carComment,
            int ledgerNo
    ) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(carId, "Автомобиль");
        requirePositiveId(clientId, "Клиент");
        String cleanNumber = ErrorTranslator.requireNonBlankMaxLength(carNumber, 10, "Госномер");
        String cleanMark = ErrorTranslator.requireNonBlankMaxLength(carMark, 20, "Марка автомобиля");
        validateManufactureYear(manufactureYear);
        String cleanComment = ErrorTranslator.trimToNullMaxLength(carComment, 200, "Комментарий");
        if (ledgerNo <= 0) {
            throw new ValidationException("Номер учётной книжки должен быть положительным числом.");
        }

        String sql = """
                UPDATE public.cars
                SET client_id = ?, car_number = ?, car_mark = ?, manufacture_year = ?, car_comment = ?, ledger_no = ?
                WHERE car_id = ?
                """;
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, clientId);
            ps.setString(2, cleanNumber);
            ps.setString(3, cleanMark);
            ps.setInt(4, manufactureYear);
            setNullableString(ps, 5, cleanComment);
            ps.setInt(6, ledgerNo);
            ps.setInt(7, carId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Автомобиль не найден. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    public void deleteCar(UserSession session, int carId) {
        Objects.requireNonNull(session, "session");
        requirePositiveId(carId, "Автомобиль");
        String sql = "DELETE FROM public.cars WHERE car_id = ?";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, carId);
            if (ps.executeUpdate() == 0) {
                throw new TranslatedException("Автомобиль не найден. Обновите список и повторите попытку.");
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    private static Client mapClient(ResultSet rs) throws SQLException {
        return new Client(
                rs.getInt("client_id"),
                rs.getString("last_name"),
                rs.getString("first_name"),
                rs.getString("middle_name"),
                rs.getString("phone"),
                rs.getString("email"),
                rs.getBoolean("is_regular"),
                ReportRepository.toLocalDateTime(rs.getTimestamp("created_at"))
        );
    }

    private static Car mapCar(ResultSet rs) throws SQLException {
        return new Car(
                rs.getInt("car_id"),
                rs.getInt("client_id"),
                rs.getString("car_number"),
                rs.getString("car_mark"),
                rs.getInt("manufacture_year"),
                rs.getString("car_comment"),
                rs.getInt("ledger_no")
        );
    }

    private static void validateManufactureYear(int year) {
        int currentYear = Year.now().getValue();
        if (year < 1900 || year > currentYear) {
            throw new ValidationException(
                    "Укажите корректный год выпуска автомобиля (от 1900 до " + currentYear + ").");
        }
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
