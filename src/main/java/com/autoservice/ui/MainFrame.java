package com.autoservice.ui;

import com.autoservice.db.AdminRepository;
import com.autoservice.db.AuthRepository;
import com.autoservice.db.BackupAndSystemService;
import com.autoservice.db.CatalogRepository;
import com.autoservice.db.ClientRepository;
import com.autoservice.db.OrderRepository;
import com.autoservice.db.ReportRepository;
import com.autoservice.model.UserSession;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Главное окно настольного приложения «Автосервис — рабочее место».
 */
public class MainFrame extends JFrame {

    public static final String CARD_LOGIN = "LOGIN";
    public static final String CARD_WORKSPACE = "WORKSPACE";

    public static final String SECTION_ORDERS = "ORDERS";
    public static final String SECTION_CLIENTS = "CLIENTS";
    public static final String SECTION_CATALOGS = "CATALOGS";
    public static final String SECTION_REPORTS = "REPORTS";
    public static final String SECTION_ADMIN = "ADMIN";

    private static final int SIDEBAR_WIDTH = 256;
    private static final String DEFAULT_STATUS_TEXT = "Готово к работе.";

    private final AuthRepository authRepo;
    private final OrderRepository orderRepo;
    private final ClientRepository clientRepo;
    private final CatalogRepository catalogRepo;
    private final ReportRepository reportRepo;
    private final AdminRepository adminRepo;
    private final BackupAndSystemService backupService;

    private final CardLayout rootLayout;
    private final JPanel rootPanel;
    private final LoginPanel loginPanel;
    private final JPanel workspaceHost;

    private UserSession currentSession;
    private CardLayout contentLayout;
    private JPanel contentPanel;
    private JLabel statusLabel;
    private String activeSectionKey;

    private final Map<String, JButton> navButtons = new LinkedHashMap<>();
    private OrdersPanel ordersPanel;
    private ClientsPanel clientsPanel;
    private CatalogsPanel catalogsPanel;
    private ReportsPanel reportsPanel;
    private AdminPanel adminPanel;

    public MainFrame(
            AuthRepository authRepo,
            OrderRepository orderRepo,
            ClientRepository clientRepo,
            CatalogRepository catalogRepo,
            ReportRepository reportRepo,
            AdminRepository adminRepo,
            BackupAndSystemService backupService
    ) {
        this.authRepo = Objects.requireNonNull(authRepo, "authRepo");
        this.orderRepo = Objects.requireNonNull(orderRepo, "orderRepo");
        this.clientRepo = Objects.requireNonNull(clientRepo, "clientRepo");
        this.catalogRepo = Objects.requireNonNull(catalogRepo, "catalogRepo");
        this.reportRepo = Objects.requireNonNull(reportRepo, "reportRepo");
        this.adminRepo = Objects.requireNonNull(adminRepo, "adminRepo");
        this.backupService = Objects.requireNonNull(backupService, "backupService");

        setTitle("Автосервис — рабочее место");
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setSize(1360, 820);
        setMinimumSize(new Dimension(1100, 650));
        setLocationRelativeTo(null);

        rootLayout = new CardLayout();
        rootPanel = new JPanel(rootLayout);
        rootPanel.setBackground(DesktopStyle.BG_APP);

        loginPanel = new LoginPanel(authRepo, this::onAuthenticated);
        workspaceHost = new JPanel(new BorderLayout());
        workspaceHost.setBackground(DesktopStyle.BG_APP);

        rootPanel.add(loginPanel, CARD_LOGIN);
        rootPanel.add(workspaceHost, CARD_WORKSPACE);
        setContentPane(rootPanel);

        rootLayout.show(rootPanel, CARD_LOGIN);
    }

    public LoginPanel getLoginPanel() {
        return loginPanel;
    }

    public UserSession getCurrentSession() {
        return currentSession;
    }

    public String getActiveSectionKey() {
        return activeSectionKey;
    }

    public void focusLogin() {
        loginPanel.focusUsername();
    }

    /**
     * Переключает окно в рабочую область для авторизованного сотрудника и запускает первичную загрузку данных.
     */
    public void openWorkspaceForSession(UserSession session) {
        openWorkspaceForSession(session, true);
    }

    /**
     * Переключает окно в рабочую область для авторизованного сотрудника.
     */
    public void openWorkspaceForSession(UserSession session, boolean triggerInitialLoad) {
        Objects.requireNonNull(session, "session");
        clearWorkspaceState();
        this.currentSession = session;

        JPanel workspace = buildWorkspace(session);
        workspaceHost.add(workspace, BorderLayout.CENTER);
        workspaceHost.revalidate();
        workspaceHost.repaint();

        rootLayout.show(rootPanel, CARD_WORKSPACE);
        selectSection(SECTION_ORDERS, triggerInitialLoad);
    }

    /**
     * Переключает активный бизнес-раздел рабочей области.
     */
    public void showSection(String sectionKey) {
        selectSection(sectionKey, true);
    }

    /**
     * Завершает текущую сессию, очищает рабочую область и возвращает на экран входа.
     */
    public void logout() {
        clearWorkspaceState();
        rootLayout.show(rootPanel, CARD_LOGIN);
        loginPanel.resetFields();
        loginPanel.focusUsername();
    }

    private void onAuthenticated(UserSession session) {
        openWorkspaceForSession(session, true);
    }

    private void clearWorkspaceState() {
        currentSession = null;
        activeSectionKey = null;
        navButtons.clear();
        ordersPanel = null;
        clientsPanel = null;
        catalogsPanel = null;
        reportsPanel = null;
        adminPanel = null;
        contentLayout = null;
        contentPanel = null;
        statusLabel = null;
        workspaceHost.removeAll();
        workspaceHost.revalidate();
        workspaceHost.repaint();
    }

    private JPanel buildWorkspace(UserSession session) {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(DesktopStyle.BG_APP);

        contentLayout = new CardLayout();
        contentPanel = new JPanel(contentLayout);
        contentPanel.setBackground(DesktopStyle.BG_APP);

        ordersPanel = new OrdersPanel(session, orderRepo, clientRepo, catalogRepo, this::setStatus);
        clientsPanel = new ClientsPanel(session, clientRepo, this::setStatus);
        catalogsPanel = new CatalogsPanel(session, catalogRepo, clientRepo, this::setStatus);
        reportsPanel = new ReportsPanel(session, reportRepo, this::setStatus);

        contentPanel.add(ordersPanel, SECTION_ORDERS);
        contentPanel.add(clientsPanel, SECTION_CLIENTS);
        contentPanel.add(catalogsPanel, SECTION_CATALOGS);
        contentPanel.add(reportsPanel, SECTION_REPORTS);

        if (session.isAdmin()) {
            adminPanel = new AdminPanel(session, adminRepo, backupService, this::setStatus);
            contentPanel.add(adminPanel, SECTION_ADMIN);
        }

        root.add(buildSidebar(session), BorderLayout.WEST);

        JPanel mainArea = new JPanel(new BorderLayout());
        mainArea.setBackground(DesktopStyle.BG_APP);
        mainArea.add(contentPanel, BorderLayout.CENTER);
        mainArea.add(buildStatusBar(session), BorderLayout.SOUTH);
        root.add(mainArea, BorderLayout.CENTER);

        return root;
    }

    private JPanel buildSidebar(UserSession session) {
        JPanel sidebar = new JPanel(new BorderLayout());
        sidebar.setBackground(DesktopStyle.BG_SIDEBAR);
        sidebar.setPreferredSize(new Dimension(SIDEBAR_WIDTH, 0));
        sidebar.setMinimumSize(new Dimension(SIDEBAR_WIDTH, 0));
        sidebar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, DesktopStyle.BORDER));

        // Верхняя фирменная шапка с сине-голубым логотипом «AS» как в первом дизайне
        JPanel brandRow = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 12, 0));
        brandRow.setOpaque(false);
        brandRow.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DesktopStyle.BORDER),
                BorderFactory.createEmptyBorder(18, 14, 16, 14)
        ));

        JLabel logoMark = new JLabel("AS", SwingConstants.CENTER) {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setPaint(new java.awt.GradientPaint(0, 0, new Color(0x3B82F6), getWidth(), getHeight(), new Color(0x06B6D4)));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        logoMark.setOpaque(false);
        logoMark.setForeground(Color.WHITE);
        logoMark.setFont(DesktopStyle.boldFont(15));
        logoMark.setPreferredSize(new Dimension(38, 38));

        JPanel brandTitles = new JPanel();
        brandTitles.setOpaque(false);
        brandTitles.setLayout(new BoxLayout(brandTitles, BoxLayout.Y_AXIS));
        JLabel brandTitle = DesktopStyle.label("Автосервис", 17, Font.BOLD, DesktopStyle.SIDEBAR_TEXT);
        JLabel brandSub = DesktopStyle.label("Рабочее место", 12, Font.PLAIN, DesktopStyle.SIDEBAR_MUTED);
        brandTitles.add(brandTitle);
        brandTitles.add(brandSub);

        brandRow.add(logoMark);
        brandRow.add(brandTitles);
        sidebar.add(brandRow, BorderLayout.NORTH);

        // Навигация по бизнес-разделам
        JPanel navPanel = new JPanel();
        navPanel.setOpaque(false);
        navPanel.setLayout(new BoxLayout(navPanel, BoxLayout.Y_AXIS));
        navPanel.setBorder(BorderFactory.createEmptyBorder(14, 12, 14, 12));

        addNavButton(navPanel, SECTION_ORDERS, "Заказы");
        addNavButton(navPanel, SECTION_CLIENTS, "Клиенты");
        addNavButton(navPanel, SECTION_CATALOGS, "Справочники");
        addNavButton(navPanel, SECTION_REPORTS, "Отчёты");
        if (session.isAdmin()) {
            addNavButton(navPanel, SECTION_ADMIN, "Администрирование");
        }
        navPanel.add(Box.createVerticalGlue());
        sidebar.add(navPanel, BorderLayout.CENTER);

        // Нижняя карточка пользователя с гарантированно контрастными кнопками
        JPanel footer = new JPanel();
        footer.setOpaque(false);
        footer.setLayout(new BoxLayout(footer, BoxLayout.Y_AXIS));
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, DesktopStyle.BORDER),
                BorderFactory.createEmptyBorder(14, 14, 16, 14)
        ));

        JPanel userCard = new JPanel() {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(DesktopStyle.BG_HEADER_SOFT);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                g2.setColor(DesktopStyle.BORDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                g2.dispose();
            }
        };
        userCard.setOpaque(false);
        userCard.setLayout(new BoxLayout(userCard, BoxLayout.Y_AXIS));
        userCard.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        userCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        userCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 76));

        JLabel userNameLabel = DesktopStyle.label(session.fullName(), 13, Font.BOLD, DesktopStyle.TEXT_PRIMARY);
        userNameLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel userRoleBadge = DesktopStyle.createBadge(
                session.profile().getDisplayName(),
                DesktopStyle.ACCENT_PRIMARY_LIGHT,
                DesktopStyle.ACCENT_TEXT_SOFT
        );
        userRoleBadge.setAlignmentX(Component.LEFT_ALIGNMENT);

        userCard.add(userNameLabel);
        userCard.add(Box.createVerticalStrut(6));
        userCard.add(userRoleBadge);

        JPanel actionRow = new JPanel(new java.awt.GridLayout(1, 2, 8, 0));
        actionRow.setOpaque(false);
        actionRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        actionRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));

        JButton changePasswordBtn = DesktopStyle.secondaryButton("Пароль");
        changePasswordBtn.setToolTipText("Сменить собственный пароль");
        changePasswordBtn.addActionListener(e -> Dialogs.showChangePasswordDialog(this, authRepo, session));

        JButton logoutBtn = DesktopStyle.dangerButton("Выйти");
        logoutBtn.addActionListener(e -> logout());

        actionRow.add(changePasswordBtn);
        actionRow.add(logoutBtn);

        footer.add(userCard);
        footer.add(Box.createVerticalStrut(10));
        footer.add(actionRow);

        sidebar.add(footer, BorderLayout.SOUTH);
        return sidebar;
    }

    private void addNavButton(JPanel container, String sectionKey, String title) {
        JButton btn = new JButton(title) {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                boolean active = sectionKey.equals(activeSectionKey);
                if (active) {
                    g2.setColor(DesktopStyle.BG_SIDEBAR_ACTIVE);
                    g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                    g2.setColor(DesktopStyle.ACCENT_PRIMARY);
                    g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                } else if (getModel().isRollover()) {
                    g2.setColor(DesktopStyle.BG_SIDEBAR_HOVER);
                    g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                }
                g2.dispose();
                super.paintComponent(g);
            }
        };
        btn.setHorizontalAlignment(SwingConstants.LEFT);
        btn.setFont(DesktopStyle.regularFont(14));
        btn.setForeground(DesktopStyle.SIDEBAR_TEXT);
        btn.setOpaque(false);
        btn.setContentAreaFilled(false);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setAlignmentX(Component.LEFT_ALIGNMENT);
        btn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        btn.setPreferredSize(new Dimension(SIDEBAR_WIDTH - 24, 42));

        btn.addActionListener(e -> selectSection(sectionKey, true));
        navButtons.put(sectionKey, btn);
        container.add(btn);
        container.add(Box.createVerticalStrut(6));
    }

    private JPanel buildStatusBar(UserSession session) {
        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.setBackground(DesktopStyle.BG_CARD);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, DesktopStyle.BORDER),
                BorderFactory.createEmptyBorder(6, 16, 6, 16)
        ));

        statusLabel = DesktopStyle.label(DEFAULT_STATUS_TEXT, 12, Font.PLAIN, DesktopStyle.TEXT_MUTED);
        JLabel userInfoLabel = DesktopStyle.label(
                "Пользователь: " + session.fullName() + " (" + session.profile().getDisplayName() + ")",
                12,
                Font.PLAIN,
                DesktopStyle.TEXT_MUTED
        );

        bar.add(statusLabel, BorderLayout.WEST);
        bar.add(userInfoLabel, BorderLayout.EAST);
        return bar;
    }

    private void selectSection(String sectionKey, boolean refresh) {
        if (contentLayout == null || contentPanel == null) {
            return;
        }
        String target = sectionKey;
        if (SECTION_ADMIN.equals(target) && (currentSession == null || !currentSession.isAdmin())) {
            target = SECTION_ORDERS;
        }
        if (!navButtons.containsKey(target)) {
            target = SECTION_ORDERS;
        }

        activeSectionKey = target;
        contentLayout.show(contentPanel, target);
        updateNavButtonsHighlight();

        if (refresh) {
            refreshSection(target);
        }
    }

    private void updateNavButtonsHighlight() {
        for (Map.Entry<String, JButton> entry : navButtons.entrySet()) {
            boolean active = entry.getKey().equals(activeSectionKey);
            JButton btn = entry.getValue();
            btn.setForeground(active ? DesktopStyle.ACCENT_TEXT_SOFT : DesktopStyle.SIDEBAR_TEXT);
            btn.setFont(active ? DesktopStyle.boldFont(14) : DesktopStyle.regularFont(14));
            btn.repaint();
        }
    }

    private void refreshSection(String sectionKey) {
        switch (sectionKey) {
            case SECTION_ORDERS -> {
                if (ordersPanel != null) {
                    ordersPanel.refreshData();
                }
            }
            case SECTION_CLIENTS -> {
                if (clientsPanel != null) {
                    clientsPanel.refreshData();
                }
            }
            case SECTION_CATALOGS -> {
                if (catalogsPanel != null) {
                    catalogsPanel.refreshData();
                }
            }
            case SECTION_REPORTS -> {
                if (reportsPanel != null) {
                    reportsPanel.refreshData();
                }
            }
            case SECTION_ADMIN -> {
                if (adminPanel != null && currentSession != null && currentSession.isAdmin()) {
                    adminPanel.refreshData();
                }
            }
            default -> {
                // Неизвестный раздел не требует обновления
            }
        }
    }

    private void setStatus(String message) {
        String text = (message == null || message.isBlank()) ? DEFAULT_STATUS_TEXT : message.trim();
        if (SwingUtilities.isEventDispatchThread()) {
            if (statusLabel != null) {
                statusLabel.setText(text);
            }
        } else {
            SwingUtilities.invokeLater(() -> {
                if (statusLabel != null) {
                    statusLabel.setText(text);
                }
            });
        }
    }
}
