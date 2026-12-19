package com.javachat.admin.ui;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.RowFilter;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.TableModel;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.text.Collator;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Live account list with USER account management and moderation. */
final class UserManagementPanel extends JPanel {
    private void showDetails(Map<String, Object> user, com.javachat.admin.net.AdminApiClient api) {
        String gender = switch (AdminData.text(user, "gender")) {
            case "MALE" -> "Nam";
            case "FEMALE" -> "Nữ";
            case "OTHER" -> "Khác";
            default -> "Chưa cung cấp";
        };
        javax.swing.JTextArea profile = new javax.swing.JTextArea(
                "Họ tên: " + AdminData.text(user, "display_name")
                        + "\nTên đăng nhập: " + AdminData.text(user, "username")
                        + "\nEmail: " + AdminData.text(user, "email")
                        + "\nĐịa chỉ: " + java.util.Objects.toString(user.get("address"), "Chưa cung cấp")
                        + "\nNgày sinh: " + java.util.Objects.toString(user.get("date_of_birth"), "Chưa cung cấp")
                        + "\nGiới tính: " + gender);
        javax.swing.JTextArea friends = new javax.swing.JTextArea(
                java.util.Objects.toString(user.get("friends"), "Chưa có bạn bè"));
        profile.setEditable(false);
        friends.setEditable(false);
        profile.setMargin(new java.awt.Insets(14, 16, 14, 16));
        friends.setMargin(new java.awt.Insets(14, 16, 14, 16));
        profile.setLineWrap(true);
        profile.setWrapStyleWord(true);
        friends.setLineWrap(true);
        friends.setWrapStyleWord(true);
        profile.setCaretPosition(0);
        friends.setCaretPosition(0);
        long userId = AdminData.number(user, "id");
        javax.swing.JTabbedPane tabs = new javax.swing.JTabbedPane();
        tabs.addTab("Hồ sơ", AdminTheme.scroll(profile));
        tabs.addTab("Bạn bè", AdminTheme.scroll(friends));
        JPanel history = new JPanel(new BorderLayout());
        history.add(new JLabel("Đang tải lịch sử đăng nhập…"), BorderLayout.NORTH);
        tabs.addTab("Lịch sử đăng nhập", history);
        tabs.setPreferredSize(new Dimension(760, 440));
        new javax.swing.SwingWorker<List<Map<String, Object>>, Void>() {
            @Override protected List<Map<String, Object>> doInBackground() throws Exception {
                return AdminData.rows(api.userLoginHistory(userId), "loginHistory");
            }

            @Override protected void done() {
                history.removeAll();
                try {
                    history.add(new LoginHistoryPanel(get(), false), BorderLayout.CENTER);
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    history.add(new JLabel("Đã dừng tải lịch sử đăng nhập."));
                } catch (java.util.concurrent.ExecutionException error) {
                    history.add(new JLabel("Không tải được lịch sử đăng nhập."));
                }
                history.revalidate();
                history.repaint();
            }
        }.execute();
        AdminDialog.panel(this, "Thông tin người dùng", tabs, null, false, 812);
    }
    private static final DateTimeFormatter CREATED_AT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    UserManagementPanel(List<Map<String, Object>> users, com.javachat.admin.net.AdminApiClient api,
                        BiConsumer<Long, String> onStatusChange,
                        Consumer<AdminUserDialog.Input> onCreate,
                        BiConsumer<Long, AdminUserDialog.Input> onEdit,
                        Consumer<Long> onDelete,
                        Consumer<Long> onResetPassword) {
        setLayout(new BorderLayout());
        JTable table = AdminTheme.table(AdminData.table(users, row -> new Object[] {
                AdminData.text(row, "display_name"), AdminData.text(row, "username"),
                AdminData.text(row, "email"), AdminData.time(row, "created_at"),
                AdminData.time(row, "last_login"), AdminData.accountStatus(row)
        }), new Object[] {"Họ tên", "Tên đăng nhập", "Email", "Ngày tạo", "Đăng nhập gần nhất", "Trạng thái"});
        AdminTheme.columnWidths(table, 155, 140, 200, 155, 155, 115);
        TableRowSorter<TableModel> sorter = new TableRowSorter<>(table.getModel());
        Collator vietnamese = Collator.getInstance(Locale.forLanguageTag("vi-VN"));
        sorter.setComparator(0, (left, right) -> vietnamese.compare(left, right));
        sorter.setComparator(3, (left, right) -> LocalDateTime.parse(String.valueOf(left), CREATED_AT)
                .compareTo(LocalDateTime.parse(String.valueOf(right), CREATED_AT)));
        table.setRowSorter(sorter);
        sorter.setSortKeys(List.of(new RowSorter.SortKey(3, SortOrder.DESCENDING)));

        JPanel surface = AdminTheme.surface();
        surface.setLayout(new BorderLayout(0, 14));
        JPanel toolbar = new JPanel(new BorderLayout(0, 8));
        toolbar.setOpaque(false);
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        filters.setOpaque(false);
        JTextField search = AdminTheme.searchField("Tìm theo họ tên hoặc tên đăng nhập");
        search.setPreferredSize(new Dimension(360, 40));
        filters.add(search);
        javax.swing.JComboBox<String> statusFilter = new javax.swing.JComboBox<>(
                new String[] {"Mọi trạng thái", "Hoạt động", "Bị khóa"});
        AdminTheme.styleComboBox(statusFilter);
        statusFilter.getAccessibleContext().setAccessibleName("Lọc theo trạng thái tài khoản");
        filters.add(statusFilter);
        toolbar.add(filters, BorderLayout.NORTH);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JButton details = AdminTheme.button("Hồ sơ và lịch sử", false);
        details.setEnabled(false);
        details.addActionListener(event -> {
            int selected = table.getSelectedRow();
            if (selected < 0) return;
            showDetails(users.get(table.convertRowIndexToModel(selected)), api);
        });
        filters.add(details);
        JButton create = AdminTheme.button("Thêm người dùng", true);
        JButton edit = AdminTheme.button("Cập nhật", false);
        JButton delete = AdminTheme.button("Xóa người dùng", false);
        JButton block = AdminTheme.button("Khóa tài khoản", false);
        JButton unblock = AdminTheme.button("Mở khóa", false);
        JButton resetPassword = AdminTheme.button("Khởi tạo lại mật khẩu", false);
        resetPassword.setEnabled(false);
        edit.setEnabled(false);
        delete.setEnabled(false);
        block.setEnabled(false);
        unblock.setEnabled(false);
        actions.add(create);
        actions.add(edit);
        actions.add(resetPassword);
        actions.add(delete);
        actions.add(block);
        actions.add(unblock);
        toolbar.add(actions, BorderLayout.SOUTH);

        long blocked = users.stream().filter(row -> "BLOCKED".equals(AdminData.text(row, "status"))).count();
        JLabel summary = new JLabel();
        Runnable updateFilter = () -> {
            String query = search.getText().trim().toLowerCase(Locale.ROOT);
            String wantedStatus = switch (statusFilter.getSelectedIndex()) {
                case 1 -> "ACTIVE"; case 2 -> "BLOCKED"; default -> null;
            };
            sorter.setRowFilter(new RowFilter<TableModel, Integer>() {
                @Override public boolean include(Entry<? extends TableModel, ? extends Integer> entry) {
                    Map<String, Object> user = users.get(entry.getIdentifier());
                    if (wantedStatus != null && !wantedStatus.equals(AdminData.text(user, "status"))) return false;
                    return AdminData.text(user, "display_name").toLowerCase(Locale.ROOT).contains(query)
                            || AdminData.text(user, "username").toLowerCase(Locale.ROOT).contains(query);
                }
            });
            summary.setText("Hiển thị " + table.getRowCount() + "/" + users.size()
                    + " tài khoản · " + blocked + " bị khóa · Khóa tài khoản sẽ kết thúc các phiên đăng nhập hiện tại.");
        };
        DocumentListener listener = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { updateFilter.run(); }
            @Override public void removeUpdate(DocumentEvent event) { updateFilter.run(); }
            @Override public void changedUpdate(DocumentEvent event) { updateFilter.run(); }
        };
        search.getDocument().addDocumentListener(listener);
        statusFilter.addActionListener(event -> updateFilter.run());
        updateFilter.run();
        table.getSelectionModel().addListSelectionListener(event -> {
            if (event.getValueIsAdjusting()) return;
            int selected = table.getSelectedRow();
            String status = selected < 0 ? "" : AdminData.text(
                    users.get(table.convertRowIndexToModel(selected)), "status");
            edit.setEnabled(selected >= 0);
            details.setEnabled(selected >= 0);
            delete.setEnabled(selected >= 0);
            resetPassword.setEnabled(selected >= 0);
            block.setEnabled("ACTIVE".equals(status));
            unblock.setEnabled("BLOCKED".equals(status));
        });
        create.addActionListener(event -> {
            AdminUserDialog.Input input = AdminUserDialog.showCreate(SwingUtilities.getWindowAncestor(this));
            if (input != null) onCreate.accept(input);
        });
        edit.addActionListener(event -> {
            int selected = table.getSelectedRow();
            if (selected < 0) return;
            Map<String, Object> user = users.get(table.convertRowIndexToModel(selected));
            AdminUserDialog.Input input = AdminUserDialog.showEdit(SwingUtilities.getWindowAncestor(this), user);
            if (input != null) onEdit.accept(AdminData.number(user, "id"), input);
        });
        delete.addActionListener(event -> {
            int selected = table.getSelectedRow();
            if (selected < 0) return;
            Map<String, Object> user = users.get(table.convertRowIndexToModel(selected));
            boolean confirmed = AdminDialog.confirm(this, "Xác nhận xóa người dùng",
                    "Xóa tài khoản " + AdminData.text(user, "display_name") + " ("
                            + AdminData.text(user, "username") + ")?\n"
                            + "Tài khoản sẽ không thể đăng nhập và sẽ biến mất khỏi danh sách. "
                            + "Lịch sử liên quan vẫn được lưu.",
                    "Xóa người dùng");
            if (confirmed) onDelete.accept(AdminData.number(user, "id"));
        });
        resetPassword.addActionListener(event -> {
            int selected = table.getSelectedRow();
            if (selected < 0) return;
            Map<String, Object> user = users.get(table.convertRowIndexToModel(selected));
            boolean confirmed = AdminDialog.confirm(this, "Khởi tạo lại mật khẩu",
                    "Tạo mật khẩu ngẫu nhiên mới cho " + AdminData.text(user, "display_name")
                            + " và gửi tới " + AdminData.text(user, "email") + "?\n"
                            + "Mật khẩu cũ sẽ không còn dùng được và các phiên đăng nhập hiện tại sẽ kết thúc.",
                    "Gửi mật khẩu mới");
            if (confirmed) onResetPassword.accept(AdminData.number(user, "id"));
        });
        block.addActionListener(event -> changeStatus(table, users, onStatusChange, "BLOCKED"));
        unblock.addActionListener(event -> changeStatus(table, users, onStatusChange, "ACTIVE"));

        surface.add(toolbar, BorderLayout.NORTH);
        surface.add(AdminTheme.scroll(table), BorderLayout.CENTER);
        surface.add(summary, BorderLayout.SOUTH);
        add(AdminTheme.page("Quản lý người dùng",
                "Tìm kiếm, lọc theo trạng thái và quản lý tài khoản. Nhấn Họ tên hoặc Ngày tạo để sắp xếp.", surface));
    }

    private void changeStatus(JTable table, List<Map<String, Object>> users,
                              BiConsumer<Long, String> onStatusChange, String status) {
        int selected = table.getSelectedRow();
        if (selected < 0) return;
        Map<String, Object> user = users.get(table.convertRowIndexToModel(selected));
        if ("BLOCKED".equals(status)) {
            boolean confirmed = AdminDialog.confirm(this, "Xác nhận khóa tài khoản",
                    "Khóa tài khoản " + AdminData.text(user, "display_name")
                            + "? Các phiên đăng nhập hiện tại sẽ kết thúc.",
                    "Khóa tài khoản");
            if (!confirmed) return;
        }
        onStatusChange.accept(AdminData.number(user, "id"), status);
    }
}
