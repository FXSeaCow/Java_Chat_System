package com.javachat.user.ui.groups;

import com.javachat.shared.dto.GroupDtos.GroupUpdateRequest;
import com.javachat.shared.model.GroupDetails;
import com.javachat.user.ui.EChatDialog;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.Consumer;

import static com.javachat.user.ui.groups.GroupUi.*;

public final class GroupEditDialog {
    enum Mode { NAME, PHOTO }

    private GroupEditDialog() {}

    static void show(Component parent, GroupDetails group, Mode mode, Consumer<GroupUpdateRequest> update) {
        Window owner = SwingUtilities.getWindowAncestor(parent);
        String title = switch (mode) {
            case NAME -> "Đổi tên nhóm";
            case PHOTO -> "Đổi ảnh nhóm";
        };
        JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        EChatDialog.showModal(dialog, owner, form(dialog, group, mode, update));
    }

    static JPanel form(JDialog dialog, GroupDetails group, Mode mode, Consumer<GroupUpdateRequest> update) {
        return editor(dialog, mode == Mode.PHOTO, save -> {
            Consumer<GroupUpdateRequest> submit = request -> {
                dialog.dispose();
                update.accept(request);
            };
            if (mode == Mode.NAME) return renameForm(dialog, group, save, submit);
            return new AvatarPicker(group.name(), group.avatarUrl(), save, data ->
                    submit.accept(new GroupUpdateRequest(group.conversationId(), null, null, data)));
        });
    }

    public static void chooseAvatar(Component parent, String name, String current, Consumer<String> accept) {
        Window owner = SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, "Đổi ảnh đại diện", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        JPanel form = editor(dialog, true, save -> new AvatarPicker(name, current, save, data -> {
            dialog.dispose();
            accept.accept(data);
        }));
        EChatDialog.showModal(dialog, owner, form);
    }

    private static JPanel editor(JDialog dialog, boolean photo, java.util.function.Function<JButton, JPanel> content) {
        JPanel card = new Round(new BorderLayout(0, 20), 22, CARD, BORDER);
        card.setBorder(BorderFactory.createEmptyBorder(20, 24, 22, 24));
        JPanel heading = panel(new BorderLayout(12, 0));
        JLabel title = new JLabel(dialog.getTitle());
        title.setFont(font(Font.BOLD, 19));
        title.setForeground(INK);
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

        JPanel footer = panel(new BorderLayout(10, 0));
        JPanel actions = panel(new GridLayout(1, 2, 10, 0));
        Btn cancel = new Btn("Hủy", Kind.SOFT);
        cancel.addActionListener(e -> dialog.dispose());
        actions.add(cancel);
        Btn save = new Btn(photo ? "Dùng ảnh này" : "Lưu thay đổi", Kind.PRIMARY);
        dialog.getRootPane().setDefaultButton(save);
        actions.add(save);
        footer.add(actions, BorderLayout.EAST);
        card.add(footer, BorderLayout.SOUTH);
        if (photo) footer.add(hint("JPG, PNG  ·  Tối đa 10 MB"));
        card.add(content.apply(save));
        card.setPreferredSize(new Dimension(photo ? 736 : 470, card.getPreferredSize().height));
        return card;
    }

    private static JPanel renameForm(JDialog dialog, GroupDetails group,
                                  JButton save, Consumer<GroupUpdateRequest> submit) {
        Field name = new Field("Nhập tên nhóm");
        name.setText(group.name());
        JPanel top = panel(new BorderLayout(0, 7));
        JPanel caption = panel(new BorderLayout());
        JLabel label = section("Tên nhóm");
        label.setLabelFor(name);
        caption.add(label);
        JLabel count = hint("");
        caption.add(count, BorderLayout.EAST);
        top.add(caption, BorderLayout.NORTH);
        top.add(name);
        Runnable validate = () -> {
            String value = name.getText().strip();
            boolean valid = !value.isEmpty() && value.length() <= 100;
            count.setText(value.isEmpty() ? "Cần nhập tên nhóm" : value.length() + " / 100");
            count.setForeground(valid ? MUTED : DANGER);
            save.setEnabled(valid && !group.name().equals(value));
        };
        onChange(name, validate);
        validate.run();
        save.addActionListener(e -> submit.accept(new GroupUpdateRequest(group.conversationId(),
                name.getText().strip(), null, null)));
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent event) {
                name.requestFocusInWindow();
                name.selectAll();
            }
        });
        return top;
    }

    static JPanel panel(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }
}
