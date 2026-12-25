package okandroid.sound;

public final class AudioSystem {

    private AudioSystem() {
    }

    public static boolean isLineSupported(DataLine.Info info) {
        return info.format.bits == 16 && (info.format.channels == 1 || info.format.channels == 2);
    }

    public static Object getLine(DataLine.Info info) throws LineUnavailableException {
        return new SourceDataLine();
    }
}
