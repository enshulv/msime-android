package app.msime.android.keyboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import java.util.ArrayList;
import java.util.List;

import app.msime.android.R;
import app.msime.android.theme.ThemeManager;
import app.msime.android.core.MsimeEngine;

/**
 * Gboard Chinese candidate strip (measured from the real-device screenshots):
 * equal-width cells separated by 24dp-tall 1dp dividers, 20sp text (top
 * candidate Medium), expand_more chevron centred 22dp from the right edge.
 */
public class CandidateView extends View {

    public interface Listener {
        void onCandidateSelected(int indexInAll);
        void onCandidateLongPress(int indexInAll, String text);
        void onExpand();
    }

    private int COLOR_BG;
    private int COLOR_TEXT;
    private int COLOR_SUB;
    private int COLOR_DIVIDER;
    private int COLOR_ARROW;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Typeface regularTypeface = Typeface.DEFAULT;
    private Typeface mediumTypeface = Typeface.DEFAULT_BOLD;
    private Drawable iconExpandMore;
    private Drawable iconChevronLeft;

    private List<MsimeEngine.Candidate> candidates = new ArrayList<>();
    private String preedit = "";
    private int page = 0;
    private int pageSize = 6;
    private Listener listener;
    private int pressedIndex = -1;
    private float downX;
    private boolean longPressFired;

    private final RectF leftArrow = new RectF();
    private final RectF expandRect = new RectF();
    private final List<RectF> slots = new ArrayList<>();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable longPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (pressedIndex >= 0 && pressedIndex < candidates.size() && listener != null) {
                longPressFired = true;
                listener.onCandidateLongPress(pressedIndex, candidates.get(pressedIndex).text);
            }
        }
    };

    public CandidateView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public CandidateView(Context context) {
        super(context);
        init(context);
    }

    private void init(Context context) {
        applyPalette(context);
        setBackgroundColor(android.graphics.Color.TRANSPARENT);
        textPaint.setTextAlign(Paint.Align.CENTER);
        dividerPaint.setColor(COLOR_DIVIDER);
        Typeface noto = ResourcesCompat.getFont(context, R.font.noto_sans_sc_regular);
        Typeface notoMedium = ResourcesCompat.getFont(context, R.font.noto_sans_sc_medium);
        if (noto != null) {
            regularTypeface = noto;
            textPaint.setTypeface(noto);
        }
        if (notoMedium != null) mediumTypeface = notoMedium;
        iconExpandMore = ContextCompat.getDrawable(context, R.drawable.ic_material_expand_more);
        iconChevronLeft = ContextCompat.getDrawable(context, R.drawable.ic_material_chevron_left);
    }

    public void refreshColors() {
        applyPalette(getContext());
        invalidate();
    }

    private void applyPalette(Context context) {
        ThemeManager.Palette pal = ThemeManager.palette(context);
        COLOR_BG = pal.panelBg;
        COLOR_TEXT = pal.text;
        COLOR_SUB = pal.hint;
        COLOR_DIVIDER = pal.divider;
        COLOR_ARROW = pal.icon;
        dividerPaint.setColor(COLOR_DIVIDER);
    }

    public void setListener(Listener listener) { this.listener = listener; }

    public void setCandidates(String preedit, List<MsimeEngine.Candidate> candidates) {
        this.preedit = preedit == null ? "" : preedit;
        this.candidates = candidates == null ? new ArrayList<>() : candidates;
        if (page * pageSize >= this.candidates.size()) page = 0;
        invalidate();
    }

    public List<MsimeEngine.Candidate> getCandidates() { return candidates; }
    public int getPage() { return page; }
    public int getPageCount() {
        return Math.max(1, (candidates.size() + pageSize - 1) / pageSize);
    }
    public void nextPage() {
        if (page + 1 < getPageCount()) { page++; invalidate(); }
    }
    public void prevPage() {
        if (page > 0) { page--; invalidate(); }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(width, Math.round(dp(52f)));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        // Gboard: 6 cells across the width, 47dp reserved for the chevron.
        float rightReserve = dp(47f);
        float leftReserve = 0f;
        float usable = w - rightReserve - leftReserve;
        pageSize = Math.max(4, Math.min(8, (int) Math.round(usable / dp(60f))));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float rightReserve = dp(47f);
        float leftReserve = 0f;
        leftArrow.set(0, 0, dp(20f), h);
        expandRect.set(w - rightReserve, 0, w, h);
        slots.clear();

        // Left page arrow when a previous page exists.
        if (page > 0 && iconChevronLeft != null) {
            float half = dp(12f);
            iconChevronLeft.setTint(COLOR_ARROW);
            iconChevronLeft.setBounds(Math.round(leftArrow.centerX() - half), Math.round(h / 2f - half),
                    Math.round(leftArrow.centerX() + half), Math.round(h / 2f + half));
            iconChevronLeft.draw(canvas);
        }
        // Gboard expand_more chevron, centred 22dp from the right edge.
        if (iconExpandMore != null) {
            float half = dp(12f);
            float cx = w - dp(22f);
            iconExpandMore.setTint(COLOR_ARROW);
            iconExpandMore.setBounds(Math.round(cx - half), Math.round(h / 2f - half),
                    Math.round(cx + half), Math.round(h / 2f + half));
            iconExpandMore.draw(canvas);
        }

        int start = page * pageSize;
        if (candidates.isEmpty()) {
            textPaint.setColor(COLOR_TEXT);
            textPaint.setTypeface(regularTypeface);
            textPaint.setTextSize(sp(17f));
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            canvas.drawText(preedit, (leftReserve + w - rightReserve) / 2f,
                    h / 2f - (fm.ascent + fm.descent) / 2f, textPaint);
            return;
        }
        int end = Math.min(candidates.size(), start + pageSize);
        int count = end - start;
        float usable = w - rightReserve - leftReserve;
        float cellWidth = usable / Math.max(1, count);
        float dividerHeight = dp(24f);
        float dividerTop = h / 2f - dividerHeight / 2f;
        float stroke = Math.max(1f, dp(0.7f));
        for (int i = 0; i < count; i++) {
            MsimeEngine.Candidate candidate = candidates.get(start + i);
            float left = leftReserve + i * cellWidth;
            float right = left + cellWidth;
            RectF slot = new RectF(left, 0, right, h);
            slots.add(slot);
            boolean first = i == 0 && page == 0;
            boolean pressed = (start + i) == pressedIndex;
            if (pressed) {
                paint.setColor(COLOR_DIVIDER);
                paint.setAlpha(40);
                canvas.drawRect(slot, paint);
                paint.setAlpha(255);
            }
            if (i > 0) {
                canvas.drawRect(left - stroke / 2f, dividerTop, left + stroke / 2f,
                        dividerTop + dividerHeight, dividerPaint);
            }
            textPaint.setColor(COLOR_TEXT);
            textPaint.setTypeface(first ? mediumTypeface : regularTypeface);
            float textSize = 20f;
            int length = candidate.text.codePointCount(0, candidate.text.length());
            if (length >= 6) textSize = 12f;
            else if (length >= 5) textSize = 15f;
            else if (length >= 4) textSize = 17f;
            textPaint.setTextSize(sp(textSize));
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            canvas.drawText(candidate.text, slot.centerX(), h / 2f - (fm.ascent + fm.descent) / 2f, textPaint);
        }
    }

    private int slotAt(float x, float y) {
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).contains(x, y)) return page * pageSize + i;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = x;
                longPressFired = false;
                if (leftArrow.contains(x, y) || expandRect.contains(x, y)) {
                    pressedIndex = -1;
                    return true;
                }
                pressedIndex = slotAt(x, y);
                if (pressedIndex >= 0) handler.postDelayed(longPressRunnable, 500);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                handler.removeCallbacks(longPressRunnable);
                float dx = x - downX;
                if (Math.abs(dx) > getWidth() * 0.12f) {
                    if (dx < 0) nextPage(); else prevPage();
                    pressedIndex = -1;
                    invalidate();
                    return true;
                }
                if (expandRect.contains(x, y)) {
                    pressedIndex = -1;
                    invalidate();
                    if (listener != null) listener.onExpand();
                    return true;
                }
                if (leftArrow.contains(x, y)) {
                    prevPage();
                    pressedIndex = -1;
                    invalidate();
                    return true;
                }
                int index = slotAt(x, y);
                int pressed = pressedIndex;
                pressedIndex = -1;
                invalidate();
                if (longPressFired) return true;
                if (index >= 0 && listener != null) {
                    listener.onCandidateSelected(index);
                } else if (pressed < 0 && listener != null && candidates.isEmpty() && !preedit.isEmpty()) {
                    listener.onExpand();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPressRunnable);
                pressedIndex = -1;
                invalidate();
                return true;
        }
        return super.onTouchEvent(event);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }
}
