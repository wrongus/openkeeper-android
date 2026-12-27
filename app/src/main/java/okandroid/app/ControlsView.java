package okandroid.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.jme3.input.KeyInput;
import okandroid.input.GestureMouseInput;
import okandroid.input.TouchGestures;
import toniarts.openkeeper.view.Portrait;
import toniarts.openkeeper.view.TouchBridge;

/** The buttons drawn over the game. Touches that miss them go to the game. */
@SuppressLint({"ViewConstructor", "ClickableViewAccessibility"})
final class ControlsView extends FrameLayout {

    /** How much of the screen the minimap takes at the bottom when inside a creature, in the game's pixels */
    private static final int MINIMAP = 220;

    private final GestureMouseInput input;
    private final TouchBridge bridge;
    private final LinearLayout map;
    private final TextView drag;
    private final TextView cancel;
    private final FrameLayout possession;
    private final Stick stick;
    private final TextView debriefing;
    private final PointerView pointer;
    private boolean dragSelects;

    /** @param shortSide how many of the game's pixels the screen's short side has */
    ControlsView(Context context, GestureMouseInput input, TouchBridge bridge, int shortSide) {
        super(context);
        this.input = input;
        this.bridge = bridge;
        pointer = new PointerView(context, input);
        boolean portrait = Portrait.isOn();
        // Upright there is no room for the stick and the attacks side by side, so they sit low, for the thumbs
        int side = portrait ? Gravity.BOTTOM : Gravity.CENTER_VERTICAL;
        DisplayMetrics screen = getResources().getDisplayMetrics();
        int below = portrait ? MINIMAP * Math.min(screen.widthPixels, screen.heightPixels) / shortSide + dp(8) : 0;

        map = new LinearLayout(context);
        map.setOrientation(LinearLayout.VERTICAL);
        drag = button("Move", StoneDrawable.Kind.GLASS);
        drag.setOnClickListener(v -> {
            dragSelects = !dragSelects;
            bridge.setDragSelects(dragSelects);
            drag.setText(dragSelects ? "Dig" : "Move");
            light(drag, dragSelects);
        });
        drag.setContentDescription("Switch one finger between moving the map and marking tiles to dig");
        cancel = button("Cancel", StoneDrawable.Kind.GLASS);
        cancel.setOnClickListener(v -> {
            input.postButton(TouchGestures.Output.RIGHT, true);
            input.postButton(TouchGestures.Output.RIGHT, false);
        });
        map.addView(drag, spaced(68, 46));
        map.addView(cancel, spaced(68, 46));
        addView(map, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.CENTER_VERTICAL));

        possession = new FrameLayout(context);
        stick = new Stick(context);
        LayoutParams stickPlace = new LayoutParams(dp(150), dp(150), Gravity.START | side);
        stickPlace.leftMargin = dp(20);
        stickPlace.bottomMargin = below;
        possession.addView(stick, stickPlace);

        LinearLayout right = new LinearLayout(context);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        TextView leave = button("Leave", StoneDrawable.Kind.GLASS);
        leave.setOnClickListener(v -> {
            input.postButton(TouchGestures.Output.RIGHT, true);
            input.postButton(TouchGestures.Output.RIGHT, false);
        });
        right.addView(leave, spaced(72, 44));
        LinearLayout actions = new LinearLayout(context);
        int[] keys = {KeyInput.KEY_1, KeyInput.KEY_2, KeyInput.KEY_3, KeyInput.KEY_4};
        String[] names = {"Fight", "Spell 1", "Spell 2", "Spell 3"};
        for (int i = 0; i < keys.length; i++) {
            int key = keys[i];
            TextView action = button(names[i], StoneDrawable.Kind.GLASS);
            action.setOnClickListener(v -> input.postKeyPress(key));
            actions.addView(action, spaced(66, 44));
        }
        // Without this it gets only as wide as the attack button, and the spells end up off the screen
        right.addView(actions, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        TextView attack = button("Attack", StoneDrawable.Kind.EMBER);
        attack.setBackground(new StoneDrawable(StoneDrawable.Kind.EMBER, getResources().getDisplayMetrics().density, true));
        attack.setTextSize(21);
        attack.setOnTouchListener((v, e) -> {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                input.postButton(TouchGestures.Output.LEFT, true);
                attack.setPressed(true);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                input.postButton(TouchGestures.Output.LEFT, false);
                attack.setPressed(false);
            }
            return true;
        });
        LinearLayout.LayoutParams attackPlace = spaced(92, 92);
        if (portrait) {
            attackPlace.topMargin = dp(65); // The attacks go above the stick
        }
        right.addView(attack, attackPlace);
        LayoutParams rightPlace = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END | side);
        rightPlace.bottomMargin = below;
        possession.addView(right, rightPlace);
        addView(possession, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        debriefing = button("Debriefing", StoneDrawable.Kind.EMBER);
        debriefing.setTextSize(21);
        debriefing.setOnClickListener(v -> input.postKeyPress(KeyInput.KEY_SPACE));
        LayoutParams debriefingPlace = new LayoutParams(dp(180), dp(56), Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        debriefingPlace.bottomMargin = dp(72);
        addView(debriefing, debriefingPlace);
        addView(pointer, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        map.setVisibility(GONE);
        possession.setVisibility(GONE);
        debriefing.setVisibility(GONE);
    }

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            refresh();
            postDelayed(this, 150);
        }
    };

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        post(poll);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(poll);
        super.onDetachedFromWindow();
    }

    private void refresh() {
        TouchGestures.Mode mode = bridge.getLastMode();
        boolean pad = input.isPadInUse();
        map.setVisibility(mode == TouchGestures.Mode.MAP && !pad ? VISIBLE : GONE);
        if (input.isPointerShown()) {
            pointer.invalidate(); // It keeps itself going from there
        }
        cancel.setVisibility(bridge.isToolActive() ? VISIBLE : INVISIBLE);
        if ((mode != TouchGestures.Mode.POSSESSION || pad) && possession.getVisibility() == VISIBLE) {
            stick.release();
        }
        debriefing.setVisibility(bridge.isLevelEnded() ? VISIBLE : GONE);
        debriefing.setText(pad ? "Debriefing (A)" : "Debriefing");
        possession.setVisibility(mode == TouchGestures.Mode.POSSESSION && !pad ? VISIBLE : GONE);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private LinearLayout.LayoutParams spaced(int width, int height) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(width), dp(height));
        p.setMargins(dp(5), dp(5), dp(5), dp(5));
        return p;
    }

    private TextView button(String label, StoneDrawable.Kind kind) {
        TextView view = new TextView(getContext());
        view.setText(label);
        view.setTextSize(17);
        view.setTypeface(Look.title(getContext()));
        view.setGravity(Gravity.CENTER);
        view.setBackground(new StoneDrawable(kind, getResources().getDisplayMetrics().density));
        light(view, false);
        return view;
    }

    private void light(TextView view, boolean on) {
        view.setActivated(on);
        view.setTextColor(on ? Look.ROCK : 0xFFFFE3A6);
        view.setShadowLayer(on ? 0 : dp(2), 0, dp(1), 0xE0000000);
    }

    /** Walks the possessed creature: the W, A, S and D keys, and Shift at the rim to run. */
    private final class Stick extends View {

        private static final int[] KEYS = {KeyInput.KEY_W, KeyInput.KEY_S, KeyInput.KEY_A, KeyInput.KEY_D, KeyInput.KEY_LSHIFT};
        private final boolean[] down = new boolean[KEYS.length];
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float x;
        private float y;

        Stick(Context context) {
            super(context);
            setContentDescription("Walk");
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    float r = getWidth() / 2f;
                    x = (e.getX() - r) / r;
                    y = (e.getY() - r) / r;
                    float length = (float) Math.hypot(x, y);
                    if (length > 1) {
                        x /= length;
                        y /= length;
                    }
                    // Eight directions, so pressing slightly off an axis still walks straight
                    boolean moving = length > 0.25f;
                    float rest = Math.min(1, length) * 0.38f;
                    set(0, moving && y < -rest);
                    set(1, moving && y > rest);
                    set(2, moving && x < -rest);
                    set(3, moving && x > rest);
                    set(4, length > 0.95f);
                    invalidate();
                }
                case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> release();
                default -> {
                }
            }
            return true;
        }

        void release() {
            x = 0;
            y = 0;
            for (int i = 0; i < KEYS.length; i++) {
                set(i, false);
            }
            invalidate();
        }

        private void set(int i, boolean pressed) {
            if (down[i] != pressed) {
                down[i] = pressed;
                input.postKey(KEYS[i], pressed);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float r = getWidth() / 2f;
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x80140F0C);
            canvas.drawCircle(r, r, r - dp(2), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(7));
            paint.setColor(0xC03A2F29);
            canvas.drawCircle(r, r, r - dp(5), paint);
            paint.setStrokeWidth(dp(1));
            paint.setColor(down[4] ? Look.FLAME : Look.GOLD);
            canvas.drawCircle(r, r, r - dp(1), paint);
            canvas.drawCircle(r, r, r - dp(9), paint);
            // An ember to push around, that glows up when running
            float cx = r + x * r * 0.6f;
            float cy = r + y * r * 0.6f;
            float size = r * 0.33f;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(cx, cy - size * 0.35f, size * 1.35f,
                    down[4] ? new int[]{0xFFFFF1C4, 0xFFFFA036, 0xFFB5321A} : new int[]{0xFFFFB04A, 0xFFB5321A, 0xFF4A0E08}, null, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, size, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.5f));
            paint.setColor(Look.GOLD);
            canvas.drawCircle(cx, cy, size, paint);
        }
    }
}
