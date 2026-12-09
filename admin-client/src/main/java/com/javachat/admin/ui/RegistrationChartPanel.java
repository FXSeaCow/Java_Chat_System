package com.javachat.admin.ui;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class RegistrationChartPanel extends JPanel {
    private static final Locale VIETNAMESE = Locale.forLanguageTag("vi-VN");

    RegistrationChartPanel(List<Map<String, Object>> trend) {
        setLayout(new BorderLayout());
        Set<Integer> availableYears = new LinkedHashSet<>();
        for (Map<String, Object> row : trend) availableYears.add(month(row).getYear());
        List<Integer> years = new ArrayList<>(availableYears);
        years.sort(java.util.Comparator.reverseOrder());

        JPanel surface = AdminTheme.surface();
        surface.setLayout(new BorderLayout(0, 16));
        JPanel summary = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        summary.setOpaque(false);
        JLabel totalBadge = AdminTheme.countBadge("0 đăng ký", AdminTheme.PRIMARY);
        summary.add(totalBadge);
        JComboBox<Integer> year = new JComboBox<>(years.toArray(Integer[]::new));
        AdminTheme.styleComboBox(year);
        year.getAccessibleContext().setAccessibleName("Năm thống kê đăng ký");
        summary.add(new JLabel("Năm:"));
        summary.add(year);
        surface.add(summary, BorderLayout.NORTH);

        JPanel visualization = new JPanel(new BorderLayout(0, 12));
        visualization.setOpaque(false);
        JPanel chartHolder = new JPanel(new BorderLayout());
        chartHolder.setOpaque(false);
        visualization.add(chartHolder, BorderLayout.CENTER);
        DefaultTableModel dataModel = new DefaultTableModel(new Object[0][0], new Object[0]) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        JTable data = AdminTheme.table(new Object[0][0], new Object[0]);
        data.setModel(dataModel);
        DefaultTableCellRenderer registrationCountRenderer = new DefaultTableCellRenderer();
        registrationCountRenderer.setHorizontalAlignment(SwingConstants.CENTER);
        var header = data.getTableHeader();
        var themedHeaderRenderer = header.getDefaultRenderer();
        header.setDefaultRenderer((table, value, selected, focused, row, column) -> {
            JLabel label = (JLabel) themedHeaderRenderer.getTableCellRendererComponent(
                    table, value, selected, focused, row, column);
            label.setHorizontalAlignment(table.convertColumnIndexToModel(column) == 1
                    ? SwingConstants.CENTER : SwingConstants.LEADING);
            return label;
        });
        data.setPreferredScrollableViewportSize(new Dimension(700, 70));
        visualization.add(AdminTheme.scroll(data), BorderLayout.SOUTH);
        surface.add(visualization, BorderLayout.CENTER);
        surface.add(new JLabel("Dữ liệu Supabase · Thống kê số tài khoản mới theo từng tháng."), BorderLayout.SOUTH);

        Runnable refresh = () -> {
            Integer selectedYear = (Integer) year.getSelectedItem();
            if (selectedYear == null) return;
            String[] labels = new String[12];
            int[] registrations = new int[12];
            for (int index = 0; index < 12; index++) labels[index] = "T" + (index + 1);
            for (Map<String, Object> row : trend) {
                LocalDate value = month(row);
                if (value.getYear() == selectedYear)
                    registrations[value.getMonthValue() - 1] = (int) AdminData.number(row, "registrations");
            }
            int total = java.util.Arrays.stream(registrations).sum();
            totalBadge.setText(total + " đăng ký");
            chartHolder.removeAll();
            chartHolder.add(new LineChart("Đăng ký mới năm " + selectedYear, labels, registrations,
                    Math.max(4, java.util.Arrays.stream(registrations).max().orElse(0))), BorderLayout.CENTER);
            Object[][] rows = new Object[12][2];
            for (int index = 0; index < 12; index++) {
                rows[index][0] = LocalDate.of(selectedYear, index + 1, 1).getMonth()
                        .getDisplayName(TextStyle.FULL, VIETNAMESE);
                rows[index][1] = registrations[index];
            }
            dataModel.setDataVector(rows, new Object[] {"Tháng", "Số người đăng ký"});
            AdminTheme.columnWidths(data, 260, 220);
            data.getColumnModel().getColumn(1).setCellRenderer(registrationCountRenderer);
            chartHolder.revalidate();
            chartHolder.repaint();
        };
        year.addActionListener(event -> refresh.run());
        refresh.run();
        add(AdminTheme.page("Biểu đồ đăng ký mới theo tháng", "Theo dõi số tài khoản mới trong từng tháng của năm.", surface));
    }

    private static LocalDate month(Map<String, Object> row) {
        return LocalDate.parse(AdminData.text(row, "month"));
    }

    private static final class LineChart extends JPanel {
        private final String title;
        private final String[] labels;
        private final int[] values;
        private final int max;

        LineChart(String title, String[] labels, int[] values, int max) {
            this.title = title;
            this.labels = labels.clone();
            this.values = values.clone();
            this.max = max;
            setOpaque(false);
            setPreferredSize(new Dimension(700, 360));
            setToolTipText(title);
            getAccessibleContext().setAccessibleName("Biểu đồ " + title.toLowerCase(VIETNAMESE));
            getAccessibleContext().setAccessibleDescription("Số tài khoản đăng ký mới theo tháng trong năm đã chọn.");
        }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int left = 52, right = 28, top = 34, bottom = 44;
            int width = Math.max(1, getWidth() - left - right);
            int height = Math.max(1, getHeight() - top - bottom);
            FontMetrics metrics = g.getFontMetrics(AdminTheme.BODY);
            g.setFont(AdminTheme.BODY);
            g.setColor(AdminTheme.TEXT);
            g.drawString(title, left, 18);
            for (int index = 0; index <= 4; index++) {
                int tick = index * max / 4;
                int y = top + height - index * height / 4;
                g.setColor(AdminTheme.BORDER);
                g.drawLine(left, y, left + width, y);
                g.setColor(AdminTheme.MUTED);
                String label = String.valueOf(tick);
                g.drawString(label, left - metrics.stringWidth(label) - 10, y + 5);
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
                g.setColor(Color.WHITE);
                g.fillOval(x - 5, y - 5, 10, 10);
                g.setColor(AdminTheme.PRIMARY);
                g.setStroke(new BasicStroke(2));
                g.drawOval(x - 5, y - 5, 10, 10);
                g.setColor(AdminTheme.MUTED);
                g.drawString(labels[index], x - metrics.stringWidth(labels[index]) / 2, top + height + 26);
            }
            g.dispose();
        }
    }
}
