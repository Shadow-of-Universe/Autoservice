package com.autoservice.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Единая палитра, типографика, форматтеры и фабрики компонентов настольного интерфейса автосервиса.
 */
public final class DesktopStyle {

    public enum ButtonKind {
        PRIMARY,
        SECONDARY,
        SUCCESS,
        DANGER
    }

    public static final Locale RU_LOCALE = Locale.forLanguageTag("ru-RU");

    public static final Color BG_APP = new Color(0xF5F3EE);
    public static final Color BG_CARD = Color.WHITE;
    public static final Color BG_HEADER_SOFT = new Color(0xF9F6F0);
    public static final Color BG_SIDEBAR = new Color(0x1E2126);
    public static final Color BG_SIDEBAR_HOVER = new Color(0x2D323B);
    public static final Color BG_SIDEBAR_ACTIVE = new Color(0xD97706);
    public static final Color SIDEBAR_TEXT = new Color(0xF3F4F6);
    public static final Color SIDEBAR_MUTED = new Color(0xB8BDC7);

    public static final Color TEXT_PRIMARY = new Color(0x1F2328);
    public static final Color TEXT_MUTED = new Color(0x656D76);
    public static final Color BORDER = new Color(0xE4DFD5);
    public static final Color BORDER_SUBTLE = new Color(0xEFECE6);

    public static final Color ACCENT_PRIMARY = new Color(0xC96408);
    public static final Color ACCENT_PRIMARY_HOVER = new Color(0xAE5505);
    public static final Color ACCENT_PRIMARY_PRESSED = new Color(0x8E4403);
    public static final Color ACCENT_PRIMARY_LIGHT = new Color(0xFDF1E3);

    public static final Color SUCCESS = new Color(0x1E7A56);
    public static final Color SUCCESS_HOVER = new Color(0x166043);
    public static final Color SUCCESS_LIGHT = new Color(0xE7F6EF);

    public static final Color WARNING = new Color(0xA16207);
    public static final Color WARNING_LIGHT = new Color(0xFEF9C3);

    public static final Color DANGER = new Color(0xB91C1C);
    public static final Color DANGER_HOVER = new Color(0x991B1B);
    public static final Color DANGER_LIGHT = new Color(0xFEE2E2);

    public static final String FONT_FAMILY = "Segoe UI";

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd.MM.yyyy", RU_LOCALE);
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", RU_LOCALE);

    private DesktopStyle() {
    }

    /**
     * Устанавливает глобальные настройки оформления и русскоязычные подписи стандартных кнопок.
     */
    public static void install() {
        Font base = font(14, Font.PLAIN);
        for (String key : new String[]{
                "Label.font", "Button.font", "ToggleButton.font", "ComboBox.font",
                "TextField.font", "PasswordField.font", "TextArea.font",
                "Table.font", "TableHeader.font", "TabbedPane.font",
                "CheckBox.font", "RadioButton.font", "List.font",
                "MenuItem.font", "PopupMenu.font", "OptionPane.messageFont", "OptionPane.buttonFont"
        }) {
            UIManager.put(key, base);
        }

        UIManager.put("Panel.background", BG_APP);
        UIManager.put("Label.foreground", TEXT_PRIMARY);
        UIManager.put("TextField.background", BG_CARD);
        UIManager.put("TextField.foreground", TEXT_PRIMARY);
        UIManager.put("PasswordField.background", BG_CARD);
        UIManager.put("PasswordField.foreground", TEXT_PRIMARY);
        UIManager.put("TextArea.background", BG_CARD);
        UIManager.put("TextArea.foreground", TEXT_PRIMARY);
        UIManager.put("ComboBox.background", BG_CARD);
        UIManager.put("ComboBox.foreground", TEXT_PRIMARY);
        UIManager.put("Table.background", BG_CARD);
        UIManager.put("Table.foreground", TEXT_PRIMARY);
        UIManager.put("Table.selectionBackground", ACCENT_PRIMARY_LIGHT);
        UIManager.put("Table.selectionForeground", TEXT_PRIMARY);
        UIManager.put("Table.gridColor", BORDER_SUBTLE);
        UIManager.put("TabbedPane.background", BG_APP);
        UIManager.put("TabbedPane.contentAreaColor", BG_CARD);
        UIManager.put("OptionPane.background", BG_APP);
        UIManager.put("OptionPane.messageForeground", TEXT_PRIMARY);

        UIManager.put("OptionPane.yesButtonText", "Да");
        UIManager.put("OptionPane.noButtonText", "Нет");
        UIManager.put("OptionPane.cancelButtonText", "Отмена");
        UIManager.put("OptionPane.okButtonText", "ОК");
    }

    public static Font font(int size, int style) {
        return new Font(FONT_FAMILY, style, size);
    }

    public static Font regularFont(int size) {
        return font(size, Font.PLAIN);
    }

    public static Font boldFont(int size) {
        return font(size, Font.BOLD);
    }

    public static JLabel label(String text, int size, int style, Color color) {
        JLabel lbl = new JLabel(text);
        lbl.setFont(font(size, style));
        lbl.setForeground(color);
        return lbl;
    }

    public static JLabel titleLabel(String text) {
        return label(text, 24, Font.BOLD, TEXT_PRIMARY);
    }

    public static JLabel sectionLabel(String text) {
        return label(text, 16, Font.BOLD, TEXT_PRIMARY);
    }

    public static JLabel subtitleLabel(String text) {
        return label(text, 13, Font.PLAIN, TEXT_MUTED);
    }

    public static JButton primaryButton(String text) {
        return button(text, ButtonKind.PRIMARY);
    }

    public static JButton secondaryButton(String text) {
        return button(text, ButtonKind.SECONDARY);
    }

    public static JButton successButton(String text) {
        return button(text, ButtonKind.SUCCESS);
    }

    public static JButton dangerButton(String text) {
        return button(text, ButtonKind.DANGER);
    }

    public static JButton button(String text, ButtonKind kind) {
        JButton btn = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                Color fill;
                Color stroke;
                boolean filled = kind != ButtonKind.SECONDARY;

                if (!isEnabled()) {
                    fill = new Color(0xEDF0F5);
                    stroke = BORDER;
                } else {
                    switch (kind) {
                        case PRIMARY -> {
                            if (getModel().isPressed()) {
                                fill = ACCENT_PRIMARY_PRESSED;
                            } else if (getModel().isRollover()) {
                                fill = ACCENT_PRIMARY_HOVER;
                            } else {
                                fill = ACCENT_PRIMARY;
                            }
                            stroke = hasFocus() ? TEXT_PRIMARY : fill;
                        }
                        case SUCCESS -> {
                            if (getModel().isPressed()) {
                                fill = new Color(0x0D4D37);
                            } else if (getModel().isRollover()) {
                                fill = SUCCESS_HOVER;
                            } else {
                                fill = SUCCESS;
                            }
                            stroke = hasFocus() ? TEXT_PRIMARY : fill;
                        }
                        case DANGER -> {
                            if (getModel().isPressed()) {
                                fill = new Color(0x752126);
                            } else if (getModel().isRollover()) {
                                fill = DANGER_HOVER;
                            } else {
                                fill = DANGER;
                            }
                            stroke = hasFocus() ? TEXT_PRIMARY : fill;
                        }
                        default -> {
                            if (getModel().isPressed()) {
                                fill = new Color(0xF6E4CE);
                            } else if (getModel().isRollover()) {
                                fill = ACCENT_PRIMARY_LIGHT;
                            } else {
                                fill = BG_CARD;
                            }
                            stroke = hasFocus() ? ACCENT_PRIMARY : BORDER;
                        }
                    }
                }

                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g2.setColor(stroke);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g2.dispose();

                setForeground(!isEnabled()
                        ? TEXT_MUTED
                        : (filled ? Color.WHITE : TEXT_PRIMARY));
                super.paintComponent(g);
            }
        };
        btn.setContentAreaFilled(false);
        btn.setOpaque(false);
        btn.setFocusPainted(false);
        btn.setFont(boldFont(13));
        btn.setForeground(kind == ButtonKind.SECONDARY ? TEXT_PRIMARY : Color.WHITE);
        btn.setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    public static JPanel createCard() {
        return createCard(new java.awt.BorderLayout(), 16);
    }

    public static JPanel createCard(LayoutManager layout) {
        return createCard(layout, 16);
    }

    public static JPanel createCard(LayoutManager layout, int padding) {
        JPanel panel = new JPanel(layout) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(BG_CARD);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g2.setColor(BORDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g2.dispose();
            }
        };
        panel.setOpaque(false);
        int pad = Math.max(1, padding);
        panel.setBorder(BorderFactory.createEmptyBorder(pad, pad, pad, pad));
        return panel;
    }

    public static JScrollPane wrapScroll(JComponent content) {
        JScrollPane scroll = new JScrollPane(content);
        scroll.getViewport().setBackground(BG_CARD);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER));
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    public static JTextField createSearchField(String placeholder) {
        JTextField field = new JTextField(22) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (getText().isEmpty() && !isFocusOwner() && placeholder != null && !placeholder.isEmpty()) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setColor(TEXT_MUTED);
                    g2.setFont(getFont());
                    Insets insets = getInsets();
                    int baseline = (getHeight() + g2.getFontMetrics().getAscent() - g2.getFontMetrics().getDescent()) / 2;
                    g2.drawString(placeholder, insets.left + 2, baseline);
                    g2.dispose();
                }
            }
        };
        styleInput(field);
        return field;
    }

    public static void styleInput(JComponent input) {
        input.setFont(regularFont(14));
        if (input instanceof JTextField tf) {
            tf.setBackground(BG_CARD);
            tf.setForeground(TEXT_PRIMARY);
            tf.setCaretColor(TEXT_PRIMARY);
            tf.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(BORDER),
                    BorderFactory.createEmptyBorder(6, 10, 6, 10)
            ));
        }
    }

    public static void styleTable(JTable table) {
        table.setRowHeight(38);
        table.setFillsViewportHeight(true);
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setGridColor(BORDER_SUBTLE);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setBackground(BG_CARD);
        table.setForeground(TEXT_PRIMARY);
        table.setSelectionBackground(ACCENT_PRIMARY_LIGHT);
        table.setSelectionForeground(TEXT_PRIMARY);
        table.setFont(regularFont(13));
        table.setDefaultRenderer(Object.class, createCellRenderer(SwingConstants.LEFT));

        JTableHeader header = table.getTableHeader();
        header.setReorderingAllowed(false);
        header.setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable tbl, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(tbl, value, isSelected, hasFocus, row, column);
                setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER),
                        BorderFactory.createEmptyBorder(9, 10, 9, 8)
                ));
                setFont(boldFont(12));
                setForeground(TEXT_MUTED);
                setBackground(BG_HEADER_SOFT);
                setHorizontalAlignment(SwingConstants.LEFT);
                return this;
            }
        });
    }

    public static DefaultTableCellRenderer createCellRenderer(int alignment) {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 8));
                setHorizontalAlignment(alignment);
                setText(value == null ? "—" : value.toString());
                if (!isSelected) {
                    setBackground(row % 2 == 0 ? BG_CARD : new Color(0xFCFBF8));
                    setForeground(TEXT_PRIMARY);
                }
                return this;
            }
        };
    }

    public static JLabel createBadge(String text, Color background, Color foreground) {
        JLabel badge = new JLabel(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(background);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        badge.setOpaque(false);
        badge.setForeground(foreground);
        badge.setFont(boldFont(12));
        badge.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        return badge;
    }

    public static JLabel paymentStatusBadge(boolean paid) {
        return paid
                ? createBadge("Оплачен", SUCCESS_LIGHT, SUCCESS)
                : createBadge("Не оплачен", WARNING_LIGHT, WARNING);
    }

    public static JLabel regularClientBadge(boolean regular) {
        return regular
                ? createBadge("Постоянный клиент", ACCENT_PRIMARY_LIGHT, ACCENT_PRIMARY)
                : createBadge("Обычный клиент", new Color(0xEEF2F7), TEXT_MUTED);
    }

    public static JLabel activeBadge(boolean active) {
        return active
                ? createBadge("Активен", SUCCESS_LIGHT, SUCCESS)
                : createBadge("Неактивен", DANGER_LIGHT, DANGER);
    }

    public static String formatCurrency(BigDecimal value) {
        if (value == null) {
            return "—";
        }
        return formatCurrency((Number) value);
    }

    public static String formatCurrency(Number value) {
        if (value == null) {
            return "—";
        }
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(RU_LOCALE);
        symbols.setGroupingSeparator(' ');
        symbols.setDecimalSeparator(',');
        DecimalFormat format = new DecimalFormat("#,##0.00", symbols);
        return format.format(value) + " ₽";
    }

    public static String formatPercent(BigDecimal value) {
        if (value == null) {
            return "0 %";
        }
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(RU_LOCALE);
        symbols.setDecimalSeparator(',');
        DecimalFormat format = new DecimalFormat("0.##", symbols);
        return format.format(value) + " %";
    }

    public static String formatDate(LocalDate value) {
        return value == null ? "—" : DATE_FORMATTER.format(value);
    }

    public static String formatDateTime(LocalDateTime value) {
        return value == null ? "—" : DATE_TIME_FORMATTER.format(value);
    }

    public static String formatDateTime(OffsetDateTime value) {
        return value == null ? "—" : DATE_TIME_FORMATTER.format(value.toLocalDateTime());
    }
}
