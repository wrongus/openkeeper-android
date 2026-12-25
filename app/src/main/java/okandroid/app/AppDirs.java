package okandroid.app;

import java.io.File;

/** Where the app keeps its files. Set before any game class loads, many of them look at once. */
public final class AppDirs {

    private static String home;
    private static int memoryGb = 4;

    private AppDirs() {
    }

    public static void init(File filesDir, int gb) {
        home = filesDir.getAbsolutePath();
        memoryGb = gb;
    }

    public static String home() {
        if (home == null) {
            throw new IllegalStateException("AppDirs is not set up yet");
        }
        return home;
    }

    public static int memoryGb() {
        return memoryGb;
    }

    static File gameFiles() {
        return new File(home(), "dk2");
    }
}
