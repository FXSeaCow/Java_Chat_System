package com.javachat.admin.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableColumn;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.BasicArrowButton;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseEvent;

/** Cream and teal colors shared with the user desktop client. */
public final class AdminTheme {
    public static final Color BACKGROUND = new Color(248, 244, 234);
    public static final Color SURFACE = new Color(255, 253, 248);
    public static final Color SIDEBAR = new Color(22, 65, 70);
    public static final Color PRIMARY = new Color(43, 174, 160);
    public static final Color PRIMARY_DARK = new Color(24, 115, 111);
    public static final Color PRIMARY_SOFT = new Color(225, 247, 240);
    public static final Color TEXT = new Color(25, 65, 70);
    public static final Color MUTED = new Color(111, 139, 138);
    public static final Color BORDER = new Color(229, 224, 211);
    public static final Color SUCCESS = PRIMARY_DARK;
    public static final Color WARNING = new Color(177, 112, 30);
    public static final Color DANGER = new Color(200, 70, 54);
    public static final Font BODY = new Font(Font.SANS_SERIF, Font.PLAIN, 14);
    public static final Font MEDIUM = new Font(Font.SANS_SERIF, Font.BOLD, 14);

    private AdminTheme() { }

    public static void installDefaults() {
        UIManager.put("Label.font", BODY);
        UIManager.put("Label.foreground", TEXT);
        UIManager.put("Panel.background", SURFACE);
        UIManager.put("OptionPane.background", SURFACE);
        UIManager.put("OptionPane.messageForeground", TEXT);
        UIManager.put("Button.font", MEDIUM);
        UIManager.put("Button.foreground", TEXT);
        UIManager.put("Button.background", SURFACE);
        UIManager.put("TextArea.font", BODY);
        UIManager.put("TextArea.foreground", TEXT);
        UIManager.put("TextArea.background", Color.WHITE);
        UIManager.put("TabbedPane.font", MEDIUM);
        UIManager.put("TabbedPane.foreground", TEXT);
        UIManager.put("TabbedPane.background", SURFACE);
        UIManager.put("TabbedPane.selected", PRIMARY_SOFT);
        UIManager.put("TextField.selectionBackground", PRIMARY_SOFT);
        UIManager.put("PasswordField.selectionBackground", PRIMARY_SOFT);
    }

    public static JPanel page(String title, String subtitle, JComponent content) {
        JPanel page = new JPanel(new BorderLayout(0, 22));
        page.setBackground(SURFACE);
        page.setBorder(new EmptyBorder(32, 40, 32, 40));
        JPanel heading = new JPanel(new GridLayout(2, 1, 0, 4));
        heading.setOpaque(false);
        JLabel titleLabel = new JLabel(title);
        titleLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 28));
        titleLabel.setForeground(TEXT);
        JLabel subtitleLabel = new JLabel(subtitle);
        subtitleLabel.setFont(BODY);
        subtitleLabel.setForeground(MUTED);
        heading.add(titleLabel);
        heading.add(subtitleLabel);
        page.add(heading, BorderLayout.NORTH);
        page.add(content, BorderLayout.CENTER);
        return page;
    }

    public static JPanel surface() {
        JPanel panel = new RoundedPanel(18);
        panel.setBackground(SURFACE);
        panel.setBorder(new EmptyBorder(18, 18, 18, 18));
        return panel;
    }

    public static JTextField searchField(String accessibleName) {
        JTextField field = new JTextField() {
            @Override protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                if (!getText().isEmpty() || hasFocus()) return;
                Graphics2D g = (Graphics2D) graphics.create();
                g.setColor(MUTED);
                g.setFont(getFont());
                Insets insets = getInsets();
                g.clipRect(insets.left, 0, Math.max(0, getWidth() - insets.left - insets.right), getHeight());
                FontMetrics metrics = g.getFontMetrics();
                g.drawString(accessibleName, insets.left,
                        (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
                g.dispose();
            }
        };
        styleField(field);
        field.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent event) { field.repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent event) { field.repaint(); }
        });
        field.setPreferredSize(new Dimension(260, 40));
        field.getAccessibleContext().setAccessibleName(accessibleName);
        return field;
    }

    static void styleField(JTextField field) {
        field.setFont(BODY);
        field.setForeground(TEXT);
        field.setBackground(Color.WHITE);
        field.setCaretColor(PRIMARY_DARK);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER), new EmptyBorder(9, 12, 9, 12)));
    }

    static void styleSpinner(JSpinner spinner) {
        spinner.setBorder(BorderFactory.createLineBorder(BORDER));
        spinner.setBackground(Color.WHITE);
        spinner.setPreferredSize(new Dimension(80, 40));
        if (spinner.getEditor() instanceof JSpinner.DefaultEditor editor) {
            styleField(editor.getTextField());
            editor.getTextField().setBorder(new EmptyBorder(0, 8, 0, 4));
        }
    }

    public static void styleComboBox(JComboBox<?> combo) {
        combo.setUI(new BasicComboBoxUI() {
            @Override public void paintCurrentValue(Graphics graphics, Rectangle bounds, boolean focused) {
                super.paintCurrentValue(graphics, bounds, false);
                if (focused) {
                    graphics.setColor(PRIMARY_DARK);
                    graphics.drawRect(bounds.x, bounds.y, bounds.width - 1, bounds.height - 1);
                }
            }

            @Override protected JButton createArrowButton() {
                JButton arrow = new BasicArrowButton(SwingConstants.SOUTH, Color.WHITE,
                        Color.WHITE, PRIMARY_DARK, Color.WHITE);
                arrow.setBorder(BorderFactory.createEmptyBorder());
                return arrow;
            }
        });
        combo.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, index, selected, focused);
                setFont(BODY);
                setForeground(TEXT);
                setBackground(selected && index >= 0 ? PRIMARY_SOFT : Color.WHITE);
                setBorder(new EmptyBorder(5, 10, 5, 10));
                return this;
            }
        });
        combo.setFont(BODY);
        combo.setForeground(TEXT);
        combo.setBackground(Color.WHITE);
        combo.setBorder(BorderFactory.createLineBorder(BORDER));
        combo.setPreferredSize(new Dimension(Math.max(150, combo.getPreferredSize().width + 12), 40));
        combo.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    public static JButton button(String text, boolean primary) {
        return new ActionButton(text, primary);
    }

    static void showMessageDialog(Component owner, Object message) {
        showMessageDialog(owner, message, "Thông báo", JOptionPane.INFORMATION_MESSAGE);
    }

    static void showMessageDialog(Component owner, Object message, String title, int messageType) {
        showDialog(owner, message, title, messageType, new String[]{"Đóng"}, 0);
    }

    static int showConfirmDialog(Component owner, Object message, String title, int optionType) {
        return showConfirmDialog(owner, message, title, optionType, JOptionPane.QUESTION_MESSAGE);
    }

    static int showConfirmDialog(Component owner, Object message, String title, int optionType, int messageType) {
        String[] labels = optionType == JOptionPane.YES_NO_OPTION
                ? new String[]{"Xác nhận", "Hủy"} : new String[]{"Áp dụng", "Hủy"};
        int selection = showDialog(owner, message, title, messageType, labels,
                messageType == JOptionPane.WARNING_MESSAGE ? 1 : 0);
        return selection == 1 && optionType == JOptionPane.OK_CANCEL_OPTION
                ? JOptionPane.CANCEL_OPTION : selection;
    }

    static boolean confirmAction(Component owner, JComponent content, String title, String action) {
        return showDialog(owner, content, title, JOptionPane.PLAIN_MESSAGE,
                new String[]{action, "Đóng"}, 1) == 0;
    }

    private static int showDialog(Component owner, Object message, String title, int messageType,
                                  String[] labels, int defaultIndex) {
        JOptionPane pane = new JOptionPane(message, messageType);
        JButton[] buttons = new JButton[labels.length];
        for (int index = 0; index < labels.length; index++) {
            int selection = index;
            buttons[index] = button(labels[index], index == 0);
            buttons[index].addActionListener(event -> pane.setValue(selection));
        }
        pane.setOptions(buttons);
        pane.setInitialValue(buttons[defaultIndex]);
        JDialog dialog = pane.createDialog(owner, title);
        dialog.getRootPane().setDefaultButton(buttons[defaultIndex]);
        try {
            dialog.setVisible(true);
            return pane.getValue() instanceof Integer selection ? selection : JOptionPane.CLOSED_OPTION;
        } finally {
            dialog.dispose();
        }
    }

    public static JTable table(Object[][] rows, Object[] columns) {
        JTable table = new JTable(rows, columns) {
            @Override public String getToolTipText(MouseEvent event) {
                int row = rowAtPoint(event.getPoint());
                int column = columnAtPoint(event.getPoint());
                if (row < 0 || column < 0) return null;
                Object value = getValueAt(row, column);
                return value == null ? null : String.valueOf(value);
            }
        };
        table.setFont(BODY);
        table.setForeground(TEXT);
        table.setBackground(SURFACE);
        table.setRowHeight(44);
        table.setShowVerticalLines(false);
        table.setGridColor(BORDER);
        table.setSelectionBackground(PRIMARY_SOFT);
        table.setSelectionForeground(TEXT);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.setDefaultEditor(Object.class, null);
        JTableHeader header = table.getTableHeader();
        header.setFont(MEDIUM);
        header.setForeground(TEXT);
        header.setBackground(BACKGROUND);
        header.setPreferredSize(new Dimension(10, 42));
        header.setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable source, Object value,
                    boolean selected, boolean focused, int row, int column) {
                super.getTableCellRendererComponent(source, value, false, false, row, column);
                setFont(MEDIUM);
                setForeground(TEXT);
                setBackground(BACKGROUND);
                setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER), new EmptyBorder(0, 12, 0, 8)));
                setIcon(null);
                if (source.getRowSorter() != null) {
                    for (RowSorter.SortKey key : source.getRowSorter().getSortKeys()) {
                        if (key.getColumn() == source.convertColumnIndexToModel(column)) {
                            setIcon(UIManager.getIcon(key.getSortOrder() == SortOrder.ASCENDING
                                    ? "Table.ascendingSortIcon" : "Table.descendingSortIcon"));
                            break;
                        }
                    }
                }
                return this;
            }
        });
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable source, Object value,
                    boolean selected, boolean focused, int row, int column) {
                super.getTableCellRendererComponent(source, value, selected, focused, row, column);
                setBorder(new EmptyBorder(0, 12, 0, 10));
                return this;
            }
        };
        table.setDefaultRenderer(Object.class, renderer);
        DefaultTableCellRenderer numberRenderer = new DefaultTableCellRenderer();
        numberRenderer.setHorizontalAlignment(SwingConstants.RIGHT);
        numberRenderer.setBorder(new EmptyBorder(0, 12, 0, 12));
        table.setDefaultRenderer(Integer.class, numberRenderer);
        table.setDefaultRenderer(Long.class, numberRenderer);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.getTableHeader().setReorderingAllowed(false);
        return table;
    }

    public static void columnWidths(JTable table, int... widths) {
        if (widths.length != table.getColumnCount()) {
            throw new IllegalArgumentException("Column width count must match table columns");
        }
        table.putClientProperty("admin.columnWidths", widths.clone());
        for (int index = 0; index < widths.length; index++) {
            TableColumn column = table.getColumnModel().getColumn(index);
            column.setMinWidth(widths[index]);
            column.setPreferredWidth(widths[index]);
            for (int row = 0; row < table.getRowCount(); row++) {
                if (table.getValueAt(row, index) instanceof Number) {
                    DefaultTableCellRenderer number = new DefaultTableCellRenderer();
                    number.setHorizontalAlignment(SwingConstants.RIGHT);
                    number.setBorder(new EmptyBorder(0, 12, 0, 12));
                    column.setCellRenderer(number);
                    break;
                }
            }
        }
    }

    static JScrollPane scroll(JComponent content) {
        JScrollPane scroll = new JScrollPane(content);
        styleScrollBar(scroll.getVerticalScrollBar());
        styleScrollBar(scroll.getHorizontalScrollBar());
        scroll.setBorder(BorderFactory.createLineBorder(BORDER));
        scroll.getViewport().setBackground(SURFACE);
        return scroll;
    }

    public static JScrollPane scroll(JTable table) {
        JScrollPane scroll = scroll((JComponent) table);
        scroll.setColumnHeaderView(table.getTableHeader());
        scroll.getViewport().addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) {
                int[] widths = (int[]) table.getClientProperty("admin.columnWidths");
                if (widths == null) return;
                int total = 0;
                int count = table.getColumnModel().getColumnCount();
                for (int index = 0; index < count; index++)
                    total += widths[table.getColumnModel().getColumn(index).getModelIndex()];
                int extra = Math.max(0, scroll.getViewport().getWidth() - total);
                int assigned = 0;
                for (int index = 0; index < count; index++) {
                    TableColumn column = table.getColumnModel().getColumn(index);
                    int width = widths[column.getModelIndex()];
                    int addition = index == count - 1 ? extra - assigned : extra * width / total;
                    assigned += addition;
                    column.setPreferredWidth(width + addition);
                    column.setWidth(width + addition);
                }
                table.setSize(total + extra, table.getHeight());
                table.revalidate();
                table.repaint();
                table.getTableHeader().repaint();
            }
        });
        return scroll;
    }

    private static void styleScrollBar(JScrollBar bar) {
        bar.setPreferredSize(new Dimension(12, 12));
        bar.setUnitIncrement(24);
        bar.setUI(new BasicScrollBarUI() {
            @Override protected JButton createDecreaseButton(int orientation) { return hiddenButton(); }
            @Override protected JButton createIncreaseButton(int orientation) { return hiddenButton(); }

            private JButton hiddenButton() {
                JButton button = new JButton();
                button.setPreferredSize(new Dimension(0, 0));
                button.setFocusable(false);
                return button;
            }

            @Override protected void paintTrack(Graphics graphics, JComponent component, Rectangle bounds) {
                graphics.setColor(BACKGROUND);
                graphics.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
            }

            @Override protected void paintThumb(Graphics graphics, JComponent component, Rectangle bounds) {
                if (bounds.width <= 4 || bounds.height <= 4 || !component.isEnabled()) return;
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(isDragging || isThumbRollover() ? PRIMARY_DARK : MUTED);
                g.fillRoundRect(bounds.x + 2, bounds.y + 2, bounds.width - 4, bounds.height - 4, 8, 8);
                g.dispose();
            }
        });
    }

    public static JLabel countBadge(String text, Color color) {
        JLabel badge = new JLabel(text);
        badge.setFont(MEDIUM);
        badge.setForeground(color);
        badge.setOpaque(true);
        badge.setBackground(new Color(
                (color.getRed() + 9 * SURFACE.getRed()) / 10,
                (color.getGreen() + 9 * SURFACE.getGreen()) / 10,
                (color.getBlue() + 9 * SURFACE.getBlue()) / 10));
        badge.setBorder(new EmptyBorder(7, 12, 7, 12));
        return badge;
    }

    private static final class ActionButton extends JButton {
        private final boolean primary;
        ActionButton(String text, boolean primary) {
            super(text);
            this.primary = primary;
            setFont(MEDIUM);
            setForeground(primary ? Color.WHITE : TEXT);
            setBorder(new EmptyBorder(10, 18, 10, 18));
            setOpaque(false);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = primary ? PRIMARY : Color.WHITE;
            if (getModel().isPressed()) fill = primary ? PRIMARY_DARK : PRIMARY_SOFT;
            else if (getModel().isRollover()) fill = primary ? new Color(37, 153, 143) : PRIMARY_SOFT;
            if (!isEnabled()) fill = BACKGROUND;
            g.setColor(fill);
            g.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 12, 12);
            g.setColor(primary ? fill : BORDER);
            g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 12, 12);
            if (hasFocus()) {
                g.setColor(PRIMARY_DARK);
                g.setStroke(new BasicStroke(1.5f));
                g.drawRoundRect(3, 3, getWidth() - 7, getHeight() - 7, 10, 10);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private static final class RoundedPanel extends JPanel {
        private final int radius;
        RoundedPanel(int radius) { this.radius = radius; setOpaque(false); }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(getBackground());
            g.fillRoundRect(0, 0, getWidth(), getHeight(), radius, radius);
            g.setColor(BORDER);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}
