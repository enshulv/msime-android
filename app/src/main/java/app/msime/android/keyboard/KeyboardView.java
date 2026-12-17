package app.msime.android.keyboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

import app.msime.android.R;

/**
 * Gboard-style Material 3 keyboard view: white rounded letter keys with digit
 * hints, tonal function keys, accent enter key, flat (no shadow) surfaces.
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

    private int COLOR_BG;
    private int COLOR_KEY;
    private int COLOR_KEY_PRESSED;
    private int COLOR_FN;
    private int COLOR_FN_PRESSED;
    private int COLOR_ACCENT;
    private int COLOR_ON_ACCENT;
    private int COLOR_ACCENT_PRESSED;
    private int COLOR_TEXT;
    private int COLOR_SUB;
    private int COLOR_FN_TEXT;
    private int COLOR_ICON;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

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
    private int symbolPageCount = 1;

    private KeyboardLayouts.Key pressedKey;
    private float downX, downY;
    private boolean longPressFired;
    private boolean swiped;
    private int swipeAction = -1;
    private boolean shiftActive;
    private String languageLabel = "中文";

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
        COLOR_BG = ContextCompat.getColor(context, R.color.kb_bg);
        COLOR_KEY = ContextCompat.getColor(context, R.color.kb_key);
        COLOR_KEY_PRESSED = ContextCompat.getColor(context, R.color.kb_key_pressed);
        COLOR_FN = ContextCompat.getColor(context, R.color.kb_fn);
        COLOR_FN_PRESSED = ContextCompat.getColor(context, R.color.kb_fn_pressed);
        COLOR_ACCENT = ContextCompat.getColor(context, R.color.kb_accent);
        COLOR_ON_ACCENT = ContextCompat.getColor(context, R.color.kb_on_accent);
        COLOR_ACCENT_PRESSED = ContextCompat.getColor(context, R.color.kb_accent_pressed);
        COLOR_TEXT = ContextCompat.getColor(context, R.color.kb_text);
        COLOR_SUB = ContextCompat.getColor(context, R.color.kb_sub);
        COLOR_FN_TEXT = ContextCompat.getColor(context, R.color.kb_fn_text);
        COLOR_ICON = ContextCompat.getColor(context, R.color.kb_icon);
        setBackgroundColor(COLOR_BG);
        setHapticFeedbackEnabled(true);
        textPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setColor(COLOR_SUB);
        paint.setColor(COLOR_KEY);
        iconPaint.setStyle(Paint.Style.FILL);
    }

    public void setListener(Listener listener) { this.listener = listener; }

    public void setLanguageLabel(String label) {
        if (label != null && !label.equals(languageLabel)) {
            languageLabel = label;
            invalidate();
        }
    }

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

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height;
        if (layout == LAYOUT_QWERTY) {
            height = (int) (width * 0.80f);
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
        float usable = w - pad * 2 - pad * 9;
        float unit = usable / 10f;
        for (int r = 0; r < rows.size(); r++) {
            List<KeyboardLayouts.Key> row = rows.get(r);
            float y = pad + r * (rowHeight + pad);
            if (layout == LAYOUT_QWERTY && r == 1) {
                // Gboard row 2 is inset: 9 keys of the same width as row 1, centred.
                float rowWidth = row.size() * unit + (row.size() - 1) * pad;
                float x = (w - rowWidth) / 2f;
                for (int c = 0; c < row.size(); c++) {
                    keyRects.get(r).get(c).set(x, y, x + unit, y + rowHeight);
                    x += unit + pad;
                }
                continue;
            }
            if (layout == LAYOUT_QWERTY) {
                // Rows 1/3/4 use unit-based widths (Gboard proportions).
                float totalWeight = 0;
                for (KeyboardLayouts.Key key : row) totalWeight += key.weight;
                float rowWidth = totalWeight * unit + (row.size() - 1) * pad;
                float x = (w - rowWidth) / 2f;
                for (int c = 0; c < row.size(); c++) {
                    float kw = unit * row.get(c).weight;
                    keyRects.get(r).get(c).set(x, y, x + kw, y + rowHeight);
                    x += kw + pad;
                }
                continue;
            }
            float totalWeight = 0;
            for (KeyboardLayouts.Key key : row) totalWeight += key.weight;
            float rowWidth = w - pad * 2;
            float inner = rowWidth - pad * (row.size() - 1);
            float x = pad;
            for (int c = 0; c < row.size(); c++) {
                float kw = inner * row.get(c).weight / totalWeight;
                keyRects.get(r).get(c).set(x, y, x + kw, y + rowHeight);
                x += kw + pad;
            }
        }
    }

    private void layoutSymbolRects(int w, int h) {
        float pad = dp(3);
        float tabHeight = dp(40);
        float gridHeight = h - tabHeight - pad;
        float rowHeight = (gridHeight - pad * (SYMBOL_ROWS + 1)) / SYMBOL_ROWS;
        float colWidth = (w - pad * (SYMBOL_COLS + 1)) / SYMBOL_COLS;
        for (int r = 0; r < symbolRows.size(); r++) {
            for (int c = 0; c < SYMBOL_COLS; c++) {
                float x = pad + c * (colWidth + pad);
                float y = pad + r * (rowHeight + pad);
                symbolRects.get(r).get(c).set(x, y, x + colWidth, y + rowHeight);
            }
        }
        groupRects.clear();
        int tabs = Math.min(8, groupNames.size());
        float tabWidth = (w - pad) / Math.max(1, tabs);
        for (int i = 0; i < tabs; i++) {
            float x = pad + i * tabWidth;
            groupRects.add(new RectF(x + pad, h - tabHeight + pad, x + tabWidth - pad * 2, h - pad * 2));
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
        float radius = 8 * density;
        for (int r = 0; r < rows.size(); r++) {
            for (int c = 0; c < rows.get(r).size(); c++) {
                KeyboardLayouts.Key key = rows.get(r).get(c);
                RectF rect = keyRects.get(r).get(c);
                boolean pressed = key == pressedKey;
                boolean accent = "enter".equals(key.code);
                if (accent) {
                    paint.setColor(pressed ? COLOR_ACCENT_PRESSED : COLOR_ACCENT);
                } else if (key.function) {
                    paint.setColor(pressed ? COLOR_FN_PRESSED : COLOR_FN);
                } else {
                    paint.setColor(pressed ? COLOR_KEY_PRESSED : COLOR_KEY);
                }
                canvas.drawRoundRect(rect, radius, radius, paint);

                if (!key.icon.isEmpty()) {
                    drawIcon(canvas, key.icon, rect, accent ? COLOR_ON_ACCENT : COLOR_ICON, density);
                    continue;
                }
                int textColor = accent ? COLOR_ON_ACCENT : (key.function ? COLOR_FN_TEXT : COLOR_TEXT);
                textPaint.setColor(textColor);
                float cx = rect.centerX();
                float cy = rect.centerY();
                String label = key.label;
                if ("space".equals(key.code)) {
                    label = languageLabel;
                }
                if ("letter:".length() == 7 && key.code.startsWith("letter:") && shiftActive) {
                    label = label.toUpperCase();
                }
                if (!key.subLabel.isEmpty()) {
                    if (key.code.startsWith("letter:")) {
                        // Gboard digit hint in the top-right corner.
                        subPaint.setColor(COLOR_SUB);
                        subPaint.setTextSize(10 * density);
                        canvas.drawText(key.subLabel, rect.right - 11 * density, rect.top + 16 * density, subPaint);
                        textPaint.setTextSize(21 * density);
                        Paint.FontMetrics fm = textPaint.getFontMetrics();
                        canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) / 2f + 2 * density, textPaint);
                    } else {
                        // Nine-key: big digit / label with letters below.
                        textPaint.setTextSize(24 * density);
                        canvas.drawText(label, cx, cy - 5 * density, textPaint);
                        subPaint.setColor(COLOR_SUB);
                        subPaint.setTextSize(10 * density);
                        canvas.drawText(key.subLabel, cx, cy + 16 * density, subPaint);
                    }
                } else {
                    float textSize = key.function ? 15 * density : 21 * density;
                    if (label.length() > 2) textSize = 13 * density;
                    if ("space".equals(key.code)) textSize = 16 * density;
                    textPaint.setTextSize(textSize);
                    textPaint.setFakeBoldText(shiftActive && key.code.startsWith("letter:"));
                    Paint.FontMetrics fm = textPaint.getFontMetrics();
                    canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint);
                    textPaint.setFakeBoldText(false);
                }
            }
        }
    }

    /** Draws Gboard-like keyboard icons with simple vector primitives. */
    private void drawIcon(Canvas canvas, String icon, RectF rect, int color, float density) {
        float cx = rect.centerX();
        float cy = rect.centerY();
        iconPaint.setColor(color);
        iconPaint.setStyle(Paint.Style.FILL);
        float s = density;
        switch (icon) {
            case "shift": {
                Path path = new Path();
                path.moveTo(cx, cy - 11 * s);
                path.lineTo(cx + 9 * s, cy - 1 * s);
                path.lineTo(cx + 4 * s, cy - 1 * s);
                path.lineTo(cx + 4 * s, cy + 6 * s);
                path.lineTo(cx - 4 * s, cy + 6 * s);
                path.lineTo(cx - 4 * s, cy - 1 * s);
                path.lineTo(cx - 9 * s, cy - 1 * s);
                path.close();
                canvas.drawPath(path, iconPaint);
                canvas.drawRoundRect(new RectF(cx - 8 * s, cy + 9 * s, cx + 8 * s, cy + 11.5f * s),
                        1 * s, 1 * s, iconPaint);
                break;
            }
            case "delete": {
                Path path = new Path();
                path.moveTo(cx - 12 * s, cy);
                path.lineTo(cx - 5 * s, cy - 8 * s);
                path.lineTo(cx + 10 * s, cy - 8 * s);
                path.quadTo(cx + 12 * s, cy - 8 * s, cx + 12 * s, cy - 6 * s);
                path.lineTo(cx + 12 * s, cy + 6 * s);
                path.quadTo(cx + 12 * s, cy + 8 * s, cx + 10 * s, cy + 8 * s);
                path.lineTo(cx - 5 * s, cy + 8 * s);
                path.close();
                canvas.drawPath(path, iconPaint);
                // White X cut-out drawn in the key background colour.
                iconPaint.setColor(COLOR_FN);
                iconPaint.setStyle(Paint.Style.STROKE);
                iconPaint.setStrokeWidth(2.2f * s);
                iconPaint.setStrokeCap(Paint.Cap.ROUND);
                canvas.drawLine(cx + 0.5f * s, cy - 3.5f * s, cx + 7 * s, cy + 3.5f * s, iconPaint);
                canvas.drawLine(cx + 7 * s, cy - 3.5f * s, cx + 0.5f * s, cy + 3.5f * s, iconPaint);
                iconPaint.setStyle(Paint.Style.FILL);
                break;
            }
            case "enter": {
                Path path = new Path();
                path.moveTo(cx - 9 * s, cy - 2 * s);
                path.lineTo(cx + 3 * s, cy - 2 * s);
                path.lineTo(cx + 3 * s, cy - 8 * s);
                path.lineTo(cx + 12 * s, cy);
                path.lineTo(cx + 3 * s, cy + 8 * s);
                path.lineTo(cx + 3 * s, cy + 2 * s);
                path.lineTo(cx - 9 * s, cy + 2 * s);
                path.close();
                canvas.drawPath(path, iconPaint);
                break;
            }
            case "globe": {
                iconPaint.setStyle(Paint.Style.STROKE);
                iconPaint.setStrokeWidth(1.7f * s);
                canvas.drawCircle(cx, cy, 10 * s, iconPaint);
                canvas.drawLine(cx - 10 * s, cy, cx + 10 * s, cy, iconPaint);
                RectF oval = new RectF(cx - 5 * s, cy - 10 * s, cx + 5 * s, cy + 10 * s);
                canvas.drawOval(oval, iconPaint);
                iconPaint.setStyle(Paint.Style.FILL);
                break;
            }
            default:
                break;
        }
    }

    private void drawSymbols(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        int panelBg = ContextCompat.getColor(getContext(), R.color.panel_bg);
        int panelItem = ContextCompat.getColor(getContext(), R.color.panel_item);
        int panelTab = ContextCompat.getColor(getContext(), R.color.panel_tab);
        int panelTabSelected = ContextCompat.getColor(getContext(), R.color.panel_tab_selected);
        int tabText = ContextCompat.getColor(getContext(), R.color.panel_tab_text);
        int tabTextSelected = ContextCompat.getColor(getContext(), R.color.panel_tab_text_selected);
        canvas.drawColor(panelBg);
        textPaint.setTextSize(22 * density);
        for (int r = 0; r < symbolRows.size(); r++) {
            for (int c = 0; c < SYMBOL_COLS; c++) {
                KeyboardLayouts.Key key = symbolRows.get(r).get(c);
                RectF rect = symbolRects.get(r).get(c);
                paint.setColor(key == pressedKey ? panelTabSelected : panelItem);
                canvas.drawRoundRect(rect, 10 * density, 10 * density, paint);
                if (key.label.isEmpty()) continue;
                textPaint.setColor(COLOR_TEXT);
                Paint.FontMetrics fm = textPaint.getFontMetrics();
                canvas.drawText(key.label, rect.centerX(), rect.centerY() - (fm.ascent + fm.descent) / 2f,
                        textPaint);
            }
        }
        textPaint.setTextSize(12 * density);
        int tabs = Math.min(8, groupNames.size());
        for (int i = 0; i < tabs; i++) {
            RectF rect = groupRects.get(i);
            paint.setColor(i == symbolGroup ? panelTabSelected : panelTab);
            canvas.drawRoundRect(rect, 16 * density, 16 * density, paint);
            textPaint.setColor(i == symbolGroup ? tabTextSelected : tabText);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            canvas.drawText(groupNames.get(i), rect.centerX(),
                    rect.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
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
                } else {
                    pressedKey = keyAt(x, y);
                }
                handler.postDelayed(longPressRunnable, 450);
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
                    return true;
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
