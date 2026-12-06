package com.javachat.user.ui.friends;

import com.javachat.shared.dto.FriendDtos.FriendListResponse;
import com.javachat.shared.model.Friendship;
import com.javachat.shared.model.FriendshipStatus;

import javax.swing.JButton;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public final class FriendRequestsPanelSmokeTest {
    private FriendRequestsPanelSmokeTest() { }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            FriendRequestsPanel panel = new FriendRequestsPanel();
            Friendship received = new Friendship(10L, 2L, 1L, FriendshipStatus.PENDING,
                    Instant.now(), null);
            Friendship sent = new Friendship(11L, 1L, 3L, FriendshipStatus.PENDING,
                    Instant.now(), null);
            panel.setFriendList(new FriendListResponse(List.of(), List.of(received),
                    List.of(sent), List.of()));
            JList<?> list = find(panel, JList.class);
            check(list.getModel().getSize() == 1
                    && ((Friendship) list.getModel().getElementAt(0)).id() == received.id(),
                    "received requests are shown by default");
            findButton(panel, "Đã gửi (1)").doClick();
            check(list.getModel().getSize() == 1
                    && ((Friendship) list.getModel().getElementAt(0)).id() == sent.id(),
                    "sent requests appear in the second tab");
            panel.setFriendList(new FriendListResponse(List.of(), List.of(), List.of(), List.of()));
            check(list.getModel().getSize() == 0, "completed requests disappear after refresh");
            AtomicInteger refreshes = new AtomicInteger();
            panel.setRefreshListener(refreshes::incrementAndGet);
            findButton(panel, "Làm mới").doClick();
            check(refreshes.get() == 1, "refresh button requests the latest list");
        });
        System.out.println("FriendRequestsPanelSmokeTest passed");
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }

    private static JButton findButton(Component root, String label) {
        if (root instanceof JButton button && label.equals(button.getText())) return button;
        if (root instanceof Container container)
            for (Component child : container.getComponents()) {
                try { return findButton(child, label); }
                catch (IllegalStateException ignored) { }
            }
        throw new IllegalStateException("Button not found: " + label);
    }

    private static <T extends Component> T find(Component root, Class<T> type) {
        if (type.isInstance(root)) return type.cast(root);
        if (root instanceof Container container)
            for (Component child : container.getComponents()) {
                try { return find(child, type); }
                catch (IllegalStateException ignored) { }
            }
        throw new IllegalStateException("Component not found: " + type.getSimpleName());
    }
}
