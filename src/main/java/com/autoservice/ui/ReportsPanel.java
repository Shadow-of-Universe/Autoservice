package com.autoservice.ui;

import com.autoservice.db.ErrorTranslator;
import com.autoservice.db.ReportRepository;
import com.autoservice.model.DomainModels.CarLedgerHistoryView;
import com.autoservice.model.DomainModels.ClientWithCardView;
import com.autoservice.model.DomainModels.OrderFullView;
import com.autoservice.model.DomainModels.OrderPartDetailView;
import com.autoservice.model.DomainModels.OrderServiceDetailView;
import com.autoservice.model.DomainModels.UnpaidOrderView;
import com.autoservice.model.DomainModels.WorkerStatsView;
import com.autoservice.model.UserSession;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Раздел «Отчёты»: семь аналитических бизнес-отчётов и выгрузка в CSV для Excel.
 */
public class ReportsPanel extends JPanel {

    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm");

    private final UserSession session;
    private final ReportRepository reportRepo;
    private final Consumer<String> statusConsumer;

    private final JTabbedPane tabs;
    private final JButton refreshButton;
    private final JButton exportCsvButton;
    private final JLabel summaryLabel;
    private boolean initialized;

    // 1. Сводка по заказам
    private JTextField ordersSearchField;
    private JComboBox<PaymentFilterOption> ordersPaymentCombo;
    private OrdersSummaryModel ordersModel;
    private JTable ordersTable;

    // 2. Неоплаченные заказы
    private UnpaidOrdersModel unpaidModel;
    private JTable unpaidTable;

    // 3. Услуги по заказам
    private JTextField serviceOrderNoField;
    private OrderServicesModel orderServicesModel;
    private JTable orderServicesTable;

    // 4. Запчасти по заказам
    private JTextField partOrderNoField;
    private OrderPartsModel orderPartsModel;
    private JTable orderPartsTable;

    // 5. Выработка мастеров
    private WorkerStatsModel workerStatsModel;
    private JTable workerStatsTable;

    // 6. Сервисная книжка авто
    private JTextField carLedgerFilterField;
    private CarLedgerModel carLedgerModel;
    private JTable carLedgerTable;

    // 7. Клиенты и скидки
    private JTextField clientsCardsSearchField;
    private ClientsWithCardsModel clientsWithCardsModel;
    private JTable clientsWithCardsTable;

    private final List<JTable> reportTables = new ArrayList<>();
    private final List<String> reportFileSlugs = List.of(
            "svodka_zakazov",
            "neoplachennye_zakazy",
            "uslugi_po_zakazam",
            "zapchasti_po_zakazam",
            "vyrabotka_masterov",
            "servisnaya_knizhka",
            "klienty_i_skidki"
    );
    private final String[] summaryTexts = new String[7];

    public ReportsPanel(
            UserSession session,
            ReportRepository reportRepo,
            Consumer<String> statusConsumer
    ) {
        this.session = Objects.requireNonNull(session, "session");
        this.reportRepo = Objects.requireNonNull(reportRepo, "reportRepo");
        this.statusConsumer = statusConsumer != null ? statusConsumer : msg -> {};

        for (int i = 0; i < summaryTexts.length; i++) {
            summaryTexts[i] = "Записей в отчёте: 0";
        }

        setLayout(new BorderLayout(0, 14));
        setBackground(DesktopStyle.BG_APP);
        setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));

        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setOpaque(false);

        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        JLabel titleLabel = DesktopStyle.titleLabel("Отчёты");
        titleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel subtitleLabel = DesktopStyle.subtitleLabel(
                "Сводная аналитика по заказам, задолженности, выполненным работам, мастерам, автомобилям и клиентам."
        );
        subtitleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        titles.add(titleLabel);
        titles.add(Box.createVerticalStrut(4));
        titles.add(subtitleLabel);

        refreshButton = DesktopStyle.primaryButton("Обновить отчёт");
        refreshButton.addActionListener(e -> refreshData());

        exportCsvButton = DesktopStyle.secondaryButton("Выгрузить в CSV");
        exportCsvButton.addActionListener(e -> exportActiveReportCsv());

        JPanel headerActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        headerActions.setOpaque(false);
        headerActions.add(exportCsvButton);
        headerActions.add(refreshButton);

        header.add(titles, BorderLayout.CENTER);
        header.add(headerActions, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        tabs = new JTabbedPane(JTabbedPane.TOP, JTabbedPane.SCROLL_TAB_LAYOUT);
        tabs.setFont(DesktopStyle.boldFont(13));
        tabs.addTab("Сводка по заказам", buildOrdersSummaryTab());
        tabs.addTab("Неоплаченные заказы", buildUnpaidOrdersTab());
        tabs.addTab("Услуги по заказам", buildOrderServicesTab());
        tabs.addTab("Запчасти по заказам", buildOrderPartsTab());
        tabs.addTab("Выработка мастеров", buildWorkerStatsTab());
        tabs.addTab("Сервисная книжка авто", buildCarLedgerTab());
        tabs.addTab("Клиенты и скидки", buildClientsWithCardsTab());

        tabs.addChangeListener(e -> {
            updateSummaryLabel();
            if (initialized) {
                refreshData();
            }
        });

        add(tabs, BorderLayout.CENTER);

        JPanel footer = DesktopStyle.createCard(new BorderLayout(), 10);
        summaryLabel = DesktopStyle.label("Записей в отчёте: 0", 13, java.awt.Font.BOLD, DesktopStyle.TEXT_PRIMARY);
        footer.add(summaryLabel, BorderLayout.WEST);
        add(footer, BorderLayout.SOUTH);

        initialized = true;
    }

    /**
     * Загружает данные активного отчёта асинхронно.
     */
    public void refreshData() {
        int idx = tabs.getSelectedIndex();
        switch (idx) {
            case 0 -> loadOrdersSummary();
            case 1 -> loadUnpaidOrders();
            case 2 -> loadOrderServices();
            case 3 -> loadOrderParts();
            case 4 -> loadWorkerStats();
            case 5 -> loadCarLedger();
            case 6 -> loadClientsWithCards();
            default -> loadOrdersSummary();
        }
    }

    // -------------------------------------------------------------------------
    // Построение 7 отчётных вкладок
    // -------------------------------------------------------------------------

    private JPanel buildOrdersSummaryTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filters.setOpaque(false);
        ordersSearchField = DesktopStyle.createSearchField("Поиск по заказу, клиенту, авто, мастеру…");
        ordersPaymentCombo = new JComboBox<>(new PaymentFilterOption[]{
                new PaymentFilterOption("Все заказы", null),
                new PaymentFilterOption("Только оплаченные", Boolean.TRUE),
                new PaymentFilterOption("Только неоплаченные", Boolean.FALSE)
        });
        ordersPaymentCombo.setFont(DesktopStyle.regularFont(13));
        JButton applyBtn = DesktopStyle.secondaryButton("Сформировать");
        JButton resetBtn = DesktopStyle.secondaryButton("Сбросить");

        applyBtn.addActionListener(e -> loadOrdersSummary());
        ordersSearchField.addActionListener(e -> loadOrdersSummary());
        ordersPaymentCombo.addActionListener(e -> {
            if (initialized) {
                loadOrdersSummary();
            }
        });
        resetBtn.addActionListener(e -> {
            ordersSearchField.setText("");
            ordersPaymentCombo.setSelectedIndex(0);
            loadOrdersSummary();
        });

        filters.add(ordersSearchField);
        filters.add(ordersPaymentCombo);
        filters.add(applyBtn);
        filters.add(resetBtn);
        root.add(filters, BorderLayout.NORTH);

        ordersModel = new OrdersSummaryModel();
        ordersTable = new JTable(ordersModel);
        DesktopStyle.styleTable(ordersTable);
        ordersTable.getColumnModel().getColumn(0).setMaxWidth(75);
        ordersTable.getColumnModel().getColumn(10).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        reportTables.add(ordersTable);

        root.add(DesktopStyle.wrapScroll(ordersTable), BorderLayout.CENTER);
        return root;
    }

    private JPanel buildUnpaidOrdersTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);
        JLabel note = DesktopStyle.subtitleLabel("Заказы, ожидающие оплаты, отсортированные по длительности ожидания.");
        root.add(note, BorderLayout.NORTH);

        unpaidModel = new UnpaidOrdersModel();
        unpaidTable = new JTable(unpaidModel);
        DesktopStyle.styleTable(unpaidTable);
        unpaidTable.getColumnModel().getColumn(0).setMaxWidth(75);
        unpaidTable.getColumnModel().getColumn(3).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        unpaidTable.getColumnModel().getColumn(10).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        reportTables.add(unpaidTable);

        root.add(DesktopStyle.wrapScroll(unpaidTable), BorderLayout.CENTER);
        return root;
    }

    private JPanel buildOrderServicesTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filters.setOpaque(false);
        serviceOrderNoField = DesktopStyle.createSearchField("№ заказа (необязательно)…");
        serviceOrderNoField.setColumns(16);
        JButton applyBtn = DesktopStyle.secondaryButton("Показать");
        JButton resetBtn = DesktopStyle.secondaryButton("Все заказы");

        applyBtn.addActionListener(e -> loadOrderServices());
        serviceOrderNoField.addActionListener(e -> loadOrderServices());
        resetBtn.addActionListener(e -> {
            serviceOrderNoField.setText("");
            loadOrderServices();
        });

        filters.add(DesktopStyle.label("Фильтр по заказу:", 13, java.awt.Font.BOLD, DesktopStyle.TEXT_PRIMARY));
        filters.add(serviceOrderNoField);
        filters.add(applyBtn);
        filters.add(resetBtn);
        root.add(filters, BorderLayout.NORTH);

        orderServicesModel = new OrderServicesModel();
        orderServicesTable = new JTable(orderServicesModel);
        DesktopStyle.styleTable(orderServicesTable);
        orderServicesTable.getColumnModel().getColumn(0).setMaxWidth(75);
        orderServicesTable.getColumnModel().getColumn(8).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        orderServicesTable.getColumnModel().getColumn(9).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        orderServicesTable.getColumnModel().getColumn(10).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        reportTables.add(orderServicesTable);

        root.add(DesktopStyle.wrapScroll(orderServicesTable), BorderLayout.CENTER);
        return root;
    }

    private JPanel buildOrderPartsTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filters.setOpaque(false);
        partOrderNoField = DesktopStyle.createSearchField("№ заказа (необязательно)…");
        partOrderNoField.setColumns(16);
        JButton applyBtn = DesktopStyle.secondaryButton("Показать");
        JButton resetBtn = DesktopStyle.secondaryButton("Все заказы");

        applyBtn.addActionListener(e -> loadOrderParts());
        partOrderNoField.addActionListener(e -> loadOrderParts());
        resetBtn.addActionListener(e -> {
            partOrderNoField.setText("");
            loadOrderParts();
        });

        filters.add(DesktopStyle.label("Фильтр по заказу:", 13, java.awt.Font.BOLD, DesktopStyle.TEXT_PRIMARY));
        filters.add(partOrderNoField);
        filters.add(applyBtn);
        filters.add(resetBtn);
        root.add(filters, BorderLayout.NORTH);

        orderPartsModel = new OrderPartsModel();
        orderPartsTable = new JTable(orderPartsModel);
        DesktopStyle.styleTable(orderPartsTable);
        orderPartsTable.getColumnModel().getColumn(0).setMaxWidth(75);
        orderPartsTable.getColumnModel().getColumn(7).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        orderPartsTable.getColumnModel().getColumn(8).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        orderPartsTable.getColumnModel().getColumn(9).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        reportTables.add(orderPartsTable);

        root.add(DesktopStyle.wrapScroll(orderPartsTable), BorderLayout.CENTER);
        return root;
    }

    private JPanel buildWorkerStatsTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);
        JLabel note = DesktopStyle.subtitleLabel("Количество выполненных, оплаченных и открытых заказов и выручка по каждому мастеру.");
        root.add(note, BorderLayout.NORTH);

        workerStatsModel = new WorkerStatsModel();
        workerStatsTable = new JTable(workerStatsModel);
        DesktopStyle.styleTable(workerStatsTable);
        workerStatsTable.getColumnModel().getColumn(0).setMaxWidth(65);
        workerStatsTable.getColumnModel().getColumn(5).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        workerStatsTable.getColumnModel().getColumn(6).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        workerStatsTable.getColumnModel().getColumn(7).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        workerStatsTable.getColumnModel().getColumn(8).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        reportTables.add(workerStatsTable);

        root.add(DesktopStyle.wrapScroll(workerStatsTable), BorderLayout.CENTER);
        return root;
    }

    private JPanel buildCarLedgerTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filters.setOpaque(false);
        carLedgerFilterField = DesktopStyle.createSearchField("Госномер, № книжки, марка или клиент…");
        JButton applyBtn = DesktopStyle.secondaryButton("Найти");
        JButton resetBtn = DesktopStyle.secondaryButton("Сбросить");

        applyBtn.addActionListener(e -> loadCarLedger());
        carLedgerFilterField.addActionListener(e -> loadCarLedger());
        resetBtn.addActionListener(e -> {
            carLedgerFilterField.setText("");
            loadCarLedger();
        });

        filters.add(carLedgerFilterField);
        filters.add(applyBtn);
        filters.add(resetBtn);
        root.add(filters, BorderLayout.NORTH);

        carLedgerModel = new CarLedgerModel();
        carLedgerTable = new JTable(carLedgerModel);
        DesktopStyle.styleTable(carLedgerTable);
        carLedgerTable.getColumnModel().getColumn(0).setMaxWidth(85);
        carLedgerTable.getColumnModel().getColumn(11).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        reportTables.add(carLedgerTable);

        root.add(DesktopStyle.wrapScroll(carLedgerTable), BorderLayout.CENTER);
        return root;
    }

    private JPanel buildClientsWithCardsTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filters.setOpaque(false);
        clientsCardsSearchField = DesktopStyle.createSearchField("ФИО клиента, телефон или № карты…");
        JButton applyBtn = DesktopStyle.secondaryButton("Найти");
        JButton resetBtn = DesktopStyle.secondaryButton("Сбросить");

        applyBtn.addActionListener(e -> loadClientsWithCards());
        clientsCardsSearchField.addActionListener(e -> loadClientsWithCards());
        resetBtn.addActionListener(e -> {
            clientsCardsSearchField.setText("");
            loadClientsWithCards();
        });

        filters.add(clientsCardsSearchField);
        filters.add(applyBtn);
        filters.add(resetBtn);
        root.add(filters, BorderLayout.NORTH);

        clientsWithCardsModel = new ClientsWithCardsModel();
        clientsWithCardsTable = new JTable(clientsWithCardsModel);
        DesktopStyle.styleTable(clientsWithCardsTable);
        clientsWithCardsTable.getColumnModel().getColumn(0).setMaxWidth(65);
        clientsWithCardsTable.getColumnModel().getColumn(5).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        clientsWithCardsTable.getColumnModel().getColumn(7).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        reportTables.add(clientsWithCardsTable);

        root.add(DesktopStyle.wrapScroll(clientsWithCardsTable), BorderLayout.CENTER);
        return root;
    }

    // -------------------------------------------------------------------------
    // Загрузка отчётов
    // -------------------------------------------------------------------------

    private void loadOrdersSummary() {
        String search = ordersSearchField.getText();
        PaymentFilterOption selected = (PaymentFilterOption) ordersPaymentCombo.getSelectedItem();
        Boolean paymentFilter = selected == null ? null : selected.paymentState();

        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Формирование сводки по заказам…",
                () -> reportRepo.getOrdersFull(session, search, paymentFilter),
                items -> {
                    ordersModel.setRows(items);
                    BigDecimal sum = items.stream()
                            .map(OrderFullView::totalCost)
                            .filter(Objects::nonNull)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    setSummary(0, "Заказов: " + items.size() + "   |   Общая сумма: " + DesktopStyle.formatCurrency(sum));
                }
        );
    }

    private void loadUnpaidOrders() {
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Загрузка неоплаченных заказов…",
                () -> reportRepo.getUnpaidOrders(session),
                items -> {
                    unpaidModel.setRows(items);
                    BigDecimal debt = items.stream()
                            .map(UnpaidOrderView::totalCost)
                            .filter(Objects::nonNull)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    setSummary(1, "Неоплаченных заказов: " + items.size() + "   |   К оплате: " + DesktopStyle.formatCurrency(debt));
                }
        );
    }

    private void loadOrderServices() {
        Integer orderId = parseOptionalOrderId(serviceOrderNoField);
        if (orderId != null && orderId < 0) {
            return;
        }
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Загрузка отчёта по услугам…",
                () -> reportRepo.getOrderServicesDetail(session, orderId),
                items -> {
                    orderServicesModel.setRows(items);
                    BigDecimal sum = items.stream()
                            .map(OrderServiceDetailView::lineTotal)
                            .filter(Objects::nonNull)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    setSummary(2, "Позиций услуг: " + items.size() + "   |   Сумма без скидки: " + DesktopStyle.formatCurrency(sum));
                }
        );
    }

    private void loadOrderParts() {
        Integer orderId = parseOptionalOrderId(partOrderNoField);
        if (orderId != null && orderId < 0) {
            return;
        }
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Загрузка отчёта по запчастям…",
                () -> reportRepo.getOrderPartsDetail(session, orderId),
                items -> {
                    orderPartsModel.setRows(items);
                    BigDecimal sum = items.stream()
                            .map(OrderPartDetailView::lineTotal)
                            .filter(Objects::nonNull)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    setSummary(3, "Позиций запчастей: " + items.size() + "   |   Сумма без скидки: " + DesktopStyle.formatCurrency(sum));
                }
        );
    }

    private void loadWorkerStats() {
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Расчёт выработки мастеров…",
                () -> reportRepo.getWorkerStats(session),
                items -> {
                    workerStatsModel.setRows(items);
                    BigDecimal revenue = items.stream()
                            .map(WorkerStatsView::totalRevenue)
                            .filter(Objects::nonNull)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    setSummary(4, "Мастеров: " + items.size() + "   |   Совокупная выручка: " + DesktopStyle.formatCurrency(revenue));
                }
        );
    }

    private void loadCarLedger() {
        String filter = carLedgerFilterField.getText();
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Загрузка сервисной книжки…",
                () -> reportRepo.getCarLedgerHistory(session, filter),
                items -> {
                    carLedgerModel.setRows(items);
                    setSummary(5, "Записей сервисной истории: " + items.size());
                }
        );
    }

    private void loadClientsWithCards() {
        String filter = clientsCardsSearchField.getText();
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Загрузка отчёта по клиентам и скидкам…",
                () -> reportRepo.getClientsWithCards(session, filter),
                items -> {
                    clientsWithCardsModel.setRows(items);
                    long withCards = items.stream().filter(c -> c.cardNo() != null).count();
                    setSummary(6, "Клиентов: " + items.size() + "   |   Со скидочной картой: " + withCards);
                }
        );
    }

    private Integer parseOptionalOrderId(JTextField field) {
        String raw = ErrorTranslator.trimToNull(field.getText());
        if (raw == null) {
            return null;
        }
        try {
            int val = Integer.parseInt(raw.replace(" ", ""));
            if (val <= 0) {
                Dialogs.showWarning(this, "Некорректный фильтр", "Номер заказа должен быть положительным целым числом.");
                field.requestFocusInWindow();
                return -1;
            }
            return val;
        } catch (NumberFormatException ex) {
            Dialogs.showWarning(this, "Некорректный фильтр", "Номер заказа должен содержать только цифры.");
            field.requestFocusInWindow();
            return -1;
        }
    }

    private void setSummary(int tabIndex, String text) {
        summaryTexts[tabIndex] = text;
        updateSummaryLabel();
        statusConsumer.accept(text);
    }

    private void updateSummaryLabel() {
        int idx = tabs.getSelectedIndex();
        if (idx >= 0 && idx < summaryTexts.length) {
            summaryLabel.setText(summaryTexts[idx]);
        }
    }

    // -------------------------------------------------------------------------
    // Выгрузка в CSV (UTF-8 с BOM для корректного открытия в Excel)
    // -------------------------------------------------------------------------

    private void exportActiveReportCsv() {
        int idx = tabs.getSelectedIndex();
        if (idx < 0 || idx >= reportTables.size()) {
            return;
        }
        JTable activeTable = reportTables.get(idx);
        TableModel model = activeTable.getModel();

        if (model.getRowCount() == 0) {
            Dialogs.showWarning(this, "Выгрузка в CSV", "Отчёт не содержит данных для выгрузки. Сначала обновите отчёт.");
            return;
        }

        String slug = reportFileSlugs.get(idx);
        String defaultName = "otchet_" + slug + "_" + LocalDateTime.now().format(FILE_STAMP) + ".csv";

        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Сохранить отчёт в CSV");
        chooser.setFileFilter(new FileNameExtensionFilter("Файлы CSV (*.csv)", "csv"));
        chooser.setSelectedFile(new File(defaultName));

        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }

        Path target = chooser.getSelectedFile().toPath();
        if (!target.getFileName().toString().toLowerCase(DesktopStyle.RU_LOCALE).endsWith(".csv")) {
            target = target.resolveSibling(target.getFileName() + ".csv");
        }

        List<String[]> snapshot = snapshotTable(model);
        Path finalTarget = target;

        Dialogs.runAsync(
                this,
                exportCsvButton,
                statusConsumer,
                "Выгрузка отчёта в CSV…",
                () -> {
                    writeCsvUtf8Bom(finalTarget, snapshot);
                    return finalTarget;
                },
                savedPath -> Dialogs.showInfo(
                        this,
                        "Выгрузка завершена",
                        "Отчёт успешно сохранён в файл:\n" + savedPath.toAbsolutePath()
                )
        );
    }

    private static List<String[]> snapshotTable(TableModel model) {
        int cols = model.getColumnCount();
        int rows = model.getRowCount();
        List<String[]> data = new ArrayList<>(rows + 1);

        String[] header = new String[cols];
        for (int c = 0; c < cols; c++) {
            header[c] = model.getColumnName(c);
        }
        data.add(header);

        for (int r = 0; r < rows; r++) {
            String[] row = new String[cols];
            for (int c = 0; c < cols; c++) {
                Object val = model.getValueAt(r, c);
                row[c] = val == null ? "" : val.toString();
            }
            data.add(row);
        }
        return data;
    }

    private static void writeCsvUtf8Bom(Path path, List<String[]> rows) throws IOException {
        try (BufferedOutputStream bos = new BufferedOutputStream(Files.newOutputStream(path))) {
            // Маркер UTF-8 BOM для автоматического распознавания кириллицы в Excel
            bos.write(0xEF);
            bos.write(0xBB);
            bos.write(0xBF);
            try (Writer writer = new OutputStreamWriter(bos, StandardCharsets.UTF_8)) {
                for (String[] row : rows) {
                    for (int i = 0; i < row.length; i++) {
                        if (i > 0) {
                            writer.write(';');
                        }
                        writer.write(escapeCsvCell(row[i]));
                    }
                    writer.write("\r\n");
                }
                writer.flush();
            }
        }
    }

    private static String escapeCsvCell(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuotes = value.indexOf(';') >= 0
                || value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needsQuotes) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }

    private static String safe(String text) {
        return text == null || text.isBlank() ? "—" : text;
    }

    private record PaymentFilterOption(String label, Boolean paymentState) {
        @Override
        public String toString() {
            return label;
        }
    }

    // -------------------------------------------------------------------------
    // Модели отчётов
    // -------------------------------------------------------------------------

    private static final class OrdersSummaryModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "№ заказа", "Номер счёта", "Дата", "Госномер", "Автомобиль",
                "Клиент", "Телефон", "Скидка", "Мастер", "Причина", "Итого", "Оплата"
        };
        private List<OrderFullView> rows = List.of();

        void setRows(List<OrderFullView> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            OrderFullView o = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> o.orderId();
                case 1 -> safe(o.accountNo());
                case 2 -> DesktopStyle.formatDateTime(o.serviceDate());
                case 3 -> safe(o.carNumber());
                case 4 -> safe(o.carMark()) + " (" + o.manufactureYear() + ")";
                case 5 -> safe(o.clientName());
                case 6 -> safe(o.clientPhone());
                case 7 -> o.cardDiscount() == null ? "—" : DesktopStyle.formatPercent(o.cardDiscount());
                case 8 -> safe(o.workerFio());
                case 9 -> safe(o.reason());
                case 10 -> DesktopStyle.formatCurrency(o.totalCost());
                case 11 -> o.paymentState() ? "Оплачен" : "Не оплачен";
                default -> "";
            };
        }
    }

    private static final class UnpaidOrdersModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "№ заказа", "Номер счёта", "Дата", "Ожидание (дн.)", "Клиент",
                "Телефон", "Госномер", "Автомобиль", "Мастер", "Причина", "К оплате"
        };
        private List<UnpaidOrderView> rows = List.of();

        void setRows(List<UnpaidOrderView> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            UnpaidOrderView o = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> o.orderId();
                case 1 -> safe(o.accountNo());
                case 2 -> DesktopStyle.formatDateTime(o.serviceDate());
                case 3 -> o.daysOverdue();
                case 4 -> safe(o.clientName());
                case 5 -> safe(o.clientPhone());
                case 6 -> safe(o.carNumber());
                case 7 -> safe(o.carMark());
                case 8 -> safe(o.workerFio());
                case 9 -> safe(o.reason());
                case 10 -> DesktopStyle.formatCurrency(o.totalCost());
                default -> "";
            };
        }
    }

    private static final class OrderServicesModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "№ заказа", "Номер счёта", "Дата", "Госномер", "Автомобиль",
                "Клиент", "Услуга", "Категория", "Кол-во", "Цена", "Сумма"
        };
        private List<OrderServiceDetailView> rows = List.of();

        void setRows(List<OrderServiceDetailView> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            OrderServiceDetailView r = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> r.orderId();
                case 1 -> safe(r.accountNo());
                case 2 -> DesktopStyle.formatDateTime(r.serviceDate());
                case 3 -> safe(r.carNumber());
                case 4 -> safe(r.carMark());
                case 5 -> safe(r.clientName());
                case 6 -> safe(r.serviceName());
                case 7 -> safe(r.serviceType());
                case 8 -> r.serviceQuantity();
                case 9 -> DesktopStyle.formatCurrency(r.servicePrice());
                case 10 -> DesktopStyle.formatCurrency(r.lineTotal());
                default -> "";
            };
        }
    }

    private static final class OrderPartsModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "№ заказа", "Номер счёта", "Дата", "Госномер", "Автомобиль",
                "Клиент", "Запчасть", "Кол-во", "Цена", "Сумма"
        };
        private List<OrderPartDetailView> rows = List.of();

        void setRows(List<OrderPartDetailView> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            OrderPartDetailView r = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> r.orderId();
                case 1 -> safe(r.accountNo());
                case 2 -> DesktopStyle.formatDateTime(r.serviceDate());
                case 3 -> safe(r.carNumber());
                case 4 -> safe(r.carMark());
                case 5 -> safe(r.clientName());
                case 6 -> safe(r.sparePartName());
                case 7 -> r.quantity();
                case 8 -> DesktopStyle.formatCurrency(r.partPrice());
                case 9 -> DesktopStyle.formatCurrency(r.lineTotal());
                default -> "";
            };
        }
    }

    private static final class WorkerStatsModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "№", "ФИО мастера", "Должность", "Стаж / квалификация",
                "Статус", "Всего заказов", "Оплачено", "В работе", "Выручка"
        };
        private List<WorkerStatsView> rows = List.of();

        void setRows(List<WorkerStatsView> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            WorkerStatsView w = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> w.workerId();
                case 1 -> safe(w.workerFio());
                case 2 -> safe(w.position());
                case 3 -> safe(w.experience());
                case 4 -> w.active() ? "Активен" : "Неактивен";
                case 5 -> w.totalOrders();
                case 6 -> w.paidOrders();
                case 7 -> w.openOrders();
                case 8 -> DesktopStyle.formatCurrency(w.totalRevenue());
                default -> "";
            };
        }
    }

    private static final class CarLedgerModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "№ книжки", "Госномер", "Автомобиль", "Год", "Клиент",
                "№ карты", "Скидка", "№ заказа", "Дата", "Причина",
                "Неисправности", "Сумма", "Оплата", "Мастер"
        };
        private List<CarLedgerHistoryView> rows = List.of();

        void setRows(List<CarLedgerHistoryView> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            CarLedgerHistoryView h = rows.get(rowIndex);
            String paymentText = h.paymentState() == null ? "—" : (h.paymentState() ? "Оплачен" : "Не оплачен");
            return switch (columnIndex) {
                case 0 -> h.ledgerNo();
                case 1 -> safe(h.carNumber());
                case 2 -> safe(h.carMark());
                case 3 -> h.manufactureYear();
                case 4 -> safe(h.clientName());
                case 5 -> h.cardNo() == null ? "—" : h.cardNo();
                case 6 -> h.discountPct() == null ? "—" : DesktopStyle.formatPercent(h.discountPct());
                case 7 -> h.orderId() == null ? "—" : h.orderId();
                case 8 -> DesktopStyle.formatDateTime(h.serviceDate());
                case 9 -> safe(h.reason());
                case 10 -> safe(h.defects());
                case 11 -> DesktopStyle.formatCurrency(h.totalCost());
                case 12 -> paymentText;
                case 13 -> safe(h.workerFio());
                default -> "";
            };
        }
    }

    private static final class ClientsWithCardsModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "№", "ФИО клиента", "Телефон", "Категория",
                "№ карты", "Скидка", "Дата выдачи", "Автомобилей"
        };
        private List<ClientWithCardView> rows = List.of();

        void setRows(List<ClientWithCardView> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            ClientWithCardView c = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> c.clientId();
                case 1 -> safe(c.clientName());
                case 2 -> safe(c.phone());
                case 3 -> c.regular() ? "Постоянный клиент" : "Обычный клиент";
                case 4 -> c.cardNo() == null ? "Нет карты" : c.cardNo();
                case 5 -> c.discountPct() == null ? "—" : DesktopStyle.formatPercent(c.discountPct());
                case 6 -> DesktopStyle.formatDate(c.cardStart());
                case 7 -> c.carsCount();
                default -> "";
            };
        }
    }
}
