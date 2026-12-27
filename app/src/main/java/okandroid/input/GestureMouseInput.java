package okandroid.input;

import com.jme3.cursors.plugins.JmeCursor;
import com.jme3.input.KeyInput;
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
public final class GestureMouseInput implements MouseInput, TouchGestures.Output, Gamepad.Output {

    /** Moves the camera, implemented by the game's side. */
    public interface CameraControl {

        void pan(float fromX, float fromY, float toX, float toY);

        void zoom(float factor);

        void rotate(float radians);

        /** What the scroll keys would move the camera in this many seconds */
        void scroll(float right, float up);

        void goToHeart();
    }

    /** What the game says of itself. */
    public interface Game extends TouchGestures.Game, Gamepad.Game {
    }

    /** The game scrolls the map while the mouse is at the edge, a stick must not get the pointer stuck there */
    private static final int EDGE = 6;
    private static final float LOOK_SCALE = 1.6f;

    private final Queue<Runnable> fromAndroid = new ConcurrentLinkedQueue<>();
    private int presses;
    /** Null entries can't be queued, so a wait is this marker */
    private static final Runnable FRAME = () -> {
    };
    private final ArrayDeque<Runnable> actions = new ArrayDeque<>();

    private final Runnable vibrator;
    private final CameraControl camera;
    private final TouchGestures gestures;
    private volatile RawInputListener listener;
    private boolean initialized;
    private volatile int x;
    private volatile int y;
    private float lookX;
    private float lookY;

    private final Gamepad pad;
    private long lastTick;
    private float triggerAxisLeft;
    private float triggerAxisRight;
    private float triggerButtonLeft;
    private float triggerButtonRight;
    private float[] sticks = new float[4];
    private volatile boolean padInUse;
    private volatile boolean cursorVisible = true;
    private volatile JmeCursor cursor;
    private volatile int width = 1280;
    private volatile int height = 720;
    private boolean placed;
    private float restX;
    private float restY;

    public GestureMouseInput(Game game, CameraControl camera, float slop, Runnable vibrator) {
        this.camera = camera;
        this.vibrator = vibrator;
        gestures = new TouchGestures(game, this, slop);
        pad = new Gamepad(game, this);
    }

    /** The size of the game's picture, which the pointer has to stay in */
    public void setScreenSize(int width, int height) {
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
    }

    public int getScreenWidth() {
        return width;
    }

    public int getScreenHeight() {
        return height;
    }

    /** Whether the last input came from a controller and not from a finger */
    public boolean isPadInUse() {
        return padInUse;
    }

    public boolean isPointerShown() {
        return padInUse && cursorVisible;
    }

    public int getPointerX() {
        return x;
    }

    public int getPointerY() {
        return y;
    }

    public JmeCursor getCursor() {
        return cursor;
    }

    public void postPadButton(Gamepad.Button button, boolean pressed) {
        padInUse |= pressed;
        fromAndroid.add(() -> pad.button(button, pressed));
    }

    public void postTriggerButton(boolean left, boolean pressed) {
        padInUse |= pressed;
        fromAndroid.add(() -> {
            if (left) {
                triggerButtonLeft = pressed ? 1 : 0;
            } else {
                triggerButtonRight = pressed ? 1 : 0;
            }
            axes();
        });
    }

    public void postAxes(float leftX, float leftY, float rightX, float rightY, float leftTrigger, float rightTrigger) {
        padInUse |= Gamepad.isDeflected(leftX, leftY) || Gamepad.isDeflected(rightX, rightY) || leftTrigger > 0.2f || rightTrigger > 0.2f;
        fromAndroid.add(() -> {
            sticks = new float[]{leftX, leftY, rightX, rightY};
            triggerAxisLeft = leftTrigger;
            triggerAxisRight = rightTrigger;
            axes();
        });
    }

    private void axes() {
        pad.axes(sticks[0], sticks[1], sticks[2], sticks[3], Math.max(triggerAxisLeft, triggerButtonLeft),
                Math.max(triggerAxisRight, triggerButtonRight));
    }

    /** Lets go of everything on the controller */
    public void postPadRelease() {
        fromAndroid.add(() -> {
            sticks = new float[4];
            triggerAxisLeft = triggerAxisRight = triggerButtonLeft = triggerButtonRight = 0;
            pad.releaseAll();
        });
    }

    /** The controller got disconnected */
    public void postPadGone() {
        postPadRelease();
        padInUse = false;
    }

    // Any thread

    public void postDown(int id, float x, float y, long time) {
        padInUse = false;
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
        fromAndroid.add(() -> key(keyCode, pressed));
    }

    private void key(int keyCode, boolean pressed) {
        actions.add(() -> {
            KeyInputEvent evt = new KeyInputEvent(keyCode, '\0', pressed, false);
            evt.setTime(getInputTimeNanos());
            listener.onKeyEvent(evt);
        });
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
            restX = restY = 0;
            placed = true;
            motion(dx, dy);
        });
    }

    // The controller's results, on the game's thread

    @Override
    public void movePointer(float dx, float dy) {
        actions.add(() -> {
            if (!placed) {
                x = width / 2;
                y = height / 2;
                placed = true;
            }
            restX += dx * Math.min(width, height);
            restY += dy * Math.min(width, height);
            int wholeX = (int) restX;
            int wholeY = (int) restY;
            restX -= wholeX;
            restY -= wholeY;
            int nx = Math.max(EDGE, Math.min(width - 1 - EDGE, x + wholeX));
            int ny = Math.max(EDGE, Math.min(height - 1 - EDGE, y + wholeY));
            int movedX = nx - x;
            int movedY = ny - y;
            x = nx;
            y = ny;
            if (movedX != 0 || movedY != 0) {
                motion(movedX, movedY);
            }
        });
    }

    @Override
    public void centerPointer() {
        moveTo(width / 2f, height / 2f);
    }

    @Override
    public void mouse(int button, boolean pressed) {
        if (pressed) {
            if (!placed) {
                centerPointer();
            }
            // What is under the pointer may have changed since it moved
            actions.add(() -> motion(1, 0));
            settle(1);
        }
        button(button, pressed);
    }

    @Override
    public void key(Gamepad.Key key, boolean pressed) {
        int code = switch (key) {
            case ESCAPE -> KeyInput.KEY_ESCAPE;
            case SPACE -> KeyInput.KEY_SPACE;
            case MAP -> KeyInput.KEY_M;
            case NEXT_FIGHT -> KeyInput.KEY_F;
            case FORWARD -> KeyInput.KEY_W;
            case BACKWARD -> KeyInput.KEY_S;
            case STEP_LEFT -> KeyInput.KEY_A;
            case STEP_RIGHT -> KeyInput.KEY_D;
            case RUN -> KeyInput.KEY_LSHIFT;
            case ATTACK_1 -> KeyInput.KEY_1;
            case ATTACK_2 -> KeyInput.KEY_2;
            case ATTACK_3 -> KeyInput.KEY_3;
            case ATTACK_4 -> KeyInput.KEY_4;
        };
        if (!pressed) {
            settle(1); // A quick tap must last a frame
        }
        key(code, pressed);
    }

    @Override
    public void scroll(float right, float up) {
        camera.scroll(right, up);
    }

    @Override
    public void turn(float radians) {
        camera.rotate(-radians);
    }

    @Override
    public void lookAround(float dx, float dy) {
        lookX += dx;
        lookY += dy;
    }

    @Override
    public void goToHeart() {
        camera.goToHeart();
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
            if (pressed) {
                presses++;
            }
        });
    }

    /** How often a button went down so far. For the game's thread */
    public int getPresses() {
        return presses;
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
        long now = System.nanoTime();
        pad.tick(Math.min(0.1f, (now - lastTick) / 1e9f));
        lastTick = now;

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
        cursorVisible = visible;
    }

    @Override
    public int getButtonCount() {
        return 3;
    }

    @Override
    public void setNativeCursor(JmeCursor cursor) {
        this.cursor = cursor; // A finger needs no pointer, a controller does
    }
}
