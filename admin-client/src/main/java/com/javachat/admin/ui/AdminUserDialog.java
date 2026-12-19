package com.javachat.admin.ui;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.Window;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;

/** Add/edit user form. Status changes remain separate moderation actions. */
final class AdminUserDialog extends AdminDialog {
    record Input(String displayName, String username, String email, String password) { }

    private final boolean creating;
    private final JTextField name = new JTextField();
    private final JTextField username = new JTextField();
    private final JTextField email = new JTextField();
    private final JPasswordField password = new JPasswordField();
    private final JPasswordField confirmPassword = new JPasswordField();
    private final JLabel error = new JLabel(" ");
    private Input result;

    AdminUserDialog(Window owner, Map<String, Object> current) {
        super(owner, current == null ? "Thêm người dùng" : "Sửa thông tin người dùng", Kind.USER, 492);
        creating = current == null;
        JPanel form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        addField(form, "Họ tên *", name);
        addField(form, "Tên đăng nhập *", username);
        addField(form, "Email *", email);
        addField(form, creating ? "Mật khẩu * (ít nhất 8 ký tự)"
                : "Mật khẩu mới (để trống nếu giữ nguyên)", password);
        addField(form, creating ? "Xác nhận mật khẩu *" : "Xác nhận mật khẩu mới", confirmPassword);
        error.setForeground(AdminTheme.DANGER);
        error.setFont(AdminTheme.BODY);
        error.setAlignmentX(LEFT_ALIGNMENT);
        error.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        form.add(error);
        JButton save = AdminTheme.button(creating ? "Thêm người dùng" : "Lưu thay đổi", true);
        save.addActionListener(event -> submit());
        content(form, save, true, false);
        javax.swing.SwingUtilities.invokeLater(name::requestFocusInWindow);
        if (current != null) {
            name.setText(AdminData.text(current, "display_name"));
            username.setText(AdminData.text(current, "username"));
            email.setText(AdminData.text(current, "email"));
        }
    }

    static Input showCreate(Window owner) {
        AdminUserDialog dialog = new AdminUserDialog(owner, null);
        dialog.open();
        return dialog.result;
    }

    static Input showEdit(Window owner, Map<String, Object> current) {
        AdminUserDialog dialog = new AdminUserDialog(owner, current);
        dialog.open();
        return dialog.result;
    }

    private static void addField(JPanel form, String labelText, JTextField field) {
        JLabel label = new JLabel(labelText, SwingConstants.LEFT);
        label.setLabelFor(field);
        label.setFont(AdminTheme.MEDIUM);
        label.setForeground(AdminTheme.TEXT);
        label.setAlignmentX(LEFT_ALIGNMENT);
        form.add(label);
        form.add(Box.createVerticalStrut(5));
        field.setFont(AdminTheme.BODY);
        field.setForeground(AdminTheme.TEXT);
        field.setBackground(AdminTheme.SURFACE);
        field.setCaretColor(AdminTheme.PRIMARY_DARK);
        field.setBorder(new EmptyBorder(8, 12, 8, 12));
        field.setOpaque(false);
        JPanel box = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                var g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(field.hasFocus() ? Color.WHITE : new Color(239, 247, 244));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                g.setColor(field.hasFocus() ? AdminTheme.PRIMARY : AdminTheme.BORDER);
                g.setStroke(new java.awt.BasicStroke(field.hasFocus() ? 2f : 1f));
                g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 14, 14);
                g.dispose();
            }
        };
        box.setOpaque(false);
        box.setAlignmentX(LEFT_ALIGNMENT);
        box.setPreferredSize(new Dimension(200, 40));
        box.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        box.add(field);
        field.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) {
                box.repaint();
                box.scrollRectToVisible(new Rectangle(0, -25, box.getWidth(), box.getHeight() + 25));
            }
            @Override public void focusLost(FocusEvent event) { box.repaint(); }
        });
        form.add(box);
        form.add(Box.createVerticalStrut(12));
    }

    private void invalid(JTextField field, String message) {
        error.setText(message);
        field.requestFocusInWindow();
        error.scrollRectToVisible(new Rectangle(error.getSize()));
    }

    private void submit() {
        String displayName = name.getText().trim();
        String login = username.getText().trim();
        String address = email.getText().trim().toLowerCase(Locale.ROOT);
        char[] secret = password.getPassword();
        char[] confirmation = confirmPassword.getPassword();
        try {
            if (displayName.length() < 2 || displayName.length() > 100) {
                invalid(name, "Họ tên phải có từ 2 đến 100 ký tự.");
                return;
            }
            if (!login.matches("[A-Za-z0-9._-]{3,50}")) {
                invalid(username, "Dùng 3–50 ký tự gồm chữ, số, dấu chấm, _ hoặc -.");
                return;
            }
            if (address.length() > 255 || !address.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
                invalid(email, "Email không hợp lệ.");
                return;
            }
            if ((creating || secret.length > 0) && (secret.length < 8 || secret.length > 72)) {
                invalid(password, "Mật khẩu phải có từ 8 đến 72 ký tự.");
                return;
            }
            if (!Arrays.equals(secret, confirmation)) {
                invalid(confirmPassword, "Xác nhận mật khẩu không khớp.");
                return;
            }
            result = new Input(displayName, login, address, secret.length == 0 ? null : new String(secret));
            dispose();
        } finally {
            Arrays.fill(secret, '\0');
            Arrays.fill(confirmation, '\0');
        }
    }
}
