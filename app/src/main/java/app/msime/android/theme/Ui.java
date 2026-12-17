package app.msime.android.theme;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.materialswitch.MaterialSwitch;

/**
 * Small Material You widget helpers shared by the settings-style pages so
 * they keep Gboard's compact, refined list look.
 */
public final class Ui {

    private Ui() {}

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static int attrColor(Context c, int attr, int fallback) {
        TypedValue tv = new TypedValue();
        if (c.getTheme().resolveAttribute(attr, tv, true)) return tv.data;
        return fallback;
    }

    public static Typeface regular(Context c) {
        Typeface t = androidx.core.content.res.ResourcesCompat.getFont(c, app.msime.android.R.font.noto_sans_sc_regular);
        return t != null ? t : Typeface.DEFAULT;
    }

    public static Typeface medium(Context c) {
        Typeface t = androidx.core.content.res.ResourcesCompat.getFont(c, app.msime.android.R.font.noto_sans_sc_medium);
        return t != null ? t : Typeface.DEFAULT_BOLD;
    }

    /** Rounded filled card (20dp radius, surfaceContainerLow, no elevation). */
    public static MaterialCardView card(Context c) {
        MaterialCardView card = new MaterialCardView(c);
        card.setCardBackgroundColor(attrColor(c, com.google.android.material.R.attr.colorSurfaceContainerLow, 0xFFF0F5EE));
        card.setRadius(dp(c, 20));
        card.setCardElevation(0);
        card.setContentPadding(dp(c, 16), dp(c, 6), dp(c, 16), dp(c, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 12);
        card.setLayoutParams(lp);
        LinearLayout inner = new LinearLayout(c);
        inner.setOrientation(LinearLayout.VERTICAL);
        card.addView(inner, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    /** Small section label above a card (13sp primary Medium). */
    public static TextView sectionHeader(Context c, String text) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTypeface(medium(c));
        tv.setTextColor(attrColor(c, com.google.android.material.R.attr.colorPrimary, 0xFF2E6B4F));
        tv.setPadding(dp(c, 8), dp(c, 14), dp(c, 8), dp(c, 6));
        return tv;
    }

    /** Compact single-line settings row: icon + title (+ subtitle) + trailing view. */
    public static LinearLayout row(Context c, int iconRes, String title, String subtitle, View trailing,
                                   View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(c, 52));
        row.setPadding(0, dp(c, 6), 0, dp(c, 6));
        row.setClickable(true);
        row.setFocusable(true);
        TypedValue ripple = new TypedValue();
        if (c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) {
            row.setBackgroundResource(ripple.resourceId);
        }
        if (iconRes != 0) {
            ImageView icon = new ImageView(c);
            icon.setImageResource(iconRes);
            icon.setColorFilter(attrColor(c, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF414942));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(c, 22), dp(c, 22));
            ilp.setMargins(0, 0, dp(c, 14), 0);
            row.addView(icon, ilp);
        }
        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = new TextView(c);
        titleView.setText(title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        titleView.setTypeface(regular(c));
        titleView.setTextColor(attrColor(c, com.google.android.material.R.attr.colorOnSurface, 0xFF191D18));
        texts.addView(titleView);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = new TextView(c);
            sub.setText(subtitle);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            sub.setTypeface(regular(c));
            sub.setTextColor(attrColor(c, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF414942));
            texts.addView(sub);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (trailing != null) {
            row.addView(trailing, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (onClick != null) row.setOnClickListener(onClick);
        return row;
    }

    public static ImageView chevron(Context c) {
        ImageView chevron = new ImageView(c);
        chevron.setImageResource(app.msime.android.R.drawable.ic_material_chevron_right);
        chevron.setColorFilter(attrColor(c, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF414942));
        return chevron;
    }

    public static MaterialSwitch switchView(Context c) {
        MaterialSwitch sw = new MaterialSwitch(c);
        sw.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sw;
    }

    /** Switch row: title (+subtitle) on the left, MaterialSwitch on the right. */
    public static LinearLayout switchRow(Context c, String title, String subtitle, boolean checked,
                                         java.util.function.Consumer<Boolean> onChange) {
        MaterialSwitch sw = switchView(c);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> onChange.accept(isChecked));
        LinearLayout row = row(c, 0, title, subtitle, sw, null);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    /** Adds a value row to `parent`: title on the left, coloured value + chevron on the right. */
    public static TextView valueRow(LinearLayout parent, Context c, String title, String value, Runnable onClick) {
        TextView valueView = new TextView(c);
        valueView.setText(value);
        valueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        valueView.setTypeface(regular(c));
        valueView.setTextColor(attrColor(c, com.google.android.material.R.attr.colorPrimary, 0xFF2E6B4F));
        LinearLayout trailing = new LinearLayout(c);
        trailing.setOrientation(LinearLayout.HORIZONTAL);
        trailing.setGravity(Gravity.CENTER_VERTICAL);
        trailing.addView(valueView);
        ImageView chevron = chevron(c);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20));
        clp.setMargins(dp(c, 2), 0, 0, 0);
        trailing.addView(chevron, clp);
        LinearLayout row = row(c, 0, title, null, trailing, onClick != null ? v -> onClick.run() : null);
        parent.addView(row);
        return valueView;
    }

    /** Filled tonal button (Gboard pill style). */
    public static MaterialButton button(Context c, String text, boolean outlined) {
        MaterialButton b = new MaterialButton(c, null, outlined
                ? com.google.android.material.R.attr.materialButtonOutlinedStyle
                : com.google.android.material.R.attr.materialButtonStyle);
        b.setText(text);
        b.setAllCaps(false);
        b.setTypeface(regular(c));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setMinHeight(dp(c, 44));
        b.setInsetTop(dp(c, 4));
        b.setInsetBottom(dp(c, 4));
        return b;
    }

    public static GradientDrawable circle(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }
}
