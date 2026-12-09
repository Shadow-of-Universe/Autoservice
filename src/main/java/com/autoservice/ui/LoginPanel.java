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
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Экран входа сотрудника в информационную систему автосервиса.
 */
public class LoginPanel extends JPanel {

    private final AuthRepository authRepo;
    private final Consumer<UserSession> onAuthenticated;

    private final JTextField usernameField;
    private final JPasswordField passwordField;
    private final JButton loginButton;
    private final JLabel errorBanner;
    private boolean authenticating;

    public LoginPanel(AuthRepository authRepo, Consumer<UserSession> onAuthenticated) {
        this.authRepo = Objects.requireNonNull(authRepo, "authRepo");
        this.onAuthenticated = Objects.requireNonNull(onAuthenticated, "onAuthenticated");

        setLayout(new GridLayout(1, 2));
        setBackground(DesktopStyle.BG_APP);

        // Левая фирменная панель
        JPanel brandPanel = new JPanel(new GridBagLayout());
        brandPanel.setBackground(DesktopStyle.BG_SIDEBAR);
        brandPanel.setBorder(BorderFactory.createEmptyBorder(36, 40, 36, 40));

        JPanel brandContent = new JPanel();
        brandContent.setOpaque(false);
        brandContent.setLayout(new BoxLayout(brandContent, BoxLayout.Y_AXIS));

        JLabel title = DesktopStyle.label("Автосервис", 34, Font.BOLD, Color.WHITE);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel subtitle = DesktopStyle.label(
                "Рабочее место сотрудника",
                18,
                Font.BOLD,
                DesktopStyle.SIDEBAR_TEXT
        );
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel summary = new JLabel(
                "<html><body style='width:340px;color:#BCCBE4;'>"
                        + "Оформление заказов на ремонт и обслуживание, учёт клиентов и автомобилей, "
                        + "контроль остатков склада и формирование отчётности."
                        + "</body></html>"
        );
        summary.setFont(DesktopStyle.regularFont(14));
        summary.setAlignmentX(Component.LEFT_ALIGNMENT);

        brandContent.add(title);
        brandContent.add(Box.createVerticalStrut(8));
        brandContent.add(subtitle);
        brandContent.add(Box.createVerticalStrut(18));
        brandContent.add(summary);
        brandPanel.add(brandContent);

        // Правая панель с карточкой входа
        JPanel rightPanel = new JPanel(new GridBagLayout());
        rightPanel.setBackground(DesktopStyle.BG_APP);
        rightPanel.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));

        JPanel card = DesktopStyle.createCard(new BorderLayout(0, 18), 28);
        card.setPreferredSize(new Dimension(420, 410));

        JPanel headerPanel = new JPanel();
        headerPanel.setOpaque(false);
        headerPanel.setLayout(new BoxLayout(headerPanel, BoxLayout.Y_AXIS));
        JLabel loginHeading = DesktopStyle.label("Вход в систему", 25, Font.BOLD, DesktopStyle.TEXT_PRIMARY);
        loginHeading.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel loginHint = DesktopStyle.subtitleLabel("Введите логин и пароль сотрудника автосервиса.");
        loginHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        headerPanel.add(loginHeading);
        headerPanel.add(Box.createVerticalStrut(6));
        headerPanel.add(loginHint);
        card.add(headerPanel, BorderLayout.NORTH);

        usernameField = new JTextField(22);
        passwordField = new JPasswordField(22);
        DesktopStyle.styleInput(usernameField);
        DesktopStyle.styleInput(passwordField);
        usernameField.setPreferredSize(new Dimension(340, 38));
        passwordField.setPreferredSize(new Dimension(340, 38));

        errorBanner = new JLabel();
        errorBanner.setVisible(false);
        errorBanner.setOpaque(true);
        errorBanner.setBackground(DesktopStyle.DANGER_LIGHT);
        errorBanner.setForeground(DesktopStyle.DANGER);
        errorBanner.setFont(DesktopStyle.boldFont(12));
        errorBanner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0xE8B4B7)),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)
        ));

        JPanel fieldsPanel = new JPanel();
        fieldsPanel.setOpaque(false);
        fieldsPanel.setLayout(new BoxLayout(fieldsPanel, BoxLayout.Y_AXIS));

        JLabel userLabel = DesktopStyle.label("Логин", 13, Font.BOLD, DesktopStyle.TEXT_PRIMARY);
        userLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        usernameField.setAlignmentX(Component.LEFT_ALIGNMENT);
        usernameField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));

        JLabel passLabel = DesktopStyle.label("Пароль", 13, Font.BOLD, DesktopStyle.TEXT_PRIMARY);
        passLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        passwordField.setAlignmentX(Component.LEFT_ALIGNMENT);
        passwordField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));

        errorBanner.setAlignmentX(Component.LEFT_ALIGNMENT);
        errorBanner.setMaximumSize(new Dimension(Integer.MAX_VALUE, 84));

        fieldsPanel.add(userLabel);
        fieldsPanel.add(Box.createVerticalStrut(5));
        fieldsPanel.add(usernameField);
        fieldsPanel.add(Box.createVerticalStrut(14));
        fieldsPanel.add(passLabel);
        fieldsPanel.add(Box.createVerticalStrut(5));
        fieldsPanel.add(passwordField);
        fieldsPanel.add(Box.createVerticalStrut(14));
        fieldsPanel.add(errorBanner);

        card.add(fieldsPanel, BorderLayout.CENTER);

        loginButton = DesktopStyle.primaryButton("Войти");
        loginButton.setPreferredSize(new Dimension(340, 42));
        card.add(loginButton, BorderLayout.SOUTH);

        rightPanel.add(card);

        add(brandPanel);
        add(rightPanel);

        loginButton.addActionListener(e -> submitLogin());
        usernameField.addActionListener(e -> submitLogin());
        passwordField.addActionListener(e -> submitLogin());
    }

    public JButton getLoginButton() {
        return loginButton;
    }

    public void resetFields() {
        usernameField.setText("");
        passwordField.setText("");
        clearError();
        setInputsEnabled(true);
    }

    public void focusUsername() {
        SwingUtilities.invokeLater(usernameField::requestFocusInWindow);
    }

    private void submitLogin() {
        if (authenticating) {
            return;
        }

        String username = usernameField.getText();
        char[] secret = passwordField.getPassword();
        String password = new String(secret);
        Arrays.fill(secret, '\0');

        if (username == null || username.isBlank()) {
            showError("Введите логин сотрудника.");
            usernameField.requestFocusInWindow();
            return;
        }
        if (password.isEmpty()) {
            showError("Введите пароль.");
            passwordField.requestFocusInWindow();
            return;
        }

        clearError();
        authenticating = true;
        setInputsEnabled(false);

        Dialogs.runAsync(
                this,
                loginButton,
                null,
                "Выполняется вход…",
                () -> authRepo.authenticate(username.trim(), password),
                session -> {
                    authenticating = false;
                    passwordField.setText("");
                    setInputsEnabled(true);
                    onAuthenticated.accept(session);
                },
                error -> {
                    authenticating = false;
                    passwordField.setText("");
                    setInputsEnabled(true);
                    showError(ErrorTranslator.translate(error));
                    passwordField.requestFocusInWindow();
                }
        );
    }

    private void setInputsEnabled(boolean enabled) {
        usernameField.setEnabled(enabled);
        passwordField.setEnabled(enabled);
        loginButton.setEnabled(enabled);
    }

    private void showError(String message) {
        String safe = (message == null || message.isBlank())
                ? "Не удалось выполнить вход. Проверьте логин и пароль."
                : message;
        errorBanner.setText("<html><body style='width:315px'>" + escapeHtml(safe) + "</body></html>");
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
