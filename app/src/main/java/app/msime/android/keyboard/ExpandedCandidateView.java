/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Expanded candidate grid (paging + tabs/actions) adapted from
 * fcitx5-android input/candidates/expanded/ExpandedCandidateLayout.kt and
 * GridPagingCandidateViewAdapter.kt.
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
import app.msime.android.theme.ThemeManager;

/** Full-width grid of candidates with paging controls and an embedded action row. */
public class ExpandedCandidateView extends View {

    public interface Listener {
        void onCandidateSelected(int indexInAll);
        void onCandidateLongPress(int indexInAll, String text, float rawX, float rawY);
        void onBackspace();
        void onClose();
    }

    private static final int ROWS = 5;

    private int colorBg;
    private int colorText;
    private int colorComment;
    private int colorDivider;
    private int colorIcon;
    private int colorHighlight;
    private int colorBar;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint headerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Typeface regular = Typeface.DEFAULT;
    private Typeface medium = Typeface.DEFAULT_BOLD;
    private Drawable iconPrev;
    private Drawable iconNext;
    private Drawable iconDelete;
    private Drawable iconCollapse;

    private List<MsimeEngine.Candidate> candidates = new ArrayList<>();
    private int columns = 4;
    private int page = 0;
    private int pageSize = 20;
    private Listener listener;

    private final RectF prevRect = new RectF();
    private final RectF nextRect = new RectF();
    private final RectF deleteRect = new RectF();
    private final RectF closeRect = new RectF();
    private final List<RectF> cells = new ArrayList<>();
    private final List<Integer> cellIndices = new ArrayList<>();

    private int pressedIndex = -1;
    private int pressedButton = 0; // 0 none, 1 prev, 2 next, 3 delete, 4 close
    private float downX, downRawX, downRawY;
    private boolean longPressFired;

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

    public ExpandedCandidateView(Context context) {
        this(context, null);
    }

    public ExpandedCandidateView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context context) {
        applyPalette(context);
        linePaint.setColor(colorDivider);
        headerPaint.setColor(colorBar);
        textPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setTextAlign(Paint.Align.CENTER);
        Typeface noto = ResourcesCompat.getFont(context, R.font.noto_sans_sc_regular);
        Typeface notoMedium = ResourcesCompat.getFont(context, R.font.noto_sans_sc_medium);
        if (noto != null) {
            regular = noto;
            textPaint.setTypeface(noto);
            subPaint.setTypeface(noto);
        }
        if (notoMedium != null) medium = notoMedium;
        iconPrev = ContextCompat.getDrawable(context, R.drawable.ic_material_chevron_left);
        iconNext = ContextCompat.getDrawable(context, R.drawable.ic_material_chevron_right);
        iconDelete = ContextCompat.getDrawable(context, R.drawable.ic_material_backspace);
        iconCollapse = ContextCompat.getDrawable(context, R.drawable.ic_material_expand_more);
    }

    public void refreshColors() {
        applyPalette(getContext());
        linePaint.setColor(colorDivider);
        headerPaint.setColor(colorBar);
        invalidate();
    }

    private void applyPalette(Context context) {
        ThemeManager.Palette pal = ThemeManager.keyboardPalette(context);
        colorBg = pal.keyboardColor;
        colorBar = pal.barColor;
        colorText = pal.candidateText;
        colorComment = pal.candidateComment;
        colorDivider = pal.divider;
        colorIcon = pal.candidateText;
        colorHighlight = pal.keyPressHighlight;
    }

    public void setListener(Listener listener) { this.listener = listener; }

    public void setColumns(int columns) {
        this.columns = Math.max(3, Math.min(6, columns));
        updatePageSize();
    }

    private void updatePageSize() {
        pageSize = columns * ROWS;
    }

    public void setCandidates(List<MsimeEngine.Candidate> list) {
        this.candidates = list == null ? new ArrayList<>() : list;
        if (page * pageSize >= this.candidates.size()) page = 0;
        invalidate();
    }

    public void resetPage() {
        page = 0;
        invalidate();
    }

    public int getPageCount() {
        return Math.max(1, (candidates.size() + pageSize - 1) / pageSize);
    }

    public boolean hasCandidates() {
        return !candidates.isEmpty();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = Math.round(dp(264));
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float headerH = dp(42);
        canvas.drawColor(colorBg);
        canvas.drawRect(0, 0, w, headerH, headerPaint);
        canvas.drawRect(0, headerH, w, headerH + Math.max(1, dp(1)), linePaint);

        // Header buttons: prev / page / next | delete / collapse
        float btn = dp(42);
        prevRect.set(dp(4), 0, dp(4) + btn, headerH);
        nextRect.set(dp(4) + btn * 2, 0, dp(4) + btn * 3, headerH);
        deleteRect.set(w - btn * 2 - dp(4), 0, w - btn - dp(4), headerH);
        closeRect.set(w - btn - dp(4), 0, w - dp(4), headerH);
        drawIcon(canvas, iconPrev, prevRect, page > 0 ? colorIcon : (colorIcon & 0x00FFFFFF) | 0x55000000);
        drawIcon(canvas, iconNext, nextRect, page + 1 < getPageCount() ? colorIcon
                : (colorIcon & 0x00FFFFFF) | 0x55000000);
        drawIcon(canvas, iconDelete, deleteRect, colorIcon);
        drawIcon(canvas, iconCollapse, closeRect, colorIcon);

        textPaint.setColor(colorText);
        textPaint.setTypeface(medium);
        textPaint.setTextSize(sp(13));
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float pageY = headerH / 2f - (fm.ascent + fm.descent) / 2f;
        canvas.drawText((page + 1) + " / " + getPageCount(),
                dp(4) + btn * 1.5f, pageY, textPaint);

        cells.clear();
        cellIndices.clear();
        if (candidates.isEmpty()) {
            textPaint.setTypeface(regular);
            textPaint.setTextSize(sp(14));
            textPaint.setColor(colorComment);
            canvas.drawText("暂无候选", w / 2f, headerH + (h - headerH) / 2f, textPaint);
            return;
        }
        float gridTop = headerH + Math.max(1, dp(1));
        float gridH = h - gridTop;
        float cellW = w / columns;
        float cellH = gridH / ROWS;
        int start = page * pageSize;
        int end = Math.min(candidates.size(), start + pageSize);
        for (int i = start; i < end; i++) {
            int local = i - start;
            int row = local / columns;
            int col = local % columns;
            RectF cell = new RectF(col * cellW, gridTop + row * cellH,
                    (col + 1) * cellW, gridTop + (row + 1) * cellH);
            cells.add(cell);
            cellIndices.add(i);
            MsimeEngine.Candidate candidate = candidates.get(i);
            if (i == pressedIndex) {
                paint.setColor(ColorUtils.compositeColors(colorHighlight, colorBg));
                canvas.drawRect(cell, paint);
            }
            textPaint.setColor(colorText);
            textPaint.setTypeface(i == 0 ? medium : regular);
            float textSize = 18f;
            int len = candidate.text.codePointCount(0, candidate.text.length());
            if (len >= 6) textSize = 12f;
            else if (len >= 5) textSize = 14f;
            else if (len >= 4) textSize = 16f;
            textPaint.setTextSize(sp(textSize));
            Paint.FontMetrics tfm = textPaint.getFontMetrics();
            float cy = cell.centerY() - (tfm.ascent + tfm.descent) / 2f;
            boolean hasComment = candidate.annotation != null && !candidate.annotation.isEmpty();
            if (hasComment) cy -= dp(6f);
            canvas.drawText(candidate.text, cell.centerX(), cy, textPaint);
            if (hasComment) {
                subPaint.setColor(colorComment);
                subPaint.setTypeface(regular);
                subPaint.setTextSize(sp(9f));
                canvas.drawText(candidate.annotation, cell.centerX(),
                        cell.bottom - dp(5f), subPaint);
            }
        }
    }

    private void drawIcon(Canvas canvas, Drawable drawable, RectF area, int color) {
        if (drawable == null) return;
        float half = dp(11);
        drawable.setTint(color);
        drawable.setBounds(Math.round(area.centerX() - half), Math.round(area.centerY() - half),
                Math.round(area.centerX() + half), Math.round(area.centerY() + half));
        drawable.draw(canvas);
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
                pressedIndex = -1;
                pressedButton = 0;
                if (prevRect.contains(x, y)) pressedButton = 1;
                else if (nextRect.contains(x, y)) pressedButton = 2;
                else if (deleteRect.contains(x, y)) pressedButton = 3;
                else if (closeRect.contains(x, y)) pressedButton = 4;
                else {
                    for (int i = 0; i < cells.size(); i++) {
                        if (cells.get(i).contains(x, y)) {
                            pressedIndex = cellIndices.get(i);
                            handler.postDelayed(longPressRunnable, 450);
                            break;
                        }
                    }
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                handler.removeCallbacks(longPressRunnable);
                float dx = x - downX;
                if (Math.abs(dx) > getWidth() * 0.15f) {
                    if (dx < 0 && page + 1 < getPageCount()) page++;
                    else if (dx > 0 && page > 0) page--;
                    pressedIndex = -1;
                    pressedButton = 0;
                    invalidate();
                    return true;
                }
                int button = pressedButton;
                int idx = pressedIndex;
                pressedButton = 0;
                pressedIndex = -1;
                invalidate();
                if (longPressFired) return true;
                if (button == 1) {
                    if (page > 0) page--;
                    invalidate();
                } else if (button == 2) {
                    if (page + 1 < getPageCount()) page++;
                    invalidate();
                } else if (button == 3) {
                    if (listener != null) listener.onBackspace();
                } else if (button == 4) {
                    if (listener != null) listener.onClose();
                } else if (idx >= 0 && listener != null) {
                    listener.onCandidateSelected(idx);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPressRunnable);
                pressedIndex = -1;
                pressedButton = 0;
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
