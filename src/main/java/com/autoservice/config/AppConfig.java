package com.autoservice.config;

import com.autoservice.model.UserProfile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Конфигурация приложения, загружаемая из файла {@code .env} и переменных окружения.
 */
public final class AppConfig {

    public record DbCredentials(String username, String password) {
        public DbCredentials {
            username = username == null ? "" : username;
            password = password == null ? "" : password;
        }
    }

    private final String dbHost;
    private final int dbPort;
    private final String dbName;
    private final String authUser;
    private final String authPassword;
    private final String adminUser;
    private final String adminPassword;
    private final String operatorUser;
    private final String operatorPassword;
    private final String readerUser;
    private final String readerPassword;
    private final String superuser;
    private final String superuserPassword;
    private final Path pgBin;
    private final String backupTask;
    private final Path backupsDir;
    private final Path projectDir;

    private AppConfig(
            String dbHost,
            int dbPort,
            String dbName,
            String authUser,
            String authPassword,
            String adminUser,
            String adminPassword,
            String operatorUser,
            String operatorPassword,
            String readerUser,
            String readerPassword,
            String superuser,
            String superuserPassword,
            Path pgBin,
            String backupTask,
            Path backupsDir,
            Path projectDir
    ) {
        this.dbHost = dbHost;
        this.dbPort = dbPort;
        this.dbName = dbName;
        this.authUser = authUser;
        this.authPassword = authPassword;
        this.adminUser = adminUser;
        this.adminPassword = adminPassword;
        this.operatorUser = operatorUser;
        this.operatorPassword = operatorPassword;
        this.readerUser = readerUser;
        this.readerPassword = readerPassword;
        this.superuser = superuser;
        this.superuserPassword = superuserPassword;
        this.pgBin = pgBin;
        this.backupTask = backupTask;
        this.backupsDir = backupsDir;
        this.projectDir = projectDir;
    }

    /**
     * Загружает конфигурацию относительно текущей рабочей директории (или ближайшего корня проекта с {@code .env}).
     */
    public static AppConfig load() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        Path resolved = locateProjectDir(cwd);
        return load(resolved);
    }

    /**
     * Загружает конфигурацию из указанной директории проекта.
     */
    public static AppConfig load(Path projectDir) {
        Objects.requireNonNull(projectDir, "projectDir");
        Path normalizedRoot = projectDir.toAbsolutePath().normalize();
        Map<String, String> envMap = parseDotEnv(normalizedRoot.resolve(".env"));

        String dbHost = getSetting(envMap, "DB_HOST", "127.0.0.1");
        int dbPort = parsePort(getSetting(envMap, "DB_PORT", "5432"));
        String dbName = getSetting(envMap, "DB_NAME", "autoservices_db");

        String authUser = getSetting(envMap, "DB_AUTH_USER", "as_auth");
        String authPassword = getSetting(envMap, "DB_AUTH_PASSWORD", "");
        String adminUser = getSetting(envMap, "DB_ADMIN_USER", "as_admin");
        String adminPassword = getSetting(envMap, "DB_ADMIN_PASSWORD", "");
        String operatorUser = getSetting(envMap, "DB_OPERATOR_USER", "as_operator");
        String operatorPassword = getSetting(envMap, "DB_OPERATOR_PASSWORD", "");
        String readerUser = getSetting(envMap, "DB_READER_USER", "as_reader");
        String readerPassword = getSetting(envMap, "DB_READER_PASSWORD", "");
        String superuser = getSetting(envMap, "DB_SUPERUSER", "postgres");
        String superuserPassword = getSetting(envMap, "DB_SUPERUSER_PASSWORD", "");

        Path pgBin = Path.of(getSetting(envMap, "PG_BIN", "D:\\postrg\\bin"));
        String backupTask = getSetting(envMap, "BACKUP_TASK", "AutoserviceWeeklyBackup");
        Path backupsDir = normalizedRoot.resolve("backups");

        return new AppConfig(
                dbHost,
                dbPort,
                dbName,
                authUser,
                authPassword,
                adminUser,
                adminPassword,
                operatorUser,
                operatorPassword,
                readerUser,
                readerPassword,
                superuser,
                superuserPassword,
                pgBin,
                backupTask,
                backupsDir,
                normalizedRoot
        );
    }

    private static Path locateProjectDir(Path start) {
        Path current = start;
        for (int i = 0; i < 4 && current != null; i++) {
            if (Files.isRegularFile(current.resolve(".env"))
                    || Files.isRegularFile(current.resolve("pom.xml"))) {
                return current;
            }
            current = current.getParent();
        }
        return start;
    }

    private static Map<String, String> parseDotEnv(Path envFile) {
        Map<String, String> values = new HashMap<>();
        if (!Files.isRegularFile(envFile)) {
            return values;
        }
        try {
            List<String> lines = Files.readAllLines(envFile, StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (i == 0 && !line.isEmpty() && line.charAt(0) == '\uFEFF') {
                    line = line.substring(1);
                }
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                if (line.startsWith("export ")) {
                    line = line.substring("export ".length()).trim();
                }
                int eqIdx = line.indexOf('=');
                if (eqIdx <= 0) {
                    continue;
                }
                String key = line.substring(0, eqIdx).trim().toUpperCase(Locale.ROOT);
                String rawVal = line.substring(eqIdx + 1).trim();
                String val = unquote(rawVal);
                if (!key.isEmpty()) {
                    values.put(key, val);
                }
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Не удалось прочитать файл настроек подключения.", ex);
        }
        return values;
    }

    private static String unquote(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }

    private static String getSetting(Map<String, String> envMap, String key, String fallback) {
        String sys = System.getenv(key);
        if (sys != null && !sys.isEmpty()) {
            return sys;
        }
        String fileVal = envMap.get(key.toUpperCase(Locale.ROOT));
        if (fileVal != null && !fileVal.isEmpty()) {
            return fileVal;
        }
        return fallback;
    }

    private static int parsePort(String raw) {
        try {
            int port = Integer.parseInt(raw.trim());
            return (port > 0 && port <= 65535) ? port : 5432;
        } catch (NumberFormatException ignored) {
            return 5432;
        }
    }

    public String getDbHost() {
        return dbHost;
    }

    public int getDbPort() {
        return dbPort;
    }

    public String getDbName() {
        return dbName;
    }

    public String getAuthUser() {
        return authUser;
    }

    public String getAuthPassword() {
        return authPassword;
    }

    public String getAdminUser() {
        return adminUser;
    }

    public String getAdminPassword() {
        return adminPassword;
    }

    public String getOperatorUser() {
        return operatorUser;
    }

    public String getOperatorPassword() {
        return operatorPassword;
    }

    public String getReaderUser() {
        return readerUser;
    }

    public String getReaderPassword() {
        return readerPassword;
    }

    public String getSuperuser() {
        return superuser;
    }

    public String getSuperuserPassword() {
        return superuserPassword;
    }

    public Path getPgBin() {
        return pgBin;
    }

    public String getBackupTask() {
        return backupTask;
    }

    public Path getBackupsDir() {
        return backupsDir;
    }

    public Path getProjectDir() {
        return projectDir;
    }

    public String jdbcUrl() {
        return jdbcUrl(null);
    }

    public String jdbcUrl(String databaseOverride) {
        String targetDb = (databaseOverride == null || databaseOverride.isBlank())
                ? dbName
                : databaseOverride.trim();
        return "jdbc:postgresql://" + dbHost + ":" + dbPort + "/" + targetDb;
    }

    public DbCredentials credentialsForAuth() {
        return new DbCredentials(authUser, authPassword);
    }

    public DbCredentials credentialsForProfile(UserProfile profile) {
        Objects.requireNonNull(profile, "profile");
        return switch (profile) {
            case ADMIN -> new DbCredentials(adminUser, adminPassword);
            case OPERATOR -> new DbCredentials(operatorUser, operatorPassword);
            case READER -> new DbCredentials(readerUser, readerPassword);
        };
    }

    public DbCredentials credentialsForSuperuser() {
        return new DbCredentials(superuser, superuserPassword);
    }
}
