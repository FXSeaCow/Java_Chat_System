package com.javachat.user.ui.groups;

import com.javachat.user.ui.EChatDialog;

import javax.swing.*;
import java.awt.*;
import java.util.function.Consumer;

import static com.javachat.user.ui.groups.GroupUi.*;

final class LeaveGroupDialog {
    private LeaveGroupDialog() {}

    static void show(Component parent, String groupName, Consumer<Boolean> onLeave) {
        Window owner = SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, "Rời nhóm", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        EChatDialog.showModal(dialog, owner, form(dialog, groupName, onLeave));
    }

    static JPanel form(JDialog dialog, String groupName, Consumer<Boolean> onLeave) {
        JPanel card = new Round(new BorderLayout(0, 18), 22, CARD, BORDER);
        card.setBorder(BorderFactory.createEmptyBorder(22, 24, 22, 24));
        JPanel header = new JPanel(new BorderLayout(0, 6));
        header.setOpaque(false);
        JLabel title = new JLabel("Rời nhóm " + groupName + "?");
        title.setToolTipText(groupName);
        title.setFont(font(Font.BOLD, 19));
        title.setForeground(INK);
        header.add(title, BorderLayout.NORTH);
        header.add(hint("Bạn vẫn có thể đọc lại tin nhắn cũ sau khi rời nhóm."));
        card.add(header, BorderLayout.NORTH);

        JPanel choices = new JPanel(new GridLayout(2, 1, 0, 10));
        choices.setOpaque(false);
        ButtonGroup modes = new ButtonGroup();
        JRadioButton silent = new JRadioButton("Rời nhóm trong im lặng");
        JRadioButton announce = new JRadioButton("Thông báo cho mọi người");
        modes.add(silent);
        modes.add(announce);
        silent.setSelected(true);
        choices.add(option(silent, "Không hiển thị thông báo trong đoạn chat."));
        choices.add(option(announce, "Nhóm sẽ thấy dòng “Tên bạn đã rời khỏi nhóm.”"));
        card.add(choices);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        actions.setOpaque(false);
        Btn cancel = new Btn("Hủy", Kind.SOFT);
        cancel.addActionListener(event -> dialog.dispose());
        actions.add(cancel);
        Btn leave = new Btn("Rời nhóm", Kind.DANGER);
        leave.addActionListener(event -> {
            dialog.dispose();
            onLeave.accept(silent.isSelected());
        });
        actions.add(leave);
        dialog.getRootPane().setDefaultButton(cancel);
        card.add(actions, BorderLayout.SOUTH);
        card.setPreferredSize(new Dimension(470, card.getPreferredSize().height));
        return card;
    }

    private static JPanel option(JRadioButton choice, String description) {
        Round row = new Round(new BorderLayout(0, 3), 16, CARD, BORDER);
        row.setBorder(BorderFactory.createEmptyBorder(10, 14, 12, 14));
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        choice.setOpaque(false);
        choice.setForeground(INK);
        choice.setFont(font(Font.BOLD, 14));
        choice.setIconTextGap(8);
        choice.setBorder(BorderFactory.createEmptyBorder());
        choice.getAccessibleContext().setAccessibleDescription(description);
        row.add(choice, BorderLayout.NORTH);
        JLabel note = hint(description);
        note.setBorder(BorderFactory.createEmptyBorder(0, 23, 0, 0));
        note.setFont(font(Font.PLAIN, 13));
        row.add(note);
        row.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) { choice.doClick(); }
        });
        Runnable paintSelection = () -> {
            row.setFill(choice.isSelected() ? SOFT : CARD);
            row.setLine(choice.isSelected() ? TEAL : BORDER);
        };
        choice.addItemListener(event -> paintSelection.run());
        paintSelection.run();
        return row;
    }
}
