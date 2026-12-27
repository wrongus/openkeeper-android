package okandroid.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;

/** The app's name between two torches, whose light falls on the wall around. */
final class TorchView extends View {

    private static final String NAME = "OpenKeeper";
    private static final int[] FLAMES = {0xFFC0300E, 0xFFFF741A, 0xFFFFBE45, 0xFFFFF1C4};
    private static final float[] SIZES = {1, 0.78f, 0.55f, 0.3f};
    private static final int REACH = 250;

    private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Bitmap light;
    private final RectF lit = new RectF();
    private final Paint name = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Matrix toScreen = new Matrix();
    private final Rect seen = new Rect();
    private final Bitmap[] pictures = new Bitmap[2];

    TorchView(Context context) {
        super(context);
        dp = context.getResources().getDisplayMetrics().density;
        // A small picture that gets blown up: a soft light needs no detail, and this is easy on the graphics chip
        light = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        Paint soft = new Paint();
        soft.setDither(true);
        soft.setShader(new RadialGradient(64, 64, 64, new int[]{0xA8FF9A3C, 0x70E0662A, 0x30A03C18, 0x00702810},
                new float[]{0, 0.22f, 0.55f, 1}, Shader.TileMode.CLAMP));
        new Canvas(light).drawRect(0, 0, 128, 128, soft);
        name.setTypeface(Look.title(context));
        name.setTextAlign(Paint.Align.CENTER);
        setContentDescription(NAME);
        setAccessibilityHeading(true);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        float size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 60, getResources().getDisplayMetrics());
        name.setTextSize(size);
        float room = Math.min(w - 124 * dp, 420 * dp);
        size *= Math.min(1, room / name.measureText(NAME));
        name.setTextSize(size);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        boolean alive = ValueAnimator.areAnimatorsEnabled();
        float time = alive ? SystemClock.uptimeMillis() % 1_000_000 / 1000f : 0.4f;
        float middle = getWidth() / 2f;
        float apart = Math.min(middle - 32 * dp, 250 * dp);
        float bowl = getHeight() * 0.6f;
        for (int side = -1; side <= 1; side += 2) {
            torch(canvas, side < 0 ? 0 : 1, middle + side * apart, bowl, time + side * 7.3f);
        }

        float base = getHeight() * 0.6f + name.getTextSize() * 0.22f;
        name.setShader(null);
        name.setColor(0xE0050302);
        canvas.drawText(NAME, middle, base + 3 * dp, name);
        float top = base - name.getTextSize() * 0.75f;
        name.setShader(new LinearGradient(0, top, 0, base + name.getTextSize() * 0.2f,
                new int[]{0xFFFFE9AE, 0xFFE9A93B, 0xFFA8431A}, null, Shader.TileMode.CLAMP));
        canvas.drawText(NAME, middle, base, name);
        if (alive && isShown() && getGlobalVisibleRect(seen)) { // Scrolling back draws it again
            postInvalidateDelayed(33);
        }
    }

    private void torch(Canvas canvas, int number, float x, float y, float time) {
        double t = time;
        float flicker = (float) (0.84 + 0.07 * Math.sin(t * 9.1) + 0.05 * Math.sin(t * 15.7 + 1) + 0.04 * Math.sin(t * 27.3 + 2));
        float reach = REACH * dp * (0.9f + 0.12f * flicker);
        lit.set(x - reach, y - 26 * dp - reach, x + reach, y - 26 * dp + reach);
        glow.setAlpha(Math.round(255 * flicker));
        canvas.drawBitmap(light, null, lit, glow);

        // Graphics chips draw such shapes with rough edges, so the torch gets painted into a picture first
        int half = Math.round(34 * dp);
        int above = Math.round(100 * dp);
        Bitmap picture = pictures[number];
        if (picture == null) {
            picture = pictures[number] = Bitmap.createBitmap(2 * half, above + Math.round(58 * dp), Bitmap.Config.ARGB_8888);
        }
        picture.eraseColor(0);
        paintTorch(new Canvas(picture), half, above, t);
        canvas.drawBitmap(picture, Math.round(x) - half, Math.round(y) - above, null);
    }

    private void paintTorch(Canvas canvas, float x, float y, double t) {
        toScreen.setScale(dp, dp);
        toScreen.postTranslate(x, y);
        paint.setStyle(Paint.Style.FILL);
        // Sparks
        for (int i = 0; i < 4; i++) {
            float life = (float) ((t * 0.45 + i * 0.27 + 10) % 1);
            paint.setColor(0xFFFFA63A);
            paint.setAlpha(Math.round(220 * (1 - life)));
            canvas.drawCircle(x + dp * (float) (Math.sin(t * 1.7 + i * 2.1) * 9 * life + (i - 1.5f) * 4), y - dp * (40 + life * 46),
                    dp * 1.3f * (1.2f - life), paint);
        }
        for (int i = 0; i < FLAMES.length; i++) {
            float h = (float) (62 * SIZES[i] * (1 + 0.09 * Math.sin(t * 8.3 + i * 1.3) + 0.05 * Math.sin(t * 19 + i)));
            float w = 15 * SIZES[i];
            float sway = (float) (4.5 * SIZES[i] * Math.sin(t * 4.1 + i * 0.5) + 2 * Math.sin(t * 11 + i));
            path.reset();
            path.moveTo(-w * 0.7f, 0);
            path.cubicTo(-w * 1.7f, -h * 0.3f, -w * 0.9f + sway * 0.3f, -h * 0.48f, -w * 0.75f + sway * 0.7f, -h * 0.72f);
            path.cubicTo(-w * 0.35f + sway * 0.4f, -h * 0.6f, -w * 0.25f + sway * 0.4f, -h * 0.55f, -w * 0.1f + sway * 0.4f, -h * 0.5f);
            path.cubicTo(w * 0.1f + sway * 0.6f, -h * 0.68f, w * 0.2f + sway, -h * 0.8f, w * 0.1f + sway * 1.4f, -h);
            path.cubicTo(w * 0.6f + sway * 0.7f, -h * 0.68f, w * 1.9f, -h * 0.35f, w * 0.7f, 0);
            path.close();
            paint.setColor(FLAMES[i]);
            paint.setAlpha(i == 0 ? 215 : 240);
            canvas.drawPath(place(path), paint);
        }
        // An iron bowl on a spike
        paint.setColor(0xFF171210);
        quad(canvas, 19, 1, 12, 13);
        quad(canvas, 6, 15, 4, 44);
        quad(canvas, 4, 44, 0, 54);
        paint.setColor(Look.GOLD_DARK);
        quad(canvas, 9, 12, 7, 17);
        paint.setColor(Look.GOLD);
        quad(canvas, 20, -3, 20, 2);
        quad(canvas, 6, 28, 6, 31);
        paint.setColor(0xFFFFE2A0);
        quad(canvas, 20, -3, 20, -2);
    }

    private Path place(Path shape) {
        shape.transform(toScreen);
        return shape;
    }

    private void quad(Canvas canvas, float half, float top, float halfBelow, float bottom) {
        path.reset();
        path.moveTo(-half, top);
        path.lineTo(half, top);
        path.lineTo(halfBelow, bottom);
        path.lineTo(-halfBelow, bottom);
        path.close();
        canvas.drawPath(place(path), paint);
    }

    @Override
    protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        invalidate();
    }
}
