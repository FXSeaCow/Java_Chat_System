package com.javachat.admin.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;

import static com.javachat.admin.ui.AdminTheme.*;

/** Shared modal frame for forms, notices and moderation decisions. */
class AdminDialog extends JDialog {
    enum Kind { INFO, WARNING, ERROR, USER, GROUP }
    private final JPanel card = AdminTheme.surface();
    private final JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
    private final int width;
    private final Kind kind;
    private boolean accepted;

    AdminDialog(Window owner, String title, Kind kind, int width) {
        super(owner, title, ModalityType.APPLICATION_MODAL);
        this.width = width;
        this.kind = kind;
        setUndecorated(true);
        setResizable(false);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setContentPane(card);
        card.setLayout(new BorderLayout(0, 18));
        card.setBorder(new EmptyBorder(22, 26, 22, 26));

        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setOpaque(false);
        JLabel heading = new JLabel(title);
        heading.setFont(MEDIUM.deriveFont(20f));
        heading.setForeground(TEXT);
        header.add(heading);
        header.add(new Badge(kind), BorderLayout.WEST);
        JButton close = new JButton("×");
        close.setToolTipText("Đóng");
        close.getAccessibleContext().setAccessibleName("Đóng");
        close.setFont(BODY.deriveFont(24f));
        close.setForeground(PRIMARY_DARK);
        close.setBorder(new EmptyBorder(0, 8, 0, 6));
        close.setContentAreaFilled(false);
        close.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        close.addActionListener(e -> dispose());
        header.add(close, BorderLayout.EAST);
        card.add(header, BorderLayout.NORTH);
        actions.setOpaque(false);
        card.add(actions, BorderLayout.SOUTH);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    final void content(JComponent body, JButton primary, boolean cancelable, boolean destructive) {
        if (cancelable) {
            JButton cancel = button("Hủy", false);
            cancel.addActionListener(e -> dispose());
            actions.add(cancel);
            actions.add(Box.createHorizontalStrut(10));
            if (destructive) getRootPane().setDefaultButton(cancel);
        }
        actions.add(primary);
        if (!destructive) getRootPane().setDefaultButton(primary);

        GraphicsConfiguration screen = getGraphicsConfiguration();
        Rectangle bounds = screen.getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(screen);
        int w = Math.min(width, bounds.width - insets.left - insets.right - 28);
        int maxHeight = bounds.height - insets.top - insets.bottom - 32;
        int available = maxHeight - card.getPreferredSize().height - 18;
        if (body instanceof javax.swing.text.JTextComponent) available = Math.min(available, 360);
        body.setSize(w - 52, Short.MAX_VALUE);
        int height = body.getPreferredSize().height;
        JScrollPane scroll = new JScrollPane(body, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(SURFACE);
        AdminTheme.styleScrollBar(scroll.getVerticalScrollBar());
        scroll.setPreferredSize(new Dimension(w - 52, Math.min(height, available)));
        card.add(scroll);
        pack();
        setSize(w, Math.min(maxHeight, getHeight()));
        if (screen.getDevice().isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT))
            setShape(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), 18, 18));
        setLocationRelativeTo(getOwner());
    }

    final void open() {
        JLayeredPane layers = getOwner() instanceof RootPaneContainer owner ? owner.getLayeredPane() : null;
        JPanel shade = new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                g.setColor(new Color(12, 46, 49, 76));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        shade.setOpaque(false);
        if (layers != null) {
            shade.setBounds(0, 0, layers.getWidth(), layers.getHeight());
            layers.add(shade, JLayeredPane.MODAL_LAYER);
        }
        try {
            setVisible(true);
        } finally {
            if (layers != null) {
                layers.remove(shade);
                layers.repaint();
            }
        }
    }

    static AdminDialog groupDetails(Component parent, java.util.Map<String, Object> group) {
        AdminDialog dialog = new AdminDialog(SwingUtilities.getWindowAncestor(parent),
                "Chi tiết nhóm", Kind.GROUP, 520);
        JTextPane text = new JTextPane();
        text.setEditable(false);
        text.setBackground(SURFACE);
        text.setMargin(new Insets(2, 2, 4, 8));
        append(text, AdminData.text(group, "name"), true, 19);
        append(text, "\nChủ nhóm   ", true, 14);
        append(text, AdminData.text(group, "owner_name"), false, 14);
        append(text, "\nNgày tạo     ", true, 14);
        append(text, AdminData.time(group, "created_at"), false, 14);
        String description = AdminData.text(group, "description");
        if (!description.isBlank() && !"—".equals(description)) {
            append(text, "\n\nMô tả\n", true, 14);
            append(text, description, false, 14);
        }
        append(text, "\n\nThành viên và quản trị viên\n", true, 14);
        append(text, AdminData.text(group, "member_details"), false, 14);
        SimpleAttributeSet spacing = new SimpleAttributeSet();
        StyleConstants.setSpaceBelow(spacing, 5);
        text.getStyledDocument().setParagraphAttributes(0, text.getDocument().getLength(), spacing, false);
        text.setCaretPosition(0);
        JButton done = button("Đóng", true);
        done.addActionListener(e -> dialog.dispose());
        dialog.content(text, done, false, false);
        return dialog;
    }

    private static void append(JTextPane text, String value, boolean bold, int size) {
        SimpleAttributeSet style = new SimpleAttributeSet();
        StyleConstants.setFontFamily(style, BODY.getFamily());
        StyleConstants.setFontSize(style, size);
        StyleConstants.setBold(style, bold);
        StyleConstants.setForeground(style, bold ? PRIMARY_DARK : TEXT);
        var doc = text.getStyledDocument();
        try {
            doc.insertString(doc.getLength(), value, style);
        } catch (javax.swing.text.BadLocationException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean panel(Component parent, String title, JComponent content, String action,
                         boolean destructive, int width) {
        AdminDialog dialog = new AdminDialog(SwingUtilities.getWindowAncestor(parent), title,
                destructive ? Kind.WARNING : Kind.INFO, width);
        JButton done = destructive ? dangerButton(action) : button(action == null ? "Đóng" : action, true);
        done.addActionListener(e -> {
            dialog.accepted = true;
            dialog.dispose();
        });
        dialog.content(content, done, action != null, destructive);
        dialog.open();
        return dialog.accepted;
    }

    static void notice(Component parent, String title, String message, Kind kind) {
        prompt(parent, title, message, kind, null).open();
    }

    static boolean confirm(Component parent, String title, String message, String action) {
        AdminDialog dialog = prompt(parent, title, message, Kind.WARNING, action);
        dialog.open();
        return dialog.accepted;
    }

    static AdminDialog prompt(Component parent, String title, String message, Kind kind, String action) {
        Window owner = parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        AdminDialog dialog = new AdminDialog(owner, title, kind, 468);
        JTextArea text = new JTextArea(message == null || message.isBlank()
                ? "Không thể hoàn tất yêu cầu. Vui lòng thử lại." : message);
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setForeground(TEXT);
        text.setBackground(SURFACE);
        text.setFont(BODY.deriveFont(15f));
        text.setMargin(new Insets(2, 1, 4, 6));
        text.setCaretPosition(0);
        boolean confirm = action != null;
        JButton done = confirm ? dangerButton(action) : button("Đóng", true);
        done.addActionListener(e -> {
            dialog.accepted = true;
            dialog.dispose();
        });
        dialog.content(text, done, confirm, confirm);
        return dialog;
    }

    private static final class Badge extends JComponent {
        private final Kind kind;
        Badge(Kind kind) {
            this.kind = kind;
            setPreferredSize(new Dimension(42, 42));
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color accent = switch (kind) {
                case ERROR -> DANGER;
                case WARNING -> AdminTheme.WARNING;
                default -> PRIMARY_DARK;
            };
            g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 26));
            g.fillOval(0, 0, 42, 42);
            g.setColor(accent);
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            if (kind == Kind.USER || kind == Kind.GROUP) {
                g.drawOval(13, 11, 9, 9);
                g.drawArc(9, 23, 17, 14, 0, 180);
                if (kind == Kind.GROUP) {
                    g.drawArc(21, 12, 8, 8, -80, 160);
                    g.drawArc(20, 23, 13, 13, 0, 80);
                } else {
                    g.drawLine(26, 19, 33, 19);
                    g.drawLine(29, 16, 29, 22);
                }
            } else {
                g.setFont(MEDIUM.deriveFont(23f));
                String symbol = kind == Kind.INFO ? "i" : "!";
                g.drawString(symbol, 21 - g.getFontMetrics().stringWidth(symbol) / 2, 29);
            }
            g.dispose();
        }
    }
}
