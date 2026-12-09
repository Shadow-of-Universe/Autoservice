package com.autoservice.ui;

import com.autoservice.db.ClientRepository;
import com.autoservice.db.ClientRepository.CarWithClient;
import com.autoservice.db.ErrorTranslator;
import com.autoservice.db.ErrorTranslator.ValidationException;
import com.autoservice.model.DomainModels.Car;
import com.autoservice.model.DomainModels.Client;
import com.autoservice.model.UserSession;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Раздел управления клиентами автосервиса и их автомобилями.
 */
public class ClientsPanel extends JPanel {

    private final UserSession session;
    private final ClientRepository clientRepo;
    private final Consumer<String> statusConsumer;

    // Вкладка «Клиенты»
    private final JTextField clientsSearchField;
    private final JButton clientsRefreshButton;
    private final JButton addClientButton;
    private final JButton editClientButton;
    private final JButton deleteClientButton;
    private final DefaultTableModel clientsTableModel;
    private final JTable clientsTable;
    private List<Client> loadedClients = new ArrayList<>();

    // Вкладка «Автомобили клиентов»
    private final JTextField carsSearchField;
    private final JButton carsRefreshButton;
    private final JButton addCarButton;
    private final JButton editCarButton;
    private final JButton deleteCarButton;
    private final DefaultTableModel carsTableModel;
    private final JTable carsTable;
    private List<CarWithClient> loadedCars = new ArrayList<>();

    public ClientsPanel(
            UserSession session,
            ClientRepository clientRepo,
            Consumer<String> statusConsumer
    ) {
        this.session = Objects.requireNonNull(session, "session");
        this.clientRepo = Objects.requireNonNull(clientRepo, "clientRepo");
        this.statusConsumer = statusConsumer;

        setLayout(new BorderLayout(0, 12));
        setBackground(DesktopStyle.BG_APP);
        setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));

        add(buildHeaderCard(), BorderLayout.NORTH);

        // Клиенты
        clientsSearchField = DesktopStyle.createSearchField("Поиск клиента по ФИО, телефону или почте…");
        clientsSearchField.setPreferredSize(new Dimension(290, 34));
        clientsRefreshButton = DesktopStyle.secondaryButton("Обновить");
        addClientButton = DesktopStyle.primaryButton("+ Добавить клиента");
        editClientButton = DesktopStyle.secondaryButton("Изменить");
        deleteClientButton = DesktopStyle.dangerButton("Удалить");

        clientsTableModel = createReadOnlyModel(new String[]{
                "№", "ФИО", "Телефон", "Эл. почта", "Статус", "Дата регистрации"
        });
        clientsTable = new JTable(clientsTableModel);
        DesktopStyle.styleTable(clientsTable);
        configureClientsTableColumns();

        // Автомобили клиентов
        carsSearchField = DesktopStyle.createSearchField("Поиск по госномеру, марке, владельцу, книжке…");
        carsSearchField.setPreferredSize(new Dimension(290, 34));
        carsRefreshButton = DesktopStyle.secondaryButton("Обновить");
        addCarButton = DesktopStyle.primaryButton("+ Добавить автомобиль");
        editCarButton = DesktopStyle.secondaryButton("Изменить");
        deleteCarButton = DesktopStyle.dangerButton("Удалить");

        carsTableModel = createReadOnlyModel(new String[]{
                "Госномер", "Марка", "Год выпуска", "Владелец", "Сервисная книжка №", "Примечание"
        });
        carsTable = new JTable(carsTableModel);
        DesktopStyle.styleTable(carsTable);
        configureCarsTableColumns();

        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(DesktopStyle.boldFont(13));
        tabs.addTab("Клиенты", buildClientsTab());
        tabs.addTab("Автомобили клиентов", buildCarsTab());
        add(tabs, BorderLayout.CENTER);

        wireEvents();
        updateActionButtonsState();
    }

    public void refreshData() {
        String clientsSearch = clientsSearchField.getText();
        String carsSearch = carsSearchField.getText();
        Integer selectedClientId = getSelectedClient() != null ? getSelectedClient().clientId() : null;
        Integer selectedCarId = getSelectedCar() != null ? getSelectedCar().car().carId() : null;

        Dialogs.runAsync(
                this,
                null,
                statusConsumer,
                "Загрузка списка клиентов и автомобилей…",
                () -> new ClientsAndCarsData(
                        clientRepo.listClients(session, clientsSearch),
                        clientRepo.listCarsWithClient(session, carsSearch)
                ),
                data -> {
                    renderClients(data.clients(), selectedClientId);
                    renderCars(data.cars(), selectedCarId);
                }
        );
    }

    private JPanel buildHeaderCard() {
        JPanel card = DesktopStyle.createCard(new BorderLayout(), 12);
        JPanel titleBlock = new JPanel();
        titleBlock.setOpaque(false);
        titleBlock.setLayout(new BoxLayout(titleBlock, BoxLayout.Y_AXIS));
        titleBlock.add(DesktopStyle.titleLabel("Клиенты и автомобили"));
        titleBlock.add(DesktopStyle.subtitleLabel("Ведение клиентской базы, учёт статуса постоянного клиента и регистрация транспортных средств"));
        card.add(titleBlock, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildClientsTab() {
        JPanel card = DesktopStyle.createCard(new BorderLayout(0, 10), 12);

        JPanel toolbar = new JPanel(new BorderLayout(8, 6));
        toolbar.setOpaque(false);

        JPanel searchRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        searchRow.setOpaque(false);
        searchRow.add(clientsSearchField);
        searchRow.add(clientsRefreshButton);

        JPanel actionsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actionsRow.setOpaque(false);
        actionsRow.add(addClientButton);
        actionsRow.add(editClientButton);
        actionsRow.add(deleteClientButton);

        toolbar.add(searchRow, BorderLayout.NORTH);
        toolbar.add(actionsRow, BorderLayout.SOUTH);

        card.add(toolbar, BorderLayout.NORTH);
        card.add(DesktopStyle.wrapScroll(clientsTable), BorderLayout.CENTER);
        return card;
    }

    private JPanel buildCarsTab() {
        JPanel card = DesktopStyle.createCard(new BorderLayout(0, 10), 12);

        JPanel toolbar = new JPanel(new BorderLayout(8, 6));
        toolbar.setOpaque(false);

        JPanel searchRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        searchRow.setOpaque(false);
        searchRow.add(carsSearchField);
        searchRow.add(carsRefreshButton);

        JPanel actionsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actionsRow.setOpaque(false);
        actionsRow.add(addCarButton);
        actionsRow.add(editCarButton);
        actionsRow.add(deleteCarButton);

        toolbar.add(searchRow, BorderLayout.NORTH);
        toolbar.add(actionsRow, BorderLayout.SOUTH);

        card.add(toolbar, BorderLayout.NORTH);
        card.add(DesktopStyle.wrapScroll(carsTable), BorderLayout.CENTER);
        return card;
    }

    private void configureClientsTableColumns() {
        clientsTable.getColumnModel().getColumn(0).setPreferredWidth(55);
        clientsTable.getColumnModel().getColumn(0).setMaxWidth(75);
        clientsTable.getColumnModel().getColumn(1).setPreferredWidth(230);
        clientsTable.getColumnModel().getColumn(2).setPreferredWidth(145);
        clientsTable.getColumnModel().getColumn(3).setPreferredWidth(200);
        clientsTable.getColumnModel().getColumn(4).setPreferredWidth(155);
        clientsTable.getColumnModel().getColumn(5).setPreferredWidth(135);

        clientsTable.getColumnModel().getColumn(0).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        clientsTable.getColumnModel().getColumn(4).setCellRenderer(new RegularClientCellRenderer());
    }

    private void configureCarsTableColumns() {
        carsTable.getColumnModel().getColumn(0).setPreferredWidth(115);
        carsTable.getColumnModel().getColumn(1).setPreferredWidth(150);
        carsTable.getColumnModel().getColumn(2).setPreferredWidth(95);
        carsTable.getColumnModel().getColumn(3).setPreferredWidth(220);
        carsTable.getColumnModel().getColumn(4).setPreferredWidth(145);
        carsTable.getColumnModel().getColumn(5).setPreferredWidth(220);

        carsTable.getColumnModel().getColumn(2).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        carsTable.getColumnModel().getColumn(4).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
    }

    private void wireEvents() {
        clientsRefreshButton.addActionListener(e -> refreshClientsAsync(getSelectedClientId(), clientsRefreshButton));
        clientsSearchField.addActionListener(e -> refreshClientsAsync(getSelectedClientId(), clientsRefreshButton));

        carsRefreshButton.addActionListener(e -> refreshCarsAsync(getSelectedCarId(), carsRefreshButton));
        carsSearchField.addActionListener(e -> refreshCarsAsync(getSelectedCarId(), carsRefreshButton));

        clientsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateActionButtonsState();
            }
        });
        carsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateActionButtonsState();
            }
        });

        addClientButton.addActionListener(e -> openClientDialog(null));
        editClientButton.addActionListener(e -> {
            Client selected = getSelectedClient();
            if (selected != null) {
                openClientDialog(selected);
            }
        });
        deleteClientButton.addActionListener(e -> deleteSelectedClient());

        addCarButton.addActionListener(e -> openCarDialog(null));
        editCarButton.addActionListener(e -> {
            CarWithClient selected = getSelectedCar();
            if (selected != null) {
                openCarDialog(selected.car());
            }
        });
        deleteCarButton.addActionListener(e -> deleteSelectedCar());
    }

    private void refreshClientsAsync(Integer preferredClientId, Component trigger) {
        String search = clientsSearchField.getText();
        Dialogs.runAsync(
                this,
                trigger,
                statusConsumer,
                "Обновление списка клиентов…",
                () -> clientRepo.listClients(session, search),
                clients -> renderClients(clients, preferredClientId)
        );
    }

    private void refreshCarsAsync(Integer preferredCarId, Component trigger) {
        String search = carsSearchField.getText();
        Dialogs.runAsync(
                this,
                trigger,
                statusConsumer,
                "Обновление списка автомобилей…",
                () -> clientRepo.listCarsWithClient(session, search),
                cars -> renderCars(cars, preferredCarId)
        );
    }

    private void renderClients(List<Client> clients, Integer preferredClientId) {
        loadedClients = clients != null ? clients : List.of();
        clientsTableModel.setRowCount(0);
        int rowToSelect = -1;
        for (int i = 0; i < loadedClients.size(); i++) {
            Client c = loadedClients.get(i);
            clientsTableModel.addRow(new Object[]{
                    c.clientId(),
                    c.fullName(),
                    nonBlankOrDash(c.phone()),
                    nonBlankOrDash(c.email()),
                    c.regular(),
                    DesktopStyle.formatDateTime(c.createdAt())
            });
            if (preferredClientId != null && c.clientId() == preferredClientId) {
                rowToSelect = i;
            }
        }
        if (rowToSelect >= 0) {
            clientsTable.setRowSelectionInterval(rowToSelect, rowToSelect);
        } else if (!loadedClients.isEmpty()) {
            clientsTable.setRowSelectionInterval(0, 0);
        } else {
            clientsTable.clearSelection();
        }
        updateActionButtonsState();
    }

    private void renderCars(List<CarWithClient> cars, Integer preferredCarId) {
        loadedCars = cars != null ? cars : List.of();
        carsTableModel.setRowCount(0);
        int rowToSelect = -1;
        for (int i = 0; i < loadedCars.size(); i++) {
            CarWithClient item = loadedCars.get(i);
            Car car = item.car();
            carsTableModel.addRow(new Object[]{
                    car.carNumber(),
                    car.carMark(),
                    car.manufactureYear(),
                    nonBlankOrDash(item.clientFullName()),
                    car.ledgerNo(),
                    nonBlankOrDash(car.carComment())
            });
            if (preferredCarId != null && car.carId() == preferredCarId) {
                rowToSelect = i;
            }
        }
        if (rowToSelect >= 0) {
            carsTable.setRowSelectionInterval(rowToSelect, rowToSelect);
        } else if (!loadedCars.isEmpty()) {
            carsTable.setRowSelectionInterval(0, 0);
        } else {
            carsTable.clearSelection();
        }
        updateActionButtonsState();
    }

    private void updateActionButtonsState() {
        boolean canEdit = session.canEditOperations();
        boolean isAdmin = session.isAdmin();

        boolean hasClient = getSelectedClient() != null;
        addClientButton.setEnabled(canEdit);
        editClientButton.setEnabled(canEdit && hasClient);
        deleteClientButton.setEnabled(isAdmin && hasClient);

        boolean hasCar = getSelectedCar() != null;
        addCarButton.setEnabled(canEdit);
        editCarButton.setEnabled(canEdit && hasCar);
        deleteCarButton.setEnabled(isAdmin && hasCar);
    }

    // -------------------------------------------------------------------------
    // Диалоги клиентов
    // -------------------------------------------------------------------------

    private void openClientDialog(Client existing) {
        boolean isNew = existing == null;
        JTextField lastNameField = Dialogs.createMaxLenField(40, isNew ? "" : existing.lastName());
        JTextField firstNameField = Dialogs.createMaxLenField(40, isNew ? "" : existing.firstName());
        JTextField middleNameField = Dialogs.createMaxLenField(40, isNew ? "" : existing.middleName());
        JTextField phoneField = Dialogs.createMaxLenField(20, isNew ? "" : existing.phone());
        JTextField emailField = Dialogs.createMaxLenField(100, isNew ? "" : existing.email());
        JCheckBox regularCheck = new JCheckBox("Постоянный клиент", !isNew && existing.regular());
        regularCheck.setOpaque(false);
        regularCheck.setFont(DesktopStyle.regularFont(13));

        JPanel form = Dialogs.createFormPanel();
        Dialogs.addFormRow(form, 0, "Фамилия *", lastNameField, "Обязательное поле, до 40 символов");
        Dialogs.addFormRow(form, 1, "Имя *", firstNameField, "Обязательное поле, до 40 символов");
        Dialogs.addFormRow(form, 2, "Отчество", middleNameField, "До 40 символов");
        Dialogs.addFormRow(form, 3, "Телефон", phoneField, "До 20 символов");
        Dialogs.addFormRow(form, 4, "Эл. почта", emailField, "До 100 символов");
        Dialogs.addFormRow(form, 5, "Статус", regularCheck);

        String title = isNew ? "Новый клиент" : "Редактирование клиента";
        boolean ok = Dialogs.showFormDialog(this, title, form, () -> {
            try {
                ErrorTranslator.requireNonBlankMaxLength(lastNameField.getText(), 40, "Фамилия");
                ErrorTranslator.requireNonBlankMaxLength(firstNameField.getText(), 40, "Имя");
                ErrorTranslator.trimToNullMaxLength(middleNameField.getText(), 40, "Отчество");
                ErrorTranslator.trimToNullMaxLength(phoneField.getText(), 20, "Телефон");
                ErrorTranslator.trimToNullMaxLength(emailField.getText(), 100, "Эл. почта");
                return null;
            } catch (ValidationException ex) {
                return ex.getMessage();
            }
        });
        if (!ok) {
            return;
        }

        String lastName = lastNameField.getText();
        String firstName = firstNameField.getText();
        String middleName = middleNameField.getText();
        String phone = phoneField.getText();
        String email = emailField.getText();
        boolean regular = regularCheck.isSelected();

        Dialogs.runAsync(
                this,
                isNew ? addClientButton : editClientButton,
                statusConsumer,
                isNew ? "Добавление клиента…" : "Сохранение данных клиента…",
                () -> {
                    if (isNew) {
                        return clientRepo.createClient(session, lastName, firstName, middleName, phone, email, regular);
                    }
                    clientRepo.updateClient(session, existing.clientId(), lastName, firstName, middleName, phone, email, regular);
                    return existing.clientId();
                },
                savedId -> {
                    Dialogs.showInfo(
                            this,
                            isNew ? "Клиент добавлен" : "Данные обновлены",
                            isNew ? "Клиент успешно зарегистрирован." : "Карточка клиента обновлена."
                    );
                    refreshClientsAsync(savedId, null);
                    refreshCarsAsync(getSelectedCarId(), null);
                }
        );
    }

    private void deleteSelectedClient() {
        Client selected = getSelectedClient();
        if (selected == null) {
            return;
        }
        if (!Dialogs.confirmDanger(
                this,
                "Удаление клиента",
                "Удалить клиента «" + selected.fullName() + "»? Если за клиентом закреплены автомобили, удаление будет отклонено."
        )) {
            return;
        }

        Dialogs.runAsync(
                this,
                deleteClientButton,
                statusConsumer,
                "Удаление клиента…",
                () -> clientRepo.deleteClient(session, selected.clientId()),
                () -> {
                    Dialogs.showInfo(this, "Клиент удалён", "Запись клиента удалена.");
                    refreshData();
                }
        );
    }

    // -------------------------------------------------------------------------
    // Диалоги автомобилей
    // -------------------------------------------------------------------------

    private void openCarDialog(Car existing) {
        boolean isNew = existing == null;
        Component trigger = isNew ? addCarButton : editCarButton;

        Dialogs.runAsync(
                this,
                trigger,
                statusConsumer,
                "Загрузка списка владельцев…",
                () -> clientRepo.listClients(session, null),
                clients -> {
                    if (clients.isEmpty()) {
                        Dialogs.showInfo(this, "Автомобили", "Сначала добавьте хотя бы одного клиента.");
                        return;
                    }

                    JComboBox<ClientChoice> ownerCombo = new JComboBox<>();
                    int selectedIdx = -1;
                    Integer targetClientId = isNew ? getSelectedClientId() : existing.clientId();
                    for (int i = 0; i < clients.size(); i++) {
                        ClientChoice cc = new ClientChoice(clients.get(i));
                        ownerCombo.addItem(cc);
                        if (targetClientId != null && cc.client().clientId() == targetClientId) {
                            selectedIdx = i;
                        }
                    }
                    if (selectedIdx >= 0) {
                        ownerCombo.setSelectedIndex(selectedIdx);
                    }
                    DesktopStyle.styleInput(ownerCombo);

                    int currentYear = Year.now().getValue();
                    JTextField numberField = Dialogs.createMaxLenField(10, isNew ? "" : existing.carNumber());
                    JTextField markField = Dialogs.createMaxLenField(20, isNew ? "" : existing.carMark());
                    JTextField yearField = Dialogs.createMaxLenField(4, String.valueOf(isNew ? currentYear : existing.manufactureYear()));
                    JTextField ledgerField = Dialogs.createMaxLenField(10, isNew ? "" : String.valueOf(existing.ledgerNo()));
                    JTextArea commentArea = Dialogs.textArea(3, 24, 200, isNew ? "" : existing.carComment());

                    JPanel form = Dialogs.createFormPanel();
                    Dialogs.addFormRow(form, 0, "Владелец *", ownerCombo);
                    Dialogs.addFormRow(form, 1, "Госномер *", numberField, "Обязательное поле, до 10 символов");
                    Dialogs.addFormRow(form, 2, "Марка *", markField, "Обязательное поле, до 20 символов");
                    Dialogs.addFormRow(form, 3, "Год выпуска *", yearField, "От 1900 до " + currentYear);
                    Dialogs.addFormRow(form, 4, "Сервисная книжка № *", ledgerField, "Уникальный положительный номер");
                    Dialogs.addFormRow(form, 5, "Примечание", Dialogs.wrapTextArea(commentArea), "Необязательно, до 200 символов");

                    String title = isNew ? "Новый автомобиль" : "Редактирование автомобиля";
                    boolean ok = Dialogs.showFormDialog(this, title, form, () -> {
                        if (ownerCombo.getSelectedItem() == null) {
                            return "Выберите владельца автомобиля.";
                        }
                        try {
                            ErrorTranslator.requireNonBlankMaxLength(numberField.getText(), 10, "Госномер");
                            ErrorTranslator.requireNonBlankMaxLength(markField.getText(), 20, "Марка");
                            parseManufactureYear(yearField.getText());
                            parsePositiveInt(ledgerField.getText(), "Сервисная книжка №");
                            ErrorTranslator.trimToNullMaxLength(commentArea.getText(), 200, "Примечание");
                            return null;
                        } catch (ValidationException ex) {
                            return ex.getMessage();
                        }
                    });
                    if (!ok) {
                        return;
                    }

                    ClientChoice owner = (ClientChoice) ownerCombo.getSelectedItem();
                    String number = numberField.getText();
                    String mark = markField.getText();
                    int year = parseManufactureYear(yearField.getText());
                    int ledgerNo = parsePositiveInt(ledgerField.getText(), "Сервисная книжка №");
                    String comment = commentArea.getText();

                    Dialogs.runAsync(
                            this,
                            trigger,
                            statusConsumer,
                            isNew ? "Регистрация автомобиля…" : "Сохранение данных автомобиля…",
                            () -> {
                                if (isNew) {
                                    return clientRepo.createCar(
                                            session,
                                            owner.client().clientId(),
                                            number,
                                            mark,
                                            year,
                                            comment,
                                            ledgerNo
                                    );
                                }
                                clientRepo.updateCar(
                                        session,
                                        existing.carId(),
                                        owner.client().clientId(),
                                        number,
                                        mark,
                                        year,
                                        comment,
                                        ledgerNo
                                );
                                return existing.carId();
                            },
                            savedCarId -> {
                                Dialogs.showInfo(
                                        this,
                                        isNew ? "Автомобиль добавлен" : "Данные обновлены",
                                        isNew ? "Автомобиль успешно зарегистрирован." : "Карточка автомобиля обновлена."
                                );
                                refreshCarsAsync(savedCarId, null);
                            }
                    );
                }
        );
    }

    private void deleteSelectedCar() {
        CarWithClient selected = getSelectedCar();
        if (selected == null) {
            return;
        }
        Car car = selected.car();
        if (!Dialogs.confirmDanger(
                this,
                "Удаление автомобиля",
                "Удалить автомобиль " + car.carMark() + " (" + car.carNumber() + ")?"
        )) {
            return;
        }

        Dialogs.runAsync(
                this,
                deleteCarButton,
                statusConsumer,
                "Удаление автомобиля…",
                () -> clientRepo.deleteCar(session, car.carId()),
                () -> {
                    Dialogs.showInfo(this, "Автомобиль удалён", "Запись об автомобиле удалена.");
                    refreshCarsAsync(null, null);
                }
        );
    }

    // -------------------------------------------------------------------------
    // Вспомогательные методы
    // -------------------------------------------------------------------------

    private Client getSelectedClient() {
        int row = clientsTable.getSelectedRow();
        if (row < 0 || row >= loadedClients.size()) {
            return null;
        }
        return loadedClients.get(row);
    }

    private Integer getSelectedClientId() {
        Client client = getSelectedClient();
        return client != null ? client.clientId() : null;
    }

    private CarWithClient getSelectedCar() {
        int row = carsTable.getSelectedRow();
        if (row < 0 || row >= loadedCars.size()) {
            return null;
        }
        return loadedCars.get(row);
    }

    private Integer getSelectedCarId() {
        CarWithClient car = getSelectedCar();
        return car != null ? car.car().carId() : null;
    }

    private static int parseManufactureYear(String raw) {
        String clean = ErrorTranslator.requireNonBlank(raw, "Год выпуска");
        int currentYear = Year.now().getValue();
        try {
            int year = Integer.parseInt(clean);
            if (year < 1900 || year > currentYear) {
                throw new ValidationException(
                        "Укажите корректный год выпуска автомобиля (от 1900 до " + currentYear + ").");
            }
            return year;
        } catch (NumberFormatException ex) {
            throw new ValidationException(
                    "Поле «Год выпуска» должно содержать целое число от 1900 до " + currentYear + ".");
        }
    }

    private static int parsePositiveInt(String raw, String label) {
        String clean = ErrorTranslator.requireNonBlank(raw, label);
        try {
            int value = Integer.parseInt(clean);
            if (value <= 0) {
                throw new ValidationException("Поле «" + label + "» должно быть положительным целым числом.");
            }
            return value;
        } catch (NumberFormatException ex) {
            throw new ValidationException("Поле «" + label + "» должно содержать целое положительное число.");
        }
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

    private record ClientsAndCarsData(
            List<Client> clients,
            List<CarWithClient> cars
    ) {
    }

    private record ClientChoice(Client client) {
        @Override
        public String toString() {
            String phone = (client.phone() == null || client.phone().isBlank()) ? "" : " (" + client.phone() + ")";
            return client.fullName() + phone;
        }
    }

    private static final class RegularClientCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            boolean regular = Boolean.TRUE.equals(value);
            setText(regular ? "Постоянный клиент" : "Обычный клиент");
            setFont(DesktopStyle.boldFont(12));
            setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 8));
            setHorizontalAlignment(SwingConstants.LEFT);
            if (!isSelected) {
                setBackground(regular ? DesktopStyle.ACCENT_PRIMARY_LIGHT : (row % 2 == 0 ? DesktopStyle.BG_CARD : new java.awt.Color(0xFAFBFD)));
                setForeground(regular ? DesktopStyle.ACCENT_PRIMARY : DesktopStyle.TEXT_MUTED);
            }
            return this;
        }
    }
}
