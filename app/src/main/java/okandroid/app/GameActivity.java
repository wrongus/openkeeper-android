package okandroid.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.hardware.input.InputManager;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.os.Process;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.window.OnBackInvokedDispatcher;
import com.jme3.audio.AudioRenderer;
import com.jme3.input.KeyInput;
import com.jme3.system.SystemListener;
import com.jme3.system.android.GestureInputHandler;
import com.jme3.system.android.JmeAndroidSystem;
import com.jme3.system.android.OGLESContext;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import okandroid.input.GestureMouseInput;
import okandroid.log.Logger;
import okandroid.log.Logs;
import toniarts.openkeeper.Main;
import toniarts.openkeeper.view.Portrait;
import toniarts.openkeeper.view.TouchBridge;

/**
 * Shows the game. It has a process of its own (see the manifest), because the
 * game keeps much in static fields and can't start twice in one process.
 */
public class GameActivity extends Activity implements SystemListener {

    /** The upright interface needs this much, from the top to the bottom, also on a nearly square screen */
    private static final int LEAST_PORTRAIT_HEIGHT = 1200;

    final TouchBridge bridge = new TouchBridge();
    Main app;
    private GLSurfaceView view;
    GestureMouseInput input;
    private ControllerInput controller;
    private volatile boolean initialized;
    private volatile boolean failed;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(null);
        boolean portrait = getIntent().getBooleanExtra("portrait", false);
        Portrait.set(portrait);
        if (portrait) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        Map<String, String> arguments = new HashMap<>();
        if (!getIntent().getBooleanExtra("movies", true)) {
            arguments.put("nomovies", null);
        }
        int height = getIntent().getIntExtra("height", 720); // Of the screen's short side

        try {
            app = Main.create(arguments);
            app.start();
            OGLESContext context = (OGLESContext) app.getContext();
            context.setSystemListener(this);
            float slop = ViewConfiguration.get(this).getScaledTouchSlop()
                    * (float) height / Math.min(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
            input = new GestureMouseInput(bridge, bridge, slop, () -> runOnUiThread(
                    () -> view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)));
            controller = new ControllerInput(input);
            GestureInputHandler.install(context, input);
            view = context.createView(this);
        } catch (Exception e) {
            handleError("The game could not start", e);
            return;
        }
        JmeAndroidSystem.setView(view);

        android.graphics.Rect screen = getWindowManager().getMaximumWindowMetrics().getBounds();
        int longSide = Math.max(screen.width(), screen.height());
        int shortSide = Math.min(screen.width(), screen.height());
        setSize(portrait ? shortSide : longSide, portrait ? longSide : shortSide, height);

        // Drawing at a lower resolution than the screen's is faster and makes the interface finger-sized
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int w = r - l;
            int h = b - t;
            // While the phone still turns, the size is that of the other way
            boolean turning = Portrait.isOn() && w > h;
            if (!turning && w > 0 && h > 0 && (w != or - ol || h != ob - ot)) {
                v.post(() -> setSize(w, h, height));
            }
        });

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.addView(view);
        root.addView(new ControlsView(this, input, bridge, height));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets i = insets.getInsets(WindowInsets.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
        getSystemService(InputManager.class).registerInputDeviceListener(devices, null);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                () -> input.postKeyPress(KeyInput.KEY_ESCAPE));
        bridge.setTextPrompt((text, then) -> runOnUiThread(() -> askForText(text, then)));
        hideBars();
    }

    private void setSize(int width, int height, int wantedShortSide) {
        float scale = (float) wantedShortSide / Math.min(width, height);
        if (Portrait.isOn()) {
            scale = Math.max(scale, (float) LEAST_PORTRAIT_HEIGHT / height);
        }
        scale = Math.min(1, scale);
        view.getHolder().setFixedSize(Math.round(width * scale), Math.round(height * scale));
    }

    /** The game has no keyboard of its own for its text fields */
    private void askForText(String text, Consumer<String> then) {
        if (isFinishing()) {
            return;
        }
        // The letting go would go to the other window
        input.postCancel();
        controller.release();
        // One row at the top, a keyboard leaves little more in landscape
        EditText field = new EditText(this);
        field.setText(text);
        field.setSelectAllOnFocus(true);
        field.setSingleLine();
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        Button ok = new Button(this);
        ok.setText("OK");
        LinearLayout row = new LinearLayout(this);
        int space = Math.round(12 * getResources().getDisplayMetrics().density);
        row.setPadding(space, space / 2, space, space / 2);
        row.addView(field, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        row.addView(ok);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(row).create();
        ok.setOnClickListener(v -> {
            then.accept(field.getText().toString());
            dialog.dismiss();
        });
        field.setOnEditorActionListener((v, action, event) -> ok.performClick());
        dialog.getWindow().setGravity(Gravity.TOP);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        dialog.setOnDismissListener(d -> hideBars());
        dialog.show();
        field.requestFocus();
    }

    private final InputManager.InputDeviceListener devices = new InputManager.InputDeviceListener() {
        @Override
        public void onInputDeviceAdded(int id) {
            InputDevice device = InputDevice.getDevice(id);
            if (ControllerInput.isController(device)) {
                Logs.write(Logger.Level.INFO, "GameActivity", "Controller connected: " + device.getName(), null);
            }
        }

        @Override
        public void onInputDeviceRemoved(int id) {
            // Android only says which one is gone, not what it was
            for (int other : InputDevice.getDeviceIds()) {
                if (ControllerInput.isController(InputDevice.getDevice(other))) {
                    return;
                }
            }
            if (input.isPadInUse()) {
                Logs.write(Logger.Level.INFO, "GameActivity", "Controller gone", null);
            }
            controller.release();
            input.postPadGone();
        }

        @Override
        public void onInputDeviceChanged(int id) {
        }
    };

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return controller != null && controller.onKey(event) || super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        return controller != null && controller.onMotion(event) || super.dispatchGenericMotionEvent(event);
    }

    private void hideBars() {
        WindowInsetsController bars = getWindow().getInsetsController();
        if (bars != null) {
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            bars.hide(WindowInsets.Type.systemBars());
        }
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) {
            hideBars();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (view == null || failed) {
            return;
        }
        view.onResume();
        AudioRenderer audio = app.getAudioRenderer();
        if (audio != null) {
            audio.resumeAll();
        }
        app.gainFocus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (view == null || failed) {
            return;
        }
        input.postCancel();
        controller.release();
        if (initialized) {
            // The game's clock runs in a thread of its own and wouldn't stop with the picture
            Future<Void> paused = app.enqueue(() -> {
                bridge.pauseGame();
                return null;
            });
            try {
                paused.get(500, TimeUnit.MILLISECONDS);
            } catch (Exception e) {
                Logs.write(Logger.Level.WARNING, "GameActivity", "Could not pause the game", e);
            }
        }
        app.loseFocus();
        view.onPause();
        AudioRenderer audio = app.getAudioRenderer();
        if (audio != null) {
            audio.pauseAll();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        getSystemService(InputManager.class).unregisterInputDeviceListener(devices);
        if (isFinishing()) {
            Process.killProcess(Process.myPid());
        }
    }

    // SystemListener, called on the game's thread

    @Override
    public void initialize() {
        app.initialize();
        bridge.setApp(app);
        initialized = true;
    }

    @Override
    public void reshape(int width, int height) {
        Logs.write(Logger.Level.INFO, "GameActivity", "Screen " + width + " x " + height, null);
        app.reshape(width, height);
    }

    @Override
    public void reshape(int logicalWidth, int logicalHeight, int framebufferWidth, int framebufferHeight) {
        app.reshape(logicalWidth, logicalHeight, framebufferWidth, framebufferHeight);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void rescale(float x, float y) {
        app.rescale(x, y);
    }

    @Override
    public void update() {
        if (failed) {
            return;
        }
        try {
            bridge.refresh();
            bridge.watchTextFields(input.getPresses());
            app.update();
        } catch (RuntimeException | Error e) {
            handleError("The game crashed", e);
        }
    }

    @Override
    public void requestClose(boolean esc) {
        app.requestClose(esc);
    }

    @Override
    public void gainFocus() {
    }

    @Override
    public void loseFocus() {
    }

    @Override
    public void destroy() {
        initialized = false;
        app.destroy();
        runOnUiThread(this::finish);
    }

    @Override
    public void handleError(String message, Throwable thrown) {
        failed = true;
        Logs.write(Logger.Level.ERROR, "GameActivity", message, thrown);
        runOnUiThread(() -> {
            if (!isFinishing()) {
                new AlertDialog.Builder(this).setTitle(message)
                        .setMessage(thrown + "\n\nThe details are in the log files, which you can share from the start screen.")
                        .setCancelable(false)
                        .setPositiveButton("Close", (d, w) -> finish())
                        .show();
            }
        });
    }
}
