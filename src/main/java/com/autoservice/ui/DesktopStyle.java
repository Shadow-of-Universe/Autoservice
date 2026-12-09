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

    public static final Color BG_APP = new Color(0x0F172A);
    public static final Color BG_CARD = new Color(0x1E293B);
    public static final Color BG_HEADER_SOFT = new Color(0x263449);
    public static final Color BG_INPUT = new Color(0x0F172A);
    public static final Color BG_ROW_ALT = new Color(0x1A2436);
    public static final Color BG_SIDEBAR = new Color(0x1E293B);
    public static final Color BG_SIDEBAR_HOVER = new Color(0x263449);
    public static final Color BG_SIDEBAR_ACTIVE = new Color(0x1E3A5F);
    public static final Color SIDEBAR_TEXT = new Color(0xF1F5F9);
    public static final Color SIDEBAR_MUTED = new Color(0x94A3B8);

    public static final Color TEXT_PRIMARY = new Color(0xF1F5F9);
    public static final Color TEXT_MUTED = new Color(0x94A3B8);
    public static final Color BORDER = new Color(0x334155);
    public static final Color BORDER_SUBTLE = new Color(0x273548);

    public static final Color ACCENT_PRIMARY = new Color(0x3B82F6);
    public static final Color ACCENT_PRIMARY_HOVER = new Color(0x2563EB);
    public static final Color ACCENT_PRIMARY_PRESSED = new Color(0x1D4ED8);
    public static final Color ACCENT_PRIMARY_LIGHT = new Color(0x1E3A5F);
    public static final Color ACCENT_TEXT_SOFT = new Color(0x93C5FD);

    public static final Color SUCCESS = new Color(0x34D399);
    public static final Color SUCCESS_FILL = new Color(0x059669);
    public static final Color SUCCESS_HOVER = new Color(0x047857);
    public static final Color SUCCESS_LIGHT = new Color(0x10342B);

    public static final Color WARNING = new Color(0xFBBF24);
    public static final Color WARNING_LIGHT = new Color(0x3B2B10);

    public static final Color DANGER = new Color(0xF87171);
    public static final Color DANGER_FILL = new Color(0xDC2626);
    public static final Color DANGER_HOVER = new Color(0xB91C1C);
    public static final Color DANGER_LIGHT = new Color(0x3D1720);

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
        UIManager.put("Panel.foreground", TEXT_PRIMARY);
        UIManager.put("Label.foreground", TEXT_PRIMARY);
        UIManager.put("Viewport.background", BG_CARD);
        UIManager.put("ScrollPane.background", BG_CARD);
        UIManager.put("ScrollBar.background", BG_APP);
        UIManager.put("ScrollBar.thumb", BORDER);
        UIManager.put("ScrollBar.track", BG_APP);
        UIManager.put("SplitPane.background", BG_APP);
        UIManager.put("SplitPaneDivider.draggingColor", ACCENT_PRIMARY);

        UIManager.put("TextField.background", BG_INPUT);
        UIManager.put("TextField.foreground", TEXT_PRIMARY);
        UIManager.put("TextField.caretForeground", TEXT_PRIMARY);
        UIManager.put("TextField.inactiveForeground", TEXT_MUTED);
        UIManager.put("PasswordField.background", BG_INPUT);
        UIManager.put("PasswordField.foreground", TEXT_PRIMARY);
        UIManager.put("PasswordField.caretForeground", TEXT_PRIMARY);
        UIManager.put("TextArea.background", BG_INPUT);
        UIManager.put("TextArea.foreground", TEXT_PRIMARY);
        UIManager.put("TextArea.caretForeground", TEXT_PRIMARY);

        UIManager.put("ComboBox.background", BG_INPUT);
        UIManager.put("ComboBox.foreground", TEXT_PRIMARY);
        UIManager.put("ComboBox.selectionBackground", ACCENT_PRIMARY);
        UIManager.put("ComboBox.selectionForeground", Color.WHITE);
        UIManager.put("ComboBox.buttonBackground", BG_HEADER_SOFT);
        UIManager.put("List.background", BG_CARD);
        UIManager.put("List.foreground", TEXT_PRIMARY);
        UIManager.put("List.selectionBackground", ACCENT_PRIMARY_LIGHT);
        UIManager.put("List.selectionForeground", TEXT_PRIMARY);

        UIManager.put("CheckBox.background", BG_CARD);
        UIManager.put("CheckBox.foreground", TEXT_PRIMARY);
        UIManager.put("RadioButton.background", BG_CARD);
        UIManager.put("RadioButton.foreground", TEXT_PRIMARY);

        UIManager.put("Table.background", BG_CARD);
        UIManager.put("Table.foreground", TEXT_PRIMARY);
        UIManager.put("Table.selectionBackground", ACCENT_PRIMARY_LIGHT);
        UIManager.put("Table.selectionForeground", TEXT_PRIMARY);
        UIManager.put("Table.gridColor", BORDER_SUBTLE);
        UIManager.put("TableHeader.background", BG_HEADER_SOFT);
        UIManager.put("TableHeader.foreground", TEXT_MUTED);

        UIManager.put("TabbedPane.background", BG_CARD);
        UIManager.put("TabbedPane.foreground", TEXT_PRIMARY);
        UIManager.put("TabbedPane.selected", BG_HEADER_SOFT);
        UIManager.put("TabbedPane.selectedForeground", ACCENT_TEXT_SOFT);
        UIManager.put("TabbedPane.contentAreaColor", BG_APP);
        UIManager.put("TabbedPane.darkShadow", BORDER);
        UIManager.put("TabbedPane.light", BORDER);
        UIManager.put("TabbedPane.highlight", BORDER);
        UIManager.put("TabbedPane.focus", ACCENT_PRIMARY);

        UIManager.put("Button.background", BG_HEADER_SOFT);
        UIManager.put("Button.foreground", TEXT_PRIMARY);
        UIManager.put("Button.select", ACCENT_PRIMARY_LIGHT);
        UIManager.put("Button.focus", ACCENT_PRIMARY);
        UIManager.put("OptionPane.background", BG_CARD);
        UIManager.put("OptionPane.messageForeground", TEXT_PRIMARY);
        UIManager.put("ToolTip.background", BG_HEADER_SOFT);
        UIManager.put("ToolTip.foreground", TEXT_PRIMARY);
        UIManager.put("PopupMenu.background", BG_CARD);
        UIManager.put("PopupMenu.foreground", TEXT_PRIMARY);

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
                    fill = new Color(0x1E293B);
                    stroke = BORDER_SUBTLE;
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
                            stroke = hasFocus() ? ACCENT_TEXT_SOFT : fill;
                        }
                        case SUCCESS -> {
                            if (getModel().isPressed()) {
                                fill = new Color(0x065F46);
                            } else if (getModel().isRollover()) {
                                fill = SUCCESS_HOVER;
                            } else {
                                fill = SUCCESS_FILL;
                            }
                            stroke = hasFocus() ? SUCCESS : fill;
                        }
                        case DANGER -> {
                            if (getModel().isPressed()) {
                                fill = new Color(0x991B1B);
                            } else if (getModel().isRollover()) {
                                fill = DANGER_HOVER;
                            } else {
                                fill = DANGER_FILL;
                            }
                            stroke = hasFocus() ? DANGER : fill;
                        }
                        default -> {
                            if (getModel().isPressed()) {
                                fill = new Color(0x1E3A5F);
                            } else if (getModel().isRollover()) {
                                fill = new Color(0x334155);
                            } else {
                                fill = BG_HEADER_SOFT;
                            }
                            stroke = hasFocus() ? ACCENT_PRIMARY : BORDER;
                        }
                    }
                }

                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                g2.setColor(stroke);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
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
            tf.setBackground(BG_INPUT);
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
                    setBackground(row % 2 == 0 ? BG_CARD : BG_ROW_ALT);
                    setForeground(TEXT_PRIMARY);
                } else {
                    setBackground(ACCENT_PRIMARY_LIGHT);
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
                ? createBadge("Постоянный клиент", ACCENT_PRIMARY_LIGHT, ACCENT_TEXT_SOFT)
                : createBadge("Обычный клиент", BG_HEADER_SOFT, TEXT_MUTED);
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
