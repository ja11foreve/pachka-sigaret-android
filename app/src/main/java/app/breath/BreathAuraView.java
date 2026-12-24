package app.breath;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/**
 * Very soft full-screen aura behind the breathing screen: mint on inhale/hold,
 * warm sand on exhale/pause, slowly breathing with the circle.
 */
public class BreathAuraView extends View {
    private static final double SCALE_EMPTY = 0.55;
    private static final double SCALE_FULL = 1.0;

    private boolean breathing = false;
    private long startedAt = 0L;
    private int inSec = 4;
    private int holdSec = 4;
    private int outSec = 6;
    private int gapSec = 0;
    private float centerBias = 0.34f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int mintColor;
    private final int sandColor;

    public BreathAuraView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mintColor = ContextCompat.getColor(context, R.color.accent_cool);
        sandColor = ContextCompat.getColor(context, R.color.accent);
    }

    public void setCenterBias(float yFraction) {
        centerBias = yFraction;
        invalidate();
    }

    public void setTimeline(boolean breathing, long startedAt,
                            int inSec, int holdSec, int outSec, int gapSec) {
        if (this.breathing == breathing && this.startedAt == startedAt
                && this.inSec == inSec && this.holdSec == holdSec
                && this.outSec == outSec && this.gapSec == gapSec) {
            return;
        }
        this.breathing = breathing;
        this.startedAt = startedAt;
        this.inSec = inSec;
        this.holdSec = holdSec;
        this.outSec = outSec;
        this.gapSec = gapSec;
        invalidate();
    }

    private static double smooth(double u) {
        if (u < 0) u = 0;
        if (u > 1) u = 1;
        return u * u * (3.0 - 2.0 * u);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((Math.max(0, Math.min(255, alpha))) << 24);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        double scale = 0.42;
        boolean active = breathing && startedAt > 0;
        if (active) {
            int cycle = Math.max(1, inSec + holdSec + outSec + gapSec);
            double phase = ((SystemClock.elapsedRealtime() - startedAt) / 1000.0) % cycle;
            double in = Math.max(0.01, inSec);
            double holdEnd = in + holdSec;
            double outEnd = holdEnd + outSec;
            if (phase < in) {
                scale = SCALE_EMPTY + (SCALE_FULL - SCALE_EMPTY) * smooth(phase / in);
            } else if (phase < holdEnd) {
                scale = SCALE_FULL;
            } else if (phase < outEnd) {
                scale = SCALE_FULL - (SCALE_FULL - SCALE_EMPTY) * smooth((phase - holdEnd) / outSec);
            } else {
                scale = SCALE_EMPTY;
            }
            postInvalidateOnAnimation();
        }
        float fill = active
                ? (float) Math.max(0.0, Math.min(1.0, (scale - SCALE_EMPTY) / (SCALE_FULL - SCALE_EMPTY)))
                : 0f;
        float cx = w / 2f;
        float cy = h * centerBias;
        float base = Math.min(w, h);
        int mintA = active ? (int) Math.round(11 + 15 * fill) : 9;
        drawGlow(canvas, cx + w * 0.07f, cy + h * 0.015f, base * (0.62f + 0.12f * fill),
                mintColor, mintA);
        int sandA = active ? (int) Math.round(7 + 11 * (1f - fill)) : 6;
        drawGlow(canvas, cx - w * 0.12f, cy + h * 0.14f, base * (0.62f + 0.10f * (1f - fill)),
                sandColor, sandA);
        paint.setShader(null);
    }

    private void drawGlow(Canvas canvas, float x, float y, float r, int color, int alpha) {
        if (alpha <= 0 || r <= 0) return;
        int mid = Math.max(1, alpha * 45 / 100);
        paint.setShader(new RadialGradient(x, y, r,
                new int[]{withAlpha(color, alpha), withAlpha(color, mid), withAlpha(color, 0)},
                new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, r, paint);
        paint.setShader(null);
    }
}
