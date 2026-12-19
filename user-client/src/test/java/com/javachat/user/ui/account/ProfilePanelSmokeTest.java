package com.javachat.user.ui.account;

import com.javachat.shared.dto.AuthDtos.ProfileUpdateRequest;
import com.javachat.shared.model.Gender;
import com.javachat.shared.model.User;
import com.javachat.user.mock.MockChatStore;

import javax.swing.JButton;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Run headless: java -Djava.awt.headless=true ... ProfilePanelSmokeTest */
public final class ProfilePanelSmokeTest {
    private ProfilePanelSmokeTest() { }

    public static void main(String[] args) throws Exception {
        var file = java.nio.file.Files.createTempFile("avatar", ".png");
        try {
            var image = new java.awt.image.BufferedImage(300, 200, java.awt.image.BufferedImage.TYPE_INT_RGB);
            javax.imageio.ImageIO.write(image, "png", file.toFile());
            String photo = com.javachat.user.ui.groups.AvatarPhoto.encode(file.toFile());
            SwingUtilities.invokeAndWait(() -> run(photo));
        } finally { java.nio.file.Files.deleteIfExists(file); }
        System.out.println("ProfilePanelSmokeTest passed");
    }

    private static void run(String photo) {
        checkCalendar();
        MockChatStore store = new MockChatStore();
        User me = store.currentUser();
        ProfilePanel panel = new ProfilePanel();
        List<ProfileUpdateRequest> sent = new ArrayList<>();
        panel.setUpdateListener(sent::add);
        panel.setUser(me);

        List<JTextField> fields = find(panel, JTextField.class);
        JTextField name = fields.get(0);
        JTextField address = fields.get(1);
        JButton remove = button(panel, "Xóa ảnh");
        DatePickerField birth = find(panel, DatePickerField.class).get(0);
        JTextField birthInput = find(birth, JTextField.class).get(0);
        GenderSelector gender = find(panel, GenderSelector.class).get(0);
        JButton save = button(panel, "Lưu thay đổi");
        JButton reset = button(panel, "Hoàn tác");

        check(name.getText().equals("Nguyễn Hoài An"), "loads display name");
        check(fields.size() == 3 && button(panel, "Chọn ảnh từ máy").isEnabled(), "local upload replaces URL field");
        check(birth.getDate().equals(LocalDate.of(2004, 3, 12)), "loads birth date");
        check(gender.getGender() == Gender.FEMALE && genderButton(gender, "Nữ").isSelected(),
                "loads selected gender icon");
        check(!save.isEnabled() && !reset.isEnabled(), "buttons disabled without changes");

        genderButton(gender, "Trống").doClick();
        check(gender.getGender() == null && save.isEnabled(), "empty gender icon clears value");
        genderButton(gender, "Nữ").doClick();
        check(!save.isEnabled(), "restoring gender clears edits");

        birthInput.setText("");
        check(birth.getDate() == null && save.isEnabled(), "clearing typed date enables save");
        birth.setDate(LocalDate.of(2004, 3, 12));
        check(!save.isEnabled(), "restoring birth date clears edits");

        name.setText("   ");
        check(save.isEnabled(), "save enabled after edit");
        save.doClick();
        check(sent.isEmpty(), "blank name rejected");

        name.setText("Nguyễn An");
        birth.setDate(LocalDate.now().plusDays(1));
        save.doClick();
        check(sent.isEmpty(), "future date rejected");

        birthInput.setText("31/02/2004");
        save.doClick();
        check(sent.isEmpty(), "invalid typed date rejected");

        birthInput.setText("29/2/2004");
        check(birth.getDate().equals(LocalDate.of(2004, 2, 29)), "valid typed leap date accepted");
        birthInput.setText("1/1/2004");
        remove.doClick();
        address.setText("");
        genderButton(gender, "Khác").doClick();
        save.doClick();
        check(sent.size() == 1, "valid form submitted");
        ProfileUpdateRequest request = sent.get(0);
        check(request.displayName().equals("Nguyễn An")
                && request.avatarUrl() == null
                && request.address() == null
                && request.dateOfBirth().equals(LocalDate.of(2004, 1, 1))
                && request.gender() == Gender.OTHER, "request matches form");
        check(!save.isEnabled(), "save disabled while saving");

        panel.setSaveFailed("Lỗi thử");
        check(save.isEnabled(), "retry possible after failure");
        panel.setUser(me);
        check(name.getText().equals("Nguyễn An"), "background refresh keeps unsaved edits");

        User updated = store.updateProfile(request);
        panel.setSaveSucceeded(updated);
        check(store.currentUser().displayName().equals("Nguyễn An")
                && store.currentUser().gender() == Gender.OTHER, "store updated");
        check(!save.isEnabled() && name.getText().equals("Nguyễn An"), "saved values become baseline");

        panel.selectAvatar(photo);
        check(save.isEnabled() && remove.isEnabled(), "upload enables save");
        reset.doClick();
        check(!save.isEnabled() && !remove.isEnabled(), "undo removes draft photo");
        panel.selectAvatar(photo);
        save.doClick();
        check(sent.size() == 2 && photo.equals(sent.getLast().avatarUrl()), "upload included in profile");
        panel.setSaveSucceeded(store.updateProfile(sent.getLast()));
        check(!save.isEnabled() && remove.isEnabled(), "saved photo reloaded");
        name.setText("Tên tạm");
        reset.doClick();
        check(name.getText().equals("Nguyễn An"), "reset restores saved values");
    }

    private static void checkCalendar() {
        var picker = new DatePickerField(java.time.format.DateTimeFormatter.ofPattern("dd/MM/uuuu"), () -> {});
        picker.setDate(LocalDate.of(2006, 12, 12));
        var calendar = picker.createCalendar();
        calendar.setSize(calendar.getPreferredSize());
        layoutTree(calendar);
        for (int day = 1; day <= 31; day++) {
            JButton cell = button(calendar, Integer.toString(day));
            var insets = cell.getInsets();
            int available = cell.getWidth() - insets.left - insets.right;
            check(available >= cell.getFontMetrics(cell.getFont()).stringWidth(cell.getText()),
                    "calendar day clipped: " + day);
        }
        button(calendar, "31").doClick();
        check(LocalDate.of(2006, 12, 31).equals(picker.getDate()), "select last day of December");
    }

    private static void layoutTree(Container root) {
        root.doLayout();
        for (Component child : root.getComponents()) {
            if (child instanceof Container nested) layoutTree(nested);
        }
    }

    private static <T extends Component> List<T> find(Container root, Class<T> type) {
        List<T> result = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) result.add(type.cast(child));
            if (child instanceof Container container) result.addAll(find(container, type));
        }
        return result;
    }

    private static JButton button(Container root, String text) {
        return find(root, JButton.class).stream().filter(b -> b.getText().equals(text)).findFirst().orElseThrow();
    }

    private static JToggleButton genderButton(Container root, String text) {
        return find(root, JToggleButton.class).stream()
                .filter(button -> button.getText().equals(text)).findFirst().orElseThrow();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
