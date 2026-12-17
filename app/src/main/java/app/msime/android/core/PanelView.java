package app.msime.android.core;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

import app.msime.android.R;

/** Material 3 grid panel used for emoji / kaomoji / clipboard / phrase pickers. */
public class PanelView extends LinearLayout {

    public interface Listener {
        void onItemTap(int index, String text);
        void onItemLongPress(int index, String text);
        void onClose();
        void onTabSelected(int index);
    }

    private final TextView titleView;
    private final LinearLayout tabBar;
    private final GridView gridView;
    private final List<TextView> tabViews = new ArrayList<>();
    private final List<String> items = new ArrayList<>();
    private final List<String> annotations = new ArrayList<>();
    private Listener listener;
    private final Adapter adapter = new Adapter();

    private final int colorBg;
    private final int colorItem;
    private final int colorTab;
    private final int colorTabSelected;
    private final int colorTabText;
    private final int colorTabTextSelected;
    private final int colorText;
    private Typeface regularTypeface = Typeface.DEFAULT;
    private Typeface mediumTypeface = Typeface.DEFAULT_BOLD;

    public PanelView(Context context) {
        super(context);
        colorBg = ContextCompat.getColor(context, R.color.panel_bg);
        colorItem = ContextCompat.getColor(context, R.color.panel_item);
        colorTab = ContextCompat.getColor(context, R.color.panel_tab);
        colorTabSelected = ContextCompat.getColor(context, R.color.panel_tab_selected);
        colorTabText = ContextCompat.getColor(context, R.color.panel_tab_text);
        colorTabTextSelected = ContextCompat.getColor(context, R.color.panel_tab_text_selected);
        colorText = ContextCompat.getColor(context, R.color.cv_text);
        setOrientation(VERTICAL);
        setBackgroundColor(colorBg);
        setPadding(dp(6), dp(6), dp(6), dp(6));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        titleView = new TextView(context);
        titleView.setTextColor(colorText);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        Typeface notoMedium = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.noto_sans_sc_medium);
        Typeface noto = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.noto_sans_sc_regular);
        titleView.setTypeface(notoMedium != null ? notoMedium : Typeface.DEFAULT_BOLD);
        if (noto != null) regularTypeface = noto;
        if (notoMedium != null) mediumTypeface = notoMedium;
        titleView.setPadding(dp(10), dp(4), dp(8), dp(4));
        LayoutParams titleParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(titleView, titleParams);
        TextView close = new TextView(context);
        close.setText("关闭");
        close.setTextColor(ContextCompat.getColor(context, R.color.md_primary));
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        close.setPadding(dp(16), dp(8), dp(16), dp(8));
        close.setOnClickListener(v -> {
            if (listener != null) listener.onClose();
        });
        header.addView(close);
        addView(header, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        HorizontalScrollView tabScroll = new HorizontalScrollView(context);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabBar = new LinearLayout(context);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabScroll.addView(tabBar);
        addView(tabScroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        gridView = new GridView(context);
        gridView.setNumColumns(6);
        gridView.setAdapter(adapter);
        gridView.setVerticalSpacing(dp(4));
        gridView.setHorizontalSpacing(dp(4));
        gridView.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        gridView.setPadding(0, dp(6), 0, 0);
        gridView.setClipToPadding(false);
        gridView.setOnItemClickListener((AdapterView<?> parent, View view, int position, long id) -> {
            if (listener != null && position < items.size()) listener.onItemTap(position, items.get(position));
        });
        gridView.setOnItemLongClickListener((AdapterView<?> parent, View view, int position, long id) -> {
            if (listener != null && position < items.size()) listener.onItemLongPress(position, items.get(position));
            return true;
        });
        addView(gridView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    public void setListener(Listener listener) { this.listener = listener; }

    public void setTabs(List<String> names, int selected) {
        tabViews.clear();
        tabBar.removeAllViews();
        if (names == null) return;
        for (int i = 0; i < names.size(); i++) {
            final int index = i;
            TextView tab = new TextView(getContext());
            tab.setText(names.get(i));
            tab.setTypeface(mediumTypeface);
            tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(14), dp(7), dp(14), dp(7));
            tab.setBackground(pill(i == selected ? colorTabSelected : colorTab));
            tab.setTextColor(i == selected ? colorTabTextSelected : colorTabText);
            tab.setOnClickListener(v -> {
                if (listener != null) listener.onTabSelected(index);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(dp(2), dp(2), dp(2), dp(2));
            tabBar.addView(tab, params);
            tabViews.add(tab);
        }
    }

    public void setContent(String title, List<String> entries, List<String> notes) {
        titleView.setText(title);
        items.clear();
        annotations.clear();
        if (entries != null) items.addAll(entries);
        if (notes != null) annotations.addAll(notes);
        adapter.notifyDataSetChanged();
    }

    public int itemCount() { return items.size(); }

    private GradientDrawable pill(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(18));
        return drawable;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private class Adapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int position) { return items.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            TextView view = convertView instanceof TextView ? (TextView) convertView : new TextView(getContext());
            view.setText(items.get(position));
            view.setTextColor(colorText);
            view.setTypeface(regularTypeface);
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            view.setGravity(Gravity.CENTER);
            view.setPadding(dp(4), dp(10), dp(4), dp(10));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(colorItem);
            bg.setCornerRadius(dp(12));
            view.setBackground(bg);
            return view;
        }
    }
}
