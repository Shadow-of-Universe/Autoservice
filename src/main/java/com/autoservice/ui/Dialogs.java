package com.autoservice.ui;

import com.autoservice.db.AuthRepository;
import com.autoservice.db.ErrorTranslator;
import com.autoservice.model.UserSession;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsConfiguration;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Диалоговые окна, формы ввода и безопасное фоновое выполнение операций вне потока интерфейса.
 */
public final class Dialogs {

    public static final String PASSWORD_POLICY_HINT =
            "Длина 12–64 символа, без пробелов, заглавная и строчная латинские буквы, цифра и спецсимвол !@#$%^&*()-_+=";

    private Dialogs() {
    }

    // -------------------------------------------------------------------------
    // Асинхронное выполнение фоновых задач (SwingWorker)
    // -------------------------------------------------------------------------

    public static <T> void runAsync(
            Component owner,
            String busyText,
            Callable<T> task,
            Consumer<T> onSuccess
    ) {
        runAsync(owner, null, null, busyText, task, onSuccess, null);
    }

    public static <T> void runAsync(
            Component owner,
            Component trigger,
            Consumer<String> statusConsumer,
            String busyText,
            Callable<T> task,
            Consumer<T> onSuccess
    ) {
        runAsync(owner, trigger, statusConsumer, busyText, task, onSuccess, null);
    }

    public static <T> void runAsync(
            Component owner,
            Component trigger,
            Consumer<String> statusConsumer,
            String busyText,
            Callable<T> task,
            Consumer<T> onSuccess,
            Consumer<Throwable> onError
    ) {
        Objects.requireNonNull(task, "task");

        final Window ownerWindow = resolveWindow(owner);
        final Cursor previousCursor = ownerWindow != null ? ownerWindow.getCursor() : null;
        final boolean triggerWasEnabled = trigger != null && trigger.isEnabled();

        if (trigger != null) {
            trigger.setEnabled(false);
        }
        if (ownerWindow != null) {
            ownerWindow.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        }
        if (statusConsumer != null && busyText != null && !busyText.isBlank()) {
            statusConsumer.accept(busyText);
        }

        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return task.call();
            }

            @Override
            protected void done() {
                if (ownerWindow != null) {
                    ownerWindow.setCursor(previousCursor != null ? previousCursor : Cursor.getDefaultCursor());
                }
                if (trigger != null) {
                    trigger.setEnabled(triggerWasEnabled);
                }
                try {
                    T result = get();
                    if (statusConsumer != null) {
                        statusConsumer.accept(" ");
                    }
                    if (onSuccess != null) {
                        onSuccess.accept(result);
                    }
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    if (statusConsumer != null) {
                        statusConsumer.accept("Операция не выполнена.");
                    }
                    if (onError != null) {
                        onError.accept(cause);
                    } else {
                        showError(owner, cause);
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    if (statusConsumer != null) {
                        statusConsumer.accept("Операция прервана.");
                    }
                }
            }
        }.execute();
    }

    public static void runAsync(
            Component owner,
            String busyText,
            Runnable task,
            Runnable onSuccess
    ) {
        runAsync(owner, null, null, busyText, task, onSuccess);
    }

    public static void runAsync(
            Component owner,
            Component trigger,
            Consumer<String> statusConsumer,
            String busyText,
            Runnable task,
            Runnable onSuccess
    ) {
        Objects.requireNonNull(task, "task");
        runAsync(owner, trigger, statusConsumer, busyText, () -> {
            task.run();
            return null;
        }, ignored -> {
            if (onSuccess != null) {
                onSuccess.run();
            }
        }, null);
    }

    // -------------------------------------------------------------------------
    // Стандартные русскоязычные уведомления и подтверждения
    // -------------------------------------------------------------------------

    public static void showInfo(Component parent, String title, String message) {
        showNotice(parent, title, message, "OptionPane.informationIcon");
    }

    public static void showWarning(Component parent, String title, String message) {
        showNotice(parent, title, message, "OptionPane.warningIcon");
    }

    public static void showError(Component parent, Throwable error) {
        showErrorMessage(parent, "Ошибка", ErrorTranslator.translate(error));
    }

    public static void showErrorMessage(Component parent, String title, String message) {
        String safeTitle = (title == null || title.isBlank()) ? "Ошибка" : title;
        String safeMessage = (message == null || message.isBlank())
                ? "Не удалось выполнить операцию. Проверьте данные и повторите попытку."
                : message;
        showNotice(parent, safeTitle, safeMessage, "OptionPane.errorIcon");
    }

    public static void showText(Component parent, String title, String text) {
        Window owner = resolveWindow(parent);
        JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setMinimumSize(new Dimension(560, 380));

        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(DesktopStyle.BG_APP);
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));

        JTextArea area = new JTextArea(text == null ? "" : text, 18, 66);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(DesktopStyle.regularFont(13));
        area.setBackground(DesktopStyle.BG_CARD);
        area.setForeground(DesktopStyle.TEXT_PRIMARY);
        area.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        area.setCaretPosition(0);

        root.add(DesktopStyle.wrapScroll(area), BorderLayout.CENTER);

        JButton closeBtn = DesktopStyle.primaryButton("Закрыть");
        closeBtn.addActionListener(e -> dialog.dispose());
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        footer.setOpaque(false);
        footer.add(closeBtn);
        root.add(footer, BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.getRootPane().setDefaultButton(closeBtn);
        registerEscape(dialog, dialog::dispose);
        dialog.pack();
        fitAndCenter(dialog, parent);
        dialog.setVisible(true);
    }

    public static boolean confirm(Component parent, String title, String question) {
        return showConfirmDialog(parent, title, question, false);
    }

    public static boolean confirmDanger(Component parent, String title, String question) {
        return showConfirmDialog(parent, title, question, true);
    }

    private static boolean showConfirmDialog(Component parent, String title, String question, boolean danger) {
        Window owner = resolveWindow(parent);
        JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setResizable(false);

        final boolean[] accepted = {false};

        JPanel root = new JPanel(new BorderLayout(0, 16));
        root.setBackground(DesktopStyle.BG_APP);
        root.setBorder(BorderFactory.createEmptyBorder(18, 20, 16, 20));

        JPanel body = new JPanel(new BorderLayout(14, 0));
        body.setOpaque(false);
        JLabel icon = new JLabel(UIManager.getIcon(danger ? "OptionPane.warningIcon" : "OptionPane.questionIcon"));
        icon.setVerticalAlignment(SwingConstants.TOP);
        body.add(icon, BorderLayout.WEST);

        JScrollPane messagePane = buildWrappedMessage(dialog, question, icon);
        body.add(messagePane, BorderLayout.CENTER);
        root.add(body, BorderLayout.CENTER);

        JButton yesBtn = danger ? DesktopStyle.dangerButton("Да") : DesktopStyle.primaryButton("Да");
        JButton noBtn = DesktopStyle.secondaryButton("Нет");
        yesBtn.addActionListener(e -> {
            accepted[0] = true;
            dialog.dispose();
        });
        noBtn.addActionListener(e -> dialog.dispose());

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(noBtn);
        actions.add(yesBtn);
        root.add(actions, BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.getRootPane().setDefaultButton(danger ? noBtn : yesBtn);
        registerEscape(dialog, dialog::dispose);
        dialog.pack();
        fitAndCenter(dialog, parent);
        dialog.setVisible(true);
        return accepted[0];
    }

    private static void showNotice(Component parent, String title, String message, String iconKey) {
        Window owner = resolveWindow(parent);
        JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setResizable(false);

        JPanel root = new JPanel(new BorderLayout(0, 16));
        root.setBackground(DesktopStyle.BG_APP);
        root.setBorder(BorderFactory.createEmptyBorder(18, 20, 16, 20));

        JPanel body = new JPanel(new BorderLayout(14, 0));
        body.setOpaque(false);
        JLabel icon = new JLabel(UIManager.getIcon(iconKey));
        icon.setVerticalAlignment(SwingConstants.TOP);
        body.add(icon, BorderLayout.WEST);

        body.add(buildWrappedMessage(dialog, message, icon), BorderLayout.CENTER);
        root.add(body, BorderLayout.CENTER);

        JButton okBtn = DesktopStyle.primaryButton("ОК");
        okBtn.addActionListener(e -> dialog.dispose());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        actions.setOpaque(false);
        actions.add(okBtn);
        root.add(actions, BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.getRootPane().setDefaultButton(okBtn);
        registerEscape(dialog, dialog::dispose);
        dialog.pack();
        fitAndCenter(dialog, parent);
        dialog.setVisible(true);
    }

    // -------------------------------------------------------------------------
    // Модальные формы и диалог смены пароля
    // -------------------------------------------------------------------------

    public static boolean showFormDialog(
            Component parent,
            String title,
            JPanel formPanel,
            Supplier<String> validator
    ) {
        return showFormDialog(parent, title, "Сохранить", formPanel, validator);
    }

    public static boolean showFormDialog(
            Component parent,
            String title,
            String saveButtonText,
            JPanel formPanel,
            Supplier<String> validator
    ) {
        Objects.requireNonNull(formPanel, "formPanel");
        Window owner = resolveWindow(parent);
        JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setResizable(true);

        final boolean[] saved = {false};

        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(DesktopStyle.BG_APP);
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));

        JLabel errorBanner = createInlineErrorLabel();

        JPanel centerPanel = DesktopStyle.createCard(new BorderLayout(0, 10), 14);
        centerPanel.add(formPanel, BorderLayout.CENTER);
        centerPanel.add(errorBanner, BorderLayout.SOUTH);
        root.add(centerPanel, BorderLayout.CENTER);

        JButton saveBtn = DesktopStyle.primaryButton(
                (saveButtonText == null || saveButtonText.isBlank()) ? "Сохранить" : saveButtonText
        );
        JButton cancelBtn = DesktopStyle.secondaryButton("Отмена");

        saveBtn.addActionListener(e -> {
            if (validator != null) {
                String validationError = validator.get();
                if (validationError != null && !validationError.isBlank()) {
                    showInlineError(errorBanner, validationError);
                    dialog.pack();
                    fitAndCenter(dialog, parent);
                    return;
                }
            }
            saved[0] = true;
            dialog.dispose();
        });
        cancelBtn.addActionListener(e -> dialog.dispose());

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);
        footer.add(cancelBtn);
        footer.add(saveBtn);
        root.add(footer, BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.getRootPane().setDefaultButton(saveBtn);
        registerEscape(dialog, dialog::dispose);
        dialog.pack();
        dialog.setMinimumSize(new Dimension(Math.max(440, dialog.getWidth()), dialog.getHeight()));
        fitAndCenter(dialog, parent);
        dialog.setVisible(true);
        return saved[0];
    }

    public static boolean showChangePasswordDialog(
            Component parent,
            AuthRepository authRepo,
            UserSession session
    ) {
        return showChangePasswordDialog(parent, authRepo, session, null);
    }

    public static boolean showChangePasswordDialog(
            Component parent,
            AuthRepository authRepo,
            UserSession session,
            Runnable onSuccess
    ) {
        Objects.requireNonNull(authRepo, "authRepo");
        Objects.requireNonNull(session, "session");

        Window owner = resolveWindow(parent);
        JDialog dialog = new JDialog(owner, "Смена пароля", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setResizable(false);

        final boolean[] changed = {false};
        final boolean[] inProgress = {false};

        JPasswordField currentField = new JPasswordField(24);
        JPasswordField newField = new JPasswordField(24);
        JPasswordField confirmField = new JPasswordField(24);
        DesktopStyle.styleInput(currentField);
        DesktopStyle.styleInput(newField);
        DesktopStyle.styleInput(confirmField);

        JPanel form = createFormPanel();
        addFormRow(form, 0, "Текущий пароль", currentField);
        addFormRow(form, 1, "Новый пароль", newField);
        addFormRow(form, 2, "Подтверждение пароля", confirmField);

        JLabel policyLabel = new JLabel(
                "<html><body style='width:380px;color:#52627A;'>"
                        + "<b>Требования к паролю:</b><br>"
                        + PASSWORD_POLICY_HINT
                        + "</body></html>"
        );
        policyLabel.setFont(DesktopStyle.regularFont(12));
        policyLabel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(DesktopStyle.BORDER),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)
        ));
        policyLabel.setOpaque(true);
        policyLabel.setBackground(DesktopStyle.BG_HEADER_SOFT);

        JLabel errorBanner = createInlineErrorLabel();

        JPanel card = DesktopStyle.createCard(new BorderLayout(0, 12), 16);
        card.add(policyLabel, BorderLayout.NORTH);
        card.add(form, BorderLayout.CENTER);
        card.add(errorBanner, BorderLayout.SOUTH);

        JButton saveBtn = DesktopStyle.primaryButton("Изменить пароль");
        JButton cancelBtn = DesktopStyle.secondaryButton("Отмена");

        Runnable clearFields = () -> {
            currentField.setText("");
            newField.setText("");
            confirmField.setText("");
        };

        cancelBtn.addActionListener(e -> {
            if (!inProgress[0]) {
                clearFields.run();
                dialog.dispose();
            }
        });

        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (!inProgress[0]) {
                    clearFields.run();
                    dialog.dispose();
                }
            }
        });

        saveBtn.addActionListener(e -> {
            if (inProgress[0]) {
                return;
            }

            char[] oldChars = currentField.getPassword();
            char[] newChars = newField.getPassword();
            char[] confirmChars = confirmField.getPassword();

            String oldPwd = new String(oldChars);
            String newPwd = new String(newChars);

            boolean matches = Arrays.equals(newChars, confirmChars);
            Arrays.fill(oldChars, '\0');
            Arrays.fill(newChars, '\0');
            Arrays.fill(confirmChars, '\0');

            if (oldPwd.isEmpty()) {
                showInlineError(errorBanner, "Поле «Текущий пароль» обязательно для заполнения.");
                currentField.requestFocusInWindow();
                dialog.pack();
                return;
            }
            if (!matches) {
                showInlineError(errorBanner, "Новый пароль и его подтверждение не совпадают.");
                confirmField.requestFocusInWindow();
                dialog.pack();
                return;
            }

            try {
                ErrorTranslator.validatePasswordPolicy(newPwd);
            } catch (ErrorTranslator.ValidationException ex) {
                showInlineError(errorBanner, ex.getMessage());
                newField.requestFocusInWindow();
                dialog.pack();
                return;
            }

            errorBanner.setVisible(false);
            inProgress[0] = true;
            cancelBtn.setEnabled(false);

            runAsync(
                    dialog,
                    saveBtn,
                    null,
                    "Сохранение пароля…",
                    () -> {
                        authRepo.changeOwnPassword(session, oldPwd, newPwd);
                        return null;
                    },
                    ignored -> {
                        inProgress[0] = false;
                        cancelBtn.setEnabled(true);
                        clearFields.run();
                        changed[0] = true;
                        dialog.dispose();
                        showInfo(parent, "Смена пароля", "Пароль учётной записи успешно изменён.");
                        if (onSuccess != null) {
                            onSuccess.run();
                        }
                    },
                    err -> {
                        inProgress[0] = false;
                        cancelBtn.setEnabled(true);
                        showInlineError(errorBanner, ErrorTranslator.translate(err));
                        dialog.pack();
                    }
            );
        });

        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(DesktopStyle.BG_APP);
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        root.add(card, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);
        footer.add(cancelBtn);
        footer.add(saveBtn);
        root.add(footer, BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.getRootPane().setDefaultButton(saveBtn);
        registerEscape(dialog, () -> {
            if (!inProgress[0]) {
                clearFields.run();
                dialog.dispose();
            }
        });
        dialog.pack();
        fitAndCenter(dialog, parent);
        SwingUtilities.invokeLater(currentField::requestFocusInWindow);
        dialog.setVisible(true);
        return changed[0];
    }

    // -------------------------------------------------------------------------
    // Помощники построения форм
    // -------------------------------------------------------------------------

    public static JPanel createFormPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        return panel;
    }

    public static JLabel addFormRow(JPanel form, int row, String label, JComponent field) {
        return addFormRow(form, row, label, field, null);
    }

    public static JLabel addFormRow(JPanel form, int row, String label, JComponent field, String hint) {
        GridBagConstraints labelConstraints = new GridBagConstraints();
        labelConstraints.gridx = 0;
        labelConstraints.gridy = row;
        labelConstraints.anchor = GridBagConstraints.NORTHWEST;
        labelConstraints.insets = new Insets(6, 4, 6, 12);

        JLabel fieldLabel = new JLabel(label);
        fieldLabel.setFont(DesktopStyle.boldFont(13));
        fieldLabel.setForeground(DesktopStyle.TEXT_PRIMARY);
        form.add(fieldLabel, labelConstraints);

        GridBagConstraints fieldConstraints = new GridBagConstraints();
        fieldConstraints.gridx = 1;
        fieldConstraints.gridy = row;
        fieldConstraints.weightx = 1.0;
        fieldConstraints.fill = GridBagConstraints.HORIZONTAL;
        fieldConstraints.insets = new Insets(4, 0, 4, 4);

        if (hint != null && !hint.isBlank()) {
            JPanel stack = new JPanel(new BorderLayout(0, 3));
            stack.setOpaque(false);
            stack.add(field, BorderLayout.CENTER);
            JLabel hintLabel = DesktopStyle.label(hint, 11, Font.PLAIN, DesktopStyle.TEXT_MUTED);
            stack.add(hintLabel, BorderLayout.SOUTH);
            form.add(stack, fieldConstraints);
        } else {
            form.add(field, fieldConstraints);
        }

        return fieldLabel;
    }

    public static JTextField createMaxLenField(int maxLen, String initial) {
        JTextField field = new JTextField(24);
        DesktopStyle.styleInput(field);
        applyMaxLengthFilter(field, maxLen);
        if (initial != null) {
            field.setText(initial.length() > maxLen ? initial.substring(0, maxLen) : initial);
        }
        return field;
    }

    public static JTextArea textArea(int rows, int cols, String initial) {
        return textArea(rows, cols, 0, initial);
    }

    public static JTextArea textArea(int rows, int cols, int maxLen, String initial) {
        JTextArea area = new JTextArea(rows, cols);
        area.setFont(DesktopStyle.regularFont(14));
        area.setForeground(DesktopStyle.TEXT_PRIMARY);
        area.setBackground(DesktopStyle.BG_CARD);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        if (maxLen > 0) {
            applyMaxLengthFilter(area, maxLen);
            if (initial != null) {
                area.setText(initial.length() > maxLen ? initial.substring(0, maxLen) : initial);
            }
        } else if (initial != null) {
            area.setText(initial);
        }
        return area;
    }

    public static JScrollPane wrapTextArea(JTextArea area) {
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(DesktopStyle.BORDER));
        scroll.getViewport().setBackground(DesktopStyle.BG_CARD);
        return scroll;
    }

    private static void applyMaxLengthFilter(javax.swing.text.JTextComponent component, int maxLen) {
        if (maxLen <= 0) {
            return;
        }
        ((AbstractDocument) component.getDocument()).setDocumentFilter(new DocumentFilter() {
            @Override
            public void insertString(FilterBypass fb, int offset, String string, AttributeSet attr)
                    throws BadLocationException {
                if (string == null) {
                    return;
                }
                int currentLen = fb.getDocument().getLength();
                int available = maxLen - currentLen;
                if (available > 0) {
                    String clipped = string.length() > available ? string.substring(0, available) : string;
                    super.insertString(fb, offset, clipped, attr);
                }
            }

            @Override
            public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs)
                    throws BadLocationException {
                if (text == null) {
                    super.replace(fb, offset, length, null, attrs);
                    return;
                }
                int currentLen = fb.getDocument().getLength();
                int available = maxLen - (currentLen - length);
                if (available <= 0) {
                    return;
                }
                String clipped = text.length() > available ? text.substring(0, available) : text;
                super.replace(fb, offset, length, clipped, attrs);
            }
        });
    }

    // -------------------------------------------------------------------------
    // Внутренние вспомогательные методы
    // -------------------------------------------------------------------------

    private static JLabel createInlineErrorLabel() {
        JLabel label = new JLabel();
        label.setVisible(false);
        label.setOpaque(true);
        label.setBackground(DesktopStyle.DANGER_LIGHT);
        label.setForeground(DesktopStyle.DANGER);
        label.setFont(DesktopStyle.boldFont(12));
        label.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new ColorWithAlpha(DesktopStyle.DANGER, 90)),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)
        ));
        return label;
    }

    private static void showInlineError(JLabel errorBanner, String message) {
        errorBanner.setText("<html><body style='width:370px'>" + escapeHtml(message) + "</body></html>");
        errorBanner.setVisible(true);
    }

    private static JScrollPane buildWrappedMessage(JDialog dialog, String message, JLabel icon) {
        Rectangle usable = getUsableBounds(dialog);

        JTextArea area = new JTextArea(message == null ? "" : message);
        area.setFont(DesktopStyle.regularFont(14));
        area.setForeground(DesktopStyle.TEXT_PRIMARY);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(false);
        area.setOpaque(false);
        area.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));

        JScrollPane scroll = new JScrollPane(
                area,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
        );
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setViewportBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);

        int iconWidth = icon != null ? icon.getPreferredSize().width : 0;
        int messageWidth = Math.min(460, Math.max(260, usable.width - 120 - iconWidth));
        int maxHeight = Math.min(360, Math.max(160, usable.height / 2));
        area.setSize(messageWidth, Short.MAX_VALUE);
        int preferredHeight = area.getPreferredSize().height;
        if (preferredHeight > maxHeight) {
            messageWidth += scroll.getVerticalScrollBar().getPreferredSize().width;
        }
        scroll.setPreferredSize(new Dimension(messageWidth, Math.min(preferredHeight + 6, maxHeight)));
        area.setCaretPosition(0);
        return scroll;
    }

    private static Window resolveWindow(Component component) {
        if (component == null) {
            return null;
        }
        return component instanceof Window w ? w : SwingUtilities.getWindowAncestor(component);
    }

    private static void registerEscape(JDialog dialog, Runnable onEscape) {
        dialog.getRootPane().registerKeyboardAction(
                e -> onEscape.run(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );
    }

    private static Rectangle getUsableBounds(JDialog dialog) {
        GraphicsConfiguration gc = dialog.getGraphicsConfiguration();
        Rectangle bounds = new Rectangle(gc.getBounds());
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        bounds.x += insets.left;
        bounds.y += insets.top;
        bounds.width -= insets.left + insets.right;
        bounds.height -= insets.top + insets.bottom;
        return bounds;
    }

    private static void fitAndCenter(JDialog dialog, Component parent) {
        Rectangle usable = getUsableBounds(dialog);
        int maxW = Math.max(320, usable.width - 40);
        int maxH = Math.max(240, usable.height - 40);
        if (dialog.getWidth() > maxW || dialog.getHeight() > maxH) {
            dialog.setSize(Math.min(dialog.getWidth(), maxW), Math.min(dialog.getHeight(), maxH));
        }
        dialog.setLocationRelativeTo(parent);
        Point loc = dialog.getLocation();
        dialog.setLocation(
                Math.clamp(loc.x, usable.x, usable.x + Math.max(0, usable.width - dialog.getWidth())),
                Math.clamp(loc.y, usable.y, usable.y + Math.max(0, usable.height - dialog.getHeight()))
        );
    }

    private static String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    private static final class ColorWithAlpha extends java.awt.Color {
        private ColorWithAlpha(java.awt.Color base, int alpha) {
            super(base.getRed(), base.getGreen(), base.getBlue(), alpha);
        }
    }
}
