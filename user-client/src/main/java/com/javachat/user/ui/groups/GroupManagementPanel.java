package com.javachat.user.ui.groups;

import com.javachat.shared.dto.GroupDtos.GroupUpdateRequest;
import com.javachat.shared.dto.GroupDtos.MemberAddRequest;
import com.javachat.shared.dto.GroupDtos.MemberRemoveRequest;
import com.javachat.shared.dto.GroupDtos.MemberRoleUpdateRequest;
import com.javachat.shared.model.ConversationMember;
import com.javachat.shared.model.GroupDetails;
import com.javachat.shared.model.MemberRole;
import com.javachat.shared.model.User;

import javax.swing.*;
import java.awt.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Group settings and member administration screen for JC-35. */
public final class GroupManagementPanel extends JPanel {
    private final JComboBox<GroupDetails> groups = new JComboBox<>();
    private final GroupUi.Field name = new GroupUi.Field("Tên nhóm");
    private final JTextArea description = new JTextArea(2, 20);
    private final JPanel memberList = new JPanel();
    private final JLabel membersTitle = GroupUi.section("Thành viên");
    private final JComboBox<User> candidates = new JComboBox<>();
    private final Map<Long, User> users = new LinkedHashMap<>();
    private List<User> friends = List.of();
    private List<ConversationMember> members = List.of();
    private long currentUserId;
    private Consumer<Long> groupSelectedListener = ignored -> { };
    private Consumer<GroupUpdateRequest> updateListener = ignored -> { };
    private Consumer<MemberRemoveRequest> removeListener = ignored -> { };
    private Consumer<MemberRoleUpdateRequest> roleListener = ignored -> { };
    private Consumer<MemberAddRequest> addListener = ignored -> { };

    public GroupManagementPanel() {
        super(new BorderLayout());
        setBackground(GroupUi.PAGE);
        setBorder(BorderFactory.createEmptyBorder(24, 28, 24, 28));

        GroupUi.Round card = new GroupUi.Round(new BorderLayout(0, 18), 28, GroupUi.CARD, GroupUi.BORDER);
        card.setBorder(BorderFactory.createEmptyBorder(26, 30, 26, 30));

        // header + group picker
        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.add(GroupUi.title("Quản lý nhóm chat"));
        GroupUi.gap(header, 6);
        header.add(GroupUi.hint("Chỉnh sửa thông tin nhóm và quản lý thành viên."));
        GroupUi.gap(header, 16);
        GroupUi.Round groupBox = GroupUi.comboBox(groups,
                value -> value instanceof GroupDetails details ? details.name() : "Chọn nhóm");
        groupBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        header.add(GroupUi.left(groupBox));
        groups.addActionListener(event -> selectGroup());
        card.add(header, BorderLayout.NORTH);

        // scrolling body
        GroupUi.Column body = new GroupUi.Column();
        body.add(GroupUi.section("Thông tin nhóm"));
        GroupUi.gap(body, 8);
        name.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        body.add(GroupUi.left(name));
        GroupUi.gap(body, 12);
        body.add(GroupUi.section("Mô tả"));
        GroupUi.gap(body, 8);
        body.add(GroupUi.areaBox(description, 76));
        GroupUi.gap(body, 14);
        GroupUi.Btn save = new GroupUi.Btn("Lưu thay đổi", GroupUi.Kind.PRIMARY);
        save.addActionListener(event -> save());
        body.add(GroupUi.left(save));
        GroupUi.gap(body, 22);
        body.add(GroupUi.divider());
        GroupUi.gap(body, 20);

        body.add(membersTitle);
        GroupUi.gap(body, 10);
        JPanel addRow = new JPanel(new BorderLayout(10, 0));
        addRow.setOpaque(false);
        GroupUi.Round candidateBox = GroupUi.comboBox(candidates,
                value -> value instanceof User user ? GroupUi.display(user) : "");
        GroupUi.Btn addMember = new GroupUi.Btn("Thêm thành viên", GroupUi.Kind.SOFT);
        addMember.addActionListener(event -> addSelectedMember());
        addRow.add(candidateBox, BorderLayout.CENTER);
        addRow.add(addMember, BorderLayout.EAST);
        addRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        body.add(GroupUi.left(addRow));
        GroupUi.gap(body, 12);

        memberList.setOpaque(false);
        memberList.setLayout(new BoxLayout(memberList, BoxLayout.Y_AXIS));
        body.add(GroupUi.left(memberList));

        JScrollPane scroll = new JScrollPane(body);
        GroupUi.thinScroll(scroll);
        card.add(scroll, BorderLayout.CENTER);
        add(card, BorderLayout.CENTER);
        rebuildMembers();
    }

    public void setGroups(List<GroupDetails> values) {
        GroupDetails selected = (GroupDetails) groups.getSelectedItem();
        groups.removeAllItems();
        if (values != null) values.forEach(groups::addItem);
        if (selected != null && values != null) values.stream()
                .filter(group -> group.conversationId() == selected.conversationId()).findFirst()
                .ifPresent(groups::setSelectedItem);
    }
    public void setCurrentUserId(long userId) { currentUserId = userId; }
    public void setFriends(List<User> values) {
        friends = List.copyOf(values);
        refreshCandidates();
    }
    public void setUsers(List<User> values) {
        users.clear();
        if (values != null) values.forEach(user -> users.put(user.id(), user));
        rebuildMembers();
    }
    public void setMembers(List<ConversationMember> values) {
        members = values == null ? List.of() : List.copyOf(values);
        rebuildMembers();
    }
    public void setGroupSelectedListener(Consumer<Long> listener) { groupSelectedListener = safe(listener); }
    public void setUpdateListener(Consumer<GroupUpdateRequest> listener) { updateListener = safe(listener); }
    public void setRemoveListener(Consumer<MemberRemoveRequest> listener) { removeListener = safe(listener); }
    public void setRoleListener(Consumer<MemberRoleUpdateRequest> listener) { roleListener = safe(listener); }
    public void setAddListener(Consumer<MemberAddRequest> listener) { addListener = safe(listener); }
    private static <T> Consumer<T> safe(Consumer<T> listener) { return listener == null ? ignored -> { } : listener; }

    private void selectGroup() {
        GroupDetails details = (GroupDetails) groups.getSelectedItem();
        if (details == null) { name.setText(""); description.setText(""); setMembers(List.of()); return; }
        name.setText(details.name());
        description.setText(details.description() == null ? "" : details.description());
        groupSelectedListener.accept(details.conversationId());
    }

    private void save() {
        GroupDetails details = (GroupDetails) groups.getSelectedItem();
        if (details == null || name.getText().isBlank()) return;
        updateListener.accept(new GroupUpdateRequest(details.conversationId(), name.getText().strip(),
                description.getText().strip(), details.avatarUrl()));
    }

    private void addSelectedMember() {
        GroupDetails details = (GroupDetails) groups.getSelectedItem();
        User user = (User) candidates.getSelectedItem();
        if (details != null && user != null && members.stream().noneMatch(member -> member.userId() == user.id()))
            addListener.accept(new MemberAddRequest(details.conversationId(), user.id()));
    }

    /** Only users who are not in the group yet can be added. */
    private void refreshCandidates() {
        candidates.removeAllItems();
        if (!canManageMembers()) return;
        for (User user : friends) {
            if (members.stream().noneMatch(member -> member.userId() == user.id())) candidates.addItem(user);
        }
    }

    private boolean canManageMembers() {
        return members.stream().anyMatch(member -> member.userId() == currentUserId
                && member.role() != MemberRole.MEMBER);
    }

    private void rebuildMembers() {
        memberList.removeAll();
        refreshCandidates();
        membersTitle.setText("Thành viên (" + members.size() + ")");
        if (members.isEmpty()) {
            JLabel empty = new JLabel(groups.getSelectedItem() == null
                    ? "Chọn một nhóm để xem thành viên." : "Nhóm chưa có thành viên.");
            empty.setFont(GroupUi.font(Font.PLAIN, 13));
            empty.setForeground(GroupUi.MUTED);
            empty.setAlignmentX(LEFT_ALIGNMENT);
            memberList.add(empty);
        }
        for (ConversationMember member : members) {
            JComponent row = memberRow(member);
            row.setAlignmentX(LEFT_ALIGNMENT);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
            memberList.add(row);
            memberList.add(Box.createVerticalStrut(8));
        }
        memberList.revalidate();
        memberList.repaint();
    }

    private JComponent memberRow(ConversationMember member) {
        User user = users.get(member.userId());
        String display = user == null ? "Người dùng " + member.userId() : GroupUi.display(user);
        String sub = user == null ? "ID " + member.userId() : "@" + user.username() + "  ·  ID " + member.userId();

        GroupUi.Round row = new GroupUi.Round(new BorderLayout(12, 0), 18, GroupUi.ROW, GroupUi.BORDER);
        row.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));

        JLabel nameLabel = new JLabel(display);
        nameLabel.setFont(GroupUi.font(Font.BOLD, 14));
        nameLabel.setForeground(GroupUi.INK);
        JLabel subLabel = new JLabel(sub);
        subLabel.setFont(GroupUi.font(Font.PLAIN, 12));
        subLabel.setForeground(GroupUi.MUTED);
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.add(Box.createVerticalGlue());
        text.add(nameLabel);
        text.add(Box.createVerticalStrut(2));
        text.add(subLabel);
        text.add(Box.createVerticalGlue());

        row.add(new GroupUi.Avatar(display, 40), BorderLayout.WEST);
        row.add(text, BorderLayout.CENTER);

        JPanel actions = new JPanel(new GridBagLayout());
        actions.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(0, 8, 0, 0);
        if (member.role() == MemberRole.OWNER) {
            actions.add(GroupUi.badge(roleLabel(MemberRole.OWNER)), gc);
        } else if (member.userId() == currentUserId) {
            actions.add(GroupUi.badge(roleLabel(member.role())), gc);
            GroupUi.Btn leave = new GroupUi.Btn("Rời nhóm", GroupUi.Kind.DANGER);
            leave.addActionListener(event -> GroupUi.confirm(this, "Rời nhóm", "Bạn muốn rời nhóm chat này?",
                    "Rời nhóm", () -> removeListener.accept(
                            new MemberRemoveRequest(member.conversationId(), currentUserId))));
            actions.add(leave, gc);
        } else if (canManageMembers()) {
            JComboBox<MemberRole> role = new JComboBox<>(new MemberRole[] {MemberRole.MEMBER, MemberRole.ADMIN});
            role.setPrototypeDisplayValue(MemberRole.ADMIN);
            GroupUi.Round roleBox = GroupUi.comboBox(role,
                    value -> value instanceof MemberRole r ? roleLabel(r) : "");
            role.setSelectedItem(member.role());
            role.setEnabled(members.stream().anyMatch(item -> item.userId() == currentUserId
                    && item.role() == MemberRole.OWNER));
            role.addActionListener(event -> {
                MemberRole selected = (MemberRole) role.getSelectedItem();
                if (selected != member.role())
                    roleListener.accept(new MemberRoleUpdateRequest(member.conversationId(), member.userId(), selected));
            });
            GroupUi.Btn remove = new GroupUi.Btn("Xóa", GroupUi.Kind.DANGER);
            remove.addActionListener(event -> GroupUi.confirm(this, "Xóa thành viên", "Xóa " + display + " khỏi nhóm?",
                    "Xóa thành viên", () -> removeListener.accept(
                            new MemberRemoveRequest(member.conversationId(), member.userId()))));
            actions.add(roleBox, gc);
            actions.add(remove, gc);
        } else {
            actions.add(GroupUi.badge(roleLabel(member.role())), gc);
        }
        row.add(actions, BorderLayout.EAST);
        return row;
    }

    private static String roleLabel(MemberRole role) {
        return switch (role) {
            case OWNER -> "Chủ nhóm";
            case ADMIN -> "Quản trị viên";
            default -> "Thành viên";
        };
    }
}
