package com.javachat.user.ui.groups;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.javachat.shared.model.AvatarImage.PREFIX;
import static com.javachat.shared.model.AvatarImage.SIZE;

/** Small, square thumbnails embedded in the profile or group snapshot. */
public final class AvatarPhoto {
    private static final Map<String, BufferedImage> CACHE = new LinkedHashMap<>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> entry) {
            return size() > 64;
        }
    };

    private AvatarPhoto() {}

    public static String encode(File file) throws IOException {
        if (file.length() > 10 * 1024 * 1024) throw new IOException("Ảnh quá lớn.");
        BufferedImage source;
        try (var input = ImageIO.createImageInputStream(file)) {
            if (input == null) throw new IOException();
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException();
            var reader = readers.next();
            try {
                reader.setInput(input);
                int w = reader.getWidth(0), h = reader.getHeight(0);
                int side = Math.min(w, h);
                var params = reader.getDefaultReadParam();
                params.setSourceRegion(new Rectangle((w - side) / 2, (h - side) / 2, side, side));
                int step = Math.max(1, side / (SIZE * 2));
                params.setSourceSubsampling(step, step, 0, 0);
                source = reader.read(0, params);
            } finally { reader.dispose(); }
        }
        BufferedImage square = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = square.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(source, 0, 0, SIZE, SIZE, Color.WHITE, null);
        g.dispose();
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(square, "jpg", bytes);
        return PREFIX + Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    public static synchronized BufferedImage decode(String value) {
        if (value == null || !value.startsWith(PREFIX)) return null;
        return CACHE.computeIfAbsent(value, com.javachat.shared.model.AvatarImage::decode);
    }

    public static javax.swing.Icon icon(String value, int size) {
        BufferedImage photo = decode(value);
        if (photo == null) return null;
        return new javax.swing.Icon() {
            public int getIconWidth() { return size; }
            public int getIconHeight() { return size; }
            public void paintIcon(Component c, Graphics graphics, int x, int y) {
                Graphics2D g = GroupUi.aa(graphics);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.clip(new java.awt.geom.Ellipse2D.Double(x, y, size, size));
                g.drawImage(photo, x, y, size, size, null);
                g.dispose();
            }
        };
    }
}
