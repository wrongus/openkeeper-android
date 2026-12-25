package okandroid.awt.image;

/** Describes rows of 1, 2, 4 or 8 bit samples, the first pixel in the high bits. */
public class SampleModel {

    final int width;
    final int height;
    final int bits;
    final int stride;

    SampleModel(int width, int height, int bits, int stride) {
        this.width = width;
        this.height = height;
        this.bits = bits;
        this.stride = stride;
    }
}
