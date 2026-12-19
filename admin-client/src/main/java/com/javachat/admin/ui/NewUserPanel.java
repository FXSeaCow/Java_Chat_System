package com.javachat.admin.ui;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.RowFilter;
import javax.swing.SortOrder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.TableModel;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class NewUserPanel extends JPanel {
    NewUserPanel(List<Map<String, Object>> users) {
        setLayout(new BorderLayout());
        JTable table = AdminTheme.table(AdminData.table(users, row -> new Object[] {
                AdminData.text(row, "display_name"), AdminData.text(row, "username"),
                AdminData.text(row, "email"), AdminData.sortableTime(row, "created_at"),
                AdminData.accountStatus(row)
        }), new Object[] {"Họ tên", "Tên đăng nhập", "Email", "Thời gian đăng ký", "Trạng thái"});
        AdminTheme.columnWidths(table, 170, 160, 230, 185, 145);
        TableRowSorter<TableModel> sorter = new TableRowSorter<>(table.getModel());
        table.setRowSorter(sorter);

        JPanel surface = AdminTheme.surface();
        surface.setLayout(new BorderLayout(0, 14));
        JPanel toolbar = new JPanel(new BorderLayout(12, 0));
        toolbar.setOpaque(false);
        JTextField search = AdminTheme.searchField("Lọc theo tên");
        search.setToolTipText("Lọc theo họ tên hoặc tên đăng nhập");
        JTextField emailSearch = AdminTheme.searchField("Lọc theo email");
        emailSearch.setToolTipText("Lọc theo email đăng ký");
        JPanel searches = new JPanel(new java.awt.GridLayout(1, 2, 8, 0));
        searches.setOpaque(false);
        searches.add(search);
        searches.add(emailSearch);
        toolbar.add(searches, BorderLayout.WEST);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        controls.setOpaque(false);
        JComboBox<String> period = new JComboBox<>(new String[] {"Tất cả thời gian", "7 ngày gần đây", "30 ngày gần đây", "90 ngày gần đây"});
        AdminTheme.styleComboBox(period);
        period.getAccessibleContext().setAccessibleName("Khoảng thời gian đăng ký");
        JComboBox<String> order = new JComboBox<>(new String[] {"Mới nhất", "Cũ nhất", "Tên A–Z", "Tên Z–A",
                "Email A–Z", "Email Z–A"});
        AdminTheme.styleComboBox(order);
        order.getAccessibleContext().setAccessibleName("Sắp xếp danh sách đăng ký");
        bindControls(search, emailSearch, period, order, sorter, users);
        controls.add(period);
        controls.add(order);
        toolbar.add(controls, BorderLayout.EAST);
        surface.add(toolbar, BorderLayout.NORTH);
        surface.add(AdminTheme.scroll(table), BorderLayout.CENTER);
        surface.add(new JLabel(users.size() + " tài khoản gần nhất · Dữ liệu Supabase."), BorderLayout.SOUTH);
        add(AdminTheme.page("Người dùng đăng ký mới", "Theo dõi tài khoản mới và trạng thái tài khoản.", surface));
    }

    private static void bindControls(JTextField search, JTextField emailSearch,
                                     JComboBox<String> period, JComboBox<String> order,
                                     TableRowSorter<TableModel> sorter, List<Map<String, Object>> users) {
        Runnable updateFilter = () -> {
            String query = search.getText().strip().toLowerCase(Locale.ROOT);
            String email = emailSearch.getText().strip().toLowerCase(Locale.ROOT);
            int days = switch (period.getSelectedIndex()) { case 1 -> 7; case 2 -> 30; case 3 -> 90; default -> 0; };
            Instant threshold = days == 0 ? Instant.MIN : Instant.now().minus(days, ChronoUnit.DAYS);
            sorter.setRowFilter(new RowFilter<>() {
                @Override public boolean include(Entry<? extends TableModel, ? extends Integer> entry) {
                    int row = entry.getIdentifier();
                    if (row < 0 || row >= users.size()) return false;
                    Map<String, Object> user = users.get(row);
                    if (days > 0) {
                        try {
                            if (Instant.parse(AdminData.text(user, "created_at")).isBefore(threshold)) return false;
                        } catch (RuntimeException error) { return false; }
                    }
                    if (!email.isEmpty()
                            && !AdminData.text(user, "email").toLowerCase(Locale.ROOT).contains(email)) return false;
                    if (query.isEmpty()) return true;
                    return AdminData.text(user, "display_name").toLowerCase(Locale.ROOT).contains(query)
                            || AdminData.text(user, "username").toLowerCase(Locale.ROOT).contains(query);
                }
            });
        };
        Runnable updateOrder = () -> {
            List<javax.swing.RowSorter.SortKey> keys = new ArrayList<>();
            switch (order.getSelectedIndex()) {
                case 1 -> keys.add(new javax.swing.RowSorter.SortKey(3, SortOrder.ASCENDING));
                case 2 -> keys.add(new javax.swing.RowSorter.SortKey(0, SortOrder.ASCENDING));
                case 3 -> keys.add(new javax.swing.RowSorter.SortKey(0, SortOrder.DESCENDING));
                case 4 -> keys.add(new javax.swing.RowSorter.SortKey(2, SortOrder.ASCENDING));
                case 5 -> keys.add(new javax.swing.RowSorter.SortKey(2, SortOrder.DESCENDING));
                default -> keys.add(new javax.swing.RowSorter.SortKey(3, SortOrder.DESCENDING));
            }
            sorter.setSortKeys(keys);
        };
        DocumentListener textListener = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { updateFilter.run(); }
            @Override public void removeUpdate(DocumentEvent event) { updateFilter.run(); }
            @Override public void changedUpdate(DocumentEvent event) { updateFilter.run(); }
        };
        search.getDocument().addDocumentListener(textListener);
        emailSearch.getDocument().addDocumentListener(textListener);
        period.addActionListener(event -> updateFilter.run());
        order.addActionListener(event -> updateOrder.run());
        updateFilter.run();
        updateOrder.run();
    }
}
