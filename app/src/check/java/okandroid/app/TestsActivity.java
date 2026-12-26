package okandroid.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import com.jme3.system.android.JmeAndroidSystem;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import okandroid.log.Logger;
import org.junit.platform.engine.DiscoverySelector;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.Launcher;
import org.junit.platform.launcher.LauncherDiscoveryRequest;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;

/** Runs OpenKeeper's own unit tests on Android, only in the "check" build. */
public final class TestsActivity extends Activity {

    private int passed;
    private int failed;
    private volatile String running = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        new File(getFilesDir(), "test-results.txt").delete();
        View view = new View(this);
        setContentView(view);
        JmeAndroidSystem.setView(view);
        Thread main = new Thread(null, () -> {
            try {
                run();
            } catch (Throwable e) {
                log(Logger.Level.ERROR, "FAILED to run the tests", e);
            }
            log(Logger.Level.INFO, "FINISHED tests, " + passed + " passed, " + failed + " failed", null);
        }, "Tests", 16L * 1024 * 1024);
        main.start();
        Thread watch = new Thread(() -> {
            String last = null;
            while (main.isAlive()) {
                try {
                    Thread.sleep(45_000);
                } catch (InterruptedException e) {
                    return;
                }
                if (running.equals(last) && main.isAlive()) {
                    Throwable where = new Throwable("The test thread is here");
                    where.setStackTrace(main.getStackTrace());
                    log(Logger.Level.WARNING, "STUCK in " + last, where);
                }
                last = running;
            }
        });
        watch.setDaemon(true);
        watch.start();
    }

    /** The results get their own file, because the game's own log lines would fill the normal one. */
    private synchronized void log(Logger.Level level, String message, Throwable e) {
        try (PrintWriter out = new PrintWriter(new FileWriter(new File(getFilesDir(), "test-results.txt"), true))) {
            out.println(level + " Tests: " + message);
            if (e != null) {
                e.printStackTrace(out);
            }
        } catch (IOException x) {
            android.util.Log.e("Tests", message, x);
        }
    }

    private void run() throws Exception {
        List<DiscoverySelector> classes = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                getClass().getResourceAsStream("/openkeeper-tests.txt"), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null;) {
                classes.add(DiscoverySelectors.selectClass(line));
            }
        }
        log(Logger.Level.INFO, classes.size() + " test classes", null);
        Launcher launcher = LauncherFactory.create();
        LauncherDiscoveryRequest request = LauncherDiscoveryRequestBuilder.request().selectors(classes).build();
        launcher.execute(request, new TestExecutionListener() {
            @Override
            public void executionStarted(TestIdentifier id) {
                running = id.getUniqueId();
                if (id.getParentId().isPresent() && !id.isTest()) {
                    log(Logger.Level.DEBUG, id.getDisplayName(), null);
                }
            }

            @Override
            public void executionFinished(TestIdentifier id, TestExecutionResult result) {
                if (result.getStatus() == TestExecutionResult.Status.FAILED) {
                    failed++;
                    String name = id.getUniqueId().replaceAll("^.*?class:", "").replaceAll("toniarts\\.openkeeper\\.", "");
                    log(Logger.Level.ERROR, "FAILED " + name, shorten(result.getThrowable().orElse(null)));
                } else if (id.isTest()) {
                    passed++;
                }
            }
        });
    }

    /** Only what the game and the test did, not how the test got called. */
    private static Throwable shorten(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            StackTraceElement[] all = t.getStackTrace();
            t.setStackTrace(java.util.Arrays.copyOf(all, Math.min(all.length, 14)));
        }
        return e;
    }

    /** Android has no InvocationHandler.invokeDefault. */
    public static Object invokeDefault(Object proxy, Method method, Object... args) throws Throwable {
        Class<?> type = method.getDeclaringClass();
        return MethodHandles.privateLookupIn(type, MethodHandles.lookup()).unreflectSpecial(method, type)
                .bindTo(proxy).invokeWithArguments(args == null ? new Object[0] : args);
    }
}
