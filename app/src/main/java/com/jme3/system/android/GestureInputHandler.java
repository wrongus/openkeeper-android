package com.jme3.system.android;

import android.opengl.GLSurfaceView;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import com.jme3.input.android.AndroidInputHandler;
import com.jme3.system.AppSettings;
import okandroid.input.GestureMouseInput;

/**
 * Replaces jMonkeyEngine's simple "a finger is a mouse" input. It sits in the
 * engine's package because that is where the input can be swapped.
 */
public final class GestureInputHandler extends AndroidInputHandler {

    private final GestureMouseInput gestures;
    private volatile int gameWidth = 1;
    private volatile int gameHeight = 1;

    private GestureInputHandler(GestureMouseInput gestures) {
        this.gestures = gestures;
        this.mouseInput = gestures;
    }

    /** Must be called before the context creates its view. */
    public static void install(OGLESContext context, GestureMouseInput gestures) {
        context.androidInput = new GestureInputHandler(gestures);
    }

    @Override
    protected void addListeners(GLSurfaceView view) {
        view.setOnTouchListener(this);
        view.setOnKeyListener(this);
    }

    @Override
    public void loadSettings(AppSettings settings) {
        gameWidth = settings.getWidth();
        gameHeight = settings.getHeight();
        gestures.setScreenSize(gameWidth, gameHeight);
    }

    @Override
    public boolean onTouch(View view, MotionEvent event) {
        float sx = (float) gameWidth / Math.max(1, view.getWidth());
        float sy = (float) gameHeight / Math.max(1, view.getHeight());
        long time = event.getEventTime();
        int index = event.getActionIndex();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN ->
                gestures.postDown(event.getPointerId(index), event.getX(index) * sx, gameHeight - event.getY(index) * sy, time);
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
                gestures.postUp(event.getPointerId(index), event.getX(index) * sx, gameHeight - event.getY(index) * sy, time);
            case MotionEvent.ACTION_CANCEL -> gestures.postCancel();
            case MotionEvent.ACTION_MOVE -> {
                for (int i = 0; i < event.getPointerCount(); i++) {
                    gestures.postMove(event.getPointerId(i), event.getX(i) * sx, gameHeight - event.getY(i) * sy, time);
                }
            }
            default -> {
            }
        }
        return true;
    }

    @Override
    public boolean onKey(View view, int keyCode, KeyEvent event) {
        return false;
    }
}
