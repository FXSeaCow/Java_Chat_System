package com.javachat.admin.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Checks layout and default actions without showing a window or calling the API. */
public final class AdminDialogSmokeTest {
    private static <T> List<T> find(Container root, Class<T> type) {
        List<T> matches = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) matches.add(type.cast(child));
            if (child instanceof Container nested) matches.addAll(find(nested, type));
        }
        return matches;
    }

    public static void main(String[] args) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("Skipping admin window checks in headless mode");
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            AdminTheme.installDefaults();
            JFrame owner = new JFrame();
            try {
                var create = new AdminUserDialog(owner, null);
                assert create.isUndecorated() && create.isModal();
                assert create.getRootPane().getActionForKeyStroke(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0)) != null;
                var fields = find(create, JTextField.class);
                assert fields.size() == 6;
                JButton save = create.getRootPane().getDefaultButton();
                save.doClick();
                assert create.isDisplayable();
                String[] values = {"Khả Lộc", "khaloc", "test@example.org", "HCM", "test-only", "different"};
                for (int i = 0; i < fields.size(); i++) fields.get(i).setText(values[i]);
                save.doClick();
                assert create.isDisplayable();
                fields.getLast().setText("test-only");
                var combos = find(create, JComboBox.class);
                assert combos.size() == 4;
                combos.get(1).setSelectedIndex(2);
                save.doClick();
                assert create.isDisplayable();
                combos.get(2).setSelectedItem("2000");
                combos.get(0).setSelectedIndex(29);
                combos.get(3).setSelectedIndex(1);
                save.doClick();
                assert !create.isDisplayable();

                var edit = new AdminUserDialog(owner, Map.of("display_name", "Khả Lộc",
                        "username", "khaloc", "email", "test@example.org"));
                edit.getRootPane().getDefaultButton().doClick();
                assert !edit.isDisplayable();

                var confirm = AdminDialog.prompt(owner, "Xác nhận", "Xóa tài khoản?",
                        AdminDialog.Kind.WARNING, "Xóa");
                assert "Hủy".equals(confirm.getRootPane().getDefaultButton().getText());
                confirm.getRootPane().getDefaultButton().doClick();
                assert !confirm.isDisplayable();

                var details = AdminDialog.groupDetails(owner.getRootPane(),
                        Map.of("member_details", "Thành viên\n".repeat(100)));
                details.validate();
                assert find(details, JScrollPane.class).getFirst().getVerticalScrollBar().isVisible();
                details.getRootPane().getDefaultButton().doClick();
                assert !details.isDisplayable();

                for (var kind : List.of(AdminDialog.Kind.ERROR, AdminDialog.Kind.INFO, AdminDialog.Kind.WARNING)) {
                    var notice = AdminDialog.prompt(owner, "Thông báo", null, kind, null);
                    assert notice.isUndecorated();
                    notice.getRootPane().getDefaultButton().doClick();
                    assert !notice.isDisplayable();
                }
            } finally {
                owner.dispose();
            }
        });
        System.out.println("AdminDialogSmokeTest passed");
    }
}
