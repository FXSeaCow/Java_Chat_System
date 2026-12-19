package com.javachat.user.ui.account;

import com.javachat.shared.model.Gender;
import com.javachat.user.ui.chat.ChatTheme;

import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.util.EnumMap;

/** Four compact icon choices, including an explicit empty value. */
final class GenderSelector extends JPanel {
    private final EnumMap<Choice, JToggleButton> buttons = new EnumMap<>(Choice.class);

    GenderSelector(Runnable onChange) {
        super(new GridLayout(1, Choice.values().length, 6, 0));
        setOpaque(false);
        setPreferredSize(new Dimension(200, 49));
        ButtonGroup group = new ButtonGroup();
        for (Choice choice : Choice.values()) {
            JToggleButton button = new ChoiceButton(choice);
            button.addActionListener(event -> onChange.run());
            group.add(button);
            buttons.put(choice, button);
            add(button);
        }
        buttons.get(Choice.NONE).setSelected(true);
        getAccessibleContext().setAccessibleName("Giới tính");
    }

    Gender getGender() {
        for (Choice choice : Choice.values()) {
            if (buttons.get(choice).isSelected()) return choice.gender;
        }
        return null;
    }

    void setGender(Gender gender) {
        for (Choice choice : Choice.values()) {
            if (choice.gender == gender) {
                buttons.get(choice).setSelected(true);
                return;
            }
        }
        buttons.get(Choice.NONE).setSelected(true);
    }

    @Override public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (buttons != null) buttons.values().forEach(button -> button.setEnabled(enabled));
    }

    private enum Choice {
        MALE("Nam", Gender.MALE),
        FEMALE("Nữ", Gender.FEMALE),
        OTHER("Khác", Gender.OTHER),
        NONE("Trống", null);

        private final String label;
        private final Gender gender;

        Choice(String label, Gender gender) {
            this.label = label;
            this.gender = gender;
        }
    }

    private static final class ChoiceButton extends JToggleButton {
        ChoiceButton(Choice choice) {
            super(choice.label, new GenderIcon(choice));
            setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 11));
            setHorizontalAlignment(CENTER);
            setHorizontalTextPosition(CENTER);
            setVerticalTextPosition(BOTTOM);
            setIconTextGap(1);
            setMargin(new java.awt.Insets(2, 1, 2, 1));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getModel().addChangeListener(event -> refreshForeground());
            refreshForeground();
            getAccessibleContext().setAccessibleName(choice == Choice.NONE
                    ? "Chưa chọn giới tính" : choice.label);
            setToolTipText(choice == Choice.NONE ? "Bỏ chọn giới tính" : choice.label);
        }

        @Override public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            refreshForeground();
            setCursor(Cursor.getPredefinedCursor(enabled ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        }

        private void refreshForeground() {
            if (getModel() == null) return;
            setForeground(!isEnabled() ? ChatTheme.MUTED
                    : isSelected() ? ChatTheme.TEAL_DARK : ChatTheme.INK);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D paint = (Graphics2D) graphics.create();
            paint.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean selected = isSelected();
            paint.setColor(selected ? ChatTheme.TEAL_PALE : Color.WHITE);
            paint.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 12, 12);
            paint.setColor(selected ? ChatTheme.TEAL_DARK : ChatTheme.BORDER);
            paint.setStroke(new BasicStroke(selected ? 1.6f : 1f));
            paint.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 12, 12);
            if (isFocusOwner()) {
                paint.setColor(ChatTheme.TEAL_DARK);
                paint.drawRoundRect(3, 3, getWidth() - 7, getHeight() - 7, 9, 9);
            }
            paint.dispose();
            super.paintComponent(graphics);
        }
    }

    private static final class GenderIcon implements Icon {
        private final Choice choice;

        GenderIcon(Choice choice) { this.choice = choice; }

        @Override public int getIconWidth() { return 22; }
        @Override public int getIconHeight() { return 20; }

        @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D paint = (Graphics2D) graphics.create();
            paint.translate(x, y);
            paint.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            paint.setColor(component.isEnabled() ? component.getForeground() : ChatTheme.MUTED);
            paint.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (choice) {
                case MALE -> {
                    paint.drawOval(3, 7, 10, 10);
                    paint.drawLine(12, 8, 19, 1);
                    paint.drawLine(14, 1, 19, 1);
                    paint.drawLine(19, 1, 19, 6);
                }
                case FEMALE -> {
                    paint.drawOval(6, 1, 10, 10);
                    paint.drawLine(11, 11, 11, 19);
                    paint.drawLine(7, 16, 15, 16);
                }
                case OTHER -> {
                    paint.drawOval(5, 3, 12, 12);
                    paint.drawLine(11, 6, 11, 10);
                    paint.fillOval(10, 12, 2, 2);
                }
                case NONE -> paint.drawOval(4, 2, 14, 14);
            }
            paint.dispose();
        }
    }
}
