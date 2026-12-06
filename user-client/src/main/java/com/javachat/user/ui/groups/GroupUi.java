package com.javachat.user.ui.groups;

import com.javachat.shared.model.User;
import com.javachat.user.ui.chat.ChatTheme;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Function;

/** Shared look-and-feel helpers for the group screens (rounded cards, fields, buttons, avatars). */
final class GroupUi {
    static final Color INK = ChatTheme.INK;
    static final Color MUTED = ChatTheme.MUTED;
    static final Color TEAL = ChatTheme.TEAL;
    static final Color BORDER = ChatTheme.BORDER;
    static final Color PAGE = ChatTheme.CREAM;
    static final Color CARD = ChatTheme.MILK;

    static final Color SOFT = new Color(232, 243, 239);
    static final Color SOFT_HOVER = new Color(214, 234, 227);
    static final Color ROW = new Color(246, 250, 248);
    static final Color DANGER = new Color(200, 69, 69);
    static final Color DANGER_SOFT = new Color(252, 234, 232);

    private static final Color[] AVATAR_COLORS = {
            new Color(42, 167, 155), new Color(31, 128, 126), new Color(78, 160, 150),
            new Color(193, 160, 115), new Color(92, 140, 170), new Color(120, 150, 110)
    };

    private GroupUi() { }

    static void confirm(Component owner, String heading, String message, String action, Runnable confirmed) {
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(owner), heading,
                Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        JPanel card = new JPanel(new BorderLayout(0, 18));
        card.setBackground(CARD);
        card.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));
        JLabel detail = section(message);
        detail.putClientProperty("html.disable", true);
        card.add(detail, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        Btn cancel = new Btn("Hủy", Kind.SOFT);
        Btn confirm = new Btn(action, Kind.DANGER);
        cancel.addActionListener(event -> dialog.dispose());
        confirm.addActionListener(event -> {
            dialog.dispose();
            confirmed.run();
        });
        buttons.add(cancel);
        buttons.add(confirm);
        card.add(buttons, BorderLayout.SOUTH);
        dialog.setContentPane(card);
        card.registerKeyboardAction(event -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.getRootPane().setDefaultButton(cancel);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    static Font font(int style, int size) { return new Font(Font.SANS_SERIF, style, size); }

    static Graphics2D aa(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g2;
    }

    static String display(User user) {
        return user.displayName() == null || user.displayName().isBlank() ? user.username() : user.displayName();
    }

    static String initials(String name) {
        String[] parts = name.strip().split("\\s+");
        if (parts.length == 0 || parts[0].isEmpty()) return "?";
        String a = parts[0].substring(0, 1);
        String b = parts.length > 1 ? parts[parts.length - 1].substring(0, 1)
                : parts[0].length() > 1 ? parts[0].substring(1, 2) : "";
        return (a + b).toUpperCase();
    }

    // ---------- small label / layout helpers ----------

    static JLabel title(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(Font.BOLD, 26));
        label.setForeground(INK);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    static JLabel hint(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(Font.PLAIN, 14));
        label.setForeground(MUTED);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    static JLabel section(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(Font.BOLD, 13));
        label.setForeground(INK);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    static void gap(Container parent, int height) { parent.add(Box.createVerticalStrut(height)); }

    static <T extends JComponent> T left(T component) {
        component.setAlignmentX(Component.LEFT_ALIGNMENT);
        return component;
    }

    static JComponent divider() {
        JPanel line = new JPanel();
        line.setBackground(BORDER);
        line.setPreferredSize(new Dimension(1, 1));
        line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        line.setAlignmentX(Component.LEFT_ALIGNMENT);
        return line;
    }

    static void onChange(JTextComponent component, Runnable action) {
        component.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { action.run(); }
            public void removeUpdate(DocumentEvent e) { action.run(); }
            public void changedUpdate(DocumentEvent e) { action.run(); }
        });
    }

    static Round badge(String text) {
        Round pill = new Round(new FlowLayout(FlowLayout.CENTER, 0, 0), 100, SOFT_HOVER, null);
        pill.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));
        JLabel label = new JLabel(text);
        label.setFont(font(Font.BOLD, 12));
        label.setForeground(TEAL.darker());
        pill.add(label);
        return pill;
    }

    // ---------- rounded panel ----------

    static class Round extends JPanel {
        private final int arc;
        private Color fill;
        private Color line;

        Round(LayoutManager layout, int arc, Color fill, Color line) {
            super(layout);
            this.arc = arc;
            this.fill = fill;
            this.line = line;
            setOpaque(false);
        }

        void setFill(Color color) { fill = color; repaint(); }
        void setLine(Color color) { line = color; repaint(); }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            if (fill != null) {
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
            }
            if (line != null) {
                g2.setColor(line);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // ---------- button ----------

    enum Kind { PRIMARY, SOFT, DANGER }

    static final class Btn extends JButton {
        private final Kind kind;
        private boolean hover;

        Btn(String text, Kind kind) {
            super(text);
            this.kind = kind;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setFont(font(Font.BOLD, 13));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(10, 20, 10, 20));
            setForeground(switch (kind) {
                case PRIMARY -> Color.WHITE;
                case SOFT -> INK;
                case DANGER -> DANGER;
            });
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        @Override public void updateUI() {
            setUI(new BasicButtonUI() {
                @Override protected void paintText(Graphics g, AbstractButton b, Rectangle r, String text) {
                    Graphics2D g2 = aa(g);
                    g2.setFont(b.getFont());
                    Color c = b.getForeground();
                    g2.setColor(b.isEnabled() ? c : new Color(c.getRed(), c.getGreen(), c.getBlue(), 170));
                    g2.drawString(text, r.x, r.y + g2.getFontMetrics().getAscent());
                    g2.dispose();
                }
            });
        }

        @Override protected void paintComponent(Graphics g) {
            Color bg = switch (kind) {
                case PRIMARY -> hover ? TEAL.darker() : TEAL;
                case SOFT -> hover ? SOFT_HOVER : SOFT;
                case DANGER -> hover ? new Color(248, 215, 212) : DANGER_SOFT;
            };
            if (!isEnabled()) bg = new Color(bg.getRed(), bg.getGreen(), bg.getBlue(), 150);
            Graphics2D g2 = aa(g);
            g2.setColor(bg);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // ---------- text field with placeholder ----------

    static final class Field extends JTextField {
        private final String placeholder;

        Field(String placeholder) {
            this.placeholder = placeholder;
            setOpaque(false);
            setFont(font(Font.PLAIN, 14));
            setForeground(INK);
            setCaretColor(INK);
            setBorder(BorderFactory.createEmptyBorder(11, 14, 11, 14));
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            g2.setColor(SOFT);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            if (isFocusOwner()) {
                g2.setColor(TEAL);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            }
            g2.dispose();
            super.paintComponent(g);
            if (getText().isEmpty() && placeholder != null) {
                Graphics2D p = aa(g);
                p.setColor(new Color(MUTED.getRed(), MUTED.getGreen(), MUTED.getBlue(), 170));
                p.setFont(getFont());
                FontMetrics fm = p.getFontMetrics();
                p.drawString(placeholder, getInsets().left, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                p.dispose();
            }
        }
    }

    /** Wraps a text area in a rounded mint box with a focus outline. */
    static Round areaBox(JTextArea area, int height) {
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setFont(font(Font.PLAIN, 14));
        area.setForeground(INK);
        area.setCaretColor(INK);
        area.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        JScrollPane scroll = new JScrollPane(area);
        thinScroll(scroll);
        Round box = new Round(new BorderLayout(), 14, SOFT, null);
        box.add(scroll, BorderLayout.CENTER);
        box.setPreferredSize(new Dimension(300, height));
        box.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        area.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { box.setLine(TEAL); }
            @Override public void focusLost(FocusEvent e) { box.setLine(null); }
        });
        return box;
    }

    // ---------- combo box ----------

    static final class Cell extends DefaultListCellRenderer {
        private final Function<Object, String> text;

        Cell(Function<Object, String> text) { this.text = text; }

        @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                boolean selected, boolean focus) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, selected, false);
            label.setText(text.apply(value));
            label.setFont(font(Font.PLAIN, 14));
            label.setForeground(INK);
            label.setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
            label.setOpaque(index >= 0);
            label.setBackground(selected ? SOFT_HOVER : CARD);
            return label;
        }
    }

    static <T> Round comboBox(JComboBox<T> combo, Function<Object, String> text) {
        combo.setUI(new BasicComboBoxUI() {
            @Override protected JButton createArrowButton() {
                JButton arrow = new JButton("\u25BE");
                arrow.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 12));
                arrow.setContentAreaFilled(false);
                arrow.setFocusPainted(false);
                arrow.setForeground(MUTED);
                arrow.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                return arrow;
            }
            @Override public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean hasFocus) { }
        });
        combo.setRenderer(new Cell(text));
        combo.setOpaque(false);
        combo.setBorder(BorderFactory.createEmptyBorder());
        combo.setFont(font(Font.PLAIN, 14));
        combo.setForeground(INK);
        combo.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        Round box = new Round(new BorderLayout(), 14, SOFT, null);
        box.add(combo, BorderLayout.CENTER);
        return box;
    }

    // ---------- scrolling ----------

    static void thinScroll(JScrollPane scroll) {
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        JScrollBar bar = scroll.getVerticalScrollBar();
        bar.setUnitIncrement(16);
        bar.setOpaque(false);
        bar.setPreferredSize(new Dimension(10, 0));
        bar.setUI(new BasicScrollBarUI() {
            @Override protected void configureScrollBarColors() {
                super.configureScrollBarColors();
                thumbColor = new Color(186, 208, 201);
                trackColor = new Color(0, 0, 0, 0);
            }
            @Override protected JButton createDecreaseButton(int orientation) { return zero(); }
            @Override protected JButton createIncreaseButton(int orientation) { return zero(); }
            @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) { }
            @Override protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
                if (r.isEmpty() || !scrollbar.isEnabled()) return;
                Graphics2D g2 = aa(g);
                g2.setColor(thumbColor);
                g2.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 8, 8);
                g2.dispose();
            }
            private JButton zero() {
                JButton b = new JButton();
                Dimension none = new Dimension(0, 0);
                b.setPreferredSize(none);
                b.setMinimumSize(none);
                b.setMaximumSize(none);
                return b;
            }
        });
    }

    /** Vertical box that follows the viewport width, so content never needs a horizontal scrollbar. */
    static final class Column extends JPanel implements Scrollable {
        Column() {
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        }
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 16; }
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(visible.height - 24, 16);
        }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() { return false; }
    }

    // ---------- avatar ----------

    static final class Avatar extends JComponent {
        private final String initials;
        private final Color color;
        private final int size;

        Avatar(String name, int size) {
            this.initials = initials(name);
            this.color = AVATAR_COLORS[Math.floorMod(name.hashCode(), AVATAR_COLORS.length)];
            this.size = size;
            Dimension d = new Dimension(size, size);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            int d = Math.min(size, Math.min(getWidth(), getHeight()));
            int x = (getWidth() - d) / 2;
            int y = (getHeight() - d) / 2;
            g2.setColor(color);
            g2.fillOval(x, y, d, d);
            g2.setColor(Color.WHITE);
            g2.setFont(font(Font.BOLD, Math.round(d * 0.36f)));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(initials, x + (d - fm.stringWidth(initials)) / 2, y + (d - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }
    }
}
