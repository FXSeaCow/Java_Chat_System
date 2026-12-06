package com.javachat.user.ui.friends;

import com.javachat.shared.dto.FriendDtos.SendRequest;
import com.javachat.shared.model.User;
import com.javachat.shared.model.UserRole;
import com.javachat.shared.model.UserStatus;

import javax.swing.JButton;
import javax.swing.JList;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.LongStream;

public final class PeopleSearchPanelSmokeTest {
    private PeopleSearchPanelSmokeTest() { }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            PeopleSearchPanel panel = new PeopleSearchPanel();
            User existingFriend = user(9L, "kha.loc", "Khả Lộc");
            User stranger = user(10L, "nguyen.an", "Nguyễn An");
            panel.setPeople(List.of(existingFriend, stranger));
            panel.setFriendIds(Set.of(9L));
            JList<?> results = find(panel, JList.class);
            JTextField search = find(panel, JTextField.class);
            JButton addFriend = findButton(panel, "Kết bạn");
            JButton more = findButton(panel, "⋯");
            check(results.getModel().getSize() == 1
                            && ((User) results.getModel().getElementAt(0)).id() == 10L,
                    "blank search lists only strangers");
            search.setText("kha   loc");
            check(results.getModel().getSize() == 1
                            && ((User) results.getModel().getElementAt(0)).id() == 9L,
                    "name search ignores accents and extra spaces and includes existing friends");
            findButton(panel, "Tìm kiếm").doClick();
            check(results.getSelectedValue() == null && !addFriend.getParent().isVisible(),
                    "search results require an explicit selection before showing actions");
            results.setSelectedIndex(0);
            check(!addFriend.getParent().isVisible() && !addFriend.isVisible()
                            && !more.isVisible(),
                    "existing friends show no action buttons");
            panel.setFriendIds(Set.of());
            panel.setIncomingIds(Set.of(9L));
            results.setSelectedIndex(0);
            check(!addFriend.getParent().isVisible(),
                    "incoming requests show no action buttons");
            panel.setIncomingIds(Set.of());
            results.setSelectedIndex(0);
            check(addFriend.isEnabled(), "strangers can be invited");
            check(more.isEnabled() && addFriend.getParent().isVisible()
                            && !findButton(panel, "Trước").getParent().isVisible(),
                    "one result shows actions without redundant pagination controls");
            AtomicReference<SendRequest> sent = new AtomicReference<>();
            panel.setAddFriendListener(sent::set);
            addFriend.doClick();
            check(sent.get() != null && sent.get().addresseeId() == 9L,
                    "friend button sends the selected account");
            panel.setFriendIds(Set.of(9L));
            check(!addFriend.getParent().isVisible(),
                    "new friendship hides buttons without changing the selected row");
            search.setText("không có tài khoản này");
            check(results.getModel().getSize() == 0 && !addFriend.getParent().isVisible()
                            && !findButton(panel, "Trước").getParent().isVisible(),
                    "empty results hide actions and pagination controls");

            PeopleSearchPanel paged = new PeopleSearchPanel();
            paged.setPeople(LongStream.rangeClosed(1, 34)
                    .mapToObj(id -> user(id, "user" + id, "Người dùng " + id)).toList());
            JList<?> pageResults = find(paged, JList.class);
            JButton next = findButton(paged, "Sau");
            JButton previous = findButton(paged, "Trước");
            check(pageResults.getModel().getSize() == 15
                            && ((User) pageResults.getModel().getElementAt(0)).id() == 1L
                            && ((User) pageResults.getModel().getElementAt(14)).id() == 15L
                            && !previous.isEnabled() && next.isEnabled()
                            && previous.getParent().isVisible(),
                    "first page shows the first 15 accounts");
            next.doClick();
            check(pageResults.getModel().getSize() == 15
                            && ((User) pageResults.getModel().getElementAt(0)).id() == 16L
                            && ((User) pageResults.getModel().getElementAt(14)).id() == 30L,
                    "second page shows the next 15 accounts");
            next.doClick();
            check(pageResults.getModel().getSize() == 4
                            && ((User) pageResults.getModel().getElementAt(0)).id() == 31L
                            && !next.isEnabled() && previous.isEnabled(),
                    "last page shows only the remaining accounts");
            find(paged, JTextField.class).setText("user3");
            check(pageResults.getModel().getSize() == 6
                            && ((User) pageResults.getModel().getElementAt(0)).id() == 3L
                            && !previous.isEnabled() && !next.isEnabled(),
                    "changing the search resets to the first page");
        });
        System.out.println("PeopleSearchPanelSmokeTest passed");
    }

    private static User user(long id, String username, String name) {
        return new User(id, username, null, name, null, null, null, null,
                UserRole.USER, UserStatus.ACTIVE, null, null);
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
