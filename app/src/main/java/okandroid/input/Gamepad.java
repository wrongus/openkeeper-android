package okandroid.input;

import java.util.EnumMap;
import java.util.Map;

/**
 * Turns a game controller into what the game understands. No Android or engine
 * classes in here, so that it can be tested on a PC.
 * <p>
 * All calls come from the game's thread. Sticks are -1 to 1, with x growing to
 * the right and y growing upwards.
 */
public final class Gamepad {

    public enum Button {
        A, B, X, Y, LB, RB, L3, R3, START, SELECT, UP, DOWN, LEFT, RIGHT
    }

    /** The game's keys that a controller needs. */
    public enum Key {
        ESCAPE, SPACE, MAP, NEXT_FIGHT, FORWARD, BACKWARD, STEP_LEFT, STEP_RIGHT, RUN, ATTACK_1, ATTACK_2, ATTACK_3, ATTACK_4
    }

    /** What the controller needs to know about the game. */
    public interface Game {

        TouchGestures.Mode mode();

        /** The level is over, and the game waits for the space key */
        boolean isLevelEnded();
    }

    /** What the controller does. */
    public interface Output {

        /** Moves the pointer, in lengths of the screen's short side */
        void movePointer(float dx, float dy);

        void centerPointer();

        void mouse(int button, boolean pressed);

        void key(Key key, boolean pressed);

        /** Moves the camera over the map, 1 is what a key moves it in a second */
        void scroll(float right, float up);

        /** @param factor over 1 to get closer */
        void zoom(float factor);

        /** @param radians how far to turn to the right */
        void turn(float radians);

        /** Looks around, in the pixels of a mouse */
        void lookAround(float dx, float dy);

        void goToHeart();
    }

    static final float DEAD_ZONE = 0.18f;
    private static final float POINTER_SPEED = 1.25f;
    private static final float STEP_SPEED = 0.22f;
    private static final float SCROLL_SPEED = 2.2f;
    private static final float ZOOM_SPEED = 1.5f;
    private static final float TURN_SPEED = 2f;
    private static final float LOOK_X = 520;
    private static final float LOOK_Y = 330;
    private static final float WALK = 0.35f;
    private static final float TRIGGER = 0.35f;
    private static final Key[] ATTACKS = {Key.ATTACK_1, Key.ATTACK_2, Key.ATTACK_3, Key.ATTACK_4};

    private final Game game;
    private final Output out;
    /** How to let go of what is held, as the game may have moved on since it was pressed */
    private final Map<Button, Runnable> held = new EnumMap<>(Button.class);
    private final Map<Key, Boolean> walking = new EnumMap<>(Key.class);

    private float leftX;
    private float leftY;
    private float rightX;
    private float rightY;
    private float leftTrigger;
    private float rightTrigger;
    private boolean attacking;
    private int attack;
    private TouchGestures.Mode last;

    public Gamepad(Game game, Output out) {
        this.game = game;
        this.out = out;
    }

    /** Whether a position is more than a stick's wear and tear. */
    public static boolean isDeflected(float x, float y) {
        return Math.hypot(x, y) > DEAD_ZONE;
    }

    public void axes(float leftX, float leftY, float rightX, float rightY, float leftTrigger, float rightTrigger) {
        float left = curve(leftX, leftY);
        float right = curve(rightX, rightY);
        this.leftX = leftX * left;
        this.leftY = leftY * left;
        this.rightX = rightX * right;
        this.rightY = rightY * right;
        this.leftTrigger = leftTrigger < 0.08f ? 0 : leftTrigger;
        this.rightTrigger = rightTrigger < 0.08f ? 0 : rightTrigger;
    }

    /** Slow near the middle, to be precise there. */
    private static float curve(float x, float y) {
        float length = (float) Math.hypot(x, y);
        if (length <= DEAD_ZONE) {
            return 0;
        }
        float t = Math.min(1, (length - DEAD_ZONE) / (0.96f - DEAD_ZONE));
        return t * (0.35f + 0.65f * t) / length;
    }

    public void button(Button button, boolean pressed) {
        Runnable release = held.remove(button);
        if (release != null) {
            release.run();
        }
        if (!pressed) {
            return;
        }
        held.put(button, () -> { });
        TouchGestures.Mode mode = game.mode();
        if (button == Button.START) {
            hold(button, Key.ESCAPE);
        } else if (mode == TouchGestures.Mode.POSSESSION) {
            possession(button);
        } else if (button == Button.A) {
            if (game.isLevelEnded()) {
                hold(button, Key.SPACE);
            } else {
                hold(button, TouchGestures.Output.LEFT);
            }
        } else if (button == Button.B) {
            if (mode == TouchGestures.Mode.MENU) {
                hold(button, Key.ESCAPE);
            } else {
                hold(button, TouchGestures.Output.RIGHT);
            }
        } else if (button == Button.Y || button == Button.SELECT) {
            hold(button, Key.MAP);
        } else if (button == Button.R3) {
            out.centerPointer();
        } else if (mode == TouchGestures.Mode.MAP) {
            if (button == Button.X) {
                out.goToHeart();
            } else if (button == Button.L3) {
                hold(button, Key.NEXT_FIGHT);
            }
        }
    }

    private void possession(Button button) {
        switch (button) {
            case A, X -> hold(button, TouchGestures.Output.LEFT);
            case B -> hold(button, TouchGestures.Output.RIGHT);
            case UP -> choose(button, 0);
            case LEFT -> choose(button, 1);
            case DOWN -> choose(button, 2);
            case RIGHT -> choose(button, 3);
            case LB -> choose(button, (attack + 3) % 4);
            case RB -> choose(button, (attack + 1) % 4);
            default -> {
            }
        }
    }

    private void choose(Button button, int index) {
        attack = index;
        hold(button, ATTACKS[index]);
    }

    private void hold(Button button, Key key) {
        out.key(key, true);
        held.put(button, () -> out.key(key, false));
    }

    private void hold(Button button, int mouseButton) {
        out.mouse(mouseButton, true);
        held.put(button, () -> out.mouse(mouseButton, false));
    }

    /** Call every frame. */
    public void tick(float seconds) {
        TouchGestures.Mode mode = game.mode();
        if (mode != last) {
            last = mode;
            attack = 0; // A creature starts with its melee attack
            if (mode != TouchGestures.Mode.POSSESSION) {
                stopWalking();
            }
        }
        if (mode == TouchGestures.Mode.POSSESSION) {
            walk(Key.FORWARD, leftY > WALK * WALK);
            walk(Key.BACKWARD, leftY < -WALK * WALK);
            walk(Key.STEP_LEFT, leftX < -WALK * WALK);
            walk(Key.STEP_RIGHT, leftX > WALK * WALK);
            walk(Key.RUN, leftTrigger > TRIGGER);
            attack(rightTrigger > TRIGGER);
            if (rightX != 0 || rightY != 0) {
                out.lookAround(rightX * LOOK_X * seconds, rightY * LOOK_Y * seconds);
            }
            return;
        }

        float stepX = (held.containsKey(Button.RIGHT) ? 1 : 0) - (held.containsKey(Button.LEFT) ? 1 : 0);
        float stepY = (held.containsKey(Button.UP) ? 1 : 0) - (held.containsKey(Button.DOWN) ? 1 : 0);
        float x = rightX * POINTER_SPEED + stepX * STEP_SPEED;
        float y = rightY * POINTER_SPEED + stepY * STEP_SPEED;
        if (mode == TouchGestures.Mode.MENU) {
            // Nothing to scroll here, so both sticks move the pointer
            x += leftX * POINTER_SPEED;
            y += leftY * POINTER_SPEED;
        } else {
            if (leftX != 0 || leftY != 0) {
                out.scroll(leftX * SCROLL_SPEED * seconds, leftY * SCROLL_SPEED * seconds);
            }
            float zoom = rightTrigger - leftTrigger;
            if (zoom != 0) {
                out.zoom((float) Math.exp(zoom * ZOOM_SPEED * seconds));
            }
            int turn = (held.containsKey(Button.RB) ? 1 : 0) - (held.containsKey(Button.LB) ? 1 : 0);
            if (turn != 0) {
                out.turn(turn * TURN_SPEED * seconds);
            }
        }
        if (x != 0 || y != 0) {
            out.movePointer(x * seconds, y * seconds);
        }
    }

    private void walk(Key key, boolean pressed) {
        if (walking.getOrDefault(key, false) != pressed) {
            walking.put(key, pressed);
            out.key(key, pressed);
        }
    }

    private void attack(boolean pressed) {
        if (attacking != pressed) {
            attacking = pressed;
            out.mouse(TouchGestures.Output.LEFT, pressed);
        }
    }

    private void stopWalking() {
        for (Key key : new Key[]{Key.FORWARD, Key.BACKWARD, Key.STEP_LEFT, Key.STEP_RIGHT, Key.RUN}) {
            walk(key, false);
        }
        attack(false);
    }

    /** The controller is gone, or the app is. */
    public void releaseAll() {
        axes(0, 0, 0, 0, 0, 0);
        for (Button button : Button.values()) {
            button(button, false);
        }
        stopWalking();
    }
}
