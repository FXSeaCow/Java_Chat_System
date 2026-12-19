package com.javachat.user.ui.groups;

import com.javachat.user.net.LiveApiClient;
import com.javachat.user.net.LiveApiClient.PinMode;
import com.javachat.user.ui.EChatDialog;

import javax.swing.*;
import javax.swing.text.*;
import java.awt.*;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.ExecutionException;

import static com.javachat.user.ui.groups.GroupUi.*;

public final class GroupPinDialog {
    private GroupPinDialog() {}

    public static void show(Window owner, LiveApiClient api) {
        while (!api.isEncryptionUnlocked()) {
            PinMode mode = api.pinMode();
            JDialog dialog = new JDialog(owner, "Chat nhóm", Dialog.ModalityType.APPLICATION_MODAL);
            dialog.setUndecorated(true);
            dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
            boolean[] reload = {false};
            EChatDialog.showModal(dialog, owner, form(dialog, api, mode, () -> reload[0] = true));
            if (!reload[0]) break;
        }
    }

    static JPanel form(JDialog dialog, LiveApiClient api, PinMode mode, Runnable reload) {
        boolean setup = mode == PinMode.CREATE;
        boolean available = mode == PinMode.CREATE || mode == PinMode.UNLOCK;
        JPanel card = new Round(new BorderLayout(0, 16), 22, CARD, BORDER);
        card.setBorder(BorderFactory.createEmptyBorder(24, 26, 22, 26));
        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);
        card.add(body);
        JLabel title = new JLabel(setup ? "Tạo mã PIN cho chat nhóm" : "Mở khóa chat nhóm");
        title.setFont(font(Font.BOLD, 21));
        title.setForeground(INK);
        body.add(title);
        body.add(Box.createVerticalStrut(8));
        body.add(hint("<html>" + switch (mode) {
            case CREATE -> "Chọn 6 chữ số để bảo vệ tin nhắn nhóm trên máy này.<br>Hãy ghi nhớ mã này vì bạn chưa thể đặt lại PIN.";
            case LEGACY_LOCKED -> "Máy này chưa chuyển được lịch sử nhóm cũ sang PIN.<br>Dữ liệu vẫn được giữ nguyên. Nếu còn phiên đăng nhập<br>mở được nhóm, hãy tạo PIN tại đó trước khi đăng xuất.";
            case UNLOCK -> "Nhập mã PIN 6 chữ số bạn đã tạo cho chat nhóm.<br>Đổi mật khẩu đăng nhập không làm thay đổi PIN.";
            case UNAVAILABLE -> "Không đọc được khóa nhóm trên máy này.<br>Bạn vẫn có thể nhắn tin riêng.";
        } + "</html>"));
        JPasswordField pin = field(body, setup ? "Mã PIN mới" : "Mã PIN", true, available);
        JPasswordField confirm = field(body, "Nhập lại mã PIN", true, setup);
        body.add(Box.createVerticalStrut(10));
        JCheckBox remember = new JCheckBox("Tự mở chat nhóm trên máy này trong 30 ngày");
        if (available && com.javachat.user.crypto.LocalIdentityStore.supportsTrust()) {
            remember.setOpaque(false);
            remember.setForeground(INK);
            remember.setFont(font(Font.PLAIN, 14));
            remember.setAlignmentX(Component.LEFT_ALIGNMENT);
            body.add(remember);
            body.add(Box.createVerticalStrut(5));
        }
        JLabel feedback = hint(available && remember.getParent() != null
                ? "Chỉ bật nếu bạn dùng riêng tài khoản Windows này." : " ");
        body.add(feedback);
        JPanel actions = new JPanel(new GridLayout(1, 2, 12, 0));
        actions.setOpaque(false);
        card.add(actions, BorderLayout.SOUTH);
        Btn cancel = new Btn(available ? "Để sau" : "Đóng", Kind.SOFT);
        cancel.addActionListener(event -> dialog.dispose());
        actions.add(cancel);
        Btn submit = new Btn(setup ? "Tạo mã PIN" : "Mở khóa", Kind.PRIMARY);
        if (available) {
            actions.add(submit);
            dialog.getRootPane().setDefaultButton(submit);
        }
        submit.addActionListener(event -> {
            char[] code = pin.getPassword();
            char[] repeat = confirm.getPassword();
            boolean trust = remember.isSelected();
            String error = null;
            if (code.length != 6) error = "Mã PIN cần đủ 6 chữ số.";
            else if (setup && !Arrays.equals(code, repeat)) {
                error = "Hai mã PIN chưa khớp. Hãy nhập lại.";
                confirm.setText("");
                confirm.requestFocusInWindow();
            }
            Arrays.fill(repeat, '\0');
            if (error != null) {
                Arrays.fill(code, '\0');
                feedback.setForeground(DANGER);
                feedback.setText(error);
                return;
            }
            dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
            var controls = java.util.List.of(pin, confirm, remember, cancel, submit);
            controls.forEach(control -> control.setEnabled(false));
            feedback.setForeground(MUTED);
            feedback.setText(setup ? "Đang lưu mã PIN…" : "Đang mở khóa…");
            new SwingWorker<Void, Void>() {
                protected Void doInBackground() throws IOException {
                    try {
                        api.unlockGroupPin(mode, code, trust);
                        return null;
                    } finally {
                        Arrays.fill(code, '\0');
                    }
                }

                protected void done() {
                    pin.setText("");
                    confirm.setText("");
                    try {
                        get();
                        dialog.dispose();
                        return;
                    } catch (ExecutionException failure) {
                        if (api.isEncryptionUnlocked()) {
                            EChatDialog.message(dialog, "Chat nhóm", failure.getCause().getMessage(), EChatDialog.Kind.WARNING);
                            dialog.dispose();
                            return;
                        }
                        feedback.setText(failure.getCause() instanceof IOException io
                                ? io.getMessage() : "Không thể mở khóa. Vui lòng thử lại.");
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        dialog.dispose();
                        return;
                    }
                    feedback.setForeground(DANGER);
                    dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
                    if (api.pinMode() != mode) {
                        submit.setText("Nhập lại PIN");
                        for (var listener : submit.getActionListeners()) submit.removeActionListener(listener);
                        submit.addActionListener(e -> { reload.run(); dialog.dispose(); });
                        cancel.setEnabled(true);
                        submit.setEnabled(true);
                    } else {
                        controls.forEach(control -> control.setEnabled(true));
                        pin.requestFocusInWindow();
                    }
                }
            }.execute();
        });
        card.setPreferredSize(new Dimension(478, card.getPreferredSize().height));
        return card;
    }

    /** Keep one password document so paste, selection and keyboard navigation work across all six slots. */
    private static final class PinField extends JPasswordField {
        PinField() {
            setOpaque(false);
            addCaretListener(event -> repaint());
            addFocusListener(new java.awt.event.FocusAdapter() {
                public void focusGained(java.awt.event.FocusEvent event) { repaint(); }
                public void focusLost(java.awt.event.FocusEvent event) { repaint(); }
            });
        }

        @Override public int viewToModel2D(java.awt.geom.Point2D point) {
            int position = (int) Math.round(6 * point.getX() / Math.max(1, getWidth()));
            return Math.clamp(position, 0, getDocument().getLength());
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int width = getWidth() / 6;
            int height = getHeight();
            int count = getDocument().getLength();
            for (int i = 0; i < 6; i++) {
                int x = i * width;
                boolean selected = i >= getSelectionStart() && i < getSelectionEnd();
                boolean active = hasFocus() && i == Math.min(getCaretPosition(), 5);
                g.setColor(selected ? SOFT_HOVER : SOFT);
                g.fillRoundRect(x + 3, 1, width - 6, height - 2, 14, 14);
                if (active || selected) {
                    g.setStroke(new BasicStroke(2));
                    g.setColor(TEAL);
                    g.drawRoundRect(x + 3, 1, width - 6, height - 3, 14, 14);
                }
                if (i < count) {
                    g.setColor(isEnabled() ? INK : MUTED);
                    g.fillOval(x + width / 2 - 5, height / 2 - 5, 10, 10);
                }
            }
            g.dispose();
        }
    }

    private static JPasswordField field(JPanel body, String label, boolean numeric, boolean visible) {
        JPasswordField input = numeric ? new PinField() : new JPasswordField();
        if (!visible) return input;
        JLabel caption = new JLabel(label);
        caption.setLabelFor(input);
        caption.setFont(font(Font.BOLD, 14));
        caption.setForeground(INK);
        body.add(Box.createVerticalStrut(16));
        body.add(caption);
        body.add(Box.createVerticalStrut(6));
        input.setAlignmentX(Component.LEFT_ALIGNMENT);
        input.setBorder(BorderFactory.createEmptyBorder(9, 12, 9, 12));
        input.setBackground(SOFT);
        input.setForeground(INK);
        input.setCaretColor(TEAL);
        input.setFont(font(Font.BOLD, 20));
        if (numeric) {
            input.setHorizontalAlignment(JTextField.CENTER);
            input.setEchoChar('●');
            ((AbstractDocument) input.getDocument()).setDocumentFilter(new DocumentFilter() {
                public void insertString(FilterBypass fb, int offset, String text, AttributeSet attrs)
                        throws BadLocationException {
                    replace(fb, offset, 0, text, attrs);
                }
                public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs)
                        throws BadLocationException {
                    if (text == null || (fb.getDocument().getLength() - length + text.length() <= 6
                            && text.matches("[0-9]*"))) super.replace(fb, offset, length, text, attrs);
                }
            });
        }
        body.add(input);
        return input;
    }
}
