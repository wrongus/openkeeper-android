package okandroid.imageio;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import okandroid.awt.image.BufferedImage;

/**
 * Reads and writes PNG. Android's own Bitmap multiplies colours by their alpha,
 * which would damage the game's cut-out textures, so this does it directly.
 */
public final class ImageIO {

    private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private ImageIO() {
    }

    public static void setUseCache(boolean useCache) {
    }

    public static boolean write(BufferedImage image, String format, OutputStream out) throws IOException {
        if (!"png".equalsIgnoreCase(format)) {
            return false;
        }
        int w = image.getWidth();
        int h = image.getHeight();
        boolean alpha = image.getColorModel().hasAlpha();
        int bpp = alpha ? 4 : 3;
        ByteArrayOutputStream packed = new ByteArrayOutputStream(w * h);
        Deflater deflater = new Deflater(4);
        try (DeflaterOutputStream deflate = new DeflaterOutputStream(packed, deflater, 8192)) {
            byte[] previous = new byte[w * bpp];
            byte[] row = new byte[w * bpp];
            byte[] line = new byte[1 + w * bpp];
            for (int y = 0; y < h; y++) {
                for (int x = 0, i = 0; x < w; x++) {
                    int p = image.getRGB(x, y);
                    row[i++] = (byte) (p >> 16);
                    row[i++] = (byte) (p >> 8);
                    row[i++] = (byte) p;
                    if (alpha) {
                        row[i++] = (byte) (p >>> 24);
                    }
                }
                line[0] = 2; // Up
                for (int i = 0; i < row.length; i++) {
                    line[i + 1] = (byte) (row[i] - previous[i]);
                }
                deflate.write(line);
                byte[] t = previous;
                previous = row;
                row = t;
            }
        } finally {
            deflater.end();
        }
        out.write(SIGNATURE);
        chunk(out, "IHDR", ByteBuffer.allocate(13).putInt(w).putInt(h).put((byte) 8).put((byte) (alpha ? 6 : 2)).array());
        chunk(out, "IDAT", packed.toByteArray());
        chunk(out, "IEND", new byte[0]);
        return true;
    }

    public static boolean write(BufferedImage image, String format, java.io.File file) throws IOException {
        try (OutputStream out = new java.io.BufferedOutputStream(new java.io.FileOutputStream(file))) {
            return write(image, format, out);
        }
    }

    public static BufferedImage read(java.io.File file) throws IOException {
        try (InputStream in = new java.io.BufferedInputStream(new java.io.FileInputStream(file))) {
            return read(in);
        }
    }

    private static void chunk(OutputStream out, String type, byte[] data) throws IOException {
        byte[] name = type.getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(name);
        crc.update(data);
        out.write(ByteBuffer.allocate(8).putInt(data.length).put(name).array());
        out.write(data);
        out.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }

    public static BufferedImage read(InputStream stream) throws IOException {
        DataInputStream in = new DataInputStream(stream);
        byte[] signature = new byte[8];
        in.readFully(signature);
        if (!java.util.Arrays.equals(signature, SIGNATURE)) {
            throw new IOException("Not a PNG image");
        }
        int w = 0;
        int h = 0;
        int depth = 0;
        int colorType = 0;
        byte[] palette = null;
        byte[] transparency = null;
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        while (true) {
            int length = in.readInt();
            byte[] name = new byte[4];
            in.readFully(name);
            byte[] data = new byte[length];
            in.readFully(data);
            in.readInt(); // CRC
            String type = new String(name, StandardCharsets.US_ASCII);
            if (type.equals("IHDR")) {
                ByteBuffer header = ByteBuffer.wrap(data);
                w = header.getInt();
                h = header.getInt();
                depth = header.get();
                colorType = header.get();
                if (data[12] != 0) {
                    throw new IOException("Interlaced PNG is not supported");
                }
            } else if (type.equals("PLTE")) {
                palette = data;
            } else if (type.equals("tRNS")) {
                transparency = data;
            } else if (type.equals("IDAT")) {
                packed.write(data);
            } else if (type.equals("IEND")) {
                break;
            }
        }
        int channels = switch (colorType) {
            case 0, 3 -> 1;
            case 2 -> 3;
            case 4 -> 2;
            case 6 -> 4;
            default -> throw new IOException("PNG colour type " + colorType);
        };
        boolean alpha = colorType == 4 || colorType == 6 || transparency != null && colorType == 3;
        BufferedImage image = new BufferedImage(w, h, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        int stride = (w * channels * depth + 7) / 8;
        int bpp = Math.max(1, channels * depth / 8);
        byte[] previous = new byte[stride];
        byte[] row = new byte[stride];
        try (InflaterInputStream inflate = new InflaterInputStream(new java.io.ByteArrayInputStream(packed.toByteArray()))) {
            for (int y = 0; y < h; y++) {
                int filter = inflate.read();
                if (inflate.readNBytes(row, 0, stride) != stride) {
                    throw new EOFException("PNG data ends early");
                }
                unfilter(filter, row, previous, bpp);
                for (int x = 0; x < w; x++) {
                    image.setRGB(x, y, pixel(row, x, depth, colorType, channels, palette, transparency));
                }
                byte[] t = previous;
                previous = row;
                row = t;
            }
        }
        return image;
    }

    private static int pixel(byte[] row, int x, int depth, int colorType, int channels, byte[] palette, byte[] transparency) {
        if (depth < 8) {
            int bit = x * depth;
            int value = (row[bit >> 3] & 0xFF) >> 8 - depth - (bit & 7) & (1 << depth) - 1;
            return colorType == 3 ? indexed(value, palette, transparency)
                    : 0xFF000000 | value * 255 / ((1 << depth) - 1) * 0x010101;
        }
        int step = depth / 8;
        int i = x * channels * step;
        int a = row[i] & 0xFF;
        return switch (colorType) {
            case 0 -> 0xFF000000 | a * 0x010101;
            case 3 -> indexed(a, palette, transparency);
            case 4 -> (row[i + step] & 0xFF) << 24 | a * 0x010101;
            case 2 -> 0xFF000000 | a << 16 | (row[i + step] & 0xFF) << 8 | row[i + 2 * step] & 0xFF;
            default -> (row[i + 3 * step] & 0xFF) << 24 | a << 16 | (row[i + step] & 0xFF) << 8 | row[i + 2 * step] & 0xFF;
        };
    }

    private static int indexed(int index, byte[] palette, byte[] transparency) {
        int alpha = transparency != null && index < transparency.length ? transparency[index] & 0xFF : 255;
        return alpha << 24 | (palette[index * 3] & 0xFF) << 16 | (palette[index * 3 + 1] & 0xFF) << 8 | palette[index * 3 + 2] & 0xFF;
    }

    private static void unfilter(int filter, byte[] row, byte[] up, int bpp) throws IOException {
        for (int i = 0; i < row.length; i++) {
            int left = i >= bpp ? row[i - bpp] & 0xFF : 0;
            int above = up[i] & 0xFF;
            int corner = i >= bpp ? up[i - bpp] & 0xFF : 0;
            int add = switch (filter) {
                case 0 -> 0;
                case 1 -> left;
                case 2 -> above;
                case 3 -> (left + above) / 2;
                case 4 -> {
                    int p = left + above - corner;
                    int pa = Math.abs(p - left);
                    int pb = Math.abs(p - above);
                    int pc = Math.abs(p - corner);
                    yield pa <= pb && pa <= pc ? left : pb <= pc ? above : corner;
                }
                default -> throw new IOException("PNG filter " + filter);
            };
            row[i] += (byte) add;
        }
    }
}
