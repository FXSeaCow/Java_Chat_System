package com.javachat.user.ui.groups;

import com.javachat.shared.dto.GroupDtos.GroupCreateRequest;
import com.javachat.shared.model.User;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Form for JC-34. Submits data through a callback and performs no network work. */
public final class GroupCreatePanel extends JPanel {
    private final GroupUi.Field name = new GroupUi.Field("Ví dụ: Java Study Group");
    private final JTextArea description = new JTextArea(3, 20);
    private final GroupUi.Field search = new GroupUi.Field("Tìm thành viên…");
    private final JPanel memberList = new JPanel();
    private final JLabel selectedCount = new JLabel("Đã chọn 0");
    private final JLabel validation = new JLabel(" ");
    private final GroupUi.Btn create = new GroupUi.Btn("Tạo nhóm", GroupUi.Kind.PRIMARY);
    private final List<MemberChoice> choices = new ArrayList<>();
    private Consumer<GroupCreateRequest> createListener = ignored -> { };

    public GroupCreatePanel() {
        super(new BorderLayout());
        setBackground(GroupUi.PAGE);
        setBorder(BorderFactory.createEmptyBorder(24, 28, 24, 28));

        GroupUi.Round card = new GroupUi.Round(new BorderLayout(0, 20), 28, GroupUi.CARD, GroupUi.BORDER);
        card.setBorder(BorderFactory.createEmptyBorder(28, 32, 28, 32));

        // header
        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.add(GroupUi.title("Tạo nhóm chat"));
        GroupUi.gap(header, 6);
        header.add(GroupUi.hint("Đặt tên nhóm và chọn ít nhất một thành viên."));
        card.add(header, BorderLayout.NORTH);

        // name + description + picker header
        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.add(GroupUi.section("Tên nhóm *"));
        GroupUi.gap(top, 8);
        name.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        top.add(GroupUi.left(name));
        GroupUi.gap(top, 16);
        top.add(GroupUi.section("Mô tả"));
        GroupUi.gap(top, 8);
        top.add(GroupUi.areaBox(description, 84));
        GroupUi.gap(top, 18);

        JPanel pickerHead = new JPanel(new BorderLayout());
        pickerHead.setOpaque(false);
        pickerHead.add(GroupUi.section("Chọn thành viên"), BorderLayout.WEST);
        selectedCount.setFont(GroupUi.font(Font.PLAIN, 12));
        selectedCount.setForeground(GroupUi.MUTED);
        pickerHead.add(selectedCount, BorderLayout.EAST);
        top.add(GroupUi.left(pickerHead));
        GroupUi.gap(top, 8);
        search.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        top.add(GroupUi.left(search));
        GroupUi.onChange(search, this::applyFilter);

        // member list
        memberList.setOpaque(false);
        memberList.setLayout(new BoxLayout(memberList, BoxLayout.Y_AXIS));
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(memberList, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(holder);
        GroupUi.thinScroll(scroll);
        GroupUi.Round listBox = new GroupUi.Round(new BorderLayout(), 18, Color.WHITE, GroupUi.BORDER);
        listBox.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        listBox.add(scroll, BorderLayout.CENTER);
        listBox.setPreferredSize(new Dimension(500, 200));

        JPanel form = new JPanel(new BorderLayout(0, 10));
        form.setOpaque(false);
        form.add(top, BorderLayout.NORTH);
        form.add(listBox, BorderLayout.CENTER);
        card.add(form, BorderLayout.CENTER);

        // footer
        JPanel footer = new JPanel(new BorderLayout(12, 0));
        footer.setOpaque(false);
        validation.setFont(GroupUi.font(Font.PLAIN, 13));
        validation.setForeground(GroupUi.DANGER);
        create.addActionListener(event -> submit());
        footer.add(validation, BorderLayout.CENTER);
        footer.add(create, BorderLayout.EAST);
        card.add(footer, BorderLayout.SOUTH);

        add(card, BorderLayout.CENTER);
        showEmptyHint();
    }

    public void setAvailableMembers(List<User> users) {
        var selectedIds = choices.stream().filter(choice -> choice.selected.isSelected())
                .map(choice -> choice.user.id()).collect(java.util.stream.Collectors.toSet());
        choices.clear();
        memberList.removeAll();
        if (users != null) for (User user : users) {
            MemberChoice choice = new MemberChoice(user);
            choice.selected.setSelected(selectedIds.contains(user.id()));
            choices.add(choice);
            memberList.add(choice);
        }
        if (choices.isEmpty()) showEmptyHint();
        updateCount();
        applyFilter();
    }

    public void setCreateListener(Consumer<GroupCreateRequest> listener) {
        createListener = listener == null ? ignored -> { } : listener;
    }

    public void clearForm() {
        name.setText("");
        description.setText("");
        search.setText("");
        validation.setText(" ");
        choices.forEach(choice -> choice.selected.setSelected(false));
        updateCount();
    }

    public void setPending(boolean pending) {
        create.setEnabled(!pending);
        create.setText(pending ? "Đang tạo nhóm…" : "Tạo nhóm");
    }

    public void preselectMember(long userId) {
        clearForm();
        choices.forEach(choice -> choice.selected.setSelected(choice.user.id() == userId));
        updateCount();
        name.requestFocusInWindow();
    }

    private void submit() {
        if (!create.isEnabled()) return;
        String groupName = name.getText().strip();
        List<Long> ids = choices.stream().filter(c -> c.selected.isSelected()).map(c -> c.user.id()).toList();
        if (groupName.isEmpty()) { validation.setText("Vui lòng nhập tên nhóm."); name.requestFocusInWindow(); return; }
        if (ids.isEmpty()) { validation.setText("Vui lòng chọn ít nhất một thành viên."); return; }
        validation.setText(" ");
        createListener.accept(new GroupCreateRequest(groupName, description.getText().strip(), null, ids));
    }

    private void applyFilter() {
        String query = search.getText().strip().toLowerCase();
        for (MemberChoice choice : choices) {
            choice.setVisible(query.isEmpty() || choice.haystack.contains(query));
        }
        memberList.revalidate();
        memberList.repaint();
    }

    private void updateCount() {
        long count = choices.stream().filter(c -> c.selected.isSelected()).count();
        selectedCount.setText("Đã chọn " + count);
    }

    private void showEmptyHint() {
        JLabel empty = new JLabel("Chưa có người dùng nào để thêm.");
        empty.setFont(GroupUi.font(Font.PLAIN, 13));
        empty.setForeground(GroupUi.MUTED);
        empty.setBorder(BorderFactory.createEmptyBorder(14, 12, 14, 12));
        memberList.add(empty);
    }

    private final class MemberChoice extends JPanel {
        final User user;
        final JCheckBox selected = new JCheckBox();
        final String haystack;

        MemberChoice(User user) {
            super(new BorderLayout(12, 0));
            this.user = user;
            String display = GroupUi.display(user);
            this.haystack = (display + " " + user.username()).toLowerCase();
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            JLabel nameLabel = new JLabel(display);
            nameLabel.setFont(GroupUi.font(Font.BOLD, 14));
            nameLabel.setForeground(GroupUi.INK);
            JLabel userLabel = new JLabel("@" + user.username());
            userLabel.setFont(GroupUi.font(Font.PLAIN, 12));
            userLabel.setForeground(GroupUi.MUTED);
            JPanel text = new JPanel();
            text.setOpaque(false);
            text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
            text.add(Box.createVerticalGlue());
            text.add(nameLabel);
            text.add(Box.createVerticalStrut(2));
            text.add(userLabel);
            text.add(Box.createVerticalGlue());

            selected.setOpaque(false);
            selected.setFocusPainted(false);
            selected.addChangeListener(event -> { repaint(); updateCount(); });

            add(new GroupUi.Avatar(display, 38), BorderLayout.WEST);
            add(text, BorderLayout.CENTER);
            add(selected, BorderLayout.EAST);

            addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) { selected.setSelected(!selected.isSelected()); }
            });
            setAlignmentX(LEFT_ALIGNMENT);
            setMaximumSize(new Dimension(Integer.MAX_VALUE, getPreferredSize().height));
        }

        @Override protected void paintComponent(Graphics g) {
            if (selected.isSelected()) {
                Graphics2D g2 = GroupUi.aa(g);
                g2.setColor(GroupUi.SOFT);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }
}
