package com.javachat.admin.ui;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.TableRowSorter;
import javax.swing.RowSorter;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.List;
import java.util.Map;

final class GroupListPanel extends JPanel {
    GroupListPanel(List<Map<String, Object>> groups) {
        setLayout(new BorderLayout());
        JTable table = AdminTheme.table(AdminData.table(groups, row -> new Object[] {
                AdminData.text(row, "name"), AdminData.text(row, "owner_name"),
                AdminData.number(row, "member_count"), AdminData.number(row, "message_count"),
                AdminData.sortableTime(row, "created_at"), AdminData.sortableTime(row, "updated_at")
        }), new Object[] {"Tên nhóm", "Chủ nhóm", "Thành viên", "Tin nhắn", "Ngày tạo", "Hoạt động cuối"});
        AdminTheme.columnWidths(table, 240, 165, 95, 90, 160, 165);
        TableRowSorter<?> sorter = new TableRowSorter<>(table.getModel());
        table.setRowSorter(sorter);

        JPanel surface = AdminTheme.surface();
        surface.setLayout(new BorderLayout(0, 14));
        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setOpaque(false);
        JTextField search = AdminTheme.searchField("Tìm theo tên nhóm hoặc chủ nhóm");
        search.setToolTipText("Tìm theo tên nhóm hoặc chủ nhóm");
        LoginHistoryPanel.bindSearch(search, sorter);
        toolbar.add(search, BorderLayout.WEST);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JComboBox<String> order = new JComboBox<>(new String[] {
                "Mới tạo trước", "Cũ tạo trước", "Tên A–Z", "Tên Z–A"
        });
        AdminTheme.styleComboBox(order);
        order.addActionListener(event -> sorter.setSortKeys(List.of(switch (order.getSelectedIndex()) {
            case 1 -> new RowSorter.SortKey(4, javax.swing.SortOrder.ASCENDING);
            case 2 -> new RowSorter.SortKey(0, javax.swing.SortOrder.ASCENDING);
            case 3 -> new RowSorter.SortKey(0, javax.swing.SortOrder.DESCENDING);
            default -> new RowSorter.SortKey(4, javax.swing.SortOrder.DESCENDING);
        })));
        order.setSelectedIndex(0);
        actions.add(order);
        actions.add(AdminTheme.countBadge(groups.size() + " nhóm", AdminTheme.PRIMARY));
        JButton details = AdminTheme.button("Xem chi tiết", false);
        details.addActionListener(event -> showSelection(table, groups));
        actions.add(details);
        toolbar.add(actions, BorderLayout.EAST);
        surface.add(toolbar, BorderLayout.NORTH);
        surface.add(AdminTheme.scroll(table), BorderLayout.CENTER);
        surface.add(new JLabel("Chọn một nhóm để xem thông tin quản trị chi tiết · Dữ liệu Supabase."), BorderLayout.SOUTH);
        add(AdminTheme.page("Danh sách nhóm chat", "Kiểm tra quy mô, chủ sở hữu và mức độ hoạt động của nhóm.", surface));
    }

    private void showSelection(JTable table, List<Map<String, Object>> groups) {
        int row = table.getSelectedRow();
        if (row < 0) {
            AdminTheme.showMessageDialog(this, "Hãy chọn một nhóm trong danh sách.", "Chưa chọn nhóm", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        Map<String, Object> group = groups.get(table.convertRowIndexToModel(row));
        javax.swing.JTextArea details = new javax.swing.JTextArea(
                "Nhóm: " + AdminData.text(group, "name")
                        + "\nChủ nhóm: " + AdminData.text(group, "owner_name")
                        + "\nNgày tạo: " + AdminData.time(group, "created_at")
                        + "\nMô tả: " + AdminData.text(group, "description")
                        + "\n\nThành viên và quản trị viên:\n" + AdminData.text(group, "member_details"), 13, 44);
        details.setEditable(false);
        details.setLineWrap(true);
        details.setWrapStyleWord(true);
        details.setMargin(new java.awt.Insets(14, 16, 14, 16));
        details.setCaretPosition(0);
        AdminTheme.showMessageDialog(this, AdminTheme.scroll(details), "Chi tiết nhóm", JOptionPane.PLAIN_MESSAGE);
    }
}
