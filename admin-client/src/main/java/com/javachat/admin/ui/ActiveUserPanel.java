package com.javachat.admin.ui;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.geom.Path2D;
import java.text.Collator;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.List;
import java.util.*;

/** JC-129: per-user activity statistics, filters, sorting and monthly chart. */
final class ActiveUserPanel extends JPanel {
    private static final Locale VIETNAMESE = Locale.forLanguageTag("vi-VN");

    ActiveUserPanel(List<Map<String, Object>> statistics, List<Map<String, Object>> trend,
                    com.javachat.admin.net.AdminApiClient api) {
        setLayout(new BorderLayout());
        DefaultTableModel model = new DefaultTableModel(new Object[0][0], columns()) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
            @Override public Class<?> getColumnClass(int column) {
                return column >= 3 && column <= 5 ? Long.class : Object.class;
            }
        };
        JTable table = AdminTheme.table(new Object[0][0], new Object[0]);
        table.setModel(model);
        TableRowSorter<TableModel> sorter = new TableRowSorter<>(model);
        table.setRowSorter(sorter);

        JPanel toolbar = new JPanel(new BorderLayout(12, 0));
        toolbar.setOpaque(false);
        JTextField nameFilter = AdminTheme.searchField("Lọc theo họ tên");
        JPanel searchControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        searchControls.setOpaque(false);
        searchControls.add(nameFilter);
        JButton customRange = AdminTheme.button("Chọn khoảng ngày", false);
        searchControls.add(customRange);
        toolbar.add(searchControls, BorderLayout.NORTH);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        controls.setOpaque(false);
        JComboBox<String> period = combo("Khoảng thống kê", "7 ngày", "30 ngày", "90 ngày", "365 ngày", "Toàn bộ");
        JComboBox<String> sort = combo("Sắp xếp", "Tên A–Z", "Tên Z–A", "Mới nhất", "Cũ nhất");
        JComboBox<String> metric = combo("Loại hoạt động", "Lần mở app", "Người đã chat", "Nhóm đã tương tác");
        JComboBox<String> comparison = combo("Phép so sánh", "Mọi số lượng", "Bằng", "Nhỏ hơn", "Lớn hơn");
        JSpinner count = new JSpinner(new SpinnerNumberModel(0, 0, 1_000_000, 1));
        AdminTheme.styleSpinner(count);
        count.setEnabled(false);
        controls.add(period); controls.add(sort); controls.add(metric); controls.add(comparison); controls.add(count);
        toolbar.add(controls, BorderLayout.CENTER);

        JLabel note = new JLabel();
        note.setForeground(AdminTheme.MUTED);
        List<Map<String, Object>> visibleRows = new ArrayList<>();
        List<Map<String, Object>> customRows = new ArrayList<>();
        Runnable rebuild = () -> {
            visibleRows.clear();
            String selectedPeriod = String.valueOf(period.getSelectedItem());
            if (period.getSelectedIndex() == 5) {
                visibleRows.addAll(customRows);
            } else {
                statistics.stream().filter(row -> selectedPeriod.equals(AdminData.text(row, "period")))
                        .forEach(visibleRows::add);
            }
            model.setDataVector(AdminData.table(visibleRows, row -> new Object[] {
                    AdminData.text(row, "display_name"), AdminData.text(row, "username"),
                    AdminData.sortableTime(row, "created_at"), AdminData.number(row, "app_open_count"),
                    AdminData.number(row, "chat_user_count"), AdminData.number(row, "group_chat_count"),
                    AdminData.sortableTime(row, "last_activity")
            }), columns());
            configureComparators(sorter);
            applySort(sorter, sort.getSelectedIndex());
            AdminTheme.columnWidths(table, 190, 145, 145, 105, 115, 145, 155);
            note.setText(visibleRows.size() + " người dùng · Dữ liệu trong "
                    + selectedPeriod.toLowerCase(VIETNAMESE) + " · Mỗi người chat/nhóm chỉ tính một lần.");
        };
        Runnable applyFilter = () -> {
            String query = normalize(nameFilter.getText().trim());
            int mode = comparison.getSelectedIndex();
            long target = ((Number) count.getValue()).longValue();
            count.setEnabled(mode != 0);
            int metricColumn = metric.getSelectedIndex() + 3;
            sorter.setRowFilter(new RowFilter<>() {
                @Override public boolean include(Entry<? extends TableModel, ? extends Integer> entry) {
                    if (!normalize(String.valueOf(entry.getValue(0))).contains(query)) return false;
                    long value = ((Number) entry.getValue(metricColumn)).longValue();
                    return switch (mode) {
                        case 1 -> value == target;
                        case 2 -> value < target;
                        case 3 -> value > target;
                        default -> true;
                    };
                }
            });
        };
        nameFilter.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { applyFilter.run(); }
            @Override public void removeUpdate(DocumentEvent event) { applyFilter.run(); }
            @Override public void changedUpdate(DocumentEvent event) { applyFilter.run(); }
        });
        period.addActionListener(event -> { rebuild.run(); applyFilter.run(); });
        customRange.addActionListener(event -> chooseRange(api, customRange, period, customRows));
        metric.addActionListener(event -> applyFilter.run());
        comparison.addActionListener(event -> applyFilter.run());
        count.addChangeListener(event -> applyFilter.run());
        sort.addActionListener(event -> applySort(sorter, sort.getSelectedIndex()));

        JPanel tableArea = new JPanel(new BorderLayout(0, 10));
        tableArea.setOpaque(false);
        tableArea.add(toolbar, BorderLayout.NORTH);
        tableArea.add(AdminTheme.scroll(table), BorderLayout.CENTER);
        tableArea.add(note, BorderLayout.SOUTH);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableArea, monthlyChart(trend));
        split.setBorder(null);
        split.setOpaque(false);
        split.setResizeWeight(.58);
        split.setDividerSize(10);
        split.setContinuousLayout(true);
        rebuild.run(); applyFilter.run(); applySort(sorter, 0);

        JPanel surface = AdminTheme.surface();
        surface.setLayout(new BorderLayout());
        surface.add(split);
        add(AdminTheme.page("Người dùng hoạt động",
                "Thống kê mở ứng dụng, người chat và nhóm chat theo khoảng thời gian.", surface));
    }

    private void chooseRange(com.javachat.admin.net.AdminApiClient api, JButton button,
                             JComboBox<String> period, List<Map<String, Object>> customRows) {
        JTextField from = new JTextField(LocalDate.now().minusDays(6).toString(), 12);
        JTextField to = new JTextField(LocalDate.now().toString(), 12);
        AdminTheme.styleField(from);
        AdminTheme.styleField(to);
        JPanel fields = new JPanel(new GridLayout(2, 2, 12, 8));
        fields.setOpaque(false);
        JLabel fromLabel = new JLabel("Từ ngày (YYYY-MM-DD)");
        JLabel toLabel = new JLabel("Đến ngày (YYYY-MM-DD)");
        fromLabel.setLabelFor(from);
        toLabel.setLabelFor(to);
        fields.add(fromLabel);
        fields.add(toLabel);
        fields.add(from);
        fields.add(to);
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        while (AdminTheme.showConfirmDialog(this, fields, "Khoảng ngày hoạt động",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            try {
                LocalDate first = LocalDate.parse(from.getText().strip());
                LocalDate last = LocalDate.parse(to.getText().strip());
                if (last.isBefore(first)) throw new java.time.DateTimeException("Invalid range");
                String start = first.atStartOfDay(zone).toOffsetDateTime().toString();
                String end = last.plusDays(1).atStartOfDay(zone).toOffsetDateTime().toString();
                button.setEnabled(false);
                new SwingWorker<List<Map<String, Object>>, Void>() {
                    @Override protected List<Map<String, Object>> doInBackground() throws Exception {
                        return AdminData.rows(api.activityInRange(start, end), "activeUsers");
                    }

                    @Override protected void done() {
                        button.setEnabled(true);
                        try {
                            List<Map<String, Object>> rows = get();
                            customRows.clear();
                            customRows.addAll(rows);
                            if (period.getItemCount() > 5) period.removeItemAt(5);
                            period.addItem(first + " → " + last);
                            period.setSelectedIndex(5);
                        } catch (InterruptedException error) {
                            Thread.currentThread().interrupt();
                        } catch (java.util.concurrent.ExecutionException error) {
                            AdminTheme.showMessageDialog(ActiveUserPanel.this, error.getCause().getMessage(),
                                    "Không tải được thống kê", JOptionPane.ERROR_MESSAGE);
                        }
                    }
                }.execute();
                return;
            } catch (java.time.DateTimeException error) {
                AdminTheme.showMessageDialog(this, "Nhập ngày hợp lệ theo YYYY-MM-DD. Ngày kết thúc phải từ ngày bắt đầu.");
            }
        }
    }

    private static JPanel monthlyChart(List<Map<String, Object>> trend) {
        JPanel panel = new JPanel(new BorderLayout(12, 0));
        panel.setOpaque(false);
        Set<Integer> yearSet = new LinkedHashSet<>();
        trend.forEach(row -> yearSet.add(month(row).getYear()));
        List<Integer> years = new ArrayList<>(yearSet);
        years.sort(Comparator.reverseOrder());
        JComboBox<Integer> year = new JComboBox<>(years.toArray(Integer[]::new));
        AdminTheme.styleComboBox(year);
        JPanel header = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        header.setOpaque(false);
        JLabel total = AdminTheme.countBadge("0 người hoạt động", AdminTheme.PRIMARY);
        header.add(new JLabel("Biểu đồ người mở ứng dụng theo tháng · Năm:"));
        header.add(year); header.add(total);
        panel.add(header, BorderLayout.NORTH);
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        panel.add(holder, BorderLayout.CENTER);
        Runnable refresh = () -> {
            Integer selected = (Integer) year.getSelectedItem();
            if (selected == null) return;
            int[] values = new int[12];
            String[] labels = new String[12];
            for (int index = 0; index < 12; index++) labels[index] = "T" + (index + 1);
            for (Map<String, Object> row : trend) {
                LocalDate value = month(row);
                if (value.getYear() == selected)
                    values[value.getMonthValue() - 1] = (int) AdminData.number(row, "active_users");
            }
            total.setText(Arrays.stream(values).sum() + " lượt người theo tháng");
            holder.removeAll(); holder.add(new ActivityChart(labels, values), BorderLayout.CENTER);
            holder.revalidate(); holder.repaint();
        };
        year.addActionListener(event -> refresh.run());
        refresh.run();
        return panel;
    }

    private static Object[] columns() {
        return new Object[] {"Họ tên", "Tên đăng nhập", "Ngày tạo", "Lần mở app",
                "Người đã chat", "Nhóm đã tương tác", "Hoạt động cuối"};
    }

    private static void applySort(TableRowSorter<TableModel> sorter, int selected) {
        int column = selected < 2 ? 0 : 2;
        SortOrder order = selected == 1 || selected == 2 ? SortOrder.DESCENDING : SortOrder.ASCENDING;
        sorter.setSortKeys(List.of(new RowSorter.SortKey(column, order)));
    }

    private static void configureComparators(TableRowSorter<TableModel> sorter) {
        Collator vietnamese = Collator.getInstance(VIETNAMESE);
        vietnamese.setStrength(Collator.PRIMARY);
        sorter.setComparator(0, vietnamese::compare);
        sorter.setComparator(2, Comparator.comparing(Object::toString));
    }

    private static JComboBox<String> combo(String accessibleName, String... values) {
        JComboBox<String> combo = new JComboBox<>(values);
        AdminTheme.styleComboBox(combo);
        combo.getAccessibleContext().setAccessibleName(accessibleName);
        return combo;
    }

    private static LocalDate month(Map<String, Object> row) {
        return LocalDate.parse(AdminData.text(row, "month"));
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .replace('đ', 'd').replace('Đ', 'D').toLowerCase(Locale.ROOT);
    }

    private static final class ActivityChart extends JPanel {
        private final String[] labels;
        private final int[] values;
        private final int max;

        ActivityChart(String[] labels, int[] values) {
            this.labels = labels.clone();
            this.values = values.clone();
            max = Math.max(4, Arrays.stream(values).max().orElse(0));
            setOpaque(false);
            setPreferredSize(new Dimension(700, 220));
            getAccessibleContext().setAccessibleName("Biểu đồ người dùng hoạt động theo tháng");
        }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int left = 45, right = 25, top = 16, bottom = 34;
            int width = Math.max(1, getWidth() - left - right);
            int height = Math.max(1, getHeight() - top - bottom);
            g.setFont(AdminTheme.BODY);
            FontMetrics metrics = g.getFontMetrics();
            for (int index = 0; index <= 4; index++) {
                int tick = index * max / 4;
                int y = top + height - index * height / 4;
                g.setColor(AdminTheme.BORDER); g.drawLine(left, y, left + width, y);
                g.setColor(AdminTheme.MUTED);
                String label = String.valueOf(tick);
                g.drawString(label, left - metrics.stringWidth(label) - 8, y + 5);
            }
            Path2D line = new Path2D.Double();
            for (int index = 0; index < values.length; index++) {
                double x = left + index * (width / 11.0);
                double y = top + height - values[index] * (height / (double) max);
                if (index == 0) line.moveTo(x, y); else line.lineTo(x, y);
            }
            g.setColor(AdminTheme.PRIMARY);
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(line);
            for (int index = 0; index < values.length; index++) {
                int x = left + (int) Math.round(index * (width / 11.0));
                int y = top + height - values[index] * height / max;
                g.fillOval(x - 4, y - 4, 8, 8);
                g.setColor(AdminTheme.MUTED);
                g.drawString(labels[index], x - metrics.stringWidth(labels[index]) / 2, top + height + 24);
                g.setColor(AdminTheme.PRIMARY);
            }
            g.dispose();
        }
    }
}
