package com.autoservice.model;

import java.util.Objects;

/**
 * Сессия авторизованного пользователя приложения.
 */
public record UserSession(
        int userId,
        String username,
        UserProfile profile,
        String fullName
) {
    public UserSession {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("Имя пользователя не может быть пустым.");
        }
        username = username.trim();
        Objects.requireNonNull(profile, "profile");
        fullName = (fullName == null || fullName.isBlank()) ? username : fullName.trim();
    }

    public String dbRole() {
        return profile.getDbRole();
    }

    public boolean isAdmin() {
        return profile.isAdmin();
    }

    public boolean canEditOperations() {
        return profile.canEditOperations();
    }
}
