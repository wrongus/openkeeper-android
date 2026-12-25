package okandroid.input;

/**
 * Turns finger movements into what the game understands. No Android or engine
 * classes in here, so that it can be tested on a PC.
 * <p>
 * Coordinates are the game's: pixels, with y growing upwards. All calls come
 * from the game's thread.
 */
public final class TouchGestures {

    public enum Mode {
        /** Menus, movies, the full screen map: a finger is a mouse */
        MENU,
        /** Looking down at the dungeon */
        MAP,
        /** Inside a possessed creature */
        POSSESSION
    }

    /** What the gestures need to know about the game. */
    public interface Game {

        Mode mode();

        boolean isOnGui(float x, float y);

        /** Whether one finger draws an area (rooms, selling, dig mode) instead of moving the map */
        boolean dragSelects();
    }

    /** What the gestures do. */
    public interface Output {

        int LEFT = 0;
        int RIGHT = 1;

        void moveTo(float x, float y);

        void button(int button, boolean pressed);

        /** Lets the game run for some frames before the next output, e.g. to find what is under the finger */
        void settle(int frames);

        void pan(float fromX, float fromY, float toX, float toY);

        /** @param factor over 1 when the fingers spread */
        void zoom(float factor);

        /** @param radians counterclockwise turn of the fingers */
        void rotate(float radians);

        void look(float dx, float dy);

        void vibrate();
    }

    static final long HOLD_MS = 380;
    static final long TAP_MS = 300;
    static final long GUI_PRESS_DELAY_MS = 70;
    static final float ROTATE_START = (float) Math.toRadians(9);
    static final float ZOOM_START = 1.07f;

    private enum State {
        IDLE, GUI_WAIT, GUI_DRAG, MAP_WAIT, PANNING, SELECTING, TWO, LOOKING, IGNORE
    }

    private final Game game;
    private final Output out;
    private final float slop;

    private State state = State.IDLE;
    private int first = -1;
    private int second = -1;
    private int fingers;
    private long downTime;
    private float startX;
    private float startY;
    private float x1;
    private float y1;
    private float x2;
    private float y2;

    // Two fingers
    private long twoTime;
    private float midX;
    private float midY;
    private float distance;
    private float angle;
    private float startMidX;
    private float startMidY;
    private float startDistance;
    private float turned;
    private boolean moved;
    private boolean zooming;
    private boolean rotating;

    /** @param slop how far a finger may wander, in pixels, and still count as resting */
    public TouchGestures(Game game, Output out, float slop) {
        this.game = game;
        this.out = out;
        this.slop = slop;
    }

    public void down(int id, float x, float y, long time) {
        fingers++;
        if (fingers == 1) {
            first = id;
            second = -1;
            x1 = startX = x;
            y1 = startY = y;
            downTime = time;
            switch (game.mode()) {
                case MENU -> state = State.GUI_WAIT;
                case MAP -> state = game.isOnGui(x, y) ? State.GUI_WAIT : State.MAP_WAIT;
                case POSSESSION -> state = State.LOOKING;
            }
            return;
        }
        if (fingers > 2) {
            leave(State.IGNORE);
            return;
        }
        switch (state) {
            case GUI_WAIT, MAP_WAIT, PANNING -> {
                second = id;
                x2 = x;
                y2 = y;
                startTwo(time);
            }
            case SELECTING -> {
                // A second finger calls the selection off
                out.button(Output.RIGHT, true);
                out.button(Output.RIGHT, false);
                leave(State.IGNORE);
            }
            default -> {
            }
        }
    }

    private void startTwo(long time) {
        // Only from two fresh fingers can it be a tap
        moved = state == State.PANNING;
        state = State.TWO;
        twoTime = time;
        midX = startMidX = (x1 + x2) / 2;
        midY = startMidY = (y1 + y2) / 2;
        distance = startDistance = Math.max(1, (float) Math.hypot(x2 - x1, y2 - y1));
        angle = (float) Math.atan2(y2 - y1, x2 - x1);
        turned = 0;
        zooming = false;
        rotating = false;
    }

    public void move(int id, float x, float y, long time) {
        if (id == first) {
            float oldX = x1;
            float oldY = y1;
            x1 = x;
            y1 = y;
            boolean far = Math.hypot(x - startX, y - startY) > slop;
            switch (state) {
                case GUI_WAIT -> {
                    if (far) {
                        pressAtStart();
                        state = State.GUI_DRAG;
                        out.moveTo(x, y);
                    }
                }
                case MAP_WAIT -> {
                    if (far) {
                        if (game.dragSelects()) {
                            pressAtStart();
                            state = State.SELECTING;
                            out.moveTo(x, y);
                        } else {
                            state = State.PANNING;
                            out.pan(startX, startY, x, y);
                        }
                    }
                }
                case PANNING -> out.pan(oldX, oldY, x, y);
                case GUI_DRAG, SELECTING -> out.moveTo(x, y);
                case LOOKING -> out.look(x - oldX, y - oldY);
                case TWO -> moveTwo();
                default -> {
                }
            }
        } else if (id == second && state == State.TWO) {
            x2 = x;
            y2 = y;
            moveTwo();
        }
    }

    private void moveTwo() {
        float newMidX = (x1 + x2) / 2;
        float newMidY = (y1 + y2) / 2;
        float newDistance = Math.max(1, (float) Math.hypot(x2 - x1, y2 - y1));
        float newAngle = (float) Math.atan2(y2 - y1, x2 - x1);
        float turn = wrap(newAngle - angle);
        turned += turn;

        if (!moved && (Math.hypot(newMidX - startMidX, newMidY - startMidY) > slop
                || Math.abs(newDistance - startDistance) > slop * 2)) {
            moved = true;
        }
        if (!zooming && (newDistance > startDistance * ZOOM_START || newDistance < startDistance / ZOOM_START)
                && Math.abs(newDistance - startDistance) > slop) {
            zooming = true;
            distance = newDistance; // No jump when it starts
        }
        // Close together fingers turn a lot by accident
        if (!rotating && Math.abs(turned) > ROTATE_START && newDistance > slop * 4) {
            rotating = true;
            moved = true;
            turn = 0;
        }
        if (moved && game.mode() == Mode.MAP) {
            out.pan(midX, midY, newMidX, newMidY);
            if (zooming) {
                out.zoom(newDistance / distance);
            }
            if (rotating && turn != 0) {
                out.rotate(turn);
            }
        }
        midX = newMidX;
        midY = newMidY;
        distance = newDistance;
        angle = newAngle;
    }

    private static float wrap(float a) {
        while (a > Math.PI) {
            a -= (float) (2 * Math.PI);
        }
        while (a < -Math.PI) {
            a += (float) (2 * Math.PI);
        }
        return a;
    }

    public void up(int id, float x, float y, long time) {
        fingers = Math.max(0, fingers - 1);
        switch (state) {
            case GUI_WAIT, MAP_WAIT -> {
                if (id == first) {
                    pressAtStart();
                    out.settle(1);
                    out.button(Output.LEFT, false);
                    state = State.IDLE;
                }
            }
            case GUI_DRAG, SELECTING -> {
                if (id == first) {
                    out.moveTo(x, y);
                    out.settle(1);
                    out.button(Output.LEFT, false);
                    state = State.IDLE;
                }
            }
            case LOOKING -> {
                if (id == first) {
                    if (time - downTime < TAP_MS && Math.hypot(x - startX, y - startY) <= slop) {
                        out.button(Output.LEFT, true);
                        out.settle(3);
                        out.button(Output.LEFT, false);
                    }
                    state = State.IDLE;
                }
            }
            case TWO -> {
                if (!moved && time - twoTime < TAP_MS) {
                    // The first finger points at the target
                    out.moveTo(startX, startY);
                    out.settle(2);
                    out.button(Output.RIGHT, true);
                    out.settle(1);
                    out.button(Output.RIGHT, false);
                }
                // The finger left behind must not grab the map
                state = State.IGNORE;
            }
            default -> {
            }
        }
        if (fingers == 0) {
            state = State.IDLE;
            first = second = -1;
        }
    }

    /** Call every frame, for the gestures that wait. */
    public void tick(long time) {
        if (state == State.MAP_WAIT && time - downTime >= HOLD_MS) {
            out.vibrate();
            pressAtStart();
            state = State.SELECTING;
        } else if (state == State.GUI_WAIT && time - downTime >= GUI_PRESS_DELAY_MS) {
            pressAtStart();
            state = State.GUI_DRAG;
        }
    }

    /** All fingers are gone at once, e.g. a call came in. */
    public void cancel() {
        leave(State.IDLE);
        fingers = 0;
        first = second = -1;
    }

    private void leave(State next) {
        if (state == State.GUI_DRAG || state == State.SELECTING) {
            out.button(Output.LEFT, false);
        }
        state = next;
    }

    private void pressAtStart() {
        out.moveTo(startX, startY);
        out.settle(2);
        out.button(Output.LEFT, true);
    }
}
