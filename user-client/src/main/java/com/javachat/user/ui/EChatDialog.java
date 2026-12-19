package com.javachat.user.ui;

import com.javachat.user.ui.chat.ChatTheme;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLayeredPane;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;

/** Compact, application-styled modal dialogs. */
public final class EChatDialog {
    public enum Kind { INFO, WARNING, ERROR }

    private EChatDialog() { }

    public static boolean confirm(Component parent, String title, String message,
                                  String confirmLabel, boolean destructive) {
        return show(parent, title, message, confirmLabel, destructive, Kind.WARNING, true);
    }

    public static void message(Component parent, String title, String message, Kind kind) {
        show(parent, title, message, "Đóng", false, kind, false);
    }

    private static boolean show(Component parent, String title, String message, String actionLabel,
                                boolean destructive, Kind kind, boolean confirmation) {
        Window owner = parent instanceof Window window ? window
                : parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        boolean[] accepted = { false };

        JPanel card = new JPanel(new BorderLayout());
        card.setBackground(ChatTheme.MILK);
        card.setBorder(BorderFactory.createLineBorder(ChatTheme.BORDER));

        JPanel headingRow = new JPanel(new BorderLayout(14, 0));
        headingRow.setBackground(ChatTheme.MILK);
        headingRow.setBorder(BorderFactory.createEmptyBorder(24, 28, 0, 22));
        headingRow.add(new StatusIcon(kind), BorderLayout.WEST);
        JLabel heading = new JLabel(title);
        heading.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
        heading.setForeground(ChatTheme.INK);
        headingRow.add(heading, BorderLayout.CENTER);
        JButton close = new JButton("×");
        close.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 21));
        close.setForeground(ChatTheme.MUTED);
        close.setToolTipText("Đóng");
        close.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 2));
        close.setContentAreaFilled(false);
        close.setFocusPainted(false);
        close.addActionListener(event -> dialog.dispose());
        headingRow.add(close, BorderLayout.EAST);
        card.add(headingRow, BorderLayout.NORTH);

        JTextArea text = new JTextArea(message == null ? "" : message);
        text.setEditable(false);
        text.setFocusable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        text.setForeground(new Color(78, 103, 105));
        text.setBackground(ChatTheme.MILK);
        int lines = Math.max(2, Math.min(6, 1 + text.getText().length() / 85
                + (int) text.getText().chars().filter(ch -> ch == '\n').count()));
        JScrollPane scroll = new JScrollPane(text);
        scroll.setBorder(null);
        scroll.setPreferredSize(new Dimension(500, lines * 21 + 6));
        JPanel body = new JPanel(new BorderLayout());
        body.setBackground(ChatTheme.MILK);
        body.setBorder(BorderFactory.createEmptyBorder(14, 28, 12, 28));
        body.add(scroll);
        card.add(body, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        actions.setBackground(ChatTheme.MILK);
        actions.setBorder(BorderFactory.createEmptyBorder(0, 18, 24, 22));
        if (confirmation) {
            JButton cancel = new ActionButton("Hủy", ActionButton.Style.SECONDARY);
            cancel.addActionListener(event -> dialog.dispose());
            actions.add(cancel);
            dialog.getRootPane().setDefaultButton(cancel);
        }
        JButton action = destructive ? new DangerButton(actionLabel)
                : new ActionButton(actionLabel, ActionButton.Style.PRIMARY);
        action.addActionListener(event -> {
            accepted[0] = true;
            dialog.dispose();
        });
        actions.add(action);
        if (!confirmation) dialog.getRootPane().setDefaultButton(action);
        card.add(actions, BorderLayout.SOUTH);

        showModal(dialog, parent, card);
        return accepted[0];
    }

    /** Shared shape, keyboard dismissal and backdrop for custom forms. */
    public static void showModal(JDialog dialog, Component parent, JPanel card) {
        Window owner = dialog.getOwner();
        dialog.setContentPane(card);
        dialog.getRootPane().registerKeyboardAction(event -> {
            if (dialog.getDefaultCloseOperation() != JDialog.DO_NOTHING_ON_CLOSE) dialog.dispose();
        },
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        try {
            dialog.setShape(new RoundRectangle2D.Double(0, 0, dialog.getWidth(), dialog.getHeight(), 22, 22));
        } catch (UnsupportedOperationException ignored) {
            // Keep the dialog usable on desktops without shaped-window support.
        }
        dialog.setLocationRelativeTo(parent);
        JLayeredPane layers = null;
        Backdrop shade = null;
        if (owner != null && owner.isShowing()) {
            JRootPane root = SwingUtilities.getRootPane(owner);
            layers = root == null ? null : root.getLayeredPane();
        }
        if (layers != null) {
            shade = new Backdrop();
            shade.setBounds(0, 0, layers.getWidth(), layers.getHeight());
            layers.add(shade, JLayeredPane.POPUP_LAYER);
            shade.setVisible(true);
            layers.repaint();
        }
        try {
            dialog.setVisible(true);
        } finally {
            if (shade != null) {
                layers.remove(shade);
                layers.repaint();
            }
        }
    }

    private static final class Backdrop extends JComponent {
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setColor(new Color(13, 47, 48, 78));
            g.fillRect(0, 0, getWidth(), getHeight());
            g.dispose();
        }
    }

    private static final class StatusIcon extends JComponent {
        private final Kind kind;

        StatusIcon(Kind kind) {
            this.kind = kind;
            setPreferredSize(new Dimension(38, 38));
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean info = kind == Kind.INFO;
            g.setColor(info ? ChatTheme.TEAL_PALE : new Color(255, 238, 233));
            g.fillOval(0, 0, 38, 38);
            g.setColor(info ? ChatTheme.TEAL_DARK : new Color(177, 65, 49));
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 19));
            String symbol = info ? "i" : "!";
            FontMetrics metrics = g.getFontMetrics();
            g.drawString(symbol, (38 - metrics.stringWidth(symbol)) / 2,
                    (38 - metrics.getHeight()) / 2 + metrics.getAscent());
            g.dispose();
        }
    }

    private static final class DangerButton extends JButton {
        DangerButton(String label) {
            super(label);
            setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        }

        @Override public Dimension getPreferredSize() {
            FontMetrics metrics = getFontMetrics(getFont());
            return new Dimension(Math.max(120, metrics.stringWidth(getText()) + 32), 44);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = getModel().isPressed() ? new Color(150, 42, 34)
                    : getModel().isRollover() ? new Color(177, 54, 43) : new Color(198, 65, 51);
            g.setColor(fill);
            g.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 13, 13);
            if (hasFocus()) {
                g.setColor(ChatTheme.INK);
                g.setStroke(new BasicStroke(2));
                g.drawRoundRect(3, 3, getWidth() - 6, getHeight() - 6, 11, 11);
            }
            g.setFont(getFont());
            g.setColor(Color.WHITE);
            FontMetrics metrics = g.getFontMetrics();
            g.drawString(getText(), (getWidth() - metrics.stringWidth(getText())) / 2,
                    (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
            g.dispose();
        }
    }
}
