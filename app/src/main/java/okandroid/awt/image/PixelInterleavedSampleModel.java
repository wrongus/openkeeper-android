package okandroid.awt.image;

public final class PixelInterleavedSampleModel extends SampleModel {

    public PixelInterleavedSampleModel(int dataType, int width, int height, int pixelStride, int stride, int[] bandOffsets) {
        super(width, height, 8, stride);
        if (pixelStride != 1) {
            throw new UnsupportedOperationException("Pixel stride " + pixelStride);
        }
    }
}
