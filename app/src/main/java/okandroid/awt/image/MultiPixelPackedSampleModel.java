package okandroid.awt.image;

public final class MultiPixelPackedSampleModel extends SampleModel {

    public MultiPixelPackedSampleModel(int dataType, int width, int height, int bits) {
        super(width, height, bits, (width * bits + 7) / 8);
    }
}
