package com.javachat.user.ui.account;

import com.javachat.user.ui.chat.ChatTheme;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;

/** A date-only field: the visible value cannot be edited as free text. */
final class DatePickerField extends JPanel {
    private final DateTimeFormatter formatter;
    private final Runnable onChange;
    private final JLabel valueLabel = new JLabel("Chọn ngày sinh");
    private final JButton open = new JButton("Chọn ngày");
    private LocalDate value;

    DatePickerField(DateTimeFormatter formatter, Runnable onChange) {
        super(new BorderLayout(8, 0));
        this.formatter = formatter;
        this.onChange = onChange;
        setBackground(Color.WHITE);
        setPreferredSize(new Dimension(160, 49));
        valueLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        valueLabel.setForeground(ChatTheme.MUTED);
        add(valueLabel, BorderLayout.CENTER);
        open.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        open.setForeground(ChatTheme.TEAL_DARK);
        open.setContentAreaFilled(false);
        open.setFocusPainted(false);
        open.setBorder(BorderFactory.createEmptyBorder(0, 3, 0, 0));
        open.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        open.addActionListener(event -> showCalendar());
        add(open, BorderLayout.EAST);
    }

    LocalDate getDate() {
        return value;
    }

    void setDate(LocalDate date) {
        value = date;
        valueLabel.setText(date == null ? "Chọn ngày sinh" : formatter.format(date));
        valueLabel.setForeground(date == null ? ChatTheme.MUTED : ChatTheme.INK);
    }

    @Override public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (open != null) open.setEnabled(enabled);
        if (valueLabel != null) valueLabel.setForeground(!enabled ? ChatTheme.MUTED
                : value == null ? ChatTheme.MUTED : ChatTheme.INK);
    }

    @Override public boolean requestFocusInWindow() {
        return open.requestFocusInWindow();
    }

    private void showCalendar() {
        if (!isEnabled()) return;
        LocalDate today = LocalDate.now();
        LocalDate shown = value == null ? today.minusYears(20) : value;
        JPopupMenu popup = new JPopupMenu();
        popup.setBorder(BorderFactory.createLineBorder(ChatTheme.BORDER));
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBackground(Color.WHITE);
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel selectors = new JPanel(new GridLayout(1, 2, 8, 0));
        selectors.setOpaque(false);
        JComboBox<String> months = new JComboBox<>();
        for (int month = 1; month <= 12; month++) months.addItem("Tháng " + month);
        months.setSelectedIndex(shown.getMonthValue() - 1);
        JComboBox<Integer> years = new JComboBox<>();
        for (int year = today.getYear(); year >= 1900; year--) years.addItem(year);
        years.setSelectedItem(Math.max(1900, Math.min(today.getYear(), shown.getYear())));
        selectors.add(months);
        selectors.add(years);
        content.add(selectors, BorderLayout.NORTH);

        JPanel days = new JPanel(new GridLayout(0, 7, 3, 3));
        days.setOpaque(false);
        Runnable refreshDays = () -> populateDays(days, popup, (Integer) years.getSelectedItem(),
                months.getSelectedIndex() + 1, today.minusDays(1));
        months.addActionListener(event -> refreshDays.run());
        years.addActionListener(event -> refreshDays.run());
        refreshDays.run();
        content.add(days, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        footer.setOpaque(false);
        JButton clear = new JButton("Bỏ ngày sinh");
        clear.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        clear.setForeground(ChatTheme.TEAL_DARK);
        clear.setContentAreaFilled(false);
        clear.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        clear.setEnabled(value != null);
        clear.addActionListener(event -> {
            setDate(null);
            onChange.run();
            popup.setVisible(false);
        });
        footer.add(clear);
        content.add(footer, BorderLayout.SOUTH);
        popup.add(content);
        popup.show(this, 0, getHeight());
    }

    private void populateDays(JPanel days, JPopupMenu popup, int year, int month, LocalDate latest) {
        days.removeAll();
        for (String weekday : new String[] {"T2", "T3", "T4", "T5", "T6", "T7", "CN"}) {
            JLabel label = new JLabel(weekday, SwingConstants.CENTER);
            label.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            label.setForeground(ChatTheme.MUTED);
            days.add(label);
        }
        YearMonth current = YearMonth.of(year, month);
        for (int blank = 1; blank < current.atDay(1).getDayOfWeek().getValue(); blank++)
            days.add(new JLabel());
        for (int day = 1; day <= current.lengthOfMonth(); day++) {
            LocalDate candidate = current.atDay(day);
            JButton button = new JButton(Integer.toString(day));
            button.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            button.setFocusPainted(false);
            button.setMargin(new java.awt.Insets(5, 6, 5, 6));
            button.setPreferredSize(new Dimension(34, 32));
            button.setEnabled(!candidate.isAfter(latest));
            button.getAccessibleContext().setAccessibleName(formatter.format(candidate));
            if (candidate.equals(value)) {
                button.setBackground(ChatTheme.TEAL_PALE);
                button.setForeground(ChatTheme.TEAL_DARK);
            } else {
                button.setBackground(Color.WHITE);
            }
            button.addActionListener(event -> {
                setDate(candidate);
                onChange.run();
                popup.setVisible(false);
            });
            days.add(button);
        }
        days.revalidate();
        days.repaint();
        if (popup.isVisible()) popup.pack();
    }
}
