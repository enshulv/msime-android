package app.msime.android.core;

import android.content.Context;
import android.graphics.Color;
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

import java.util.ArrayList;
import java.util.List;

/** Simple grid panel used for emoji / kaomoji / clipboard / phrase pickers. */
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

    public PanelView(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setBackgroundColor(0xFFF1F5F9);
        setPadding(dp(4), dp(4), dp(4), dp(4));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        titleView = new TextView(context);
        titleView.setTextColor(0xFF1F2937);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        titleView.setPadding(dp(8), dp(4), dp(8), dp(4));
        LayoutParams titleParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(titleView, titleParams);
        TextView close = new TextView(context);
        close.setText("关闭");
        close.setTextColor(0xFF2563EB);
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        close.setPadding(dp(16), dp(6), dp(16), dp(6));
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
        gridView.setVerticalSpacing(dp(3));
        gridView.setHorizontalSpacing(dp(3));
        gridView.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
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
            tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            tab.setPadding(dp(12), dp(8), dp(12), dp(8));
            tab.setTextColor(i == selected ? Color.WHITE : Color.rgb(55, 65, 81));
            tab.setBackgroundColor(i == selected ? Color.rgb(37, 99, 235) : Color.rgb(226, 232, 240));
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
            view.setTextColor(Color.rgb(31, 41, 55));
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            view.setGravity(Gravity.CENTER);
            view.setPadding(dp(4), dp(10), dp(4), dp(10));
            view.setBackgroundColor(0xFFFFFFFF);
            return view;
        }
    }
}
