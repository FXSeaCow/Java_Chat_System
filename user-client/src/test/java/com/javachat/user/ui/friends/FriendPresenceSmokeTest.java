package com.javachat.user.ui.friends;

import com.javachat.shared.dto.AuthDtos.PresenceChangedEvent;
import com.javachat.shared.model.PresenceStatus;
import com.javachat.shared.model.User;
import com.javachat.user.mock.MockChatStore;
import com.javachat.user.ui.chat.MainFrame;

import javax.swing.*;
import java.awt.*;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

public final class FriendPresenceSmokeTest {
    private static Stream<Component> tree(Component root) {
        return root instanceof Container parent
                ? Stream.concat(Stream.of(root), Arrays.stream(parent.getComponents()).flatMap(FriendPresenceSmokeTest::tree))
                : Stream.of(root);
    }

    private static <T> T find(Component root, Class<T> type) {
        return tree(root).filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    private static boolean label(Component root, String text) {
        return tree(root).anyMatch(c -> c instanceof JLabel l && l.isVisible() && text.equals(l.getText()));
    }

    private static Component row(JList<User> list, long id) {
        for (int i = 0; i < list.getModel().getSize(); i++) {
            User user = list.getModel().getElementAt(i);
            if (user.id() == id) return list.getCellRenderer().getListCellRendererComponent(list, user, i, false, false);
        }
        throw new AssertionError("Missing friend " + id);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            MainFrame frame = new MainFrame();
            try {
                var data = new MockChatStore().friendList();
                frame.setFriendList(data);
                frame.showFriends();
                FriendListPanel panel = find(frame, FriendListPanel.class);
                JList<User> list = find(panel, JList.class);
                check(label(row(list, 2), "Online") && label(row(list, 3), "Offline"), "initial presence");
                check(label(panel, "2 người bạn  ·  1 đang online"), "initial count");
                JTextField filter = find(panel, JTextField.class);
                filter.setText("bao");
                list.setSelectedIndex(0);
                frame.applyPresence(new PresenceChangedEvent(2, PresenceStatus.OFFLINE, Instant.now()));
                check(label(row(list, 2), "Offline"), "offline event");
                check(list.getSelectedValue().id() == 2 && list.getModel().getSize() == 1, "selection and filter");
                frame.applyPresence(new PresenceChangedEvent(3, PresenceStatus.ONLINE, Instant.now()));
                frame.updateFriendLists(data);
                filter.setText("");
                check(label(row(list, 3), "Online") && label(row(list, 2), "Offline"), "local refresh preserves events");
                frame.setOnlineUserIds(List.of(2L, 3L, 5L));
                check(label(panel, "2 người bạn  ·  2 đang online"), "only friends counted");
                tree(panel).filter(c -> c instanceof JButton b && b.getText().startsWith("Đã chặn"))
                        .map(JButton.class::cast).findFirst().orElseThrow().doClick();
                check(!label(row(list, 5), "Online") && !label(row(list, 5), "Offline"), "blocked list privacy");
            } finally { frame.dispose(); }
        });
        System.out.println("FriendPresenceSmokeTest passed");
    }
}
