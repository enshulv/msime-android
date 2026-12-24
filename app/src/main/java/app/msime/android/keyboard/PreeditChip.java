package app.msime.android.keyboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import app.msime.android.R;
import app.msime.android.theme.ThemeManager;

/**
 * Gboard's composing-text tab: sits above the keyboard panel, flush with the
 * left edge, 24dp tall, rounded top-right corner, 15sp text.
 */
public class PreeditChip extends View {

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String text = "";

    public PreeditChip(Context context) {
        this(context, null);
    }

    public PreeditChip(Context context, AttributeSet attrs) {
        super(context, attrs);
        ThemeManager.Palette pal = ThemeManager.keyboardPalette(context);
        bgPaint.setColor(pal.barColor);
        textPaint.setColor(pal.candidateText);
        textPaint.setTextAlign(Paint.Align.LEFT);
        Typeface noto = ResourcesCompat.getFont(context, R.font.noto_sans_sc_regular);
        if (noto != null) textPaint.setTypeface(noto);
    }

    public void refreshColors() {
        ThemeManager.Palette pal = ThemeManager.keyboardPalette(getContext());
        bgPaint.setColor(pal.barColor);
        textPaint.setColor(pal.candidateText);
        invalidate();
    }

    public void setText(String value) {
        String next = value == null ? "" : value;
        if (next.equals(text)) return;
        text = next;
        requestLayout();
        invalidate();
    }

    public String getText() { return text; }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float density = getResources().getDisplayMetrics().density;
        textPaint.setTextSize(15f * getResources().getDisplayMetrics().scaledDensity);
        float textWidth = textPaint.measureText(text);
        int width = (int) Math.ceil(textWidth + 25f * density);
        int height = Math.round(24f * density);
        setMeasuredDimension(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float radius = dp(8f);
        // Flush left, rounded top-right corner.
        RectF rect = new RectF(0, 0, w + radius, h + radius);
        canvas.save();
        canvas.clipRect(0, 0, w, h);
        canvas.drawRoundRect(rect, radius, radius, bgPaint);
        canvas.restore();
        if (text.isEmpty()) return;
        float baseline = h / 2f - (textPaint.getFontMetrics().ascent + textPaint.getFontMetrics().descent) / 2f;
        canvas.drawText(text, dp(11f), baseline, textPaint);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
