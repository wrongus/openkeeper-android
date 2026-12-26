package okandroid.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;
import com.jme3.cursors.plugins.JmeCursor;
import java.nio.IntBuffer;
import java.util.IdentityHashMap;
import java.util.Map;
import okandroid.input.GestureMouseInput;

/** Draws the game's own mouse cursor while a controller is in use. */
@SuppressLint("ViewConstructor")
final class PointerView extends View {

    private final GestureMouseInput input;
    private final Map<JmeCursor, Bitmap[]> pictures = new IdentityHashMap<>();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF place = new RectF();
    private final Path arrow = new Path();
    private JmeCursor shown;
    private long since;

    PointerView(Context context, GestureMouseInput input) {
        super(context);
        this.input = input;
        float[] outline = {0, 0, 0, 24, 6, 19, 10, 28, 14, 26, 10, 17, 18, 17};
        arrow.moveTo(0, 0);
        for (int i = 2; i < outline.length; i += 2) {
            arrow.lineTo(outline[i], outline[i + 1]);
        }
        arrow.close();
        setWillNotDraw(false);
    }

    /** The engine keeps the rows of a cursor from the bottom up, all pictures of an animation in a row. */
    static Bitmap[] pictures(JmeCursor cursor) {
        int w = cursor.getWidth();
        int h = cursor.getHeight();
        IntBuffer data = cursor.getImagesData();
        Bitmap[] all = new Bitmap[Math.max(1, cursor.getNumImages())];
        int[] pixels = new int[w * h];
        for (int i = 0; i < all.length; i++) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    pixels[(h - 1 - y) * w + x] = data.get(i * w * h + y * w + x);
                }
            }
            all[i] = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
        }
        return all;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!input.isPointerShown()) {
            return;
        }
        float scale = (float) getHeight() / input.getScreenHeight();
        float x = input.getPointerX() * (float) getWidth() / input.getScreenWidth();
        float y = getHeight() - input.getPointerY() * scale;
        JmeCursor cursor = input.getCursor();
        if (cursor == null) {
            canvas.save();
            canvas.translate(x, y);
            canvas.scale(scale, scale);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFE8C36A);
            canvas.drawPath(arrow, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f);
            paint.setColor(0xFF000000);
            canvas.drawPath(arrow, paint);
            canvas.restore();
        } else {
            long now = SystemClock.uptimeMillis();
            if (cursor != shown) {
                shown = cursor;
                since = now;
            }
            Bitmap[] all = pictures.computeIfAbsent(cursor, PointerView::pictures);
            int delay = cursor.getImagesDelay() == null ? 100 : Math.max(10, cursor.getImagesDelay().get(0));
            Bitmap picture = all[(int) ((now - since) / delay % all.length)];
            float left = x - cursor.getXHotSpot() * scale;
            float top = y - (cursor.getHeight() - cursor.getYHotSpot()) * scale;
            place.set(left, top, left + picture.getWidth() * scale, top + picture.getHeight() * scale);
            paint.setColor(0xFF000000);
            canvas.drawBitmap(picture, null, place, paint);
        }
        postInvalidateOnAnimation();
    }
}
