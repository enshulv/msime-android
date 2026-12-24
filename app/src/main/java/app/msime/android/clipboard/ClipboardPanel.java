/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Clipboard window adapted from fcitx5-android input/clipboard/ClipboardUi.kt,
 * ClipboardEntryUi.kt and ClipboardStateMachine.kt.
 */
package app.msime.android.clipboard;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.res.ResourcesCompat;

import java.util.ArrayList;
import java.util.List;

import app.msime.android.R;
import app.msime.android.theme.ThemeManager;

/** fcitx5-style clipboard history list with pinning, empty state and delete-all. */
public class ClipboardPanel extends LinearLayout {

    public interface Listener {
        void onEntryTap(String text);
        void onEntryLongPress(String text);
        void onDeleteAll();
        void onClose();
        void onBackspace();
        void onSpace();
        void onEnter();
        void onBackToKeyboard();
    }

    private int colorBg;
    private int colorEntry;
    private int colorText;
    private int colorHint;
    private int colorAccent;
    private int colorDivider;
    private android.graphics.Typeface regular;
    private android.graphics.Typeface medium;

    private final TextView titleView;
    private final TextView deleteAllView;
    private final TextView closeView;
    private final ScrollView scroll;
    private final LinearLayout list;
    private final TextView emptyView;
    private final LinearLayout actionBar;

    private Listener listener;
    private final List<ClipboardHistory.Entry> entries = new ArrayList<>();

    public ClipboardPanel(Context context) {
        super(context);
        applyPalette(context);
        setOrientation(VERTICAL);
        setBackgroundColor(colorBg);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(14), 0, dp(8), 0);
        titleView = new TextView(context);
        titleView.setText("剪贴板");
        titleView.setTextColor(colorText);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        titleView.setTypeface(medium);
        header.addView(titleView, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        deleteAllView = new TextView(context);
        deleteAllView.setText("清空");
        deleteAllView.setTextColor(colorAccent);
        deleteAllView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        deleteAllView.setPadding(dp(10), dp(8), dp(10), dp(8));
        deleteAllView.setOnClickListener(v -> {
            if (listener != null) listener.onDeleteAll();
        });
        header.addView(deleteAllView);
        closeView = new TextView(context);
        closeView.setText("收起");
        closeView.setTextColor(colorAccent);
        closeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        closeView.setPadding(dp(10), dp(8), dp(10), dp(8));
        closeView.setOnClickListener(v -> {
            if (listener != null) listener.onClose();
        });
        header.addView(closeView);
        addView(header, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(dp(42))));

        View divider = new View(context);
        divider.setBackgroundColor(colorDivider);
        addView(divider, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));

        scroll = new ScrollView(context);
        list = new LinearLayout(context);
        list.setOrientation(VERTICAL);
        list.setPadding(dp(8), dp(8), dp(8), dp(8));
        scroll.addView(list, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        emptyView = new TextView(context);
        emptyView.setText("剪贴板历史为空\n复制文本后会显示在这里");
        emptyView.setTextColor(colorHint);
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        emptyView.setTypeface(regular);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setLineSpacing(0, 1.3f);
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        addView(emptyView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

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
        tv.setTextColor(colorText);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tv.setTypeface(medium);
        tv.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(colorEntry);
        bg.setCornerRadius(dp(8));
        tv.setBackground(bg);
        tv.setOnClickListener(v -> action.run());
        LayoutParams lp = new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight);
        lp.setMargins(dp(4), dp(2), dp(4), dp(2));
        actionBar.addView(tv, lp);
    }

    public void setListener(Listener listener) { this.listener = listener; }

    public void refreshColors() {
        applyPalette(getContext());
        setBackgroundColor(colorBg);
        titleView.setTextColor(colorText);
        deleteAllView.setTextColor(colorAccent);
        closeView.setTextColor(colorAccent);
        emptyView.setTextColor(colorHint);
        buildActionBar();
        setEntries(entries);
    }

    private void applyPalette(Context context) {
        ThemeManager.Palette pal = ThemeManager.keyboardPalette(context);
        colorBg = pal.keyboardColor;
        colorEntry = pal.clipboardEntry;
        colorText = pal.keyText;
        colorHint = pal.candidateComment;
        colorAccent = pal.activeBackground;
        colorDivider = pal.divider;
        android.graphics.Typeface noto = ResourcesCompat.getFont(context, R.font.noto_sans_sc_regular);
        android.graphics.Typeface notoMedium = ResourcesCompat.getFont(context, R.font.noto_sans_sc_medium);
        regular = noto != null ? noto : android.graphics.Typeface.DEFAULT;
        medium = notoMedium != null ? notoMedium : android.graphics.Typeface.DEFAULT_BOLD;
    }

    public void setEntries(List<ClipboardHistory.Entry> listEntries) {
        entries.clear();
        if (listEntries != null) entries.addAll(listEntries);
        list.removeAllViews();
        boolean empty = entries.isEmpty();
        scroll.setVisibility(empty ? View.GONE : View.VISIBLE);
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        deleteAllView.setVisibility(empty ? View.GONE : View.VISIBLE);
        for (final ClipboardHistory.Entry entry : entries) {
            TextView row = new TextView(getContext());
            String prefix = entry.pinned ? "置顶 · " : "";
            row.setText(prefix + entry.text);
            row.setTextColor(colorText);
            row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            row.setTypeface(regular);
            row.setMaxLines(4);
            row.setEllipsize(TextUtils.TruncateAt.END);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(colorEntry);
            bg.setCornerRadius(dp(10));
            row.setBackground(bg);
            row.setOnClickListener(v -> {
                if (listener != null) listener.onEntryTap(entry.text);
            });
            row.setOnLongClickListener(v -> {
                if (listener != null) listener.onEntryLongPress(entry.text);
                return true;
            });
            LayoutParams lp = new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(2), 0, dp(2));
            list.addView(row, lp);
        }
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
