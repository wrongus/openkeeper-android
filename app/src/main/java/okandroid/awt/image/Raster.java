package okandroid.awt.image;

public class Raster {

    final SampleModel model;
    final DataBufferByte buffer;

    Raster(SampleModel model) {
        this.model = model;
        this.buffer = new DataBufferByte(new byte[model.stride * model.height]);
    }

    public static WritableRaster createWritableRaster(SampleModel model, Object location) {
        return new WritableRaster(model);
    }

    public DataBuffer getDataBuffer() {
        return buffer;
    }

    int get(int x, int y) {
        int bit = x * model.bits;
        int value = buffer.getData()[y * model.stride + (bit >> 3)] & 0xFF;
        return value >> 8 - model.bits - (bit & 7) & (1 << model.bits) - 1;
    }

    void set(int x, int y, int value) {
        int bit = x * model.bits;
        int i = y * model.stride + (bit >> 3);
        int shift = 8 - model.bits - (bit & 7);
        int mask = (1 << model.bits) - 1 << shift;
        buffer.getData()[i] = (byte) (buffer.getData()[i] & ~mask | value << shift & mask);
    }
}
