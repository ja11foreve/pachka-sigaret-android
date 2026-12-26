package app.breath;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/**
 * Breathing circle. Radius follows the phase; colour follows fill:
 * empty (after exhale) = warm sand, full (end of inhale + hold) = mint teal.
 */
public class BreathView extends View {

    private static final double SCALE_EMPTY = 0.55;
    private static final double SCALE_FULL = 1.0;

    private static final int MALA_DOTS = 12;

    private boolean breathing = false;
    private long startedAt = 0L;
    private int inSec = 4;
    private int holdSec = 4;
    private int outSec = 6;
    private int gapSec = 0;
    private int bottomReserve = 0;
    private boolean malaEnabled = false;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint smokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint organFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint organLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint malaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path leftLungPath = new Path();
    private final Path rightLungPath = new Path();
    private final Path veinPath = new Path();
    private final int colorEmpty;
    private final int colorFull;
    private final float density;

    private RadialGradient cachedGradient;
    private float cachedGlowRadius = -1f;
    private float cachedCx;
    private float cachedCy;
    private boolean cachedActive;
    private int cachedGlowAlpha1;
    private int cachedGlowAlpha2;
    private int cachedColor = -1;

    public BreathView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        colorEmpty = ContextCompat.getColor(context, R.color.accent);
        colorFull = ContextCompat.getColor(context, R.color.accent_cool);
        density = context.getResources().getDisplayMetrics().density;
        fillPaint.setStyle(Paint.Style.FILL);
        linePaint.setStyle(Paint.Style.STROKE);
        smokePaint.setStyle(Paint.Style.FILL);
        organFillPaint.setStyle(Paint.Style.FILL);
        organLinePaint.setStyle(Paint.Style.STROKE);
        organLinePaint.setStrokeCap(Paint.Cap.ROUND);
        organLinePaint.setStrokeJoin(Paint.Join.ROUND);
        malaPaint.setStyle(Paint.Style.FILL);
    }

    /** 12 mala dots around the ring (quiet screen of Free mode). */
    public void setMalaEnabled(boolean enabled) {
        if (malaEnabled == enabled) return;
        malaEnabled = enabled;
        invalidate();
    }

    /** Height below this view taken by other elements (e.g. the cigarette bar). */
    public void setBottomReserve(int px) {
        if (px < 0) px = 0;
        if (bottomReserve == px) return;
        bottomReserve = px;
        invalidate();
    }

    /** True when the point is inside the central lungs circle on the main screen. */
    public boolean hitLungs(float x, float y) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return false;
        float cx = w / 2f;
        float cy = h / 2f;
        float rmax = Math.min(w, h + bottomReserve) * 0.36f;
        float dx = x - cx;
        float dy = y - cy;
        float hitR = Math.max(rmax * 1.08f, 44f * density);
        return dx * dx + dy * dy <= hitR * hitR;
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
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    private static int mixColor(int from, int to, float t) {
        if (t <= 0f) return from;
        if (t >= 1f) return to;
        int r = Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * t);
        int g = Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * t);
        int b = Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t);
        return Color.rgb(r, g, b);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;

        float cx = w / 2f;
        float cy = h / 2f;
        float rmax = Math.min(w, h + bottomReserve) * 0.36f;

        double scale = 0.42;
        double phasePos = -1.0;
        boolean active = breathing && startedAt > 0;
        long elapsedMs = 0L;
        long cycleMs = Math.max(1, inSec + holdSec + outSec + gapSec) * 1000L;
        if (active) {
            int cycle = Math.max(1, inSec + holdSec + outSec + gapSec);
            elapsedMs = Math.max(0L, SystemClock.elapsedRealtime() - startedAt);
            phasePos = (elapsedMs / 1000.0) % cycle;
            double inhaleEnd = Math.max(0.01, inSec);
            double holdEnd = inhaleEnd + holdSec;
            double exhaleEnd = holdEnd + outSec;
            if (phasePos < inhaleEnd) {
                scale = SCALE_EMPTY + (SCALE_FULL - SCALE_EMPTY) * smooth(phasePos / inhaleEnd);
            } else if (phasePos < holdEnd) {
                scale = SCALE_FULL;
            } else if (phasePos < exhaleEnd) {
                scale = SCALE_FULL - (SCALE_FULL - SCALE_EMPTY) * smooth((phasePos - holdEnd) / outSec);
            } else {
                // pause between cycles: empty sand circle
                scale = SCALE_EMPTY;
            }
            postInvalidateOnAnimation();
        }

        float fill = active
                ? (float) Math.max(0.0, Math.min(1.0,
                        (scale - SCALE_EMPTY) / (SCALE_FULL - SCALE_EMPTY)))
                : 0f;
        int color = mixColor(colorEmpty, colorFull, fill);

        linePaint.setStrokeWidth(Math.max(1f, density));
        linePaint.setColor(withAlpha(color, active ? 30 : 18));
        canvas.drawCircle(cx, cy, rmax, linePaint);
        drawMandala(canvas, cx, cy, rmax, color, active);

        float r = (float) (rmax * scale);
        float glowR = r * 1.45f;
        int a1 = active ? 86 : 30;
        int a2 = active ? 32 : 12;

        if (cachedGradient == null
                || Math.abs(glowR - cachedGlowRadius) > 0.4f
                || cachedCx != cx || cachedCy != cy
                || cachedActive != active
                || cachedGlowAlpha1 != a1 || cachedGlowAlpha2 != a2
                || cachedColor != color) {
            cachedGradient = new RadialGradient(cx, cy, Math.max(1f, glowR),
                    new int[]{
                            withAlpha(color, a1),
                            withAlpha(color, a2),
                            withAlpha(color, 0)
                    },
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP);
            cachedGlowRadius = glowR;
            cachedCx = cx;
            cachedCy = cy;
            cachedActive = active;
            cachedGlowAlpha1 = a1;
            cachedGlowAlpha2 = a2;
            cachedColor = color;
            fillPaint.setShader(cachedGradient);
        }
        canvas.drawCircle(cx, cy, glowR, fillPaint);

        if (malaEnabled) {
            drawMalaDots(canvas, cx, cy, rmax, color, active, elapsedMs, cycleMs);
        }

        drawLungs(canvas, cx, cy, r, color, fill, active);

        linePaint.setStrokeWidth(1.3f * density);
        linePaint.setColor(withAlpha(color, active ? 170 : 70));
        canvas.drawCircle(cx, cy, r, linePaint);

        if (active) {
            double holdEnd = Math.max(0.01, inSec) + holdSec;
            double exhaleEnd = holdEnd + outSec;
            if (phasePos >= holdEnd && phasePos < exhaleEnd) {
                double u = (phasePos - holdEnd) / outSec;
                drawRipples(canvas, cx, cy, rmax, u, color);
                drawSmoke(canvas, cx, cy, rmax, u);
            }
        }
    }

    /** Very slow faint arcs around the main ring: a quiet mandala that breathes with the circle. */
    private void drawMandala(Canvas canvas, float cx, float cy, float rmax, int color, boolean active) {
        linePaint.setStrokeWidth(Math.max(1f, density));
        linePaint.setColor(withAlpha(color, active ? 24 : 11));
        canvas.drawCircle(cx, cy, rmax * 1.13f, linePaint);
        linePaint.setColor(withAlpha(color, active ? 14 : 6));
        canvas.drawCircle(cx, cy, rmax * 1.25f, linePaint);
        if (!active || malaEnabled) return;
        float rot = (float) ((SystemClock.elapsedRealtime() % 180000L) / 180000.0 * Math.PI * 2.0);
        linePaint.setStrokeWidth(1.1f * density);
        linePaint.setColor(withAlpha(color, 46));
        float rr = rmax * 1.19f;
        for (int i = 0; i < 6; i++) {
            float start = (float) Math.toDegrees(rot) + i * 60f;
            canvas.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, start, 22f, false, linePaint);
        }
    }

    /** 12 little mala dots around the ring: one lights per completed cycle. */
    private void drawMalaDots(Canvas canvas, float cx, float cy, float rmax, int color,
                              boolean active, long elapsedMs, long cycleMs) {
        int lit = 0;
        float roundFade = 1f;
        long cyclePos = 0L;
        if (active && cycleMs > 0L) {
            long done = elapsedMs / cycleMs;
            cyclePos = elapsedMs % cycleMs;
            int rem = (int) (done % MALA_DOTS);
            if (rem == 0 && done > 0L) {
                lit = MALA_DOTS;
                roundFade = 1f - (float) smooth(Math.min(1.0, cyclePos / 1500.0));
            } else {
                lit = rem;
            }
        }
        float rad = rmax * 1.19f;
        float litR = 3.4f * density;
        float unlitR = 2.6f * density;
        for (int i = 0; i < MALA_DOTS; i++) {
            double ang = -Math.PI / 2.0 + i * (2.0 * Math.PI / MALA_DOTS);
            float x = cx + (float) Math.cos(ang) * rad;
            float y = cy + (float) Math.sin(ang) * rad;
            if (i < lit) {
                boolean recent = active && lit < MALA_DOTS && i == lit - 1 && cyclePos < 800L;
                float boost = recent
                        ? (float) (1.0 - smooth(cyclePos / 800.0)) : 0f;
                float alpha = (active ? 195f : 70f) * roundFade;
                if (recent) {
                    float glowR = 8.6f * density * (0.8f + 0.25f * boost);
                    malaPaint.setShader(new RadialGradient(x, y, Math.max(1f, glowR),
                            new int[]{withAlpha(color, (int) (78f * roundFade * (0.5f + 0.5f * boost))),
                                    withAlpha(color, 0)},
                            new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                    canvas.drawCircle(x, y, glowR, malaPaint);
                    malaPaint.setShader(null);
                    alpha = Math.min(235f, alpha + 35f * boost);
                }
                malaPaint.setColor(withAlpha(color, Math.round(alpha)));
                canvas.drawCircle(x, y, litR * (1f + 0.12f * boost), malaPaint);
            } else {
                malaPaint.setColor(withAlpha(color, active ? 46 : 28));
                canvas.drawCircle(x, y, unlitR, malaPaint);
            }
        }
    }

    /** Two mirrored leaf-like lungs with a soft stem and branching veins. */
    private void drawLungs(Canvas canvas, float cx, float cy, float r, int color,
                           float fill, boolean active) {
        if (r <= 1f) return;
        buildLobe(leftLungPath, cx, cy, r, -1f);
        buildLobe(rightLungPath, cx, cy, r, 1f);
        int fillAlpha = active ? (int) Math.round(22 + 28 * fill) : 16;
        organFillPaint.setColor(withAlpha(color, fillAlpha));
        canvas.drawPath(leftLungPath, organFillPaint);
        canvas.drawPath(rightLungPath, organFillPaint);

        organLinePaint.setStrokeWidth(1.2f * density);
        organLinePaint.setColor(withAlpha(color, active ? (int) Math.round(118 + 52 * fill) : 78));
        canvas.drawPath(leftLungPath, organLinePaint);
        canvas.drawPath(rightLungPath, organLinePaint);

        // trachea / stem and branching veins
        organLinePaint.setStrokeWidth(0.9f * density);
        organLinePaint.setColor(withAlpha(color, active ? 72 : 38));
        canvas.drawLine(cx, cy - 0.56f * r, cx, cy - 0.35f * r, organLinePaint);
        for (int side = -1; side <= 1; side += 2) {
            float s = side;
            veinPath.reset();
            veinPath.moveTo(cx + s * 0.03f * r, cy - 0.35f * r);
            veinPath.quadTo(cx + s * 0.14f * r, cy - 0.26f * r, cx + s * 0.12f * r, cy - 0.06f * r);
            veinPath.quadTo(cx + s * 0.11f * r, cy + 0.14f * r, cx + s * 0.13f * r, cy + 0.33f * r);
            veinPath.moveTo(cx + s * 0.17f * r, cy - 0.13f * r);
            veinPath.quadTo(cx + s * 0.28f * r, cy - 0.06f * r, cx + s * 0.33f * r, cy + 0.05f * r);
            veinPath.moveTo(cx + s * 0.14f * r, cy + 0.08f * r);
            veinPath.quadTo(cx + s * 0.26f * r, cy + 0.15f * r, cx + s * 0.29f * r, cy + 0.27f * r);
            canvas.drawPath(veinPath, organLinePaint);
        }
    }

    private static void buildLobe(Path p, float cx, float cy, float r, float s) {
        p.reset();
        p.moveTo(cx + s * 0.045f * r, cy - 0.46f * r);
        p.cubicTo(cx + s * 0.22f * r, cy - 0.49f * r,
                cx + s * 0.46f * r, cy - 0.26f * r,
                cx + s * 0.46f * r, cy + 0.02f * r);
        p.cubicTo(cx + s * 0.46f * r, cy + 0.28f * r,
                cx + s * 0.31f * r, cy + 0.44f * r,
                cx + s * 0.16f * r, cy + 0.42f * r);
        p.cubicTo(cx + s * 0.06f * r, cy + 0.40f * r,
                cx + s * 0.025f * r, cy + 0.25f * r,
                cx + s * 0.03f * r, cy + 0.10f * r);
        p.cubicTo(cx + s * 0.035f * r, cy - 0.08f * r,
                cx + s * 0.045f * r, cy - 0.28f * r,
                cx + s * 0.045f * r, cy - 0.46f * r);
        p.close();
    }

    private void drawRipples(Canvas canvas, float cx, float cy, float rmax, double u, int color) {
        linePaint.setStrokeWidth(1.0f * density);
        for (int i = 0; i < 2; i++) {
            double p = u * 1.18 - i * 0.24;
            if (p <= 0.0 || p >= 1.0) continue;
            float rad = rmax * (1.04f + 0.28f * (float) p);
            int alpha = (int) Math.round(30.0 * (1.0 - p));
            linePaint.setColor(withAlpha(color, Math.max(0, alpha)));
            canvas.drawCircle(cx, cy, rad, linePaint);
        }
    }

    private static double hash(int i, double salt) {
        double v = Math.sin(i * 12.9898 + salt * 78.233) * 43758.5453;
        return v - Math.floor(v);
    }

    /** Exhale smoke for the smoker mode: dense at the start, thins out to nothing. */
    private void drawSmoke(Canvas canvas, float cx, float cy, float rmax, double u) {
        double intensity = Math.pow(Math.max(0.0, 1.0 - u), 0.9)
                * smooth(Math.min(1.0, u / 0.04));
        if (intensity <= 0.004) return;

        final int baseColor = 0xFFDCE6E2;
        // big soft clouds (denser than before)
        drawPuffs(canvas, cx, cy, rmax, u, intensity, baseColor, 0, 14,
                0.27, 0.21, 0.35, 82.0, 1.22);
        // small detailed puffs
        drawPuffs(canvas, cx, cy, rmax, u, intensity, baseColor, 100, 26,
                0.085, 0.125, 0.18, 130.0, 1.45);
        smokePaint.setShader(null);
    }

    private void drawPuffs(Canvas canvas, float cx, float cy, float rmax, double u,
                           double intensity, int baseColor, int seedBase, int count,
                           double baseR, double randR, double growR,
                           double baseAlpha, double spread) {
        for (int i = 0; i < count; i++) {
            int seed = seedBase + i;
            double a1 = hash(seed, 1.0);
            double a2 = hash(seed, 2.0);
            double a3 = hash(seed, 3.0);
            double a4 = hash(seed, 4.0);

            double dir = (a1 - 0.5) * 2.0;
            double wobble = Math.sin(u * 7.0 + a1 * 6.283) * 0.07;
            double kx = cx + (dir * 0.45 + wobble) * rmax * spread
                    * (0.60 + 0.80 * u) * (0.65 + 0.35 * a2);
            double ky = cy - rmax * (0.02 + (0.15 + 1.05 * a3) * u * 1.25)
                    + (a4 - 0.5) * rmax * 0.45 * (0.4 + 0.6 * u);
            double kr = rmax * (baseR + randR * a4 + growR * u);
            double ka = baseAlpha * intensity * (0.5 + 0.5 * a2) * (1.0 - 0.30 * u);
            if (kr < 1.0 || ka < 0.4) continue;

            RadialGradient g = new RadialGradient((float) kx, (float) ky, (float) kr,
                    new int[]{withAlpha(baseColor, (int) Math.min(255.0, ka)),
                            withAlpha(baseColor, (int) (ka * 0.45)),
                            withAlpha(baseColor, 0)},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
            smokePaint.setShader(g);
            canvas.drawCircle((float) kx, (float) ky, (float) kr, smokePaint);
        }
    }
}
