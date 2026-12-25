package okandroid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import okandroid.input.TouchGestures;
import okandroid.input.TouchGestures.Mode;
import org.junit.Test;

public class TouchGesturesTest {

    private Mode mode = Mode.MAP;
    private boolean gui;
    private boolean select;
    private final List<String> log = new ArrayList<>();
    private float zoom = 1;
    private float turn;
    private float panX;
    private float panY;

    private final TouchGestures touch = new TouchGestures(new TouchGestures.Game() {
        @Override
        public Mode mode() {
            return mode;
        }

        @Override
        public boolean isOnGui(float x, float y) {
            return gui;
        }

        @Override
        public boolean dragSelects() {
            return select;
        }
    }, new TouchGestures.Output() {
        @Override
        public void moveTo(float x, float y) {
            log.add("move " + (int) x + "," + (int) y);
        }

        @Override
        public void button(int button, boolean pressed) {
            log.add((button == LEFT ? "L" : "R") + (pressed ? "+" : "-"));
        }

        @Override
        public void settle(int frames) {
            log.add("wait");
        }

        @Override
        public void pan(float fromX, float fromY, float toX, float toY) {
            panX += toX - fromX;
            panY += toY - fromY;
        }

        @Override
        public void zoom(float factor) {
            zoom *= factor;
        }

        @Override
        public void rotate(float radians) {
            turn += radians;
        }

        @Override
        public void look(float dx, float dy) {
            log.add("look " + (int) dx + "," + (int) dy);
        }

        @Override
        public void vibrate() {
            log.add("buzz");
        }
    }, 10);

    private String log() {
        return String.join(" ", log);
    }

    @Test
    public void tapClicksAfterTheGameSawTheFinger() {
        touch.down(0, 100, 200, 0);
        touch.tick(50);
        assertEquals("", log());
        touch.up(0, 102, 201, 90);
        assertEquals("move 100,200 wait L+ wait L-", log());
    }

    @Test
    public void dragMovesTheMapWithoutClicking() {
        touch.down(0, 100, 100, 0);
        touch.move(0, 105, 100, 10);
        assertEquals(0, panX, 0);
        touch.move(0, 150, 100, 20);
        touch.move(0, 150, 130, 30);
        touch.tick(1000);
        touch.up(0, 150, 130, 1001);
        assertEquals(50, panX, 0.01);
        assertEquals(30, panY, 0.01);
        assertEquals("", log());
    }

    @Test
    public void holdThenDragMarksAnArea() {
        touch.down(0, 100, 100, 0);
        touch.tick(400);
        touch.tick(500);
        touch.move(0, 200, 100, 600);
        touch.up(0, 200, 100, 700);
        assertEquals("buzz move 100,100 wait L+ move 200,100 move 200,100 wait L-", log());
        assertEquals(0, panX, 0);
    }

    @Test
    public void dragMarksAnAreaInDigModeOrWithARoom() {
        select = true;
        touch.down(0, 100, 100, 0);
        touch.move(0, 160, 100, 20);
        touch.up(0, 160, 100, 40);
        assertEquals("move 100,100 wait L+ move 160,100 move 160,100 wait L-", log());
    }

    @Test
    public void twoFingerTapRightClicksAtTheFirstFinger() {
        touch.down(0, 100, 100, 0);
        touch.down(1, 300, 100, 40);
        touch.up(1, 300, 100, 90);
        touch.up(0, 100, 100, 100);
        assertEquals("move 100,100 wait R+ wait R-", log());
    }

    @Test
    public void pinchZoomsAndDoesNotClick() {
        touch.down(0, 400, 300, 0);
        touch.down(1, 600, 300, 10);
        for (int i = 1; i <= 100; i++) {
            touch.move(0, 400 - i, 300, 10 + i);
            touch.move(1, 600 + i, 300, 10 + i);
        }
        touch.up(0, 300, 300, 150);
        touch.up(1, 700, 300, 160);
        assertTrue("zoomed " + zoom, zoom > 1.75f && zoom <= 2f);
        assertEquals(0, turn, 0.001);
        assertEquals(0, panX, 2);
        assertEquals("", log());
    }

    @Test
    public void twistTurnsWithoutZooming() {
        touch.down(0, 500, 300, 0);
        touch.down(1, 700, 300, 10);
        for (int i = 1; i <= 90; i++) {
            double a = Math.toRadians(i);
            touch.move(0, 600 - (float) (100 * Math.cos(a)), 300 - (float) (100 * Math.sin(a)), 10 + i);
            touch.move(1, 600 + (float) (100 * Math.cos(a)), 300 + (float) (100 * Math.sin(a)), 10 + i);
        }
        assertEquals(Math.toRadians(81), turn, 0.05);
        assertEquals(1, zoom, 0.01);
    }

    @Test
    public void twistAcrossTheHalfTurnDoesNotJump() {
        touch.down(0, 700, 300, 0);
        touch.down(1, 500, 301, 10);
        for (int i = 1; i <= 40; i++) {
            double a = Math.PI + Math.toRadians(i);
            touch.move(1, 700 + (float) (200 * Math.cos(a)), 300 + (float) (200 * Math.sin(a)), 10 + i);
        }
        assertTrue("turned " + turn, turn > 0 && turn < Math.toRadians(41));
    }

    @Test
    public void theFingerLeftAfterAPinchDoesNothing() {
        touch.down(0, 400, 300, 0);
        touch.down(1, 600, 300, 10);
        touch.move(1, 800, 300, 20);
        touch.up(1, 800, 300, 30);
        float before = panX;
        touch.move(0, 100, 300, 40);
        touch.tick(5000);
        touch.up(0, 100, 300, 5001);
        assertEquals(before, panX, 0);
        assertEquals("", log());
    }

    @Test
    public void aSecondFingerCallsOffTheSelection() {
        select = true;
        touch.down(0, 100, 100, 0);
        touch.move(0, 200, 100, 20);
        touch.down(1, 400, 100, 40);
        touch.up(1, 400, 100, 60);
        touch.up(0, 200, 100, 80);
        assertEquals("move 100,100 wait L+ move 200,100 R+ R- L-", log());
    }

    @Test
    public void buttonsPressEarlyAndDragLikeAMouse() {
        gui = true;
        touch.down(0, 10, 10, 0);
        touch.tick(80);
        touch.move(0, 60, 10, 100);
        touch.up(0, 60, 10, 120);
        assertEquals("move 10,10 wait L+ move 60,10 move 60,10 wait L-", log());
        assertEquals(0, panX, 0);
    }

    @Test
    public void menusNeverMoveTheMap() {
        mode = Mode.MENU;
        touch.down(0, 100, 100, 0);
        touch.down(1, 300, 100, 10);
        touch.move(1, 500, 100, 30);
        touch.up(1, 500, 100, 50);
        touch.up(0, 100, 100, 60);
        assertEquals(0, panX, 0);
        assertEquals(1, zoom, 0);
        assertEquals("", log());
    }

    @Test
    public void possessionLooksAroundAndTapsToAttack() {
        mode = Mode.POSSESSION;
        touch.down(0, 500, 300, 0);
        touch.move(0, 530, 290, 10);
        touch.up(0, 530, 290, 20);
        assertEquals("look 30,-10", log());
        log.clear();
        touch.down(0, 500, 300, 100);
        touch.up(0, 500, 300, 150);
        assertEquals("L+ wait L-", log());
    }

    @Test
    public void anInterruptionLetsGoOfTheButton() {
        select = true;
        touch.down(0, 100, 100, 0);
        touch.move(0, 200, 100, 20);
        touch.cancel();
        assertTrue(log().endsWith("L-"));
        log.clear();
        touch.down(0, 50, 50, 1000);
        touch.up(0, 50, 50, 1050);
        assertEquals("move 50,50 wait L+ wait L-", log());
    }

    @Test
    public void noFingerPatternLeavesAButtonDown() {
        java.util.Random random = new java.util.Random(7);
        for (int run = 0; run < 20000; run++) {
            mode = Mode.values()[random.nextInt(3)];
            gui = random.nextBoolean();
            select = random.nextBoolean();
            log.clear();
            List<Integer> down = new ArrayList<>();
            long time = 0;
            for (int i = 0; i < 25; i++) {
                time += random.nextInt(200);
                float x = random.nextInt(1700);
                float y = random.nextInt(700);
                int what = random.nextInt(4);
                if (what == 0 && down.size() < 4) {
                    int id = 0;
                    while (down.contains(id)) {
                        id++;
                    }
                    down.add(id);
                    touch.down(id, x, y, time);
                } else if (what == 1 && !down.isEmpty()) {
                    touch.up(down.remove(random.nextInt(down.size())), x, y, time);
                } else if (what == 2 && !down.isEmpty()) {
                    touch.move(down.get(random.nextInt(down.size())), x, y, time);
                } else {
                    touch.tick(time);
                }
            }
            while (!down.isEmpty()) {
                touch.up(down.remove(0), 5, 5, time);
            }
            for (String button : new String[]{"L", "R"}) {
                boolean pressed = false;
                for (String s : log) {
                    if (s.equals(button + "+")) {
                        assertFalse("pressed twice: " + log(), pressed);
                        pressed = true;
                    } else if (s.equals(button + "-")) {
                        assertTrue("released twice: " + log(), pressed);
                        pressed = false;
                    }
                }
                assertFalse("still down: " + log(), pressed);
            }
        }
    }
}
