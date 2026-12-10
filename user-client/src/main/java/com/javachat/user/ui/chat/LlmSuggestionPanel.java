package com.javachat.user.ui.chat;

import com.javachat.user.ui.ActionButton;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneConstants;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.geom.Path2D;

/** Prompt editor for AI suggestions; results are placed in the chat composer. */
public final class LlmSuggestionPanel extends JPanel {
    private static final Color INK = ChatTheme.INK;
    private static final Color MUTED = ChatTheme.MUTED;
    private final JLabel status = new JLabel();
    private final JTextArea suggestion = new JTextArea(3, 24) {
        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (!getText().isEmpty() || hasFocus()) return;
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(MUTED);
            g.setFont(getFont());
            g.drawString("Viết ý bạn muốn nhắn tại đây...", 0, g.getFontMetrics().getAscent());
            g.dispose();
        }
    };
    private final JButton generate = new ActionButton("Tạo gợi ý", ActionButton.Style.PRIMARY);
    private final JButton close = new CloseButton();
    private Runnable generateAction = () -> { };
    private Runnable closeAction = () -> { };

    public LlmSuggestionPanel() {
        setLayout(new BoxLayout(this, BoxLayout.X_AXIS));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(12, 16, 10, 16));
        JPanel card = new RoundedCard();
        card.setMaximumSize(new Dimension(860, Integer.MAX_VALUE));
        add(Box.createHorizontalGlue());
        add(card);
        add(Box.createHorizontalGlue());

        JPanel heading = new JPanel(new BorderLayout(12, 0));
        heading.setOpaque(false);
        heading.add(new AiMark(), BorderLayout.WEST);
        JPanel headingText = new JPanel();
        headingText.setOpaque(false);
        headingText.setLayout(new BoxLayout(headingText, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("Trợ lý viết tin nhắn");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        title.setForeground(INK);
        title.setAlignmentX(LEFT_ALIGNMENT);
        status.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        status.setForeground(MUTED);
        status.setAlignmentX(LEFT_ALIGNMENT);
        headingText.add(title);
        headingText.add(Box.createVerticalStrut(3));
        headingText.add(status);
        heading.add(headingText, BorderLayout.CENTER);
        close.setToolTipText("Đóng trợ lý AI");
        close.getAccessibleContext().setAccessibleName("Đóng trợ lý AI");
        close.addActionListener(event -> closeAction.run());
        JPanel closeSlot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        closeSlot.setOpaque(false);
        closeSlot.add(close);
        heading.add(closeSlot, BorderLayout.EAST);
        card.add(heading, BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(0, 8));
        body.setOpaque(false);
        JLabel fieldLabel = new JLabel("Ý muốn nhắn");
        fieldLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        fieldLabel.setForeground(INK);
        body.add(fieldLabel, BorderLayout.NORTH);
        JPanel field = new RoundedField();
        field.setLayout(new BorderLayout());
        field.setBorder(BorderFactory.createEmptyBorder(10, 13, 10, 8));
        suggestion.setEditable(true);
        suggestion.setLineWrap(true);
        suggestion.setWrapStyleWord(true);
        suggestion.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        suggestion.setForeground(INK);
        suggestion.setCaretColor(ChatTheme.TEAL_DARK);
        suggestion.setOpaque(false);
        suggestion.setBorder(null);
        suggestion.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) { field.repaint(); }
            @Override public void focusLost(FocusEvent event) { field.repaint(); }
        });
        JScrollPane scroll = new JScrollPane(suggestion);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(null);
        scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setPreferredSize(new Dimension(200, 72));
        styleScrollBar(scroll.getVerticalScrollBar());
        field.add(scroll, BorderLayout.CENTER);
        body.add(field, BorderLayout.CENTER);
        card.add(body, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.setOpaque(false);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        generate.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        generate.addActionListener(event -> generateAction.run());
        actions.add(generate);
        bottom.add(actions, BorderLayout.NORTH);
        JLabel privacy = new JLabel("Nội dung nhập và tin nhắn gần đây có thể được gửi tới AI.");
        privacy.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        privacy.setForeground(new Color(99, 123, 121));
        bottom.add(privacy, BorderLayout.SOUTH);
        card.add(bottom, BorderLayout.SOUTH);
        reset(true);
        Dimension cardSize = card.getPreferredSize();
        card.setPreferredSize(new Dimension(680, cardSize.height));
    }

    public void setGenerateAction(Runnable action) { generateAction = action; }
    public void setCloseAction(Runnable action) { closeAction = action; }

    public void reset(boolean available) {
        suggestion.setText("");
        suggestion.setEditable(true);
        status.setForeground(MUTED);
        status.setText(available ? "Viết vài ý chính bên dưới để bắt đầu." : "Chưa kết nối dịch vụ gợi ý AI.");
        generate.setEnabled(available);
    }

    public void setLoading() {
        status.setForeground(ChatTheme.TEAL_DARK);
        status.setText("Đang tạo gợi ý...");
        suggestion.setEditable(false);
        generate.setEnabled(false);
    }

    public void setError(String message) {
        status.setForeground(new Color(166, 70, 58));
        status.setText(message == null || message.isBlank() ? "Không thể tạo gợi ý. Hãy thử lại." : message);
        suggestion.setEditable(true);
        generate.setEnabled(true);
    }

    public void prepareDraft(String text) {
        if (suggestion.getText().isBlank() && text != null && !text.isBlank()) {
            suggestion.setText(text);
            status.setForeground(MUTED);
            status.setText("Đã lấy nội dung từ ô nhập để tạo gợi ý.");
        }
    }

    public String draft() { return suggestion.getText(); }

    private static Graphics2D aa(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        return g;
    }

    private static void styleScrollBar(JScrollBar bar) {
        bar.setPreferredSize(new Dimension(8, 0));
        bar.setUnitIncrement(16);
        bar.setUI(new BasicScrollBarUI() {
            @Override protected void paintTrack(Graphics graphics, JComponent component, Rectangle bounds) { }
            @Override protected void paintThumb(Graphics graphics, JComponent component, Rectangle bounds) {
                if (bounds.isEmpty()) return;
                Graphics2D g = aa(graphics);
                g.setColor(new Color(170, 203, 187));
                g.fillRoundRect(bounds.x + 1, bounds.y + 2, bounds.width - 2, bounds.height - 4, 6, 6);
                g.dispose();
            }
            @Override protected JButton createDecreaseButton(int orientation) { return zeroButton(); }
            @Override protected JButton createIncreaseButton(int orientation) { return zeroButton(); }
            private JButton zeroButton() {
                JButton button = new JButton();
                button.setPreferredSize(new Dimension(0, 0));
                return button;
            }
        });
    }

    private static final class RoundedCard extends JPanel {
        RoundedCard() {
            super(new BorderLayout(0, 14));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(18, 20, 17, 20));
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = aa(graphics);
            g.setColor(new Color(27, 76, 68, 22));
            g.fillRoundRect(3, 5, getWidth() - 6, getHeight() - 7, 24, 24);
            g.setColor(ChatTheme.MILK);
            g.fillRoundRect(1, 1, getWidth() - 3, getHeight() - 5, 24, 24);
            g.setColor(ChatTheme.BORDER);
            g.drawRoundRect(1, 1, getWidth() - 4, getHeight() - 6, 24, 24);
            g.dispose();
        }
    }

    private final class RoundedField extends JPanel {
        RoundedField() { setOpaque(false); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = aa(graphics);
            g.setColor(new Color(248, 250, 247));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
            g.setColor(suggestion.hasFocus() ? ChatTheme.TEAL : new Color(219, 230, 220));
            g.setStroke(new BasicStroke(suggestion.hasFocus() ? 1.6f : 1f));
            g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 16, 16);
            g.dispose();
        }
    }

    private static final class AiMark extends JPanel {
        AiMark() {
            setOpaque(false);
            setPreferredSize(new Dimension(42, 42));
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = aa(graphics);
            g.setPaint(new GradientPaint(2, 2, new Color(77, 199, 179), 40, 40, ChatTheme.TEAL_DARK));
            g.fillRoundRect(1, 1, 40, 40, 15, 15);
            Path2D.Double star = new Path2D.Double();
            star.moveTo(21, 10);
            star.lineTo(24, 18);
            star.lineTo(32, 21);
            star.lineTo(24, 24);
            star.lineTo(21, 32);
            star.lineTo(18, 24);
            star.lineTo(10, 21);
            star.lineTo(18, 18);
            star.closePath();
            g.setColor(Color.WHITE);
            g.fill(star);
            g.dispose();
        }
    }

    private static final class CloseButton extends JButton {
        CloseButton() {
            setPreferredSize(new Dimension(32, 32));
            setBorder(null);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = aa(graphics);
            g.setColor(getModel().isRollover() ? new Color(226, 241, 232) : new Color(242, 247, 241));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
            g.setColor(hasFocus() ? ChatTheme.TEAL_DARK : new Color(218, 232, 221));
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            g.setColor(INK);
            g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int cx = getWidth() / 2;
            int cy = getHeight() / 2;
            g.drawLine(cx - 4, cy - 4, cx + 4, cy + 4);
            g.drawLine(cx + 4, cy - 4, cx - 4, cy + 4);
            g.dispose();
        }
    }
}
