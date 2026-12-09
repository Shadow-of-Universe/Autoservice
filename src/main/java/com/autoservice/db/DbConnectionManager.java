package com.autoservice.db;

import com.autoservice.config.AppConfig;
import com.autoservice.config.AppConfig.DbCredentials;
import com.autoservice.model.UserSession;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Properties;

/**
 * Менеджер короткоживущих подключений к базе данных PostgreSQL.
 * <p>
 * Для каждого авторизованного подключения устанавливается {@code ApplicationName=AutoserviceDesktop}
 * и выполняется {@code SELECT set_config('app.username', ?, false)} для аудита действий пользователя.
 */
public final class DbConnectionManager {

    private static final String APPLICATION_NAME = "AutoserviceDesktop";
    private final AppConfig config;

    public DbConnectionManager(AppConfig config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    public AppConfig getConfig() {
        return config;
    }

    /**
     * Открывает подключение от имени служебной роли аутентификации ({@code as_auth}).
     */
    public Connection openAuthConnection() throws SQLException {
        DbCredentials creds = config.credentialsForAuth();
        return openRawConnection(config.jdbcUrl(), creds);
    }

    /**
     * Открывает подключение для авторизованной сессии с передачей {@code app.username}.
     */
    public Connection openSessionConnection(UserSession session) throws SQLException {
        Objects.requireNonNull(session, "session");
        DbCredentials creds = config.credentialsForProfile(session.profile());
        Connection conn = openRawConnection(config.jdbcUrl(), creds);
        try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.username', ?, false)")) {
            ps.setString(1, session.username());
            ps.execute();
            return conn;
        } catch (SQLException | RuntimeException ex) {
            closeQuietly(conn);
            throw ex;
        }
    }

    /**
     * Открывает подключение от имени суперпользователя к основной базе данных.
     */
    public Connection openSuperuserConnection() throws SQLException {
        return openSuperuserConnection(null);
    }

    /**
     * Открывает подключение от имени суперпользователя к указанной базе данных.
     */
    public Connection openSuperuserConnection(String databaseOverride) throws SQLException {
        DbCredentials creds = config.credentialsForSuperuser();
        return openRawConnection(config.jdbcUrl(databaseOverride), creds);
    }

    private Connection openRawConnection(String jdbcUrl, DbCredentials creds) throws SQLException {
        Properties props = new Properties();
        props.setProperty("user", creds.username());
        props.setProperty("password", creds.password());
        props.setProperty("ApplicationName", APPLICATION_NAME);
        props.setProperty("connectTimeout", "10");
        props.setProperty("socketTimeout", "60");
        return DriverManager.getConnection(jdbcUrl, props);
    }

    public static void rollbackQuietly(Connection conn) {
        if (conn == null) {
            return;
        }
        try {
            if (!conn.getAutoCommit() && !conn.isClosed()) {
                conn.rollback();
            }
        } catch (SQLException ignored) {
            // Игнорируем ошибку при аварийном откате
        }
    }

    public static void closeQuietly(AutoCloseable resource) {
        if (resource == null) {
            return;
        }
        try {
            resource.close();
        } catch (Exception ignored) {
            // Игнорируем ошибку закрытия ресурса
        }
    }
}
