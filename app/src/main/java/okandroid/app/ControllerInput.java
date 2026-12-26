package okandroid.app;

import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import okandroid.input.Gamepad;
import okandroid.input.GestureMouseInput;

/** Reads Android's events of a game controller. */
final class ControllerInput {

    private final GestureMouseInput input;
    private float hatX;
    private float hatY;

    ControllerInput(GestureMouseInput input) {
        this.input = input;
    }

    static boolean isController(InputDevice device) {
        return device != null && (device.supportsSource(InputDevice.SOURCE_GAMEPAD) || device.supportsSource(InputDevice.SOURCE_JOYSTICK));
    }

    private static Gamepad.Button button(int keyCode) {
        return switch (keyCode) {
            case KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER -> Gamepad.Button.A;
            case KeyEvent.KEYCODE_BUTTON_B -> Gamepad.Button.B;
            case KeyEvent.KEYCODE_BUTTON_X -> Gamepad.Button.X;
            case KeyEvent.KEYCODE_BUTTON_Y -> Gamepad.Button.Y;
            case KeyEvent.KEYCODE_BUTTON_L1 -> Gamepad.Button.LB;
            case KeyEvent.KEYCODE_BUTTON_R1 -> Gamepad.Button.RB;
            case KeyEvent.KEYCODE_BUTTON_THUMBL -> Gamepad.Button.L3;
            case KeyEvent.KEYCODE_BUTTON_THUMBR -> Gamepad.Button.R3;
            case KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> Gamepad.Button.START;
            case KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BACK -> Gamepad.Button.SELECT;
            case KeyEvent.KEYCODE_DPAD_UP -> Gamepad.Button.UP;
            case KeyEvent.KEYCODE_DPAD_DOWN -> Gamepad.Button.DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT -> Gamepad.Button.LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT -> Gamepad.Button.RIGHT;
            default -> null;
        };
    }

    /** @return whether the event was the controller's */
    boolean onKey(KeyEvent event) {
        boolean own = event.isFromSource(InputDevice.SOURCE_GAMEPAD) || event.isFromSource(InputDevice.SOURCE_JOYSTICK)
                || KeyEvent.isGamepadButton(event.getKeyCode()) || isController(event.getDevice());
        if (!own) {
            return false;
        }
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_BUTTON_L2 || code == KeyEvent.KEYCODE_BUTTON_R2) {
            if (event.getRepeatCount() == 0) {
                input.postTriggerButton(code == KeyEvent.KEYCODE_BUTTON_L2, event.getAction() == KeyEvent.ACTION_DOWN);
            }
            return true;
        }
        Gamepad.Button button = button(code);
        if (button == null) {
            return KeyEvent.isGamepadButton(code); // Not the volume keys and such
        }
        if (event.getRepeatCount() == 0) {
            input.postPadButton(button, event.getAction() == KeyEvent.ACTION_DOWN);
        }
        return true;
    }

    /** @return whether the event was the controller's */
    boolean onMotion(MotionEvent event) {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.getActionMasked() != MotionEvent.ACTION_MOVE) {
            return false;
        }
        InputDevice device = event.getDevice();
        // Most have the right stick on Z and RZ, a few on RX and RY
        boolean second = device != null && device.getMotionRange(MotionEvent.AXIS_Z) == null
                && device.getMotionRange(MotionEvent.AXIS_RX) != null;
        input.postAxes(event.getAxisValue(MotionEvent.AXIS_X), -event.getAxisValue(MotionEvent.AXIS_Y),
                event.getAxisValue(second ? MotionEvent.AXIS_RX : MotionEvent.AXIS_Z),
                -event.getAxisValue(second ? MotionEvent.AXIS_RY : MotionEvent.AXIS_RZ),
                Math.max(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE)),
                Math.max(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS)));

        // Many report the D-pad as one more stick
        hatX = hat(hatX, event.getAxisValue(MotionEvent.AXIS_HAT_X), Gamepad.Button.LEFT, Gamepad.Button.RIGHT);
        hatY = hat(hatY, event.getAxisValue(MotionEvent.AXIS_HAT_Y), Gamepad.Button.UP, Gamepad.Button.DOWN);
        return true;
    }

    private float hat(float before, float now, Gamepad.Button negative, Gamepad.Button positive) {
        now = now < -0.5f ? -1 : now > 0.5f ? 1 : 0;
        if (now != before) {
            if (before != 0) {
                input.postPadButton(before < 0 ? negative : positive, false);
            }
            if (now != 0) {
                input.postPadButton(now < 0 ? negative : positive, true);
            }
        }
        return now;
    }

    void release() {
        hatX = 0;
        hatY = 0;
        input.postPadRelease();
    }
}
