package toniarts.openkeeper.game.sound;

/** Android picks the speaker or headphones by itself, so there is nothing to choose here. */
public final class AudioOutput {

    private static Result status = new Result(true, "Using the phone's audio output.");

    private AudioOutput() {
    }

    public record Result(boolean applied, String message) {
    }

    public static Result getStatus() {
        return status;
    }

    /** A PC loses its device with the headphones, and the game starts its sound anew then */
    public static boolean isDeviceReopened() {
        return false;
    }

    public static Result apply(AudioOutputMode mode) {
        status = new Result(mode == AudioOutputMode.AUTO, "Android chooses the audio output.");
        return status;
    }
}
