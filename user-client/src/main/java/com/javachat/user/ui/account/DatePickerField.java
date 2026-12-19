package com.javachat.user.ui.account;

import com.javachat.user.ui.chat.ChatTheme;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.SwingConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicComboBoxUI;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Objects;

/** A birth-date field that accepts typed dates or a selection from the calendar. */
final class DatePickerField extends JPanel {
    private static final DateTimeFormatter INPUT_DATE = DateTimeFormatter.ofPattern("d/M/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final Color HOVER = new Color(235, 248, 244);
    private static final Color DISABLED = new Color(179, 190, 187);
    private final DateTimeFormatter formatter;
    private final Runnable onChange;
    private final JTextField dateInput = new PlaceholderField();
    private final JButton open = new JButton("Lịch");

    DatePickerField(DateTimeFormatter formatter, Runnable onChange) {
        super(new BorderLayout(8, 0));
        this.formatter = formatter;
        this.onChange = onChange;
        setBackground(Color.WHITE);
        setPreferredSize(new Dimension(160, 49));

        dateInput.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        dateInput.setForeground(ChatTheme.INK);
        dateInput.setBorder(BorderFactory.createEmptyBorder(0, 13, 0, 0));
        dateInput.setToolTipText("Nhập ngày sinh theo dạng dd/MM/yyyy");
        dateInput.getAccessibleContext().setAccessibleName("Ngày sinh (dd/MM/yyyy)");
        dateInput.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { onChange.run(); }
            @Override public void removeUpdate(DocumentEvent event) { onChange.run(); }
            @Override public void changedUpdate(DocumentEvent event) { onChange.run(); }
        });
        add(dateInput, BorderLayout.CENTER);

        open.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        open.setForeground(ChatTheme.TEAL_DARK);
        open.setContentAreaFilled(false);
        open.setFocusPainted(false);
        open.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 12));
        open.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        open.setToolTipText("Mở lịch chọn ngày sinh");
        open.addActionListener(event -> showCalendar());
        add(open, BorderLayout.EAST);
    }

    LocalDate getDate() {
        String text = dateInput.getText().strip();
        if (text.isEmpty()) return null;
        try {
            return LocalDate.parse(text, INPUT_DATE);
        } catch (DateTimeParseException error) {
            return null;
        }
    }

    boolean hasInvalidDate() {
        return !dateInput.getText().isBlank() && getDate() == null;
    }

    boolean isDirtyComparedTo(LocalDate original) {
        return hasInvalidDate() || !Objects.equals(getDate(), original);
    }

    void setDate(LocalDate date) {
        dateInput.setText(date == null ? "" : formatter.format(date));
    }

    @Override public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (dateInput != null) dateInput.setEnabled(enabled);
        if (open != null) open.setEnabled(enabled);
    }

    @Override public boolean requestFocusInWindow() {
        return dateInput.requestFocusInWindow();
    }

    private void showCalendar() {
        if (!isEnabled()) return;
        createCalendar().show(this, 0, getHeight());
    }

    JPopupMenu createCalendar() {
        LocalDate today = LocalDate.now();
        LocalDate selected = getDate();
        LocalDate shown = selected == null ? today.minusYears(20) : selected;
        JPopupMenu popup = new JPopupMenu();
        popup.setBorder(BorderFactory.createLineBorder(ChatTheme.BORDER));
        JPanel content = new JPanel(new BorderLayout(0, 14));
        content.setBackground(Color.WHITE);
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 12, 16));

        JPanel selectors = new JPanel(new GridLayout(1, 2, 10, 0));
        selectors.setOpaque(false);
        JComboBox<String> months = new JComboBox<>();
        for (int month = 1; month <= 12; month++) months.addItem("Tháng " + month);
        months.setSelectedIndex(shown.getMonthValue() - 1);
        JComboBox<Integer> years = new JComboBox<>();
        for (int year = today.getYear(); year >= 1900; year--) years.addItem(year);
        years.setSelectedItem(Math.max(1900, Math.min(today.getYear(), shown.getYear())));
        styleSelector(months);
        styleSelector(years);
        selectors.add(months);
        selectors.add(years);
        content.add(selectors, BorderLayout.NORTH);

        JPanel days = new JPanel(new GridLayout(7, 7, 4, 4));
        days.setOpaque(false);
        Runnable refreshDays = () -> populateDays(days, popup, (Integer) years.getSelectedItem(),
                months.getSelectedIndex() + 1, today.minusDays(1));
        months.addActionListener(event -> refreshDays.run());
        years.addActionListener(event -> refreshDays.run());
        refreshDays.run();
        content.add(days, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        JLabel hint = new JLabel("Nhập hoặc chọn ngày");
        hint.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        hint.setForeground(ChatTheme.MUTED);
        hint.setHorizontalAlignment(SwingConstants.LEFT);
        footer.add(hint, BorderLayout.CENTER);
        JButton clear = new JButton("Bỏ ngày sinh");
        clear.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        clear.setForeground(ChatTheme.TEAL_DARK);
        clear.setContentAreaFilled(false);
        clear.setFocusPainted(false);
        clear.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
        clear.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        clear.setEnabled(!dateInput.getText().isBlank());
        clear.addActionListener(event -> {
            setDate(null);
            popup.setVisible(false);
        });
        footer.add(clear, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        popup.add(content);
        return popup;
    }

    private static <T> void styleSelector(JComboBox<T> selector) {
        selector.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        selector.setForeground(ChatTheme.INK);
        selector.setBackground(Color.WHITE);
        selector.setPreferredSize(new Dimension(138, 37));
        selector.setBorder(BorderFactory.createLineBorder(ChatTheme.BORDER));
        selector.setUI(new BasicComboBoxUI() {
            @Override protected JButton createArrowButton() {
                JButton arrow = new JButton("⌄");
                arrow.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
                arrow.setForeground(ChatTheme.TEAL_DARK);
                arrow.setBackground(Color.WHITE);
                arrow.setBorder(BorderFactory.createEmptyBorder(0, 4, 3, 8));
                arrow.setFocusPainted(false);
                return arrow;
            }
        });
        ListCellRenderer<? super T> renderer = selector.getRenderer();
        selector.setRenderer((JList<? extends T> list, T value, int index, boolean selected, boolean focused) -> {
            Component component = renderer.getListCellRendererComponent(list, value, index, selected, focused);
            if (component instanceof JLabel label) {
                label.setBorder(BorderFactory.createEmptyBorder(7, 10, 7, 4));
                label.setFont(selector.getFont());
                label.setBackground(selected ? ChatTheme.TEAL_PALE : Color.WHITE);
                label.setForeground(ChatTheme.INK);
                label.setOpaque(true);
            }
            return component;
        });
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
        int blanks = current.atDay(1).getDayOfWeek().getValue() - 1;
        for (int blank = 0; blank < blanks; blank++) days.add(new JLabel());
        for (int day = 1; day <= current.lengthOfMonth(); day++) {
            LocalDate candidate = current.atDay(day);
            JButton button = new DayButton(day, candidate.equals(getDate()));
            button.setEnabled(!candidate.isAfter(latest));
            button.getAccessibleContext().setAccessibleName(formatter.format(candidate));
            button.addActionListener(event -> {
                setDate(candidate);
                popup.setVisible(false);
            });
            days.add(button);
        }
        for (int remaining = days.getComponentCount(); remaining < 49; remaining++) days.add(new JLabel());
        days.revalidate();
        days.repaint();
        if (popup.isVisible()) popup.pack();
    }

    private static final class PlaceholderField extends JTextField {
        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (!getText().isEmpty()) return;
            Graphics2D paint = (Graphics2D) graphics.create();
            paint.setColor(ChatTheme.MUTED);
            paint.setFont(getFont());
            int baseline = (getHeight() + paint.getFontMetrics().getAscent()
                    - paint.getFontMetrics().getDescent()) / 2;
            paint.drawString("dd/MM/yyyy", getInsets().left, baseline);
            paint.dispose();
        }
    }

    private static final class DayButton extends JButton {
        private final boolean selected;
        private boolean hovered;

        DayButton(int day, boolean selected) {
            super(Integer.toString(day));
            this.selected = selected;
            setFont(new Font(Font.SANS_SERIF, selected ? Font.BOLD : Font.PLAIN, 13));
            setForeground(selected ? Color.WHITE : ChatTheme.INK);
            setPreferredSize(new Dimension(36, 36));
            // Hiding the native button border still reserves its insets and clips the day number.
            setBorder(BorderFactory.createEmptyBorder());
            setMargin(new java.awt.Insets(0, 0, 0, 0));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent event) { hovered = true; repaint(); }
                @Override public void mouseExited(MouseEvent event) { hovered = false; repaint(); }
            });
        }

        @Override public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            setForeground(!enabled ? DISABLED : selected ? Color.WHITE : ChatTheme.INK);
            setCursor(Cursor.getPredefinedCursor(enabled ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D paint = (Graphics2D) graphics.create();
            paint.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (selected || hovered && isEnabled()) {
                paint.setColor(selected ? ChatTheme.TEAL_DARK : HOVER);
                paint.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 12, 12);
            }
            paint.dispose();
            super.paintComponent(graphics);
        }
    }
}
