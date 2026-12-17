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

import java.util.ArrayList;
import java.util.List;

import app.msime.android.R;
import app.msime.android.core.MsimeEngine;

/**
 * Material 3 candidate strip: tonal pill chips, page arrows, swipe paging,
 * tap to select and long-press to pin / delete a user word.
 */
public class CandidateView extends View {

    public interface Listener {
        void onCandidateSelected(int indexInAll);
        void onCandidateLongPress(int indexInAll, String text);
        void onExpand();
    }

    private int COLOR_BG;
    private int COLOR_PILL;
    private int COLOR_PILL_FIRST;
    private int COLOR_TEXT;
    private int COLOR_TEXT_FIRST;
    private int COLOR_SUB;
    private int COLOR_ARROW;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint smallPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Drawable iconExpandMore;
    private Drawable iconChevronLeft;
    private Typeface regularTypeface = Typeface.DEFAULT;
    private Typeface mediumTypeface = Typeface.DEFAULT_BOLD;

    private List<MsimeEngine.Candidate> candidates = new ArrayList<>();
    private String preedit = "";
    private int page = 0;
    private int pageSize = 5;
    private Listener listener;
    private int pressedIndex = -1;
    private float downX;
    private boolean longPressFired;

    private final RectF leftArrow = new RectF();
    private final RectF rightArrow = new RectF();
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
        COLOR_BG = ContextCompat.getColor(context, R.color.cv_bg);
        COLOR_PILL = ContextCompat.getColor(context, R.color.cv_pill);
        COLOR_PILL_FIRST = ContextCompat.getColor(context, R.color.cv_pill_first);
        COLOR_TEXT = ContextCompat.getColor(context, R.color.cv_text);
        COLOR_TEXT_FIRST = ContextCompat.getColor(context, R.color.cv_text_first);
        COLOR_SUB = ContextCompat.getColor(context, R.color.cv_sub);
        COLOR_ARROW = ContextCompat.getColor(context, R.color.cv_arrow);
        // Transparent: the IME root draws the rounded keyboard panel background.
        setBackgroundColor(android.graphics.Color.TRANSPARENT);
        textPaint.setTextAlign(Paint.Align.CENTER);
        smallPaint.setTextAlign(Paint.Align.CENTER);
        // Google Noto Sans SC: Medium (500) for the top candidate, Regular for
        // the rest and for pinyin annotations.
        Typeface noto = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.noto_sans_sc_regular);
        Typeface notoMedium = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.noto_sans_sc_medium);
        if (noto != null) {
            textPaint.setTypeface(noto);
            smallPaint.setTypeface(noto);
        }
        if (notoMedium != null) {
            mediumTypeface = notoMedium;
        }
        regularTypeface = noto != null ? noto : regularTypeface;
        smallPaint.setColor(COLOR_SUB);
        iconExpandMore = ContextCompat.getDrawable(context, R.drawable.ic_material_expand_more);
        iconChevronLeft = ContextCompat.getDrawable(context, R.drawable.ic_material_chevron_left);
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
        if (page + 1 < getPageCount()) {
            page++;
            invalidate();
        }
    }

    public void prevPage() {
        if (page > 0) {
            page--;
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = (int) (48 * getResources().getDisplayMetrics().density);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float density = getResources().getDisplayMetrics().density;
        float arrowWidth = 22 * density;
        float expandWidth = 32 * density;
        float usable = w - arrowWidth - expandWidth;
        pageSize = Math.max(3, Math.min(7, (int) (usable / (68 * density))));
        if (pageSize < 3) pageSize = 3;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        float w = getWidth();
        float h = getHeight();
        float arrowWidth = 22 * density;
        float expandWidth = 32 * density;
        leftArrow.set(0, 0, arrowWidth, h);
        rightArrow.set(w - expandWidth, 0, w, h);
        expandRect.set(w - expandWidth, 0, w, h);
        slots.clear();

        // Left page arrow (Material Icons chevron_left) when there is a previous page.
        if (page > 0 && iconChevronLeft != null) {
            float half = 12 * density;
            iconChevronLeft.setTint(COLOR_ARROW);
            iconChevronLeft.setBounds(Math.round(leftArrow.centerX() - half), Math.round(h / 2f - half),
                    Math.round(leftArrow.centerX() + half), Math.round(h / 2f + half));
            iconChevronLeft.draw(canvas);
        }
        // Right chevron (Material Icons expand_more): expands the toolbar row.
        if (iconExpandMore != null) {
            float half = 12 * density;
            iconExpandMore.setTint(COLOR_ARROW);
            iconExpandMore.setBounds(Math.round(expandRect.centerX() - half), Math.round(h / 2f - half),
                    Math.round(expandRect.centerX() + half), Math.round(h / 2f + half));
            iconExpandMore.draw(canvas);
        }

        int start = page * pageSize;
        if (candidates.isEmpty()) {
            textPaint.setColor(COLOR_TEXT);
            textPaint.setTextSize(17 * density);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            canvas.drawText(preedit, (arrowWidth + w - expandWidth) / 2f,
                    h / 2f - (fm.ascent + fm.descent) / 2f, textPaint);
            return;
        }
        int end = Math.min(candidates.size(), start + pageSize);
        float usable = w - arrowWidth - expandWidth;
        float slotWidth = usable / Math.max(1, end - start);
        float pillInset = 3 * density;
        float pillHeight = h - 8 * density;
        float radius = pillHeight / 2f;
        for (int i = start; i < end; i++) {
            MsimeEngine.Candidate candidate = candidates.get(i);
            int slot = i - start;
            RectF slotRect = new RectF(arrowWidth + slot * slotWidth, 0,
                    arrowWidth + (slot + 1) * slotWidth, h);
            slots.add(slotRect);
            RectF pill = new RectF(slotRect.left + pillInset, 4 * density,
                    slotRect.right - pillInset, h - 4 * density);
            boolean first = i == 0;
            boolean pressed = i == pressedIndex;
            // Gboard suggestion strip: the top candidate is a white pill,
            // the rest are plain text on the keyboard background.
            if (first || pressed) {
                paint.setColor(COLOR_PILL_FIRST);
                canvas.drawRoundRect(pill, radius, radius, paint);
            }

            textPaint.setColor(first ? COLOR_TEXT_FIRST : COLOR_TEXT);
            float textSize = 18 * density;
            int length = candidate.text.codePointCount(0, candidate.text.length());
            if (length >= 5) textSize = 13 * density;
            else if (length >= 4) textSize = 15 * density;
            textPaint.setTextSize(textSize);
            textPaint.setTypeface(first ? mediumTypeface : regularTypeface);
            Paint.FontMetrics cfm = textPaint.getFontMetrics();
            float baseline = pill.centerY() - (cfm.ascent + cfm.descent) / 2f
                    - (candidate.annotation.isEmpty() ? 0 : 4 * density);
            canvas.drawText(candidate.text, pill.centerX(), baseline, textPaint);
            if (!candidate.annotation.isEmpty()) {
                smallPaint.setColor(COLOR_SUB);
                smallPaint.setTextSize(9 * density);
                canvas.drawText(candidate.annotation, pill.centerX(), pill.bottom - 3 * density, smallPaint);
            }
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
}
