package okandroid.sound;

import android.media.AudioAttributes;
import android.media.AudioTrack;

/** Plays the sound of the game's movies. The movie player keeps the picture in step with this line's position. */
public final class SourceDataLine implements DataLine {

    private AudioTrack track;
    private AudioFormat format;
    private int bufferBytes;
    private long framesWritten;
    private boolean closed;
    private long lastPosition;

    public void open(AudioFormat format, int bufferSize) throws LineUnavailableException {
        this.format = format;
        int mask = format.channels == 1 ? android.media.AudioFormat.CHANNEL_OUT_MONO : android.media.AudioFormat.CHANNEL_OUT_STEREO;
        int encoding = android.media.AudioFormat.ENCODING_PCM_16BIT;
        int min = AudioTrack.getMinBufferSize(format.sampleRate, mask, encoding);
        if (min <= 0) {
            throw new LineUnavailableException("No audio output for " + format.sampleRate + " Hz");
        }
        int frame = format.getFrameSize();
        int size = (Math.max(min, bufferSize) + frame - 1) / frame * frame; // Whole frames, or it is refused
        try {
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                    .setAudioFormat(new android.media.AudioFormat.Builder().setSampleRate(format.sampleRate)
                            .setChannelMask(mask).setEncoding(encoding).build())
                    .setBufferSizeInBytes(size)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
        } catch (UnsupportedOperationException | IllegalArgumentException e) {
            throw new LineUnavailableException(e.toString());
        }
        bufferBytes = track.getBufferSizeInFrames() * format.getFrameSize();
    }

    public void start() {
        track.play();
    }

    private long framesPlayed() {
        return track.getPlaybackHeadPosition() & 0xFFFFFFFFL;
    }

    public int available() {
        return (int) Math.max(0, bufferBytes - (framesWritten - framesPlayed()) * format.getFrameSize());
    }

    public int write(byte[] data, int offset, int length) {
        int whole = length - length % format.getFrameSize();
        if (whole == 0) {
            return 0;
        }
        int n = track.write(data, offset, whole, AudioTrack.WRITE_NON_BLOCKING);
        if (n < 0) {
            throw new IllegalStateException("Audio output failed with code " + n);
        }
        framesWritten += n / format.getFrameSize();
        return n;
    }

    /** Asked from the picture's thread, possibly just as the sound's thread closes the line. */
    public synchronized long getMicrosecondPosition() {
        if (!closed) {
            // The position goes back to zero when the track stops, the movie's clock must not
            lastPosition = Math.max(lastPosition, framesPlayed() * 1_000_000L / format.sampleRate);
        }
        return lastPosition;
    }

    /** Waits for the rest of the sound to play. */
    public void drain() {
        track.stop(); // In stream mode what has been written still plays
        long before = -1;
        try {
            while (framesPlayed() < framesWritten && framesPlayed() != before) {
                before = framesPlayed();
                Thread.sleep(100);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public void stop() {
        if (track.getPlayState() != AudioTrack.PLAYSTATE_STOPPED) {
            track.pause();
        }
    }

    public void flush() {
        track.flush();
    }

    public synchronized void close() {
        closed = true;
        track.release();
    }
}
