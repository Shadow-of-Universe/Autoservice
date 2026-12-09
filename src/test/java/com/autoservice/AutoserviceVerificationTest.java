package com.autoservice;

import com.autoservice.config.AppConfig;
import com.autoservice.db.AdminRepository;
import com.autoservice.db.AuthRepository;
import com.autoservice.db.BackupAndSystemService;
import com.autoservice.db.CatalogRepository;
import com.autoservice.db.ClientRepository;
import com.autoservice.db.DbConnectionManager;
import com.autoservice.db.ErrorTranslator;
import com.autoservice.db.ErrorTranslator.TranslatedException;
import com.autoservice.db.ErrorTranslator.ValidationException;
import com.autoservice.db.OrderRepository;
import com.autoservice.db.ReportRepository;
import com.autoservice.model.DomainModels.OrderFullView;
import com.autoservice.model.DomainModels.SavepointCheckoutResult;
import com.autoservice.model.DomainModels.SparePart;
import com.autoservice.model.UserProfile;
import com.autoservice.model.UserSession;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class AutoserviceVerificationTest {

    private static AppConfig config;
    private static DbConnectionManager db;
    private static AuthRepository authRepo;
    private static OrderRepository orderRepo;
    private static ClientRepository clientRepo;
    private static CatalogRepository catalogRepo;
    private static ReportRepository reportRepo;
    private static AdminRepository adminRepo;
    private static BackupAndSystemService backupService;

    private static UserSession adminSession;
    private static UserSession operatorSession;
    private static UserSession readerSession;

    @BeforeAll
    static void init() {
        config = AppConfig.load();
        db = new DbConnectionManager(config);
        authRepo = new AuthRepository(db);
        orderRepo = new OrderRepository(db);
        clientRepo = new ClientRepository(db);
        catalogRepo = new CatalogRepository(db);
        reportRepo = new ReportRepository(db);
        adminRepo = new AdminRepository(db);
        backupService = new BackupAndSystemService(config, db);

        adminSession = authRepo.authenticate("admin", requireTestPassword("APP_TEST_ADMIN_PASSWORD"));
        operatorSession = authRepo.authenticate("operator", requireTestPassword("APP_TEST_OPERATOR_PASSWORD"));
        readerSession = authRepo.authenticate("reader", requireTestPassword("APP_TEST_READER_PASSWORD"));
    }

    private static String requireTestPassword(String key) {
        String envVal = System.getenv(key);
        if (envVal != null && !envVal.isBlank()) {
            return envVal;
        }
        Path envFile = Path.of(".env");
        if (Files.exists(envFile)) {
            try {
                for (String line : Files.readAllLines(envFile, StandardCharsets.UTF_8)) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                    int idx = trimmed.indexOf('=');
                    if (idx > 0 && trimmed.substring(0, idx).trim().equals(key)) {
                        String val = trimmed.substring(idx + 1).trim();
                        if (!val.isEmpty()) return val;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        throw new IllegalStateException("Test password not configured in env or .env: " + key);
    }

    @Test
    void uiContainsNoTechnicalJargonInStringLiterals() throws Exception {
        Path uiDir = Path.of("src", "main", "java", "com", "autoservice", "ui");
        assertTrue(Files.isDirectory(uiDir), "UI directory must exist");

        // Match comments, char literals, text blocks, or normal string literals in lexical order
        Pattern tokenPattern = Pattern.compile(
                "//[^\\r\\n]*|/\\*[\\s\\S]*?\\*/|'(?:\\\\.|[^'\\\\])'|\"\"\"([\\s\\S]*?)\"\"\"|\"((?:\\\\.|[^\"\\\\\\r\\n])*)\""
        );
        try (Stream<Path> files = Files.list(uiDir)) {
            List<Path> javaFiles = files.filter(p -> p.toString().endsWith(".java")).toList();
            assertFalse(javaFiles.isEmpty());
            for (Path file : javaFiles) {
                String content = Files.readString(file, StandardCharsets.UTF_8);
                Matcher m = tokenPattern.matcher(content);
                while (m.find()) {
                    String literal = m.group(1) != null ? m.group(1) : m.group(2);
                    if (literal == null) {
                        continue; // comment or char literal
                    }
                    if (literal.matches("[A-Za-z]+\\.[A-Za-z]+")) {
                        continue; // internal Swing UIManager key (e.g. "Viewport.background"), never shown to user
                    }
                    assertFalse(
                            ErrorTranslator.containsBannedTerm(literal),
                            "Technical jargon found in " + file.getFileName() + ": \"" + literal + "\""
                    );
                }
            }
        }
    }

    @Test
    void swingMainFrameInitializesCleanlyForAllRoles() throws Exception {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            return;
        }
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            com.autoservice.ui.MainFrame frame = new com.autoservice.ui.MainFrame(
                    authRepo, orderRepo, clientRepo, catalogRepo, reportRepo, adminRepo, backupService
            );
            try {
                frame.openWorkspaceForSession(adminSession, false);
                assertEquals(com.autoservice.ui.MainFrame.SECTION_ORDERS, frame.getActiveSectionKey());
                frame.showSection(com.autoservice.ui.MainFrame.SECTION_ADMIN);
                assertEquals(com.autoservice.ui.MainFrame.SECTION_ADMIN, frame.getActiveSectionKey());

                frame.openWorkspaceForSession(operatorSession, false);
                assertEquals(com.autoservice.ui.MainFrame.SECTION_ORDERS, frame.getActiveSectionKey());

                frame.openWorkspaceForSession(readerSession, false);
                assertEquals(com.autoservice.ui.MainFrame.SECTION_ORDERS, frame.getActiveSectionKey());
            } finally {
                frame.dispose();
            }
        });
    }

    @Test
    void authenticationAndPasswordPolicyWork() {
        assertEquals(UserProfile.ADMIN, adminSession.profile());
        assertEquals(UserProfile.OPERATOR, operatorSession.profile());
        assertEquals(UserProfile.READER, readerSession.profile());

        assertThrows(TranslatedException.class, () -> authRepo.authenticate("admin", "WrongPass#2026!"));
        assertThrows(ValidationException.class, () -> ErrorTranslator.validatePasswordPolicy("short"));
        assertThrows(ValidationException.class, () -> ErrorTranslator.validatePasswordPolicy("alllowercase123!"));
        assertThrows(ValidationException.class, () -> ErrorTranslator.validatePasswordPolicy("NoSpecialChar123"));
        assertDoesNotThrow(() -> ErrorTranslator.validatePasswordPolicy("Valid_P@ss2026"));

        // Self-registration via LoginPanel / AuthRepository.register -> safe READER role + duplicate check
        UserSession selfReg = null;
        try {
            selfReg = authRepo.register("self_reg_demo", "Self_R3g#2026!", "Самостоятельный Пользователь");
            assertEquals(UserProfile.READER, selfReg.profile());
            assertEquals("self_reg_demo", selfReg.username());
            assertThrows(TranslatedException.class, () ->
                    authRepo.register("self_reg_demo", "Self_R3g#2026!", "Дубликат"));
            UserSession relogin = authRepo.authenticate("self_reg_demo", "Self_R3g#2026!");
            assertEquals(selfReg.userId(), relogin.userId());
        } finally {
            if (selfReg != null) {
                adminRepo.deleteUser(adminSession, selfReg.userId());
            }
        }
    }

    @Test
    void roleBasedAccessIsEnforcedByPostgresql() {
        // READER: SELECT works, writes & admin fail
        assertFalse(reportRepo.getOrdersFull(readerSession, null, null).isEmpty());
        assertThrows(TranslatedException.class, () ->
                clientRepo.createClient(readerSession, "Тест", "Чтение", null, null, null, false));
        assertThrows(TranslatedException.class, () ->
                adminRepo.listUsers(readerSession));
        assertThrows(TranslatedException.class, () ->
                adminRepo.listDmlAudit(readerSession, null, null, 10));

        // OPERATOR: reads catalogs, cannot delete workers or access audit/users
        assertFalse(catalogRepo.listServices(operatorSession, null).isEmpty());
        assertThrows(TranslatedException.class, () ->
                catalogRepo.deleteWorker(operatorSession, 999999));
        assertThrows(TranslatedException.class, () ->
                adminRepo.listUsers(operatorSession));
        assertThrows(TranslatedException.class, () ->
                adminRepo.listDdlAudit(operatorSession, 10));
    }

    @Test
    void allSevenReportsAndFunctionsReturnData() {
        assertFalse(reportRepo.getOrdersFull(adminSession, null, null).isEmpty());
        assertFalse(reportRepo.getOrderServicesDetail(adminSession, null).isEmpty());
        assertFalse(reportRepo.getOrderPartsDetail(adminSession, null).isEmpty());
        assertFalse(reportRepo.getWorkerStats(adminSession).isEmpty());
        assertNotNull(reportRepo.getUnpaidOrders(adminSession));
        assertFalse(reportRepo.getCarLedgerHistory(adminSession, null).isEmpty());
        assertFalse(reportRepo.getClientsWithCards(adminSession, null).isEmpty());

        String clientFio = clientRepo.getClientFullName(adminSession, 1);
        String workerFio = catalogRepo.getWorkerFullName(adminSession, 1);
        assertNotNull(clientFio);
        assertFalse(clientFio.isBlank());
        assertNotNull(workerFio);
        assertFalse(workerFio.isBlank());
    }

    @Test
    void orderProceduresTriggersAndSavepointWorkEndToEnd() {
        SparePart part1Before = catalogRepo.getSparePartById(adminSession, 1).orElseThrow();
        int orderId = -1;
        int spOrderId = -1;
        try {
            // 1. sp_create_order + sp_add_service_to_order + sp_add_part_to_order + stock & cost triggers
            orderId = orderRepo.createOrder(operatorSession, 1, 1, "Автотест ЛР6", "ACC-TST-01");
            assertTrue(orderId > 0);

            orderRepo.addOrSetServiceToOrder(operatorSession, orderId, 1, 1, null);
            orderRepo.addOrSetPartToOrder(operatorSession, orderId, 1, 1, null);

            SparePart part1AfterAdd = catalogRepo.getSparePartById(adminSession, 1).orElseThrow();
            assertEquals(part1Before.stockQty() - 1, part1AfterAdd.stockQty(), "Stock must decrease on part insert");

            OrderFullView fullBeforeClose = orderRepo.getOrderFullById(operatorSession, orderId).orElseThrow();
            assertTrue(fullBeforeClose.totalCost().compareTo(BigDecimal.ZERO) > 0, "total_cost recalculated by trigger");

            // 2. Out-of-stock part #10 triggers exception
            int createdOrderId = orderId;
            assertThrows(TranslatedException.class, () ->
                    orderRepo.addOrSetPartToOrder(operatorSession, createdOrderId, 10, 1, null));

            // 3. sp_close_order + payment_audit + trg_lock_paid_order
            orderRepo.closeOrder(operatorSession, orderId, "Тест закрытия");
            assertFalse(orderRepo.listOrderPaymentHistory(adminSession, orderId).isEmpty());

            int paidId = orderId;
            assertThrows(TranslatedException.class, () ->
                    orderRepo.updateOrder(adminSession, paidId, 1, 1, "Попытка правки", "Дефект", "ACC-TST-01"));

            // 4. Savepoint checkout: out-of-stock part #10 rolls back only part step, preserving order & service
            SavepointCheckoutResult spResult = orderRepo.complexOrderCheckoutWithSavepoint(
                    operatorSession, 1, 1, "Комплекс автотест", "ACC-TST-02",
                    1, 1, 10, 1, true, false
            );
            spOrderId = spResult.orderId();
            assertTrue(spResult.serviceAdded());
            assertFalse(spResult.partAdded());
            assertTrue(spResult.partRolledBackToSavepoint());
            assertTrue(spResult.finalTotalCost().compareTo(BigDecimal.ZERO) > 0);
        } finally {
            if (spOrderId > 0) {
                orderRepo.deleteOrder(adminSession, spOrderId);
            }
            if (orderId > 0) {
                orderRepo.deleteOrder(adminSession, orderId);
            }
        }
        SparePart part1Final = catalogRepo.getSparePartById(adminSession, 1).orElseThrow();
        assertEquals(part1Before.stockQty(), part1Final.stockQty(), "Stock restored on order cleanup");
    }

    @Test
    void crudOnClientsCarsCatalogsAndUsersWorks() {
        int clientId = -1;
        int carId = -1;
        int cardId = -1;
        int workerId = -1;
        int serviceId = -1;
        int partId = -1;
        int userId = -1;

        try {
            clientId = clientRepo.createClient(adminSession, "Тестов", "Иван", null, "+7-999-000-0011", "t@t.ru", false);
            clientRepo.updateClient(adminSession, clientId, "Тестов", "Иван", "Олегович", "+7-999-000-0012", "t@t.ru", true);

            carId = clientRepo.createCar(adminSession, clientId, "Т999ТТ77", "Lada Aura", 2024, "Тест", 999888);
            cardId = catalogRepo.createDiscountCard(adminSession, clientId, 999888, "Тестов И.О.", new BigDecimal("5.00"), LocalDate.now());
            workerId = catalogRepo.createWorker(adminSession, "Мастеров", "Пётр", null, "Механик", "4 года", true, LocalDate.now());
            serviceId = catalogRepo.createService(adminSession, "Тест-услуга", "ТО", new BigDecimal("1000.00"));
            partId = catalogRepo.createSparePart(adminSession, "Тест-деталь", new BigDecimal("500.00"), 10);

            // Admin user lifecycle + own password change
            userId = adminRepo.createUser(adminSession, "autotest_usr", "Init_P@ss2026!", UserProfile.READER, "Автотест Роль");
            UserSession tempSession = authRepo.authenticate("autotest_usr", "Init_P@ss2026!");
            authRepo.changeOwnPassword(tempSession, "Init_P@ss2026!", "New_P@ss2026#");
            UserSession relogged = authRepo.authenticate("autotest_usr", "New_P@ss2026#");
            assertEquals("autotest_usr", relogged.username());

            // Admin audit & system status
            assertFalse(adminRepo.listDmlAudit(adminSession, null, null, 20).isEmpty());
            assertFalse(adminRepo.listDdlAudit(adminSession, 20).isEmpty());
            assertNotNull(backupService.getSystemStatus(adminSession));
        } finally {
            if (userId > 0) adminRepo.deleteUser(adminSession, userId);
            if (partId > 0) catalogRepo.deleteSparePart(adminSession, partId);
            if (serviceId > 0) catalogRepo.deleteService(adminSession, serviceId);
            if (workerId > 0) catalogRepo.deleteWorker(adminSession, workerId);
            if (cardId > 0) catalogRepo.deleteDiscountCard(adminSession, cardId);
            if (carId > 0) clientRepo.deleteCar(adminSession, carId);
            if (clientId > 0) clientRepo.deleteClient(adminSession, clientId);
        }
    }
}
