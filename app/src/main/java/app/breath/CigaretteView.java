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
 * yellow "фильтр" label on the left, then the filter and the body that fills
 * with mint from the filter as cycles pass. Only the real progress is drawn;
 * the bar is full exactly at the last cycle.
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
        labelPaint.setTextAlign(Paint.Align.LEFT);
        labelPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        labelPaint.setLetterSpacing(0.04f);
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

        // filter: rounded on the left, flat on the right
        filterPath.reset();
        filterPath.moveTo(filterRight, top);
        filterPath.lineTo(barLeft + Math.min(r, filterW), top);
        filterPath.quadTo(barLeft, top, barLeft, cy);
        filterPath.quadTo(barLeft, bottom, barLeft + Math.min(r, filterW), bottom);
        filterPath.lineTo(filterRight, bottom);
        filterPath.close();
        canvas.drawPath(filterPath, filterPaint);

        // body: flat on the left, rounded on the right
        bodyPath.reset();
        bodyPath.moveTo(filterRight, top);
        bodyPath.lineTo(w - r, top);
        bodyPath.quadTo(w, top, w, cy);
        bodyPath.quadTo(w, bottom, w - r, bottom);
        bodyPath.lineTo(filterRight, bottom);
        bodyPath.close();

        canvas.save();
        canvas.clipPath(bodyPath);

        float bodyW = w - filterRight;
        float fillX = filterRight + bodyW * progress;

        if (progress > 0f) {
            canvas.drawRect(filterRight, top, fillX, bottom, fillPaint);
        }
        canvas.restore();

        canvas.drawPath(bodyPath, strokePaint);

        // yellow "фильтр" label to the left of the filter tip, on the bar line
        Paint.FontMetrics fm = labelPaint.getFontMetrics();
        float baseline = cy - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(label, 0f, baseline, labelPaint);
    }
}
