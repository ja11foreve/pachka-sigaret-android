package app.breath;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/**
 * Horizontal cigarette progress bar for the smoker mode.
 * Yellow "фильтр" label on the left, cork-speckled filter, gold tipping band,
 * paper body with a soft highlight and mint fill from the filter as cycles pass;
 * a small mint ember glows at the progress edge. Only the real progress is drawn.
 */
public class CigaretteView extends View {

    private float progress = 0f;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint filterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paperPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint texturePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint highlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path bodyPath = new Path();
    private final Path filterPath = new Path();
    private final float density;
    private final float barArea;
    private final float labelGap;
    private final String label;

    public CigaretteView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        density = context.getResources().getDisplayMetrics().density;
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(ContextCompat.getColor(context, R.color.accent_cool));
        filterPaint.setStyle(Paint.Style.FILL);
        filterPaint.setColor(ContextCompat.getColor(context, R.color.accent));
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(Math.max(1f, density));
        strokePaint.setColor(0xFF3A4144);
        labelPaint.setStyle(Paint.Style.FILL);
        labelPaint.setColor(ContextCompat.getColor(context, R.color.accent));
        labelPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10.5f,
                context.getResources().getDisplayMetrics()));
        labelPaint.setTextAlign(Paint.Align.LEFT);
        labelPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        labelPaint.setLetterSpacing(0.04f);
        paperPaint.setStyle(Paint.Style.FILL);
        paperPaint.setColor(0x16EAE6DF);
        bandPaint.setStyle(Paint.Style.FILL);
        bandPaint.setColor(0xFFEAD8B6);
        texturePaint.setStyle(Paint.Style.FILL);
        texturePaint.setColor(0x669A8159);
        highlightPaint.setStyle(Paint.Style.STROKE);
        highlightPaint.setStrokeCap(Paint.Cap.ROUND);
        highlightPaint.setColor(0x55EAE6DF);
        shadePaint.setStyle(Paint.Style.FILL);
        shadePaint.setColor(0x55000000);
        glowPaint.setStyle(Paint.Style.FILL);
        label = context.getString(R.string.cigarette_filter);
        barArea = 15f * density;
        labelGap = 8f * density;
    }

    public void setProgress(float p) {
        if (p < 0f) p = 0f;
        if (p > 1f) p = 1f;
        if (this.progress == p) return;
        this.progress = p;
        invalidate();
    }

    private int desiredHeight() {
        Paint.FontMetrics fm = labelPaint.getFontMetrics();
        float textH = fm.descent - fm.ascent;
        return (int) Math.ceil(Math.max(barArea, textH + 2f * density));
    }

    /** Height reserved for this view (the caller also adds the layout bottom margin). */
    public int getReservedHeight() {
        return desiredHeight();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = resolveSize(getSuggestedMinimumWidth(), widthMeasureSpec);
        int h = resolveSize(desiredHeight(), heightMeasureSpec);
        setMeasuredDimension(w, h);
    }

    private static float hash01(int i, int salt) {
        double v = Math.sin(i * 12.9898 + salt * 78.233) * 43758.5453;
        return (float) (v - Math.floor(v));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float cy = h / 2f;
        float bodyH = Math.min(12f * density, Math.max(4f * density, h - 3f * density));
        float top = cy - bodyH / 2f;
        float bottom = cy + bodyH / 2f;
        float r = bodyH / 2f;

        float labelW = labelPaint.measureText(label);
        float barLeft = labelW + labelGap;
        if (barLeft > w * 0.5f) barLeft = w * 0.5f;
        float barW = w - barLeft;
        float filterW = Math.max(42f * density, barW * 0.22f);
        if (filterW > barW * 0.4f) filterW = barW * 0.4f;
        float filterRight = barLeft + filterW;
        float bandW = Math.max(1.6f * density, 1.6f * density);

        // filter: rounded on the left, flat on the right
        filterPath.reset();
        filterPath.moveTo(filterRight, top);
        filterPath.lineTo(barLeft + Math.min(r, filterW), top);
        filterPath.quadTo(barLeft, top, barLeft, cy);
        filterPath.quadTo(barLeft, bottom, barLeft + Math.min(r, filterW), bottom);
        filterPath.lineTo(filterRight, bottom);
        filterPath.close();
        canvas.drawPath(filterPath, filterPaint);

        // filter details: soft top highlight, lower shade, cork speckles
        canvas.save();
        canvas.clipPath(filterPath);
        highlightPaint.setStrokeWidth(1.1f * density);
        canvas.drawLine(barLeft + r, top + 1.5f * density,
                filterRight - 2f * density, top + 1.5f * density, highlightPaint);
        shadePaint.setColor(0x22000000);
        canvas.drawRect(barLeft, bottom - 3f * density, filterRight, bottom, shadePaint);
        for (int i = 0; i < 18; i++) {
            float fx = filterRight - 3f * density
                    - hash01(i, 1) * (filterW - 7f * density);
            float fy = top + 2.2f * density
                    + hash01(i, 2) * Math.max(1f, bodyH - 4.4f * density);
            float fr = (0.32f + 0.36f * hash01(i, 3)) * density;
            canvas.drawCircle(fx, fy, fr, texturePaint);
        }
        canvas.restore();

        // body: flat on the left, rounded on the right
        bodyPath.reset();
        bodyPath.moveTo(filterRight, top);
        bodyPath.lineTo(w - r, top);
        bodyPath.quadTo(w, top, w, cy);
        bodyPath.quadTo(w, bottom, w - r, bottom);
        bodyPath.lineTo(filterRight, bottom);
        bodyPath.close();

        float bodyW = w - filterRight;
        float bandRight = filterRight + Math.min(bandW, bodyW * 0.1f);
        float progressStart = bandRight;
        float progressW = Math.max(1f, w - progressStart);
        float fillX = progressStart + progressW * progress;

        canvas.save();
        canvas.clipPath(bodyPath);
        // paper
        canvas.drawRect(filterRight, top, w, bottom, paperPaint);
        // gold tipping band at filter junction
        canvas.drawRect(filterRight, top, bandRight, bottom, bandPaint);
        // paper cylinder shade/highlight
        shadePaint.setColor(0x55000000);
        canvas.drawRect(filterRight, bottom - 2.4f * density, w, bottom, shadePaint);
        highlightPaint.setStrokeWidth(1.0f * density);
        canvas.drawLine(bandRight + 2f * density, top + 1.6f * density,
                w - r * 0.9f, top + 1.6f * density, highlightPaint);
        // mint progress from the filter
        if (progress > 0f) {
            canvas.drawRect(progressStart, top, fillX, bottom, fillPaint);
            shadePaint.setColor(0x22000000);
            canvas.drawRect(progressStart, bottom - 2.4f * density, fillX, bottom, shadePaint);
        }
        canvas.restore();

        // mint ember glow at the progress edge
        if (progress > 0.01f && progress < 0.995f && fillX > progressStart + 1.5f * density) {
            float gr = 7.5f * density;
            int cool = ContextCompat.getColor(getContext(), R.color.accent_cool);
            glowPaint.setShader(new RadialGradient(fillX, cy, gr,
                    new int[]{0xCCE8FFF7, withAlpha(cool, 95), withAlpha(cool, 0)},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(fillX, cy, gr, glowPaint);
            glowPaint.setShader(null);
            glowPaint.setColor(0xDDEEFFF8);
            canvas.drawCircle(fillX, cy, 1.25f * density, glowPaint);
        }

        canvas.drawPath(bodyPath, strokePaint);

        // yellow "фильтр" label to the left of the filter tip, on the bar line
        Paint.FontMetrics fm = labelPaint.getFontMetrics();
        float baseline = cy - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(label, 0f, baseline, labelPaint);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((Math.max(0, Math.min(255, alpha))) << 24);
    }
}
