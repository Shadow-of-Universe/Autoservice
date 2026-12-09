package com.autoservice.ui;

import com.autoservice.db.AuthRepository;
import com.autoservice.db.ErrorTranslator;
import com.autoservice.model.UserSession;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Экран входа и регистрации пользователя в системе «Автосервис».
 */
public class LoginPanel extends JPanel {

    private static final String MODE_LOGIN = "LOGIN";
    private static final String MODE_REGISTER = "REGISTER";

    private final AuthRepository authRepo;
    private final Consumer<UserSession> onAuthenticated;

    private final CardLayout formCards;
    private final JPanel formHost;
    private final JButton tabLoginBtn;
    private final JButton tabRegisterBtn;

    // Поля входа
    private final JTextField usernameField;
    private final JPasswordField passwordField;
    private final JButton loginButton;

    // Поля регистрации
    private final JTextField regUsernameField;
    private final JTextField regFullNameField;
    private final JPasswordField regPasswordField;
    private final JPasswordField regConfirmField;
    private final JButton registerButton;
    private final JLabel policyHintLabel;

    private final JLabel errorBanner;
    private String currentMode = MODE_LOGIN;
    private boolean busy;

    public LoginPanel(AuthRepository authRepo, Consumer<UserSession> onAuthenticated) {
        this.authRepo = Objects.requireNonNull(authRepo, "authRepo");
        this.onAuthenticated = Objects.requireNonNull(onAuthenticated, "onAuthenticated");

        setLayout(new GridBagLayout());
        setOpaque(true);

        JPanel card = new JPanel(new BorderLayout(0, 16)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(DesktopStyle.BG_CARD);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
                g2.setColor(DesktopStyle.ACCENT_PRIMARY);
                g2.fillRoundRect(0, 0, getWidth() - 1, 6, 18, 18);
                g2.setColor(DesktopStyle.BORDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
                g2.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(BorderFactory.createEmptyBorder(26, 32, 26, 32));
        card.setPreferredSize(new Dimension(470, 560));

        // Шапка карточки
        JPanel topBox = new JPanel();
        topBox.setOpaque(false);
        topBox.setLayout(new BoxLayout(topBox, BoxLayout.Y_AXIS));

        JLabel brandPill = DesktopStyle.createBadge("АВТОСЕРВИС", DesktopStyle.ACCENT_PRIMARY_LIGHT, DesktopStyle.ACCENT_TEXT_SOFT);
        brandPill.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel title = DesktopStyle.label("Рабочее место автосервиса", 23, Font.BOLD, DesktopStyle.TEXT_PRIMARY);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel subtitle = DesktopStyle.subtitleLabel("Учёт заказов, клиентов, склада и отчётности");
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        // Переключатель «Вход» / «Регистрация»
        JPanel switcher = new JPanel(new GridLayout(1, 2, 6, 0));
        switcher.setBackground(DesktopStyle.BG_APP);
        switcher.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        switcher.setAlignmentX(Component.LEFT_ALIGNMENT);
        switcher.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));

        tabLoginBtn = createModeTabButton("Вход");
        tabRegisterBtn = createModeTabButton("Регистрация");
        switcher.add(tabLoginBtn);
        switcher.add(tabRegisterBtn);

        topBox.add(brandPill);
        topBox.add(Box.createVerticalStrut(10));
        topBox.add(title);
        topBox.add(Box.createVerticalStrut(4));
        topBox.add(subtitle);
        topBox.add(Box.createVerticalStrut(16));
        topBox.add(switcher);

        card.add(topBox, BorderLayout.NORTH);

        // Общий баннер ошибок
        errorBanner = new JLabel();
        errorBanner.setVisible(false);
        errorBanner.setOpaque(true);
        errorBanner.setBackground(DesktopStyle.DANGER_LIGHT);
        errorBanner.setForeground(DesktopStyle.DANGER);
        errorBanner.setFont(DesktopStyle.boldFont(12));
        errorBanner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(DesktopStyle.DANGER),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)
        ));

        // Форма входа
        usernameField = new JTextField(22);
        passwordField = new JPasswordField(22);
        DesktopStyle.styleInput(usernameField);
        DesktopStyle.styleInput(passwordField);
        loginButton = DesktopStyle.primaryButton("Войти в систему");
        loginButton.setPreferredSize(new Dimension(380, 42));

        JPanel loginForm = new JPanel(new BorderLayout(0, 14));
        loginForm.setOpaque(false);
        JPanel loginFields = new JPanel();
        loginFields.setOpaque(false);
        loginFields.setLayout(new BoxLayout(loginFields, BoxLayout.Y_AXIS));
        addField(loginFields, "Логин", usernameField);
        loginFields.add(Box.createVerticalStrut(14));
        addField(loginFields, "Пароль", passwordField);
        loginFields.add(Box.createVerticalStrut(14));

        JLabel loginNote = new JLabel(
                "<html><body style='width:380px;color:#94A3B8;'>"
                        + "Нет учётной записи? Переключитесь на вкладку <b style='color:#93C5FD'>«Регистрация»</b> выше, чтобы создать личный доступ."
                        + "</body></html>"
        );
        loginNote.setFont(DesktopStyle.regularFont(12));
        loginNote.setAlignmentX(Component.LEFT_ALIGNMENT);
        loginFields.add(loginNote);

        loginForm.add(loginFields, BorderLayout.NORTH);
        loginForm.add(loginButton, BorderLayout.SOUTH);

        // Форма регистрации
        regUsernameField = new JTextField(22);
        regFullNameField = new JTextField(22);
        regPasswordField = new JPasswordField(22);
        regConfirmField = new JPasswordField(22);
        DesktopStyle.styleInput(regUsernameField);
        DesktopStyle.styleInput(regFullNameField);
        DesktopStyle.styleInput(regPasswordField);
        DesktopStyle.styleInput(regConfirmField);

        policyHintLabel = new JLabel();
        policyHintLabel.setFont(DesktopStyle.regularFont(11));
        policyHintLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        updatePolicyIndicator("");

        registerButton = DesktopStyle.primaryButton("Зарегистрироваться и войти");
        registerButton.setPreferredSize(new Dimension(380, 42));

        JPanel regForm = new JPanel(new BorderLayout(0, 10));
        regForm.setOpaque(false);
        JPanel regFields = new JPanel();
        regFields.setOpaque(false);
        regFields.setLayout(new BoxLayout(regFields, BoxLayout.Y_AXIS));
        addField(regFields, "Логин (латиница, цифры, _)", regUsernameField);
        regFields.add(Box.createVerticalStrut(8));
        addField(regFields, "ФИО сотрудника", regFullNameField);
        regFields.add(Box.createVerticalStrut(8));
        addField(regFields, "Пароль", regPasswordField);
        regFields.add(Box.createVerticalStrut(8));
        addField(regFields, "Подтвердите пароль", regConfirmField);
        regFields.add(Box.createVerticalStrut(8));
        regFields.add(policyHintLabel);

        regForm.add(regFields, BorderLayout.NORTH);
        regForm.add(registerButton, BorderLayout.SOUTH);

        formCards = new CardLayout();
        formHost = new JPanel(formCards);
        formHost.setOpaque(false);
        formHost.add(loginForm, MODE_LOGIN);
        formHost.add(regForm, MODE_REGISTER);

        JPanel centerWrap = new JPanel(new BorderLayout(0, 10));
        centerWrap.setOpaque(false);
        centerWrap.add(errorBanner, BorderLayout.NORTH);
        centerWrap.add(formHost, BorderLayout.CENTER);
        card.add(centerWrap, BorderLayout.CENTER);

        add(card);

        tabLoginBtn.addActionListener(e -> switchMode(MODE_LOGIN));
        tabRegisterBtn.addActionListener(e -> switchMode(MODE_REGISTER));

        loginButton.addActionListener(e -> submitLogin());
        usernameField.addActionListener(e -> submitLogin());
        passwordField.addActionListener(e -> submitLogin());

        registerButton.addActionListener(e -> submitRegister());
        regConfirmField.addActionListener(e -> submitRegister());

        regPasswordField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                refreshPolicy();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                refreshPolicy();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                refreshPolicy();
            }
        });

        switchMode(MODE_LOGIN);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        GradientPaint gp = new GradientPaint(
                0, 0, new Color(0x1E3A8A),
                0, getHeight(), DesktopStyle.BG_APP
        );
        g2.setPaint(gp);
        g2.fillRect(0, 0, getWidth(), getHeight());
        g2.dispose();
    }

    public JButton getLoginButton() {
        return loginButton;
    }

    public JButton getRegisterButton() {
        return registerButton;
    }

    public void resetFields() {
        usernameField.setText("");
        passwordField.setText("");
        regUsernameField.setText("");
        regFullNameField.setText("");
        regPasswordField.setText("");
        regConfirmField.setText("");
        updatePolicyIndicator("");
        clearError();
        setInputsEnabled(true);
        switchMode(MODE_LOGIN);
    }

    public void focusUsername() {
        SwingUtilities.invokeLater(() -> {
            if (MODE_REGISTER.equals(currentMode)) {
                regUsernameField.requestFocusInWindow();
            } else {
                usernameField.requestFocusInWindow();
            }
        });
    }

    private void switchMode(String mode) {
        currentMode = mode;
        clearError();
        formCards.show(formHost, mode);

        boolean isLogin = MODE_LOGIN.equals(mode);
        styleModeButton(tabLoginBtn, isLogin);
        styleModeButton(tabRegisterBtn, !isLogin);
        focusUsername();
    }

    private void submitLogin() {
        if (busy) {
            return;
        }
        String username = usernameField.getText();
        char[] secret = passwordField.getPassword();
        String password = new String(secret);
        Arrays.fill(secret, '\0');

        if (username == null || username.isBlank()) {
            showError("Введите логин.");
            usernameField.requestFocusInWindow();
            return;
        }
        if (password.isEmpty()) {
            showError("Введите пароль.");
            passwordField.requestFocusInWindow();
            return;
        }

        clearError();
        busy = true;
        setInputsEnabled(false);

        Dialogs.runAsync(
                this,
                loginButton,
                null,
                "Выполняется вход…",
                () -> authRepo.authenticate(username.trim(), password),
                session -> {
                    busy = false;
                    passwordField.setText("");
                    setInputsEnabled(true);
                    onAuthenticated.accept(session);
                },
                error -> {
                    busy = false;
                    passwordField.setText("");
                    setInputsEnabled(true);
                    showError(ErrorTranslator.translate(error));
                    passwordField.requestFocusInWindow();
                }
        );
    }

    private void submitRegister() {
        if (busy) {
            return;
        }
        String username = regUsernameField.getText();
        String fullName = regFullNameField.getText();
        char[] p1 = regPasswordField.getPassword();
        char[] p2 = regConfirmField.getPassword();
        String password = new String(p1);
        String confirm = new String(p2);
        Arrays.fill(p1, '\0');
        Arrays.fill(p2, '\0');

        try {
            ErrorTranslator.validateUsername(username);
            ErrorTranslator.requireNonBlankMaxLength(fullName, 100, "ФИО");
            ErrorTranslator.validatePasswordPolicy(password);
        } catch (ErrorTranslator.ValidationException vex) {
            showError(vex.getMessage());
            return;
        }

        if (!password.equals(confirm)) {
            showError("Пароли не совпадают. Проверьте подтверждение пароля.");
            regConfirmField.requestFocusInWindow();
            return;
        }

        clearError();
        busy = true;
        setInputsEnabled(false);

        Dialogs.runAsync(
                this,
                registerButton,
                null,
                "Создание учётной записи…",
                () -> authRepo.register(username.trim(), password, fullName.trim()),
                session -> {
                    busy = false;
                    regPasswordField.setText("");
                    regConfirmField.setText("");
                    setInputsEnabled(true);
                    onAuthenticated.accept(session);
                },
                error -> {
                    busy = false;
                    setInputsEnabled(true);
                    showError(ErrorTranslator.translate(error));
                }
        );
    }

    private void refreshPolicy() {
        char[] chars = regPasswordField.getPassword();
        String value = new String(chars);
        Arrays.fill(chars, '\0');
        updatePolicyIndicator(value);
    }

    private void updatePolicyIndicator(String pwd) {
        boolean lenOk = pwd.length() >= 12 && pwd.length() <= 64;
        boolean noSpace = !pwd.isEmpty() && !pwd.matches(".*\\s.*");
        boolean upper = pwd.matches(".*[A-Z].*");
        boolean lower = pwd.matches(".*[a-z].*");
        boolean digit = pwd.matches(".*[0-9].*");
        boolean special = pwd.matches(".*[!@#$%^&*()\\-_+=].*");

        String html = "<html><body style='width:380px'>"
                + badge(lenOk, "12–64 знаков") + " &nbsp; "
                + badge(noSpace, "без пробелов") + " &nbsp; "
                + badge(upper, "A–Z") + " &nbsp; "
                + badge(lower, "a–z") + " &nbsp; "
                + badge(digit, "0–9") + " &nbsp; "
                + badge(special, "спецсимвол")
                + "<br><span style='color:#94A3B8'>Новому пользователю назначается роль «Наблюдатель»; расширенный доступ выдаёт администратор.</span>"
                + "</body></html>";
        policyHintLabel.setText(html);
    }

    private static String badge(boolean ok, String label) {
        String color = ok ? "#34D399" : "#94A3B8";
        String mark = ok ? "✓" : "•";
        return "<span style='color:" + color + ";font-weight:bold'>" + mark + " " + label + "</span>";
    }

    private static void addField(JPanel container, String caption, JTextField field) {
        JLabel lbl = DesktopStyle.label(caption, 12, Font.BOLD, DesktopStyle.TEXT_PRIMARY);
        lbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        field.setPreferredSize(new Dimension(380, 36));
        container.add(lbl);
        container.add(Box.createVerticalStrut(4));
        container.add(field);
    }

    private static JButton createModeTabButton(String title) {
        JButton btn = new JButton(title) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                boolean active = Boolean.TRUE.equals(getClientProperty("tabActive"));
                g2.setColor(active ? DesktopStyle.BG_HEADER_SOFT : DesktopStyle.BG_APP);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                if (active) {
                    g2.setColor(DesktopStyle.ACCENT_PRIMARY);
                    g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                }
                g2.dispose();
                super.paintComponent(g);
            }
        };
        btn.setContentAreaFilled(false);
        btn.setOpaque(false);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setFont(DesktopStyle.boldFont(13));
        return btn;
    }

    private static void styleModeButton(JButton btn, boolean active) {
        btn.putClientProperty("tabActive", active);
        btn.setForeground(active ? DesktopStyle.ACCENT_TEXT_SOFT : DesktopStyle.TEXT_MUTED);
        btn.repaint();
    }

    private void setInputsEnabled(boolean enabled) {
        usernameField.setEnabled(enabled);
        passwordField.setEnabled(enabled);
        loginButton.setEnabled(enabled);
        regUsernameField.setEnabled(enabled);
        regFullNameField.setEnabled(enabled);
        regPasswordField.setEnabled(enabled);
        regConfirmField.setEnabled(enabled);
        registerButton.setEnabled(enabled);
        tabLoginBtn.setEnabled(enabled);
        tabRegisterBtn.setEnabled(enabled);
    }

    private void showError(String message) {
        String safe = (message == null || message.isBlank())
                ? "Не удалось выполнить операцию. Проверьте введённые данные."
                : message;
        errorBanner.setText("<html><body style='width:370px'>" + escapeHtml(safe) + "</body></html>");
        errorBanner.setVisible(true);
        revalidate();
        repaint();
    }

    private void clearError() {
        errorBanner.setText("");
        errorBanner.setVisible(false);
    }

    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
