package okandroid.awt;

/** The part of java.awt.Color the game uses. */
public class Color {

    public static final Color WHITE = new Color(255, 255, 255);
    public static final Color BLACK = new Color(0, 0, 0);
    public static final Color GRAY = new Color(128, 128, 128);
    public static final Color DARK_GRAY = new Color(64, 64, 64);
    public static final Color LIGHT_GRAY = new Color(192, 192, 192);
    public static final Color RED = new Color(255, 0, 0);
    public static final Color GREEN = new Color(0, 255, 0);
    public static final Color BLUE = new Color(0, 0, 255);
    public static final Color YELLOW = new Color(255, 255, 0);
    public static final Color MAGENTA = new Color(255, 0, 255);
    public static final Color CYAN = new Color(0, 255, 255);
    public static final Color ORANGE = new Color(255, 200, 0);
    public static final Color PINK = new Color(255, 175, 175);

    private final int argb;

    public Color(int r, int g, int b) {
        this(r, g, b, 255);
    }

    public Color(int r, int g, int b, int a) {
        if (((r | g | b | a) & ~0xFF) != 0) {
            throw new IllegalArgumentException("Color parameter outside of expected range");
        }
        argb = a << 24 | r << 16 | g << 8 | b;
    }

    public Color(int rgb) {
        argb = 0xFF000000 | rgb;
    }

    public Color(int argb, boolean hasAlpha) {
        this.argb = hasAlpha ? argb : 0xFF000000 | argb;
    }

    public Color(float r, float g, float b) {
        this(r, g, b, 1f);
    }

    public Color(float r, float g, float b, float a) {
        this((int) (r * 255 + 0.5), (int) (g * 255 + 0.5), (int) (b * 255 + 0.5), (int) (a * 255 + 0.5));
    }

    public static Color getHSBColor(float hue, float saturation, float brightness) {
        float h = (hue - (float) Math.floor(hue)) * 6;
        float f = h - (float) Math.floor(h);
        float p = brightness * (1 - saturation);
        float q = brightness * (1 - saturation * f);
        float t = brightness * (1 - saturation * (1 - f));
        return switch ((int) h) {
            case 0 -> new Color(brightness, t, p);
            case 1 -> new Color(q, brightness, p);
            case 2 -> new Color(p, brightness, t);
            case 3 -> new Color(p, q, brightness);
            case 4 -> new Color(t, p, brightness);
            default -> new Color(brightness, p, q);
        };
    }

    public int getRed() {
        return argb >> 16 & 0xFF;
    }

    public int getGreen() {
        return argb >> 8 & 0xFF;
    }

    public int getBlue() {
        return argb & 0xFF;
    }

    public int getAlpha() {
        return argb >>> 24;
    }

    public int getRGB() {
        return argb;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Color c && c.argb == argb;
    }

    @Override
    public int hashCode() {
        return argb;
    }
}
