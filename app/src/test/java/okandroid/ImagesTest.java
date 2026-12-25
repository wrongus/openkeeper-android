package okandroid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Random;
import okandroid.awt.AlphaComposite;
import okandroid.awt.Graphics2D;
import okandroid.awt.image.BufferedImage;
import okandroid.awt.image.IndexColorModel;
import okandroid.imageio.ImageIO;
import org.junit.Test;

public class ImagesTest {

    private static BufferedImage noise(int w, int h, int type) {
        Random random = new Random(3);
        BufferedImage image = new BufferedImage(w, h, type);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                image.setRGB(x, y, random.nextInt());
            }
        }
        return image;
    }

    private static BufferedImage roundTrip(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, "png", out));
        return ImageIO.read(new ByteArrayInputStream(out.toByteArray()));
    }

    private static void assertSame(BufferedImage a, BufferedImage b) {
        assertEquals(a.getWidth(), b.getWidth());
        assertEquals(a.getHeight(), b.getHeight());
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                assertEquals(Integer.toHexString(a.getRGB(x, y)), Integer.toHexString(b.getRGB(x, y)));
            }
        }
    }

    @Test
    public void pngKeepsEveryPixelEvenUnderFullTransparency() throws IOException {
        BufferedImage image = noise(37, 21, BufferedImage.TYPE_INT_ARGB);
        assertSame(image, roundTrip(image));
    }

    @Test
    public void pngWithoutAlphaStaysThatWay() throws IOException {
        BufferedImage back = roundTrip(noise(64, 16, BufferedImage.TYPE_INT_RGB));
        assertFalse(back.getColorModel().hasAlpha());
        assertEquals(24, back.getColorModel().getPixelSize());
        assertSame(noise(64, 16, BufferedImage.TYPE_INT_RGB), back);
    }

    @Test
    public void fontGlyphsLandOnTheSheet() {
        byte[] levels = new byte[16];
        for (int i = 0; i < 16; i++) {
            levels[i] = (byte) ((i + 1) * 16 - 1);
        }
        IndexColorModel palette = new IndexColorModel(4, 16, levels, levels, levels, 0);
        BufferedImage glyph = new BufferedImage(3, 2, BufferedImage.TYPE_BYTE_BINARY, palette);
        glyph.setRGB(1, 0, 0xFFFFFFFF);
        glyph.setRGB(2, 1, 0xFF7F7F7F);
        BufferedImage sheet = new BufferedImage(8, 8, BufferedImage.TYPE_BYTE_BINARY, palette);
        sheet.createGraphics().drawImage(glyph, 4, 3, null);
        assertEquals(0xFFFFFFFF, sheet.getRGB(5, 3));
        assertEquals(0xFF7F7F7F, sheet.getRGB(6, 4));
        assertEquals(0, sheet.getRGB(4, 3) >>> 24);
    }

    @Test
    public void waterFramesGetTheirOpacity() {
        BufferedImage frame = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        frame.setRGB(0, 0, 0x102030);
        BufferedImage strip = new BufferedImage(4, 2, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = strip.createGraphics();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC, 0.75f));
        g.drawImage(frame, null, 2, 0);
        assertEquals(0xBF102030, strip.getRGB(2, 0));
        assertEquals(0, strip.getRGB(0, 0));
    }

    @Test
    public void shrinkingAverages() {
        BufferedImage big = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 16; i++) {
            big.setRGB(i % 4, i / 4, i % 2 == 0 ? 0xFFFFFF : 0);
        }
        BufferedImage small = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        small.createGraphics().drawImage(big, 0, 0, 2, 2, 0, 0, 4, 4, null);
        assertEquals(0xFF808080, small.getRGB(1, 1));
    }
}
