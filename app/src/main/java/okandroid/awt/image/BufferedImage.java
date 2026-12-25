package okandroid.awt.image;

import okandroid.awt.Graphics2D;

/** An image in memory: either plain ARGB pixels or palette indices in a raster. */
public class BufferedImage {

    public static final int TYPE_CUSTOM = 0;
    public static final int TYPE_INT_RGB = 1;
    public static final int TYPE_INT_ARGB = 2;
    public static final int TYPE_BYTE_BINARY = 12;

    private final int width;
    private final int height;
    private final int type;
    private final ColorModel colorModel;
    private final int[] pixels;
    private final Raster raster;

    public BufferedImage(int width, int height, int type) {
        if (type != TYPE_INT_RGB && type != TYPE_INT_ARGB) {
            throw new UnsupportedOperationException("Image type " + type);
        }
        this.width = width;
        this.height = height;
        this.type = type;
        boolean alpha = type == TYPE_INT_ARGB;
        colorModel = new ColorModel(alpha ? 32 : 24, alpha);
        pixels = new int[width * height];
        raster = null;
    }

    public BufferedImage(int width, int height, int type, IndexColorModel colorModel) {
        this(colorModel, Raster.createWritableRaster(
                new SampleModel(width, height, colorModel.getPixelSize(), (width * colorModel.getPixelSize() + 7) / 8), null),
                false, null);
    }

    public BufferedImage(ColorModel colorModel, WritableRaster raster, boolean premultiplied, Object properties) {
        this.width = raster.model.width;
        this.height = raster.model.height;
        this.type = TYPE_CUSTOM;
        this.colorModel = colorModel;
        this.raster = raster;
        this.pixels = null;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getType() {
        return type;
    }

    public ColorModel getColorModel() {
        return colorModel;
    }

    public int getRGB(int x, int y) {
        check(x, y);
        if (pixels != null) {
            int p = pixels[y * width + x];
            return colorModel.hasAlpha() ? p : p | 0xFF000000;
        }
        return ((IndexColorModel) colorModel).getRGB(raster.get(x, y));
    }

    public void setRGB(int x, int y, int argb) {
        check(x, y);
        if (pixels != null) {
            pixels[y * width + x] = argb;
        } else {
            raster.set(x, y, ((IndexColorModel) colorModel).nearest(argb));
        }
    }

    private void check(int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            throw new ArrayIndexOutOfBoundsException("Pixel " + x + "," + y + " is outside " + width + "x" + height);
        }
    }

    public Graphics2D createGraphics() {
        return new Graphics2D(this);
    }

    public Graphics2D getGraphics() {
        return createGraphics();
    }
}
