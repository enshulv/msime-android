/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Full-page menu shown in place of the keyboard area (toolbar grid button).
 */
package app.msime.android.core;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.res.ResourcesCompat;

import java.util.List;

import app.msime.android.R;
import app.msime.android.theme.ThemeManager;

/** Page replacing the keyboard area: quick switches + navigation entries. */
public class MenuPanel extends LinearLayout {

    public static final class Item {
        public final String title;
        public final String subtitle;
        public final Runnable action;

        public Item(String title, String subtitle, Runnable action) {
            this.title = title;
            this.subtitle = subtitle;
            this.action = action;
        }
    }

    private int colorBg;
    private int colorText;
    private int colorHint;
    private int colorAccent;
    private int colorCard;
    private int colorDivider;
    private android.graphics.Typeface regular;
    private android.graphics.Typeface medium;

    private final TextView titleView;
    private final TextView closeView;
    private final View divider;
    private final ScrollView scroll;
    private final GridLayout grid;
    private Runnable onClose;

    public MenuPanel(Context context) {
        super(context);
        applyPalette(context);
        setOrientation(VERTICAL);
        setBackgroundColor(colorBg);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(14), 0, dp(8), 0);
        titleView = new TextView(context);
        titleView.setText("菜单");
        titleView.setTextColor(colorText);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        titleView.setTypeface(medium);
        header.addView(titleView, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        closeView = new TextView(context);
        closeView.setText("收起");
        closeView.setTextColor(colorAccent);
        closeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        closeView.setPadding(dp(10), dp(8), dp(10), dp(8));
        closeView.setOnClickListener(v -> {
            if (onClose != null) onClose.run();
        });
        header.addView(closeView);
        addView(header, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(dp(42))));

        divider = new View(context);
        divider.setBackgroundColor(colorDivider);
        addView(divider, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));

        scroll = new ScrollView(context);
        grid = new GridLayout(context);
        grid.setColumnCount(2);
        grid.setPadding(dp(8), dp(8), dp(8), dp(8));
        scroll.addView(grid, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    public void setOnClose(Runnable onClose) {
        this.onClose = onClose;
    }

    public void refreshColors() {
        applyPalette(getContext());
        setBackgroundColor(colorBg);
        titleView.setTextColor(colorText);
        closeView.setTextColor(colorAccent);
        divider.setBackgroundColor(colorDivider);
    }

    private void applyPalette(Context context) {
        ThemeManager.Palette pal = ThemeManager.keyboardPalette(context);
        colorBg = pal.keyboardColor;
        colorText = pal.keyText;
        colorHint = pal.candidateComment;
        colorAccent = pal.activeBackground;
        colorCard = pal.clipboardEntry;
        colorDivider = pal.divider;
        android.graphics.Typeface noto = ResourcesCompat.getFont(context, R.font.noto_sans_sc_regular);
        android.graphics.Typeface notoMedium = ResourcesCompat.getFont(context, R.font.noto_sans_sc_medium);
        regular = noto != null ? noto : android.graphics.Typeface.DEFAULT;
        medium = notoMedium != null ? notoMedium : android.graphics.Typeface.DEFAULT_BOLD;
    }

    public void setItems(List<Item> items) {
        grid.removeAllViews();
        if (items == null) return;
        int margin = dp(4);
        for (final Item item : items) {
            LinearLayout card = new LinearLayout(getContext());
            card.setOrientation(VERTICAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(14), dp(8), dp(14), dp(8));
            card.setMinimumHeight(dp(64));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(colorCard);
            bg.setCornerRadius(dp(12));
            card.setBackground(bg);
            card.setClickable(true);
            card.setFocusable(true);

            TextView title = new TextView(getContext());
            title.setText(item.title);
            title.setTextColor(colorText);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            title.setTypeface(medium);
            title.setSingleLine(true);
            card.addView(title);

            if (item.subtitle != null && !item.subtitle.isEmpty()) {
                TextView sub = new TextView(getContext());
                sub.setText(item.subtitle);
                sub.setTextColor(colorHint);
                sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                sub.setTypeface(regular);
                sub.setSingleLine(true);
                card.addView(sub);
            }
            card.setOnClickListener(v -> {
                if (item.action != null) item.action.run();
            });

            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = 0;
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            lp.setMargins(margin, margin, margin, margin);
            grid.addView(card, lp);
        }
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
