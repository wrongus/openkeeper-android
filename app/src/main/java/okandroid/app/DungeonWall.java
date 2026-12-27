package okandroid.app;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import java.util.Random;

/** A wall of rough blocks that gets lost in the dark further down. */
final class DungeonWall extends Drawable {

    private static final int ROWS = 6;
    private static final int ROW = 46;
    private static final int WIDTH = 480;

    private final float dp;
    private final Paint stones = new Paint();
    private final Paint dark = new Paint();

    DungeonWall(float density) {
        dp = density;
        stones.setShader(new BitmapShader(tile(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
    }

    /** One piece of the wall, whose sides fit each other */
    private Bitmap tile() {
        Bitmap bitmap = Bitmap.createBitmap(Math.round(WIDTH * dp), Math.round(ROWS * ROW * dp), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(0xFF0A0706);
        canvas.scale(bitmap.getWidth() / (float) WIDTH, bitmap.getHeight() / (float) (ROWS * ROW));
        Random random = new Random(1999);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int row = 0; row < ROWS; row++) {
            // Uneven blocks that add up to the width
            float[] widths = new float[5];
            float sum = 0;
            for (int i = 0; i < widths.length; i++) {
                sum += widths[i] = 70 + random.nextInt(55);
            }
            float x = row % 2 * -40 - random.nextInt(20);
            for (float w : widths) {
                w *= WIDTH / sum;
                long seed = random.nextLong();
                block(canvas, paint, new Random(seed), x, row * ROW, w);
                if (x < 0) {
                    block(canvas, paint, new Random(seed), x + WIDTH, row * ROW, w);
                }
                x += w;
            }
        }
        return bitmap;
    }

    private static void block(Canvas canvas, Paint paint, Random random, float x, float y, float w) {
        float l = x + 1.5f;
        float t = y + 1.5f;
        float r = x + w - 1.5f;
        float b = y + ROW - 1.5f;
        Path path = new Path();
        path.moveTo(l + 3 + random.nextFloat() * 4, t + random.nextFloat() * 2);
        path.lineTo((l + r) / 2, t + random.nextFloat() * 2);
        path.lineTo(r - 3 - random.nextFloat() * 4, t + random.nextFloat() * 2);
        path.lineTo(r - random.nextFloat() * 2, t + 3 + random.nextFloat() * 4);
        path.lineTo(r - random.nextFloat() * 2, b - 3 - random.nextFloat() * 4);
        path.lineTo(r - 3 - random.nextFloat() * 4, b - random.nextFloat() * 2);
        path.lineTo((l + r) / 2, b - random.nextFloat() * 2);
        path.lineTo(l + 3 + random.nextFloat() * 4, b - random.nextFloat() * 2);
        path.lineTo(l + random.nextFloat() * 2, b - 3 - random.nextFloat() * 4);
        path.lineTo(l + random.nextFloat() * 2, t + 3 + random.nextFloat() * 4);
        path.close();

        int v = 34 + random.nextInt(24);
        paint.setColor(0xFF000000); // Its opacity counts even with a shader
        int top = 0xFF000000 | (v + 14) << 16 | (v + 3) << 8 | v - 4;
        int bottom = 0xFF000000 | v - 8 << 16 | v - 15 << 8 | v - 19;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, t, 0, b, top, bottom, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);

        canvas.save();
        canvas.clipPath(path);
        for (int i = 0; i < 26; i++) { // Pits and grains
            paint.setColor(random.nextBoolean() ? 0x26000000 : 0x14FFE0B8);
            canvas.drawCircle(l + random.nextFloat() * (r - l), t + random.nextFloat() * (b - t), 0.6f + random.nextFloat() * 2.2f, paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        if (random.nextInt(3) == 0) { // A crack
            Path crack = new Path();
            float cx = l + (r - l) * (0.2f + random.nextFloat() * 0.6f);
            float cy = t;
            crack.moveTo(cx, cy);
            for (int i = 0; i < 4; i++) {
                cx += random.nextFloat() * 12 - 6;
                cy += 5 + random.nextFloat() * 5;
                crack.lineTo(cx, cy);
            }
            paint.setStrokeWidth(1.1f);
            paint.setColor(0x90080504);
            canvas.drawPath(crack, paint);
        }
        canvas.restore();
        paint.setStrokeWidth(1.4f);
        paint.setColor(0xFF000000);
        paint.setShader(new LinearGradient(0, t, 0, b, 0x70B79A7C, 0xB0000000, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        dark.setShader(new LinearGradient(0, bounds.top, 0, bounds.top + 460 * dp, 0x30100A08, 0xD8100A08, Shader.TileMode.CLAMP));
    }

    @Override
    public void draw(Canvas canvas) {
        canvas.drawRect(getBounds(), stones);
        canvas.drawRect(getBounds(), dark);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
