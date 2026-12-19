package com.javachat.shared.model;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;

/** Wire format for uploaded profile and group thumbnails. */
public final class AvatarImage {
    public static final String PREFIX = "data:image/jpeg;base64,";
    public static final int SIZE = 160;

    private AvatarImage() {}

    public static BufferedImage decode(String value) {
        if (value == null || value.length() > 65536 || !value.startsWith(PREFIX)) return null;
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(
                Base64.getDecoder().decode(value.substring(PREFIX.length()))))) {
            var reader = ImageIO.getImageReadersByFormatName("jpeg").next();
            try {
                reader.setInput(input);
                if (reader.getWidth(0) != SIZE || reader.getHeight(0) != SIZE) return null;
                var result = reader.read(0);
                return result;
            } finally { reader.dispose(); }
        } catch (IOException | RuntimeException e) { return null; }
    }
}
