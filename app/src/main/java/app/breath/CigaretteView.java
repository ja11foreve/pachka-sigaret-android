package app.breath;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/**
 * Horizontal cigarette progress bar for the smoker mode:
 * filter on the left (labelled "фильтр" in yellow), body fills with mint from
 * the filter as cycles pass. Only the real progress is drawn; the bar is full
 * exactly at the last cycle.
 */
public class CigaretteView extends View {

    private float progress = 0f;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint filterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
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
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        labelPaint.setLetterSpacing(0.04f);
        label = context.getString(R.string.cigarette_filter);
        barArea = 18f * density;
        labelGap = 1f * density;
    }

    public void setProgress(float p) {
        if (p < 0f) p = 0f;
        if (p > 1f) p = 1f;
        if (this.progress == p) return;
        this.progress = p;
        invalidate();
    }

    private float labelBaseline() {
        Paint.FontMetrics fm = labelPaint.getFontMetrics();
        return barArea + labelGap - fm.ascent;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        Paint.FontMetrics fm = labelPaint.getFontMetrics();
        float textH = fm.descent - fm.ascent;
        int desiredH = (int) Math.ceil(barArea + labelGap + textH + density);
        int w = resolveSize(getSuggestedMinimumWidth(), widthMeasureSpec);
        int h = resolveSize(desiredH, heightMeasureSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float cy = barArea / 2f;
        float bodyH = Math.min(12f * density, Math.max(4f * density, barArea - 4f * density));
        float top = cy - bodyH / 2f;
        float bottom = cy + bodyH / 2f;
        float r = bodyH / 2f;
        float filterW = Math.max(42f * density, w * 0.22f);
        if (filterW > w * 0.4f) filterW = w * 0.4f;

        // filter: rounded on the left, flat on the right
        filterPath.reset();
        filterPath.moveTo(filterW, top);
        filterPath.lineTo(Math.min(r, filterW), top);
        filterPath.quadTo(0, top, 0, cy);
        filterPath.quadTo(0, bottom, Math.min(r, filterW), bottom);
        filterPath.lineTo(filterW, bottom);
        filterPath.close();
        canvas.drawPath(filterPath, filterPaint);

        // body: flat on the left, rounded on the right
        bodyPath.reset();
        bodyPath.moveTo(filterW, top);
        bodyPath.lineTo(w - r, top);
        bodyPath.quadTo(w, top, w, cy);
        bodyPath.quadTo(w, bottom, w - r, bottom);
        bodyPath.lineTo(filterW, bottom);
        bodyPath.close();

        canvas.save();
        canvas.clipPath(bodyPath);

        float bodyW = w - filterW;
        float fillX = filterW + bodyW * progress;

        if (progress > 0f) {
            canvas.drawRect(filterW, top, fillX, bottom, fillPaint);
        }
        canvas.restore();

        canvas.drawPath(bodyPath, strokePaint);

        // yellow "фильтр" label under the filter tip
        float baseline = labelBaseline();
        Paint.FontMetrics fm = labelPaint.getFontMetrics();
        if (baseline + fm.descent <= h) {
            float textW = labelPaint.measureText(label);
            float cx = Math.max(filterW / 2f, textW / 2f + 2f * density);
            if (cx + textW / 2f > w - 2f * density) cx = w - 2f * density - textW / 2f;
            canvas.drawText(label, cx, baseline, labelPaint);
        }
    }
}
