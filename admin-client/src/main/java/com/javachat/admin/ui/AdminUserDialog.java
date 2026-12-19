package com.javachat.admin.ui;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Window;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;

/** Add/edit user form. Status changes remain separate moderation actions. */
final class AdminUserDialog extends JDialog {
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

    private AdminUserDialog(Window owner, Map<String, Object> current) {
        super(owner, current == null ? "Thêm người dùng" : "Sửa người dùng", ModalityType.APPLICATION_MODAL);
        creating = current == null;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JPanel root = new JPanel(new BorderLayout(0, 18));
        root.setBackground(AdminTheme.BACKGROUND);
        root.setBorder(new EmptyBorder(28, 32, 26, 32));
        JLabel title = new JLabel(creating ? "Thêm người dùng" : "Sửa thông tin người dùng");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 24));
        title.setForeground(AdminTheme.TEXT);
        root.add(title, BorderLayout.NORTH);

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
        addField(form, "Xác nhận mật khẩu", confirmPassword);
        error.setForeground(AdminTheme.DANGER);
        error.setFont(AdminTheme.BODY);
        javax.swing.JScrollPane scroll = AdminTheme.scroll(form);
        scroll.setBorder(null);
        scroll.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getViewport().setOpaque(false);
        scroll.setOpaque(false);
        root.add(scroll, BorderLayout.CENTER);

        JPanel actions = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 10, 0));
        actions.setOpaque(false);
        JButton cancel = AdminTheme.button("Hủy", false);
        JButton save = AdminTheme.button(creating ? "Thêm người dùng" : "Lưu thay đổi", true);
        cancel.addActionListener(event -> dispose());
        save.addActionListener(event -> submit());
        actions.add(cancel);
        actions.add(save);
        JPanel footer = new JPanel(new BorderLayout(0, 6));
        footer.setOpaque(false);
        footer.add(error, BorderLayout.NORTH);
        footer.add(actions, BorderLayout.SOUTH);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);
        getRootPane().setDefaultButton(save);
        if (current != null) {
            name.setText(AdminData.text(current, "display_name"));
            username.setText(AdminData.text(current, "username"));
            email.setText(AdminData.text(current, "email"));
            streetAddress.setText(java.util.Objects.toString(current.get("address"), ""));
            if (current.get("date_of_birth") instanceof String date) birthDate.setDate(LocalDate.parse(date));
            gender.setSelectedIndex(Math.max(0, GENDER_CODES.indexOf(
                    java.util.Objects.toString(current.get("gender"), ""))));
        }
        pack();
        java.awt.Rectangle screen = getGraphicsConfiguration().getBounds();
        java.awt.Insets insets = getToolkit().getScreenInsets(getGraphicsConfiguration());
        int availableWidth = screen.width - insets.left - insets.right - 32;
        int availableHeight = screen.height - insets.top - insets.bottom - 32;
        setSize(Math.min(720, availableWidth), Math.min(getHeight(), availableHeight));
        setMinimumSize(new Dimension(Math.min(540, getWidth()), Math.min(410, getHeight())));
        setLocationRelativeTo(owner);
    }

    static Input showCreate(Window owner) {
        AdminUserDialog dialog = new AdminUserDialog(owner, null);
        dialog.setVisible(true);
        return dialog.result;
    }

    static Input showEdit(Window owner, Map<String, Object> current) {
        AdminUserDialog dialog = new AdminUserDialog(owner, current);
        dialog.setVisible(true);
        return dialog.result;
    }

    private static void addField(JPanel form, String labelText, javax.swing.JComponent field) {
        JPanel cell = new JPanel(new BorderLayout(0, 5));
        cell.setOpaque(false);
        JLabel label = new JLabel(labelText, SwingConstants.LEFT);
        label.setLabelFor(field instanceof BirthDatePicker picker ? picker.day : field);
        label.setFont(AdminTheme.MEDIUM);
        label.setForeground(AdminTheme.TEXT);
        if (field instanceof JTextField textField) AdminTheme.styleField(textField);
        field.setPreferredSize(new Dimension(240, 40));
        cell.add(label, BorderLayout.NORTH);
        cell.add(field, BorderLayout.CENTER);
        form.add(cell);
    }

    private void submit() {
        String displayName = name.getText().trim();
        String login = username.getText().trim();
        String address = email.getText().trim().toLowerCase(Locale.ROOT);
        char[] secret = password.getPassword();
        char[] confirmation = confirmPassword.getPassword();
        try {
            if (displayName.length() < 2 || displayName.length() > 100) {
                error.setText("Họ tên phải có từ 2 đến 100 ký tự.");
                return;
            }
            if (!login.matches("[A-Za-z0-9._-]{3,50}")) {
                error.setText("Tên đăng nhập cần 3–50 ký tự gồm chữ, số, dấu chấm, _ hoặc -.");
                return;
            }
            if (address.length() > 255 || !address.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
                error.setText("Email không hợp lệ.");
                return;
            }
            if ((creating || secret.length > 0) && (secret.length < 8 || secret.length > 72)) {
                error.setText("Mật khẩu phải có từ 8 đến 72 ký tự.");
                return;
            }
            if (!Arrays.equals(secret, confirmation)) {
                error.setText("Xác nhận mật khẩu không khớp.");
                return;
            }
            String birth;
            try {
                birth = birthDate.value();
            } catch (IllegalArgumentException invalidDate) {
                error.setText(invalidDate.getMessage());
                return;
            }
            String profileAddress = streetAddress.getText().strip();
            if (profileAddress.length() > 255) {
                error.setText("Địa chỉ tối đa 255 ký tự.");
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
