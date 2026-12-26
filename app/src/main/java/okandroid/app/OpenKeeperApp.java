package okandroid.app;

import android.app.ActivityManager;
import android.app.Application;
import com.jme3.util.BufferAllocatorFactory;
import java.io.File;
import java.io.IOException;
import java.util.logging.Handler;
import java.util.logging.Level;
import okandroid.log.Logger;
import okandroid.log.Logs;

public final class OpenKeeperApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        getSystemService(ActivityManager.class).getMemoryInfo(memory);
        AppDirs.init(getFilesDir(), (int) Math.round(memory.totalMem / 1024d / 1024d / 1024d));

        // The game runs in its own process, each writes its own log
        String process = getProcessName();
        String log = process.contains(":") ? process.substring(process.indexOf(':') + 1) : "setup";
        try {
            Logs.open(new File(getFilesDir(), log + ".log"));
        } catch (IOException e) {
            android.util.Log.w("OpenKeeper", "No log file", e);
        }
        java.util.logging.Logger root = java.util.logging.Logger.getLogger("");
        for (Handler h : root.getHandlers()) {
            root.removeHandler(h);
        }
        root.addHandler(Logs.julHandler());
        root.setLevel(Level.WARNING);
        java.util.logging.Logger.getLogger("com.jme3").setLevel(Level.INFO);

        Logger.Level info = Logger.Level.INFO;
        Logs.write(info, "Phone", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + ", Android "
                + android.os.Build.VERSION.RELEASE + ", " + android.os.Build.SOC_MODEL + ", " + AppDirs.memoryGb() + " GB", null);

        Thread.UncaughtExceptionHandler system = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            Logs.write(Logger.Level.ERROR, "Crash", "In thread " + thread.getName(), e);
            if (system != null) {
                system.uncaughtException(thread, e);
            }
        });

        System.setProperty(BufferAllocatorFactory.PROPERTY_BUFFER_ALLOCATOR_IMPLEMENTATION,
                "com.jme3.util.AndroidNativeBufferAllocator");
    }
}
