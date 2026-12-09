package com.autoservice.ui;

import com.autoservice.db.CatalogRepository;
import com.autoservice.db.CatalogRepository.DiscountCardWithClient;
import com.autoservice.db.ClientRepository;
import com.autoservice.db.ErrorTranslator;
import com.autoservice.db.ErrorTranslator.ValidationException;
import com.autoservice.model.DomainModels.Client;
import com.autoservice.model.DomainModels.DiscountCard;
import com.autoservice.model.DomainModels.ServiceItem;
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
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Раздел «Справочники»: услуги, запчасти и склад, мастера и скидочные карты.
 */
public class CatalogsPanel extends JPanel {

    private static final DateTimeFormatter RU_DATE_INPUT = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final UserSession session;
    private final CatalogRepository catalogRepo;
    private final ClientRepository clientRepo;
    private final Consumer<String> statusConsumer;

    private final JTabbedPane tabs;
    private final JButton refreshButton;
    private boolean initialized;

    // Вкладка 1: Услуги
    private JTextField servicesSearchField;
    private ServicesTableModel servicesModel;
    private JTable servicesTable;
    private JButton addServiceButton;
    private JButton editServiceButton;
    private JButton deleteServiceButton;

    // Вкладка 2: Запчасти и склад
    private JTextField partsSearchField;
    private SparePartsTableModel partsModel;
    private JTable partsTable;
    private JButton addPartButton;
    private JButton editPartButton;
    private JButton deletePartButton;

    // Вкладка 3: Мастера
    private JCheckBox workersActiveOnlyCheck;
    private JTextField workersSearchField;
    private WorkersTableModel workersModel;
    private JTable workersTable;
    private JButton addWorkerButton;
    private JButton editWorkerButton;
    private JButton deleteWorkerButton;

    // Вкладка 4: Скидочные карты
    private JTextField cardsSearchField;
    private DiscountCardsTableModel cardsModel;
    private JTable cardsTable;
    private JButton addCardButton;
    private JButton editCardButton;
    private JButton deleteCardButton;

    public CatalogsPanel(
            UserSession session,
            CatalogRepository catalogRepo,
            ClientRepository clientRepo,
            Consumer<String> statusConsumer
    ) {
        this.session = Objects.requireNonNull(session, "session");
        this.catalogRepo = Objects.requireNonNull(catalogRepo, "catalogRepo");
        this.clientRepo = Objects.requireNonNull(clientRepo, "clientRepo");
        this.statusConsumer = statusConsumer != null ? statusConsumer : msg -> {};

        setLayout(new BorderLayout(0, 14));
        setBackground(DesktopStyle.BG_APP);
        setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));

        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setOpaque(false);

        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        JLabel titleLabel = DesktopStyle.titleLabel("Справочники");
        titleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel subtitleLabel = DesktopStyle.subtitleLabel(
                "Услуги автосервиса, склад запчастей, список мастеров и дисконтные карты клиентов."
        );
        subtitleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        titles.add(titleLabel);
        titles.add(Box.createVerticalStrut(4));
        titles.add(subtitleLabel);

        refreshButton = DesktopStyle.secondaryButton("Обновить");
        refreshButton.addActionListener(e -> refreshData());
        JPanel rightHeader = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        rightHeader.setOpaque(false);
        rightHeader.add(refreshButton);

        header.add(titles, BorderLayout.CENTER);
        header.add(rightHeader, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        tabs = new JTabbedPane(JTabbedPane.TOP, JTabbedPane.SCROLL_TAB_LAYOUT);
        tabs.setFont(DesktopStyle.boldFont(13));
        tabs.addTab("Услуги", buildServicesTab());
        tabs.addTab("Запчасти и склад", buildSparePartsTab());
        tabs.addTab("Мастера", buildWorkersTab());
        tabs.addTab("Скидочные карты", buildDiscountCardsTab());
        tabs.addChangeListener(e -> {
            if (initialized) {
                refreshActiveTab();
            }
        });

        add(tabs, BorderLayout.CENTER);
        updateButtonStates();
        initialized = true;
    }

    /**
     * Загружает данные активной вкладки справочников асинхронно.
     */
    public void refreshData() {
        refreshActiveTab();
    }

    private void refreshActiveTab() {
        int idx = tabs.getSelectedIndex();
        switch (idx) {
            case 0 -> loadServices();
            case 1 -> loadSpareParts();
            case 2 -> loadWorkers();
            case 3 -> loadDiscountCards();
            default -> loadServices();
        }
    }

    // -------------------------------------------------------------------------
    // Построение вкладок
    // -------------------------------------------------------------------------

    private JPanel buildServicesTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);

        JPanel toolbar = new JPanel(new BorderLayout(10, 8));
        toolbar.setOpaque(false);

        JPanel searchBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        searchBar.setOpaque(false);
        servicesSearchField = DesktopStyle.createSearchField("Поиск по названию или категории…");
        JButton findBtn = DesktopStyle.secondaryButton("Найти");
        JButton resetBtn = DesktopStyle.secondaryButton("Сбросить");
        findBtn.addActionListener(e -> loadServices());
        servicesSearchField.addActionListener(e -> loadServices());
        resetBtn.addActionListener(e -> {
            servicesSearchField.setText("");
            loadServices();
        });
        searchBar.add(servicesSearchField);
        searchBar.add(findBtn);
        searchBar.add(resetBtn);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        addServiceButton = DesktopStyle.primaryButton("+ Добавить услугу");
        editServiceButton = DesktopStyle.secondaryButton("Изменить");
        deleteServiceButton = DesktopStyle.dangerButton("Удалить");

        if (!session.isAdmin()) {
            String hint = "Изменение справочника услуг доступно только администратору.";
            addServiceButton.setToolTipText(hint);
            editServiceButton.setToolTipText(hint);
            deleteServiceButton.setToolTipText(hint);
        }

        addServiceButton.addActionListener(e -> openServiceDialog(null));
        editServiceButton.addActionListener(e -> {
            ServiceItem selected = getSelectedService();
            if (selected != null) {
                openServiceDialog(selected);
            }
        });
        deleteServiceButton.addActionListener(e -> deleteSelectedService());

        actions.add(addServiceButton);
        actions.add(editServiceButton);
        actions.add(deleteServiceButton);

        toolbar.add(searchBar, BorderLayout.WEST);
        toolbar.add(actions, BorderLayout.EAST);
        root.add(toolbar, BorderLayout.NORTH);

        servicesModel = new ServicesTableModel();
        servicesTable = new JTable(servicesModel);
        DesktopStyle.styleTable(servicesTable);
        servicesTable.getColumnModel().getColumn(0).setMaxWidth(70);
        servicesTable.getColumnModel().getColumn(0).setPreferredWidth(55);
        servicesTable.getColumnModel().getColumn(3).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        servicesTable.getSelectionModel().addListSelectionListener(e -> updateButtonStates());
        servicesTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && session.isAdmin()) {
                    ServiceItem selected = getSelectedService();
                    if (selected != null) {
                        openServiceDialog(selected);
                    }
                }
            }
        });

        root.add(DesktopStyle.wrapScroll(servicesTable), BorderLayout.CENTER);
        return root;
    }

    private JPanel buildSparePartsTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);

        JPanel toolbar = new JPanel(new BorderLayout(10, 8));
        toolbar.setOpaque(false);

        JPanel searchBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        searchBar.setOpaque(false);
        partsSearchField = DesktopStyle.createSearchField("Поиск по наименованию запчасти…");
        JButton findBtn = DesktopStyle.secondaryButton("Найти");
        JButton resetBtn = DesktopStyle.secondaryButton("Сбросить");
        findBtn.addActionListener(e -> loadSpareParts());
        partsSearchField.addActionListener(e -> loadSpareParts());
        resetBtn.addActionListener(e -> {
            partsSearchField.setText("");
            loadSpareParts();
        });
        searchBar.add(partsSearchField);
        searchBar.add(findBtn);
        searchBar.add(resetBtn);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        addPartButton = DesktopStyle.primaryButton("+ Добавить запчасть");
        editPartButton = DesktopStyle.secondaryButton("Изменить");
        deletePartButton = DesktopStyle.dangerButton("Удалить");

        if (!session.isAdmin()) {
            String hint = "Изменение справочника запчастей доступно только администратору.";
            addPartButton.setToolTipText(hint);
            editPartButton.setToolTipText(hint);
            deletePartButton.setToolTipText(hint);
        }

        addPartButton.addActionListener(e -> openSparePartDialog(null));
        editPartButton.addActionListener(e -> {
            SparePart selected = getSelectedSparePart();
            if (selected != null) {
                openSparePartDialog(selected);
            }
        });
        deletePartButton.addActionListener(e -> deleteSelectedSparePart());

        actions.add(addPartButton);
        actions.add(editPartButton);
        actions.add(deletePartButton);

        toolbar.add(searchBar, BorderLayout.WEST);
        toolbar.add(actions, BorderLayout.EAST);
        root.add(toolbar, BorderLayout.NORTH);

        partsModel = new SparePartsTableModel();
        partsTable = new JTable(partsModel);
        DesktopStyle.styleTable(partsTable);
        partsTable.getColumnModel().getColumn(0).setMaxWidth(70);
        partsTable.getColumnModel().getColumn(0).setPreferredWidth(55);
        partsTable.getColumnModel().getColumn(2).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        partsTable.getColumnModel().getColumn(3).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        partsTable.getSelectionModel().addListSelectionListener(e -> updateButtonStates());
        partsTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && session.isAdmin()) {
                    SparePart selected = getSelectedSparePart();
                    if (selected != null) {
                        openSparePartDialog(selected);
                    }
                }
            }
        });

        root.add(DesktopStyle.wrapScroll(partsTable), BorderLayout.CENTER);
        return root;
    }

    private JPanel buildWorkersTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);

        JPanel toolbar = new JPanel(new BorderLayout(10, 8));
        toolbar.setOpaque(false);

        JPanel searchBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        searchBar.setOpaque(false);
        workersActiveOnlyCheck = new JCheckBox("Только активные");
        workersActiveOnlyCheck.setOpaque(false);
        workersActiveOnlyCheck.setFont(DesktopStyle.regularFont(13));
        workersActiveOnlyCheck.addActionListener(e -> loadWorkers());

        workersSearchField = DesktopStyle.createSearchField("Поиск по ФИО, должности или стажу…");
        JButton findBtn = DesktopStyle.secondaryButton("Найти");
        JButton resetBtn = DesktopStyle.secondaryButton("Сбросить");
        findBtn.addActionListener(e -> loadWorkers());
        workersSearchField.addActionListener(e -> loadWorkers());
        resetBtn.addActionListener(e -> {
            workersSearchField.setText("");
            workersActiveOnlyCheck.setSelected(false);
            loadWorkers();
        });
        searchBar.add(workersActiveOnlyCheck);
        searchBar.add(workersSearchField);
        searchBar.add(findBtn);
        searchBar.add(resetBtn);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        addWorkerButton = DesktopStyle.primaryButton("+ Добавить мастера");
        editWorkerButton = DesktopStyle.secondaryButton("Изменить");
        deleteWorkerButton = DesktopStyle.dangerButton("Удалить");

        if (!session.isAdmin()) {
            String hint = "Изменение списка мастеров доступно только администратору.";
            addWorkerButton.setToolTipText(hint);
            editWorkerButton.setToolTipText(hint);
            deleteWorkerButton.setToolTipText(hint);
        }

        addWorkerButton.addActionListener(e -> openWorkerDialog(null));
        editWorkerButton.addActionListener(e -> {
            Worker selected = getSelectedWorker();
            if (selected != null) {
                openWorkerDialog(selected);
            }
        });
        deleteWorkerButton.addActionListener(e -> deleteSelectedWorker());

        actions.add(addWorkerButton);
        actions.add(editWorkerButton);
        actions.add(deleteWorkerButton);

        toolbar.add(searchBar, BorderLayout.WEST);
        toolbar.add(actions, BorderLayout.EAST);
        root.add(toolbar, BorderLayout.NORTH);

        workersModel = new WorkersTableModel();
        workersTable = new JTable(workersModel);
        DesktopStyle.styleTable(workersTable);
        workersTable.getColumnModel().getColumn(0).setMaxWidth(65);
        workersTable.getColumnModel().getColumn(0).setPreferredWidth(50);
        workersTable.getSelectionModel().addListSelectionListener(e -> updateButtonStates());
        workersTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && session.isAdmin()) {
                    Worker selected = getSelectedWorker();
                    if (selected != null) {
                        openWorkerDialog(selected);
                    }
                }
            }
        });

        root.add(DesktopStyle.wrapScroll(workersTable), BorderLayout.CENTER);
        return root;
    }

    private JPanel buildDiscountCardsTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);

        JPanel toolbar = new JPanel(new BorderLayout(10, 8));
        toolbar.setOpaque(false);

        JPanel searchBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        searchBar.setOpaque(false);
        cardsSearchField = DesktopStyle.createSearchField("Поиск по номеру карты, владельцу или клиенту…");
        JButton findBtn = DesktopStyle.secondaryButton("Найти");
        JButton resetBtn = DesktopStyle.secondaryButton("Сбросить");
        findBtn.addActionListener(e -> loadDiscountCards());
        cardsSearchField.addActionListener(e -> loadDiscountCards());
        resetBtn.addActionListener(e -> {
            cardsSearchField.setText("");
            loadDiscountCards();
        });
        searchBar.add(cardsSearchField);
        searchBar.add(findBtn);
        searchBar.add(resetBtn);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        addCardButton = DesktopStyle.primaryButton("+ Выдать карту");
        editCardButton = DesktopStyle.secondaryButton("Изменить");
        deleteCardButton = DesktopStyle.dangerButton("Удалить");

        if (!session.canEditOperations()) {
            String hint = "Выдача и изменение скидочных карт доступны администратору и оператору.";
            addCardButton.setToolTipText(hint);
            editCardButton.setToolTipText(hint);
        }
        if (!session.isAdmin()) {
            deleteCardButton.setToolTipText("Удаление скидочных карт доступно только администратору.");
        }

        addCardButton.addActionListener(e -> prepareAndOpenCardDialog(null));
        editCardButton.addActionListener(e -> {
            DiscountCardWithClient selected = getSelectedCard();
            if (selected != null) {
                prepareAndOpenCardDialog(selected.card());
            }
        });
        deleteCardButton.addActionListener(e -> deleteSelectedCard());

        actions.add(addCardButton);
        actions.add(editCardButton);
        actions.add(deleteCardButton);

        toolbar.add(searchBar, BorderLayout.WEST);
        toolbar.add(actions, BorderLayout.EAST);
        root.add(toolbar, BorderLayout.NORTH);

        cardsModel = new DiscountCardsTableModel();
        cardsTable = new JTable(cardsModel);
        DesktopStyle.styleTable(cardsTable);
        cardsTable.getColumnModel().getColumn(0).setMaxWidth(65);
        cardsTable.getColumnModel().getColumn(0).setPreferredWidth(50);
        cardsTable.getColumnModel().getColumn(4).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        cardsTable.getSelectionModel().addListSelectionListener(e -> updateButtonStates());
        cardsTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && session.canEditOperations()) {
                    DiscountCardWithClient selected = getSelectedCard();
                    if (selected != null) {
                        prepareAndOpenCardDialog(selected.card());
                    }
                }
            }
        });

        root.add(DesktopStyle.wrapScroll(cardsTable), BorderLayout.CENTER);
        return root;
    }

    // -------------------------------------------------------------------------
    // Загрузка данных
    // -------------------------------------------------------------------------

    private void loadServices() {
        String filter = servicesSearchField.getText();
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Загрузка списка услуг…",
                () -> catalogRepo.listServices(session, filter),
                items -> {
                    servicesModel.setRows(items);
                    updateButtonStates();
                    statusConsumer.accept("Услуг в справочнике: " + items.size());
                }
        );
    }

    private void loadSpareParts() {
        String filter = partsSearchField.getText();
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Загрузка списка запчастей…",
                () -> catalogRepo.listSpareParts(session, filter),
                items -> {
                    partsModel.setRows(items);
                    updateButtonStates();
                    statusConsumer.accept("Запчастей на складе: " + items.size());
                }
        );
    }

    private void loadWorkers() {
        String filter = workersSearchField.getText();
        boolean activeOnly = workersActiveOnlyCheck.isSelected();
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Загрузка списка мастеров…",
                () -> catalogRepo.listWorkers(session, filter, activeOnly),
                items -> {
                    workersModel.setRows(items);
                    updateButtonStates();
                    statusConsumer.accept("Мастеров в списке: " + items.size());
                }
        );
    }

    private void loadDiscountCards() {
        String filter = cardsSearchField.getText();
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Загрузка скидочных карт…",
                () -> catalogRepo.listDiscountCardsWithClient(session, filter),
                items -> {
                    cardsModel.setRows(items);
                    updateButtonStates();
                    statusConsumer.accept("Скидочных карт: " + items.size());
                }
        );
    }

    // -------------------------------------------------------------------------
    // Диалоги создания и редактирования
    // -------------------------------------------------------------------------

    private void openServiceDialog(ServiceItem existing) {
        if (!session.isAdmin()) {
            return;
        }
        boolean editing = existing != null;

        JTextField nameField = Dialogs.createMaxLenField(20, editing ? existing.serviceName() : "");
        JTextField typeField = Dialogs.createMaxLenField(20, editing ? existing.serviceType() : "");
        JTextField priceField = new JTextField(24);
        DesktopStyle.styleInput(priceField);
        if (editing && existing.basePrice() != null) {
            priceField.setText(existing.basePrice().toPlainString());
        }

        JPanel form = Dialogs.createFormPanel();
        Dialogs.addFormRow(form, 0, "Название услуги *", nameField, "До 20 символов");
        Dialogs.addFormRow(form, 1, "Категория *", typeField, "Например: ТО, Диагностика, Ремонт (до 20 символов)");
        Dialogs.addFormRow(form, 2, "Базовая цена, ₽ *", priceField, "Неотрицательное число, например: 1500.00");

        boolean confirmed = Dialogs.showFormDialog(
                this,
                editing ? "Изменение услуги" : "Новая услуга",
                form,
                () -> {
                    try {
                        ErrorTranslator.requireNonBlankMaxLength(nameField.getText(), 20, "Название услуги");
                        ErrorTranslator.requireNonBlankMaxLength(typeField.getText(), 20, "Категория услуги");
                        parseNonNegativeMoney(priceField.getText(), "Базовая цена");
                        return null;
                    } catch (ValidationException ex) {
                        return ex.getMessage();
                    }
                }
        );

        if (!confirmed) {
            return;
        }

        String name = nameField.getText().trim();
        String type = typeField.getText().trim();
        BigDecimal price = parseNonNegativeMoney(priceField.getText(), "Базовая цена");

        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                editing ? "Сохранение услуги…" : "Добавление услуги…",
                () -> {
                    if (editing) {
                        catalogRepo.updateService(session, existing.serviceId(), name, type, price);
                    } else {
                        catalogRepo.createService(session, name, type, price);
                    }
                },
                this::loadServices
        );
    }

    private void deleteSelectedService() {
        ServiceItem selected = getSelectedService();
        if (selected == null || !session.isAdmin()) {
            return;
        }
        if (!Dialogs.confirmDanger(
                this,
                "Удаление услуги",
                "Удалить услугу «" + selected.serviceName() + "» из справочника?"
        )) {
            return;
        }
        Dialogs.runAsync(
                this,
                deleteServiceButton,
                statusConsumer,
                "Удаление услуги…",
                () -> catalogRepo.deleteService(session, selected.serviceId()),
                this::loadServices
        );
    }

    private void openSparePartDialog(SparePart existing) {
        if (!session.isAdmin()) {
            return;
        }
        boolean editing = existing != null;

        JTextField nameField = Dialogs.createMaxLenField(40, editing ? existing.sparePartName() : "");
        JTextField costField = new JTextField(24);
        JTextField qtyField = new JTextField(24);
        DesktopStyle.styleInput(costField);
        DesktopStyle.styleInput(qtyField);
        if (editing) {
            if (existing.unitCost() != null) {
                costField.setText(existing.unitCost().toPlainString());
            }
            qtyField.setText(String.valueOf(existing.stockQty()));
        } else {
            qtyField.setText("0");
        }

        JPanel form = Dialogs.createFormPanel();
        Dialogs.addFormRow(form, 0, "Наименование *", nameField, "До 40 символов");
        Dialogs.addFormRow(form, 1, "Цена за единицу, ₽ *", costField, "Неотрицательное число");
        Dialogs.addFormRow(form, 2, "Остаток на складе, шт. *", qtyField, "Целое число, не меньше 0");

        boolean confirmed = Dialogs.showFormDialog(
                this,
                editing ? "Изменение запчасти" : "Новая запчасть",
                form,
                () -> {
                    try {
                        ErrorTranslator.requireNonBlankMaxLength(nameField.getText(), 40, "Наименование запчасти");
                        parseNonNegativeMoney(costField.getText(), "Цена за единицу");
                        parseNonNegativeInt(qtyField.getText(), "Остаток на складе");
                        return null;
                    } catch (ValidationException ex) {
                        return ex.getMessage();
                    }
                }
        );

        if (!confirmed) {
            return;
        }

        String name = nameField.getText().trim();
        BigDecimal cost = parseNonNegativeMoney(costField.getText(), "Цена за единицу");
        int stockQty = parseNonNegativeInt(qtyField.getText(), "Остаток на складе");

        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                editing ? "Сохранение запчасти…" : "Добавление запчасти…",
                () -> {
                    if (editing) {
                        catalogRepo.updateSparePart(session, existing.sparePartId(), name, cost, stockQty);
                    } else {
                        catalogRepo.createSparePart(session, name, cost, stockQty);
                    }
                },
                this::loadSpareParts
        );
    }

    private void deleteSelectedSparePart() {
        SparePart selected = getSelectedSparePart();
        if (selected == null || !session.isAdmin()) {
            return;
        }
        if (!Dialogs.confirmDanger(
                this,
                "Удаление запчасти",
                "Удалить запчасть «" + selected.sparePartName() + "» со склада?"
        )) {
            return;
        }
        Dialogs.runAsync(
                this,
                deletePartButton,
                statusConsumer,
                "Удаление запчасти…",
                () -> catalogRepo.deleteSparePart(session, selected.sparePartId()),
                this::loadSpareParts
        );
    }

    private void openWorkerDialog(Worker existing) {
        if (!session.isAdmin()) {
            return;
        }
        boolean editing = existing != null;

        JTextField lastNameField = Dialogs.createMaxLenField(40, editing ? existing.lastName() : "");
        JTextField firstNameField = Dialogs.createMaxLenField(40, editing ? existing.firstName() : "");
        JTextField middleNameField = Dialogs.createMaxLenField(40, editing ? safeText(existing.middleName()) : "");
        JTextField positionField = Dialogs.createMaxLenField(20, editing ? existing.position() : "");
        JTextField experienceField = Dialogs.createMaxLenField(40, editing ? safeText(existing.experience()) : "");
        JTextField hiredAtField = new JTextField(24);
        DesktopStyle.styleInput(hiredAtField);
        LocalDate initialDate = (editing && existing.hiredAt() != null) ? existing.hiredAt() : LocalDate.now();
        hiredAtField.setText(initialDate.toString());

        JCheckBox activeCheck = new JCheckBox("Работает (активен)", !editing || existing.active());
        activeCheck.setOpaque(false);
        activeCheck.setFont(DesktopStyle.regularFont(13));

        JPanel form = Dialogs.createFormPanel();
        Dialogs.addFormRow(form, 0, "Фамилия *", lastNameField);
        Dialogs.addFormRow(form, 1, "Имя *", firstNameField);
        Dialogs.addFormRow(form, 2, "Отчество", middleNameField);
        Dialogs.addFormRow(form, 3, "Должность *", positionField, "Например: Механик, Электрик (до 20 символов)");
        Dialogs.addFormRow(form, 4, "Стаж / квалификация", experienceField, "Например: 7 лет, 5 разряд");
        Dialogs.addFormRow(form, 5, "Дата приёма *", hiredAtField, "Формат: ГГГГ-ММ-ДД или ДД.ММ.ГГГГ");
        Dialogs.addFormRow(form, 6, "Статус", activeCheck);

        boolean confirmed = Dialogs.showFormDialog(
                this,
                editing ? "Изменение данных мастера" : "Новый мастер",
                form,
                () -> {
                    try {
                        ErrorTranslator.requireNonBlankMaxLength(lastNameField.getText(), 40, "Фамилия");
                        ErrorTranslator.requireNonBlankMaxLength(firstNameField.getText(), 40, "Имя");
                        ErrorTranslator.trimToNullMaxLength(middleNameField.getText(), 40, "Отчество");
                        ErrorTranslator.requireNonBlankMaxLength(positionField.getText(), 20, "Должность");
                        ErrorTranslator.trimToNullMaxLength(experienceField.getText(), 40, "Стаж / квалификация");
                        parseDate(hiredAtField.getText(), "Дата приёма на работу");
                        return null;
                    } catch (ValidationException ex) {
                        return ex.getMessage();
                    }
                }
        );

        if (!confirmed) {
            return;
        }

        String lastName = lastNameField.getText().trim();
        String firstName = firstNameField.getText().trim();
        String middleName = ErrorTranslator.trimToNull(middleNameField.getText());
        String position = positionField.getText().trim();
        String experience = ErrorTranslator.trimToNull(experienceField.getText());
        LocalDate hiredAt = parseDate(hiredAtField.getText(), "Дата приёма на работу");
        boolean active = activeCheck.isSelected();

        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                editing ? "Сохранение данных мастера…" : "Добавление мастера…",
                () -> {
                    if (editing) {
                        catalogRepo.updateWorker(
                                session, existing.workerId(),
                                lastName, firstName, middleName, position, experience, active, hiredAt
                        );
                    } else {
                        catalogRepo.createWorker(
                                session,
                                lastName, firstName, middleName, position, experience, active, hiredAt
                        );
                    }
                },
                this::loadWorkers
        );
    }

    private void deleteSelectedWorker() {
        Worker selected = getSelectedWorker();
        if (selected == null || !session.isAdmin()) {
            return;
        }
        if (!Dialogs.confirmDanger(
                this,
                "Удаление мастера",
                "Удалить мастера «" + selected.fullName() + "»?"
        )) {
            return;
        }
        Dialogs.runAsync(
                this,
                deleteWorkerButton,
                statusConsumer,
                "Удаление мастера…",
                () -> catalogRepo.deleteWorker(session, selected.workerId()),
                this::loadWorkers
        );
    }

    private void prepareAndOpenCardDialog(DiscountCard existing) {
        if (!session.canEditOperations()) {
            return;
        }
        Dialogs.runAsync(
                this,
                addCardButton,
                statusConsumer,
                "Загрузка списка клиентов…",
                () -> clientRepo.listClients(session, null),
                clients -> openDiscountCardDialog(existing, clients)
        );
    }

    private void openDiscountCardDialog(DiscountCard existing, List<Client> clients) {
        if (clients.isEmpty()) {
            Dialogs.showWarning(
                    this,
                    "Нет клиентов",
                    "Сначала добавьте хотя бы одного клиента в разделе «Клиенты»."
            );
            return;
        }
        boolean editing = existing != null;

        JComboBox<ClientOption> clientCombo = new JComboBox<>();
        clientCombo.setFont(DesktopStyle.regularFont(14));
        ClientOption preselected = null;
        for (Client c : clients) {
            ClientOption opt = new ClientOption(c);
            clientCombo.addItem(opt);
            if (editing && c.clientId() == existing.clientId()) {
                preselected = opt;
            }
        }
        if (preselected != null) {
            clientCombo.setSelectedItem(preselected);
        }

        JTextField cardNoField = new JTextField(24);
        DesktopStyle.styleInput(cardNoField);
        if (editing) {
            cardNoField.setText(String.valueOf(existing.cardNo()));
        }

        String initialHolder = editing
                ? existing.cardHolder()
                : clipToMax(((ClientOption) clientCombo.getSelectedItem()).shortHolderName(), 40);
        JTextField holderField = Dialogs.createMaxLenField(40, initialHolder);

        if (!editing) {
            clientCombo.addActionListener(e -> {
                Object sel = clientCombo.getSelectedItem();
                if (sel instanceof ClientOption opt) {
                    holderField.setText(clipToMax(opt.shortHolderName(), 40));
                }
            });
        }

        JTextField discountField = new JTextField(24);
        DesktopStyle.styleInput(discountField);
        discountField.setText(editing && existing.discountPct() != null
                ? existing.discountPct().toPlainString()
                : "5.00");

        JTextField startDateField = new JTextField(24);
        DesktopStyle.styleInput(startDateField);
        LocalDate initialStart = (editing && existing.cardStart() != null) ? existing.cardStart() : LocalDate.now();
        startDateField.setText(initialStart.toString());

        JPanel form = Dialogs.createFormPanel();
        Dialogs.addFormRow(form, 0, "Клиент *", clientCombo);
        Dialogs.addFormRow(form, 1, "Номер карты *", cardNoField, "Уникальное положительное число");
        Dialogs.addFormRow(form, 2, "Владелец на карте *", holderField, "До 40 символов");
        Dialogs.addFormRow(form, 3, "Размер скидки, % *", discountField, "От 0 до 100");
        Dialogs.addFormRow(form, 4, "Дата начала действия *", startDateField, "Формат: ГГГГ-ММ-ДД или ДД.ММ.ГГГГ");

        boolean confirmed = Dialogs.showFormDialog(
                this,
                editing ? "Изменение скидочной карты" : "Выдача скидочной карты",
                form,
                () -> {
                    try {
                        if (!(clientCombo.getSelectedItem() instanceof ClientOption)) {
                            throw new ValidationException("Выберите клиента.");
                        }
                        parsePositiveInt(cardNoField.getText(), "Номер карты");
                        ErrorTranslator.requireNonBlankMaxLength(holderField.getText(), 40, "Владелец карты");
                        parseDiscountPct(discountField.getText());
                        parseDate(startDateField.getText(), "Дата начала действия");
                        return null;
                    } catch (ValidationException ex) {
                        return ex.getMessage();
                    }
                }
        );

        if (!confirmed) {
            return;
        }

        ClientOption selectedClient = (ClientOption) clientCombo.getSelectedItem();
        int clientId = selectedClient.client().clientId();
        int cardNo = parsePositiveInt(cardNoField.getText(), "Номер карты");
        String holder = holderField.getText().trim();
        BigDecimal discountPct = parseDiscountPct(discountField.getText());
        LocalDate cardStart = parseDate(startDateField.getText(), "Дата начала действия");

        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                editing ? "Сохранение скидочной карты…" : "Выдача скидочной карты…",
                () -> {
                    if (editing) {
                        catalogRepo.updateDiscountCard(
                                session, existing.cardId(), clientId, cardNo, holder, discountPct, cardStart
                        );
                    } else {
                        catalogRepo.createDiscountCard(
                                session, clientId, cardNo, holder, discountPct, cardStart
                        );
                    }
                },
                this::loadDiscountCards
        );
    }

    private void deleteSelectedCard() {
        DiscountCardWithClient selected = getSelectedCard();
        if (selected == null || !session.isAdmin()) {
            return;
        }
        if (!Dialogs.confirmDanger(
                this,
                "Удаление скидочной карты",
                "Удалить скидочную карту №" + selected.card().cardNo() + " (" + selected.clientFullName() + ")?"
        )) {
            return;
        }
        Dialogs.runAsync(
                this,
                deleteCardButton,
                statusConsumer,
                "Удаление скидочной карты…",
                () -> catalogRepo.deleteDiscountCard(session, selected.card().cardId()),
                this::loadDiscountCards
        );
    }

    // -------------------------------------------------------------------------
    // Состояние кнопок и выбранные строки
    // -------------------------------------------------------------------------

    private void updateButtonStates() {
        boolean isAdmin = session.isAdmin();
        boolean canEditOps = session.canEditOperations();

        boolean serviceSelected = getSelectedService() != null;
        addServiceButton.setEnabled(isAdmin);
        editServiceButton.setEnabled(isAdmin && serviceSelected);
        deleteServiceButton.setEnabled(isAdmin && serviceSelected);

        boolean partSelected = getSelectedSparePart() != null;
        addPartButton.setEnabled(isAdmin);
        editPartButton.setEnabled(isAdmin && partSelected);
        deletePartButton.setEnabled(isAdmin && partSelected);

        boolean workerSelected = getSelectedWorker() != null;
        addWorkerButton.setEnabled(isAdmin);
        editWorkerButton.setEnabled(isAdmin && workerSelected);
        deleteWorkerButton.setEnabled(isAdmin && workerSelected);

        boolean cardSelected = getSelectedCard() != null;
        addCardButton.setEnabled(canEditOps);
        editCardButton.setEnabled(canEditOps && cardSelected);
        deleteCardButton.setEnabled(isAdmin && cardSelected);
    }

    private ServiceItem getSelectedService() {
        int row = servicesTable == null ? -1 : servicesTable.getSelectedRow();
        return row >= 0 ? servicesModel.getAt(row) : null;
    }

    private SparePart getSelectedSparePart() {
        int row = partsTable == null ? -1 : partsTable.getSelectedRow();
        return row >= 0 ? partsModel.getAt(row) : null;
    }

    private Worker getSelectedWorker() {
        int row = workersTable == null ? -1 : workersTable.getSelectedRow();
        return row >= 0 ? workersModel.getAt(row) : null;
    }

    private DiscountCardWithClient getSelectedCard() {
        int row = cardsTable == null ? -1 : cardsTable.getSelectedRow();
        return row >= 0 ? cardsModel.getAt(row) : null;
    }

    // -------------------------------------------------------------------------
    // Парсинг и валидация полей
    // -------------------------------------------------------------------------

    private static BigDecimal parseNonNegativeMoney(String raw, String fieldLabel) {
        String clean = ErrorTranslator.requireNonBlank(raw, fieldLabel).replace(" ", "").replace(',', '.');
        try {
            BigDecimal val = new BigDecimal(clean);
            if (val.compareTo(BigDecimal.ZERO) < 0) {
                throw new ValidationException("Поле «" + fieldLabel + "» не может быть отрицательным.");
            }
            return val;
        } catch (NumberFormatException ex) {
            throw new ValidationException("Поле «" + fieldLabel + "» должно содержать корректное число.");
        }
    }

    private static BigDecimal parseDiscountPct(String raw) {
        String clean = ErrorTranslator.requireNonBlank(raw, "Размер скидки (%)").replace(" ", "").replace(',', '.');
        try {
            BigDecimal val = new BigDecimal(clean);
            if (val.compareTo(BigDecimal.ZERO) < 0 || val.compareTo(new BigDecimal("100")) > 0) {
                throw new ValidationException("Размер скидки должен быть от 0 до 100%.");
            }
            return val;
        } catch (NumberFormatException ex) {
            throw new ValidationException("Поле «Размер скидки (%)» должно содержать число от 0 до 100.");
        }
    }

    private static int parseNonNegativeInt(String raw, String fieldLabel) {
        String clean = ErrorTranslator.requireNonBlank(raw, fieldLabel).replace(" ", "");
        try {
            int val = Integer.parseInt(clean);
            if (val < 0) {
                throw new ValidationException("Поле «" + fieldLabel + "» не может быть отрицательным.");
            }
            return val;
        } catch (NumberFormatException ex) {
            throw new ValidationException("Поле «" + fieldLabel + "» должно быть целым числом.");
        }
    }

    private static int parsePositiveInt(String raw, String fieldLabel) {
        String clean = ErrorTranslator.requireNonBlank(raw, fieldLabel).replace(" ", "");
        try {
            int val = Integer.parseInt(clean);
            if (val <= 0) {
                throw new ValidationException("Поле «" + fieldLabel + "» должно быть положительным числом.");
            }
            return val;
        } catch (NumberFormatException ex) {
            throw new ValidationException("Поле «" + fieldLabel + "» должно быть целым положительным числом.");
        }
    }

    private static LocalDate parseDate(String raw, String fieldLabel) {
        String clean = ErrorTranslator.requireNonBlank(raw, fieldLabel);
        try {
            return LocalDate.parse(clean);
        } catch (DateTimeParseException ignored) {
            try {
                return LocalDate.parse(clean, RU_DATE_INPUT);
            } catch (DateTimeParseException ex) {
                throw new ValidationException(
                        "Поле «" + fieldLabel + "» должно быть в формате ГГГГ-ММ-ДД или ДД.ММ.ГГГГ."
                );
            }
        }
    }

    private static String safeText(String value) {
        return value == null ? "" : value;
    }

    private static String clipToMax(String value, int maxLen) {
        if (value == null) {
            return "";
        }
        return value.length() > maxLen ? value.substring(0, maxLen) : value;
    }

    // -------------------------------------------------------------------------
    // Вспомогательные модели
    // -------------------------------------------------------------------------

    private record ClientOption(Client client) {
        String shortHolderName() {
            return client.fullName();
        }

        @Override
        public String toString() {
            String phone = (client.phone() == null || client.phone().isBlank()) ? "" : " · " + client.phone();
            return client.fullName() + phone;
        }
    }

    private static final class ServicesTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"№", "Название услуги", "Категория", "Базовая цена"};
        private List<ServiceItem> rows = List.of();

        void setRows(List<ServiceItem> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        ServiceItem getAt(int row) {
            return rows.get(row);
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
            ServiceItem item = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> item.serviceId();
                case 1 -> item.serviceName();
                case 2 -> item.serviceType();
                case 3 -> DesktopStyle.formatCurrency(item.basePrice());
                default -> "";
            };
        }
    }

    private static final class SparePartsTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"№", "Наименование запчасти", "Цена за ед.", "Остаток на складе"};
        private List<SparePart> rows = List.of();

        void setRows(List<SparePart> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        SparePart getAt(int row) {
            return rows.get(row);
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
            SparePart item = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> item.sparePartId();
                case 1 -> item.sparePartName();
                case 2 -> DesktopStyle.formatCurrency(item.unitCost());
                case 3 -> item.stockQty() + " шт.";
                default -> "";
            };
        }
    }

    private static final class WorkersTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"№", "ФИО мастера", "Должность", "Стаж / квалификация", "Статус", "Дата приёма"};
        private List<Worker> rows = List.of();

        void setRows(List<Worker> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        Worker getAt(int row) {
            return rows.get(row);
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
            Worker w = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> w.workerId();
                case 1 -> w.fullName();
                case 2 -> w.position();
                case 3 -> w.experience() == null || w.experience().isBlank() ? "—" : w.experience();
                case 4 -> w.active() ? "Активен" : "Неактивен";
                case 5 -> DesktopStyle.formatDate(w.hiredAt());
                default -> "";
            };
        }
    }

    private static final class DiscountCardsTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"№", "Номер карты", "Клиент", "Владелец на карте", "Скидка", "Дата выдачи"};
        private List<DiscountCardWithClient> rows = List.of();

        void setRows(List<DiscountCardWithClient> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        DiscountCardWithClient getAt(int row) {
            return rows.get(row);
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
            DiscountCardWithClient item = rows.get(rowIndex);
            DiscountCard card = item.card();
            return switch (columnIndex) {
                case 0 -> card.cardId();
                case 1 -> card.cardNo();
                case 2 -> item.clientFullName() == null || item.clientFullName().isBlank() ? "—" : item.clientFullName();
                case 3 -> card.cardHolder();
                case 4 -> DesktopStyle.formatPercent(card.discountPct());
                case 5 -> DesktopStyle.formatDate(card.cardStart());
                default -> "";
            };
        }
    }
}
