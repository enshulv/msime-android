package app.msime.android.keyboard;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Custom keyboard view: renders key rows and handles tap / long-press /
 * swipe gestures (nine-key swipe-up for digits, delete swipe-left to clear).
 */
public class KeyboardView extends View {

    public interface Listener {
        void onKey(KeyboardLayouts.Key key, int action);
        void onSymbolTap(String symbol);
        void onSymbolGroupSelected(int group);
        void onHeightChanged();
    }

    public static final int LAYOUT_QWERTY = 0;
    public static final int LAYOUT_NINE_KEY = 1;
    public static final int LAYOUT_SYMBOLS = 2;
    public static final int LAYOUT_ZHUYIN = 3;

    private int COLOR_BG = 0xFFECEFF3;
    private int COLOR_KEY = 0xFFFFFFFF;
    private int COLOR_KEY_PRESSED = 0xFFCBD5E1;
    private int COLOR_FN = 0xFFDCE3EC;
    private int COLOR_TEXT = 0xFF1F2937;
    private int COLOR_SUB = 0xFF6B7280;
    private int COLOR_ACCENT = 0xFF2563EB;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int layout = LAYOUT_QWERTY;
    private List<List<KeyboardLayouts.Key>> rows = new ArrayList<>();
    private final List<List<RectF>> keyRects = new ArrayList<>();
    private final List<List<KeyboardLayouts.Key>> symbolRows = new ArrayList<>();
    private final List<List<RectF>> symbolRects = new ArrayList<>();
    private final List<RectF> groupRects = new ArrayList<>();
    private List<String> groupNames = new ArrayList<>();
    private List<String> groupSymbols = new ArrayList<>();
    private int symbolGroup = 0;
    private int symbolPage = 0;
    private static final int SYMBOL_COLS = 8;
    private static final int SYMBOL_ROWS = 4;

    private KeyboardLayouts.Key pressedKey;
    private RectF pressedRect;
    private float downX, downY;
    private boolean longPressFired;
    private boolean swiped;
    private int swipeAction = -1;
    private boolean shiftActive;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable longPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (pressedKey == null || listener == null) return;
            longPressFired = true;
            listener.onKey(pressedKey, KeyboardLayouts.ACTION_LONG_PRESS);
        }
    };

    private Listener listener;

    public KeyboardView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public KeyboardView(Context context) {
        super(context);
        init(context);
    }

    private void init(Context context) {
        boolean night = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (night) {
            COLOR_BG = 0xFF111827;
            COLOR_KEY = 0xFF1F2937;
            COLOR_KEY_PRESSED = 0xFF374151;
            COLOR_FN = 0xFF273244;
            COLOR_TEXT = 0xFFF3F4F6;
            COLOR_SUB = 0xFF9CA3AF;
            COLOR_ACCENT = 0xFF60A5FA;
        }
        setBackgroundColor(COLOR_BG);
        setHapticFeedbackEnabled(true);
        textPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setColor(COLOR_SUB);
        paint.setColor(COLOR_KEY);
        groupNames.add("常用");
    }

    public void setListener(Listener listener) { this.listener = listener; }

    public void setLayout(int layout) {
        this.layout = layout;
        if (layout == LAYOUT_QWERTY) rows = KeyboardLayouts.qwerty();
        else if (layout == LAYOUT_NINE_KEY) rows = KeyboardLayouts.nineKey();
        else if (layout == LAYOUT_ZHUYIN) rows = KeyboardLayouts.zhuyin();
        keyRects.clear();
        for (List<KeyboardLayouts.Key> row : rows) {
            List<RectF> rects = new ArrayList<>();
            for (int i = 0; i < row.size(); i++) rects.add(new RectF());
            keyRects.add(rects);
        }
        relayoutIfSized();
        requestLayout();
        invalidate();
    }

    /** Recomputes key rectangles when the view already has a size (setLayout /
     * setSymbolGroups called after the first layout pass). */
    private void relayoutIfSized() {
        if (getWidth() > 0 && getHeight() > 0) {
            layoutRects(getWidth(), getHeight());
        }
    }

    public int getLayout() { return layout; }
    public boolean isSymbolLayout() { return layout == LAYOUT_SYMBOLS; }

    public void setShiftActive(boolean active) {
        shiftActive = active;
        invalidate();
    }

    public void setSymbolGroups(List<String> names, List<String> symbols) {
        this.groupNames = names;
        this.groupSymbols = symbols;
        this.symbolGroup = 0;
        this.symbolPage = 0;
        layout = LAYOUT_SYMBOLS;
        rebuildSymbols();
        relayoutIfSized();
        requestLayout();
        invalidate();
    }

    public void setSymbolGroup(int group) {
        this.symbolGroup = Math.max(0, Math.min(group, groupNames.size() - 1));
        this.symbolPage = 0;
        rebuildSymbols();
        relayoutIfSized();
        invalidate();
    }

    private void rebuildSymbols() {
        symbolRows.clear();
        symbolRects.clear();
        int perPage = SYMBOL_COLS * SYMBOL_ROWS;
        int start = symbolPage * perPage;
        for (int r = 0; r < SYMBOL_ROWS; r++) {
            List<KeyboardLayouts.Key> row = new ArrayList<>();
            List<RectF> rects = new ArrayList<>();
            for (int c = 0; c < SYMBOL_COLS; c++) {
                int index = start + r * SYMBOL_COLS + c;
                String symbol = index < groupSymbols.size() ? groupSymbols.get(index) : "";
                row.add(new KeyboardLayouts.Key(symbol, symbol.isEmpty() ? "" : "raw:" + symbol, 1f, false));
                rects.add(new RectF());
            }
            symbolRows.add(row);
            symbolRects.add(rects);
        }
        symbolPageCount = Math.max(1, (groupSymbols.size() + perPage - 1) / perPage);
    }

    private int symbolPageCount = 1;

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height;
        if (layout == LAYOUT_QWERTY) {
            height = (int) (width * 0.78f);
        } else if (layout == LAYOUT_ZHUYIN) {
            height = (int) (width * 0.95f);
        } else if (layout == LAYOUT_NINE_KEY) {
            height = (int) (width * 0.95f);
        } else {
            height = (int) (width * 0.95f);
        }
        int minHeight = (int) (260 * getResources().getDisplayMetrics().density);
        height = Math.max(height, minHeight);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutRects(w, h);
        if (listener != null) listener.onHeightChanged();
    }

    private void layoutRects(int w, int h) {
        if (layout == LAYOUT_SYMBOLS) {
            layoutSymbolRects(w, h);
            return;
        }
        float pad = dp(3);
        int rowCount = rows.size();
        float rowHeight = (h - pad * (rowCount + 1)) / Math.max(1, rowCount);
        for (int r = 0; r < rows.size(); r++) {
            List<KeyboardLayouts.Key> row = rows.get(r);
            float totalWeight = 0;
            for (KeyboardLayouts.Key key : row) totalWeight += key.weight;
            float x = pad;
            float usable = w - pad * 2 - pad * (row.size() - 1);
            float y = pad + r * (rowHeight + pad);
            for (int c = 0; c < row.size(); c++) {
                float kw = usable * row.get(c).weight / totalWeight;
                keyRects.get(r).get(c).set(x, y, x + kw, y + rowHeight);
                x += kw + pad;
            }
        }
    }

    private void layoutSymbolRects(int w, int h) {
        float pad = dp(3);
        float tabHeight = dp(40);
        float gridHeight = h - tabHeight - pad;
        int rowCount = SYMBOL_ROWS;
        float rowHeight = (gridHeight - pad * (rowCount + 1)) / rowCount;
        float colWidth = (w - pad * (SYMBOL_COLS + 1)) / SYMBOL_COLS;
        for (int r = 0; r < symbolRows.size(); r++) {
            for (int c = 0; c < SYMBOL_COLS; c++) {
                float x = pad + c * (colWidth + pad);
                float y = pad + r * (rowHeight + pad);
                symbolRects.get(r).get(c).set(x, y, x + colWidth, y + rowHeight);
            }
        }
        // Category tab bar at the bottom.
        groupRects.clear();
        int tabs = Math.min(8, groupNames.size());
        float tabWidth = (w - pad) / Math.max(1, tabs);
        for (int i = 0; i < tabs; i++) {
            float x = pad + i * tabWidth;
            groupRects.add(new RectF(x, h - tabHeight, x + tabWidth - pad, h - pad));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (layout == LAYOUT_SYMBOLS) {
            drawSymbols(canvas);
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        textPaint.setTextSize(22 * density);
        subPaint.setTextSize(10 * density);
        for (int r = 0; r < rows.size(); r++) {
            for (int c = 0; c < rows.get(r).size(); c++) {
                KeyboardLayouts.Key key = rows.get(r).get(c);
                RectF rect = keyRects.get(r).get(c);
                boolean pressed = key == pressedKey;
                paint.setColor(key.function ? COLOR_FN : COLOR_KEY);
                if (pressed) paint.setColor(COLOR_KEY_PRESSED);
                canvas.drawRoundRect(rect, 8 * density, 8 * density, paint);
                textPaint.setColor(key.function ? COLOR_TEXT : COLOR_TEXT);
                textPaint.setFakeBoldText(false);
                if (key.code.startsWith("letter:") && shiftActive) {
                    textPaint.setFakeBoldText(true);
                }
                String label = key.label;
                if (key.code.startsWith("letter:") && shiftActive) label = label.toUpperCase();
                float cx = rect.centerX();
                float cy = rect.centerY();
                if (!key.subLabel.isEmpty()) {
                    // Nine-key style: big digit / label with smaller letters below.
                    textPaint.setTextSize(24 * density);
                    canvas.drawText(label, cx, cy - 4 * density, textPaint);
                    subPaint.setColor(COLOR_SUB);
                    subPaint.setTextSize(10 * density);
                    canvas.drawText(key.subLabel, cx, cy + 15 * density, subPaint);
                } else {
                    float textSize = key.function ? 15 * density : 22 * density;
                    if (label.length() > 2) textSize = 13 * density;
                    textPaint.setTextSize(textSize);
                    Paint.FontMetrics fm = textPaint.getFontMetrics();
                    float baseline = cy - (fm.ascent + fm.descent) / 2f;
                    canvas.drawText(label, cx, baseline, textPaint);
                }
            }
        }
    }

    private void drawSymbols(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        textPaint.setTextSize(22 * density);
        for (int r = 0; r < symbolRows.size(); r++) {
            for (int c = 0; c < SYMBOL_COLS; c++) {
                KeyboardLayouts.Key key = symbolRows.get(r).get(c);
                RectF rect = symbolRects.get(r).get(c);
                paint.setColor(key == pressedKey ? COLOR_KEY_PRESSED : COLOR_KEY);
                canvas.drawRoundRect(rect, 6 * density, 6 * density, paint);
                if (key.label.isEmpty()) continue;
                textPaint.setColor(COLOR_TEXT);
                Paint.FontMetrics fm = textPaint.getFontMetrics();
                canvas.drawText(key.label, rect.centerX(), rect.centerY() - (fm.ascent + fm.descent) / 2f,
                        textPaint);
            }
        }
        // Category tabs.
        textPaint.setTextSize(11 * density);
        int tabs = Math.min(8, groupNames.size());
        for (int i = 0; i < tabs; i++) {
            RectF rect = groupRects.get(i);
            paint.setColor(i == symbolGroup ? COLOR_ACCENT : COLOR_FN);
            canvas.drawRoundRect(rect, 6 * density, 6 * density, paint);
            textPaint.setColor(i == symbolGroup ? Color.WHITE : COLOR_TEXT);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            String name = groupNames.get(i);
            canvas.drawText(name, rect.centerX(), rect.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = x;
                downY = y;
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                longPressFired = false;
                swiped = false;
                swipeAction = -1;
                if (layout == LAYOUT_SYMBOLS) {
                    pressedKey = symbolAt(x, y);
                    pressedRect = null;
                    handler.postDelayed(longPressRunnable, 500);
                } else {
                    pressedKey = keyAt(x, y);
                    handler.postDelayed(longPressRunnable, 450);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (pressedKey == null) return true;
                float dx = x - downX;
                float dy = y - downY;
                float slop = dp(18);
                if (!swiped && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                    swiped = true;
                    if (Math.abs(dx) > Math.abs(dy)) {
                        swipeAction = dx > 0 ? KeyboardLayouts.ACTION_SWIPE_RIGHT
                                : KeyboardLayouts.ACTION_SWIPE_LEFT;
                    } else {
                        swipeAction = dy > 0 ? KeyboardLayouts.ACTION_SWIPE_DOWN
                                : KeyboardLayouts.ACTION_SWIPE_UP;
                    }
                    handler.removeCallbacks(longPressRunnable);
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                handler.removeCallbacks(longPressRunnable);
                KeyboardLayouts.Key key = pressedKey;
                int swipe = swipeAction;
                boolean longPress = longPressFired;
                pressedKey = null;
                invalidate();
                if (key == null || listener == null) return true;
                if (layout == LAYOUT_SYMBOLS) {
                    if (!key.label.isEmpty()) {
                        if (swiped && swipe == KeyboardLayouts.ACTION_SWIPE_LEFT) {
                            listener.onKey(KeyboardLayouts.Key.fn("‹", "symbols_prev", 1f),
                                    KeyboardLayouts.ACTION_TAP);
                        } else {
                            listener.onSymbolTap(key.label);
                        }
                    }
                    return true;
                }
                if (longPress) {
                    return true; // already dispatched by the long-press runnable
                }
                if (swiped && swipe != -1) {
                    listener.onKey(key, swipe);
                } else {
                    listener.onKey(key, KeyboardLayouts.ACTION_TAP);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                handler.removeCallbacks(longPressRunnable);
                pressedKey = null;
                invalidate();
                return true;
            }
        }
        return super.onTouchEvent(event);
    }

    private KeyboardLayouts.Key keyAt(float x, float y) {
        for (int r = 0; r < keyRects.size(); r++) {
            for (int c = 0; c < keyRects.get(r).size(); c++) {
                if (keyRects.get(r).get(c).contains(x, y)) return rows.get(r).get(c);
            }
        }
        return null;
    }

    private KeyboardLayouts.Key symbolAt(float x, float y) {
        for (int i = 0; i < groupRects.size(); i++) {
            if (groupRects.get(i).contains(x, y)) {
                if (listener != null) listener.onSymbolGroupSelected(i);
                return null;
            }
        }
        for (int r = 0; r < symbolRects.size(); r++) {
            for (int c = 0; c < symbolRects.get(r).size(); c++) {
                if (symbolRects.get(r).get(c).contains(x, y)) return symbolRows.get(r).get(c);
            }
        }
        return null;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
