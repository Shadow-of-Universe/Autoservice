package com.autoservice.ui;

import com.autoservice.db.AdminRepository;
import com.autoservice.db.BackupAndSystemService;
import com.autoservice.db.ErrorTranslator;
import com.autoservice.db.ErrorTranslator.ValidationException;
import com.autoservice.model.DomainModels.ActiveSessionInfo;
import com.autoservice.model.DomainModels.BackupFileInfo;
import com.autoservice.model.DomainModels.DdlAuditEntry;
import com.autoservice.model.DomainModels.DmlAuditEntry;
import com.autoservice.model.DomainModels.DockerContainerInfo;
import com.autoservice.model.DomainModels.PaymentAuditEntry;
import com.autoservice.model.DomainModels.ReplicationStatusInfo;
import com.autoservice.model.DomainModels.ScheduleInfo;
import com.autoservice.model.DomainModels.SecurityUser;
import com.autoservice.model.DomainModels.SystemStatusInfo;
import com.autoservice.model.DomainModels.TableSizeInfo;
import com.autoservice.model.UserProfile;
import com.autoservice.model.UserSession;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Раздел «Администрирование» (только для администратора):
 * пользователи, журналы изменений и оплат, резервные копии, расписание и состояние системы.
 */
public class AdminPanel extends JPanel {

    private static final Pattern TIME_HH_MM_PATTERN = Pattern.compile("^([01][0-9]|2[0-3]):[0-5][0-9]$");
    private static final Map<String, String> SECTION_TITLES = createSectionTitles();

    private final UserSession session;
    private final AdminRepository adminRepo;
    private final BackupAndSystemService backupService;
    private final Consumer<String> statusConsumer;

    private JTabbedPane mainTabs;
    private JButton refreshButton;
    private boolean initialized;

    // 1. Пользователи и роли
    private UsersTableModel usersModel;
    private JTable usersTable;
    private JButton addUserButton;
    private JButton editUserButton;
    private JButton deleteUserButton;

    // 2. Журнал изменений (3 подраздела)
    private JTabbedPane auditSubTabs;
    private JComboBox<SectionOption> dmlSectionCombo;
    private JComboBox<String> dmlActionCombo;
    private DmlAuditTableModel dmlModel;
    private JTable dmlTable;
    private JButton dmlDetailsButton;

    private DdlAuditTableModel ddlModel;
    private JTable ddlTable;
    private JButton ddlDetailsButton;

    private PaymentAuditTableModel paymentAuditModel;
    private JTable paymentAuditTable;
    private JButton addPaymentAuditButton;
    private JButton editPaymentAuditButton;
    private JButton deletePaymentAuditButton;

    // 3. Резервные копии
    private BackupsTableModel backupsModel;
    private JTable backupsTable;
    private JButton createBackupButton;
    private JButton verifyBackupButton;
    private JButton deleteBackupButton;

    // 4. Расписание копирования
    private JLabel schedTaskNameValue;
    private JLabel schedStateValue;
    private JLabel schedDaysValue;
    private JLabel schedTimeValue;
    private JLabel schedNextRunValue;
    private JLabel schedLastRunValue;
    private JLabel schedLastResultValue;
    private JLabel schedMessageValue;
    private JComboBox<DayOption> schedDayCombo;
    private JTextField schedTimeField;
    private JButton saveScheduleButton;
    private JButton runScheduleNowButton;

    // 5. Состояние системы
    private JLabel dbSizeValueLabel;
    private JLabel dbNameSubLabel;
    private JLabel sessionsCountValueLabel;
    private JLabel auditCountValueLabel;
    private JLabel auditBreakdownSubLabel;
    private SectionSizesTableModel sectionSizesModel;
    private ActiveSessionsTableModel activeSessionsModel;
    private JLabel replicationStatusBanner;
    private JLabel replicationDetailsLabel;
    private ContainersTableModel containersModel;

    public AdminPanel(
            UserSession session,
            AdminRepository adminRepo,
            BackupAndSystemService backupService,
            Consumer<String> statusConsumer
    ) {
        this.session = Objects.requireNonNull(session, "session");
        this.adminRepo = Objects.requireNonNull(adminRepo, "adminRepo");
        this.backupService = Objects.requireNonNull(backupService, "backupService");
        this.statusConsumer = statusConsumer != null ? statusConsumer : msg -> {};

        setLayout(new BorderLayout(0, 14));
        setBackground(DesktopStyle.BG_APP);
        setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));

        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setOpaque(false);

        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        JLabel titleLabel = DesktopStyle.titleLabel("Администрирование");
        titleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel subtitleLabel = DesktopStyle.subtitleLabel(
                "Управление учётными записями, журналом изменений, резервными копиями, расписанием и состоянием системы."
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

        if (!session.isAdmin()) {
            JPanel deniedCard = DesktopStyle.createCard(new BorderLayout(), 24);
            JLabel deniedLabel = DesktopStyle.sectionLabel("Доступ к разделу «Администрирование» разрешён только администратору.");
            deniedLabel.setHorizontalAlignment(SwingConstants.CENTER);
            deniedCard.add(deniedLabel, BorderLayout.CENTER);
            add(deniedCard, BorderLayout.CENTER);
            refreshButton.setEnabled(false);
            initialized = true;
            return;
        }

        mainTabs = new JTabbedPane(JTabbedPane.TOP, JTabbedPane.SCROLL_TAB_LAYOUT);
        mainTabs.setFont(DesktopStyle.boldFont(13));
        mainTabs.addTab("Пользователи и роли", buildUsersTab());
        mainTabs.addTab("Журнал изменений", buildAuditTab());
        mainTabs.addTab("Резервные копии", buildBackupsTab());
        mainTabs.addTab("Расписание копирования", buildScheduleTab());
        mainTabs.addTab("Состояние системы", buildSystemStatusTab());

        mainTabs.addChangeListener(e -> {
            if (initialized) {
                refreshActiveTab();
            }
        });

        add(mainTabs, BorderLayout.CENTER);
        updateButtonStates();
        initialized = true;
    }

    /**
     * Загружает данные активной вкладки администрирования асинхронно.
     */
    public void refreshData() {
        if (!session.isAdmin() || mainTabs == null) {
            return;
        }
        refreshActiveTab();
    }

    private void refreshActiveTab() {
        int idx = mainTabs.getSelectedIndex();
        switch (idx) {
            case 0 -> loadUsers();
            case 1 -> refreshActiveAuditTab();
            case 2 -> loadBackups();
            case 3 -> loadSchedule();
            case 4 -> loadSystemStatus();
            default -> loadUsers();
        }
    }

    private void refreshActiveAuditTab() {
        if (auditSubTabs == null) {
            return;
        }
        switch (auditSubTabs.getSelectedIndex()) {
            case 0 -> loadDmlAudit();
            case 1 -> loadDdlAudit();
            case 2 -> loadPaymentAudit();
            default -> loadDmlAudit();
        }
    }

    // -------------------------------------------------------------------------
    // Вкладка 1: Пользователи и роли
    // -------------------------------------------------------------------------

    private JPanel buildUsersTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);

        JPanel toolbar = new JPanel(new BorderLayout(10, 0));
        toolbar.setOpaque(false);

        JLabel info = DesktopStyle.subtitleLabel("Учётные записи сотрудников и профили доступа к системе.");
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);

        addUserButton = DesktopStyle.primaryButton("+ Новый пользователь");
        editUserButton = DesktopStyle.secondaryButton("Изменить");
        deleteUserButton = DesktopStyle.dangerButton("Удалить");

        addUserButton.addActionListener(e -> openCreateUserDialog());
        editUserButton.addActionListener(e -> {
            SecurityUser user = getSelectedUser();
            if (user != null) {
                openEditUserDialog(user);
            }
        });
        deleteUserButton.addActionListener(e -> deleteSelectedUser());

        actions.add(addUserButton);
        actions.add(editUserButton);
        actions.add(deleteUserButton);

        toolbar.add(info, BorderLayout.WEST);
        toolbar.add(actions, BorderLayout.EAST);
        root.add(toolbar, BorderLayout.NORTH);

        usersModel = new UsersTableModel();
        usersTable = new JTable(usersModel);
        DesktopStyle.styleTable(usersTable);
        usersTable.getColumnModel().getColumn(0).setMaxWidth(65);
        usersTable.getSelectionModel().addListSelectionListener(e -> updateButtonStates());
        usersTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    SecurityUser user = getSelectedUser();
                    if (user != null) {
                        openEditUserDialog(user);
                    }
                }
            }
        });

        root.add(DesktopStyle.wrapScroll(usersTable), BorderLayout.CENTER);
        return root;
    }

    private void loadUsers() {
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Загрузка списка пользователей…",
                () -> adminRepo.listUsers(session),
                items -> {
                    usersModel.setRows(items);
                    updateButtonStates();
                    statusConsumer.accept("Пользователей в системе: " + items.size());
                }
        );
    }

    private void openCreateUserDialog() {
        JTextField usernameField = Dialogs.createMaxLenField(32, "");
        JTextField fullNameField = Dialogs.createMaxLenField(100, "");
        JComboBox<UserProfile> profileCombo = new JComboBox<>(UserProfile.values());
        profileCombo.setFont(DesktopStyle.regularFont(14));
        profileCombo.setSelectedItem(UserProfile.OPERATOR);

        JPasswordField passwordField = new JPasswordField(24);
        JPasswordField confirmField = new JPasswordField(24);
        DesktopStyle.styleInput(passwordField);
        DesktopStyle.styleInput(confirmField);

        JPanel form = Dialogs.createFormPanel();
        Dialogs.addFormRow(form, 0, "Логин *", usernameField,
                "3–32 символа: строчные латинские буквы, цифры, знак _ (начинается с буквы)");
        Dialogs.addFormRow(form, 1, "ФИО сотрудника", fullNameField);
        Dialogs.addFormRow(form, 2, "Профиль доступа *", profileCombo);
        Dialogs.addFormRow(form, 3, "Пароль *", passwordField);
        Dialogs.addFormRow(form, 4, "Подтверждение пароля *", confirmField);

        JLabel policyBox = createPolicyHintLabel("Требования к паролю:<br>" + Dialogs.PASSWORD_POLICY_HINT);
        JPanel wrapper = new JPanel(new BorderLayout(0, 10));
        wrapper.setOpaque(false);
        wrapper.add(policyBox, BorderLayout.NORTH);
        wrapper.add(form, BorderLayout.CENTER);

        boolean confirmed = Dialogs.showFormDialog(
                this,
                "Новый пользователь",
                "Создать",
                wrapper,
                () -> {
                    char[] p1 = passwordField.getPassword();
                    char[] p2 = confirmField.getPassword();
                    String pwd = new String(p1);
                    boolean match = Arrays.equals(p1, p2);
                    Arrays.fill(p1, '\0');
                    Arrays.fill(p2, '\0');
                    try {
                        ErrorTranslator.validateUsername(usernameField.getText());
                        ErrorTranslator.trimToNullMaxLength(fullNameField.getText(), 100, "ФИО");
                        if (!match) {
                            throw new ValidationException("Пароль и его подтверждение не совпадают.");
                        }
                        ErrorTranslator.validatePasswordPolicy(pwd);
                        return null;
                    } catch (ValidationException ex) {
                        return ex.getMessage();
                    }
                }
        );

        char[] pChars = passwordField.getPassword();
        String password = new String(pChars);
        Arrays.fill(pChars, '\0');
        passwordField.setText("");
        confirmField.setText("");

        if (!confirmed) {
            return;
        }

        String username = usernameField.getText().trim();
        String fullName = ErrorTranslator.trimToNull(fullNameField.getText());
        UserProfile profile = (UserProfile) profileCombo.getSelectedItem();

        Dialogs.runAsync(
                this,
                addUserButton,
                statusConsumer,
                "Создание учётной записи…",
                () -> adminRepo.createUser(session, username, password, profile, fullName),
                id -> loadUsers()
        );
    }

    private void openEditUserDialog(SecurityUser user) {
        JLabel loginValue = DesktopStyle.label(user.username(), 14, Font.BOLD, DesktopStyle.TEXT_PRIMARY);
        JTextField fullNameField = Dialogs.createMaxLenField(100, user.fullName() == null ? "" : user.fullName());

        JComboBox<UserProfile> profileCombo = new JComboBox<>(UserProfile.values());
        profileCombo.setFont(DesktopStyle.regularFont(14));
        profileCombo.setSelectedItem(user.profile());
        profileCombo.setEnabled(!user.isProtected());

        JCheckBox activeCheck = new JCheckBox("Учётная запись активна", user.active());
        activeCheck.setOpaque(false);
        activeCheck.setFont(DesktopStyle.regularFont(13));
        activeCheck.setEnabled(!user.isProtected());

        JPasswordField newPasswordField = new JPasswordField(24);
        JPasswordField confirmField = new JPasswordField(24);
        DesktopStyle.styleInput(newPasswordField);
        DesktopStyle.styleInput(confirmField);

        JPanel form = Dialogs.createFormPanel();
        Dialogs.addFormRow(form, 0, "Логин", loginValue,
                user.isProtected() ? "Системная защищённая учётная запись" : null);
        Dialogs.addFormRow(form, 1, "ФИО сотрудника", fullNameField);
        Dialogs.addFormRow(form, 2, "Профиль доступа", profileCombo,
                user.isProtected() ? "Профиль защищённой учётной записи не изменяется" : null);
        Dialogs.addFormRow(form, 3, "Состояние", activeCheck);
        Dialogs.addFormRow(form, 4, "Новый пароль", newPasswordField, "Оставьте пустым, чтобы не менять пароль");
        Dialogs.addFormRow(form, 5, "Подтверждение пароля", confirmField);

        JLabel policyBox = createPolicyHintLabel(
                "Если задаётся новый пароль:<br>" + Dialogs.PASSWORD_POLICY_HINT
        );
        JPanel wrapper = new JPanel(new BorderLayout(0, 10));
        wrapper.setOpaque(false);
        wrapper.add(policyBox, BorderLayout.NORTH);
        wrapper.add(form, BorderLayout.CENTER);

        boolean confirmed = Dialogs.showFormDialog(
                this,
                "Изменение пользователя",
                wrapper,
                () -> {
                    char[] p1 = newPasswordField.getPassword();
                    char[] p2 = confirmField.getPassword();
                    String pwd = new String(p1);
                    boolean anyPasswordEntered = p1.length > 0 || p2.length > 0;
                    boolean match = Arrays.equals(p1, p2);
                    Arrays.fill(p1, '\0');
                    Arrays.fill(p2, '\0');
                    try {
                        ErrorTranslator.trimToNullMaxLength(fullNameField.getText(), 100, "ФИО");
                        if (anyPasswordEntered) {
                            if (!match) {
                                throw new ValidationException("Новый пароль и подтверждение не совпадают.");
                            }
                            ErrorTranslator.validatePasswordPolicy(pwd);
                        }
                        return null;
                    } catch (ValidationException ex) {
                        return ex.getMessage();
                    }
                }
        );

        char[] pChars = newPasswordField.getPassword();
        String newPwd = new String(pChars);
        Arrays.fill(pChars, '\0');
        newPasswordField.setText("");
        confirmField.setText("");

        if (!confirmed) {
            return;
        }

        UserProfile profile = (UserProfile) profileCombo.getSelectedItem();
        String fullName = ErrorTranslator.trimToNull(fullNameField.getText());
        boolean active = activeCheck.isSelected();
        String passwordOrNull = newPwd.isBlank() ? null : newPwd;

        Dialogs.runAsync(
                this,
                editUserButton,
                statusConsumer,
                "Сохранение данных пользователя…",
                () -> adminRepo.updateUser(session, user.userId(), profile, fullName, active, passwordOrNull),
                this::loadUsers
        );
    }

    private void deleteSelectedUser() {
        SecurityUser user = getSelectedUser();
        if (user == null) {
            return;
        }
        if (user.isProtected() || user.username().equals(session.username())) {
            Dialogs.showWarning(
                    this,
                    "Удаление невозможно",
                    "Нельзя удалить защищённую или текущую учётную запись."
            );
            return;
        }
        if (!Dialogs.confirmDanger(
                this,
                "Удаление пользователя",
                "Удалить учётную запись «" + user.username() + "»?"
        )) {
            return;
        }
        Dialogs.runAsync(
                this,
                deleteUserButton,
                statusConsumer,
                "Удаление пользователя…",
                () -> adminRepo.deleteUser(session, user.userId()),
                this::loadUsers
        );
    }

    // -------------------------------------------------------------------------
    // Вкладка 2: Журнал изменений (3 подраздела)
    // -------------------------------------------------------------------------

    private JPanel buildAuditTab() {
        JPanel root = new JPanel(new BorderLayout());
        root.setOpaque(false);

        auditSubTabs = new JTabbedPane(JTabbedPane.TOP, JTabbedPane.SCROLL_TAB_LAYOUT);
        auditSubTabs.setFont(DesktopStyle.boldFont(13));
        auditSubTabs.addTab("Изменения данных", buildDmlAuditSubTab());
        auditSubTabs.addTab("Изменения структуры", buildDdlAuditSubTab());
        auditSubTabs.addTab("Операции оплаты", buildPaymentAuditSubTab());
        auditSubTabs.addChangeListener(e -> {
            if (initialized && mainTabs.getSelectedIndex() == 1) {
                refreshActiveAuditTab();
            }
        });

        root.add(auditSubTabs, BorderLayout.CENTER);
        return root;
    }

    private JPanel buildDmlAuditSubTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);

        JPanel toolbar = new JPanel(new BorderLayout(10, 8));
        toolbar.setOpaque(false);

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filters.setOpaque(false);

        dmlSectionCombo = new JComboBox<>();
        dmlSectionCombo.setFont(DesktopStyle.regularFont(13));
        dmlSectionCombo.addItem(new SectionOption("Все разделы", null));
        for (Map.Entry<String, String> e : SECTION_TITLES.entrySet()) {
            dmlSectionCombo.addItem(new SectionOption(e.getValue(), e.getKey()));
        }

        dmlActionCombo = new JComboBox<>(new String[]{"Все действия", "Добавление", "Изменение", "Удаление"});
        dmlActionCombo.setFont(DesktopStyle.regularFont(13));

        JButton applyBtn = DesktopStyle.secondaryButton("Применить");
        applyBtn.addActionListener(e -> loadDmlAudit());

        filters.add(DesktopStyle.label("Раздел:", 13, Font.BOLD, DesktopStyle.TEXT_PRIMARY));
        filters.add(dmlSectionCombo);
        filters.add(DesktopStyle.label("Действие:", 13, Font.BOLD, DesktopStyle.TEXT_PRIMARY));
        filters.add(dmlActionCombo);
        filters.add(applyBtn);

        dmlDetailsButton = DesktopStyle.secondaryButton("Подробнее");
        dmlDetailsButton.addActionListener(e -> showSelectedDmlDetails());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(dmlDetailsButton);

        toolbar.add(filters, BorderLayout.WEST);
        toolbar.add(actions, BorderLayout.EAST);
        root.add(toolbar, BorderLayout.NORTH);

        dmlModel = new DmlAuditTableModel();
        dmlTable = new JTable(dmlModel);
        DesktopStyle.styleTable(dmlTable);
        dmlTable.getColumnModel().getColumn(0).setMaxWidth(85);
        dmlTable.getSelectionModel().addListSelectionListener(e -> updateButtonStates());
        dmlTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    showSelectedDmlDetails();
                }
            }
        });

        root.add(DesktopStyle.wrapScroll(dmlTable), BorderLayout.CENTER);
        return root;
    }

    private JPanel buildDdlAuditSubTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);

        JPanel toolbar = new JPanel(new BorderLayout(10, 0));
        toolbar.setOpaque(false);
        toolbar.add(DesktopStyle.subtitleLabel("История изменений структуры базы данных."), BorderLayout.WEST);

        ddlDetailsButton = DesktopStyle.secondaryButton("Подробнее");
        ddlDetailsButton.addActionListener(e -> showSelectedDdlDetails());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(ddlDetailsButton);
        toolbar.add(actions, BorderLayout.EAST);

        root.add(toolbar, BorderLayout.NORTH);

        ddlModel = new DdlAuditTableModel();
        ddlTable = new JTable(ddlModel);
        DesktopStyle.styleTable(ddlTable);
        ddlTable.getColumnModel().getColumn(0).setMaxWidth(85);
        ddlTable.getSelectionModel().addListSelectionListener(e -> updateButtonStates());
        ddlTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    showSelectedDdlDetails();
                }
            }
        });

        root.add(DesktopStyle.wrapScroll(ddlTable), BorderLayout.CENTER);
        return root;
    }

    private JPanel buildPaymentAuditSubTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);

        JPanel toolbar = new JPanel(new BorderLayout(10, 0));
        toolbar.setOpaque(false);
        toolbar.add(DesktopStyle.subtitleLabel("Журнал изменений статуса оплаты по заказам."), BorderLayout.WEST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        addPaymentAuditButton = DesktopStyle.primaryButton("+ Добавить запись");
        editPaymentAuditButton = DesktopStyle.secondaryButton("Изменить");
        deletePaymentAuditButton = DesktopStyle.dangerButton("Удалить");

        addPaymentAuditButton.addActionListener(e -> openPaymentAuditDialog(null));
        editPaymentAuditButton.addActionListener(e -> {
            PaymentAuditEntry entry = getSelectedPaymentAudit();
            if (entry != null) {
                openPaymentAuditDialog(entry);
            }
        });
        deletePaymentAuditButton.addActionListener(e -> deleteSelectedPaymentAudit());

        actions.add(addPaymentAuditButton);
        actions.add(editPaymentAuditButton);
        actions.add(deletePaymentAuditButton);

        toolbar.add(actions, BorderLayout.EAST);
        root.add(toolbar, BorderLayout.NORTH);

        paymentAuditModel = new PaymentAuditTableModel();
        paymentAuditTable = new JTable(paymentAuditModel);
        DesktopStyle.styleTable(paymentAuditTable);
        paymentAuditTable.getColumnModel().getColumn(0).setMaxWidth(85);
        paymentAuditTable.getColumnModel().getColumn(1).setMaxWidth(95);
        paymentAuditTable.getSelectionModel().addListSelectionListener(e -> updateButtonStates());
        paymentAuditTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    PaymentAuditEntry entry = getSelectedPaymentAudit();
                    if (entry != null) {
                        openPaymentAuditDialog(entry);
                    }
                }
            }
        });

        root.add(DesktopStyle.wrapScroll(paymentAuditTable), BorderLayout.CENTER);
        return root;
    }

    private void loadDmlAudit() {
        SectionOption sectionOpt = (SectionOption) dmlSectionCombo.getSelectedItem();
        String sectionKey = sectionOpt == null ? null : sectionOpt.key();
        String actionFilter = (String) dmlActionCombo.getSelectedItem();

        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Загрузка журнала изменений данных…",
                () -> adminRepo.listDmlAudit(session, sectionKey, null, 300),
                items -> {
                    List<DmlAuditEntry> filtered;
                    if (actionFilter == null || "Все действия".equals(actionFilter)) {
                        filtered = items;
                    } else {
                        filtered = items.stream()
                                .filter(it -> actionFilter.equals(translateDmlOperation(it.operation())))
                                .toList();
                    }
                    dmlModel.setRows(filtered);
                    updateButtonStates();
                    statusConsumer.accept("Записей изменений данных: " + filtered.size());
                }
        );
    }

    private void loadDdlAudit() {
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Загрузка журнала изменений структуры…",
                () -> adminRepo.listDdlAudit(session, 200),
                items -> {
                    ddlModel.setRows(items);
                    updateButtonStates();
                    statusConsumer.accept("Записей изменений структуры: " + items.size());
                }
        );
    }

    private void loadPaymentAudit() {
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Загрузка журнала операций оплаты…",
                () -> adminRepo.listPaymentAudit(session, 200),
                items -> {
                    paymentAuditModel.setRows(items);
                    updateButtonStates();
                    statusConsumer.accept("Записей об оплатах: " + items.size());
                }
        );
    }

    private void showSelectedDmlDetails() {
        int row = dmlTable == null ? -1 : dmlTable.getSelectedRow();
        if (row < 0) {
            return;
        }
        DmlAuditEntry entry = dmlModel.getAt(row);
        String text = "Событие №" + entry.eventId() + "\n"
                + "Дата и время: " + DesktopStyle.formatDateTime(entry.happenedAt()) + "\n"
                + "Пользователь: " + safeText(entry.actorRole()) + "\n"
                + "Приложение: " + safeText(entry.applicationName()) + "\n"
                + "Раздел: " + sectionTitle(entry.tableName()) + "\n"
                + "Действие: " + translateDmlOperation(entry.operation()) + "\n\n"
                + "Данные до изменения:\n" + (entry.oldRowJson() == null ? "—" : entry.oldRowJson()) + "\n\n"
                + "Данные после изменения:\n" + (entry.newRowJson() == null ? "—" : entry.newRowJson());
        Dialogs.showText(this, "Подробности изменения данных", text);
    }

    private void showSelectedDdlDetails() {
        int row = ddlTable == null ? -1 : ddlTable.getSelectedRow();
        if (row < 0) {
            return;
        }
        DdlAuditEntry entry = ddlModel.getAt(row);
        String text = "Событие №" + entry.eventId() + "\n"
                + "Дата и время: " + DesktopStyle.formatDateTime(entry.happenedAt()) + "\n"
                + "Пользователь: " + safeText(entry.actorRole()) + "\n"
                + "Вид события: " + translateDdlKind(entry.eventKind()) + "\n"
                + "Тип объекта: " + safeText(entry.objectType()) + "\n"
                + "Объект: " + safeText(entry.objectIdentity()) + "\n\n"
                + "Текст команды:\n" + safeText(entry.queryText());
        Dialogs.showText(this, "Подробности изменения структуры", text);
    }

    private void openPaymentAuditDialog(PaymentAuditEntry existing) {
        boolean editing = existing != null;

        JTextField orderIdField = new JTextField(20);
        DesktopStyle.styleInput(orderIdField);
        if (editing) {
            orderIdField.setText(String.valueOf(existing.orderId()));
        }

        JComboBox<PaymentStateOption> oldStateCombo = createThreeStateCombo();
        JComboBox<PaymentStateOption> newStateCombo = createThreeStateCombo();
        if (editing) {
            selectThreeState(oldStateCombo, existing.oldState());
            selectThreeState(newStateCombo, existing.newState());
        } else {
            selectThreeState(oldStateCombo, Boolean.FALSE);
            selectThreeState(newStateCombo, Boolean.TRUE);
        }

        JPanel form = Dialogs.createFormPanel();
        Dialogs.addFormRow(form, 0, "Номер заказа *", orderIdField);
        Dialogs.addFormRow(form, 1, "Прежний статус", oldStateCombo);
        Dialogs.addFormRow(form, 2, "Новый статус", newStateCombo);

        if (editing) {
            JTextField changedByField = new JTextField(safeText(existing.changedBy()));
            changedByField.setEditable(false);
            DesktopStyle.styleInput(changedByField);
            changedByField.setBackground(DesktopStyle.BG_HEADER_SOFT);

            JTextField changedAtField = new JTextField(DesktopStyle.formatDateTime(existing.changedAt()));
            changedAtField.setEditable(false);
            DesktopStyle.styleInput(changedAtField);
            changedAtField.setBackground(DesktopStyle.BG_HEADER_SOFT);

            Dialogs.addFormRow(form, 3, "Кем изменено", changedByField, "Заполняется системой (только чтение)");
            Dialogs.addFormRow(form, 4, "Дата и время", changedAtField, "Заполняется системой (только чтение)");
        }

        boolean confirmed = Dialogs.showFormDialog(
                this,
                editing ? "Изменение записи об оплате" : "Новая запись об оплате",
                form,
                () -> {
                    try {
                        parsePositiveInt(orderIdField.getText(), "Номер заказа");
                        return null;
                    } catch (ValidationException ex) {
                        return ex.getMessage();
                    }
                }
        );

        if (!confirmed) {
            return;
        }

        int orderId = parsePositiveInt(orderIdField.getText(), "Номер заказа");
        Boolean oldState = ((PaymentStateOption) oldStateCombo.getSelectedItem()).state();
        Boolean newState = ((PaymentStateOption) newStateCombo.getSelectedItem()).state();

        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                editing ? "Сохранение записи об оплате…" : "Добавление записи об оплате…",
                () -> {
                    if (editing) {
                        adminRepo.updatePaymentAudit(session, existing.auditId(), orderId, oldState, newState);
                    } else {
                        adminRepo.createPaymentAudit(session, orderId, oldState, newState);
                    }
                },
                this::loadPaymentAudit
        );
    }

    private void deleteSelectedPaymentAudit() {
        PaymentAuditEntry entry = getSelectedPaymentAudit();
        if (entry == null) {
            return;
        }
        if (!Dialogs.confirmDanger(
                this,
                "Удаление записи",
                "Удалить запись об операции оплаты №" + entry.auditId() + " (заказ №" + entry.orderId() + ")?"
        )) {
            return;
        }
        Dialogs.runAsync(
                this,
                deletePaymentAuditButton,
                statusConsumer,
                "Удаление записи об оплате…",
                () -> adminRepo.deletePaymentAudit(session, entry.auditId()),
                this::loadPaymentAudit
        );
    }

    // -------------------------------------------------------------------------
    // Вкладка 3: Резервные копии
    // -------------------------------------------------------------------------

    private JPanel buildBackupsTab() {
        JPanel root = DesktopStyle.createCard(new BorderLayout(0, 12), 14);

        JPanel toolbar = new JPanel(new BorderLayout(10, 0));
        toolbar.setOpaque(false);
        toolbar.add(
                DesktopStyle.subtitleLabel("Создание, проверка восстановления и удаление файлов резервных копий."),
                BorderLayout.WEST
        );

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        createBackupButton = DesktopStyle.primaryButton("Создать копию");
        verifyBackupButton = DesktopStyle.secondaryButton("Проверить восстановление");
        deleteBackupButton = DesktopStyle.dangerButton("Удалить копию");

        createBackupButton.addActionListener(e -> createBackup());
        verifyBackupButton.addActionListener(e -> verifySelectedBackup());
        deleteBackupButton.addActionListener(e -> deleteSelectedBackup());

        actions.add(createBackupButton);
        actions.add(verifyBackupButton);
        actions.add(deleteBackupButton);
        toolbar.add(actions, BorderLayout.EAST);
        root.add(toolbar, BorderLayout.NORTH);

        backupsModel = new BackupsTableModel();
        backupsTable = new JTable(backupsModel);
        DesktopStyle.styleTable(backupsTable);
        backupsTable.getColumnModel().getColumn(1).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        backupsTable.getSelectionModel().addListSelectionListener(e -> updateButtonStates());

        root.add(DesktopStyle.wrapScroll(backupsTable), BorderLayout.CENTER);
        return root;
    }

    private void loadBackups() {
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Загрузка списка резервных копий…",
                backupService::listBackups,
                items -> {
                    backupsModel.setRows(items);
                    updateButtonStates();
                    statusConsumer.accept("Резервных копий: " + items.size());
                }
        );
    }

    private void createBackup() {
        Dialogs.runAsync(
                this,
                createBackupButton,
                statusConsumer,
                "Создание резервной копии базы данных…",
                backupService::createBackup,
                created -> {
                    loadBackups();
                    Dialogs.showInfo(
                            this,
                            "Резервная копия создана",
                            "Создана резервная копия:\n" + created.fileName()
                                    + "\nРазмер: " + formatFileSize(created.sizeBytes())
                    );
                }
        );
    }

    private void verifySelectedBackup() {
        BackupFileInfo selected = getSelectedBackup();
        if (selected == null) {
            return;
        }
        if (!Dialogs.confirm(
                this,
                "Проверка восстановления",
                "Проверить целостность копии «" + selected.fileName()
                        + "» путём развёртывания во временную базу с последующим удалением?"
        )) {
            return;
        }
        Dialogs.runAsync(
                this,
                verifyBackupButton,
                statusConsumer,
                "Выполняется проверка восстановления…",
                () -> backupService.verifyRestoreBackup(selected.fileName()),
                resultMsg -> Dialogs.showInfo(this, "Проверка восстановления", resultMsg)
        );
    }

    private void deleteSelectedBackup() {
        BackupFileInfo selected = getSelectedBackup();
        if (selected == null) {
            return;
        }
        if (!Dialogs.confirmDanger(
                this,
                "Удаление резервной копии",
                "Удалить файл резервной копии «" + selected.fileName() + "»?"
        )) {
            return;
        }
        Dialogs.runAsync(
                this,
                deleteBackupButton,
                statusConsumer,
                "Удаление резервной копии…",
                () -> backupService.deleteBackup(selected.fileName()),
                this::loadBackups
        );
    }

    // -------------------------------------------------------------------------
    // Вкладка 4: Расписание копирования
    // -------------------------------------------------------------------------

    private JPanel buildScheduleTab() {
        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setOpaque(false);

        JPanel statusCard = DesktopStyle.createCard(new BorderLayout(0, 12), 18);
        statusCard.add(DesktopStyle.sectionLabel("Текущее расписание автоматического копирования"), BorderLayout.NORTH);

        JPanel infoForm = Dialogs.createFormPanel();
        schedTaskNameValue = DesktopStyle.label("—", 14, Font.BOLD, DesktopStyle.TEXT_PRIMARY);
        schedStateValue = DesktopStyle.label("—", 14, Font.BOLD, DesktopStyle.TEXT_PRIMARY);
        schedDaysValue = DesktopStyle.label("—", 14, Font.PLAIN, DesktopStyle.TEXT_PRIMARY);
        schedTimeValue = DesktopStyle.label("—", 14, Font.PLAIN, DesktopStyle.TEXT_PRIMARY);
        schedNextRunValue = DesktopStyle.label("—", 14, Font.PLAIN, DesktopStyle.TEXT_PRIMARY);
        schedLastRunValue = DesktopStyle.label("—", 14, Font.PLAIN, DesktopStyle.TEXT_PRIMARY);
        schedLastResultValue = DesktopStyle.label("—", 14, Font.PLAIN, DesktopStyle.TEXT_PRIMARY);
        schedMessageValue = DesktopStyle.subtitleLabel("Нажмите «Обновить» для загрузки сведений.");

        Dialogs.addFormRow(infoForm, 0, "Имя задания:", schedTaskNameValue);
        Dialogs.addFormRow(infoForm, 1, "Состояние:", schedStateValue);
        Dialogs.addFormRow(infoForm, 2, "День недели:", schedDaysValue);
        Dialogs.addFormRow(infoForm, 3, "Время запуска:", schedTimeValue);
        Dialogs.addFormRow(infoForm, 4, "Следующий запуск:", schedNextRunValue);
        Dialogs.addFormRow(infoForm, 5, "Последний запуск:", schedLastRunValue);
        Dialogs.addFormRow(infoForm, 6, "Код последнего запуска:", schedLastResultValue);
        Dialogs.addFormRow(infoForm, 7, "Состояние службы:", schedMessageValue);
        statusCard.add(infoForm, BorderLayout.CENTER);

        JPanel settingsCard = DesktopStyle.createCard(new BorderLayout(0, 12), 18);
        settingsCard.add(DesktopStyle.sectionLabel("Настройка еженедельного запуска"), BorderLayout.NORTH);

        JPanel controlsForm = Dialogs.createFormPanel();
        schedDayCombo = new JComboBox<>(new DayOption[]{
                new DayOption("Воскресенье", "Sunday"),
                new DayOption("Понедельник", "Monday"),
                new DayOption("Вторник", "Tuesday"),
                new DayOption("Среда", "Wednesday"),
                new DayOption("Четверг", "Thursday"),
                new DayOption("Пятница", "Friday"),
                new DayOption("Суббота", "Saturday")
        });
        schedDayCombo.setFont(DesktopStyle.regularFont(14));

        schedTimeField = new JTextField("06:07", 10);
        DesktopStyle.styleInput(schedTimeField);

        Dialogs.addFormRow(controlsForm, 0, "День недели *", schedDayCombo);
        Dialogs.addFormRow(controlsForm, 1, "Время (ЧЧ:ММ) *", schedTimeField, "Например: 06:07 или 23:30");

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        btnRow.setOpaque(false);
        saveScheduleButton = DesktopStyle.primaryButton("Сохранить расписание");
        runScheduleNowButton = DesktopStyle.secondaryButton("Запустить сейчас");
        saveScheduleButton.addActionListener(e -> saveSchedule());
        runScheduleNowButton.addActionListener(e -> runScheduleNow());
        btnRow.add(saveScheduleButton);
        btnRow.add(runScheduleNowButton);

        settingsCard.add(controlsForm, BorderLayout.CENTER);
        settingsCard.add(btnRow, BorderLayout.SOUTH);

        JPanel stack = new JPanel(new BorderLayout(0, 14));
        stack.setOpaque(false);
        stack.add(statusCard, BorderLayout.NORTH);
        stack.add(settingsCard, BorderLayout.CENTER);

        root.add(stack, BorderLayout.NORTH);
        return root;
    }

    private void loadSchedule() {
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Проверка расписания резервного копирования…",
                backupService::getScheduleStatus,
                info -> {
                    applyScheduleInfo(info);
                    statusConsumer.accept(info.statusMessage());
                }
        );
    }

    private void saveSchedule() {
        DayOption day = (DayOption) schedDayCombo.getSelectedItem();
        String time = schedTimeField.getText() == null ? "" : schedTimeField.getText().trim();
        if (!TIME_HH_MM_PATTERN.matcher(time).matches()) {
            Dialogs.showWarning(this, "Некорректное время", "Укажите время в формате ЧЧ:ММ (например, 06:07).");
            schedTimeField.requestFocusInWindow();
            return;
        }
        Dialogs.runAsync(
                this,
                saveScheduleButton,
                statusConsumer,
                "Сохранение расписания…",
                () -> backupService.updateWeeklySchedule(day.code(), time),
                info -> {
                    applyScheduleInfo(info);
                    Dialogs.showInfo(this, "Расписание сохранено", "Расписание еженедельного резервного копирования обновлено.");
                }
        );
    }

    private void runScheduleNow() {
        if (!Dialogs.confirm(
                this,
                "Внеочередной запуск",
                "Запустить задание автоматического резервного копирования прямо сейчас?"
        )) {
            return;
        }
        Dialogs.runAsync(
                this,
                runScheduleNowButton,
                statusConsumer,
                "Запуск планового резервного копирования…",
                backupService::runScheduledBackupNow,
                info -> {
                    applyScheduleInfo(info);
                    Dialogs.showInfo(this, "Задание запущено", "Плановое резервное копирование выполнено.");
                }
        );
    }

    private void applyScheduleInfo(ScheduleInfo info) {
        schedTaskNameValue.setText(safeText(info.taskName()));
        schedStateValue.setText(safeText(info.state()));
        schedStateValue.setForeground(info.exists() ? DesktopStyle.SUCCESS : DesktopStyle.WARNING);
        schedDaysValue.setText(safeText(info.daysOfWeek()));
        schedTimeValue.setText(safeText(info.scheduledTime()));
        schedNextRunValue.setText(safeText(info.nextRunTime()));
        schedLastRunValue.setText(safeText(info.lastRunTime()));
        schedLastResultValue.setText(safeText(info.lastTaskResult()));
        schedMessageValue.setText(safeText(info.statusMessage()));

        if (info.scheduledTime() != null && TIME_HH_MM_PATTERN.matcher(info.scheduledTime()).matches()) {
            schedTimeField.setText(info.scheduledTime());
        }
        if (info.daysOfWeek() != null && !info.daysOfWeek().isBlank()) {
            String lower = info.daysOfWeek().toLowerCase(Locale.ROOT);
            for (int i = 0; i < schedDayCombo.getItemCount(); i++) {
                DayOption opt = schedDayCombo.getItemAt(i);
                if (lower.contains(opt.label().toLowerCase(Locale.ROOT))) {
                    schedDayCombo.setSelectedIndex(i);
                    break;
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Вкладка 5: Состояние системы
    // -------------------------------------------------------------------------

    private JPanel buildSystemStatusTab() {
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setOpaque(false);

        JPanel cardsRow = new JPanel(new GridLayout(1, 3, 12, 0));
        cardsRow.setOpaque(false);

        dbSizeValueLabel = DesktopStyle.label("—", 22, Font.BOLD, DesktopStyle.ACCENT_PRIMARY);
        dbNameSubLabel = DesktopStyle.subtitleLabel("База данных автосервиса");
        cardsRow.add(createMetricCard("Размер базы данных", dbSizeValueLabel, dbNameSubLabel));

        sessionsCountValueLabel = DesktopStyle.label("0", 22, Font.BOLD, DesktopStyle.TEXT_PRIMARY);
        cardsRow.add(createMetricCard("Активные подключения", sessionsCountValueLabel,
                DesktopStyle.subtitleLabel("Открытые рабочие сеансы")));

        auditCountValueLabel = DesktopStyle.label("0", 22, Font.BOLD, DesktopStyle.SUCCESS);
        auditBreakdownSubLabel = DesktopStyle.subtitleLabel("Изменений данных и структуры");
        cardsRow.add(createMetricCard("Записей в журнале", auditCountValueLabel, auditBreakdownSubLabel));

        root.add(cardsRow, BorderLayout.NORTH);

        ScrollableStackPanel stack = new ScrollableStackPanel();
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        stack.setBackground(DesktopStyle.BG_APP);

        // 1. Объём разделов данных
        JPanel sizesCard = DesktopStyle.createCard(new BorderLayout(0, 8), 14);
        sizesCard.add(DesktopStyle.sectionLabel("Объём разделов данных"), BorderLayout.NORTH);
        sectionSizesModel = new SectionSizesTableModel();
        JTable sizesTable = new JTable(sectionSizesModel);
        DesktopStyle.styleTable(sizesTable);
        sizesTable.getColumnModel().getColumn(1).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        sizesTable.getColumnModel().getColumn(2).setCellRenderer(DesktopStyle.createCellRenderer(SwingConstants.RIGHT));
        JScrollPane sizesScroll = DesktopStyle.wrapScroll(sizesTable);
        sizesScroll.setPreferredSize(new Dimension(400, 220));
        sizesCard.add(sizesScroll, BorderLayout.CENTER);
        sizesCard.setAlignmentX(Component.LEFT_ALIGNMENT);

        // 2. Активные подключения
        JPanel sessionsCard = DesktopStyle.createCard(new BorderLayout(0, 8), 14);
        sessionsCard.add(DesktopStyle.sectionLabel("Активные подключения"), BorderLayout.NORTH);
        activeSessionsModel = new ActiveSessionsTableModel();
        JTable sessionsTable = new JTable(activeSessionsModel);
        DesktopStyle.styleTable(sessionsTable);
        sessionsTable.getColumnModel().getColumn(0).setMaxWidth(80);
        JScrollPane sessionsScroll = DesktopStyle.wrapScroll(sessionsTable);
        sessionsScroll.setPreferredSize(new Dimension(400, 190));
        sessionsCard.add(sessionsScroll, BorderLayout.CENTER);
        sessionsCard.setAlignmentX(Component.LEFT_ALIGNMENT);

        // 3. Репликация и контейнеры
        JPanel replCard = DesktopStyle.createCard(new BorderLayout(0, 8), 14);
        JPanel replHeader = new JPanel();
        replHeader.setOpaque(false);
        replHeader.setLayout(new BoxLayout(replHeader, BoxLayout.Y_AXIS));
        JLabel replTitle = DesktopStyle.sectionLabel("Репликация и контейнеры");
        replTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        replicationStatusBanner = DesktopStyle.subtitleLabel("Данные не загружены.");
        replicationStatusBanner.setAlignmentX(Component.LEFT_ALIGNMENT);
        replicationDetailsLabel = DesktopStyle.subtitleLabel(" ");
        replicationDetailsLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        replHeader.add(replTitle);
        replHeader.add(Box.createVerticalStrut(4));
        replHeader.add(replicationStatusBanner);
        replHeader.add(Box.createVerticalStrut(2));
        replHeader.add(replicationDetailsLabel);
        replCard.add(replHeader, BorderLayout.NORTH);

        containersModel = new ContainersTableModel();
        JTable containersTable = new JTable(containersModel);
        DesktopStyle.styleTable(containersTable);
        JScrollPane containersScroll = DesktopStyle.wrapScroll(containersTable);
        containersScroll.setPreferredSize(new Dimension(400, 150));
        replCard.add(containersScroll, BorderLayout.CENTER);
        replCard.setAlignmentX(Component.LEFT_ALIGNMENT);

        stack.add(sizesCard);
        stack.add(Box.createVerticalStrut(12));
        stack.add(sessionsCard);
        stack.add(Box.createVerticalStrut(12));
        stack.add(replCard);

        JScrollPane pageScroll = new JScrollPane(stack);
        pageScroll.setBorder(BorderFactory.createEmptyBorder());
        pageScroll.getViewport().setBackground(DesktopStyle.BG_APP);
        pageScroll.getVerticalScrollBar().setUnitIncrement(16);
        root.add(pageScroll, BorderLayout.CENTER);

        return root;
    }

    private void loadSystemStatus() {
        Dialogs.runAsync(
                this,
                refreshButton,
                statusConsumer,
                "Сбор сведений о состоянии системы…",
                () -> backupService.getSystemStatus(session),
                info -> {
                    applySystemStatus(info);
                    statusConsumer.accept("Состояние системы обновлено.");
                }
        );
    }

    private void applySystemStatus(SystemStatusInfo info) {
        dbSizeValueLabel.setText(safeText(info.databaseSizePretty()));
        dbNameSubLabel.setText("База: " + safeText(info.databaseName()));
        sessionsCountValueLabel.setText(String.valueOf(info.activeSessions().size()));
        long totalAudit = info.dmlAuditCount() + info.ddlAuditCount();
        auditCountValueLabel.setText(String.valueOf(totalAudit));
        auditBreakdownSubLabel.setText(
                "Изменений данных: " + info.dmlAuditCount() + " · структуры: " + info.ddlAuditCount()
        );

        sectionSizesModel.setRows(info.tableSizes());
        activeSessionsModel.setRows(info.activeSessions());

        ReplicationStatusInfo repl = info.replicationStatus();
        if (repl != null) {
            replicationStatusBanner.setText(safeText(repl.statusMessage()));
            replicationStatusBanner.setForeground(repl.bothRunning() ? DesktopStyle.SUCCESS : DesktopStyle.TEXT_MUTED);

            List<String> details = new ArrayList<>();
            if (repl.publicationSummary() != null && !repl.publicationSummary().isBlank()) {
                details.add("Публикация: " + repl.publicationSummary());
            }
            if (repl.subscriptionTables() != null && !repl.subscriptionTables().isEmpty()) {
                details.add("Подписки: " + String.join(", ", repl.subscriptionTables()));
            }
            replicationDetailsLabel.setText(details.isEmpty() ? " " : String.join("   |   ", details));
            containersModel.setRows(repl.containers());
        } else {
            replicationStatusBanner.setText("Сведения о репликации недоступны.");
            replicationDetailsLabel.setText(" ");
            containersModel.setRows(List.of());
        }
    }

    private static JPanel createMetricCard(String title, JLabel valueLabel, JLabel subtitleLabel) {
        JPanel card = DesktopStyle.createCard(new BorderLayout(0, 6), 14);
        JLabel titleLbl = DesktopStyle.label(title, 12, Font.BOLD, DesktopStyle.TEXT_MUTED);
        valueLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        subtitleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.add(titleLbl);
        body.add(Box.createVerticalStrut(4));
        body.add(valueLabel);
        body.add(Box.createVerticalStrut(2));
        body.add(subtitleLabel);

        card.add(body, BorderLayout.CENTER);
        return card;
    }

    // -------------------------------------------------------------------------
    // Состояние кнопок и вспомогательные методы
    // -------------------------------------------------------------------------

    private void updateButtonStates() {
        SecurityUser user = getSelectedUser();
        boolean userSelected = user != null;
        if (editUserButton != null) {
            editUserButton.setEnabled(userSelected);
        }
        if (deleteUserButton != null) {
            boolean canDeleteUser = userSelected && !user.isProtected() && !user.username().equals(session.username());
            deleteUserButton.setEnabled(canDeleteUser);
            deleteUserButton.setToolTipText(userSelected && !canDeleteUser
                    ? "Защищённую или текущую учётную запись нельзя удалить."
                    : null);
        }

        if (dmlDetailsButton != null) {
            dmlDetailsButton.setEnabled(dmlTable != null && dmlTable.getSelectedRow() >= 0);
        }
        if (ddlDetailsButton != null) {
            ddlDetailsButton.setEnabled(ddlTable != null && ddlTable.getSelectedRow() >= 0);
        }

        boolean paymentSelected = getSelectedPaymentAudit() != null;
        if (editPaymentAuditButton != null) {
            editPaymentAuditButton.setEnabled(paymentSelected);
        }
        if (deletePaymentAuditButton != null) {
            deletePaymentAuditButton.setEnabled(paymentSelected);
        }

        boolean backupSelected = getSelectedBackup() != null;
        if (verifyBackupButton != null) {
            verifyBackupButton.setEnabled(backupSelected);
        }
        if (deleteBackupButton != null) {
            deleteBackupButton.setEnabled(backupSelected);
        }
    }

    private SecurityUser getSelectedUser() {
        int row = usersTable == null ? -1 : usersTable.getSelectedRow();
        return row >= 0 ? usersModel.getAt(row) : null;
    }

    private PaymentAuditEntry getSelectedPaymentAudit() {
        int row = paymentAuditTable == null ? -1 : paymentAuditTable.getSelectedRow();
        return row >= 0 ? paymentAuditModel.getAt(row) : null;
    }

    private BackupFileInfo getSelectedBackup() {
        int row = backupsTable == null ? -1 : backupsTable.getSelectedRow();
        return row >= 0 ? backupsModel.getAt(row) : null;
    }

    private static JLabel createPolicyHintLabel(String htmlContent) {
        JLabel label = new JLabel("<html><body style='width:380px;color:#52627A;'>" + htmlContent + "</body></html>");
        label.setFont(DesktopStyle.regularFont(12));
        label.setOpaque(true);
        label.setBackground(DesktopStyle.BG_HEADER_SOFT);
        label.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(DesktopStyle.BORDER),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)
        ));
        return label;
    }

    private static JComboBox<PaymentStateOption> createThreeStateCombo() {
        JComboBox<PaymentStateOption> combo = new JComboBox<>(new PaymentStateOption[]{
                new PaymentStateOption("Не задано", null),
                new PaymentStateOption("Не оплачен", Boolean.FALSE),
                new PaymentStateOption("Оплачен", Boolean.TRUE)
        });
        combo.setFont(DesktopStyle.regularFont(14));
        return combo;
    }

    private static void selectThreeState(JComboBox<PaymentStateOption> combo, Boolean value) {
        for (int i = 0; i < combo.getItemCount(); i++) {
            if (Objects.equals(combo.getItemAt(i).state(), value)) {
                combo.setSelectedIndex(i);
                return;
            }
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
            throw new ValidationException("Поле «" + fieldLabel + "» должно содержать только цифры.");
        }
    }

    private static String formatPaymentState(Boolean state) {
        if (state == null) {
            return "Не задано";
        }
        return state ? "Оплачен" : "Не оплачен";
    }

    private static String formatFileSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " Б";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024) {
            return String.format(DesktopStyle.RU_LOCALE, "%.1f КБ", kb);
        }
        double mb = kb / 1024.0;
        return String.format(DesktopStyle.RU_LOCALE, "%.2f МБ", mb);
    }

    private static String sectionTitle(String sectionKey) {
        if (sectionKey == null || sectionKey.isBlank()) {
            return "—";
        }
        return SECTION_TITLES.getOrDefault(sectionKey, sectionKey);
    }

    private static String translateDmlOperation(String op) {
        if (op == null || op.isBlank()) {
            return "—";
        }
        return switch (Character.toUpperCase(op.trim().charAt(0))) {
            case 'I' -> "Добавление";
            case 'U' -> "Изменение";
            case 'D' -> "Удаление";
            case 'T' -> "Очистка";
            default -> "Операция";
        };
    }

    private static String translateDdlKind(String kind) {
        if (kind == null || kind.isBlank()) {
            return "Изменение структуры";
        }
        return "sql_drop".equalsIgnoreCase(kind.trim())
                ? "Удаление объекта"
                : "Изменение структуры";
    }

    private static String truncate(String text, int maxLen) {
        if (text == null || text.isBlank()) {
            return "—";
        }
        String singleLine = text.replace('\n', ' ').replace('\r', ' ').trim();
        return singleLine.length() <= maxLen ? singleLine : singleLine.substring(0, maxLen - 1) + "…";
    }

    private static String safeText(String text) {
        return (text == null || text.isBlank()) ? "—" : text;
    }

    private static Map<String, String> createSectionTitles() {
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

    // -------------------------------------------------------------------------
    // Вспомогательные записи и модели
    // -------------------------------------------------------------------------

    private record SectionOption(String label, String key) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record PaymentStateOption(String label, Boolean state) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record DayOption(String label, String code) {
        @Override
        public String toString() {
            return label;
        }
    }

    private static final class ScrollableStackPanel extends JPanel implements Scrollable {
        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 64;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    private static final class UsersTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "№", "Логин", "ФИО", "Профиль доступа", "Статус", "Тип записи", "Последний вход", "Создан"
        };
        private List<SecurityUser> rows = List.of();

        void setRows(List<SecurityUser> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        SecurityUser getAt(int row) {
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
            SecurityUser u = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> u.userId();
                case 1 -> u.username();
                case 2 -> safeText(u.fullName());
                case 3 -> u.profile().getDisplayName();
                case 4 -> u.active() ? "Активен" : "Отключён";
                case 5 -> u.isProtected() ? "Системная" : "Обычная";
                case 6 -> DesktopStyle.formatDateTime(u.lastLogin());
                case 7 -> DesktopStyle.formatDateTime(u.createdAt());
                default -> "";
            };
        }
    }

    private static final class DmlAuditTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "№ события", "Дата и время", "Пользователь", "Приложение", "Раздел", "Действие", "До", "После"
        };
        private List<DmlAuditEntry> rows = List.of();

        void setRows(List<DmlAuditEntry> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        DmlAuditEntry getAt(int row) {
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
            DmlAuditEntry e = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> e.eventId();
                case 1 -> DesktopStyle.formatDateTime(e.happenedAt());
                case 2 -> safeText(e.actorRole());
                case 3 -> safeText(e.applicationName());
                case 4 -> sectionTitle(e.tableName());
                case 5 -> translateDmlOperation(e.operation());
                case 6 -> truncate(e.oldRowJson(), 45);
                case 7 -> truncate(e.newRowJson(), 45);
                default -> "";
            };
        }
    }

    private static final class DdlAuditTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "№ события", "Дата и время", "Пользователь", "Событие", "Команда", "Тип объекта", "Объект"
        };
        private List<DdlAuditEntry> rows = List.of();

        void setRows(List<DdlAuditEntry> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        DdlAuditEntry getAt(int row) {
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
            DdlAuditEntry e = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> e.eventId();
                case 1 -> DesktopStyle.formatDateTime(e.happenedAt());
                case 2 -> safeText(e.actorRole());
                case 3 -> translateDdlKind(e.eventKind());
                case 4 -> safeText(e.commandTag());
                case 5 -> safeText(e.objectType());
                case 6 -> safeText(e.objectIdentity());
                default -> "";
            };
        }
    }

    private static final class PaymentAuditTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "№ записи", "№ заказа", "Прежний статус", "Новый статус", "Кем изменено", "Дата и время"
        };
        private List<PaymentAuditEntry> rows = List.of();

        void setRows(List<PaymentAuditEntry> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        PaymentAuditEntry getAt(int row) {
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
            PaymentAuditEntry e = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> e.auditId();
                case 1 -> e.orderId();
                case 2 -> formatPaymentState(e.oldState());
                case 3 -> formatPaymentState(e.newState());
                case 4 -> safeText(e.changedBy());
                case 5 -> DesktopStyle.formatDateTime(e.changedAt());
                default -> "";
            };
        }
    }

    private static final class BackupsTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "Имя файла", "Размер", "Дата создания", "Контрольная сумма (SHA-256)"
        };
        private List<BackupFileInfo> rows = List.of();

        void setRows(List<BackupFileInfo> items) {
            this.rows = items == null ? List.of() : new ArrayList<>(items);
            fireTableDataChanged();
        }

        BackupFileInfo getAt(int row) {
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
            BackupFileInfo b = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> b.fileName();
                case 1 -> formatFileSize(b.sizeBytes());
                case 2 -> DesktopStyle.formatDateTime(b.modifiedAt());
                case 3 -> (b.sha256() == null || b.sha256().isBlank()) ? "Не вычислена" : b.sha256();
                default -> "";
            };
        }
    }

    private static final class SectionSizesTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"Раздел данных", "Записей", "Занимаемый объём"};
        private List<TableSizeInfo> rows = List.of();

        void setRows(List<TableSizeInfo> items) {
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
            TableSizeInfo t = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> t.businessName();
                case 1 -> t.rowCount();
                case 2 -> t.prettySize();
                default -> "";
            };
        }
    }

    private static final class ActiveSessionsTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "Сеанс", "Сотрудник", "Приложение", "Адрес", "Состояние", "Начало работы", "Текущая операция"
        };
        private List<ActiveSessionInfo> rows = List.of();

        void setRows(List<ActiveSessionInfo> items) {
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
            ActiveSessionInfo s = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> s.pid();
                case 1 -> safeText(s.appUsername());
                case 2 -> safeText(s.applicationName());
                case 3 -> safeText(s.clientAddress());
                case 4 -> safeText(s.state());
                case 5 -> DesktopStyle.formatDateTime(s.backendStart());
                case 6 -> safeText(s.queryPreview());
                default -> "";
            };
        }
    }

    private static final class ContainersTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"Контейнер", "Состояние", "Порты", "Работает"};
        private List<DockerContainerInfo> rows = List.of();

        void setRows(List<DockerContainerInfo> items) {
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
            DockerContainerInfo c = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> c.name();
                case 1 -> safeText(c.status());
                case 2 -> safeText(c.ports());
                case 3 -> c.running() ? "Да" : "Нет";
                default -> "";
            };
        }
    }
}
