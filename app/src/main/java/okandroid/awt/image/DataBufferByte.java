package okandroid.awt.image;

public final class DataBufferByte extends DataBuffer {

    private final byte[] data;

    DataBufferByte(byte[] data) {
        this.data = data;
    }

    public byte[] getData() {
        return data;
    }
}
