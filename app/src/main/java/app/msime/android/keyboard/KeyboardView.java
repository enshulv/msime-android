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
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import java.util.ArrayList;
import java.util.List;

import app.msime.android.R;

/**
 * Gboard replica keyboard view, geometry measured from Gboard 18.6 on a
 * Xiaomi 12S Pro (411dp wide, 3.5 px/dp):
 *   key 35x50dp, h-gap 6dp, v-gap 12dp, side margin 5dp,
 *   shift / delete / ?123 / enter 55dp (stadium), space 157dp,
 *   corner radius 6dp, panel bg / key / function colours from the device.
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

    private Typeface regularTypeface = Typeface.DEFAULT;
    private Typeface mediumTypeface = Typeface.DEFAULT_BOLD;
    private Drawable iconShift;
    private Drawable iconDelete;
    private Drawable iconEnter;
    private Drawable iconGlobe;
    private Drawable iconMood;
    private boolean enterIsSearch = false;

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
    private String languageLabel = "拼音";
    private boolean composingChinese = false;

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
        setBackgroundColor(android.graphics.Color.TRANSPARENT);
        setHapticFeedbackEnabled(true);
        textPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setColor(COLOR_SUB);
        Typeface noto = ResourcesCompat.getFont(context, R.font.noto_sans_sc_regular);
        Typeface notoMedium = ResourcesCompat.getFont(context, R.font.noto_sans_sc_medium);
        if (noto != null) {
            regularTypeface = noto;
            textPaint.setTypeface(noto);
            subPaint.setTypeface(noto);
        }
        if (notoMedium != null) mediumTypeface = notoMedium;
        iconShift = ContextCompat.getDrawable(context, R.drawable.ic_material_arrow_upward);
        iconDelete = ContextCompat.getDrawable(context, R.drawable.ic_material_backspace);
        iconEnter = ContextCompat.getDrawable(context, R.drawable.ic_material_keyboard_return);
        iconGlobe = ContextCompat.getDrawable(context, R.drawable.ic_material_language);
        iconMood = ContextCompat.getDrawable(context, R.drawable.ic_material_mood);
    }

    public void setListener(Listener listener) { this.listener = listener; }

    public void setLanguageLabel(String label) {
        if (label != null && !label.equals(languageLabel)) {
            languageLabel = label;
            invalidate();
        }
    }

    public void setComposingChinese(boolean composing) {
        if (composingChinese != composing) {
            composingChinese = composing;
            invalidate();
        }
    }

    public void setEnterIsSearch(boolean search) {
        if (enterIsSearch != search) {
            enterIsSearch = search;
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
            // 4 rows x 50dp + 3 gaps x 12dp = 236dp.
            height = Math.round(dp(236));
        } else if (layout == LAYOUT_ZHUYIN || layout == LAYOUT_NINE_KEY) {
            height = Math.round(width * 0.95f);
        } else {
            height = Math.round(width * 0.95f);
        }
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
        if (layout == LAYOUT_QWERTY) {
            // Real-device Gboard metrics (411dp wide): 10 key columns of 35dp,
            // 6dp gaps, 5dp side margins, 50dp rows, 12dp vertical gaps.
            float side = dp(5f);
            float hGap = dp(6f);
            float vGap = dp(12f);
            float unit = (w - side * 2 - hGap * 9) / 10f;
            float rowHeight = (h - vGap * 3) / 4f;
            for (int r = 0; r < rows.size(); r++) {
                List<KeyboardLayouts.Key> row = rows.get(r);
                float y = r * (rowHeight + vGap);
                float totalWeight = 0;
                for (KeyboardLayouts.Key key : row) totalWeight += key.weight;
                float rowWidth = unit * totalWeight + hGap * (row.size() - 1);
                float x = (w - rowWidth) / 2f;
                for (int c = 0; c < row.size(); c++) {
                    float kw = unit * row.get(c).weight;
                    keyRects.get(r).get(c).set(x, y, x + kw, y + rowHeight);
                    x += kw + hGap;
                }
            }
            return;
        }
        // Nine-key / zhuyin: same tonal styling, Gboard-like gaps.
        float pad = dp(6f);
        float vGap = dp(10f);
        int rowCount = rows.size();
        float rowHeight = (h - vGap * (rowCount - 1)) / Math.max(1, rowCount);
        for (int r = 0; r < rows.size(); r++) {
            List<KeyboardLayouts.Key> row = rows.get(r);
            float totalWeight = 0;
            for (KeyboardLayouts.Key key : row) totalWeight += key.weight;
            float rowWidth = w - pad * 2;
            float inner = rowWidth - pad * (row.size() - 1);
            float x = pad;
            float y = r * (rowHeight + vGap);
            for (int c = 0; c < row.size(); c++) {
                float kw = inner * row.get(c).weight / totalWeight;
                keyRects.get(r).get(c).set(x, y, x + kw, y + rowHeight);
                x += kw + pad;
            }
        }
    }

    private void layoutSymbolRects(int w, int h) {
        float pad = dp(4);
        float tabHeight = dp(44);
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
        boolean qwerty = layout == LAYOUT_QWERTY;
        for (int r = 0; r < rows.size(); r++) {
            for (int c = 0; c < rows.get(r).size(); c++) {
                KeyboardLayouts.Key key = rows.get(r).get(c);
                RectF rect = keyRects.get(r).get(c);
                boolean pressed = key == pressedKey;
                boolean circle = "circle".equals(key.icon);
                boolean isEnter = "enter".equals(key.code);
                float radius = circle ? rect.height() / 2f : dp(6f);
                if (circle) {
                    paint.setColor(pressed ? COLOR_ACCENT_PRESSED : COLOR_ACCENT);
                } else if (key.function) {
                    paint.setColor(pressed ? COLOR_FN_PRESSED : COLOR_FN);
                } else {
                    paint.setColor(pressed ? COLOR_KEY_PRESSED : COLOR_KEY);
                }
                canvas.drawRoundRect(rect, radius, radius, paint);

                if ("emoji_comma".equals(key.icon)) {
                    drawEmojiComma(canvas, rect, density);
                    continue;
                }
                if ("shift".equals(key.icon) && composingChinese) {
                    // Gboard Chinese: while composing the shift key shows 词.
                    textPaint.setColor(COLOR_FN_TEXT);
                    textPaint.setTextSize(sp(22f));
                    Paint.FontMetrics sfm = textPaint.getFontMetrics();
                    canvas.drawText("词", rect.centerX(),
                            rect.centerY() - (sfm.ascent + sfm.descent) / 2f, textPaint);
                    continue;
                }
                if (!key.icon.isEmpty() && !circle) {
                    String icon = isEnter && enterIsSearch ? "search" : key.icon;
                    drawIcon(canvas, icon, rect, isEnter ? COLOR_ON_ACCENT : COLOR_ICON, density);
                    continue;
                }
                int textColor = circle ? COLOR_ON_ACCENT : (key.function ? COLOR_FN_TEXT : COLOR_TEXT);
                textPaint.setColor(textColor);
                float cx = rect.centerX();
                float cy = rect.centerY();
                String label = key.label;
                if ("space".equals(key.code)) label = languageLabel;
                if (key.code.startsWith("letter:") && shiftActive) label = label.toUpperCase();
                if (qwerty && !key.subLabel.isEmpty() && key.code.startsWith("letter:")) {
                    // Gboard hint: top-right corner, 11sp.
                    subPaint.setColor(COLOR_SUB);
                    subPaint.setTextSize(sp(11f));
                    canvas.drawText(key.subLabel, rect.right - dp(6f), rect.top + dp(14f), subPaint);
                    textPaint.setTextSize(sp(26f));
                    Paint.FontMetrics fm = textPaint.getFontMetrics();
                    canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint);
                } else if (!qwerty && !key.subLabel.isEmpty() && !key.function) {
                    // Nine-key: big digit with letters underneath.
                    textPaint.setTextSize(sp(24f));
                    canvas.drawText(label, cx, cy - dp(5f), textPaint);
                    subPaint.setColor(COLOR_SUB);
                    subPaint.setTextSize(sp(10f));
                    canvas.drawText(key.subLabel, cx, cy + dp(16f), subPaint);
                } else {
                    float textSize = 26f;
                    if ("?123".equals(key.label)) textSize = 18f;
                    else if ("space".equals(key.code)) textSize = 13f;
                    else if (key.function) textSize = 18f;
                    else if (label.length() > 2) textSize = 14f;
                    textPaint.setTextSize(sp(textSize));
                    Paint.FontMetrics fm = textPaint.getFontMetrics();
                    canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint);
                }
            }
        }
    }

    private void drawEmojiComma(Canvas canvas, RectF rect, float density) {
        if (iconMood != null) {
            float size = dp(18f);
            float cx = rect.centerX();
            float cy = rect.top + dp(17f);
            iconMood.setTint(COLOR_ICON);
            iconMood.setBounds(Math.round(cx - size / 2), Math.round(cy - size / 2),
                    Math.round(cx + size / 2), Math.round(cy + size / 2));
            iconMood.draw(canvas);
        }
        textPaint.setColor(COLOR_FN_TEXT);
        textPaint.setTextSize(sp(18f));
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        canvas.drawText("，", rect.centerX(), rect.bottom - dp(8f) - fm.descent, textPaint);
    }

    /** Draws official Material Icons centered in the key at a uniform 24dp. */
    private void drawIcon(Canvas canvas, String icon, RectF rect, int color, float density) {
        Drawable drawable;
        switch (icon) {
            case "shift":
                drawable = iconShift;
                break;
            case "delete":
                drawable = iconDelete;
                break;
            case "enter":
                drawable = iconEnter;
                break;
            case "search":
                drawable = ContextCompat.getDrawable(getContext(), R.drawable.ic_material_search);
                break;
            case "globe":
                drawable = iconGlobe;
                break;
            default:
                return;
        }
        if (drawable == null) return;
        float half = dp(12f);
        float cx = rect.centerX();
        float cy = rect.centerY();
        drawable.setTint(color);
        drawable.setBounds(Math.round(cx - half), Math.round(cy - half),
                Math.round(cx + half), Math.round(cy + half));
        drawable.draw(canvas);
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
        textPaint.setTextSize(sp(22f));
        for (int r = 0; r < symbolRows.size(); r++) {
            for (int c = 0; c < SYMBOL_COLS; c++) {
                KeyboardLayouts.Key key = symbolRows.get(r).get(c);
                RectF rect = symbolRects.get(r).get(c);
                paint.setColor(key == pressedKey ? panelTabSelected : panelItem);
                canvas.drawRoundRect(rect, dp(6f), dp(6f), paint);
                if (key.label.isEmpty()) continue;
                textPaint.setColor(COLOR_TEXT);
                Paint.FontMetrics fm = textPaint.getFontMetrics();
                canvas.drawText(key.label, rect.centerX(), rect.centerY() - (fm.ascent + fm.descent) / 2f,
                        textPaint);
            }
        }
        textPaint.setTextSize(sp(13f));
        int tabs = Math.min(8, groupNames.size());
        for (int i = 0; i < tabs; i++) {
            RectF rect = groupRects.get(i);
            paint.setColor(i == symbolGroup ? panelTabSelected : panelTab);
            canvas.drawRoundRect(rect, dp(18f), dp(18f), paint);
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

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }
}
