package app.breath;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/**
 * Craving wave: a bell-shaped curve (rises, peaks, fades) with an animated cat
 * that walks along it as the 3-minute "urge surfing" pause runs.
 */
public class CravingWaveView extends View {

    private static final int[] CAT_FRAME_IDS = {
            R.drawable.cat_walk_01, R.drawable.cat_walk_02, R.drawable.cat_walk_03,
            R.drawable.cat_walk_04, R.drawable.cat_walk_05, R.drawable.cat_walk_06,
            R.drawable.cat_walk_07
    };
    private static final long FRAME_MS = 110L; // ~9 fps walk cycle

    private long startedAt = 0L;
    private long durationMs = 180_000L;
    private boolean running = false;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint catPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path curve = new Path();
    private final Path area = new Path();
    private final RectF catRect = new RectF();
    private Bitmap[] frames;

    private final float density;
    private final int accent;
    private final int strokeColor;

    public CravingWaveView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        density = context.getResources().getDisplayMetrics().density;
        accent = ContextCompat.getColor(context, R.color.accent);
        strokeColor = ContextCompat.getColor(context, R.color.stroke);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
    }

    public void start(long startElapsedRealtime, long duration) {
        startedAt = startElapsedRealtime;
        durationMs = Math.max(1000L, duration);
        running = true;
        invalidate();
    }

    public void stop() {
        running = false;
        invalidate();
    }

    private float progress() {
        if (startedAt <= 0L) return 0f;
        long elapsed = SystemClock.elapsedRealtime() - startedAt;
        if (elapsed <= 0L) return 0f;
        if (elapsed >= durationMs) return 1f;
        return elapsed / (float) durationMs;
    }

    /** 0..1 wave height at horizontal position x (0..1): symmetric bell, apex exactly at the center. */
    private static float waveHeight(float x) {
        if (x <= 0f || x >= 1f) return 0f;
        double v = Math.sin(Math.PI * x);
        return (float) Math.max(0.0, Math.min(1.0, v));
    }

    private static int withAlpha(int color, int alpha) {
        if (alpha < 0) alpha = 0;
        if (alpha > 255) alpha = 255;
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private void ensureFrames() {
        if (frames != null) return;
        Resources res = getResources();
        Bitmap[] loaded = new Bitmap[CAT_FRAME_IDS.length];
        for (int i = 0; i < CAT_FRAME_IDS.length; i++) {
            Bitmap b = BitmapFactory.decodeResource(res, CAT_FRAME_IDS[i]);
            if (b == null) return; // keep null -> dot fallback
            loaded[i] = b;
        }
        frames = loaded;
    }

    private void buildPath(float left, float right, float baseline, float amplitude) {
        curve.reset();
        area.reset();
        int steps = 80;
        curve.moveTo(left, baseline);
        area.moveTo(left, baseline);
        for (int i = 0; i <= steps; i++) {
            float x = i / (float) steps;
            float px = left + (right - left) * x;
            float py = baseline - amplitude * waveHeight(x);
            curve.lineTo(px, py);
            area.lineTo(px, py);
        }
        area.lineTo(right, baseline);
        area.close();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float pad = Math.max(18f * density, w * 0.07f);
        float left = pad;
        float right = w - pad;
        float baseline = h * 0.86f;
        // Keep room above the apex for the cat's head (no overlap with the plan row).
        float catH = Math.min(58f * density, h * 0.26f);
        float amplitude = Math.max(20f * density,
                Math.min(h * 0.68f, baseline - catH - 8f * density));

        // baseline axis
        line.setStrokeWidth(1f * density);
        line.setColor(withAlpha(strokeColor, 150));
        canvas.drawLine(left, baseline, right, baseline, line);

        // whole curve, faint
        buildPath(left, right, baseline, amplitude);
        line.setStrokeWidth(1.4f * density);
        line.setColor(withAlpha(accent, 46));
        canvas.drawPath(curve, line);

        float p = progress();
        float cursorX = left + (right - left) * p;
        float cursorY = baseline - amplitude * waveHeight(p);

        // bright part up to the cursor
        canvas.save();
        canvas.clipRect(left - 2f, 0f, cursorX, h);
        fill.setShader(new LinearGradient(0f, baseline - amplitude, 0f, baseline,
                new int[]{withAlpha(accent, 84), withAlpha(accent, 6)},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(area, fill);
        fill.setShader(null);
        line.setStrokeWidth(2.2f * density);
        line.setColor(withAlpha(accent, 210));
        canvas.drawPath(curve, line);
        canvas.restore();

        ensureFrames();
        if (frames != null && frames.length > 0) {
            // The cat walks along the wave: paws on the curve, slight tilt by the slope.
            float catW = catH * frames[0].getWidth() / (float) frames[0].getHeight();
            float cx = Math.max(catW * 0.5f + 2f * density,
                    Math.min(w - catW * 0.5f - 2f * density, cursorX));

            float glowR = catW * 0.95f;
            glow.setShader(new RadialGradient(cx, cursorY, glowR,
                    new int[]{withAlpha(accent, 80), withAlpha(accent, 22), withAlpha(accent, 0)},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cursorY, glowR, glow);
            glow.setShader(null);

            float slope = (float) (-amplitude * Math.PI * Math.cos(Math.PI * p)
                    / Math.max(1f, right - left));
            float tilt = Math.max(-11f, Math.min(11f,
                    (float) Math.toDegrees(Math.atan(slope)) * 0.26f));
            int fi = 0;
            if (running && startedAt > 0L) {
                long el = Math.max(0L, SystemClock.elapsedRealtime() - startedAt);
                fi = (int) ((el / FRAME_MS) % frames.length);
            }
            Bitmap bmp = frames[fi];
            catRect.set(cx - catW * 0.5f, cursorY - catH + 2f * density,
                    cx + catW * 0.5f, cursorY + 2f * density);
            canvas.save();
            canvas.rotate(tilt, cx, cursorY);
            canvas.drawBitmap(bmp, null, catRect, catPaint);
            canvas.restore();
        } else {
            // fallback: glow + dot
            float glowR = 22f * density;
            glow.setShader(new RadialGradient(cursorX, cursorY, glowR,
                    new int[]{withAlpha(accent, 120), withAlpha(accent, 36), withAlpha(accent, 0)},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(cursorX, cursorY, glowR, glow);
            glow.setShader(null);
            dot.setColor(withAlpha(accent, 235));
            canvas.drawCircle(cursorX, cursorY, 4.6f * density, dot);
            line.setStrokeWidth(1.2f * density);
            line.setColor(withAlpha(accent, 110));
            canvas.drawLine(cursorX, cursorY + 9f * density, cursorX, baseline, line);
        }

        if (running) postInvalidateOnAnimation();
    }
}
