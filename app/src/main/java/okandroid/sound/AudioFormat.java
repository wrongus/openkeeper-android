package okandroid.sound;

public final class AudioFormat {

    final int sampleRate;
    final int bits;
    final int channels;

    public AudioFormat(float sampleRate, int bits, int channels, boolean signed, boolean bigEndian) {
        this.sampleRate = Math.round(sampleRate);
        this.bits = bits;
        this.channels = channels;
    }

    public int getFrameSize() {
        return bits / 8 * channels;
    }
}
