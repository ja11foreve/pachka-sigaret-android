package app.breath;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/**
 * Thin progress line that follows the tip slot clock smoothly (every frame):
 * fills during the current 15 s slot and restarts on the next slot or stage.
 */
public class TipTimerView extends View {

    private static final long TIP_MS = 15_000L;
    private static final float[] STAGE_BOUNDS = {0f, 0.25f, 0.5f, 0.75f, 1f};

    private long startEl = 0L;
    private long durationMs = 180_000L;
    private boolean running = false;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progress = new Paint(Paint.ANTI_ALIAS_FLAG);

    public TipTimerView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        track.setColor(ContextCompat.getColor(context, R.color.stroke));
        progress.setStyle(Paint.Style.STROKE);
        progress.setStrokeCap(Paint.Cap.ROUND);
        progress.setColor(ContextCompat.getColor(context, R.color.accent));
    }

    public void start(long startElapsedRealtime, long duration) {
        startEl = startElapsedRealtime;
        durationMs = Math.max(1000L, duration);
        running = true;
        invalidate();
    }

    public void stop() {
        running = false;
        invalidate();
    }

    /** Smooth per-frame fraction of the current tip slot (0..1). */
    private float fractionAt(long now) {
        if (startEl <= 0L) return 0f;
        long elapsed = Math.max(0L, now - startEl);
        if (elapsed >= durationMs) return 1f;
        float p = elapsed / (float) durationMs;
        int stage = p < 0.25f ? 0 : (p < 0.5f ? 1 : (p < 0.75f ? 2 : 3));
        long stageStart = Math.round(STAGE_BOUNDS[stage] * durationMs);
        long stageEnd = Math.round(STAGE_BOUNDS[stage + 1] * durationMs);
        long slot = Math.max(0L, elapsed - stageStart) / TIP_MS;
        long slotStart = stageStart + slot * TIP_MS;
        long slotEnd = Math.min(stageEnd, slotStart + TIP_MS);
        long len = Math.max(1L, slotEnd - slotStart);
        return Math.max(0f, Math.min(1f, (elapsed - slotStart) / (float) len));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        long now = SystemClock.elapsedRealtime();
        float fraction = fractionAt(now);
        float sw = Math.max(1.5f, h * 0.66f);
        float y = h / 2f;
        float pad = sw / 2f;
        track.setStrokeWidth(sw);
        progress.setStrokeWidth(sw);
        canvas.drawLine(pad, y, w - pad, y, track);
        if (fraction > 0f) {
            float end = pad + (w - 2f * pad) * fraction;
            canvas.drawLine(pad, y, end, y, progress);
        }
        if (running) {
            if (startEl > 0L && now - startEl < durationMs) {
                postInvalidateOnAnimation();
            } else {
                running = false;
            }
        }
    }
}
