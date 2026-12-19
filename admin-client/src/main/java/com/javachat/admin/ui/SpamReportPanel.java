package com.javachat.admin.ui;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.RowFilter;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.RowSorter;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

final class SpamReportPanel extends JPanel {
    SpamReportPanel(List<Map<String, Object>> reports, BiConsumer<Long, String> onStatusChange,
                    java.util.function.LongConsumer onConfirmAndBlock) {
        setLayout(new BorderLayout());
        DefaultTableModel model = new DefaultTableModel(AdminData.table(reports, row -> new Object[] {
                "#" + AdminData.number(row, "id"), AdminData.text(row, "reporter_name"),
                AdminData.text(row, "reason"), AdminData.text(row, "target_name"),
                "@" + AdminData.text(row, "target_username"),
                AdminData.sortableTime(row, "target_last_login"),
                AdminData.sortableTime(row, "created_at"), statusLabel(AdminData.text(row, "status"))
        }), new Object[] {"Mã", "Người báo cáo", "Lý do", "Tài khoản bị báo cáo",
                "Tên đăng nhập", "Đăng nhập cuối", "Thời gian báo cáo", "Trạng thái"}) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        JTable table = AdminTheme.table(new Object[0][0], new Object[0]);
        table.setModel(model);
        AdminTheme.columnWidths(table, 70, 145, 180, 165, 125, 155, 165, 115);
        TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(model);
        table.setRowSorter(sorter);

        JPanel surface = AdminTheme.surface();
        surface.setLayout(new BorderLayout(0, 14));
        JPanel toolbar = new JPanel(new java.awt.GridLayout(2, 1, 0, 8));
        toolbar.setOpaque(false);
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filters.setOpaque(false);
        JTextField search = AdminTheme.searchField("Lọc theo tên, tên đăng nhập hoặc email");
        search.setPreferredSize(new java.awt.Dimension(230, 40));
        search.setToolTipText("Lọc theo tên, tên đăng nhập hoặc email của người bị báo cáo / người báo cáo");
        JTextField emailSearch = AdminTheme.searchField("Lọc theo email");
        emailSearch.setPreferredSize(new java.awt.Dimension(210, 40));
        emailSearch.setToolTipText("Lọc theo email người bị báo cáo hoặc người báo cáo");
        JComboBox<String> filter = new JComboBox<>(new String[] {"Tất cả báo cáo", "Chờ xử lý", "Đã xem", "Bỏ qua"});
        AdminTheme.styleComboBox(filter);
        filter.getAccessibleContext().setAccessibleName("Lọc trạng thái báo cáo");
        JComboBox<String> period = new JComboBox<>(new String[] {"Mọi thời gian", "7 ngày", "30 ngày"});
        AdminTheme.styleComboBox(period);
        JComboBox<String> order = new JComboBox<>(new String[] {"Mới nhất", "Cũ nhất", "Tên A–Z", "Tên Z–A"});
        AdminTheme.styleComboBox(order);
        Runnable applyFilter = () -> applyFilter(sorter, reports, search.getText(), emailSearch.getText(),
                filter.getSelectedIndex(), period.getSelectedIndex());
        filter.addActionListener(event -> applyFilter.run());
        period.addActionListener(event -> applyFilter.run());
        DocumentListener textListener = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { applyFilter.run(); }
            @Override public void removeUpdate(DocumentEvent event) { applyFilter.run(); }
            @Override public void changedUpdate(DocumentEvent event) { applyFilter.run(); }
        };
        search.getDocument().addDocumentListener(textListener);
        emailSearch.getDocument().addDocumentListener(textListener);
        order.addActionListener(event -> sorter.setSortKeys(List.of(switch (order.getSelectedIndex()) {
            case 1 -> new RowSorter.SortKey(6, javax.swing.SortOrder.ASCENDING);
            case 2 -> new RowSorter.SortKey(3, javax.swing.SortOrder.ASCENDING);
            case 3 -> new RowSorter.SortKey(3, javax.swing.SortOrder.DESCENDING);
            default -> new RowSorter.SortKey(6, javax.swing.SortOrder.DESCENDING);
        })));
        order.setSelectedIndex(0);
        filters.add(search);
        filters.add(emailSearch);
        filters.add(filter);
        filters.add(period);
        toolbar.add(filters);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JButton dismiss = AdminTheme.button("Bỏ qua", false);
        JButton review = AdminTheme.button("Đánh dấu đã xem", true);
        JButton evidence = AdminTheme.button("Xem bằng chứng", false);
        evidence.setEnabled(false);
        table.getSelectionModel().addListSelectionListener(event -> evidence.setEnabled(table.getSelectedRow() >= 0));
        dismiss.addActionListener(event -> updateStatus(table, reports, onStatusChange, "DISMISSED"));
        review.addActionListener(event -> updateStatus(table, reports, onStatusChange, "REVIEWED"));
        evidence.addActionListener(event -> showEvidence(table, reports, onConfirmAndBlock));
        actions.add(order);
        actions.add(evidence);
        actions.add(dismiss);
        actions.add(review);
        toolbar.add(actions);
        surface.add(toolbar, BorderLayout.NORTH);
        surface.add(AdminTheme.scroll(table), BorderLayout.CENTER);
        long pending = reports.stream().filter(row -> "PENDING".equals(AdminData.text(row, "status"))).count();
        surface.add(new JLabel(pending + " báo cáo đang chờ xử lý · Chọn một dòng để cập nhật Supabase."), BorderLayout.SOUTH);
        add(AdminTheme.page("Báo cáo spam", "Xem xét báo cáo và ghi nhận quyết định xử lý minh bạch.", surface));
    }

    private static void applyFilter(TableRowSorter<DefaultTableModel> sorter,
                                    List<Map<String, Object>> reports, String rawQuery, String rawEmail,
                                    int statusIndex, int periodIndex) {
        String query = rawQuery.trim().toLowerCase(Locale.ROOT);
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        String status = switch (statusIndex) {
            case 1 -> "PENDING"; case 2 -> "REVIEWED"; case 3 -> "DISMISSED"; default -> null;
        };
        int days = periodIndex == 1 ? 7 : periodIndex == 2 ? 30 : 0;
        Instant threshold = days == 0 ? Instant.MIN : Instant.now().minus(days, ChronoUnit.DAYS);
        sorter.setRowFilter(new RowFilter<>() {
            @Override public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                Map<String, Object> report = reports.get(entry.getIdentifier());
                if (status != null && !status.equals(AdminData.text(report, "status"))) return false;
                if (days != 0) {
                    try {
                        if (Instant.parse(AdminData.text(report, "created_at")).isBefore(threshold)) return false;
                    } catch (RuntimeException error) { return false; }
                }
                String targetEmail = AdminData.text(report, "target_email").toLowerCase(Locale.ROOT);
                String reporterEmail = AdminData.text(report, "reporter_email").toLowerCase(Locale.ROOT);
                if (!email.isEmpty() && !targetEmail.contains(email) && !reporterEmail.contains(email)) return false;
                return query.isEmpty()
                        || AdminData.text(report, "target_name").toLowerCase(Locale.ROOT).contains(query)
                        || AdminData.text(report, "target_username").toLowerCase(Locale.ROOT).contains(query)
                        || targetEmail.contains(query) || reporterEmail.contains(query);
            }
        });
    }

    private void showEvidence(JTable table, List<Map<String, Object>> reports,
                              java.util.function.LongConsumer onConfirmAndBlock) {
        int row = table.getSelectedRow();
        if (row < 0) return;
        Map<String, Object> report = reports.get(table.convertRowIndexToModel(row));
        long id = AdminData.number(report, "id");
        if (!report.containsKey("evidence_message_id")) {
            AdminDialog.notice(this, "Chưa có bằng chứng", "Hãy khởi động lại server bằng bản mới.", AdminDialog.Kind.WARNING);
            return;
        }
        boolean canBlock = "PENDING".equals(AdminData.text(report, "status"))
                && "ACTIVE".equals(AdminData.text(report, "target_status"));
        javax.swing.JTextArea evidence = new javax.swing.JTextArea(
                "Tài khoản bị báo cáo: @" + AdminData.text(report, "target_username")
                        + " · " + AdminData.text(report, "target_email")
                        + "\nNgười báo cáo: " + AdminData.text(report, "reporter_name")
                        + " · " + AdminData.text(report, "reporter_email")
                        + "\nLý do: " + AdminData.text(report, "reason")
                        + "\n\nGhi chú người báo cáo:\n" + evidenceText(report, "details")
                        + "\n\nTin nhắn #" + AdminData.number(report, "evidence_message_id")
                        + " · " + AdminData.time(report, "evidence_sent_at")
                        + "\n" + evidenceText(report, "evidence_content")
                        + "\n\nTệp đính kèm:\n" + evidenceText(report, "evidence_attachments"),
                14, 52);
        evidence.setEditable(false);
        evidence.setLineWrap(true);
        evidence.setWrapStyleWord(true);
        evidence.setMargin(new java.awt.Insets(12, 14, 12, 14));
        evidence.setCaretPosition(0);
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setOpaque(false);
        content.add(AdminTheme.scroll(evidence), BorderLayout.CENTER);
        String title = "Bằng chứng báo cáo #" + id;
        if (canBlock) {
            content.add(new JLabel("Xác nhận sẽ đánh dấu báo cáo đã xem và đăng xuất tài khoản bị khóa."),
                    BorderLayout.SOUTH);
            if (AdminDialog.panel(this, title, content, "Xác nhận và khóa tài khoản", true, 644))
                onConfirmAndBlock.accept(id);
        } else {
            AdminDialog.panel(this, title, content, null, false, 644);
        }
    }

    private static String evidenceText(Map<String, Object> report, String key) {
        return report.get(key) instanceof String text && !text.isBlank() ? text : "Không có.";
    }

    private static String statusLabel(String status) {
        return switch (status) {
            case "PENDING" -> "Chờ xử lý";
            case "REVIEWED" -> "Đã xem";
            case "DISMISSED" -> "Bỏ qua";
            default -> status;
        };
    }

    private void updateStatus(JTable table, List<Map<String, Object>> reports,
                              BiConsumer<Long, String> onStatusChange, String status) {
        int row = table.getSelectedRow();
        if (row < 0) {
            AdminDialog.notice(this, "Chưa chọn báo cáo", "Hãy chọn một báo cáo trước khi xử lý.", AdminDialog.Kind.WARNING);
            return;
        }
        int modelRow = table.convertRowIndexToModel(row);
        if (!"PENDING".equals(AdminData.text(reports.get(modelRow), "status"))) {
            AdminDialog.notice(this, "Báo cáo đã xử lý", "Chỉ có thể cập nhật báo cáo đang chờ xử lý.", AdminDialog.Kind.INFO);
            return;
        }
        onStatusChange.accept(AdminData.number(reports.get(modelRow), "id"), status);
    }
}
