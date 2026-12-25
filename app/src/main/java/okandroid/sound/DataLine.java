package okandroid.sound;

public interface DataLine {

    final class Info {

        final AudioFormat format;

        public Info(Class<?> lineClass, AudioFormat format) {
            this.format = format;
        }
    }
}
