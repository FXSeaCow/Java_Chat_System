package com.javachat.user.ui.chat;

import com.javachat.user.ui.ActionButton;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;

/** Editable AI draft and reviewable result. Only the user can insert it into chat. */
public final class LlmSuggestionPanel extends JPanel {
    private static final Color INK = ChatTheme.INK;
    private static final Color MUTED = ChatTheme.MUTED;
    private static final Color BORDER = ChatTheme.BORDER;
    private final JLabel status = new JLabel();
    private final Component statusGap = Box.createVerticalStrut(8);
    private final JTextArea suggestion = new JTextArea(3, 24);
    private final JButton generate = new ActionButton("Tạo gợi ý", ActionButton.Style.PRIMARY);
    private final JButton rewrite = new ActionButton("Chỉnh bản nháp", ActionButton.Style.SECONDARY);
    private final JButton insert = new ActionButton("Chèn vào ô nhập", ActionButton.Style.SECONDARY);
    private final JButton close = new ActionButton("Đóng", ActionButton.Style.SECONDARY);
    private Runnable generateAction = () -> { };
    private Runnable rewriteAction = () -> { };
    private Runnable insertAction = () -> { };
    private Runnable closeAction = () -> { };

    public LlmSuggestionPanel() {
        super(new BorderLayout(0, 10));
        setBackground(ChatTheme.TEAL_PALE);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER),
                BorderFactory.createEmptyBorder(14, 20, 14, 20)));
        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        JLabel title = new JLabel("✦ Trợ lý AI cho tin nhắn");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        title.setForeground(INK);
        heading.add(title, BorderLayout.WEST);
        close.addActionListener(event -> closeAction.run());
        heading.add(close, BorderLayout.EAST);
        add(heading, BorderLayout.NORTH);

        JPanel content = new JPanel();
        content.setOpaque(false);
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        status.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        status.setForeground(MUTED);
        status.setAlignmentX(LEFT_ALIGNMENT);
        content.add(status);
        content.add(statusGap);
        JLabel privacy = new JLabel("Nội dung bạn gõ và ngữ cảnh gần đây có thể được gửi tới AI.");
        privacy.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        privacy.setForeground(MUTED);
        privacy.setAlignmentX(LEFT_ALIGNMENT);
        content.add(privacy);
        content.add(Box.createVerticalStrut(8));
        suggestion.setEditable(true);
        suggestion.setLineWrap(true);
        suggestion.setWrapStyleWord(true);
        suggestion.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        suggestion.setForeground(INK);
        suggestion.setBackground(ChatTheme.MILK);
        suggestion.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        JScrollPane suggestionScroll = new JScrollPane(suggestion);
        suggestionScroll.setBorder(BorderFactory.createLineBorder(BORDER));
        suggestionScroll.setPreferredSize(new Dimension(200, 74));
        suggestionScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 74));
        suggestionScroll.setAlignmentX(LEFT_ALIGNMENT);
        content.add(suggestionScroll);
        add(content, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        generate.addActionListener(event -> generateAction.run());
        rewrite.addActionListener(event -> rewriteAction.run());
        insert.addActionListener(event -> insertAction.run());
        actions.add(generate);
        actions.add(rewrite);
        actions.add(insert);
        add(actions, BorderLayout.SOUTH);
        reset(true);
    }

    public void setGenerateAction(Runnable action) { generateAction = action; }
    public void setRewriteAction(Runnable action) { rewriteAction = action; }
    public void setInsertAction(Runnable action) { insertAction = action; }
    public void setCloseAction(Runnable action) { closeAction = action; }

    public void reset(boolean available) {
        suggestion.setText("");
        suggestion.setEditable(true);
        status.setText(available ? "Gõ vào ô trắng rồi chọn Tạo gợi ý hoặc Chỉnh bản nháp."
                : "Chưa kết nối dịch vụ gợi ý AI.");
        showStatus(true);
        generate.setEnabled(available);
        rewrite.setEnabled(available);
        insert.setEnabled(false);
    }

    public void setLoading(boolean rewriting) {
        status.setText(rewriting ? "Đang chỉnh bản nháp..." : "Đang tạo gợi ý...");
        showStatus(true);
        suggestion.setEditable(false);
        generate.setEnabled(false);
        rewrite.setEnabled(false);
        insert.setEnabled(false);
    }

    public void setSuggestion(String text) {
        suggestion.setText(text == null ? "" : text.strip());
        suggestion.setEditable(true);
        suggestion.setCaretPosition(0);
        showStatus(false);
        generate.setEnabled(true);
        rewrite.setEnabled(true);
        insert.setEnabled(!suggestion.getText().isBlank());
    }

    public void setError(String message) {
        status.setText(message == null || message.isBlank() ? "Không thể tạo gợi ý. Hãy thử lại." : message);
        showStatus(true);
        suggestion.setEditable(true);
        generate.setEnabled(true);
        rewrite.setEnabled(true);
        insert.setEnabled(false);
    }

    public void prepareDraft(String text) {
        if (suggestion.getText().isBlank() && text != null && !text.isBlank()) suggestion.setText(text);
    }

    public String draft() { return suggestion.getText(); }
    public String suggestion() { return suggestion.getText(); }

    private void showStatus(boolean visible) {
        status.setVisible(visible);
        statusGap.setVisible(visible);
    }
}
