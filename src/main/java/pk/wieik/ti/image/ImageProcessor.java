package pk.wieik.ti.image;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * Przygotowuje wgrane obrazki do zapisu w bazie. Obrazek jest zawsze dekodowany i kodowany
 * od nowa (JPEG albo PNG), więc w bazie nie zostają metadane (np. położenie GPS ze zdjęć)
 * ani nic, co ktoś mógł dokleić do pliku.
 */
public final class ImageProcessor {
    public static final int MAX_BYTES = 5 * 1024 * 1024;
    /** Limit sprawdzany przed dekodowaniem, żeby mały plik nie zajął gigabajtów pamięci. */
    public static final long MAX_PIXELS = 50_000_000L;
    public static final int COVER_MAX_SIDE = 1600;
    public static final int AVATAR_SIDE = 256;
    private static final float JPEG_QUALITY = 0.85f;

    static {
        ImageIO.setUseCache(false); // bez plików tymczasowych na dysku
    }

    public record Processed(byte[] dane, String typ, int szerokosc, int wysokosc) {}

    private enum Format { JPEG, PNG, GIF }

    private record Source(BufferedImage image, boolean mayHaveAlpha) {}

    private ImageProcessor() {}

    /** Okładka wpisu: zachowuje proporcje, dłuższy bok najwyżej 1600 px. */
    public static Processed cover(byte[] input) {
        Source source = decode(input);
        BufferedImage image = source.image();
        double scale = Math.min(1.0, Math.min(
                (double) COVER_MAX_SIDE / image.getWidth(), (double) COVER_MAX_SIDE / image.getHeight()));
        int width = Math.max(1, (int) Math.round(image.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(image.getHeight() * scale));
        return encode(resize(image, width, height, source.mayHaveAlpha()));
    }

    /** Awatar: środkowy kwadrat obrazka, najwyżej 256 × 256 px. */
    public static Processed avatar(byte[] input) {
        Source source = decode(input);
        BufferedImage image = source.image();
        int side = Math.min(image.getWidth(), image.getHeight());
        BufferedImage square = image.getSubimage(
                (image.getWidth() - side) / 2, (image.getHeight() - side) / 2, side, side);
        int target = Math.min(AVATAR_SIDE, side);
        return encode(resize(square, target, target, source.mayHaveAlpha()));
    }

    // ---------- odczyt ----------

    private static IllegalArgumentException unreadable() {
        return new IllegalArgumentException("Nie udało się odczytać obrazka. Wyślij plik JPG, PNG albo GIF");
    }

    /** Format rozpoznany po pierwszych bajtach pliku, nie po nazwie ani nagłówku Content-Type. */
    private static Format detect(byte[] d) {
        if (d.length >= 3 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8 && (d[2] & 0xFF) == 0xFF) {
            return Format.JPEG;
        }
        if (d.length >= 8 && (d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G'
                && d[4] == 0x0D && d[5] == 0x0A && d[6] == 0x1A && d[7] == 0x0A) {
            return Format.PNG;
        }
        if (d.length >= 6 && d[0] == 'G' && d[1] == 'I' && d[2] == 'F' && d[3] == '8'
                && (d[4] == '7' || d[4] == '9') && d[5] == 'a') {
            return Format.GIF;
        }
        throw new IllegalArgumentException("Obsługiwane formaty obrazków: JPG, PNG i GIF");
    }

    private static Source decode(byte[] input) {
        if (input == null || input.length == 0) {
            throw new IllegalArgumentException("Nie wysłano obrazka");
        }
        if (input.length > MAX_BYTES) {
            throw new IllegalArgumentException("Obrazek może mieć najwyżej 5 MB");
        }
        Format format = detect(input);
        BufferedImage image;
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(input))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw unreadable();
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                long width = reader.getWidth(0);
                long height = reader.getHeight(0);
                if (width <= 0 || height <= 0) throw unreadable();
                if (width * height > MAX_PIXELS) {
                    throw new IllegalArgumentException("Obrazek ma za duże wymiary (najwyżej 50 megapikseli)");
                }
                image = reader.read(0); // GIF: tylko pierwsza klatka
            } finally {
                reader.dispose();
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            // uszkodzony plik albo nieobsługiwany wariant (np. JPEG w przestrzeni CMYK)
            throw unreadable();
        }
        if (image == null) throw unreadable();
        if (format == Format.JPEG) image = orient(image, jpegOrientation(input));
        return new Source(image, format != Format.JPEG && image.getColorModel().hasAlpha());
    }

    // ---------- orientacja zdjęć z aparatu (EXIF) ----------

    /**
     * Wartość znacznika Orientation (1–8) z segmentu EXIF pliku JPEG; 1, gdy go nie ma.
     * Telefony często zapisują zdjęcie "na boku" i tylko oznaczają, jak je obrócić.
     */
    static int jpegOrientation(byte[] d) {
        int i = 2; // za znacznikiem SOI (FF D8)
        while (i + 4 <= d.length) {
            if ((d[i] & 0xFF) != 0xFF) return 1;
            int marker = d[i + 1] & 0xFF;
            if (marker == 0xFF) { i++; continue; }                       // wypełnienie
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD8)) { i += 2; continue; }
            if (marker == 0xDA || marker == 0xD9) return 1;            // dalej są już dane obrazu
            int length = ((d[i + 2] & 0xFF) << 8) | (d[i + 3] & 0xFF);
            if (length < 2) return 1;
            int start = i + 4;
            int end = i + 2 + length;
            if (end > d.length) return 1;
            if (marker == 0xE1 && length >= 16 && d[start] == 'E' && d[start + 1] == 'x'
                    && d[start + 2] == 'i' && d[start + 3] == 'f' && d[start + 4] == 0 && d[start + 5] == 0) {
                return tiffOrientation(d, start + 6, end);
            }
            i = end;
        }
        return 1;
    }

    private static int tiffOrientation(byte[] d, int tiff, int end) {
        if (tiff + 8 > end) return 1;
        boolean little;
        if (d[tiff] == 'I' && d[tiff + 1] == 'I') little = true;
        else if (d[tiff] == 'M' && d[tiff + 1] == 'M') little = false;
        else return 1;
        long offset = u32(d, tiff + 4, little);
        if (offset < 8 || tiff + offset + 2 > end) return 1;
        int ifd = (int) (tiff + offset);
        int count = u16(d, ifd, little);
        for (int k = 0; k < count; k++) {
            int entry = ifd + 2 + k * 12;
            if (entry + 12 > end) return 1;
            if (u16(d, entry, little) == 0x0112) {
                int value = u16(d, entry + 8, little);
                return value >= 1 && value <= 8 ? value : 1;
            }
        }
        return 1;
    }

    private static int u16(byte[] d, int i, boolean little) {
        int a = d[i] & 0xFF, b = d[i + 1] & 0xFF;
        return little ? a | (b << 8) : (a << 8) | b;
    }

    private static long u32(byte[] d, int i, boolean little) {
        long a = d[i] & 0xFF, b = d[i + 1] & 0xFF, c = d[i + 2] & 0xFF, e = d[i + 3] & 0xFF;
        return little ? a | (b << 8) | (c << 16) | (e << 24) : (a << 24) | (b << 16) | (c << 8) | e;
    }

    /** Obraca lub odbija obrazek tak, jak każe znacznik Orientation. */
    static BufferedImage orient(BufferedImage image, int orientation) {
        if (orientation <= 1 || orientation > 8) return image;
        int w = image.getWidth();
        int h = image.getHeight();
        // AffineTransform(m00, m10, m01, m11, m02, m12): x' = m00·x + m01·y + m02, y' = m10·x + m11·y + m12
        AffineTransform t = switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);   // odbicie w poziomie
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);  // obrót o 180°
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);   // odbicie w pionie
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);    // transpozycja
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);   // obrót o 90° w prawo
            case 7 -> new AffineTransform(0, -1, -1, 0, h, w);  // transpozycja odwrotna
            default -> new AffineTransform(0, -1, 1, 0, 0, w);  // 8: obrót o 90° w lewo
        };
        boolean swap = orientation >= 5;
        BufferedImage out = new BufferedImage(swap ? h : w, swap ? w : h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.drawImage(image, t, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    // ---------- skalowanie i zapis ----------

    /** Zmniejsza w kilku krokach (o połowę), bo jednorazowe duże zmniejszenie daje poszarpane krawędzie. */
    private static BufferedImage resize(BufferedImage source, int width, int height, boolean alpha) {
        int type = alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage current = draw(source, source.getWidth(), source.getHeight(), type, !alpha);
        int w = current.getWidth();
        int h = current.getHeight();
        while (w / 2 >= width && h / 2 >= height) {
            w /= 2;
            h /= 2;
            current = draw(current, w, h, type, false);
        }
        if (w != width || h != height) current = draw(current, width, height, type, false);
        return current;
    }

    private static BufferedImage draw(BufferedImage source, int width, int height, int type, boolean whiteBackground) {
        BufferedImage out = new BufferedImage(width, height, type);
        Graphics2D g = out.createGraphics();
        try {
            if (whiteBackground) { // przezroczystość w JPEG nie istnieje, więc tło jest białe
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, width, height);
            }
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.drawImage(source, 0, 0, width, height, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static boolean hasTransparency(BufferedImage image) {
        if (!image.getColorModel().hasAlpha()) return false;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) >>> 24) != 0xFF) return true;
            }
        }
        return false;
    }

    /** PNG tylko wtedy, gdy obrazek naprawdę ma przezroczyste miejsca; zdjęcia zawsze jako JPEG. */
    private static Processed encode(BufferedImage image) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (hasTransparency(image)) {
                if (!ImageIO.write(image, "png", out)) throw new IOException("Brak kodera PNG");
                return new Processed(out.toByteArray(), "image/png", image.getWidth(), image.getHeight());
            }
            BufferedImage rgb = image.getType() == BufferedImage.TYPE_INT_RGB
                    ? image : draw(image, image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB, true);
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
                writer.setOutput(ios);
                ImageWriteParam param = writer.getDefaultWriteParam();
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
                writer.write(null, new IIOImage(rgb, null, null), param);
            } finally {
                writer.dispose();
            }
            return new Processed(out.toByteArray(), "image/jpeg", rgb.getWidth(), rgb.getHeight());
        } catch (IOException ex) {
            throw new IllegalStateException("Nie udało się zapisać obrazka", ex);
        }
    }
}