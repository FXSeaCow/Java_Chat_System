package com.javachat.admin.ui;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.RowFilter;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.List;
import java.util.Map;

final class LoginHistoryPanel extends JPanel {
    LoginHistoryPanel(List<Map<String, Object>> sessions) {
        this(sessions, true);
    }

    LoginHistoryPanel(List<Map<String, Object>> sessions, boolean showFriends) {
        setLayout(new BorderLayout());
        JTable table = AdminTheme.table(AdminData.table(sessions, row -> new Object[] {
                AdminData.text(row, "display_name"), "@" + AdminData.text(row, "username"),
                switch (AdminData.text(row, "role")) {
                    case "ADMIN" -> "Admin";
                    case "USER" -> "Client";
                    default -> "—";
                },
                row.get("friend_count") instanceof Number count ? count.longValue() : null,
                AdminData.text(row, "device_info"), AdminData.text(row, "ip_address"),
                AdminData.sortableTime(row, "logged_in_at"), AdminData.text(row, "session_status")
        }), new Object[] {"Người dùng", "Tên đăng nhập", "Vai trò", "Số bạn bè", "Thiết bị", "Địa chỉ IP", "Đăng nhập lúc", "Trạng thái"});
        AdminTheme.columnWidths(table, 145, 135, 110, 100, 175, 125, 165, 140);
        if (!showFriends) table.removeColumn(table.getColumnModel().getColumn(3));
        TableRowSorter<?> sorter = new TableRowSorter<>(table.getModel());
        sorter.setComparator(3, java.util.Comparator.comparingLong(value -> ((Number) value).longValue()));
        table.setRowSorter(sorter);

        JPanel surface = AdminTheme.surface();
        surface.setLayout(new BorderLayout(0, 14));
        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setOpaque(false);
        String hint = showFriends ? "Tìm người dùng, tên đăng nhập, thiết bị hoặc IP"
                : "Tìm theo thiết bị hoặc địa chỉ IP";
        JTextField search = AdminTheme.searchField(showFriends ? "Tìm phiên đăng nhập…" : "Tìm thiết bị hoặc IP…");
        search.setToolTipText(hint);
        search.getAccessibleContext().setAccessibleDescription(hint);
        toolbar.add(search, BorderLayout.WEST);
        JComboBox<String> period = new JComboBox<>(new String[] {"Tất cả", "7 ngày gần đây", "30 ngày gần đây"});
        AdminTheme.styleComboBox(period);
        period.getAccessibleContext().setAccessibleName("Khoảng thời gian");
        JComboBox<String> role = new JComboBox<>(new String[] {"Mọi vai trò", "Admin", "Client"});
        AdminTheme.styleComboBox(role);
        role.getAccessibleContext().setAccessibleName("Vai trò tài khoản");
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        filters.setOpaque(false);
        if (showFriends) filters.add(role);
        filters.add(period);
        AdminData.bindDateFilter(search, period, sorter, sessions, "logged_in_at", role);
        toolbar.add(filters, BorderLayout.EAST);
        if (showFriends && sessions.stream().anyMatch(row -> !row.containsKey("role") || !row.containsKey("friend_count"))) {
            JPanel top = new JPanel(new BorderLayout(0, 8));
            top.setOpaque(false);
            top.add(toolbar, BorderLayout.NORTH);
            JLabel notice = new JLabel("Server chưa gửi vai trò hoặc số bạn bè. Hãy khởi động lại server bằng bản mới.");
            notice.setForeground(AdminTheme.WARNING);
            top.add(notice, BorderLayout.SOUTH);
            surface.add(top, BorderLayout.NORTH);
        } else {
            surface.add(toolbar, BorderLayout.NORTH);
        }
        surface.add(AdminTheme.scroll(table), BorderLayout.CENTER);
        JLabel count = new JLabel();
        Runnable updateCount = () -> count.setText("Hiển thị " + sorter.getViewRowCount() + "/" + sessions.size()
                + " phiên đăng nhập gần nhất · Dữ liệu Supabase");
        sorter.addRowSorterListener(event -> updateCount.run());
        updateCount.run();
        surface.add(count, BorderLayout.SOUTH);
        add(AdminTheme.page("Lịch sử đăng nhập", "Theo dõi thiết bị, IP và thời điểm truy cập tài khoản.", surface));
    }

    static void bindSearch(JTextField search, TableRowSorter<?> sorter) {
        search.getDocument().addDocumentListener(new DocumentListener() {
            private void update() {
                String value = search.getText().trim();
                sorter.setRowFilter(value.isEmpty() ? null : RowFilter.regexFilter("(?i)" + java.util.regex.Pattern.quote(value)));
            }
            @Override public void insertUpdate(DocumentEvent event) { update(); }
            @Override public void removeUpdate(DocumentEvent event) { update(); }
            @Override public void changedUpdate(DocumentEvent event) { update(); }
        });
    }
}
