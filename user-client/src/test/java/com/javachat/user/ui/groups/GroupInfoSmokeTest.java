package com.javachat.user.ui.groups;

import com.javachat.user.mock.MockChatStore;
import com.javachat.user.ui.chat.MainFrame;
import com.javachat.shared.model.ConversationType;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.stream.Stream;

public final class GroupInfoSmokeTest {
    private static Stream<Component> tree(Component root) {
        return root instanceof Container parent
                ? Stream.concat(Stream.of(root), Arrays.stream(parent.getComponents()).flatMap(GroupInfoSmokeTest::tree))
                : Stream.of(root);
    }

    private static JButton info(MainFrame frame) {
        return tree(frame).filter(c -> c instanceof JButton b && "Thông tin nhóm".equals(b.getToolTipText()))
                .map(JButton.class::cast).findFirst().orElse(null);
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void checkLeaveOptions() {
        for (String mode : new String[]{"silent", "announce", "cancel"}) {
            var dialog = new JDialog();
            try {
                var chosen = new java.util.ArrayList<Boolean>();
                var form = LeaveGroupDialog.form(dialog, "Java Study Group", chosen::add);
                if (mode.equals("announce")) {
                    tree(form).filter(c -> c instanceof JRadioButton b && b.getText().startsWith("Thông báo"))
                            .map(JRadioButton.class::cast).findFirst().orElseThrow().doClick();
                }
                String action = mode.equals("cancel") ? "Hủy" : "Rời nhóm";
                tree(form).filter(c -> c instanceof JButton b && action.equals(b.getText()))
                        .map(JButton.class::cast).findFirst().orElseThrow().doClick();
                check(chosen.equals(mode.equals("cancel") ? java.util.List.of() : java.util.List.of(mode.equals("silent"))));
            } finally { dialog.dispose(); }
        }
    }

    public static void main(String[] args) throws Exception {
        var file = Files.createTempFile("group-test", ".png");
        try {
            BufferedImage source = new BufferedImage(640, 480, BufferedImage.TYPE_INT_RGB);
            var random = new java.util.Random(12);
            for (int x = 0; x < 640; x++)
                for (int y = 0; y < 480; y++) source.setRGB(x, y, random.nextInt());
            ImageIO.write(source, "png", file.toFile());
            String data = AvatarPhoto.encode(file.toFile());
            check(data.length() <= 65536 && AvatarPhoto.decode(data).getWidth() == 160);
            check(AvatarPhoto.decode("data:image/jpeg;base64,invalid") == null);

        } finally { Files.deleteIfExists(file); }

        SwingUtilities.invokeAndWait(() -> {
            checkLeaveOptions();
            check(tree(new GroupCreatePanel()).noneMatch(JTextArea.class::isInstance));
            MainFrame frame = new MainFrame();
            try {
                var store = new MockChatStore();
                store.addGroupMember(5, 1);
                var items = store.conversationSummaries();
                var group = items.stream().filter(i -> i.conversation().id() == 4).findFirst().orElseThrow();
                var direct = items.stream().filter(i -> i.conversation().type() == ConversationType.DIRECT)
                        .findFirst().orElseThrow();
                frame.setCurrentUserId(store.currentUserId());
                frame.setGroups(store.myGroups());
                frame.setGroupUsers(store.allUsers());
                frame.setOpenConversationListener(item -> frame.setConversationMembers(item.conversation().id(),
                        store.conversationMembers(item.conversation().id())));
                frame.setConversations(items);
                frame.openConversation(group);
                info(frame).doClick();
                var drawer = tree(frame).filter(GroupManagementPanel.class::isInstance)
                        .map(GroupManagementPanel.class::cast).findFirst().orElseThrow();
                check(tree(drawer).anyMatch(c -> c instanceof JButton b && "Đổi ảnh nhóm".equals(b.getText())));
                check(tree(drawer).anyMatch(c -> c instanceof JButton b && b.getText().contains("Thêm thành viên")));
                check(tree(drawer).anyMatch(c -> c instanceof JButton b && "Đổi tên nhóm".equals(b.getText())));
                check(tree(drawer).noneMatch(c -> c instanceof JLabel l &&
                        store.myGroups().stream().anyMatch(g -> g.description() != null && g.description().equals(l.getText()))));
                var second = items.stream().filter(i -> i.conversation().id() == 5).findFirst().orElseThrow();
                frame.setConversations(items);
                check(drawer.getParent() != null);
                frame.openConversation(second);
                check(drawer.getParent() == null);
                info(frame).doClick();
                check(tree(drawer).anyMatch(c -> c instanceof JButton b && "Đổi ảnh nhóm".equals(b.getText())));
                check(tree(drawer).anyMatch(c -> c instanceof JButton b && "Đổi tên nhóm".equals(b.getText())));
                check(tree(drawer).noneMatch(c -> c instanceof JButton b && b.getText().contains("Thêm thành viên")));
                var rename = new JDialog();
                try {
                    var details = store.myGroups().stream().filter(g -> g.conversationId() == 5).findFirst().orElseThrow();
                    var changes = new java.util.ArrayList<com.javachat.shared.dto.GroupDtos.GroupUpdateRequest>();
                    var form = GroupEditDialog.form(rename, details, GroupEditDialog.Mode.NAME, changes::add);
                    check(tree(form).noneMatch(JTextArea.class::isInstance));
                    tree(form).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                            .findFirst().orElseThrow().setText("Tên mới");
                    rename.getRootPane().getDefaultButton().doClick();
                    check(changes.size() == 1 && changes.getFirst().name().equals("Tên mới")
                            && changes.getFirst().description() == null);
                } finally { rename.dispose(); }
                check(tree(drawer).anyMatch(c -> c instanceof JButton b && "Rời nhóm".equals(b.getText())));
                check(tree(drawer).noneMatch(c -> c instanceof JLabel l && "Java Study Group".equals(l.getText())));
                info(frame).doClick();
                check(drawer.getParent() == null);
                info(frame).doClick();
                frame.openConversation(direct);
                check(drawer.getParent() == null && info(frame) == null);
                store.removeGroupMember(5, store.currentUserId());
                check(store.isArchivedGroup(5));
                check(store.conversationSummaries().stream().anyMatch(item ->
                        item.conversation().id() == 5 && item.unreadCount() == 0));
            } finally { frame.dispose(); }
        });
        System.out.println("GroupInfoSmokeTest passed");
    }
}
