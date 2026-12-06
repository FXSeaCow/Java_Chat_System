package com.javachat.user.ui.chat;

import java.awt.Color;

/** Shared colors for the teal and milk-cream desktop theme. */
public final class ChatTheme {
    public static final Color INK = new Color(25, 65, 70);
    public static final Color MUTED = new Color(111, 139, 138);
    public static final Color TEAL = new Color(43, 174, 160);
    public static final Color TEAL_DARK = new Color(24, 115, 111);
    public static final Color TEAL_PALE = new Color(225, 247, 240);
    public static final Color CREAM = new Color(248, 244, 234);
    public static final Color MILK = new Color(255, 253, 248);
    public static final Color BORDER = new Color(229, 224, 211);
    public static final Color NAVY = new Color(22, 65, 70);

    private ChatTheme() { }

    /** Linear blend of two colors: t = 0 gives a, t = 1 gives b. */
    public static Color mix(Color a, Color b, float t) {
        float k = Math.max(0f, Math.min(1f, t));
        return new Color(
                Math.round(a.getRed() + (b.getRed() - a.getRed()) * k),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * k),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * k));
    }

    /** Same color with a different alpha (0-255). */
    public static Color alpha(Color color, int alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(),
                Math.max(0, Math.min(255, alpha)));
    }
}