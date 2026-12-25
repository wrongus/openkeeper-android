package okandroid.imageio.stream;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteOrder;

/** Reads single bits, most significant first, like the javax.imageio original. */
public final class MemoryCacheImageInputStream implements AutoCloseable {

    private final InputStream in;
    private int current;
    private int left;

    public MemoryCacheImageInputStream(InputStream in) {
        this.in = in;
    }

    /** The byte order has no effect on readBits, in the original either. */
    public void setByteOrder(ByteOrder order) {
    }

    public long readBits(int count) throws IOException {
        long value = 0;
        for (int i = 0; i < count; i++) {
            if (left == 0) {
                current = in.read();
                if (current < 0) {
                    throw new EOFException();
                }
                left = 8;
            }
            left--;
            value = value << 1 | current >> left & 1;
        }
        return value;
    }

    @Override
    public void close() throws IOException {
        in.close();
    }
}
