package com.javachat.admin.ui;

import javax.swing.JComponent;
import java.awt.GridLayout;
import java.time.LocalDate;
import java.time.YearMonth;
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
    record Input(String displayName, String username, String email, String password,
                 String address, String birthDate, String gender) { }
    private static final java.util.List<String> GENDER_CODES = java.util.List.of("", "MALE", "FEMALE", "OTHER");

    private final boolean creating;
    private final JTextField name = new JTextField();
    private final JTextField username = new JTextField();
    private final JTextField email = new JTextField();
    private final JTextField streetAddress = new JTextField();
    private final BirthDatePicker birthDate = new BirthDatePicker();
    private final javax.swing.JComboBox<String> gender = new javax.swing.JComboBox<>(
            new String[]{"Chưa cung cấp", "Nam", "Nữ", "Khác"});
    private final JPasswordField password = new JPasswordField();
    private final JPasswordField confirmPassword = new JPasswordField();
    private final JLabel error = new JLabel(" ");
    private Input result;

    AdminUserDialog(Window owner, Map<String, Object> current) {
        super(owner, current == null ? "Thêm người dùng" : "Sửa thông tin người dùng", Kind.USER, 718);
        creating = current == null;
        JPanel form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new GridLayout(0, 2, 16, 12));
        addField(form, "Họ tên *", name);
        addField(form, "Tên đăng nhập *", username);
        addField(form, "Email *", email);
        addField(form, "Địa chỉ", streetAddress);
        addField(form, "Ngày sinh", birthDate);
        AdminTheme.styleComboBox(gender);
        addField(form, "Giới tính", gender);
        addField(form, creating ? "Mật khẩu * (ít nhất 8 ký tự)"
                : "Mật khẩu mới (để trống nếu giữ nguyên)", password);
        addField(form, creating ? "Xác nhận mật khẩu *" : "Xác nhận mật khẩu mới", confirmPassword);
        error.setForeground(AdminTheme.DANGER);
        error.setFont(AdminTheme.BODY);
        JPanel body = new JPanel(new BorderLayout(0, 10));
        body.setOpaque(false);
        body.add(form);
        body.add(error, BorderLayout.SOUTH);
        JButton save = AdminTheme.button(creating ? "Thêm người dùng" : "Lưu thay đổi", true);
        save.addActionListener(event -> submit());
        content(body, save, true, false);
        javax.swing.SwingUtilities.invokeLater(name::requestFocusInWindow);
        if (current != null) {
            name.setText(AdminData.text(current, "display_name"));
            username.setText(AdminData.text(current, "username"));
            email.setText(AdminData.text(current, "email"));
            streetAddress.setText(java.util.Objects.toString(current.get("address"), ""));
            if (current.get("date_of_birth") instanceof String date) birthDate.setDate(LocalDate.parse(date));
            gender.setSelectedIndex(Math.max(0, GENDER_CODES.indexOf(
                    java.util.Objects.toString(current.get("gender"), ""))));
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

    private static void addField(JPanel form, String labelText, JComponent field) {
        JPanel cell = new JPanel(new BorderLayout(0, 5));
        cell.setOpaque(false);
        JLabel label = new JLabel(labelText, SwingConstants.LEFT);
        label.setLabelFor(field instanceof BirthDatePicker picker ? picker.day : field);
        label.setFont(AdminTheme.MEDIUM);
        label.setForeground(AdminTheme.TEXT);
        cell.add(label, BorderLayout.NORTH);
        cell.add(field instanceof JTextField text ? inputBox(text) : field);
        form.add(cell);
    }

    private static JPanel inputBox(JTextField field) {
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
        return box;
    }

    private void invalid(JComponent field, String message) {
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
            String birth;
            try {
                birth = birthDate.value();
            } catch (IllegalArgumentException invalidDate) {
                invalid(birthDate.day, invalidDate.getMessage());
                return;
            }
            String profileAddress = streetAddress.getText().strip();
            if (profileAddress.length() > 255) {
                invalid(streetAddress, "Địa chỉ tối đa 255 ký tự.");
                return;
            }
            result = new Input(displayName, login, address, secret.length == 0 ? null : new String(secret),
                    profileAddress, birth, GENDER_CODES.get(gender.getSelectedIndex()));
            dispose();
        } finally {
            Arrays.fill(secret, '\0');
            Arrays.fill(confirmation, '\0');
        }
    }

    private static final class BirthDatePicker extends JPanel {
        private final javax.swing.JComboBox<String> day = picker("Ngày");
        private final javax.swing.JComboBox<String> month = picker("Tháng");
        private final javax.swing.JComboBox<String> year = picker("Năm");

        BirthDatePicker() {
            super(new GridLayout(1, 3, 6, 0));
            setOpaque(false);
            for (int value = 1; value <= 12; value++) month.addItem(Integer.toString(value));
            for (int value = LocalDate.now().getYear(); value >= 1900; value--) {
                year.addItem(Integer.toString(value));
            }
            add(day);
            add(month);
            add(year);
            refreshDays();
            month.addActionListener(event -> refreshDays());
            year.addActionListener(event -> refreshDays());
        }

        private static javax.swing.JComboBox<String> picker(String placeholder) {
            javax.swing.JComboBox<String> combo = new javax.swing.JComboBox<>(new String[]{placeholder});
            AdminTheme.styleComboBox(combo);
            combo.getAccessibleContext().setAccessibleName(placeholder + " sinh");
            return combo;
        }

        private void refreshDays() {
            int previous = day.getSelectedIndex();
            int selectedMonth = month.getSelectedIndex();
            int selectedYear = year.getSelectedIndex() == 0 ? 2000
                    : Integer.parseInt((String) year.getSelectedItem());
            int days = selectedMonth == 0 ? 31 : YearMonth.of(selectedYear, selectedMonth).lengthOfMonth();
            javax.swing.DefaultComboBoxModel<String> model = new javax.swing.DefaultComboBoxModel<>();
            model.addElement("Ngày");
            for (int value = 1; value <= days; value++) model.addElement(Integer.toString(value));
            day.setModel(model);
            day.setSelectedIndex(previous >= 1 && previous <= days ? previous : 0);
        }

        void setDate(LocalDate date) {
            String value = Integer.toString(date.getYear());
            if (date.getYear() < 1900 || date.getYear() > LocalDate.now().getYear()) year.addItem(value);
            year.setSelectedItem(value);
            month.setSelectedIndex(date.getMonthValue());
            day.setSelectedIndex(date.getDayOfMonth());
        }

        String value() {
            int selectedDay = day.getSelectedIndex();
            int selectedMonth = month.getSelectedIndex();
            int selectedYear = year.getSelectedIndex();
            if (selectedDay == 0 && selectedMonth == 0 && selectedYear == 0) return "";
            if (selectedDay == 0 || selectedMonth == 0 || selectedYear == 0)
                throw new IllegalArgumentException("Chọn đủ ngày, tháng, năm sinh hoặc để trống cả ba.");
            LocalDate date = LocalDate.of(Integer.parseInt((String) year.getSelectedItem()), selectedMonth, selectedDay);
            if (date.isAfter(LocalDate.now())) throw new IllegalArgumentException("Ngày sinh không được ở tương lai.");
            return date.toString();
        }
    }
}
