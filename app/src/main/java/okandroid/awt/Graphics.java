package okandroid.awt;

import okandroid.awt.image.BufferedImage;

/** Software drawing on a {@link BufferedImage}, limited to the calls the asset converter makes. */
public class Graphics {

    final BufferedImage target;
    private Color color = Color.WHITE;
    private AlphaComposite composite;

    public Graphics(BufferedImage target) {
        this.target = target;
    }

    public Color getColor() {
        return color;
    }

    public void setColor(Color color) {
        this.color = color;
    }

    public void setComposite(AlphaComposite composite) {
        this.composite = composite;
    }

    public void setRenderingHint(Object key, Object value) {
        // Scaling is always filtered
    }

    public void dispose() {
    }

    public void fillRect(int x, int y, int width, int height) {
        int x1 = Math.min(target.getWidth(), x + width);
        int y1 = Math.min(target.getHeight(), y + height);
        for (int yy = Math.max(0, y); yy < y1; yy++) {
            for (int xx = Math.max(0, x); xx < x1; xx++) {
                blend(xx, yy, color.getRGB());
            }
        }
    }

    public boolean drawImage(BufferedImage img, int x, int y, Object observer) {
        int w = img.getWidth();
        int h = img.getHeight();
        for (int yy = 0; yy < h; yy++) {
            for (int xx = 0; xx < w; xx++) {
                int tx = x + xx;
                int ty = y + yy;
                if (tx >= 0 && ty >= 0 && tx < target.getWidth() && ty < target.getHeight()) {
                    blend(tx, ty, img.getRGB(xx, yy));
                }
            }
        }
        return true;
    }

    public void drawImage(BufferedImage img, Object op, int x, int y) {
        drawImage(img, x, y, null);
    }

    /** Scales the source rectangle over the destination rectangle, averaging the pixels each one covers. */
    public boolean drawImage(BufferedImage img, int dx1, int dy1, int dx2, int dy2,
            int sx1, int sy1, int sx2, int sy2, Object observer) {
        double fx = (double) (sx2 - sx1) / (dx2 - dx1);
        double fy = (double) (sy2 - sy1) / (dy2 - dy1);
        for (int y = Math.max(0, dy1); y < Math.min(dy2, target.getHeight()); y++) {
            double top = sy1 + (y - dy1) * fy;
            for (int x = Math.max(0, dx1); x < Math.min(dx2, target.getWidth()); x++) {
                double left = sx1 + (x - dx1) * fx;
                blend(x, y, average(img, left, top, left + fx, top + fy));
            }
        }
        return true;
    }

    private static int average(BufferedImage img, double x0, double y0, double x1, double y1) {
        double a = 0;
        double r = 0;
        double g = 0;
        double b = 0;
        double total = 0;
        for (int y = (int) y0; y < y1 && y < img.getHeight(); y++) {
            double wy = Math.min(y + 1, y1) - Math.max(y, y0);
            for (int x = (int) x0; x < x1 && x < img.getWidth(); x++) {
                double w = wy * (Math.min(x + 1, x1) - Math.max(x, x0));
                if (w <= 0) {
                    continue;
                }
                int p = img.getRGB(x, y);
                double wa = w * (p >>> 24);
                a += wa;
                r += wa * (p >> 16 & 0xFF);
                g += wa * (p >> 8 & 0xFF);
                b += wa * (p & 0xFF);
                total += w;
            }
        }
        if (a == 0) {
            return 0;
        }
        return (int) Math.round(a / total) << 24 | (int) Math.round(r / a) << 16
                | (int) Math.round(g / a) << 8 | (int) Math.round(b / a);
    }

    private void blend(int x, int y, int src) {
        if (composite != null) {
            // SRC: replaces the pixel, its alpha scaled by the constant
            int alpha = Math.round((src >>> 24) * composite.alpha);
            target.setRGB(x, y, alpha << 24 | src & 0xFFFFFF);
            return;
        }
        int sa = src >>> 24;
        if (sa == 255) {
            target.setRGB(x, y, src);
            return;
        }
        if (sa == 0) {
            return;
        }
        int dst = target.getRGB(x, y);
        int da = dst >>> 24;
        int oa = sa * 255 + da * (255 - sa);
        int out = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int s = src >> shift & 0xFF;
            int d = dst >> shift & 0xFF;
            out |= ((s * sa * 255 + d * da * (255 - sa) + oa / 2) / oa) << shift;
        }
        target.setRGB(x, y, (oa + 127) / 255 << 24 | out);
    }
}
