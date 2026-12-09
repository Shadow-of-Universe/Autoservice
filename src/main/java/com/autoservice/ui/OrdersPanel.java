package com.autoservice.ui;

import com.autoservice.db.CatalogRepository;
import com.autoservice.db.ClientRepository;
import com.autoservice.db.ClientRepository.CarWithClient;
import com.autoservice.db.ErrorTranslator;
import com.autoservice.db.ErrorTranslator.ValidationException;
import com.autoservice.db.OrderRepository;
import com.autoservice.model.DomainModels.OrderFullView;
import com.autoservice.model.DomainModels.OrderServiceLine;
import com.autoservice.model.DomainModels.OrderSparePartLine;
import com.autoservice.model.DomainModels.PaymentAuditEntry;
import com.autoservice.model.DomainModels.SavepointCheckoutResult;
import com.autoservice.model.DomainModels.ServiceItem;
import com.autoservice.model.DomainModels.ServiceOrder;
import com.autoservice.model.DomainModels.SparePart;
import com.autoservice.model.DomainModels.Worker;
import com.autoservice.model.UserSession;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.math.BigDecimal;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Рабочий экран управления заказами на обслуживание, их позициями и оплатой.
 */
public class OrdersPanel extends JPanel {

    private final UserSession session;
    private final OrderRepository orderRepo;
    private final ClientRepository clientRepo;
    private final CatalogRepository catalogRepo;
    private final Consumer<String> statusConsumer;

    private final JTextField searchField;
    private final JComboBox<PaymentFilterItem> filterCombo;
    private final JButton refreshButton;
    private final JButton newOrderButton;
    private final JButton complexCheckoutButton;
    private final JButton editOrderButton;
    private final JButton payOrderButton;
    private final JButton deleteOrderButton;

    private final DefaultTableModel ordersTableModel;
    private final JTable ordersTable;
    private List<OrderFullView> loadedOrders = new ArrayList<>();
    private boolean updatingSelection;
    private Integer activeDetailOrderId;

    // Сводка выбранного заказа
    private final JLabel detailOrderNoLabel = DesktopStyle.label("Выберите заказ из списка", 16, Font.BOLD, DesktopStyle.TEXT_PRIMARY);
    private final JLabel detailAccountNoLabel = DesktopStyle.subtitleLabel("Счёт: —");
    private final JLabel detailClientLabel = DesktopStyle.label("Клиент: —", 13, Font.PLAIN, DesktopStyle.TEXT_PRIMARY);
    private final JPanel detailClientBadgeHolder = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    private final JLabel detailDiscountLabel = DesktopStyle.label("Скидка: —", 13, Font.PLAIN, DesktopStyle.TEXT_PRIMARY);
    private final JLabel detailCarLabel = DesktopStyle.label("Автомобиль: —", 13, Font.PLAIN, DesktopStyle.TEXT_PRIMARY);
    private final JLabel detailWorkerLabel = DesktopStyle.label("Мастер: —", 13, Font.PLAIN, DesktopStyle.TEXT_PRIMARY);
    private final JLabel detailReasonLabel = DesktopStyle.label("Причина: —", 13, Font.PLAIN, DesktopStyle.TEXT_PRIMARY);
    private final JLabel detailDefectsLabel = DesktopStyle.label("Выявленные неисправности: —", 13, Font.PLAIN, DesktopStyle.TEXT_PRIMARY);
    private final JPanel detailPaymentBadgeHolder = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    private final JLabel detailTotalLabel = DesktopStyle.label("Итого: —", 16, Font.BOLD, DesktopStyle.ACCENT_PRIMARY);

    // Вкладка услуг в заказе
    private final DefaultTableModel servicesTableModel;
    private final JTable servicesTable;
    private final JButton addServiceButton;
    private final JButton editServiceButton;
    private final JButton removeServiceButton;
    private List<OrderServiceLine> loadedServices = new ArrayList<>();

    // Вкладка запчастей в заказе
    private final DefaultTableModel partsTableModel;
    private final JTable partsTable;
    private final JButton addPartButton;
    private final JButton editPartButton;
    private final JButton removePartButton;
    private List<OrderSparePartLine> loadedParts = new ArrayList<>();

    // Вкладка истории оплат
    private final DefaultTableModel historyTableModel;
    private final JTable historyTable;

    public OrdersPanel(
            UserSession session,
            OrderRepository orderRepo,
            ClientRepository clientRepo,
            CatalogRepository catalogRepo,
            Consumer<String> statusConsumer
    ) {
        this.session = Objects.requireNonNull(session, "session");
        this.orderRepo = Objects.requireNonNull(orderRepo, "orderRepo");
        this.clientRepo = Objects.requireNonNull(clientRepo, "clientRepo");
        this.catalogRepo = Objects.requireNonNull(catalogRepo, "catalogRepo");
        this.statusConsumer = statusConsumer;

        setLayout(new BorderLayout(0, 12));
        setBackground(DesktopStyle.BG_APP);
        setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));

        // Панель фильтров и действий
        searchField = DesktopStyle.createSearchField("Поиск: заказ, счёт, клиент, госномер…");
        searchField.setPreferredSize(new Dimension(280, 34));
        filterCombo = new JComboBox<>(new PaymentFilterItem[]{
                new PaymentFilterItem("Все заказы", null),
                new PaymentFilterItem("Ожидают оплаты", Boolean.FALSE),
                new PaymentFilterItem("Оплаченные", Boolean.TRUE)
        });
        DesktopStyle.styleInput(filterCombo);
        filterCombo.setPreferredSize(new Dimension(170, 34));

        refreshButton = DesktopStyle.secondaryButton("Обновить");
        newOrderButton = DesktopStyle.primaryButton("+ Новый заказ");
        complexCheckoutButton = DesktopStyle.primaryButton("Комплексное оформление");
        editOrderButton = DesktopStyle.secondaryButton("Изменить заказ");
        payOrderButton = DesktopStyle.successButton("Принять оплату");
        deleteOrderButton = DesktopStyle.dangerButton("Удалить заказ");

        add(buildToolbarCard(), BorderLayout.NORTH);

        // Список заказов
        ordersTableModel = createReadOnlyModel(new String[]{
                "№", "Счёт", "Дата", "Клиент", "Автомобиль", "Мастер", "Причина обращения", "Статус", "Итого"
        });
        ordersTable = new JTable(ordersTableModel);
        DesktopStyle.styleTable(ordersTable);
        configureOrdersTableColumns();

        JPanel ordersCard = DesktopStyle.createCard(new BorderLayout(0, 8), 12);
        ordersCard.setMinimumSize(new Dimension(420, 160));
        ordersCard.add(DesktopStyle.sectionLabel("Список заказов"), BorderLayout.NORTH);
        ordersCard.add(DesktopStyle.wrapScroll(ordersTable), BorderLayout.CENTER);

        // Карточка выбранного заказа
        servicesTableModel = createReadOnlyModel(new String[]{
                "№ поз.", "Услуга", "Кол-во", "Цена", "Сумма"
        });
        servicesTable = new JTable(servicesTableModel);
        DesktopStyle.styleTable(servicesTable);
        configureLineItemTable(servicesTable, 0, 2, 3, 4);

        addServiceButton = DesktopStyle.primaryButton("+ Добавить услугу");
        editServiceButton = DesktopStyle.secondaryButton("Изменить кол-во/цену");
        removeServiceButton = DesktopStyle.dangerButton("Убрать");

        partsTableModel = createReadOnlyModel(new String[]{
                "№ поз.", "Запчасть", "Кол-во", "Цена", "Сумма"
        });
        partsTable = new JTable(partsTableModel);
        DesktopStyle.styleTable(partsTable);
        configureLineItemTable(partsTable, 0, 2, 3, 4);

        addPartButton = DesktopStyle.primaryButton("+ Добавить запчасть");
        editPartButton = DesktopStyle.secondaryButton("Изменить кол-во/цену");
        removePartButton = DesktopStyle.dangerButton("Убрать");

        historyTableModel = createReadOnlyModel(new String[]{
                "Дата и время", "Прежний статус", "Новый статус", "Кем изменено"
        });
        historyTable = new JTable(historyTableModel);
        DesktopStyle.styleTable(historyTable);
        configureHistoryTableColumns();

        JPanel detailCard = buildDetailCard();
        detailCard.setMinimumSize(new Dimension(420, 220));

        JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, ordersCard, detailCard);
        splitPane.setResizeWeight(0.45);
        splitPane.setDividerSize(8);
        splitPane.setBorder(null);
        splitPane.setOpaque(false);
        add(splitPane, BorderLayout.CENTER);

        wireEvents();
        clearDetailPanel();
        updateActionButtonsState();
    }

    public void refreshData() {
        Integer selectedId = getSelectedOrder() != null ? getSelectedOrder().orderId() : null;
        loadOrdersAsync(selectedId, refreshButton);
    }

    private JPanel buildToolbarCard() {
        JPanel card = DesktopStyle.createCard(new BorderLayout(0, 8), 12);

        JPanel topRow = new JPanel(new BorderLayout(10, 0));
        topRow.setOpaque(false);

        JPanel titleBlock = new JPanel();
        titleBlock.setOpaque(false);
        titleBlock.setLayout(new BoxLayout(titleBlock, BoxLayout.Y_AXIS));
        titleBlock.add(DesktopStyle.titleLabel("Заказы"));
        titleBlock.add(DesktopStyle.subtitleLabel("Регистрация обращений, подбор работ и запчастей, оформление и оплата заказов"));
        topRow.add(titleBlock, BorderLayout.WEST);

        JPanel filterBlock = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        filterBlock.setOpaque(false);
        filterBlock.add(searchField);
        filterBlock.add(filterCombo);
        filterBlock.add(refreshButton);
        topRow.add(filterBlock, BorderLayout.EAST);

        JPanel actionsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actionsRow.setOpaque(false);
        actionsRow.add(newOrderButton);
        actionsRow.add(complexCheckoutButton);
        actionsRow.add(editOrderButton);
        actionsRow.add(payOrderButton);
        actionsRow.add(deleteOrderButton);

        card.add(topRow, BorderLayout.NORTH);
        card.add(actionsRow, BorderLayout.SOUTH);
        return card;
    }

    private JPanel buildDetailCard() {
        JPanel card = DesktopStyle.createCard(new BorderLayout(0, 10), 12);

        JPanel summaryHeader = new JPanel(new BorderLayout(12, 8));
        summaryHeader.setOpaque(true);
        summaryHeader.setBackground(DesktopStyle.BG_HEADER_SOFT);
        summaryHeader.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(DesktopStyle.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)
        ));

        JPanel headerTop = new JPanel(new BorderLayout(10, 0));
        headerTop.setOpaque(false);

        JPanel leftTop = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        leftTop.setOpaque(false);
        leftTop.add(detailOrderNoLabel);
        leftTop.add(detailAccountNoLabel);
        leftTop.add(detailPaymentBadgeHolder);

        JPanel rightTop = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightTop.setOpaque(false);
        rightTop.add(detailTotalLabel);

        headerTop.add(leftTop, BorderLayout.WEST);
        headerTop.add(rightTop, BorderLayout.EAST);

        JPanel detailsGrid = new JPanel(new GridBagLayout());
        detailsGrid.setOpaque(false);

        JPanel clientRowPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        clientRowPanel.setOpaque(false);
        clientBadgeHolderWrap(clientRowPanel);

        addSummaryCell(detailsGrid, 0, 0, clientRowPanel);
        addSummaryCell(detailsGrid, 1, 0, detailDiscountLabel);
        addSummaryCell(detailsGrid, 0, 1, detailCarLabel);
        addSummaryCell(detailsGrid, 1, 1, detailWorkerLabel);
        addSummaryCell(detailsGrid, 0, 2, detailReasonLabel);
        addSummaryCell(detailsGrid, 1, 2, detailDefectsLabel);

        summaryHeader.add(headerTop, BorderLayout.NORTH);
        summaryHeader.add(detailsGrid, BorderLayout.CENTER);
        card.add(summaryHeader, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(DesktopStyle.boldFont(13));
        tabs.addTab("Услуги в заказе", buildServicesTab());
        tabs.addTab("Запчасти в заказе", buildPartsTab());
        tabs.addTab("История оплат", buildHistoryTab());
        card.add(tabs, BorderLayout.CENTER);

        return card;
    }

    private void clientBadgeHolderWrap(JPanel clientRowPanel) {
        detailClientBadgeHolder.setOpaque(false);
        detailPaymentBadgeHolder.setOpaque(false);
        clientRowPanel.add(detailClientLabel);
        clientRowPanel.add(detailClientBadgeHolder);
    }

    private void addSummaryCell(JPanel grid, int col, int row, Component comp) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = col;
        gbc.gridy = row;
        gbc.weightx = 0.5;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(2, 2, 2, 12);
        grid.add(comp, gbc);
    }

    private JPanel buildServicesTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(DesktopStyle.BG_CARD);
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.setOpaque(false);
        actions.add(addServiceButton);
        actions.add(editServiceButton);
        actions.add(removeServiceButton);

        panel.add(actions, BorderLayout.NORTH);
        panel.add(DesktopStyle.wrapScroll(servicesTable), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildPartsTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(DesktopStyle.BG_CARD);
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.setOpaque(false);
        actions.add(addPartButton);
        actions.add(editPartButton);
        actions.add(removePartButton);

        panel.add(actions, BorderLayout.NORTH);
        panel.add(DesktopStyle.wrapScroll(partsTable), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildHistoryTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(DesktopStyle.BG_CARD);
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        panel.add(DesktopStyle.wrapScroll(historyTable), BorderLayout.CENTER);
        return panel;
    }

    private void configureOrdersTableColumns() {
        ordersTable.getColumnModel().getColumn(0).setPreferredWidth(55);
        ordersTable.getColumnModel().getColumn(0).setMaxWidth(75);
        ordersTable.getColumnModel().getColumn(1).setPreferredWidth(95);
        ordersTable.getColumnModel().getColumn(2).setPreferredWidth(125);
        ordersTable.getColumnModel().getColumn(3).setPreferredWidth(175);
        ordersTable.getColumnModel().getColumn(4).setPreferredWidth(165);
        ordersTable.getColumnModel().getColumn(5).setPreferredWidth(165);
        ordersTable.getColumnModel().getColumn(6).setPreferredWidth(190);
        ordersTable.getColumnModel().getColumn(7).setPreferredWidth(105);
        ordersTable.getColumnModel().getColumn(8).setPreferredWidth(110);

        ordersTable.getColumnModel().getColumn(0).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        ordersTable.getColumnModel().getColumn(8).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        ordersTable.getColumnModel().getColumn(7).setCellRenderer(new PaymentStatusCellRenderer());
    }

    private void configureLineItemTable(JTable table, int idCol, int qtyCol, int priceCol, int totalCol) {
        table.getColumnModel().getColumn(idCol).setPreferredWidth(65);
        table.getColumnModel().getColumn(idCol).setMaxWidth(90);
        table.getColumnModel().getColumn(1).setPreferredWidth(260);
        table.getColumnModel().getColumn(qtyCol).setPreferredWidth(80);
        table.getColumnModel().getColumn(priceCol).setPreferredWidth(115);
        table.getColumnModel().getColumn(totalCol).setPreferredWidth(120);

        table.getColumnModel().getColumn(idCol).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        table.getColumnModel().getColumn(qtyCol).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        table.getColumnModel().getColumn(priceCol).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        table.getColumnModel().getColumn(totalCol).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
    }

    private void configureHistoryTableColumns() {
        historyTable.getColumnModel().getColumn(0).setPreferredWidth(150);
        historyTable.getColumnModel().getColumn(1).setPreferredWidth(130);
        historyTable.getColumnModel().getColumn(2).setPreferredWidth(130);
        historyTable.getColumnModel().getColumn(3).setPreferredWidth(180);
    }

    private void wireEvents() {
        refreshButton.addActionListener(e -> refreshData());
        searchField.addActionListener(e -> refreshData());
        filterCombo.addActionListener(e -> refreshData());

        ordersTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !updatingSelection) {
                onOrderSelectionChanged();
            }
        });
        servicesTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateActionButtonsState();
            }
        });
        partsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateActionButtonsState();
            }
        });

        newOrderButton.addActionListener(e -> openNewOrderDialog());
        complexCheckoutButton.addActionListener(e -> openComplexCheckoutDialog());
        editOrderButton.addActionListener(e -> openEditOrderDialog());
        payOrderButton.addActionListener(e -> openPayOrderDialog());
        deleteOrderButton.addActionListener(e -> deleteSelectedOrder());

        addServiceButton.addActionListener(e -> openAddServiceDialog());
        editServiceButton.addActionListener(e -> openEditServiceDialog());
        removeServiceButton.addActionListener(e -> removeSelectedService());

        addPartButton.addActionListener(e -> openAddPartDialog());
        editPartButton.addActionListener(e -> openEditPartDialog());
        removePartButton.addActionListener(e -> removeSelectedPart());
    }

    private void loadOrdersAsync(Integer preferredOrderId, Component trigger) {
        String search = searchField.getText();
        PaymentFilterItem filter = (PaymentFilterItem) filterCombo.getSelectedItem();
        Boolean paymentFilter = filter != null ? filter.paymentState() : null;

        Dialogs.runAsync(
                this,
                trigger,
                statusConsumer,
                "Загрузка списка заказов…",
                () -> orderRepo.listOrders(session, search, paymentFilter),
                orders -> {
                    updatingSelection = true;
                    try {
                        loadedOrders = orders != null ? orders : List.of();
                        ordersTableModel.setRowCount(0);
                        int rowToSelect = -1;
                        for (int i = 0; i < loadedOrders.size(); i++) {
                            OrderFullView o = loadedOrders.get(i);
                            ordersTableModel.addRow(new Object[]{
                                    o.orderId(),
                                    nonBlankOrDash(o.accountNo()),
                                    DesktopStyle.formatDateTime(o.serviceDate()),
                                    o.clientName(),
                                    formatCarSummary(o),
                                    o.workerFio(),
                                    o.reason(),
                                    o.paymentState(),
                                    DesktopStyle.formatCurrency(o.totalCost())
                            });
                            if (preferredOrderId != null && o.orderId() == preferredOrderId) {
                                rowToSelect = i;
                            }
                        }
                        if (rowToSelect < 0 && !loadedOrders.isEmpty()) {
                            rowToSelect = 0;
                        }
                        if (rowToSelect >= 0) {
                            ordersTable.setRowSelectionInterval(rowToSelect, rowToSelect);
                        } else {
                            ordersTable.clearSelection();
                        }
                    } finally {
                        updatingSelection = false;
                    }
                    onOrderSelectionChanged();
                }
        );
    }

    private void onOrderSelectionChanged() {
        OrderFullView selected = getSelectedOrder();
        if (selected == null) {
            activeDetailOrderId = null;
            clearDetailPanel();
            updateActionButtonsState();
            return;
        }
        activeDetailOrderId = selected.orderId();
        renderOrderSummary(selected);
        updateActionButtonsState();
        loadOrderDetailsAsync(selected.orderId());
    }

    private void loadOrderDetailsAsync(int orderId) {
        Dialogs.runAsync(
                this,
                null,
                statusConsumer,
                "Загрузка состава заказа №" + orderId + "…",
                () -> new OrderDetailsBundle(
                        orderRepo.listOrderServices(session, orderId),
                        orderRepo.listOrderSpareParts(session, orderId),
                        orderRepo.listOrderPaymentHistory(session, orderId)
                ),
                bundle -> {
                    if (activeDetailOrderId == null || activeDetailOrderId != orderId) {
                        return;
                    }
                    loadedServices = bundle.services();
                    servicesTableModel.setRowCount(0);
                    for (OrderServiceLine line : loadedServices) {
                        servicesTableModel.addRow(new Object[]{
                                line.osId(),
                                line.serviceName(),
                                line.quantity(),
                                DesktopStyle.formatCurrency(line.unitPrice()),
                                DesktopStyle.formatCurrency(line.lineTotal())
                        });
                    }

                    loadedParts = bundle.parts();
                    partsTableModel.setRowCount(0);
                    for (OrderSparePartLine line : loadedParts) {
                        partsTableModel.addRow(new Object[]{
                                line.ospId(),
                                line.sparePartName(),
                                line.quantity(),
                                DesktopStyle.formatCurrency(line.unitPrice()),
                                DesktopStyle.formatCurrency(line.lineTotal())
                        });
                    }

                    historyTableModel.setRowCount(0);
                    for (PaymentAuditEntry entry : bundle.history()) {
                        historyTableModel.addRow(new Object[]{
                                DesktopStyle.formatDateTime(entry.changedAt()),
                                formatAuditState(entry.oldState()),
                                formatAuditState(entry.newState()),
                                nonBlankOrDash(entry.changedBy())
                        });
                    }
                    updateActionButtonsState();
                }
        );
    }

    private void renderOrderSummary(OrderFullView o) {
        detailOrderNoLabel.setText("Заказ №" + o.orderId());
        detailAccountNoLabel.setText("Счёт: " + nonBlankOrDash(o.accountNo()));

        detailPaymentBadgeHolder.removeAll();
        detailPaymentBadgeHolder.add(DesktopStyle.paymentStatusBadge(o.paymentState()));
        detailPaymentBadgeHolder.revalidate();
        detailPaymentBadgeHolder.repaint();

        detailClientLabel.setText("Клиент: " + o.clientName()
                + (o.clientPhone() != null && !o.clientPhone().isBlank() ? " (" + o.clientPhone() + ")" : ""));
        detailClientLabel.setToolTipText(detailClientLabel.getText());
        detailClientBadgeHolder.removeAll();
        detailClientBadgeHolder.add(DesktopStyle.regularClientBadge(o.regular()));
        detailClientBadgeHolder.revalidate();
        detailClientBadgeHolder.repaint();

        if (o.cardNo() != null && o.cardDiscount() != null) {
            detailDiscountLabel.setText("Скидка: " + DesktopStyle.formatPercent(o.cardDiscount())
                    + " (карта №" + o.cardNo() + ")");
        } else {
            detailDiscountLabel.setText("Скидка: нет");
        }

        detailCarLabel.setText("Автомобиль: " + formatCarSummary(o) + ", " + o.manufactureYear() + " г.");
        detailCarLabel.setToolTipText(detailCarLabel.getText());
        detailWorkerLabel.setText("Мастер: " + o.workerFio() + " (" + o.workerPosition() + ")");
        detailWorkerLabel.setToolTipText(detailWorkerLabel.getText());
        detailReasonLabel.setText("Причина: " + nonBlankOrDash(o.reason()));
        detailReasonLabel.setToolTipText(detailReasonLabel.getText());
        detailDefectsLabel.setText("Выявленные неисправности: " + nonBlankOrDash(o.defects()));
        detailDefectsLabel.setToolTipText(detailDefectsLabel.getText());
        detailTotalLabel.setText("Итого: " + DesktopStyle.formatCurrency(o.totalCost()));
    }

    private void clearDetailPanel() {
        detailOrderNoLabel.setText("Выберите заказ из списка");
        detailAccountNoLabel.setText("Счёт: —");
        detailPaymentBadgeHolder.removeAll();
        detailPaymentBadgeHolder.revalidate();
        detailPaymentBadgeHolder.repaint();
        detailClientLabel.setText("Клиент: —");
        detailClientBadgeHolder.removeAll();
        detailClientBadgeHolder.revalidate();
        detailClientBadgeHolder.repaint();
        detailDiscountLabel.setText("Скидка: —");
        detailCarLabel.setText("Автомобиль: —");
        detailWorkerLabel.setText("Мастер: —");
        detailReasonLabel.setText("Причина: —");
        detailDefectsLabel.setText("Выявленные неисправности: —");
        detailTotalLabel.setText("Итого: —");

        loadedServices = List.of();
        loadedParts = List.of();
        servicesTableModel.setRowCount(0);
        partsTableModel.setRowCount(0);
        historyTableModel.setRowCount(0);
    }

    private void updateActionButtonsState() {
        boolean canEdit = session.canEditOperations();
        boolean isAdmin = session.isAdmin();
        OrderFullView selected = getSelectedOrder();
        boolean hasOrder = selected != null;
        boolean openOrder = hasOrder && !selected.paymentState();

        newOrderButton.setEnabled(canEdit);
        complexCheckoutButton.setEnabled(canEdit);

        // Кнопка «Изменить заказ» должна оставаться активной и для оплаченных заказов (для ADMIN/OPERATOR),
        // чтобы при попытке изменения сработала защита на уровне базы данных.
        editOrderButton.setEnabled(canEdit && hasOrder);

        payOrderButton.setEnabled(canEdit && openOrder);
        deleteOrderButton.setEnabled(isAdmin && hasOrder);

        addServiceButton.setEnabled(canEdit && openOrder);
        editServiceButton.setEnabled(canEdit && openOrder && getSelectedServiceLine() != null);
        removeServiceButton.setEnabled(canEdit && openOrder && getSelectedServiceLine() != null);

        addPartButton.setEnabled(canEdit && openOrder);
        editPartButton.setEnabled(canEdit && openOrder && getSelectedPartLine() != null);
        removePartButton.setEnabled(canEdit && openOrder && getSelectedPartLine() != null);
    }

    // -------------------------------------------------------------------------
    // Действия с заказами
    // -------------------------------------------------------------------------

    private void openNewOrderDialog() {
        Dialogs.runAsync(
                this,
                newOrderButton,
                statusConsumer,
                "Подготовка формы нового заказа…",
                () -> new OrderFormRefs(
                        clientRepo.listCarsWithClient(session, null),
                        catalogRepo.listWorkers(session, true)
                ),
                refs -> {
                    if (refs.cars().isEmpty()) {
                        Dialogs.showInfo(this, "Новый заказ", "В системе пока нет зарегистрированных автомобилей.");
                        return;
                    }
                    if (refs.workers().isEmpty()) {
                        Dialogs.showInfo(this, "Новый заказ", "Нет активных мастеров для назначения на заказ.");
                        return;
                    }

                    JComboBox<CarChoice> carCombo = buildCarCombo(refs.cars(), null);
                    JComboBox<WorkerChoice> workerCombo = buildWorkerCombo(refs.workers(), null);
                    JTextField reasonField = Dialogs.createMaxLenField(40, "");
                    JTextField accountField = Dialogs.createMaxLenField(20, "");

                    JPanel form = Dialogs.createFormPanel();
                    Dialogs.addFormRow(form, 0, "Автомобиль и владелец *", carCombo);
                    Dialogs.addFormRow(form, 1, "Мастер *", workerCombo);
                    Dialogs.addFormRow(form, 2, "Причина обращения *", reasonField, "Обязательное поле, до 40 символов");
                    Dialogs.addFormRow(form, 3, "Номер счёта", accountField, "Необязательно, до 20 символов");

                    boolean ok = Dialogs.showFormDialog(this, "Новый заказ", "Создать заказ", form, () -> {
                        if (carCombo.getSelectedItem() == null) {
                            return "Выберите автомобиль.";
                        }
                        if (workerCombo.getSelectedItem() == null) {
                            return "Выберите мастера.";
                        }
                        try {
                            ErrorTranslator.requireNonBlankMaxLength(reasonField.getText(), 40, "Причина обращения");
                            ErrorTranslator.trimToNullMaxLength(accountField.getText(), 20, "Номер счёта");
                            return null;
                        } catch (ValidationException ex) {
                            return ex.getMessage();
                        }
                    });
                    if (!ok) {
                        return;
                    }

                    CarChoice car = (CarChoice) carCombo.getSelectedItem();
                    WorkerChoice worker = (WorkerChoice) workerCombo.getSelectedItem();
                    String reason = reasonField.getText();
                    String accountNo = accountField.getText();

                    Dialogs.runAsync(
                            this,
                            newOrderButton,
                            statusConsumer,
                            "Создание заказа…",
                            () -> orderRepo.createOrder(session, car.carId(), worker.workerId(), reason, accountNo),
                            createdOrderId -> {
                                Dialogs.showInfo(this, "Заказ создан", "Заказ №" + createdOrderId + " успешно оформлен.");
                                loadOrdersAsync(createdOrderId, null);
                            }
                    );
                }
        );
    }

    private void openComplexCheckoutDialog() {
        Dialogs.runAsync(
                this,
                complexCheckoutButton,
                statusConsumer,
                "Загрузка справочников для комплексного оформления…",
                () -> new ComplexFormRefs(
                        clientRepo.listCarsWithClient(session, null),
                        catalogRepo.listWorkers(session, true),
                        catalogRepo.listServices(session, null),
                        catalogRepo.listSpareParts(session, null)
                ),
                refs -> {
                    if (refs.cars().isEmpty()) {
                        Dialogs.showInfo(this, "Комплексное оформление", "В системе пока нет зарегистрированных автомобилей.");
                        return;
                    }
                    if (refs.workers().isEmpty()) {
                        Dialogs.showInfo(this, "Комплексное оформление", "Нет активных мастеров для назначения на заказ.");
                        return;
                    }
                    if (refs.services().isEmpty()) {
                        Dialogs.showInfo(this, "Комплексное оформление", "Справочник услуг пуст.");
                        return;
                    }

                    JComboBox<CarChoice> carCombo = buildCarCombo(refs.cars(), null);
                    JComboBox<WorkerChoice> workerCombo = buildWorkerCombo(refs.workers(), null);
                    JTextField reasonField = Dialogs.createMaxLenField(40, "");
                    JTextField accountField = Dialogs.createMaxLenField(20, "");

                    JComboBox<ServiceChoice> serviceCombo = new JComboBox<>();
                    for (ServiceItem item : refs.services()) {
                        serviceCombo.addItem(new ServiceChoice(item));
                    }
                    DesktopStyle.styleInput(serviceCombo);

                    JSpinner serviceQtySpinner = new JSpinner(new SpinnerNumberModel(1, 1, Short.MAX_VALUE, 1));
                    DesktopStyle.styleInput(serviceQtySpinner);

                    JComboBox<PartChoice> partCombo = new JComboBox<>();
                    partCombo.addItem(new PartChoice(null));
                    for (SparePart sp : refs.spareParts()) {
                        partCombo.addItem(new PartChoice(sp));
                    }
                    DesktopStyle.styleInput(partCombo);

                    JSpinner partQtySpinner = new JSpinner(new SpinnerNumberModel(1, 1, Short.MAX_VALUE, 1));
                    DesktopStyle.styleInput(partQtySpinner);
                    partQtySpinner.setEnabled(false);

                    JCheckBox rollbackOnShortageCheck = new JCheckBox(
                            "При нехватке запчасти оформить заказ только с услугой", true);
                    rollbackOnShortageCheck.setOpaque(false);
                    rollbackOnShortageCheck.setFont(DesktopStyle.regularFont(13));

                    JCheckBox refusalCheck = new JCheckBox(
                            "Клиент отказался от установки запчасти (оформить без неё)", false);
                    refusalCheck.setOpaque(false);
                    refusalCheck.setFont(DesktopStyle.regularFont(13));

                    Runnable syncPartControls = () -> {
                        PartChoice pc = (PartChoice) partCombo.getSelectedItem();
                        boolean hasPart = pc != null && pc.part() != null;
                        partQtySpinner.setEnabled(hasPart);
                        rollbackOnShortageCheck.setEnabled(hasPart);
                        refusalCheck.setEnabled(hasPart);
                        if (!hasPart) {
                            refusalCheck.setSelected(false);
                        }
                    };
                    partCombo.addActionListener(e -> syncPartControls.run());
                    syncPartControls.run();

                    JPanel form = Dialogs.createFormPanel();
                    int row = 0;
                    Dialogs.addFormRow(form, row++, "Автомобиль и клиент *", carCombo);
                    Dialogs.addFormRow(form, row++, "Мастер *", workerCombo);
                    Dialogs.addFormRow(form, row++, "Причина обращения *", reasonField, "Обязательно, до 40 символов");
                    Dialogs.addFormRow(form, row++, "Номер счёта", accountField, "Необязательно, до 20 символов");
                    Dialogs.addFormRow(form, row++, "Услуга *", serviceCombo);
                    Dialogs.addFormRow(form, row++, "Количество услуги *", serviceQtySpinner);
                    Dialogs.addFormRow(form, row++, "Запчасть", partCombo);
                    Dialogs.addFormRow(form, row++, "Количество запчасти", partQtySpinner);

                    GridBagConstraints cbConstraints = new GridBagConstraints();
                    cbConstraints.gridx = 0;
                    cbConstraints.gridy = row++;
                    cbConstraints.gridwidth = 2;
                    cbConstraints.fill = GridBagConstraints.HORIZONTAL;
                    cbConstraints.insets = new Insets(6, 4, 2, 4);
                    form.add(rollbackOnShortageCheck, cbConstraints);

                    GridBagConstraints cb2Constraints = new GridBagConstraints();
                    cb2Constraints.gridx = 0;
                    cb2Constraints.gridy = row;
                    cb2Constraints.gridwidth = 2;
                    cb2Constraints.fill = GridBagConstraints.HORIZONTAL;
                    cb2Constraints.insets = new Insets(2, 4, 4, 4);
                    form.add(refusalCheck, cb2Constraints);

                    boolean ok = Dialogs.showFormDialog(
                            this,
                            "Комплексное оформление заказа",
                            "Оформить заказ",
                            form,
                            () -> {
                                if (carCombo.getSelectedItem() == null) {
                                    return "Выберите автомобиль.";
                                }
                                if (workerCombo.getSelectedItem() == null) {
                                    return "Выберите мастера.";
                                }
                                if (serviceCombo.getSelectedItem() == null) {
                                    return "Выберите услугу.";
                                }
                                try {
                                    ErrorTranslator.requireNonBlankMaxLength(reasonField.getText(), 40, "Причина обращения");
                                    ErrorTranslator.trimToNullMaxLength(accountField.getText(), 20, "Номер счёта");
                                    readSpinnerInt(serviceQtySpinner, "Количество услуги");
                                    PartChoice pc = (PartChoice) partCombo.getSelectedItem();
                                    if (pc != null && pc.part() != null) {
                                        readSpinnerInt(partQtySpinner, "Количество запчасти");
                                    }
                                    return null;
                                } catch (ValidationException ex) {
                                    return ex.getMessage();
                                }
                            }
                    );
                    if (!ok) {
                        return;
                    }

                    CarChoice car = (CarChoice) carCombo.getSelectedItem();
                    WorkerChoice worker = (WorkerChoice) workerCombo.getSelectedItem();
                    ServiceChoice service = (ServiceChoice) serviceCombo.getSelectedItem();
                    int serviceQty = ((Number) serviceQtySpinner.getValue()).intValue();
                    PartChoice partChoice = (PartChoice) partCombo.getSelectedItem();
                    Integer partId = (partChoice != null && partChoice.part() != null)
                            ? partChoice.part().sparePartId()
                            : null;
                    int partQty = partId != null ? ((Number) partQtySpinner.getValue()).intValue() : 1;
                    boolean rollbackOnError = rollbackOnShortageCheck.isSelected();
                    boolean simulateRefusal = refusalCheck.isSelected();
                    String reason = reasonField.getText();
                    String accountNo = accountField.getText();

                    Dialogs.runAsync(
                            this,
                            complexCheckoutButton,
                            statusConsumer,
                            "Комплексное оформление заказа…",
                            () -> orderRepo.complexOrderCheckoutWithSavepoint(
                                    session,
                                    car.carId(),
                                    worker.workerId(),
                                    reason,
                                    accountNo,
                                    service.item().serviceId(),
                                    serviceQty,
                                    partId,
                                    partQty,
                                    rollbackOnError,
                                    simulateRefusal
                            ),
                            result -> {
                                handleComplexCheckoutResult(result);
                                loadOrdersAsync(result.orderId(), null);
                            }
                    );
                }
        );
    }

    private void handleComplexCheckoutResult(SavepointCheckoutResult result) {
        if (result.partRolledBackToSavepoint()) {
            Dialogs.showWarning(this, "Комплексное оформление заказа", result.summaryMessage());
        } else {
            Dialogs.showInfo(this, "Комплексное оформление заказа", result.summaryMessage());
        }
    }

    private void openEditOrderDialog() {
        OrderFullView selected = getSelectedOrder();
        if (selected == null) {
            return;
        }
        int orderId = selected.orderId();

        Dialogs.runAsync(
                this,
                editOrderButton,
                statusConsumer,
                "Загрузка данных заказа №" + orderId + "…",
                () -> {
                    Optional<ServiceOrder> orderOpt = orderRepo.getOrderById(session, orderId);
                    if (orderOpt.isEmpty()) {
                        throw new ErrorTranslator.TranslatedException("Заказ не найден. Обновите список и повторите попытку.");
                    }
                    return new EditOrderRefs(
                            orderOpt.get(),
                            clientRepo.listCarsWithClient(session, null),
                            catalogRepo.listWorkers(session, false)
                    );
                },
                refs -> {
                    ServiceOrder order = refs.order();
                    JComboBox<CarChoice> carCombo = buildCarCombo(refs.cars(), order.carId());
                    JComboBox<WorkerChoice> workerCombo = buildWorkerCombo(refs.workers(), order.workerId());
                    JTextField reasonField = Dialogs.createMaxLenField(40, order.reason());
                    JTextField defectsField = Dialogs.createMaxLenField(40, order.defects());
                    JTextField accountField = Dialogs.createMaxLenField(20, order.accountNo());

                    JPanel form = Dialogs.createFormPanel();
                    Dialogs.addFormRow(form, 0, "Автомобиль *", carCombo);
                    Dialogs.addFormRow(form, 1, "Мастер *", workerCombo);
                    Dialogs.addFormRow(form, 2, "Причина обращения *", reasonField, "Обязательно, до 40 символов");
                    Dialogs.addFormRow(form, 3, "Выявленные неисправности", defectsField, "Необязательно, до 40 символов");
                    Dialogs.addFormRow(form, 4, "Номер счёта", accountField, "Необязательно, до 20 символов");

                    boolean ok = Dialogs.showFormDialog(this, "Редактирование заказа №" + orderId, form, () -> {
                        if (carCombo.getSelectedItem() == null) {
                            return "Выберите автомобиль.";
                        }
                        if (workerCombo.getSelectedItem() == null) {
                            return "Выберите мастера.";
                        }
                        try {
                            ErrorTranslator.requireNonBlankMaxLength(reasonField.getText(), 40, "Причина обращения");
                            ErrorTranslator.trimToNullMaxLength(defectsField.getText(), 40, "Выявленные неисправности");
                            ErrorTranslator.trimToNullMaxLength(accountField.getText(), 20, "Номер счёта");
                            return null;
                        } catch (ValidationException ex) {
                            return ex.getMessage();
                        }
                    });
                    if (!ok) {
                        return;
                    }

                    CarChoice car = (CarChoice) carCombo.getSelectedItem();
                    WorkerChoice worker = (WorkerChoice) workerCombo.getSelectedItem();
                    String reason = reasonField.getText();
                    String defects = defectsField.getText();
                    String accountNo = accountField.getText();

                    Dialogs.runAsync(
                            this,
                            editOrderButton,
                            statusConsumer,
                            "Сохранение изменений заказа №" + orderId + "…",
                            () -> orderRepo.updateOrder(
                                    session,
                                    orderId,
                                    car.carId(),
                                    worker.workerId(),
                                    reason,
                                    defects,
                                    accountNo
                            ),
                            () -> {
                                Dialogs.showInfo(this, "Заказ обновлён", "Данные заказа №" + orderId + " сохранены.");
                                loadOrdersAsync(orderId, null);
                            }
                    );
                }
        );
    }

    private void openPayOrderDialog() {
        OrderFullView selected = getSelectedOrder();
        if (selected == null) {
            return;
        }
        int orderId = selected.orderId();

        JTextField defectsField = Dialogs.createMaxLenField(40, selected.defects());
        JPanel form = Dialogs.createFormPanel();
        Dialogs.addFormRow(form, 0, "Заказ", DesktopStyle.label("№" + orderId + " — " + selected.clientName(), 13, Font.BOLD, DesktopStyle.TEXT_PRIMARY));
        Dialogs.addFormRow(form, 1, "Сумма к оплате", DesktopStyle.label(DesktopStyle.formatCurrency(selected.totalCost()), 14, Font.BOLD, DesktopStyle.SUCCESS));
        Dialogs.addFormRow(form, 2, "Выявленные неисправности", defectsField, "Можно уточнить перед закрытием заказа (до 40 символов)");

        boolean ok = Dialogs.showFormDialog(this, "Приём оплаты по заказу №" + orderId, "Подтвердить оплату", form, () -> {
            try {
                ErrorTranslator.trimToNullMaxLength(defectsField.getText(), 40, "Выявленные неисправности");
                return null;
            } catch (ValidationException ex) {
                return ex.getMessage();
            }
        });
        if (!ok) {
            return;
        }

        String defects = defectsField.getText();
        Dialogs.runAsync(
                this,
                payOrderButton,
                statusConsumer,
                "Проведение оплаты по заказу №" + orderId + "…",
                () -> orderRepo.closeOrder(session, orderId, defects),
                () -> {
                    Dialogs.showInfo(this, "Оплата принята", "Заказ №" + orderId + " переведён в статус «Оплачен».");
                    loadOrdersAsync(orderId, null);
                }
        );
    }

    private void deleteSelectedOrder() {
        OrderFullView selected = getSelectedOrder();
        if (selected == null) {
            return;
        }
        int orderId = selected.orderId();
        if (!Dialogs.confirmDanger(
                this,
                "Удаление заказа",
                "Удалить заказ №" + orderId + " («" + selected.reason() + "»)? Действие нельзя отменить."
        )) {
            return;
        }

        Dialogs.runAsync(
                this,
                deleteOrderButton,
                statusConsumer,
                "Удаление заказа №" + orderId + "…",
                () -> orderRepo.deleteOrder(session, orderId),
                () -> {
                    Dialogs.showInfo(this, "Заказ удалён", "Заказ №" + orderId + " удалён.");
                    loadOrdersAsync(null, null);
                }
        );
    }

    // -------------------------------------------------------------------------
    // Действия с услугами в заказе
    // -------------------------------------------------------------------------

    private void openAddServiceDialog() {
        OrderFullView selected = getSelectedOrder();
        if (selected == null) {
            return;
        }
        int orderId = selected.orderId();

        Dialogs.runAsync(
                this,
                addServiceButton,
                statusConsumer,
                "Загрузка справочника услуг…",
                () -> catalogRepo.listServices(session, null),
                services -> {
                    if (services.isEmpty()) {
                        Dialogs.showInfo(this, "Услуги", "Справочник услуг пуст.");
                        return;
                    }
                    JComboBox<ServiceChoice> serviceCombo = new JComboBox<>();
                    for (ServiceItem item : services) {
                        serviceCombo.addItem(new ServiceChoice(item));
                    }
                    DesktopStyle.styleInput(serviceCombo);

                    JSpinner qtySpinner = new JSpinner(new SpinnerNumberModel(1, 1, Short.MAX_VALUE, 1));
                    DesktopStyle.styleInput(qtySpinner);

                    JTextField priceField = new JTextField(16);
                    DesktopStyle.styleInput(priceField);

                    JPanel form = Dialogs.createFormPanel();
                    Dialogs.addFormRow(form, 0, "Услуга *", serviceCombo);
                    Dialogs.addFormRow(
                            form,
                            1,
                            "Количество *",
                            qtySpinner,
                            "Указанное количество устанавливает итоговое количество этой услуги в заказе"
                    );
                    Dialogs.addFormRow(
                            form,
                            2,
                            "Цена (необязательно)",
                            priceField,
                            "Оставьте пустым, чтобы применить базовую цену из справочника"
                    );

                    boolean ok = Dialogs.showFormDialog(this, "Добавить услугу в заказ №" + orderId, "Добавить", form, () -> {
                        if (serviceCombo.getSelectedItem() == null) {
                            return "Выберите услугу.";
                        }
                        try {
                            readSpinnerInt(qtySpinner, "Количество");
                            parseOptionalMoney(priceField.getText(), "Цена");
                            return null;
                        } catch (ValidationException ex) {
                            return ex.getMessage();
                        }
                    });
                    if (!ok) {
                        return;
                    }

                    ServiceChoice choice = (ServiceChoice) serviceCombo.getSelectedItem();
                    int qty = ((Number) qtySpinner.getValue()).intValue();
                    BigDecimal overridePrice = parseOptionalMoney(priceField.getText(), "Цена");

                    Dialogs.runAsync(
                            this,
                            addServiceButton,
                            statusConsumer,
                            "Добавление услуги в заказ №" + orderId + "…",
                            () -> orderRepo.addOrSetServiceToOrder(session, orderId, choice.item().serviceId(), qty, overridePrice),
                            () -> loadOrdersAsync(orderId, null)
                    );
                }
        );
    }

    private void openEditServiceDialog() {
        OrderFullView order = getSelectedOrder();
        OrderServiceLine line = getSelectedServiceLine();
        if (order == null || line == null) {
            return;
        }
        int orderId = order.orderId();

        // Услуга при редактировании позиции неизменяема
        JLabel serviceNameLabel = DesktopStyle.label(
                nonBlankOrDash(line.serviceName()),
                14,
                Font.BOLD,
                DesktopStyle.TEXT_PRIMARY
        );
        JSpinner qtySpinner = new JSpinner(new SpinnerNumberModel(Math.max(1, line.quantity()), 1, Short.MAX_VALUE, 1));
        DesktopStyle.styleInput(qtySpinner);
        JTextField priceField = new JTextField(line.unitPrice() != null ? line.unitPrice().toPlainString() : "0.00", 16);
        DesktopStyle.styleInput(priceField);

        JPanel form = Dialogs.createFormPanel();
        Dialogs.addFormRow(form, 0, "Услуга", serviceNameLabel, "Для смены услуги уберите позицию и добавьте новую");
        Dialogs.addFormRow(form, 1, "Количество *", qtySpinner);
        Dialogs.addFormRow(form, 2, "Цена *", priceField);

        boolean ok = Dialogs.showFormDialog(this, "Изменение позиции услуги", form, () -> {
            try {
                readSpinnerInt(qtySpinner, "Количество");
                parseRequiredMoney(priceField.getText(), "Цена");
                return null;
            } catch (ValidationException ex) {
                return ex.getMessage();
            }
        });
        if (!ok) {
            return;
        }

        int qty = ((Number) qtySpinner.getValue()).intValue();
        BigDecimal price = parseRequiredMoney(priceField.getText(), "Цена");

        Dialogs.runAsync(
                this,
                editServiceButton,
                statusConsumer,
                "Обновление услуги в заказе №" + orderId + "…",
                () -> orderRepo.updateOrderServiceLine(session, line.osId(), qty, price),
                () -> loadOrdersAsync(orderId, null)
        );
    }

    private void removeSelectedService() {
        OrderFullView order = getSelectedOrder();
        OrderServiceLine line = getSelectedServiceLine();
        if (order == null || line == null) {
            return;
        }
        int orderId = order.orderId();
        if (!Dialogs.confirmDanger(
                this,
                "Удаление услуги из заказа",
                "Убрать услугу «" + nonBlankOrDash(line.serviceName()) + "» из заказа №" + orderId + "?"
        )) {
            return;
        }

        Dialogs.runAsync(
                this,
                removeServiceButton,
                statusConsumer,
                "Удаление услуги из заказа №" + orderId + "…",
                () -> orderRepo.removeOrderServiceLine(session, line.osId()),
                () -> loadOrdersAsync(orderId, null)
        );
    }

    // -------------------------------------------------------------------------
    // Действия с запчастями в заказе
    // -------------------------------------------------------------------------

    private void openAddPartDialog() {
        OrderFullView selected = getSelectedOrder();
        if (selected == null) {
            return;
        }
        int orderId = selected.orderId();

        Dialogs.runAsync(
                this,
                addPartButton,
                statusConsumer,
                "Загрузка справочника запчастей…",
                () -> catalogRepo.listSpareParts(session, null),
                parts -> {
                    if (parts.isEmpty()) {
                        Dialogs.showInfo(this, "Запчасти", "На складе нет зарегистрированных запчастей.");
                        return;
                    }
                    JComboBox<PartChoice> partCombo = new JComboBox<>();
                    for (SparePart sp : parts) {
                        partCombo.addItem(new PartChoice(sp));
                    }
                    DesktopStyle.styleInput(partCombo);

                    JSpinner qtySpinner = new JSpinner(new SpinnerNumberModel(1, 1, Short.MAX_VALUE, 1));
                    DesktopStyle.styleInput(qtySpinner);

                    JTextField priceField = new JTextField(16);
                    DesktopStyle.styleInput(priceField);

                    JPanel form = Dialogs.createFormPanel();
                    Dialogs.addFormRow(form, 0, "Запчасть *", partCombo);
                    Dialogs.addFormRow(
                            form,
                            1,
                            "Количество *",
                            qtySpinner,
                            "Указанное количество устанавливает итоговое количество этой запчасти в заказе"
                    );
                    Dialogs.addFormRow(
                            form,
                            2,
                            "Цена (необязательно)",
                            priceField,
                            "Оставьте пустым, чтобы применить цену со склада"
                    );

                    boolean ok = Dialogs.showFormDialog(this, "Добавить запчасть в заказ №" + orderId, "Добавить", form, () -> {
                        PartChoice pc = (PartChoice) partCombo.getSelectedItem();
                        if (pc == null || pc.part() == null) {
                            return "Выберите запчасть.";
                        }
                        try {
                            readSpinnerInt(qtySpinner, "Количество");
                            parseOptionalMoney(priceField.getText(), "Цена");
                            return null;
                        } catch (ValidationException ex) {
                            return ex.getMessage();
                        }
                    });
                    if (!ok) {
                        return;
                    }

                    PartChoice choice = (PartChoice) partCombo.getSelectedItem();
                    int qty = ((Number) qtySpinner.getValue()).intValue();
                    BigDecimal overridePrice = parseOptionalMoney(priceField.getText(), "Цена");

                    Dialogs.runAsync(
                            this,
                            addPartButton,
                            statusConsumer,
                            "Добавление запчасти в заказ №" + orderId + "…",
                            () -> orderRepo.addOrSetPartToOrder(session, orderId, choice.part().sparePartId(), qty, overridePrice),
                            () -> loadOrdersAsync(orderId, null)
                    );
                }
        );
    }

    private void openEditPartDialog() {
        OrderFullView order = getSelectedOrder();
        OrderSparePartLine line = getSelectedPartLine();
        if (order == null || line == null) {
            return;
        }
        int orderId = order.orderId();

        // Запчасть при редактировании позиции неизменяема для точного учёта складского остатка
        JLabel partNameLabel = DesktopStyle.label(
                nonBlankOrDash(line.sparePartName()),
                14,
                Font.BOLD,
                DesktopStyle.TEXT_PRIMARY
        );
        JSpinner qtySpinner = new JSpinner(new SpinnerNumberModel(Math.max(1, line.quantity()), 1, Short.MAX_VALUE, 1));
        DesktopStyle.styleInput(qtySpinner);
        JTextField priceField = new JTextField(line.unitPrice() != null ? line.unitPrice().toPlainString() : "0.00", 16);
        DesktopStyle.styleInput(priceField);

        JPanel form = Dialogs.createFormPanel();
        Dialogs.addFormRow(form, 0, "Запчасть", partNameLabel, "Для смены запчасти уберите позицию и добавьте новую");
        Dialogs.addFormRow(form, 1, "Количество *", qtySpinner);
        Dialogs.addFormRow(form, 2, "Цена *", priceField);

        boolean ok = Dialogs.showFormDialog(this, "Изменение позиции запчасти", form, () -> {
            try {
                readSpinnerInt(qtySpinner, "Количество");
                parseRequiredMoney(priceField.getText(), "Цена");
                return null;
            } catch (ValidationException ex) {
                return ex.getMessage();
            }
        });
        if (!ok) {
            return;
        }

        int qty = ((Number) qtySpinner.getValue()).intValue();
        BigDecimal price = parseRequiredMoney(priceField.getText(), "Цена");

        Dialogs.runAsync(
                this,
                editPartButton,
                statusConsumer,
                "Обновление запчасти в заказе №" + orderId + "…",
                () -> orderRepo.updateOrderPartLine(session, line.ospId(), qty, price),
                () -> loadOrdersAsync(orderId, null)
        );
    }

    private void removeSelectedPart() {
        OrderFullView order = getSelectedOrder();
        OrderSparePartLine line = getSelectedPartLine();
        if (order == null || line == null) {
            return;
        }
        int orderId = order.orderId();
        if (!Dialogs.confirmDanger(
                this,
                "Удаление запчасти из заказа",
                "Убрать запчасть «" + nonBlankOrDash(line.sparePartName()) + "» из заказа №" + orderId
                        + "? Остаток будет возвращён на склад."
        )) {
            return;
        }

        Dialogs.runAsync(
                this,
                removePartButton,
                statusConsumer,
                "Возврат запчасти на склад…",
                () -> orderRepo.removeOrderPartLine(session, line.ospId()),
                () -> loadOrdersAsync(orderId, null)
        );
    }

    // -------------------------------------------------------------------------
    // Вспомогательные методы
    // -------------------------------------------------------------------------

    private OrderFullView getSelectedOrder() {
        int row = ordersTable.getSelectedRow();
        if (row < 0 || row >= loadedOrders.size()) {
            return null;
        }
        return loadedOrders.get(row);
    }

    private OrderServiceLine getSelectedServiceLine() {
        int row = servicesTable.getSelectedRow();
        if (row < 0 || row >= loadedServices.size()) {
            return null;
        }
        return loadedServices.get(row);
    }

    private OrderSparePartLine getSelectedPartLine() {
        int row = partsTable.getSelectedRow();
        if (row < 0 || row >= loadedParts.size()) {
            return null;
        }
        return loadedParts.get(row);
    }

    private static JComboBox<CarChoice> buildCarCombo(List<CarWithClient> cars, Integer selectedCarId) {
        JComboBox<CarChoice> combo = new JComboBox<>();
        int indexToSelect = -1;
        for (int i = 0; i < cars.size(); i++) {
            CarChoice choice = new CarChoice(cars.get(i));
            combo.addItem(choice);
            if (selectedCarId != null && choice.carId() == selectedCarId) {
                indexToSelect = i;
            }
        }
        if (indexToSelect >= 0) {
            combo.setSelectedIndex(indexToSelect);
        }
        DesktopStyle.styleInput(combo);
        return combo;
    }

    private static JComboBox<WorkerChoice> buildWorkerCombo(List<Worker> workers, Integer selectedWorkerId) {
        JComboBox<WorkerChoice> combo = new JComboBox<>();
        int indexToSelect = -1;
        for (int i = 0; i < workers.size(); i++) {
            WorkerChoice choice = new WorkerChoice(workers.get(i));
            combo.addItem(choice);
            if (selectedWorkerId != null && choice.workerId() == selectedWorkerId) {
                indexToSelect = i;
            }
        }
        if (indexToSelect >= 0) {
            combo.setSelectedIndex(indexToSelect);
        }
        DesktopStyle.styleInput(combo);
        return combo;
    }

    private static int readSpinnerInt(JSpinner spinner, String label) {
        try {
            spinner.commitEdit();
        } catch (ParseException ex) {
            throw new ValidationException("Поле «" + label + "» должно содержать целое число от 1 до " + Short.MAX_VALUE + ".");
        }
        Object val = spinner.getValue();
        if (!(val instanceof Number num)) {
            throw new ValidationException("Поле «" + label + "» должно содержать целое число.");
        }
        int qty = num.intValue();
        if (qty <= 0 || qty > Short.MAX_VALUE) {
            throw new ValidationException("Поле «" + label + "» должно быть от 1 до " + Short.MAX_VALUE + ".");
        }
        return qty;
    }

    private static BigDecimal parseOptionalMoney(String text, String label) {
        String trimmed = ErrorTranslator.trimToNull(text);
        if (trimmed == null) {
            return null;
        }
        return parseRequiredMoney(trimmed, label);
    }

    private static BigDecimal parseRequiredMoney(String text, String label) {
        String trimmed = ErrorTranslator.requireNonBlank(text, label);
        String normalized = trimmed.replace(" ", "").replace(',', '.');
        try {
            BigDecimal value = new BigDecimal(normalized);
            if (value.compareTo(BigDecimal.ZERO) < 0) {
                throw new ValidationException("Поле «" + label + "» не может быть отрицательным.");
            }
            if (value.scale() > 2) {
                throw new ValidationException("В поле «" + label + "» допускается не более двух знаков после запятой.");
            }
            return value;
        } catch (NumberFormatException ex) {
            throw new ValidationException("Поле «" + label + "» должно содержать корректную сумму (например, 1500.00).");
        }
    }

    private static String formatCarSummary(OrderFullView o) {
        String mark = o.carMark() != null ? o.carMark() : "";
        String num = o.carNumber() != null ? o.carNumber() : "";
        if (mark.isBlank()) {
            return num;
        }
        if (num.isBlank()) {
            return mark;
        }
        return mark + " (" + num + ")";
    }

    private static String formatAuditState(Boolean state) {
        if (state == null) {
            return "Не задано";
        }
        return state ? "Оплачен" : "Не оплачен";
    }

    private static String nonBlankOrDash(String value) {
        return (value == null || value.isBlank()) ? "—" : value;
    }

    private static DefaultTableModel createReadOnlyModel(String[] columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    private record PaymentFilterItem(String label, Boolean paymentState) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record OrderDetailsBundle(
            List<OrderServiceLine> services,
            List<OrderSparePartLine> parts,
            List<PaymentAuditEntry> history
    ) {
    }

    private record OrderFormRefs(
            List<CarWithClient> cars,
            List<Worker> workers
    ) {
    }

    private record EditOrderRefs(
            ServiceOrder order,
            List<CarWithClient> cars,
            List<Worker> workers
    ) {
    }

    private record ComplexFormRefs(
            List<CarWithClient> cars,
            List<Worker> workers,
            List<ServiceItem> services,
            List<SparePart> spareParts
    ) {
    }

    private record CarChoice(CarWithClient carWithClient) {
        int carId() {
            return carWithClient.car().carId();
        }

        @Override
        public String toString() {
            return carWithClient.car().carMark() + " (" + carWithClient.car().carNumber() + ") — "
                    + nonBlankOrDash(carWithClient.clientFullName());
        }
    }

    private record WorkerChoice(Worker worker) {
        int workerId() {
            return worker.workerId();
        }

        @Override
        public String toString() {
            String inactiveMark = worker.active() ? "" : " [неактивен]";
            return worker.fullName() + " — " + worker.position() + inactiveMark;
        }
    }

    private record ServiceChoice(ServiceItem item) {
        @Override
        public String toString() {
            return item.serviceName() + " (" + item.serviceType() + ", "
                    + DesktopStyle.formatCurrency(item.basePrice()) + ")";
        }
    }

    private record PartChoice(SparePart part) {
        @Override
        public String toString() {
            if (part == null) {
                return "— Без запчасти —";
            }
            return part.sparePartName() + " (на складе: " + part.stockQty() + " шт., "
                    + DesktopStyle.formatCurrency(part.unitCost()) + ")";
        }
    }

    private static final class PaymentStatusCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            boolean paid = Boolean.TRUE.equals(value);
            setText(paid ? "Оплачен" : "Не оплачен");
            setFont(DesktopStyle.boldFont(12));
            setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 8));
            setHorizontalAlignment(SwingConstants.LEFT);
            if (!isSelected) {
                setBackground(paid ? DesktopStyle.SUCCESS_LIGHT : DesktopStyle.WARNING_LIGHT);
                setForeground(paid ? DesktopStyle.SUCCESS : DesktopStyle.WARNING);
            }
            return this;
        }
    }
}
