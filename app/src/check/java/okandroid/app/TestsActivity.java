package okandroid.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import com.simsilica.es.EntityContainer;
import com.jme3.system.android.JmeAndroidSystem;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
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

    /** These read OpenKeeper's log through java.util.logging, or need the jar file or class proxies of a PC. */
    private static final Set<String> PC_ONLY = Set.of(
            "logsWhyItPlansNothingWhenItStartsToAndNotOnEveryTick()", "logsWhatItDecidesWithTheTickAndTheReasonWhenTheLogIsOn()",
            "testEveryComponentIsRegistered()", "overrunLogShowsHowLongTheTickTook()",
            "lateFrameDoesNotEndThePictureOnceTheDecoderIsDone()");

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

    /**
     * EntityContainer casts its type parameter to Class. Android describes an array there as another
     * kind of type, so such a container crashes when it gets created.
     */
    @SuppressWarnings("deprecation")
    private void checkContainers() throws Exception {
        int count = 0;
        for (String name : Collections.list(new dalvik.system.DexFile(getPackageCodePath()).entries())) {
            if (!name.startsWith("toniarts.")) {
                continue;
            }
            Class<?> type = Class.forName(name, false, getClassLoader());
            if (type.getSuperclass() == EntityContainer.class) {
                count++;
                Type of = ((ParameterizedType) type.getGenericSuperclass()).getActualTypeArguments()[0];
                if (!(of instanceof Class)) {
                    failed++;
                    log(Logger.Level.ERROR, "FAILED container " + name + " of " + of, null);
                }
            }
        }
        log(Logger.Level.INFO, count + " entity containers checked", null);
    }

    private void run() throws Exception {
        checkContainers();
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
                if (result.getStatus() == TestExecutionResult.Status.FAILED && PC_ONLY.contains(id.getDisplayName())) {
                    log(Logger.Level.INFO, "PC only: " + id.getDisplayName(), null);
                } else if (result.getStatus() == TestExecutionResult.Status.FAILED) {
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
