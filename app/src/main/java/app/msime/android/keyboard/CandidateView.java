/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2024 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Candidate strip: label / text / comment layout and press highlight adapted
 * from fcitx5-android input/candidates/CandidateItemUi.kt and
 * HorizontalCandidateViewAdapter.kt.
 */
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
import androidx.core.graphics.ColorUtils;

import java.util.ArrayList;
import java.util.List;

import app.msime.android.R;
import app.msime.android.core.MsimeEngine;
import app.msime.android.settings.SettingsStore;
import app.msime.android.theme.ThemeManager;

public class CandidateView extends View {

    public interface Listener {
        void onCandidateSelected(int indexInAll);
        void onCandidateLongPress(int indexInAll, String text, float rawX, float rawY);
        void onExpand();
    }

    private int COLOR_TEXT;
    private int COLOR_LABEL;
    private int COLOR_COMMENT;
    private int COLOR_DIVIDER;
    private int COLOR_ARROW;
    private int COLOR_HIGHLIGHT;
    private int COLOR_BAR;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint commentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Typeface regularTypeface = Typeface.DEFAULT;
    private Typeface mediumTypeface = Typeface.DEFAULT_BOLD;
    private Drawable iconExpandMore;
    private Drawable iconChevronLeft;
    private Drawable iconChevronRight;

    private List<MsimeEngine.Candidate> candidates = new ArrayList<>();
    private String preedit = "";
    private int page = 0;
    private int pageSize = 6;
    private boolean showComment = true;
    private Listener listener;
    private int pressedIndex = -1;
    private float downX;
    private float downRawX, downRawY;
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
                listener.onCandidateLongPress(pressedIndex, candidates.get(pressedIndex).text,
                        downRawX, downRawY);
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
        showComment = new SettingsStore(context).showCandidateComment();
        applyPalette(context);
        setBackgroundColor(android.graphics.Color.TRANSPARENT);
        textPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTextAlign(Paint.Align.LEFT);
        commentPaint.setTextAlign(Paint.Align.CENTER);
        dividerPaint.setColor(COLOR_DIVIDER);
        Typeface noto = ResourcesCompat.getFont(context, R.font.noto_sans_sc_regular);
        Typeface notoMedium = ResourcesCompat.getFont(context, R.font.noto_sans_sc_medium);
        if (noto != null) {
            regularTypeface = noto;
            textPaint.setTypeface(noto);
            labelPaint.setTypeface(noto);
            commentPaint.setTypeface(noto);
        }
        if (notoMedium != null) mediumTypeface = notoMedium;
        iconExpandMore = ContextCompat.getDrawable(context, R.drawable.ic_material_expand_more);
        iconChevronLeft = ContextCompat.getDrawable(context, R.drawable.ic_material_chevron_left);
        iconChevronRight = ContextCompat.getDrawable(context, R.drawable.ic_material_chevron_right);
    }

    public void refreshColors() {
        showComment = new SettingsStore(getContext()).showCandidateComment();
        applyPalette(getContext());
        invalidate();
    }

    private void applyPalette(Context context) {
        ThemeManager.Palette pal = ThemeManager.keyboardPalette(context);
        COLOR_TEXT = pal.candidateText;
        COLOR_LABEL = pal.candidateLabel;
        COLOR_COMMENT = pal.candidateComment;
        COLOR_DIVIDER = pal.divider;
        COLOR_ARROW = pal.candidateText;
        COLOR_HIGHLIGHT = pal.keyPressHighlight;
        COLOR_BAR = pal.barColor;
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
        // Reserve room for the expand chevron, plus page arrows when paging.
        float rightReserve = dp(getPageCount() > 1 ? 68f : 47f);
        float usable = w - rightReserve;
        pageSize = Math.max(4, Math.min(8, (int) Math.round(usable / dp(60f))));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        boolean multiPage = getPageCount() > 1;
        float rightReserve = dp(multiPage ? 68f : 47f);
        float leftReserve = page > 0 ? dp(24f) : 0f;
        leftArrow.set(0, 0, dp(24f), h);
        rightArrow.set(w - rightReserve, 0, w - dp(44f), h);
        expandRect.set(w - dp(44f), 0, w, h);
        slots.clear();

        // Left page arrow when a previous page exists.
        if (page > 0 && iconChevronLeft != null) {
            drawCentered(canvas, iconChevronLeft, leftArrow, COLOR_ARROW, 12f);
        }
        if (multiPage && page + 1 < getPageCount() && iconChevronRight != null) {
            drawCentered(canvas, iconChevronRight, rightArrow, COLOR_ARROW, 12f);
        }
        // Expand chevron (opens the expanded candidate grid).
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
            int allIndex = start + i;
            MsimeEngine.Candidate candidate = candidates.get(allIndex);
            float left = leftReserve + i * cellWidth;
            float right = left + cellWidth;
            RectF slot = new RectF(left, 0, right, h);
            slots.add(slot);
            boolean first = allIndex == 0;
            boolean pressed = allIndex == pressedIndex;
            if (pressed) {
                paint.setColor(ColorUtils.compositeColors(COLOR_HIGHLIGHT, COLOR_BAR));
                canvas.drawRect(slot, paint);
            }
            if (i > 0) {
                canvas.drawRect(left - stroke / 2f, dividerTop, left + stroke / 2f,
                        dividerTop + dividerHeight, dividerPaint);
            }
            // Candidate label (1..9) like fcitx5 CandidateWord label.
            if (allIndex < 9) {
                labelPaint.setColor(COLOR_LABEL);
                labelPaint.setTypeface(regularTypeface);
                labelPaint.setTextSize(sp(9f));
                canvas.drawText(String.valueOf(allIndex + 1), left + dp(4f), dp(15f), labelPaint);
            }
            textPaint.setColor(COLOR_TEXT);
            textPaint.setTypeface(first ? mediumTypeface : regularTypeface);
            float textSize = 20f;
            int length = candidate.text.codePointCount(0, candidate.text.length());
            if (length >= 6) textSize = 12f;
            else if (length >= 5) textSize = 15f;
            else if (length >= 4) textSize = 17f;
            textPaint.setTextSize(sp(textSize));
            boolean hasComment = showComment && candidate.annotation != null
                    && !candidate.annotation.isEmpty() && cellWidth > dp(48f);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float cy = h / 2f - (fm.ascent + fm.descent) / 2f;
            if (hasComment) cy -= dp(6f);
            canvas.drawText(candidate.text, slot.centerX(), cy, textPaint);
            if (hasComment) {
                commentPaint.setColor(COLOR_COMMENT);
                commentPaint.setTypeface(regularTypeface);
                commentPaint.setTextSize(sp(9f));
                Paint.FontMetrics cfm = commentPaint.getFontMetrics();
                canvas.drawText(candidate.annotation, slot.centerX(),
                        h - dp(7f) - cfm.descent, commentPaint);
            }
        }
    }

    private void drawCentered(Canvas canvas, Drawable drawable, RectF area, int color, float halfDp) {
        float half = dp(halfDp);
        drawable.setTint(color);
        drawable.setBounds(Math.round(area.centerX() - half), Math.round(area.centerY() - half),
                Math.round(area.centerX() + half), Math.round(area.centerY() + half));
        drawable.draw(canvas);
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
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                longPressFired = false;
                if (leftArrow.contains(x, y) || expandRect.contains(x, y) || rightArrow.contains(x, y)) {
                    pressedIndex = -1;
                    return true;
                }
                pressedIndex = slotAt(x, y);
                if (pressedIndex >= 0) handler.postDelayed(longPressRunnable, 450);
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

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }
}
