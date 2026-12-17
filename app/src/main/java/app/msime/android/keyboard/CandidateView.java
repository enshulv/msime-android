package app.msime.android.keyboard;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import app.msime.android.core.MsimeEngine;

/**
 * Candidate strip: shows the current page of candidates, page navigation
 * arrows, and supports tap-to-select, long-press-to-delete, swipe paging.
 */
public class CandidateView extends View {

    public interface Listener {
        void onCandidateSelected(int indexInAll);
        void onCandidateLongPress(int indexInAll, String text);
        void onExpand();
    }

    private int COLOR_BG = 0xFFF8FAFC;
    private int COLOR_TEXT = 0xFF111827;
    private int COLOR_SOURCE = 0xFF94A3B8;
    private int COLOR_ARROW = 0xFF64748B;
    private int COLOR_PREEDIT = 0xFF2563EB;
    private int COLOR_PRESSED = 0xFFE0E7FF;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint smallPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint preeditPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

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
        boolean night = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (night) {
            COLOR_BG = 0xFF1F2937;
            COLOR_TEXT = 0xFFF9FAFB;
            COLOR_SOURCE = 0xFF9CA3AF;
            COLOR_ARROW = 0xFF9CA3AF;
            COLOR_PREEDIT = 0xFF93C5FD;
            COLOR_PRESSED = 0xFF374151;
        }
        setBackgroundColor(COLOR_BG);
        textPaint.setTextAlign(Paint.Align.CENTER);
        smallPaint.setTextAlign(Paint.Align.CENTER);
        smallPaint.setColor(COLOR_SOURCE);
        preeditPaint.setColor(COLOR_PREEDIT);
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
        int height = (int) (54 * getResources().getDisplayMetrics().density);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float density = getResources().getDisplayMetrics().density;
        // Reserve room for the two page arrows.
        float arrowWidth = 30 * density;
        float usable = w - arrowWidth * 2;
        pageSize = Math.max(3, Math.min(7, (int) (usable / (64 * density))));
        if (pageSize < 3) pageSize = 3;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        float w = getWidth();
        float h = getHeight();
        float arrowWidth = 30 * density;

        leftArrow.set(0, 0, arrowWidth, h);
        rightArrow.set(w - arrowWidth, 0, w, h);
        slots.clear();

        // Page arrows.
        paint.setColor(COLOR_ARROW);
        textPaint.setTextSize(22 * density);
        textPaint.setColor(COLOR_ARROW);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float mid = h / 2f - (fm.ascent + fm.descent) / 2f;
        canvas.drawText("‹", leftArrow.centerX(), mid, textPaint);
        canvas.drawText("›", rightArrow.centerX(), mid, textPaint);

        int start = page * pageSize;
        if (candidates.isEmpty()) {
            // Show only the preedit (composition) when there are no candidates.
            textPaint.setColor(COLOR_TEXT);
            textPaint.setTextSize(18 * density);
            canvas.drawText(preedit, w / 2f, mid, textPaint);
            return;
        }
        int end = Math.min(candidates.size(), start + pageSize);
        float usable = w - arrowWidth * 2;
        float slotWidth = usable / Math.max(1, end - start);
        for (int i = start; i < end; i++) {
            MsimeEngine.Candidate candidate = candidates.get(i);
            int slot = i - start;
            RectF rect = new RectF(arrowWidth + slot * slotWidth, 0,
                    arrowWidth + (slot + 1) * slotWidth, h);
            slots.add(rect);
            // Selected / pressed background.
            if (i == pressedIndex) {
                paint.setColor(COLOR_PRESSED);
                canvas.drawRoundRect(rect, 8 * density, 8 * density, paint);
            }
            // Source badge dot for non-dictionary candidates.
            String source = candidate.source;
            boolean special = !("quanpin".equals(source) || "ninekey".equals(source) || "user".equals(source)
                    || "jianpin".equals(source) || "sentence".equals(source));
            textPaint.setColor(special ? 0xFF7C3AED : COLOR_TEXT);
            float textSize = 19 * density;
            int length = candidate.text.codePointCount(0, candidate.text.length());
            if (length >= 5) textSize = 14 * density;
            else if (length >= 4) textSize = 16 * density;
            textPaint.setTextSize(textSize);
            Paint.FontMetrics cfm = textPaint.getFontMetrics();
            float baseline = h / 2f - (cfm.ascent + cfm.descent) / 2f;
            canvas.drawText(candidate.text, rect.centerX(), baseline, textPaint);
            if (!candidate.annotation.isEmpty()) {
                smallPaint.setTextSize(9 * density);
                canvas.drawText(candidate.annotation, rect.centerX(), h - 4 * density, smallPaint);
            }
        }
        // Page indicator.
        if (getPageCount() > 1) {
            smallPaint.setTextSize(9 * density);
            canvas.drawText((page + 1) + "/" + getPageCount(), rightArrow.centerX(), h - 4 * density, smallPaint);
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
                if (leftArrow.contains(x, y) || rightArrow.contains(x, y)) {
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
                if (leftArrow.contains(x, y)) {
                    prevPage();
                    pressedIndex = -1;
                    invalidate();
                    return true;
                }
                if (rightArrow.contains(x, y)) {
                    nextPage();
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
