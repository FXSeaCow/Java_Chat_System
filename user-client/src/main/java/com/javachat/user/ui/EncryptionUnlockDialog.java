package com.javachat.user.ui;

import com.javachat.user.ui.chat.ChatTheme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.util.Arrays;

/** Styled prompt for the device-local group encryption identity. */
public final class EncryptionUnlockDialog {
    private static final Color ERROR = new Color(175, 47, 47);

    private EncryptionUnlockDialog() { }

    public static char[] prompt(Window owner, boolean create) {
        JDialog dialog = new JDialog(owner, create ? "Tạo mã bảo vệ" : "Mở khóa chat nhóm",
                Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);
        dialog.setResizable(false);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        char[][] result = { null };

        JPanel shell = new JPanel(new BorderLayout());
        shell.setBackground(ChatTheme.MILK);
        shell.setBorder(BorderFactory.createLineBorder(ChatTheme.BORDER));

        JPanel chrome = new JPanel(new BorderLayout());
        chrome.setBackground(ChatTheme.TEAL_PALE);
        chrome.setBorder(BorderFactory.createEmptyBorder(7, 24, 7, 12));
        JLabel section = new JLabel("BẢO MẬT CHAT NHÓM");
        section.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        section.setForeground(ChatTheme.TEAL_DARK);
        chrome.add(section, BorderLayout.WEST);
        JButton close = new JButton("×");
        close.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 22));
        close.setForeground(ChatTheme.INK);
        close.setContentAreaFilled(false);
        close.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 4));
        close.setFocusPainted(false);
        close.addActionListener(event -> dialog.dispose());
        chrome.add(close, BorderLayout.EAST);
        shell.add(chrome, BorderLayout.NORTH);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBorder(BorderFactory.createEmptyBorder(25, 30, 25, 30));
        JLabel title = new JLabel(create ? "Tạo mã bảo vệ trên thiết bị" : "Mở khóa chat nhóm");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
        title.setForeground(ChatTheme.INK);
        title.setAlignmentX(0f);
        body.add(title);
        body.add(Box.createVerticalStrut(7));
        JLabel hint = new JLabel(create
                ? "Mã này bảo vệ khóa mã hóa chat nhóm trên máy và không được gửi lên Google."
                : "Nhập mã đã dùng để bảo vệ khóa chat nhóm trên thiết bị này.");
        hint.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        hint.setForeground(ChatTheme.MUTED);
        hint.setAlignmentX(0f);
        body.add(hint);
        body.add(Box.createVerticalStrut(22));

        JPasswordField password = field();
        body.add(label(create ? "Mã bảo vệ mới" : "Mã bảo vệ"));
        body.add(Box.createVerticalStrut(7));
        body.add(password);
        JPasswordField confirmation = create ? field() : null;
        if (create) {
            body.add(Box.createVerticalStrut(15));
            body.add(label("Nhập lại mã bảo vệ"));
            body.add(Box.createVerticalStrut(7));
            body.add(confirmation);
        }

        JCheckBox reveal = new JCheckBox("Hiện mã bảo vệ");
        reveal.setOpaque(false);
        reveal.setForeground(ChatTheme.INK);
        reveal.setAlignmentX(0f);
        char echo = password.getEchoChar();
        reveal.addActionListener(event -> {
            char value = reveal.isSelected() ? (char) 0 : echo;
            password.setEchoChar(value);
            if (confirmation != null) confirmation.setEchoChar(value);
        });
        body.add(Box.createVerticalStrut(10));
        body.add(reveal);
        JLabel error = new JLabel(" ");
        error.setForeground(ERROR);
        error.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        error.setAlignmentX(0f);
        body.add(Box.createVerticalStrut(6));
        body.add(error);
        body.add(Box.createVerticalStrut(14));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 9, 0));
        actions.setOpaque(false);
        actions.setAlignmentX(0f);
        actions.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        ActionButton cancel = new ActionButton("Để sau", ActionButton.Style.SECONDARY);
        cancel.addActionListener(event -> dialog.dispose());
        ActionButton submit = new ActionButton(create ? "Tạo mã bảo vệ" : "Mở khóa", ActionButton.Style.PRIMARY);
        submit.addActionListener(event -> {
            char[] value = password.getPassword();
            char[] repeated = confirmation == null ? null : confirmation.getPassword();
            if (value.length < 8) {
                error.setText("Mã bảo vệ cần có ít nhất 8 ký tự.");
                Arrays.fill(value, '\0');
                if (repeated != null) Arrays.fill(repeated, '\0');
                return;
            }
            if (repeated != null && !Arrays.equals(value, repeated)) {
                error.setText("Hai mã bảo vệ chưa khớp.");
                Arrays.fill(value, '\0');
                Arrays.fill(repeated, '\0');
                return;
            }
            if (repeated != null) Arrays.fill(repeated, '\0');
            result[0] = value;
            dialog.dispose();
        });
        actions.add(cancel);
        actions.add(submit);
        body.add(actions);
        Dimension naturalSize = body.getPreferredSize();
        body.setPreferredSize(new Dimension(520, naturalSize.height + 10));
        shell.add(body, BorderLayout.CENTER);
        dialog.getRootPane().setDefaultButton(submit);
        javax.swing.SwingUtilities.invokeLater(password::requestFocusInWindow);
        EChatDialog.showModal(dialog, owner, shell);
        return result[0];
    }

    private static JLabel label(String text) {
        JLabel label = new JLabel(text);
        label.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        label.setForeground(ChatTheme.INK);
        label.setAlignmentX(0f);
        return label;
    }

    private static JPasswordField field() {
        JPasswordField field = new JPasswordField();
        field.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
        field.setForeground(ChatTheme.INK);
        field.setBackground(Color.WHITE);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ChatTheme.BORDER),
                BorderFactory.createEmptyBorder(0, 13, 0, 13)));
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 45));
        field.setPreferredSize(new Dimension(460, 45));
        field.setAlignmentX(0f);
        return field;
    }
}
