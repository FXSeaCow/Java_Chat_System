package com.javachat.user.ui.groups;

import com.javachat.user.ui.EChatDialog;
import com.javachat.user.ui.chat.ChatPanel;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.Consumer;

import static com.javachat.user.ui.groups.GroupUi.*;

final class NicknameDialog {
    private static final int LIMIT = 50;

    private NicknameDialog() {}

    static void show(Component parent, String name, String avatar, String nickname, Consumer<String> onSave) {
        Window owner = SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, "Biệt danh trong nhóm", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        EChatDialog.showModal(dialog, owner, form(dialog, name, avatar, nickname, onSave));
    }

    static JPanel form(JDialog dialog, String name, String avatar, String nickname, Consumer<String> onSave) {
        JPanel card = new Round(new BorderLayout(0, 20), 22, CARD, BORDER);
        card.setBorder(BorderFactory.createEmptyBorder(20, 24, 22, 24));

        JPanel heading = row();
        JLabel title = new JLabel("Biệt danh trong nhóm");
        title.setForeground(INK);
        title.setFont(font(Font.BOLD, 19));
        heading.add(title);
        JButton close = new JButton("×");
        close.setFont(font(Font.PLAIN, 22));
        close.setForeground(MUTED);
        close.setToolTipText("Đóng");
        close.setContentAreaFilled(false);
        close.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 2));
        close.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        close.addActionListener(e -> dialog.dispose());
        heading.add(close, BorderLayout.EAST);
        card.add(heading, BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(0, 18));
        body.setOpaque(false);
        JPanel person = row();
        person.add(new ChatPanel.SenderAvatar(name, avatar, 44), BorderLayout.WEST);
        JPanel labels = new JPanel(new GridLayout(2, 1));
        labels.setOpaque(false);
        JLabel member = section(name);
        member.setToolTipText(name);
        labels.add(member);
        labels.add(hint("Mọi người trong nhóm sẽ thấy biệt danh này."));
        person.add(labels);
        body.add(person, BorderLayout.NORTH);

        String original = nickname == null ? "" : nickname;
        Field field = new Field("Nhập biệt danh");
        field.setText(original);
        JPanel editor = new JPanel(new BorderLayout(0, 7));
        editor.setOpaque(false);
        JPanel caption = row();
        JLabel label = section("Biệt danh");
        label.setLabelFor(field);
        caption.add(label);
        JLabel count = hint("");
        caption.add(count, BorderLayout.EAST);
        editor.add(caption, BorderLayout.NORTH);
        editor.add(field);
        body.add(editor);
        card.add(body);

        JPanel footer = row();
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        actions.setOpaque(false);
        Btn cancel = new Btn("Hủy", Kind.SOFT);
        cancel.addActionListener(e -> dialog.dispose());
        Btn save = new Btn("Lưu", Kind.PRIMARY);
        save.addActionListener(e -> {
            dialog.dispose();
            onSave.accept(field.getText().strip());
        });
        actions.add(cancel);
        actions.add(save);
        footer.add(actions, BorderLayout.EAST);
        Btn clear = new Btn("Xóa biệt danh", Kind.DANGER);
        if (!original.isEmpty()) {
            clear.setBorder(BorderFactory.createEmptyBorder(9, 12, 9, 12));
            clear.addActionListener(e -> {
                field.setText(field.getText().isBlank() ? original : "");
                field.requestFocusInWindow();
            });
            footer.add(clear, BorderLayout.WEST);
        }
        card.add(footer, BorderLayout.SOUTH);
        Runnable validate = () -> {
            String value = field.getText().strip();
            boolean valid = value.length() <= LIMIT && value.chars().noneMatch(Character::isISOControl);
            clear.setText(value.isEmpty() ? "Hoàn tác" : "Xóa biệt danh");
            count.setText(value.length() + " / " + LIMIT);
            count.setForeground(valid ? MUTED : DANGER);
            save.setEnabled(valid && !value.equals(original));
            save.setText(value.isEmpty() && !original.isEmpty() ? "Xác nhận xóa" : "Lưu");
        };
        onChange(field, validate);
        validate.run();
        dialog.getRootPane().setDefaultButton(save);
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent event) {
                field.requestFocusInWindow();
                field.selectAll();
            }
        });
        card.setPreferredSize(new Dimension(454, card.getPreferredSize().height));
        return card;
    }

    private static JPanel row() {
        JPanel panel = new JPanel(new BorderLayout(12, 0));
        panel.setOpaque(false);
        return panel;
    }
}
