package okandroid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import okandroid.input.Gamepad;
import okandroid.input.Gamepad.Button;
import okandroid.input.TouchGestures.Mode;
import org.junit.Test;

public class GamepadTest {

    private Mode mode = Mode.MAP;
    private boolean ended;
    private final List<String> log = new ArrayList<>();
    private float pointerX;
    private float pointerY;
    private float right;
    private float up;
    private float zoom = 1;
    private float turn;
    private float lookX;
    private float lookY;

    private final Gamepad pad = new Gamepad(new Gamepad.Game() {
        @Override
        public Mode mode() {
            return mode;
        }

        @Override
        public boolean isLevelEnded() {
            return ended;
        }
    }, new Gamepad.Output() {
        @Override
        public void movePointer(float dx, float dy) {
            pointerX += dx;
            pointerY += dy;
        }

        @Override
        public void centerPointer() {
            log.add("center");
        }

        @Override
        public void mouse(int button, boolean pressed) {
            log.add((button == 0 ? "L" : "R") + (pressed ? "+" : "-"));
        }

        @Override
        public void key(Gamepad.Key key, boolean pressed) {
            log.add(key + (pressed ? "+" : "-"));
        }

        @Override
        public void scroll(float r, float u) {
            right += r;
            up += u;
        }

        @Override
        public void zoom(float factor) {
            zoom *= factor;
        }

        @Override
        public void turn(float radians) {
            turn += radians;
        }

        @Override
        public void lookAround(float dx, float dy) {
            lookX += dx;
            lookY += dy;
        }

        @Override
        public void goToHeart() {
            log.add("heart");
        }
    });

    private void press(Button button) {
        pad.button(button, true);
        pad.button(button, false);
    }

    private void second() {
        for (int i = 0; i < 60; i++) {
            pad.tick(1 / 60f);
        }
    }

    @Test
    public void sticksInTheDungeon() {
        pad.axes(1, 0, 0, 1, 0, 0);
        second();
        assertTrue(right > 1.5f);
        assertEquals(0, up, 0.001f);
        assertEquals(0, pointerX, 0.001f);
        assertTrue(pointerY > 1 && pointerY < 1.5f);
    }

    @Test
    public void aWornStickRests() {
        pad.axes(0.1f, -0.1f, -0.12f, 0.05f, 0.05f, 0);
        second();
        assertEquals(0, right, 0);
        assertEquals(0, pointerX, 0);
        assertEquals(1, zoom, 0);
        assertEquals(List.of(), log);
    }

    @Test
    public void aSmallPushIsSlow() {
        pad.axes(0, 0, 0.4f, 0, 0, 0);
        second();
        assertTrue(pointerX > 0.02f && pointerX < 0.3f);
    }

    @Test
    public void clicksInTheDungeon() {
        press(Button.A);
        press(Button.B);
        press(Button.X);
        press(Button.Y);
        press(Button.L3);
        press(Button.R3);
        press(Button.START);
        assertEquals(List.of("L+", "L-", "R+", "R-", "heart", "MAP+", "MAP-", "NEXT_FIGHT+", "NEXT_FIGHT-", "center",
                "ESCAPE+", "ESCAPE-"), log);
    }

    @Test
    public void triggersZoomAndShouldersTurn() {
        pad.axes(0, 0, 0, 0, 0, 1);
        second();
        assertTrue(zoom > 2);
        pad.axes(0, 0, 0, 0, 0, 0);
        pad.button(Button.LB, true);
        second();
        pad.button(Button.LB, false);
        second();
        assertEquals(-2, turn, 0.01f);
    }

    @Test
    public void menus() {
        mode = Mode.MENU;
        pad.axes(1, 0, 0, 0, 0, 0);
        second();
        assertTrue(pointerX > 1);
        assertEquals(0, right, 0);
        press(Button.B);
        ended = true;
        press(Button.A);
        assertEquals(List.of("ESCAPE+", "ESCAPE-", "SPACE+", "SPACE-"), log);
    }

    @Test
    public void possession() {
        mode = Mode.POSSESSION;
        pad.axes(0, 1, 1, 0, 1, 0);
        second();
        assertEquals(List.of("FORWARD+", "RUN+"), log);
        assertTrue(lookX > 400);
        assertEquals(0, pointerX, 0);
        log.clear();
        pad.axes(0, 0, 0, 0, 0, 1);
        second();
        pad.axes(0, 0, 0, 0, 0, 0);
        second();
        assertEquals(List.of("FORWARD-", "RUN-", "L+", "L-"), log);
        log.clear();
        press(Button.RB);
        press(Button.RB);
        press(Button.LB);
        press(Button.RIGHT);
        press(Button.RB);
        press(Button.B);
        assertEquals(List.of("ATTACK_2+", "ATTACK_2-", "ATTACK_3+", "ATTACK_3-", "ATTACK_2+", "ATTACK_2-", "ATTACK_4+", "ATTACK_4-",
                "ATTACK_1+", "ATTACK_1-", "R+", "R-"), log);
    }

    @Test
    public void lettingGoFitsWhatWasPressed() {
        pad.button(Button.A, true);
        mode = Mode.POSSESSION;
        pad.tick(0.02f);
        pad.axes(0, 1, 0, 0, 0, 0);
        pad.tick(0.02f);
        mode = Mode.MENU;
        ended = true;
        pad.tick(0.02f);
        pad.button(Button.A, false);
        assertEquals(List.of("L+", "FORWARD+", "FORWARD-", "L-"), log);
    }

    @Test
    public void goneController() {
        pad.button(Button.A, true);
        pad.button(Button.RB, true);
        pad.axes(1, 1, 1, 1, 1, 1);
        pad.releaseAll();
        second();
        assertEquals(List.of("L+", "L-"), log);
        assertEquals(0, turn, 0);
        assertEquals(0, right, 0);
    }
}
