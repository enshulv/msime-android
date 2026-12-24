/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Emoji / symbol picker adapted from fcitx5-android input/picker/
 * PickerLayout.kt, PickerTabsUi.kt, PickerPageUi.kt, PickerPaginationUi.kt.
 * Rewritten in Java as a self-contained panel with tabs, paged grid, swipe
 * paging and an embedded action row (ABC / delete / space / return).
 */
package app.msime.android.core;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.res.ResourcesCompat;

import java.util.ArrayList;
import java.util.List;

import app.msime.android.R;
import app.msime.android.theme.ThemeManager;

/** fcitx5-style picker panel: tabs + paged grid + action row. */
public class PanelView extends LinearLayout {

    public interface Listener {
        void onItemTap(int index, String text);
        void onItemLongPress(int index, String text);
        void onClose();
        void onTabSelected(int index);
        void onBackspace();
        void onSpace();
        void onEnter();
        void onBackToKeyboard();
    }

    private int colorBg;
    private int colorText;
    private int colorDivider;
    private int colorTabInactive;
    private int colorKey;
    private int colorKeyText;
    private Typeface regular;
    private Typeface medium;

    private final HorizontalScrollView tabScroll;
    private final LinearLayout tabBar;
    private final List<TextView> tabViews = new ArrayList<>();
    private final PickerPageView pageView;
    private final LinearLayout actionBar;
    private Listener listener;
    private int selectedTab = 0;

    public PanelView(Context context) {
        super(context);
        applyPalette(context);
        setOrientation(VERTICAL);
        setBackgroundColor(colorBg);

        // Tab strip (fcitx5 PickerTabsUi: bold text, active = full opacity).
        tabScroll = new HorizontalScrollView(context);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabBar = new LinearLayout(context);
        tabBar.setOrientation(HORIZONTAL);
        tabBar.setGravity(Gravity.CENTER_VERTICAL);
        tabBar.setPadding(dp(6), 0, dp(6), 0);
        tabScroll.addView(tabBar);
        addView(tabScroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(dp(42))));

        pageView = new PickerPageView(context);
        addView(pageView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Embedded action row (fcitx5 PickerLayout embedded keyboard row).
        actionBar = new LinearLayout(context);
        actionBar.setOrientation(HORIZONTAL);
        actionBar.setPadding(dp(6), dp(4), dp(6), dp(8));
        actionBar.setGravity(Gravity.CENTER_VERTICAL);
        addView(actionBar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(dp(50))));
        buildActionBar();
    }

    private void buildActionBar() {
        actionBar.removeAllViews();
        addActionButton("ABC", 1.1f, () -> {
            if (listener != null) listener.onBackToKeyboard();
        });
        addActionButton("删除", 1.2f, () -> {
            if (listener != null) listener.onBackspace();
        });
        addActionButton("空格", 2.6f, () -> {
            if (listener != null) listener.onSpace();
        });
        addActionButton("回车", 1.2f, () -> {
            if (listener != null) listener.onEnter();
        });
    }

    private void addActionButton(String label, float weight, Runnable action) {
        TextView tv = new TextView(getContext());
        tv.setText(label);
        tv.setTextColor(colorKeyText);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tv.setTypeface(medium);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(pill(colorKey, dp(8)));
        tv.setOnClickListener(v -> action.run());
        LayoutParams lp = new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight);
        lp.setMargins(dp(4), dp(2), dp(4), dp(2));
        actionBar.addView(tv, lp);
    }

    public void setListener(Listener listener) { this.listener = listener; }

    public void refreshColors() {
        applyPalette(getContext());
        setBackgroundColor(colorBg);
        buildActionBar();
        updateTabColors();
        pageView.refreshColors();
        invalidate();
    }

    private void applyPalette(Context context) {
        ThemeManager.Palette pal = ThemeManager.keyboardPalette(context);
        colorBg = pal.keyboardColor;
        colorText = pal.candidateText;
        colorDivider = pal.divider;
        colorTabInactive = (pal.candidateText & 0x00FFFFFF) | 0x80000000;
        colorKey = pal.altKeyBackground;
        colorKeyText = pal.altKeyText;
        Typeface noto = ResourcesCompat.getFont(context, R.font.noto_sans_sc_regular);
        Typeface notoMedium = ResourcesCompat.getFont(context, R.font.noto_sans_sc_medium);
        regular = noto != null ? noto : Typeface.DEFAULT;
        medium = notoMedium != null ? notoMedium : Typeface.DEFAULT_BOLD;
    }

    public void setPageColumns(int columns) {
        pageView.setColumns(columns);
    }

    public void setTabs(List<String> names, int selected) {
        tabViews.clear();
        tabBar.removeAllViews();
        selectedTab = selected;
        if (names == null) return;
        for (int i = 0; i < names.size(); i++) {
            final int index = i;
            TextView tab = new TextView(getContext());
            tab.setText(names.get(i));
            tab.setTypeface(medium);
            tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(12), dp(8), dp(12), dp(8));
            tab.setSingleLine(true);
            tab.setOnClickListener(v -> {
                selectTab(index);
                if (listener != null) listener.onTabSelected(index);
            });
            tabBar.addView(tab, new LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            tabViews.add(tab);
        }
        updateTabColors();
    }

    public void selectTab(int index) {
        selectedTab = index;
        updateTabColors();
    }

    private void updateTabColors() {
        for (int i = 0; i < tabViews.size(); i++) {
            TextView tab = tabViews.get(i);
            tab.setTextColor(i == selectedTab ? colorText : colorTabInactive);
            tab.setTypeface(i == selectedTab ? medium : regular);
        }
    }

    public void setContent(String title, List<String> entries, List<String> notes) {
        pageView.setItems(entries, notes);
    }

    public int itemCount() { return pageView.itemCount(); }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private android.graphics.drawable.GradientDrawable pill(int color, int radius) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    private final class PickerPageView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint indicatorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final List<String> items = new ArrayList<>();
        private final List<String> notes = new ArrayList<>();
        private final List<RectF> cells = new ArrayList<>();
        private final List<Integer> cellIndices = new ArrayList<>();
        private int columns = 6;
        private int rows = 4;
        private int page = 0;
        private int pageSize = 24;
        private int pressedIndex = -1;
        private float downX;
        private boolean longPressFired;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Runnable longPressRunnable = new Runnable() {
            @Override
            public void run() {
                if (pressedIndex >= 0 && pressedIndex < items.size() && listener != null) {
                    longPressFired = true;
                    listener.onItemLongPress(pressedIndex, items.get(pressedIndex));
                }
            }
        };

        PickerPageView(Context context) {
            super(context);
            textPaint.setTextAlign(Paint.Align.CENTER);
            linePaint.setColor(colorDivider);
            refreshColors();
        }

        void refreshColors() {
            linePaint.setColor(colorDivider);
            indicatorPaint.setColor(colorText);
            invalidate();
        }

        void setColumns(int columns) {
            this.columns = Math.max(3, Math.min(10, columns));
            recomputePageSize();
            invalidate();
        }

        void setItems(List<String> entries, List<String> annotations) {
            items.clear();
            notes.clear();
            if (entries != null) items.addAll(entries);
            if (annotations != null) notes.addAll(annotations);
            page = 0;
            invalidate();
        }

        int itemCount() { return items.size(); }

        int pageCount() {
            return Math.max(1, (items.size() + pageSize - 1) / pageSize);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            rows = Math.max(1, Math.round((h - dp(6)) / dp(46)));
            recomputePageSize();
        }

        private void recomputePageSize() {
            pageSize = Math.max(1, columns * rows);
            if (page * pageSize >= items.size()) page = 0;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float cellW = w / columns;
            float cellH = dp(46);
            float gridH = rows * cellH;
            float top = Math.max(0, (h - gridH - dp(6)) / 2f);
            cells.clear();
            cellIndices.clear();
            int start = page * pageSize;
            int end = Math.min(items.size(), start + pageSize);
            textPaint.setTypeface(regular);
            for (int i = start; i < end; i++) {
                int local = i - start;
                int row = local / columns;
                int col = local % columns;
                RectF cell = new RectF(col * cellW, top + row * cellH,
                        (col + 1) * cellW, top + (row + 1) * cellH);
                cells.add(cell);
                cellIndices.add(i);
                if (i == pressedIndex) {
                    paint.setColor(colorKey);
                    canvas.drawRoundRect(cell.left + dp(2), cell.top + dp(2),
                            cell.right - dp(2), cell.bottom - dp(2), dp(10), dp(10), paint);
                }
                String text = items.get(i);
                textPaint.setColor(colorText);
                float size = 24f;
                int len = text.codePointCount(0, text.length());
                if (len >= 5) size = 12f;
                else if (len >= 3) size = 15f;
                else if (len == 2) size = 19f;
                textPaint.setTextSize(sp(size));
                Paint.FontMetrics fm = textPaint.getFontMetrics();
                canvas.drawText(text, cell.centerX(),
                        cell.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
            }
            // Picker pagination indicator (thin line at the bottom).
            int pages = pageCount();
            if (pages > 1) {
                float barY = h - dp(2);
                float trackH = Math.max(1f, dp(1.5f));
                linePaint.setColor(colorDivider);
                canvas.drawRect(0, barY, w, barY + trackH, linePaint);
                float seg = w / pages;
                paint.setColor(colorText);
                canvas.drawRect(page * seg, barY, (page + 1) * seg, barY + trackH, paint);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX();
            float y = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = x;
                    longPressFired = false;
                    pressedIndex = -1;
                    for (int i = 0; i < cells.size(); i++) {
                        if (cells.get(i).contains(x, y)) {
                            pressedIndex = cellIndices.get(i);
                            handler.postDelayed(longPressRunnable, 450);
                            break;
                        }
                    }
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    handler.removeCallbacks(longPressRunnable);
                    float dx = x - downX;
                    if (Math.abs(dx) > getWidth() * 0.15f) {
                        if (dx < 0 && page + 1 < pageCount()) page++;
                        else if (dx > 0 && page > 0) page--;
                        pressedIndex = -1;
                        invalidate();
                        return true;
                    }
                    int idx = pressedIndex;
                    pressedIndex = -1;
                    invalidate();
                    if (longPressFired) return true;
                    if (idx >= 0 && idx < items.size() && listener != null) {
                        listener.onItemTap(idx, items.get(idx));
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
}
