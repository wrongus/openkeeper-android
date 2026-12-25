package okandroid.awt.image;

public class ColorModel {

    private final int pixelSize;
    private final boolean alpha;

    ColorModel(int pixelSize, boolean alpha) {
        this.pixelSize = pixelSize;
        this.alpha = alpha;
    }

    public boolean hasAlpha() {
        return alpha;
    }

    public int getPixelSize() {
        return pixelSize;
    }
}
