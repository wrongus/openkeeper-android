package okandroid.input;

import com.jme3.cursors.plugins.JmeCursor;
import com.jme3.input.MouseInput;
import com.jme3.input.RawInputListener;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The game's "mouse". Fingers and the on-screen buttons report in from
 * Android's thread, the engine collects the resulting events once a frame.
 */
public final class GestureMouseInput implements MouseInput, TouchGestures.Output {

    /** Moves the camera, implemented by the game's side. */
    public interface CameraControl {

        void pan(float fromX, float fromY, float toX, float toY);

        void zoom(float factor);

        void rotate(float radians);
    }

    private static final float LOOK_SCALE = 1.6f;

    private final Queue<Runnable> fromAndroid = new ConcurrentLinkedQueue<>();
    /** Null entries can't be queued, so a wait is this marker */
    private static final Runnable FRAME = () -> {
    };
    private final ArrayDeque<Runnable> actions = new ArrayDeque<>();

    private final Runnable vibrator;
    private final CameraControl camera;
    private final TouchGestures gestures;
    private volatile RawInputListener listener;
    private boolean initialized;
    private int x;
    private int y;
    private float lookX;
    private float lookY;

    public GestureMouseInput(TouchGestures.Game game, CameraControl camera, float slop, Runnable vibrator) {
        this.camera = camera;
        this.vibrator = vibrator;
        gestures = new TouchGestures(game, this, slop);
    }

    // Any thread

    public void postDown(int id, float x, float y, long time) {
        fromAndroid.add(() -> gestures.down(id, x, y, time));
    }

    public void postMove(int id, float x, float y, long time) {
        fromAndroid.add(() -> gestures.move(id, x, y, time));
    }

    public void postUp(int id, float x, float y, long time) {
        fromAndroid.add(() -> gestures.up(id, x, y, time));
    }

    public void postCancel() {
        fromAndroid.add(gestures::cancel);
    }

    public void postButton(int button, boolean pressed) {
        fromAndroid.add(() -> button(button, pressed));
    }

    public void postKey(int keyCode, boolean pressed) {
        fromAndroid.add(() -> actions.add(() -> {
            KeyInputEvent evt = new KeyInputEvent(keyCode, '\0', pressed, false);
            evt.setTime(getInputTimeNanos());
            listener.onKeyEvent(evt);
        }));
    }

    /** A key that goes down and comes up again. */
    public void postKeyPress(int keyCode) {
        postKey(keyCode, true);
        fromAndroid.add(() -> settle(1));
        postKey(keyCode, false);
    }

    // The gestures' results, on the game's thread

    @Override
    public void moveTo(float newX, float newY) {
        actions.add(() -> {
            int nx = Math.round(newX);
            int ny = Math.round(newY);
            // The interface ignores motion without any movement, but may have changed under the finger
            int dx = nx == x && ny == y ? 1 : nx - x;
            int dy = ny - y;
            x = nx;
            y = ny;
            motion(dx, dy);
        });
    }

    private void motion(int dx, int dy) {
        MouseMotionEvent evt = new MouseMotionEvent(x, y, dx, dy, 0, 0);
        evt.setTime(getInputTimeNanos());
        listener.onMouseMotionEvent(evt);
    }

    @Override
    public void button(int button, boolean pressed) {
        actions.add(() -> {
            MouseButtonEvent evt = new MouseButtonEvent(button, pressed, x, y);
            evt.setTime(getInputTimeNanos());
            listener.onMouseButtonEvent(evt);
        });
    }

    @Override
    public void settle(int frames) {
        for (int i = 0; i < frames; i++) {
            actions.add(FRAME);
        }
    }

    @Override
    public void pan(float fromX, float fromY, float toX, float toY) {
        camera.pan(fromX, fromY, toX, toY);
    }

    @Override
    public void zoom(float factor) {
        camera.zoom(factor);
    }

    @Override
    public void rotate(float radians) {
        camera.rotate(radians);
    }

    @Override
    public void look(float dx, float dy) {
        lookX += dx * LOOK_SCALE;
        lookY += dy * LOOK_SCALE;
    }

    @Override
    public void vibrate() {
        vibrator.run();
    }

    // MouseInput

    @Override
    public void initialize() {
        initialized = true;
    }

    @Override
    public void update() {
        if (listener == null) {
            return;
        }
        Runnable r;
        while ((r = fromAndroid.poll()) != null) {
            r.run();
        }
        gestures.tick(android.os.SystemClock.uptimeMillis());

        while ((r = actions.poll()) != null && r != FRAME) {
            r.run();
        }
        int dx = (int) lookX;
        int dy = (int) lookY;
        if (dx != 0 || dy != 0) {
            lookX -= dx;
            lookY -= dy;
            motion(dx, dy);
        }
    }

    @Override
    public void destroy() {
        initialized = false;
    }

    @Override
    public boolean isInitialized() {
        return initialized;
    }

    @Override
    public void setInputListener(RawInputListener listener) {
        this.listener = listener;
    }

    @Override
    public long getInputTimeNanos() {
        return System.nanoTime();
    }

    @Override
    public void setCursorVisible(boolean visible) {
    }

    @Override
    public int getButtonCount() {
        return 3;
    }

    @Override
    public void setNativeCursor(JmeCursor cursor) {
        // A finger needs no pointer
    }
}
