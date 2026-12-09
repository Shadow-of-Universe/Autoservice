package com.autoservice.db;

import com.autoservice.db.ErrorTranslator.TranslatedException;
import com.autoservice.model.UserProfile;
import com.autoservice.model.UserSession;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;

/**
 * Репозиторий аутентификации и смены собственного пароля.
 */
public final class AuthRepository {

    private final DbConnectionManager db;

    public AuthRepository(DbConnectionManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    /**
     * Выполняет вход пользователя по логину и паролю.
     */
    public UserSession authenticate(String username, String password) {
        String cleanUsername = ErrorTranslator.requireNonBlank(username, "Логин");
        if (password == null || password.isEmpty()) {
            throw new ErrorTranslator.ValidationException("Поле «Пароль» обязательно для заполнения.");
        }

        String sql = "SELECT user_id, username, profile, db_role, full_name FROM app_security.verify_login(?, ?)";
        try (Connection conn = db.openAuthConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, cleanUsername);
            ps.setString(2, password);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new TranslatedException("Неверный логин или пароль, либо учётная запись отключена.");
                }
                int userId = rs.getInt("user_id");
                String dbUsername = rs.getString("username");
                UserProfile profile = UserProfile.fromCode(rs.getString("profile"));
                String fullName = rs.getString("full_name");
                return new UserSession(userId, dbUsername, profile, fullName);
            }
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }

    /**
     * Изменяет пароль текущего авторизованного пользователя.
     */
    public void changeOwnPassword(UserSession session, String oldPassword, String newPassword) {
        Objects.requireNonNull(session, "session");
        if (oldPassword == null || oldPassword.isEmpty()) {
            throw new ErrorTranslator.ValidationException("Поле «Текущий пароль» обязательно для заполнения.");
        }
        ErrorTranslator.validatePasswordPolicy(newPassword);

        String sql = "SELECT app_security.change_own_password(?, ?, ?)";
        try (Connection conn = db.openSessionConnection(session);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, session.username());
            ps.setString(2, oldPassword);
            ps.setString(3, newPassword);
            ps.execute();
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }
    }
}
