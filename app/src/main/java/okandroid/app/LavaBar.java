package okandroid.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/** Progress as lava that fills a groove. */
final class LavaBar extends View {

    private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix flow = new Matrix();
    private final Shader lava;
    private int percent = -1;

    LavaBar(Context context) {
        super(context);
        dp = context.getResources().getDisplayMetrics().density;
        lava = new LinearGradient(0, 0, 60 * dp, 0, new int[]{0xFFC4300E, 0xFFFF8A22, 0xFFFFD066}, null,
                Shader.TileMode.MIRROR);
    }

    /** @param percent under 0 if nobody knows */
    void setPercent(int percent) {
        this.percent = Math.min(100, percent);
        invalidate();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.ProgressBar");
        if (percent >= 0) {
            info.setRangeInfo(new AccessibilityNodeInfo.RangeInfo(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0, 100, percent));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float r = h / 2;
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF0A0706);
        canvas.drawRoundRect(0, 0, w, h, r, r, paint);
        boolean alive = ValueAnimator.areAnimatorsEnabled();
        float time = alive ? SystemClock.uptimeMillis() % 100_000 / 1000f : 0;
        flow.setTranslate(time * 45 * dp % (120 * dp), 0);
        lava.setLocalMatrix(flow);
        paint.setShader(lava);
        float in = 3 * dp;
        float room = w - 2 * in;
        float from = in;
        float to = in + room * percent / 100f;
        if (percent < 0) {
            float at = (float) (0.5 + 0.5 * Math.sin(time * 1.8));
            from = in + room * 0.7f * at;
            to = from + room * 0.3f;
        }
        if (to > from) {
            canvas.drawRoundRect(from, in, Math.max(to, from + h - 2 * in), h - in, r, r, paint);
        }
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp);
        paint.setColor(Look.GOLD_DARK);
        canvas.drawRoundRect(dp / 2, dp / 2, w - dp / 2, h - dp / 2, r, r, paint);
        if (alive && isShown()) {
            postInvalidateDelayed(33);
        }
    }
}
