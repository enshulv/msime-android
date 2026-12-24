/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Adapted from fcitx5-android input/popup/PopupComponent.kt,
 * PopupEntryUi.kt, PopupKeyboardUi.kt, PopupMenuUi.kt and PopupPreset.kt.
 * Rewritten in Java as a lightweight overlay hosted inside the IME window.
 */
package app.msime.android.keyboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.core.content.res.ResourcesCompat;

import java.util.ArrayList;
import java.util.List;

import app.msime.android.R;
import app.msime.android.theme.ThemeManager;

/**
 * Key press preview bubble, long-press alternate-key keyboard and popup menu.
 * The preview and alt keyboard are drawn in an overlay FrameLayout on top of
 * the IME panel so the finger can drag across them; menus use PopupWindow.
 */
public final class KeyPopup {

    public static final class MenuItem {
        public final String label;
        public final Runnable action;

        public MenuItem(String label, Runnable action) {
            this.label = label;
            this.action = action;
        }
    }

    private final FrameLayout overlay;
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Typeface regular;
    private Typeface medium;

    private int colorPopupBg;
    private int colorPopupText;
    private int colorAltText;
    private int colorActiveBg;
    private int colorActiveFg;
    private int colorDivider;

    private PreviewView previewView;
    private AltKeyboardView altView;
    private PopupWindow menuWindow;

    private String[] altItems;
    private int altFocused = -1;

    public KeyPopup(FrameLayout overlay) {
        this.overlay = overlay;
        overlay.setClickable(false);
        overlay.setFocusable(false);
        refreshColors();
    }

    public void refreshColors() {
        Context ctx = overlay.getContext();
        ThemeManager.Palette pal = ThemeManager.keyboardPalette(ctx);
        colorPopupBg = pal.popupBackground;
        colorPopupText = pal.popupText;
        colorAltText = pal.altKeyText;
        colorActiveBg = pal.activeBackground;
        colorActiveFg = pal.activeForeground;
        colorDivider = pal.divider;
        bgPaint.setColor(colorPopupBg);
        textPaint.setColor(colorPopupText);
        subPaint.setColor(colorAltText);
        Typeface noto = ResourcesCompat.getFont(ctx, R.font.noto_sans_sc_regular);
        Typeface notoMedium = ResourcesCompat.getFont(ctx, R.font.noto_sans_sc_medium);
        if (noto != null) regular = noto;
        if (notoMedium != null) medium = notoMedium;
        if (regular != null) {
            textPaint.setTypeface(regular);
            subPaint.setTypeface(regular);
        }
        dismissPreview();
        dismissAlt();
    }

    // ------------------------------------------------------------------
    // Preview bubble
    // ------------------------------------------------------------------

    public void showPreview(RectF keyRectInOverlay, String main, String sub) {
        dismissAlt();
        Context ctx = overlay.getContext();
        if (previewView == null) {
            previewView = new PreviewView(ctx);
            overlay.addView(previewView);
        }
        previewView.setContent(main == null ? "" : main, sub == null ? "" : sub);
        int overlayW = overlay.getWidth() > 0 ? overlay.getWidth() : 1080;
        int overlayH = overlay.getHeight() > 0 ? overlay.getHeight() : 1920;
        int width = Math.max(dp(ctx, 38), Math.round(keyRectInOverlay.width()));
        int height = dp(ctx, 48);
        float cx = keyRectInOverlay.centerX();
        int left = Math.round(cx - width / 2f);
        left = Math.max(dp(ctx, 2), Math.min(overlayW - width - dp(ctx, 2), left));
        int top = Math.round(keyRectInOverlay.top) - height - dp(ctx, 4);
        if (top < 0) top = Math.min(overlayH - height, Math.round(keyRectInOverlay.bottom) + dp(ctx, 4));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, height);
        lp.leftMargin = left;
        lp.topMargin = Math.max(0, top);
        previewView.setLayoutParams(lp);
        previewView.setVisibility(View.VISIBLE);
        previewView.invalidate();
    }

    public void dismissPreview() {
        if (previewView != null) previewView.setVisibility(View.GONE);
    }

    // ------------------------------------------------------------------
    // Alternate key keyboard
    // ------------------------------------------------------------------

    /** Shows the long-press popup keyboard above/around the trigger key. */
    public void showAltKeyboard(RectF keyRectInOverlay, String[] items) {
        dismissPreview();
        if (items == null || items.length == 0) return;
        dismissAlt();
        Context ctx = overlay.getContext();
        // Cap to 12 entries (2 rows of 6), like fcitx5's 2-row popup keyboard.
        int count = Math.min(items.length, 12);
        altItems = new String[count];
        System.arraycopy(items, 0, altItems, 0, count);
        altFocused = 0;
        if (altView == null) {
            altView = new AltKeyboardView(ctx);
            overlay.addView(altView);
        }
        altView.setItems(altItems, keyRectInOverlay);
        altView.setVisibility(View.VISIBLE);
        altView.invalidate();
    }

    public void dismissAlt() {
        altFocused = -1;
        altItems = null;
        if (altView != null) altView.setVisibility(View.GONE);
    }

    public boolean isAltShowing() {
        return altView != null && altView.getVisibility() == View.VISIBLE;
    }

    /**
     * Updates focus while the finger moves. Coordinates are in overlay space.
     * Returns true if the gesture is still inside the popup (or within the
     * generous cancel margin), false if it moved far enough to cancel.
     */
    public boolean onMove(float overlayX, float overlayY) {
        if (!isAltShowing() || altItems == null) return true;
        int index = altView.hitTest(overlayX, overlayY);
        if (index == AltKeyboardView.OUTSIDE_CANCEL) {
            if (altFocused != -1) {
                altFocused = -1;
                altView.setFocused(-1);
            }
            return false;
        }
        if (index >= 0 && index != altFocused) {
            altFocused = index;
            altView.setFocused(index);
        }
        return true;
    }

    /** Returns the focused alternate text (or null if cancelled) and hides the popup. */
    public String commitAlt() {
        String result = null;
        if (altFocused >= 0 && altItems != null && altFocused < altItems.length) {
            result = altItems[altFocused];
        }
        dismissAlt();
        return result;
    }

    public float toOverlayX(float rawX) {
        int[] loc = new int[2];
        overlay.getLocationOnScreen(loc);
        return rawX - loc[0];
    }

    public float toOverlayY(float rawY) {
        int[] loc = new int[2];
        overlay.getLocationOnScreen(loc);
        return rawY - loc[1];
    }

    // ------------------------------------------------------------------
    // Popup menu (PopupWindow)
    // ------------------------------------------------------------------

    public void showMenu(View anchor, List<MenuItem> items) {
        if (items == null || items.isEmpty()) return;
        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        showMenuAt(anchor, loc[0] + anchor.getWidth() / 2, loc[1], items);
    }

    public void showMenuAt(View anchor, int screenX, int screenY, List<MenuItem> items) {
        if (items == null || items.isEmpty()) return;
        dismissMenu();
        Context ctx = overlay.getContext();
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(colorPopupBg);
        bg.setCornerRadius(dp(ctx, 12));
        list.setBackground(bg);
        int padV = dp(ctx, 4);
        list.setPadding(dp(ctx, 4), padV, dp(ctx, 4), padV);
        for (MenuItem item : items) {
            TextView tv = new TextView(ctx);
            tv.setText(item.label);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            tv.setTextColor(colorPopupText);
            tv.setTypeface(regular != null ? regular : Typeface.DEFAULT);
            tv.setGravity(Gravity.CENTER_VERTICAL);
            tv.setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10));
            tv.setMinWidth(dp(ctx, 132));
            TypedValue ripple = new TypedValue();
            if (ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) {
                tv.setBackgroundResource(ripple.resourceId);
            }
            tv.setOnClickListener(v -> {
                dismissMenu();
                if (item.action != null) item.action.run();
            });
            list.addView(tv);
        }
        menuWindow = new PopupWindow(list, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        menuWindow.setBackgroundDrawable(new ColorDrawable(0));
        menuWindow.setOutsideTouchable(true);
        menuWindow.setElevation(dp(ctx, 4));
        int[] screen = new int[2];
        anchor.getLocationOnScreen(screen);
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        list.measure(View.MeasureSpec.makeMeasureSpec(screenW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST));
        int menuW = list.getMeasuredWidth();
        int menuH = list.getMeasuredHeight();
        int x = Math.max(0, Math.min(screenW - menuW, screenX - menuW / 2));
        int y = screenY - menuH - dp(ctx, 8);
        if (y < 0) y = Math.min(screenH - menuH, screenY + dp(ctx, 8));
        menuWindow.showAtLocation(anchor, Gravity.TOP | Gravity.START, x, y);
    }

    public void dismissMenu() {
        if (menuWindow != null) {
            try {
                menuWindow.dismiss();
            } catch (Exception ignored) {
            }
            menuWindow = null;
        }
    }

    public void dismissAll() {
        dismissPreview();
        dismissAlt();
        dismissMenu();
    }

    private int dp(Context ctx, float value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------------
    // Inner views
    // ------------------------------------------------------------------

    private final class PreviewView extends View {
        private String main = "";
        private String sub = "";

        PreviewView(Context context) {
            super(context);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        void setContent(String main, String sub) {
            this.main = main;
            this.sub = sub;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float radius = dp(getContext(), 8);
            bgPaint.setColor(colorPopupBg);
            bgPaint.setShadowLayer(dp(getContext(), 2), 0, dp(getContext(), 1), 0x40000000);
            canvas.drawRoundRect(new RectF(0, 0, w, h), radius, radius, bgPaint);
            bgPaint.clearShadowLayer();
            textPaint.setColor(colorPopupText);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(medium != null ? medium : Typeface.DEFAULT_BOLD);
            textPaint.setTextSize(sp(getContext(), 23));
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float cy = h / 2f - (fm.ascent + fm.descent) / 2f;
            if (!sub.isEmpty() && main.length() == 1) {
                cy -= dp(getContext(), 4);
                canvas.drawText(main, w / 2f, cy, textPaint);
                subPaint.setColor(colorAltText);
                subPaint.setTextAlign(Paint.Align.CENTER);
                subPaint.setTextSize(sp(getContext(), 10));
                canvas.drawText(sub, w / 2f, h - dp(getContext(), 8), subPaint);
            } else {
                canvas.drawText(main, w / 2f, cy, textPaint);
            }
        }
    }

    private final class AltKeyboardView extends View {
        static final int OUTSIDE_CANCEL = -2;
        private static final int NONE = -1;

        private String[] items = new String[0];
        private int columns = 1;
        private int rows = 1;
        private int cellW;
        private int cellH;
        private final RectF container = new RectF();
        private final List<RectF> cells = new ArrayList<>();
        private int focused = 0;
        private RectF triggerRect = new RectF();

        AltKeyboardView(Context context) {
            super(context);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        void setItems(String[] items, RectF trigger) {
            this.items = items;
            this.triggerRect.set(trigger);
            int count = items.length;
            columns = Math.min(count, 6);
            rows = (count + columns - 1) / columns;
            cellW = dp(getContext(), 42);
            cellH = dp(getContext(), 42);
            int pad = dp(getContext(), 4);
            int popupW = columns * cellW + pad * 2;
            int popupH = rows * cellH + pad * 2;
            int overlayW = overlay.getWidth() > 0 ? overlay.getWidth() : 1080;
            int overlayH = overlay.getHeight() > 0 ? overlay.getHeight() : 1920;
            float cx = trigger.centerX();
            int left = Math.round(cx - popupW / 2f);
            left = Math.max(pad, Math.min(overlayW - popupW - pad, left));
            int top = Math.round(trigger.top) - popupH - pad;
            if (top < 0) top = Math.min(overlayH - popupH, Math.round(trigger.bottom) + pad);
            container.set(left, Math.max(0, top), left + popupW, Math.max(0, top) + popupH);
            cells.clear();
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < columns; c++) {
                    int idx = r * columns + c;
                    if (idx >= items.length) continue;
                    float l = container.left + pad + c * cellW;
                    float t = container.top + pad + r * cellH;
                    cells.add(new RectF(l, t, l + cellW, t + cellH));
                }
            }
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            setLayoutParams(lp);
        }

        void setFocused(int index) {
            focused = index;
            invalidate();
        }

        /** Returns cell index, NONE if inside container but no cell, OUTSIDE_CANCEL if far. */
        int hitTest(float x, float y) {
            float margin = dp(getContext(), 24);
            if (x < container.left - margin || x > container.right + margin
                    || y < container.top - margin || y > container.bottom + margin) {
                return OUTSIDE_CANCEL;
            }
            for (int i = 0; i < cells.size(); i++) {
                if (cells.get(i).contains(x, y)) return i;
            }
            // Inside container padding: clamp to nearest cell.
            int col = (int) Math.floor((x - container.left - dp(getContext(), 4)) / cellW);
            int row = (int) Math.floor((y - container.top - dp(getContext(), 4)) / cellH);
            col = Math.max(0, Math.min(columns - 1, col));
            row = Math.max(0, Math.min(rows - 1, row));
            int idx = row * columns + col;
            return Math.min(idx, items.length - 1);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (items.length == 0) return;
            float radius = dp(getContext(), 8);
            bgPaint.setColor(colorPopupBg);
            bgPaint.setShadowLayer(dp(getContext(), 2), 0, dp(getContext(), 1), 0x40000000);
            canvas.drawRoundRect(container, radius, radius, bgPaint);
            bgPaint.clearShadowLayer();
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(regular != null ? regular : Typeface.DEFAULT);
            textPaint.setTextSize(sp(getContext(), 20));
            for (int i = 0; i < cells.size() && i < items.length; i++) {
                RectF cell = cells.get(i);
                boolean active = i == focused;
                if (active) {
                    bgPaint.setColor(colorActiveBg);
                    canvas.drawRoundRect(cell, radius, radius, bgPaint);
                }
                textPaint.setColor(active ? colorActiveFg : colorPopupText);
                Paint.FontMetrics fm = textPaint.getFontMetrics();
                canvas.drawText(items[i], cell.centerX(),
                        cell.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
            }
        }
    }

    private static float sp(Context ctx, float value) {
        return value * ctx.getResources().getDisplayMetrics().scaledDensity;
    }
}
