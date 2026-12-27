package okandroid.app;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** A slab with cut corners. It sinks in when pressed, and gets a bright rim when a controller or keyboard selects it. */
final class StoneDrawable extends Drawable {

    enum Kind {
        STONE(0xFF4B3E36, 0xFF2A221E, 0xFF7D6A5B, 0xFF0B0807),
        /** The one to press */
        EMBER(0xFFB5321A, 0xFF5C120C, 0xFFFF9A5C, 0xFF240504),
        /** Lies on the wall, for text */
        PANEL(0xE61D1714, 0xE6151110, 0xFF4B3E36, 0xFF0B0807),
        /** Lets the game shine through */
        GLASS(0xC03A2F29, 0xC01B1512, 0xB07D6A5B, 0xC00B0807);

        private final int top;
        private final int bottom;
        private final int light;
        private final int shade;

        Kind(int top, int bottom, int light, int shade) {
            this.top = top;
            this.bottom = bottom;
            this.light = light;
            this.shade = shade;
        }
    }

    private final Kind kind;
    private final float dp;
    private final boolean round;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outline = new Path();
    private final Path rim = new Path();
    private Shader fill;
    private Shader edge;
    private boolean pressed;
    private boolean focused;
    private boolean on;
    private boolean enabled = true;

    StoneDrawable(Kind kind, float density) {
        this(kind, density, false);
    }

    StoneDrawable(Kind kind, float density, boolean round) {
        this.kind = kind;
        this.dp = density;
        this.round = round;
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean p = false;
        boolean f = false;
        boolean o = false;
        boolean e = false;
        for (int s : state) {
            p |= s == android.R.attr.state_pressed;
            f |= s == android.R.attr.state_focused;
            o |= s == android.R.attr.state_checked || s == android.R.attr.state_activated;
            e |= s == android.R.attr.state_enabled;
        }
        if (p == pressed && f == focused && o == on && e == enabled) {
            return false;
        }
        pressed = p;
        focused = f;
        on = o;
        enabled = e;
        shade();
        invalidateSelf();
        return true;
    }

    @Override
    protected void onBoundsChange(Rect b) {
        shape(outline, b, dp);
        shape(rim, b, 4 * dp);
        shade();
    }

    private void shape(Path path, Rect b, float in) {
        path.reset();
        float l = b.left + in;
        float t = b.top + in;
        float r = b.right - in;
        float d = b.bottom - in;
        if (round) {
            path.addOval(l, t, r, d, Path.Direction.CW);
            return;
        }
        float c = Math.min(8 * dp, Math.min(b.width(), b.height()) / 4f) - in * 0.4f;
        path.moveTo(l + c, t);
        path.lineTo(r - c, t);
        path.lineTo(r, t + c);
        path.lineTo(r, d - c);
        path.lineTo(r - c, d);
        path.lineTo(l + c, d);
        path.lineTo(l, d - c);
        path.lineTo(l, t + c);
        path.close();
    }

    private void shade() {
        Rect b = getBounds();
        if (b.isEmpty()) {
            return;
        }
        int top = on ? 0xFFF0C468 : kind.top;
        int bottom = on ? 0xFFB57A26 : kind.bottom;
        int light = on ? 0xFFFFEDB8 : kind.light;
        fill = new LinearGradient(0, b.top, 0, b.bottom, pressed ? bottom : top, pressed ? top : bottom, Shader.TileMode.CLAMP);
        edge = new LinearGradient(0, b.top, 0, b.bottom, pressed ? kind.shade : light, pressed ? light : kind.shade, Shader.TileMode.CLAMP);
    }

    @Override
    public void draw(Canvas canvas) {
        paint.setAlpha(enabled ? 255 : 110);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(fill);
        canvas.drawPath(outline, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f * dp);
        paint.setShader(edge);
        canvas.drawPath(outline, paint);
        paint.setShader(null);
        if (focused) {
            paint.setColor(Look.FLAME);
            paint.setStrokeWidth(3 * dp);
            canvas.drawPath(outline, paint);
        } else if (kind == Kind.EMBER || kind == Kind.GLASS) {
            paint.setColor(Look.GOLD);
            paint.setAlpha(enabled ? kind == Kind.EMBER ? 220 : 130 : 80);
            paint.setStrokeWidth(dp);
            canvas.drawPath(rim, paint);
        }
        paint.setColor(0xFF000000);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
