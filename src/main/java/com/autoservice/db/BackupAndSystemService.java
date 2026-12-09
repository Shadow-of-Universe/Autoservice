package com.autoservice.db;

import com.autoservice.config.AppConfig;
import com.autoservice.db.ErrorTranslator.TranslatedException;
import com.autoservice.db.ErrorTranslator.ValidationException;
import com.autoservice.model.DomainModels.ActiveSessionInfo;
import com.autoservice.model.DomainModels.BackupFileInfo;
import com.autoservice.model.DomainModels.DockerContainerInfo;
import com.autoservice.model.DomainModels.ReplicationStatusInfo;
import com.autoservice.model.DomainModels.ScheduleInfo;
import com.autoservice.model.DomainModels.SystemStatusInfo;
import com.autoservice.model.DomainModels.TableSizeInfo;
import com.autoservice.model.UserSession;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Сервис резервного копирования, управления расписанием и мониторинга состояния системы.
 */
public final class BackupAndSystemService {

    private static final Pattern SAFE_DUMP_NAME_PATTERN = Pattern.compile("^[A-Za-z0-9._-]+\\.dump$");
    private static final Pattern SAFE_TASK_NAME_PATTERN = Pattern.compile("^[A-Za-z0-9._-]+$");
    private static final Pattern TIME_HH_MM_PATTERN = Pattern.compile("^([01][0-9]|2[0-3]):[0-5][0-9]$");
    private static final Pattern START_BOUNDARY_TIME_PATTERN = Pattern.compile("T(\\d{2}:\\d{2})");
    private static final Pattern TEMP_DB_NAME_PATTERN = Pattern.compile("^autoservices_restore_verify_[0-9_]+$");

    private static final DateTimeFormatter STAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final DateTimeFormatter TEMP_DB_STAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS");

    private static final Map<String, String> DAY_ALIASES = createDayAliases();
    private static final Map<String, String> DAY_RU_LABELS = createDayRuLabels();
    private static final Map<String, String> TABLE_BUSINESS_NAMES = createTableBusinessNames();

    private final AppConfig config;
    private final DbConnectionManager db;

    public BackupAndSystemService(AppConfig config, DbConnectionManager db) {
        this.config = Objects.requireNonNull(config, "config");
        this.db = Objects.requireNonNull(db, "db");
    }

    // -------------------------------------------------------------------------
    // Резервные копии
    // -------------------------------------------------------------------------

    public List<BackupFileInfo> listBackups() {
        Path backupsDir = ensureBackupsDir();
        List<BackupFileInfo> items = new ArrayList<>();
        try (Stream<Path> stream = Files.list(backupsDir)) {
            List<Path> dumpFiles = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".dump"))
                    .toList();

            for (Path dumpPath : dumpFiles) {
                String fileName = dumpPath.getFileName().toString();
                long sizeBytes = Files.size(dumpPath);
                LocalDateTime modifiedAt = LocalDateTime.ofInstant(
                        Files.getLastModifiedTime(dumpPath).toInstant(),
                        ZoneId.systemDefault()
                );
                String sha256 = readSha256File(dumpPath.resolveSibling(fileName + ".sha256"));
                items.add(new BackupFileInfo(fileName, dumpPath, sizeBytes, modifiedAt, sha256));
            }
            items.sort(Comparator.comparing(BackupFileInfo::modifiedAt).reversed());
            return items;
        } catch (IOException ex) {
            throw new TranslatedException("Не удалось прочитать список резервных копий.", ex);
        }
    }

    public BackupFileInfo createBackup() {
        Path backupsDir = ensureBackupsDir();
        Path pgDumpExe = resolvePgTool("pg_dump.exe");
        Path pgRestoreExe = resolvePgTool("pg_restore.exe");

        String stamp = LocalDateTime.now().format(STAMP_FORMATTER);
        String fileName = config.getDbName() + "_" + stamp + ".dump";
        Path dumpPath = backupsDir.resolve(fileName);
        if (Files.exists(dumpPath)) {
            fileName = config.getDbName() + "_" + LocalDateTime.now().format(TEMP_DB_STAMP_FORMATTER) + ".dump";
            dumpPath = backupsDir.resolve(fileName);
        }

        Map<String, String> env = pgToolEnvironment();

        ProcessResult dumpResult = runProcess(
                List.of(
                        pgDumpExe.toString(),
                        "-U", config.getSuperuser(),
                        "-h", config.getDbHost(),
                        "-p", String.valueOf(config.getDbPort()),
                        "-d", config.getDbName(),
                        "-F", "c",
                        "-f", dumpPath.toString()
                ),
                env,
                180
        );

        if (dumpResult.exitCode() != 0 || !Files.isRegularFile(dumpPath)) {
            deleteQuietly(dumpPath);
            throw new TranslatedException("Не удалось создать резервную копию базы данных.");
        }

        ProcessResult listResult = runProcess(
                List.of(pgRestoreExe.toString(), "--list", dumpPath.toString()),
                env,
                60
        );

        if (listResult.exitCode() != 0) {
            deleteQuietly(dumpPath);
            throw new TranslatedException("Созданная резервная копия не прошла проверку целостности.");
        }

        try {
            String sha256 = computeSha256(dumpPath);
            Path shaPath = dumpPath.resolveSibling(fileName + ".sha256");
            Files.writeString(shaPath, sha256 + "  " + fileName + System.lineSeparator(), StandardCharsets.UTF_8);

            long sizeBytes = Files.size(dumpPath);
            LocalDateTime modifiedAt = LocalDateTime.ofInstant(
                    Files.getLastModifiedTime(dumpPath).toInstant(),
                    ZoneId.systemDefault()
            );
            return new BackupFileInfo(fileName, dumpPath, sizeBytes, modifiedAt, sha256);
        } catch (IOException ex) {
            deleteQuietly(dumpPath);
            throw new TranslatedException("Не удалось сохранить контрольную сумму резервной копии.", ex);
        }
    }

    public String verifyRestoreBackup(String fileName) {
        Path dumpPath = resolveSafeBackupPath(fileName);
        if (!Files.isRegularFile(dumpPath)) {
            throw new TranslatedException("Выбранный файл резервной копии не найден.");
        }

        Path shaPath = dumpPath.resolveSibling(dumpPath.getFileName().toString() + ".sha256");
        boolean shaVerified = false;
        if (Files.isRegularFile(shaPath)) {
            String expected = readSha256File(shaPath);
            if (!expected.isEmpty()) {
                String actual = computeSha256(dumpPath);
                if (!expected.equalsIgnoreCase(actual)) {
                    throw new TranslatedException("Контрольная сумма резервной копии не совпадает — файл повреждён.");
                }
                shaVerified = true;
            }
        }

        Path createdbExe = resolvePgTool("createdb.exe");
        Path pgRestoreExe = resolvePgTool("pg_restore.exe");
        Path dropdbExe = config.getPgBin().resolve("dropdb.exe");

        String tempDb = "autoservices_restore_verify_" + LocalDateTime.now().format(TEMP_DB_STAMP_FORMATTER);
        Map<String, String> env = pgToolEnvironment();

        boolean dbCreated = false;
        try {
            ProcessResult createRes = runProcess(
                    List.of(
                            createdbExe.toString(),
                            "-U", config.getSuperuser(),
                            "-h", config.getDbHost(),
                            "-p", String.valueOf(config.getDbPort()),
                            "--template=template0",
                            tempDb
                    ),
                    env,
                    60
            );
            if (createRes.exitCode() != 0) {
                throw new TranslatedException("Не удалось подготовить временную базу для проверки восстановления.");
            }
            dbCreated = true;

            ProcessResult restoreRes = runProcess(
                    List.of(
                            pgRestoreExe.toString(),
                            "-U", config.getSuperuser(),
                            "-h", config.getDbHost(),
                            "-p", String.valueOf(config.getDbPort()),
                            "-d", tempDb,
                            "--exit-on-error",
                            "--single-transaction",
                            "--no-owner",
                            dumpPath.toString()
                    ),
                    env,
                    180
            );
            if (restoreRes.exitCode() != 0) {
                throw new TranslatedException("Проверка восстановления завершилась ошибкой: резервная копия повреждена или несовместима.");
            }

            long clientsCount;
            long ordersCount;
            try (Connection conn = db.openSuperuserConnection(tempDb);
                 PreparedStatement ps = conn.prepareStatement(
                         "SELECT (SELECT count(*) FROM public.clients) AS c_cnt, (SELECT count(*) FROM public.service_orders) AS o_cnt");
                 ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new TranslatedException("Не удалось проверить данные во временной базе.");
                }
                clientsCount = rs.getLong("c_cnt");
                ordersCount = rs.getLong("o_cnt");
            } catch (SQLException ex) {
                throw new TranslatedException(ErrorTranslator.translate(ex), ex);
            }

            if (shaVerified) {
                return String.format(
                        "Проверка восстановления успешно завершена: контрольная сумма подтверждена, временная копия развёрнута и удалена (клиентов: %d, заказов: %d).",
                        clientsCount,
                        ordersCount
                );
            }
            return String.format(
                    "Проверка восстановления успешно завершена: временная копия развёрнута и удалена (клиентов: %d, заказов: %d).",
                    clientsCount,
                    ordersCount
            );
        } finally {
            if (dbCreated) {
                dropTempDatabase(dropdbExe, tempDb, env);
            }
        }
    }

    public void deleteBackup(String fileName) {
        Path dumpPath = resolveSafeBackupPath(fileName);
        if (!Files.isRegularFile(dumpPath)) {
            throw new TranslatedException("Файл резервной копии не найден.");
        }
        Path shaPath = dumpPath.resolveSibling(dumpPath.getFileName().toString() + ".sha256");
        try {
            Files.delete(dumpPath);
            Files.deleteIfExists(shaPath);
        } catch (IOException ex) {
            throw new TranslatedException("Не удалось удалить файл резервной копии.", ex);
        }
    }

    // -------------------------------------------------------------------------
    // Расписание копирования (Планировщик заданий Windows)
    // -------------------------------------------------------------------------

    public ScheduleInfo getScheduleStatus() {
        String taskName = validateTaskName(config.getBackupTask());
        String psScript = """
                $ErrorActionPreference = 'Stop'
                $t = Get-ScheduledTask -TaskName '%s' -ErrorAction SilentlyContinue
                if (-not $t) {
                    Write-Output 'EXISTS=false'
                    exit 0
                }
                $i = Get-ScheduledTaskInfo -TaskName '%s'
                $tr = $t.Triggers | Select-Object -First 1
                Write-Output 'EXISTS=true'
                Write-Output ('TASK_NAME=' + $t.TaskName)
                Write-Output ('STATE=' + $t.State.ToString())
                Write-Output ('DESCRIPTION=' + ($t.Description -replace '[\\r\\n]+', ' '))
                Write-Output ('DAYS_OF_WEEK=' + $(if ($tr -and $tr.PSObject.Properties['DaysOfWeek']) { $tr.DaysOfWeek.ToString() } else { 'Weekly' }))
                Write-Output ('START_BOUNDARY=' + $(if ($tr -and $tr.StartBoundary) { $tr.StartBoundary } else { '' }))
                Write-Output ('NEXT_RUN=' + $(if ($i.NextRunTime) { $i.NextRunTime.ToString('yyyy-MM-dd HH:mm:ss') } else { '' }))
                Write-Output ('LAST_RUN=' + $(if ($i.LastRunTime -and $i.LastRunTime.Year -gt 2000) { $i.LastRunTime.ToString('yyyy-MM-dd HH:mm:ss') } else { 'Ещё не запускалась' }))
                Write-Output ('LAST_RESULT=' + $i.LastTaskResult)
                """.formatted(taskName, taskName);

        ProcessResult res = runPowerShell(psScript, 15);
        if (res.exitCode() != 0 || res.stdout().isBlank()) {
            return new ScheduleInfo(
                    false,
                    false,
                    taskName,
                    "Недоступно",
                    "Еженедельное резервное копирование базы данных автосервиса",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "Планировщик заданий недоступен в текущей сессии или доступ к нему ограничен."
            );
        }

        Map<String, String> kv = parseKeyValueOutput(res.stdout());
        if (!"true".equalsIgnoreCase(kv.getOrDefault("EXISTS", "false"))) {
            return new ScheduleInfo(
                    false,
                    true,
                    taskName,
                    "Не настроено",
                    "Задача автоматического резервного копирования ещё не создана",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "Задача резервного копирования не найдена. Выберите день и время для её создания."
            );
        }

        String rawState = kv.getOrDefault("STATE", "");
        String ruState = translateTaskState(rawState);
        String rawDays = kv.getOrDefault("DAYS_OF_WEEK", "");
        String ruDays = translateDaysList(rawDays);
        String scheduledTime = extractTimeFromBoundary(kv.getOrDefault("START_BOUNDARY", ""));
        String description = sanitizeScheduleDescription(kv.getOrDefault("DESCRIPTION", ""));
        String nextRun = kv.getOrDefault("NEXT_RUN", "");
        String lastRun = kv.getOrDefault("LAST_RUN", "");
        String lastResult = kv.getOrDefault("LAST_RESULT", "");

        return new ScheduleInfo(
                true,
                true,
                kv.getOrDefault("TASK_NAME", taskName),
                ruState,
                description,
                ruDays,
                scheduledTime,
                nextRun,
                lastRun,
                lastResult,
                "Расписание резервного копирования активно."
        );
    }

    public ScheduleInfo runScheduledBackupNow() {
        String taskName = validateTaskName(config.getBackupTask());
        String psScript = """
                $ErrorActionPreference = 'Stop'
                Start-ScheduledTask -TaskName '%s'
                Write-Output 'STARTED'
                """.formatted(taskName);

        ProcessResult res = runPowerShell(psScript, 20);
        if (res.exitCode() != 0) {
            throw new TranslatedException(
                    "Не удалось запустить плановое резервное копирование. Проверьте наличие задачи и права доступа в текущей сессии.");
        }

        try {
            Thread.sleep(1500);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        return getScheduleStatus();
    }

    public ScheduleInfo updateWeeklySchedule(String dayOfWeek, String timeHHmm) {
        String canonicalDay = normalizeDayOfWeek(dayOfWeek);
        String cleanTime = normalizeTimeHHmm(timeHHmm);
        String taskName = validateTaskName(config.getBackupTask());

        Path projectDir = config.getProjectDir().toAbsolutePath().normalize();
        Path scriptPath = projectDir.resolve("run_scheduled_backup.ps1");

        String scriptContent = buildDynamicBackupScript();
        try {
            Files.writeString(scriptPath, scriptContent, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new TranslatedException("Не удалось сохранить сценарий автоматического резервного копирования.", ex);
        }

        String escapedScriptPath = escapePowerShellSingleQuoted(scriptPath.toString());
        String escapedWorkingDir = escapePowerShellSingleQuoted(projectDir.toString());

        String psScript = """
                $ErrorActionPreference = 'Stop'
                $shell = Join-Path $env:SystemRoot 'System32\\WindowsPowerShell\\v1.0\\powershell.exe'
                $arg = '-NoProfile -NonInteractive -WindowStyle Hidden -ExecutionPolicy Bypass -File "' + '%s' + '"'
                $action = New-ScheduledTaskAction -Execute $shell -Argument $arg -WorkingDirectory '%s'
                $trigger = New-ScheduledTaskTrigger -Weekly -WeeksInterval 1 -DaysOfWeek %s -At '%s'
                $principal = New-ScheduledTaskPrincipal -UserId ([Security.Principal.WindowsIdentity]::GetCurrent().Name) -LogonType Interactive -RunLevel Limited
                $settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -MultipleInstances IgnoreNew -ExecutionTimeLimit (New-TimeSpan -Hours 1) -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries
                Register-ScheduledTask -TaskName '%s' -Description 'Еженедельное резервное копирование базы данных автосервиса' -Action $action -Trigger $trigger -Principal $principal -Settings $settings -Force | Out-Null
                Write-Output 'OK'
                """.formatted(escapedScriptPath, escapedWorkingDir, canonicalDay, cleanTime, taskName);

        ProcessResult res = runPowerShell(psScript, 25);
        if (res.exitCode() != 0) {
            throw new TranslatedException(
                    "Сценарий копирования обновлён, но не удалось зарегистрировать задачу в планировщике в текущей сессии.");
        }
        return getScheduleStatus();
    }

    // -------------------------------------------------------------------------
    // Состояние системы и мониторинг
    // -------------------------------------------------------------------------

    public SystemStatusInfo getSystemStatus(UserSession session) {
        Objects.requireNonNull(session, "session");

        String databaseName;
        long databaseSizeBytes;
        String databaseSizePretty;
        long dmlAuditCount;
        long ddlAuditCount;
        List<TableSizeInfo> tableSizes = new ArrayList<>();
        List<ActiveSessionInfo> activeSessions = new ArrayList<>();
        String dbReplicationSummary = "";
        List<String> dbSubscriptionTables = new ArrayList<>();

        try (Connection conn = db.openSessionConnection(session)) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT current_database() AS db_name, pg_database_size(current_database()) AS db_bytes, pg_size_pretty(pg_database_size(current_database())) AS db_pretty");
                 ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new TranslatedException("Не удалось получить сведения о базе данных.");
                }
                databaseName = rs.getString("db_name");
                databaseSizeBytes = rs.getLong("db_bytes");
                databaseSizePretty = rs.getString("db_pretty");
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT (SELECT count(*)::bigint FROM audit.dml_log) AS dml_cnt, (SELECT count(*)::bigint FROM audit.ddl_log) AS ddl_cnt");
                 ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new TranslatedException("Не удалось получить счётчики журнала изменений.");
                }
                dmlAuditCount = rs.getLong("dml_cnt");
                ddlAuditCount = rs.getLong("ddl_cnt");
            }

            String sizesSql = """
                    SELECT t.table_key,
                           t.row_count,
                           pg_total_relation_size(('public.' || quote_ident(t.table_key))::regclass) AS total_bytes,
                           pg_size_pretty(pg_total_relation_size(('public.' || quote_ident(t.table_key))::regclass)) AS pretty_size
                    FROM (
                        SELECT 'clients' AS table_key, count(*)::bigint AS row_count FROM public.clients
                        UNION ALL SELECT 'discount_cards', count(*)::bigint FROM public.discount_cards
                        UNION ALL SELECT 'cars', count(*)::bigint FROM public.cars
                        UNION ALL SELECT 'workers', count(*)::bigint FROM public.workers
                        UNION ALL SELECT 'services', count(*)::bigint FROM public.services
                        UNION ALL SELECT 'spare_parts', count(*)::bigint FROM public.spare_parts
                        UNION ALL SELECT 'service_orders', count(*)::bigint FROM public.service_orders
                        UNION ALL SELECT 'order_services', count(*)::bigint FROM public.order_services
                        UNION ALL SELECT 'order_spare_parts', count(*)::bigint FROM public.order_spare_parts
                        UNION ALL SELECT 'payment_audit', count(*)::bigint FROM public.payment_audit
                    ) t
                    ORDER BY total_bytes DESC, table_key ASC
                    """;
            try (PreparedStatement ps = conn.prepareStatement(sizesSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String key = rs.getString("table_key");
                    String businessName = TABLE_BUSINESS_NAMES.getOrDefault(key, key);
                    tableSizes.add(new TableSizeInfo(
                            key,
                            businessName,
                            rs.getLong("row_count"),
                            rs.getLong("total_bytes"),
                            rs.getString("pretty_size")
                    ));
                }
            }

            String sessionsSql = """
                    SELECT pid,
                           COALESCE(usename, '') AS db_user,
                           CASE
                               WHEN pid = pg_backend_pid()
                                   THEN COALESCE(NULLIF(current_setting('app.username', true), ''), usename, '')
                               ELSE COALESCE(usename, '')
                           END AS app_username,
                           COALESCE(application_name, '') AS application_name,
                           COALESCE(host(client_addr), 'локально') AS client_address,
                           COALESCE(state, 'неизвестно') AS state,
                           backend_start,
                           COALESCE(left(query, 90), '') AS query_preview
                    FROM pg_stat_activity
                    WHERE datname = current_database()
                    ORDER BY pid
                    """;
            try (PreparedStatement ps = conn.prepareStatement(sessionsSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    activeSessions.add(new ActiveSessionInfo(
                            rs.getInt("pid"),
                            rs.getString("db_user"),
                            rs.getString("app_username"),
                            rs.getString("application_name"),
                            rs.getString("client_address"),
                            translateSessionState(rs.getString("state")),
                            rs.getObject("backend_start", OffsetDateTime.class),
                            sanitizeQueryPreview(rs.getString("query_preview"))
                    ));
                }
            }

            dbReplicationSummary = queryPgStatReplication(conn);
            dbSubscriptionTables = queryPgStatSubscription(conn);
        } catch (SQLException ex) {
            throw new TranslatedException(ErrorTranslator.translate(ex), ex);
        }

        ReplicationStatusInfo replicationStatus = buildReplicationStatus(dbReplicationSummary, dbSubscriptionTables);

        return new SystemStatusInfo(
                databaseName,
                databaseSizeBytes,
                databaseSizePretty,
                dmlAuditCount,
                ddlAuditCount,
                tableSizes,
                activeSessions,
                replicationStatus
        );
    }

    // -------------------------------------------------------------------------
    // Вспомогательные методы репликации и мониторинга
    // -------------------------------------------------------------------------

    private String queryPgStatReplication(Connection conn) {
        String sql = "SELECT application_name, state, sync_state FROM pg_stat_replication ORDER BY pid";
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<String> items = new ArrayList<>();
            while (rs.next()) {
                String app = rs.getString("application_name");
                String state = rs.getString("state");
                String sync = rs.getString("sync_state");
                items.add((app == null || app.isBlank() ? "подписчик" : app) + " (" + state + ", " + sync + ")");
            }
            return String.join("; ", items);
        } catch (SQLException ignored) {
            return "";
        }
    }

    private List<String> queryPgStatSubscription(Connection conn) {
        String sql = "SELECT subname, pid IS NOT NULL AS active FROM pg_stat_subscription ORDER BY subname";
        List<String> result = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String name = rs.getString("subname");
                boolean active = rs.getBoolean("active");
                result.add(name + (active ? " (активна)" : " (остановлена)"));
            }
        } catch (SQLException ignored) {
            // Подписки могут отсутствовать на основном сервере
        }
        return result;
    }

    private ReplicationStatusInfo buildReplicationStatus(
            String dbReplicationSummary,
            List<String> dbSubscriptionTables
    ) {
        ProcessResult dockerPs = runProcess(
                List.of(
                        "docker.exe",
                        "ps", "-a",
                        "--filter", "name=lr5_autoservice_",
                        "--format", "{{.Names}}|{{.Status}}|{{.Ports}}"
                ),
                Map.of(),
                8
        );

        if (dockerPs.exitCode() != 0) {
            String message = dbReplicationSummary.isBlank() && dbSubscriptionTables.isEmpty()
                    ? "Служба контейнеров репликации не запущена или недоступна. Активных подписок на сервере не обнаружено."
                    : "Служба контейнеров недоступна; отображены данные состояния репликации основного сервера.";
            return new ReplicationStatusInfo(
                    false,
                    false,
                    List.of(),
                    dbReplicationSummary,
                    dbSubscriptionTables,
                    message
            );
        }

        List<DockerContainerInfo> containers = new ArrayList<>();
        for (String rawLine : dockerPs.stdout().split("\\R")) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] parts = line.split("\\|", -1);
            String name = parts.length > 0 ? parts[0].trim() : "";
            String status = parts.length > 1 ? parts[1].trim() : "";
            String ports = parts.length > 2 ? parts[2].trim() : "";
            boolean running = status.toLowerCase(Locale.ROOT).startsWith("up");
            containers.add(new DockerContainerInfo(name, status, ports, running));
        }

        boolean hasPublisher = containers.stream()
                .anyMatch(c -> "lr5_autoservice_publisher".equals(c.name()) && c.running());
        boolean hasSubscriber = containers.stream()
                .anyMatch(c -> "lr5_autoservice_subscriber".equals(c.name()) && c.running());
        boolean bothRunning = hasPublisher && hasSubscriber;

        String publicationSummary = dbReplicationSummary;
        List<String> subscriptionTables = new ArrayList<>(dbSubscriptionTables);

        if (bothRunning) {
            ProcessResult pubRes = runProcess(
                    List.of(
                            "docker.exe", "exec", "lr5_autoservice_publisher",
                            "psql", "-X", "-At", "-U", "postgres", "-d", "autoservice_db",
                            "-c", "SELECT pubname || ': ' || count(*) FROM pg_publication_tables GROUP BY pubname;"
                    ),
                    Map.of(),
                    8
            );
            if (pubRes.exitCode() == 0 && !pubRes.stdout().isBlank()) {
                publicationSummary = pubRes.stdout().trim().replace('\n', ';');
            }

            ProcessResult subRes = runProcess(
                    List.of(
                            "docker.exe", "exec", "lr5_autoservice_subscriber",
                            "psql", "-X", "-At", "-U", "postgres", "-d", "autoservice_db",
                            "-c", "SELECT srrelid::regclass || ' (' || srsubstate || ')' FROM pg_subscription_rel ORDER BY 1;"
                    ),
                    Map.of(),
                    8
            );
            if (subRes.exitCode() == 0 && !subRes.stdout().isBlank()) {
                subscriptionTables = new ArrayList<>();
                for (String s : subRes.stdout().split("\\R")) {
                    String trimmed = s.trim();
                    if (!trimmed.isEmpty()) {
                        subscriptionTables.add(trimmed);
                    }
                }
            }
        }

        String statusMessage;
        if (containers.isEmpty()) {
            statusMessage = "Контейнеры репликации не созданы.";
        } else if (bothRunning) {
            statusMessage = "Узлы репликации (издатель и подписчик) запущены и работают в штатном режиме.";
        } else {
            statusMessage = "Не все контейнеры репликации запущены.";
        }

        return new ReplicationStatusInfo(
                true,
                bothRunning,
                List.copyOf(containers),
                publicationSummary,
                List.copyOf(subscriptionTables),
                statusMessage
        );
    }

    // -------------------------------------------------------------------------
    // Вспомогательные методы файлов, процессов, SHA-256 и расписания
    // -------------------------------------------------------------------------

    private Path ensureBackupsDir() {
        Path backupsDir = config.getBackupsDir().toAbsolutePath().normalize();
        try {
            Files.createDirectories(backupsDir);
            return backupsDir;
        } catch (IOException ex) {
            throw new TranslatedException("Не удалось подготовить каталог для резервных копий.", ex);
        }
    }

    private Path resolveSafeBackupPath(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw new ValidationException("Выберите файл резервной копии.");
        }
        String trimmed = fileName.trim();
        if (!SAFE_DUMP_NAME_PATTERN.matcher(trimmed).matches()) {
            throw new ValidationException("Недопустимое имя файла резервной копии.");
        }
        Path backupsDir = ensureBackupsDir();
        Path resolved = backupsDir.resolve(trimmed).normalize();
        if (!resolved.startsWith(backupsDir) || !resolved.getParent().equals(backupsDir)) {
            throw new ValidationException("Недопустимое расположение файла резервной копии.");
        }
        return resolved;
    }

    private Path resolvePgTool(String exeName) {
        Path tool = config.getPgBin().resolve(exeName);
        if (!Files.isRegularFile(tool)) {
            throw new TranslatedException("Не найдены инструменты обслуживания базы данных в настроенном каталоге.");
        }
        return tool;
    }

    private Map<String, String> pgToolEnvironment() {
        Map<String, String> env = new HashMap<>();
        env.put("PGPASSWORD", config.getSuperuserPassword());
        env.put("PGCLIENTENCODING", "UTF8");
        return env;
    }

    private void dropTempDatabase(Path dropdbExe, String tempDb, Map<String, String> env) {
        if (!TEMP_DB_NAME_PATTERN.matcher(tempDb).matches()) {
            return;
        }
        if (Files.isRegularFile(dropdbExe)) {
            ProcessResult dropRes = runProcess(
                    List.of(
                            dropdbExe.toString(),
                            "--force",
                            "--if-exists",
                            "-U", config.getSuperuser(),
                            "-h", config.getDbHost(),
                            "-p", String.valueOf(config.getDbPort()),
                            tempDb
                    ),
                    env,
                    60
            );
            if (dropRes.exitCode() == 0) {
                return;
            }
        }

        try (Connection conn = db.openSuperuserConnection("postgres");
             Statement st = conn.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS \"" + tempDb + "\" WITH (FORCE)");
        } catch (SQLException ignored) {
            // Завершающая очистка не должна перекрывать основную ошибку
        }
    }

    private static String computeSha256(Path file) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[8192];
            try (InputStream in = Files.newInputStream(file)) {
                int read;
                while ((read = in.read(buf)) > 0) {
                    md.update(buf, 0, read);
                }
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (IOException | NoSuchAlgorithmException ex) {
            throw new TranslatedException("Не удалось вычислить контрольную сумму файла.", ex);
        }
    }

    private static String readSha256File(Path shaPath) {
        if (!Files.isRegularFile(shaPath)) {
            return "";
        }
        try {
            String raw = Files.readString(shaPath, StandardCharsets.UTF_8).trim();
            if (raw.isEmpty()) {
                return "";
            }
            String[] tokens = raw.split("\\s+");
            return tokens[0].trim();
        } catch (IOException ex) {
            return "";
        }
    }

    private static void deleteQuietly(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // Игнорируем ошибку удаления неполного файла
        }
    }

    private static String buildDynamicBackupScript() {
        return """
                $ErrorActionPreference = 'Stop'
                $envFile = Join-Path $PSScriptRoot '.env'
                if (-not (Test-Path -LiteralPath $envFile)) {
                    throw 'Файл настроек .env не найден.'
                }

                $cfg = @{}
                foreach ($rawLine in [IO.File]::ReadAllLines($envFile, [Text.Encoding]::UTF8)) {
                    $line = $rawLine.Trim().TrimStart([char]0xFEFF)
                    if ([string]::IsNullOrWhiteSpace($line) -or $line.StartsWith('#')) { continue }
                    if ($line.StartsWith('export ')) { $line = $line.Substring(7).Trim() }
                    $eqIdx = $line.IndexOf('=')
                    if ($eqIdx -le 0) { continue }
                    $key = $line.Substring(0, $eqIdx).Trim().ToUpperInvariant()
                    $val = $line.Substring($eqIdx + 1).Trim()
                    if ($val.Length -ge 2 -and (($val.StartsWith('"') -and $val.EndsWith('"')) -or ($val.StartsWith("'") -and $val.EndsWith("'")))) {
                        $val = $val.Substring(1, $val.Length - 2)
                    }
                    $cfg[$key] = $val
                }

                $dbHost = if ($cfg['DB_HOST']) { $cfg['DB_HOST'] } else { '127.0.0.1' }
                $dbPort = if ($cfg['DB_PORT']) { $cfg['DB_PORT'] } else { '5432' }
                $dbName = if ($cfg['DB_NAME']) { $cfg['DB_NAME'] } else { 'autoservices_db' }
                $dbUser = if ($cfg['DB_SUPERUSER']) { $cfg['DB_SUPERUSER'] } else { 'postgres' }
                $pgBin  = if ($cfg['PG_BIN']) { $cfg['PG_BIN'] } else { 'D:\\postrg\\bin' }

                $env:PGPASSWORD = $cfg['DB_SUPERUSER_PASSWORD']
                $env:PGCLIENTENCODING = 'UTF8'
                try {
                    $dir = Join-Path $PSScriptRoot 'backups'
                    New-Item -ItemType Directory -Force -Path $dir | Out-Null
                    $stamp = Get-Date -Format 'yyyyMMdd_HHmmss'
                    $target = Join-Path $dir "${dbName}_${stamp}.dump"
                    $pgDumpExe = Join-Path $pgBin 'pg_dump.exe'
                    & $pgDumpExe -U $dbUser -h $dbHost -p $dbPort -d $dbName -F c -f $target
                    if ($LASTEXITCODE -ne 0) { exit 1 }
                    $hash = (Get-FileHash -LiteralPath $target -Algorithm SHA256).Hash.ToLowerInvariant()
                    $fileName = [IO.Path]::GetFileName($target)
                    [IO.File]::WriteAllText("$target.sha256", "$hash  $fileName`n", (New-Object Text.UTF8Encoding($false)))
                    exit 0
                } finally {
                    Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
                }
                """;
    }

    private static String validateTaskName(String taskName) {
        if (taskName == null || !SAFE_TASK_NAME_PATTERN.matcher(taskName.trim()).matches()) {
            throw new ValidationException("Некорректное имя задачи планировщика.");
        }
        return taskName.trim();
    }

    private static String normalizeDayOfWeek(String dayOfWeek) {
        if (dayOfWeek == null || dayOfWeek.isBlank()) {
            throw new ValidationException("Выберите день недели для расписания.");
        }
        String canonical = DAY_ALIASES.get(dayOfWeek.trim().toLowerCase(Locale.ROOT));
        if (canonical == null) {
            throw new ValidationException("Указан недопустимый день недели.");
        }
        return canonical;
    }

    private static String normalizeTimeHHmm(String timeHHmm) {
        if (timeHHmm == null || !TIME_HH_MM_PATTERN.matcher(timeHHmm.trim()).matches()) {
            throw new ValidationException("Укажите время в формате ЧЧ:ММ (например, 06:07).");
        }
        return timeHHmm.trim();
    }

    private static String escapePowerShellSingleQuoted(String value) {
        return value.replace("'", "''");
    }

    private ProcessResult runPowerShell(String script, int timeoutSeconds) {
        byte[] utf16Le = script.getBytes(StandardCharsets.UTF_16LE);
        String encoded = java.util.Base64.getEncoder().encodeToString(utf16Le);
        return runProcess(
                List.of(
                        "powershell.exe",
                        "-NoProfile",
                        "-NonInteractive",
                        "-ExecutionPolicy", "Bypass",
                        "-EncodedCommand", encoded
                ),
                Map.of(),
                timeoutSeconds
        );
    }

    private ProcessResult runProcess(List<String> command, Map<String, String> envVars, int timeoutSeconds) {
        ProcessBuilder pb = new ProcessBuilder(command);
        if (envVars != null && !envVars.isEmpty()) {
            pb.environment().putAll(envVars);
        }
        Process process = null;
        try {
            process = pb.start();
            Process procRef = process;
            CompletableFuture<String> outFuture = CompletableFuture.supplyAsync(() -> readStream(procRef.getInputStream()));
            CompletableFuture<String> errFuture = CompletableFuture.supplyAsync(() -> readStream(procRef.getErrorStream()));

            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return new ProcessResult(-1, "", "Превышено время ожидания выполнения операции.");
            }
            String stdout = outFuture.get(5, TimeUnit.SECONDS);
            String stderr = errFuture.get(5, TimeUnit.SECONDS);
            return new ProcessResult(process.exitValue(), stdout, stderr);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.destroyForcibly();
            }
            return new ProcessResult(-1, "", "Операция была прервана.");
        } catch (Exception ex) {
            if (process != null) {
                process.destroyForcibly();
            }
            return new ProcessResult(-1, "", ex.getMessage() == null ? "" : ex.getMessage());
        }
    }

    private static String readStream(InputStream stream) {
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            return out.toString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            return "";
        }
    }

    private static Map<String, String> parseKeyValueOutput(String stdout) {
        Map<String, String> map = new HashMap<>();
        for (String line : stdout.split("\\R")) {
            int eq = line.indexOf('=');
            if (eq > 0) {
                String key = line.substring(0, eq).trim();
                String val = line.substring(eq + 1).trim();
                map.put(key, val);
            }
        }
        return map;
    }

    private static String extractTimeFromBoundary(String boundary) {
        if (boundary == null || boundary.isBlank()) {
            return "";
        }
        Matcher m = START_BOUNDARY_TIME_PATTERN.matcher(boundary);
        return m.find() ? m.group(1) : "";
    }

    private static String translateTaskState(String state) {
        if (state == null || state.isBlank()) {
            return "Неизвестно";
        }
        return switch (state.trim().toLowerCase(Locale.ROOT)) {
            case "ready" -> "Готова к запуску";
            case "running" -> "Выполняется";
            case "disabled" -> "Отключена";
            case "queued" -> "В очереди";
            default -> state;
        };
    }

    private static String translateDaysList(String rawDays) {
        if (rawDays == null || rawDays.isBlank()) {
            return "";
        }
        String[] parts = rawDays.split(",");
        List<String> translated = new ArrayList<>();
        for (String part : parts) {
            String key = part.trim().toLowerCase(Locale.ROOT);
            translated.add(DAY_RU_LABELS.getOrDefault(key, part.trim()));
        }
        return String.join(", ", translated);
    }

    private static String sanitizeScheduleDescription(String rawDescription) {
        if (rawDescription == null || rawDescription.isBlank() || ErrorTranslator.containsBannedTerm(rawDescription)) {
            return "Еженедельное резервное копирование базы данных автосервиса";
        }
        return rawDescription.trim();
    }

    private static String translateSessionState(String state) {
        if (state == null || state.isBlank()) {
            return "неизвестно";
        }
        return switch (state.trim().toLowerCase(Locale.ROOT)) {
            case "active" -> "активна";
            case "idle" -> "ожидание";
            case "idle in transaction" -> "открытая операция";
            case "idle in transaction (aborted)" -> "ошибка операции";
            default -> state;
        };
    }

    private static String sanitizeQueryPreview(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank() || ErrorTranslator.containsBannedTerm(rawQuery)) {
            return "Служебный запрос";
        }
        return rawQuery.trim();
    }

    private static Map<String, String> createDayAliases() {
        Map<String, String> map = new HashMap<>();
        map.put("sunday", "Sunday");
        map.put("воскресенье", "Sunday");
        map.put("вс", "Sunday");
        map.put("monday", "Monday");
        map.put("понедельник", "Monday");
        map.put("пн", "Monday");
        map.put("tuesday", "Tuesday");
        map.put("вторник", "Tuesday");
        map.put("вт", "Tuesday");
        map.put("wednesday", "Wednesday");
        map.put("среда", "Wednesday");
        map.put("ср", "Wednesday");
        map.put("thursday", "Thursday");
        map.put("четверг", "Thursday");
        map.put("чт", "Thursday");
        map.put("friday", "Friday");
        map.put("пятница", "Friday");
        map.put("пт", "Friday");
        map.put("saturday", "Saturday");
        map.put("суббота", "Saturday");
        map.put("сб", "Saturday");
        return Map.copyOf(map);
    }

    private static Map<String, String> createDayRuLabels() {
        Map<String, String> map = new HashMap<>();
        map.put("sunday", "Воскресенье");
        map.put("monday", "Понедельник");
        map.put("tuesday", "Вторник");
        map.put("wednesday", "Среда");
        map.put("thursday", "Четверг");
        map.put("friday", "Пятница");
        map.put("saturday", "Суббота");
        map.put("weekly", "Еженедельно");
        return Map.copyOf(map);
    }

    private static Map<String, String> createTableBusinessNames() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("clients", "Клиенты");
        map.put("discount_cards", "Скидочные карты");
        map.put("cars", "Автомобили");
        map.put("workers", "Мастера");
        map.put("services", "Услуги");
        map.put("spare_parts", "Запчасти и склад");
        map.put("service_orders", "Заказы");
        map.put("order_services", "Услуги в заказах");
        map.put("order_spare_parts", "Запчасти в заказах");
        map.put("payment_audit", "Операции оплаты");
        return Map.copyOf(map);
    }

    private record ProcessResult(int exitCode, String stdout, String stderr) {
    }
}
