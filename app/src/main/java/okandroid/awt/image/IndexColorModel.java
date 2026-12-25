package okandroid.awt.image;

public class IndexColorModel extends ColorModel {

    private final int[] palette;

    public IndexColorModel(int bits, int size, byte[] r, byte[] g, byte[] b) {
        this(bits, size, r, g, b, -1);
    }

    public IndexColorModel(int bits, int size, byte[] r, byte[] g, byte[] b, int transparent) {
        super(bits, transparent >= 0);
        palette = new int[1 << bits];
        for (int i = 0; i < size; i++) {
            palette[i] = (i == transparent ? 0 : 0xFF000000)
                    | (r[i] & 0xFF) << 16 | (g[i] & 0xFF) << 8 | b[i] & 0xFF;
        }
    }

    public int getRGB(int index) {
        return palette[index];
    }

    int nearest(int argb) {
        int best = 0;
        int bestDistance = Integer.MAX_VALUE;
        for (int i = 0; i < palette.length; i++) {
            int p = palette[i];
            if ((argb >>> 24) < 128 != (p >>> 24) < 128) {
                continue;
            }
            if ((argb >>> 24) < 128) {
                return i;
            }
            int dr = (argb >> 16 & 0xFF) - (p >> 16 & 0xFF);
            int dg = (argb >> 8 & 0xFF) - (p >> 8 & 0xFF);
            int db = (argb & 0xFF) - (p & 0xFF);
            int distance = dr * dr + dg * dg + db * db;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best;
    }
}
