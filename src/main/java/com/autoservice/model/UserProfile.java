package com.autoservice.model;

import java.util.Locale;

/**
 * Профиль доступа пользователя автосервиса.
 */
public enum UserProfile {
    ADMIN("Администратор", "as_admin"),
    OPERATOR("Оператор", "as_operator"),
    READER("Наблюдатель", "as_reader");

    private final String displayName;
    private final String dbRole;

    UserProfile(String displayName, String dbRole) {
        this.displayName = displayName;
        this.dbRole = dbRole;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDbRole() {
        return dbRole;
    }

    public boolean isAdmin() {
        return this == ADMIN;
    }

    public boolean canEditOperations() {
        return this == ADMIN || this == OPERATOR;
    }

    public static UserProfile fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Не указан профиль пользователя.");
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        for (UserProfile value : values()) {
            if (value.name().equals(normalized)) {
                return value;
            }
        }
        throw new IllegalArgumentException("Неизвестный профиль пользователя.");
    }

    public static UserProfile fromDbRole(String dbRole) {
        if (dbRole == null || dbRole.isBlank()) {
            throw new IllegalArgumentException("Не указана роль доступа.");
        }
        String normalized = dbRole.trim().toLowerCase(Locale.ROOT);
        for (UserProfile value : values()) {
            if (value.dbRole.equals(normalized)) {
                return value;
            }
        }
        throw new IllegalArgumentException("Неизвестная роль доступа.");
    }

    @Override
    public String toString() {
        return displayName;
    }
}
