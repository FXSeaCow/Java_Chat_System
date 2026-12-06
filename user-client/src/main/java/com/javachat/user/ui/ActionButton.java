package com.javachat.user.ui;

import com.javachat.user.ui.chat.ChatTheme;

import javax.swing.JButton;
import javax.swing.Timer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/** Rounded action button with smooth hover transition, press feedback and soft shadow. */
public final class ActionButton extends JButton {
    public enum Style { PRIMARY, SECONDARY, DANGER, TAB }

    private final Style style;
    private float hover;
    private Timer timer;

    public ActionButton(String label, Style style) {
        super(label);
        this.style = style;
        setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        setOpaque(false);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setRolloverEnabled(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent event) { animateTo(1f); }
            @Override public void mouseExited(MouseEvent event) { animateTo(0f); }
        });
    }

    private void animateTo(float target) {
        if (timer != null) timer.stop();
        timer = new Timer(16, event -> {
            hover += (target - hover) * 0.28f;
            if (Math.abs(target - hover) < 0.02f) {
                hover = target;
                ((Timer) event.getSource()).stop();
            }
            repaint();
        });
        timer.start();
    }

    @Override public void removeNotify() {
        if (timer != null) timer.stop();
        super.removeNotify();
    }

    @Override public Dimension getPreferredSize() {
        FontMetrics metrics = getFontMetrics(getFont());
        return new Dimension(Math.max(110, metrics.stringWidth(getText()) + 34), 44);
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        boolean pressed = isEnabled() && getModel().isPressed();
        Color background;
        Color foreground;
        Color outline;
        if (!isEnabled()) {
            background = new Color(239, 240, 236);
            foreground = new Color(151, 157, 153);
            outline = new Color(226, 229, 224);
        } else if (style == Style.TAB && isSelected()) {
            background = ChatTheme.TEAL_PALE;
            foreground = ChatTheme.TEAL_DARK;
            outline = ChatTheme.TEAL;
        } else if (style == Style.PRIMARY) {
            background = pressed ? new Color(19, 101, 99)
                    : ChatTheme.mix(ChatTheme.TEAL, ChatTheme.TEAL_DARK, hover);
            foreground = Color.WHITE;
            outline = background;
        } else if (style == Style.DANGER) {
            background = pressed ? new Color(251, 227, 222)
                    : ChatTheme.mix(Color.WHITE, new Color(255, 240, 235), hover);
            foreground = new Color(165, 55, 43);
            outline = ChatTheme.mix(new Color(222, 174, 164), new Color(205, 120, 105), hover);
        } else {
            background = pressed ? new Color(219, 240, 235)
                    : ChatTheme.mix(Color.WHITE, new Color(236, 249, 244), hover);
            foreground = ChatTheme.INK;
            outline = ChatTheme.mix(ChatTheme.BORDER, ChatTheme.TEAL, hover * 0.6f);
        }

        int w = getWidth();
        int h = getHeight();
        // press = slight shrink
        double scale = pressed ? 0.97 : 1.0;
        g.translate(w / 2.0, h / 2.0);
        g.scale(scale, scale);
        g.translate(-w / 2.0, -h / 2.0);

        RoundRectangle2D shape = new RoundRectangle2D.Double(1, 1, w - 2, h - 4, 14, 14);
        if (style == Style.PRIMARY && isEnabled()) {
            g.setColor(new Color(24, 115, 111, Math.round(38 + 30 * hover)));
            g.fill(new RoundRectangle2D.Double(1, 3, w - 2, h - 4, 14, 14));
            g.setPaint(new GradientPaint(0, 0, ChatTheme.mix(background, Color.WHITE, 0.12f),
                    0, h, ChatTheme.mix(background, Color.BLACK, 0.06f)));
        } else {
            g.setColor(background);
        }
        g.fill(shape);
        g.setColor(outline);
        g.setStroke(new BasicStroke(1.2f));
        g.draw(shape);
        if (hasFocus()) {
            g.setColor(ChatTheme.TEAL_DARK);
            g.setStroke(new BasicStroke(2f));
            g.draw(new RoundRectangle2D.Double(3, 3, w - 6, h - 8, 12, 12));
        }
        g.setFont(getFont());
        g.setColor(foreground);
        FontMetrics metrics = g.getFontMetrics();
        g.drawString(getText(), (w - metrics.stringWidth(getText())) / 2,
                (h - 3 - metrics.getHeight()) / 2 + metrics.getAscent());
        g.dispose();
    }
}