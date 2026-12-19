package com.javachat.user.ui.groups;

import com.javachat.shared.dto.GroupDtos.*;
import com.javachat.shared.model.*;
import com.javachat.user.ui.chat.ChatPanel;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.function.Consumer;

import static com.javachat.user.ui.groups.GroupUi.*;

/** Information drawer for the active group only. */
public final class GroupManagementPanel extends JPanel {
    private final Column body = new Column();
    private final JScrollPane scroll = new JScrollPane(body);
    private final Map<Long, User> users = new HashMap<>();
    private List<User> friends = List.of();
    private List<ConversationMember> members = List.of();
    private GroupDetails group;
    private long currentUserId;
    private Runnable close = () -> {};
    private Consumer<GroupUpdateRequest> update = ignored -> {};
    private Consumer<MemberRemoveRequest> removeMember = ignored -> {};
    private Consumer<MemberRoleUpdateRequest> role = ignored -> {};
    private Consumer<MemberAddRequest> addMember = ignored -> {};
    private Consumer<NicknameRequest> nickname = ignored -> {};

    public GroupManagementPanel() {
        super(new BorderLayout());
        setPreferredSize(new Dimension(306, 0));
        setBackground(CARD);
        setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, BORDER));
        JPanel header = row();
        header.setBorder(BorderFactory.createEmptyBorder(12, 16, 8, 12));
        header.add(section("Thông tin nhóm"));
        JButton dismiss = button("×", () -> close.run());
        dismiss.setFont(font(Font.BOLD, 19));
        dismiss.setToolTipText("Đóng thông tin nhóm");
        header.add(dismiss, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);
        body.setBorder(BorderFactory.createEmptyBorder(8, 15, 18, 15));
        thinScroll(scroll);
        add(scroll);
    }

    public void setCloseListener(Runnable listener) { close = listener; }
    public void setUpdateListener(Consumer<GroupUpdateRequest> listener) { update = listener; }
    public void setRemoveListener(Consumer<MemberRemoveRequest> listener) { removeMember = listener; }
    public void setRoleListener(Consumer<MemberRoleUpdateRequest> listener) { role = listener; }
    public void setAddListener(Consumer<MemberAddRequest> listener) { addMember = listener; }
    public void setNicknameListener(Consumer<NicknameRequest> listener) { nickname = listener; }
    public void setCurrentUserId(long id) { currentUserId = id; }
    public void setFriends(List<User> values) { friends = List.copyOf(values); }
    public void setUsers(List<User> values) {
        users.clear();
        values.forEach(user -> users.put(user.id(), user));
    }
    public void setGroup(GroupDetails value) {
        if (group == null || value == null || group.conversationId() != value.conversationId())
            scroll.getVerticalScrollBar().setValue(0);
        group = value;
        rebuild();
    }
    public void setMembers(List<ConversationMember> values) {
        members = List.copyOf(values);
        if (getParent() != null) rebuild();
    }

    private static JPanel row() {
        JPanel line = new JPanel(new BorderLayout(9, 0));
        line.setOpaque(false);
        return line;
    }

    private static JButton button(String label, Runnable action) {
        JButton b = new Btn(label, Kind.SOFT);
        b.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        b.addActionListener(e -> action.run());
        return b;
    }

    private void line(JComponent component, int height) {
        component.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        component.setPreferredSize(new Dimension(240, height));
        component.setMinimumSize(new Dimension(0, height));
        body.add(left(component));
        gap(body, 6);
    }

    private void rebuild() {
        body.removeAll();
        GroupDetails g = group;
        if (g == null) return;
        var active = members.stream().filter(m -> m.conversationId() == g.conversationId()
                && m.leftAt() == null).toList();
        var me = active.stream().filter(m -> m.userId() == currentUserId).findFirst().orElse(null);
        boolean owner = me != null && me.role() == MemberRole.OWNER && g.ownerId() == currentUserId;
        boolean manage = owner || me != null && me.role() == MemberRole.ADMIN;
        JPanel photo = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        photo.setOpaque(false);
        photo.add(new ChatPanel.SenderAvatar(g.name(), g.avatarUrl(), 76));
        line(photo, 76);
        JLabel name = new JLabel(g.name(), SwingConstants.CENTER);
        name.setFont(font(Font.BOLD, 19));
        name.setForeground(INK);
        name.setToolTipText(g.name());
        line(name, 28);
        if (me != null) {
            line(button("Đổi tên nhóm", () -> GroupEditDialog.show(this, g, GroupEditDialog.Mode.NAME, update)), 36);
            line(button("Đổi ảnh nhóm", () -> GroupEditDialog.show(this, g, GroupEditDialog.Mode.PHOTO, update)), 36);
        }
        gap(body, 10);
        body.add(divider());
        gap(body, 14);
        line(section("Thành viên (" + active.size() + ")"), 24);
        if (manage) line(button("+  Thêm thành viên", () -> invite(g, active)), 36);
        if (me != null && !owner) {
            var leave = new Btn("Rời nhóm", Kind.DANGER);
            leave.addActionListener(e -> LeaveGroupDialog.show(this, g.name(), silent ->
                    removeMember.accept(new MemberRemoveRequest(g.conversationId(), me.userId(), silent))));
            line(leave, 38);
        } else if (owner) {
            line(hint("Chuyển quyền trước khi rời nhóm."), 22);
        }
        for (var member : active) line(memberRow(member, owner, manage, me != null), 54);
        body.revalidate();
        body.repaint();
    }

    private JPanel memberRow(ConversationMember m, boolean owner, boolean manage, boolean active) {
        JPanel panel = row();
        User user = users.get(m.userId());
        String real = user == null ? "Thành viên #" + m.userId() : display(user);
        String label = m.nickname() == null ? real : m.nickname();
        JPanel avatar = new JPanel(new GridBagLayout());
        avatar.setOpaque(false);
        avatar.add(new ChatPanel.SenderAvatar(real, user == null ? null : user.avatarUrl(), 36));
        panel.add(avatar, BorderLayout.WEST);
        JPanel labels = new JPanel(new GridLayout(2, 1));
        labels.setOpaque(false);
        JLabel name = section(label + (currentUserId == m.userId() ? " (Bạn)" : ""));
        name.setToolTipText(real);
        labels.add(name);
        String badge = switch (m.role()) {
            case OWNER -> "Trưởng nhóm";
            case ADMIN -> "Quản trị viên";
            default -> "Thành viên";
        };
        labels.add(hint(m.nickname() == null ? badge : badge + " · " + real));
        panel.add(labels);
        if (active) {
            JPopupMenu menu = memberMenu(m, real, owner, manage);
            JButton more = button("•••", () -> {});
            more.setToolTipText("Tùy chọn của " + real);
            more.addActionListener(e -> menu.show(more, more.getWidth() - menu.getPreferredSize().width, more.getHeight()));
            panel.add(more, BorderLayout.EAST);
        }
        return panel;
    }

    JPopupMenu memberMenu(ConversationMember m, String real, boolean owner, boolean manage) {
        JPopupMenu menu = new JPopupMenu();
        long id = m.conversationId(), target = m.userId();
        menu.add("Chỉnh sửa biệt danh").addActionListener(e -> {
            User user = users.get(target);
            NicknameDialog.show(this, real, user == null ? null : user.avatarUrl(), m.nickname(),
                    value -> nickname.accept(new NicknameRequest(id, target, value)));
        });
        if (m.role() == MemberRole.OWNER || target == currentUserId) return menu;
        if (owner) {
            boolean admin = m.role() == MemberRole.ADMIN;
            menu.add(admin ? "Gỡ quyền quản trị viên" : "Đặt làm quản trị viên").addActionListener(e ->
                    role.accept(new MemberRoleUpdateRequest(id, target, admin ? MemberRole.MEMBER : MemberRole.ADMIN)));
            menu.add("Chuyển quyền trưởng nhóm").addActionListener(e -> confirm(this, "Chuyển quyền trưởng nhóm",
                    "Chuyển quyền cho " + real + "? Bạn sẽ trở thành thành viên thường.", "Chuyển quyền",
                    () -> role.accept(new MemberRoleUpdateRequest(id, target, MemberRole.OWNER))));
        }
        if (manage) menu.add("Xóa khỏi nhóm").addActionListener(e -> confirm(this, "Xóa thành viên",
                "Xóa " + real + " khỏi nhóm?", "Xóa thành viên", () -> removeMember.accept(new MemberRemoveRequest(id, target))));
        return menu;
    }

    private void invite(GroupDetails g, List<ConversationMember> active) {
        var choices = friends.stream().filter(f -> active.stream().noneMatch(m -> m.userId() == f.id())).toList();
        if (choices.isEmpty()) { warn("Không còn bạn bè nào để thêm vào nhóm."); return; }
        JComboBox<User> box = new JComboBox<>(choices.toArray(User[]::new));
        var picker = comboBox(box, v -> v instanceof User user ? display(user) : "");
        if (JOptionPane.showConfirmDialog(this, picker, "Thêm thành viên", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION && box.getSelectedItem() instanceof User selected)
            addMember.accept(new MemberAddRequest(g.conversationId(), selected.id()));
    }

    private void warn(String text) {
        JOptionPane.showMessageDialog(this, text, "Thông tin nhóm", JOptionPane.WARNING_MESSAGE);
    }
}
