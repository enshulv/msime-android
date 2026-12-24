/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Interaction model (press preview, long-press alt keyboard, swipe symbols,
 * key repeat, sound/haptic feedback, theme tokens) adapted from fcitx5-android
 * input/keyboard/KeyView.kt, CustomGestureView.kt, KeyDef.kt, KeyDefPreset.kt.
 * Layout geometry keeps the measured Gboard proportions of this project.
 */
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
import android.view.MotionEvent;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.ColorUtils;

import java.util.ArrayList;
import java.util.List;

import app.msime.android.R;
import app.msime.android.input.InputFeedbacks;
import app.msime.android.settings.SettingsStore;
import app.msime.android.theme.ThemeManager;

public class KeyboardView extends View {

    public interface Listener {
        void onKey(KeyboardLayouts.Key key, int action);
        void onHeightChanged();
    }

    public static final int LAYOUT_QWERTY = 0;
    public static final int LAYOUT_NINE_KEY = 1;
    public static final int LAYOUT_ZHUYIN = 3;

    private static final int REPEAT_INTERVAL_MS = 50;
    // Extra breathing room below the last key row inside the panel.
    private static final float BOTTOM_INSET_DP = 5f;

    private int COLOR_BG;
    private int COLOR_KEY;
    private int COLOR_KEY_PRESSED;
    private int COLOR_FN;
    private int COLOR_FN_PRESSED;
    private int COLOR_ACCENT;
    private int COLOR_ACCENT_PRESSED;
    private int COLOR_ON_ACCENT;
    private int COLOR_TEXT;
    private int COLOR_SUB;
    private int COLOR_FN_TEXT;
    private int COLOR_ICON;
    private int COLOR_KEY_SHADOW;
    private int COLOR_SPACE;
    private int COLOR_SPACE_PRESSED;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Typeface regularTypeface = Typeface.DEFAULT;
    private Typeface mediumTypeface = Typeface.DEFAULT_BOLD;
    private Drawable iconShift;
    private Drawable iconDelete;
    private Drawable iconEnter;
    private Drawable iconSearch;
    private Drawable iconArrow;
    private Drawable iconGlobe;
    private Drawable iconMood;

    private String enterIcon = "enter";
    private boolean enterIsSearch = false;

    private int layout = LAYOUT_QWERTY;
    private List<List<KeyboardLayouts.Key>> rows = new ArrayList<>();
    private final List<List<RectF>> keyRects = new ArrayList<>();

    private KeyboardLayouts.Key pressedKey;
    private RectF pressedRect;
    private float downX, downY;
    private float spaceLastX, spaceAccum;
    private boolean longPressFired;
    private boolean repeating;
    private boolean swiped;
    private int swipeAction = -1;
    private boolean shiftActive;
    private String languageLabel = "拼音";
    private boolean composingChinese = false;

    private KeyPopup keyPopup;
    private SettingsStore settings;

    // Appearance prefs (fcitx5 ThemePrefs equivalents)
    private float keyRadiusPx;
    private float keyHMarginPx;
    private float keyVMarginPx;
    private boolean keyBorder;
    private boolean keyBorderStroke;
    private boolean popupOnKeyPress = true;
    private int swipeSymbolDirection = SettingsStore.SWIPE_SYMBOL_DOWN;
    private boolean spaceSwipeCursor = true;
    private int longPressDelay = 300;
    private int keyboardHeightPercent = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable longPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (pressedKey == null) return;
            longPressFired = true;
            InputFeedbacks.haptic(KeyboardView.this, true, false);
            String code = pressedKey.code;
            if (code != null && code.startsWith("letter:")) {
                String[] preset = KeyboardLayouts.popupPreset(KeyboardLayouts.codeLabel(code));
                if (preset != null && preset.length > 0 && keyPopup != null && pressedRect != null) {
                    keyPopup.dismissPreview();
                    keyPopup.showAltKeyboard(overlayRect(pressedRect), preset);
                } else if (listener != null) {
                    listener.onKey(pressedKey, KeyboardLayouts.ACTION_LONG_PRESS);
                }
            } else {
                if (keyPopup != null) keyPopup.dismissPreview();
                if (listener != null) listener.onKey(pressedKey, KeyboardLayouts.ACTION_LONG_PRESS);
            }
        }
    };

    private final Runnable repeatRunnable = new Runnable() {
        @Override
        public void run() {
            if (pressedKey == null || !"delete".equals(pressedKey.code)) return;
            if (!repeating) {
                repeating = true;
                InputFeedbacks.haptic(KeyboardView.this, true, false);
            }
            if (listener != null) listener.onKey(pressedKey, KeyboardLayouts.ACTION_TAP);
            handler.postDelayed(this, REPEAT_INTERVAL_MS);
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
        settings = new SettingsStore(context);
        loadPrefs(context);
        applyPalette(context);
        setBackgroundColor(android.graphics.Color.TRANSPARENT);
        setHapticFeedbackEnabled(false);
        setSoundEffectsEnabled(false);
        textPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setTextAlign(Paint.Align.CENTER);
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
        iconSearch = ContextCompat.getDrawable(context, R.drawable.ic_material_search);
        iconArrow = ContextCompat.getDrawable(context, R.drawable.ic_material_arrow_forward);
        iconGlobe = ContextCompat.getDrawable(context, R.drawable.ic_material_language);
        iconMood = ContextCompat.getDrawable(context, R.drawable.ic_material_mood);
    }

    private void loadPrefs(Context context) {
        keyRadiusPx = dp(ThemeManager.keyRadiusDp(context));
        keyHMarginPx = dp(ThemeManager.keyHMarginDp(context));
        keyVMarginPx = dp(ThemeManager.keyVMarginDp(context));
        keyBorder = ThemeManager.keyBorder(context);
        keyBorderStroke = ThemeManager.keyBorderStroke(context);
        popupOnKeyPress = settings.popupOnKeyPress();
        swipeSymbolDirection = settings.swipeSymbolDirection();
        spaceSwipeCursor = settings.spaceSwipeCursor();
        longPressDelay = settings.longPressDelay();
        keyboardHeightPercent = ThemeManager.keyboardHeightPercent(context);
    }

    /** Re-reads theme palette and interaction settings. */
    public void refreshColors() {
        Context context = getContext();
        settings = new SettingsStore(context);
        loadPrefs(context);
        applyPalette(context);
        if (keyPopup != null) keyPopup.refreshColors();
        requestLayout();
        invalidate();
    }

    private void applyPalette(Context context) {
        ThemeManager.Palette pal = ThemeManager.keyboardPalette(context);
        COLOR_BG = pal.keyboardColor;
        COLOR_KEY = pal.keyBackground;
        COLOR_KEY_PRESSED = ColorUtils.compositeColors(pal.keyPressHighlight, pal.keyBackground);
        COLOR_FN = pal.altKeyBackground;
        COLOR_FN_PRESSED = ColorUtils.compositeColors(pal.keyPressHighlight, pal.altKeyBackground);
        COLOR_ACCENT = pal.accentKeyBackground;
        COLOR_ACCENT_PRESSED = ColorUtils.compositeColors(pal.keyPressHighlight, pal.accentKeyBackground);
        COLOR_ON_ACCENT = pal.accentKeyText;
        COLOR_TEXT = pal.keyText;
        COLOR_SUB = pal.altKeyText;
        COLOR_FN_TEXT = pal.altKeyText;
        COLOR_ICON = pal.keyText;
        COLOR_KEY_SHADOW = pal.keyShadow;
        COLOR_SPACE = pal.spaceBar;
        COLOR_SPACE_PRESSED = ColorUtils.compositeColors(pal.keyPressHighlight, pal.spaceBar);
        subPaint.setColor(COLOR_SUB);
    }

    public void setListener(Listener listener) { this.listener = listener; }

    public void setKeyPopup(KeyPopup popup) {
        this.keyPopup = popup;
        if (popup != null) popup.refreshColors();
    }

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
        enterIsSearch = search;
        setEnterIcon(search ? "search" : "enter");
    }

    /** Enter key icon: "enter", "search", "send" (arrow_forward) or "next". */
    public void setEnterIcon(String icon) {
        String next = icon == null ? "enter" : icon;
        if (!next.equals(enterIcon)) {
            enterIcon = next;
            enterIsSearch = "search".equals(next);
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

    public void setShiftActive(boolean active) {
        shiftActive = active;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height;
        if (keyboardHeightPercent > 0) {
            int screenH = getResources().getDisplayMetrics().heightPixels;
            height = Math.round(screenH * keyboardHeightPercent / 100f);
        } else if (layout == LAYOUT_QWERTY) {
            // 4 rows x 50dp + 3 gaps x 12dp = 236dp, plus bottom inset.
            height = Math.round(dp(236) + dp(BOTTOM_INSET_DP));
        } else {
            height = Math.round(width * 0.95f + dp(BOTTOM_INSET_DP));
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
        float usableH = h - dp(BOTTOM_INSET_DP);
        if (layout == LAYOUT_QWERTY) {
            // Real-device Gboard metrics (411dp wide): 10 key columns of 35dp,
            // 6dp gaps, 5dp side margins, 50dp rows, 12dp vertical gaps.
            float side = dp(5f);
            float hGap = dp(6f);
            float vGap = dp(12f);
            float unit = (w - side * 2 - hGap * 9) / 10f;
            float rowHeight = (usableH - vGap * 3) / 4f;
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
        float pad = dp(6f);
        float vGap = dp(10f);
        int rowCount = rows.size();
        float rowHeight = (usableH - vGap * (rowCount - 1)) / Math.max(1, rowCount);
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

    /** Appearance rect (cell inset by the configured key margins). */
    private RectF appearanceRect(RectF cell, RectF out) {
        out.set(cell.left + keyHMarginPx, cell.top + keyVMarginPx,
                cell.right - keyHMarginPx, cell.bottom - keyVMarginPx);
        return out;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        boolean qwerty = layout == LAYOUT_QWERTY;
        RectF drawRect = new RectF();
        for (int r = 0; r < rows.size(); r++) {
            for (int c = 0; c < rows.get(r).size(); c++) {
                KeyboardLayouts.Key key = rows.get(r).get(c);
                RectF cell = keyRects.get(r).get(c);
                appearanceRect(cell, drawRect);
                boolean pressed = key == pressedKey;
                boolean circle = "circle".equals(key.icon);
                boolean isEnter = "enter".equals(key.code);
                boolean isSpace = "space".equals(key.code);
                float radius = keyRadiusPx;
                int bgColor;
                if (circle || isEnter) {
                    bgColor = pressed ? COLOR_ACCENT_PRESSED : COLOR_ACCENT;
                } else if (isSpace) {
                    bgColor = pressed ? COLOR_SPACE_PRESSED : COLOR_SPACE;
                } else if (key.function) {
                    bgColor = pressed ? COLOR_FN_PRESSED : COLOR_FN;
                } else {
                    bgColor = pressed ? COLOR_KEY_PRESSED : COLOR_KEY;
                }
                if (keyBorder && !keyBorderStroke) {
                    // Shadow / border layer under the key (fcitx5 shadowed key).
                    paint.setColor(COLOR_KEY_SHADOW);
                    canvas.drawRoundRect(drawRect.left, drawRect.top + dp(1), drawRect.right,
                            drawRect.bottom + dp(1), radius, radius, paint);
                }
                paint.setColor(bgColor);
                canvas.drawRoundRect(drawRect, radius, radius, paint);
                if (keyBorder && keyBorderStroke) {
                    strokePaint.setStyle(Paint.Style.STROKE);
                    strokePaint.setStrokeWidth(Math.max(1f, dp(1)));
                    strokePaint.setColor(COLOR_KEY_SHADOW);
                    canvas.drawRoundRect(drawRect, radius, radius, strokePaint);
                }

                if ("emoji_comma".equals(key.icon)) {
                    drawEmojiComma(canvas, drawRect);
                    continue;
                }
                if ("shift".equals(key.icon) && composingChinese) {
                    textPaint.setColor(COLOR_FN_TEXT);
                    textPaint.setTypeface(regularTypeface);
                    textPaint.setTextSize(sp(22f));
                    Paint.FontMetrics sfm = textPaint.getFontMetrics();
                    canvas.drawText("词", drawRect.centerX(),
                            drawRect.centerY() - (sfm.ascent + sfm.descent) / 2f, textPaint);
                    continue;
                }
                if (!key.icon.isEmpty() && !circle) {
                    String icon = isEnter ? enterIcon : key.icon;
                    int iconColor = (circle || isEnter) ? COLOR_ON_ACCENT
                            : (key.function ? COLOR_FN_TEXT : COLOR_ICON);
                    drawIcon(canvas, icon, drawRect, iconColor);
                    continue;
                }
                int textColor = (circle || isEnter) ? COLOR_ON_ACCENT
                        : (key.function ? COLOR_FN_TEXT : COLOR_TEXT);
                textPaint.setColor(textColor);
                textPaint.setTypeface(regularTypeface);
                float cx = drawRect.centerX();
                float cy = drawRect.centerY();
                String label = key.label;
                if (isSpace) label = languageLabel;
                if (key.code.startsWith("letter:") && shiftActive) label = label.toUpperCase();
                if (qwerty && !key.subLabel.isEmpty() && key.code.startsWith("letter:")) {
                    // Gboard hint: top-right corner, 11sp.
                    subPaint.setColor(COLOR_SUB);
                    subPaint.setTypeface(regularTypeface);
                    subPaint.setTextSize(sp(11f));
                    canvas.drawText(key.subLabel, drawRect.right - dp(6f), drawRect.top + dp(14f), subPaint);
                    textPaint.setTextSize(sp(26f));
                    Paint.FontMetrics fm = textPaint.getFontMetrics();
                    canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint);
                } else if (!qwerty && !key.subLabel.isEmpty() && !key.function) {
                    // Nine-key: big digit with letters underneath.
                    textPaint.setTextSize(sp(24f));
                    Paint.FontMetrics fm = textPaint.getFontMetrics();
                    canvas.drawText(label, cx, cy - dp(5f) - (fm.ascent + fm.descent) / 2f, textPaint);
                    subPaint.setColor(COLOR_SUB);
                    subPaint.setTypeface(regularTypeface);
                    subPaint.setTextSize(sp(10f));
                    canvas.drawText(key.subLabel, cx, cy + dp(16f), subPaint);
                } else {
                    float textSize = 26f;
                    if ("?123".equals(key.label)) textSize = 18f;
                    else if (isSpace) textSize = 13f;
                    else if (key.function) textSize = 18f;
                    else if (label.length() > 2) textSize = 14f;
                    textPaint.setTextSize(sp(textSize));
                    Paint.FontMetrics fm = textPaint.getFontMetrics();
                    canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint);
                }
            }
        }
    }

    private void drawEmojiComma(Canvas canvas, RectF rect) {
        if (iconMood != null) {
            float size = dp(18f);
            float cx = rect.centerX();
            float cy = rect.top + dp(17f);
            iconMood.setTint(COLOR_FN_TEXT);
            iconMood.setBounds(Math.round(cx - size / 2), Math.round(cy - size / 2),
                    Math.round(cx + size / 2), Math.round(cy + size / 2));
            iconMood.draw(canvas);
        }
        textPaint.setColor(COLOR_FN_TEXT);
        textPaint.setTypeface(regularTypeface);
        textPaint.setTextSize(sp(18f));
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        canvas.drawText("，", rect.centerX(), rect.bottom - dp(8f) - fm.descent, textPaint);
    }

    /** Draws official Material Icons centered in the key at a uniform 24dp. */
    private void drawIcon(Canvas canvas, String icon, RectF rect, int color) {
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
                drawable = iconSearch;
                break;
            case "send":
            case "next":
            case "go":
                drawable = iconArrow;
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

    // ------------------------------------------------------------------
    // Touch handling (fcitx5 CustomGestureView + KeyView model)
    // ------------------------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = x;
                downY = y;
                spaceLastX = x;
                spaceAccum = 0;
                longPressFired = false;
                repeating = false;
                swiped = false;
                swipeAction = -1;
                pressedKey = keyAt(x, y);
                pressedRect = null;
                if (pressedKey == null) return true;
                pressedRect = findRect(pressedKey);
                InputFeedbacks.haptic(this, false, false);
                InputFeedbacks.sound(getContext(), soundEffectFor(pressedKey));
                if (keyPopup != null && pressedRect != null && popupOnKeyPress) {
                    String c = pressedKey.code == null ? "" : pressedKey.code;
                    boolean symbolKey = c.startsWith("letter:") || c.startsWith("nine:")
                            || c.startsWith("punct:") || c.startsWith("zhuyin:");
                    if (symbolKey) {
                        String sub = c.startsWith("nine:") ? pressedKey.subLabel : pressedKey.subLabel;
                        keyPopup.showPreview(overlayRect(pressedRect), displayLabel(pressedKey), sub);
                    }
                }
                if ("delete".equals(pressedKey.code)) {
                    handler.postDelayed(repeatRunnable, longPressDelay);
                } else {
                    handler.postDelayed(longPressRunnable, longPressDelay);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (pressedKey == null) return true;
                if (keyPopup != null && keyPopup.isAltShowing()) {
                    keyPopup.onMove(keyPopup.toOverlayX(event.getRawX()),
                            keyPopup.toOverlayY(event.getRawY()));
                    return true;
                }
                float dx = x - downX;
                float dy = y - downY;
                float slop = dp(16);
                if ("space".equals(pressedKey.code) && spaceSwipeCursor) {
                    if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                        swiped = true;
                        handler.removeCallbacks(longPressRunnable);
                        if (keyPopup != null) keyPopup.dismissPreview();
                        float delta = x - spaceLastX;
                        spaceLastX = x;
                        spaceAccum += delta;
                        float step = dp(22);
                        while (spaceAccum > step) {
                            spaceAccum -= step;
                            if (listener != null) {
                                listener.onKey(pressedKey, KeyboardLayouts.ACTION_SWIPE_RIGHT);
                            }
                        }
                        while (spaceAccum < -step) {
                            spaceAccum += step;
                            if (listener != null) {
                                listener.onKey(pressedKey, KeyboardLayouts.ACTION_SWIPE_LEFT);
                            }
                        }
                    }
                    return true;
                }
                if (!swiped && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                    swiped = true;
                    handler.removeCallbacks(longPressRunnable);
                    if (keyPopup != null) keyPopup.dismissPreview();
                    if (Math.abs(dx) > Math.abs(dy)) {
                        swipeAction = dx > 0 ? KeyboardLayouts.ACTION_SWIPE_RIGHT
                                : KeyboardLayouts.ACTION_SWIPE_LEFT;
                    } else {
                        swipeAction = dy > 0 ? KeyboardLayouts.ACTION_SWIPE_DOWN
                                : KeyboardLayouts.ACTION_SWIPE_UP;
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                handler.removeCallbacks(longPressRunnable);
                handler.removeCallbacks(repeatRunnable);
                KeyboardLayouts.Key key = pressedKey;
                int swipe = swipeAction;
                boolean longPress = longPressFired;
                boolean wasRepeating = repeating;
                pressedKey = null;
                pressedRect = null;
                repeating = false;
                invalidate();
                if (keyPopup != null && keyPopup.isAltShowing()) {
                    String alt = keyPopup.commitAlt();
                    if (alt != null && listener != null) {
                        listener.onKey(new KeyboardLayouts.Key(alt, "", "raw:" + alt, 1f, false),
                                KeyboardLayouts.ACTION_TAP);
                    }
                    return true;
                }
                if (keyPopup != null) keyPopup.dismissPreview();
                if (key == null || listener == null) return true;
                InputFeedbacks.haptic(this, false, true);
                if (wasRepeating) return true;
                if (longPress) return true;
                if (swiped && "space".equals(key.code)) return true;
                if (swiped && swipe != -1) {
                    if (isLetterKey(key) && swipeSymbolDirection != SettingsStore.SWIPE_SYMBOL_NONE
                            && !key.subLabel.isEmpty()) {
                        int wanted = swipeSymbolDirection == SettingsStore.SWIPE_SYMBOL_DOWN
                                ? KeyboardLayouts.ACTION_SWIPE_DOWN
                                : KeyboardLayouts.ACTION_SWIPE_UP;
                        if (swipe == wanted) {
                            String sym = key.subLabel;
                            listener.onKey(new KeyboardLayouts.Key(sym, "", "raw:" + sym, 1f, false),
                                    KeyboardLayouts.ACTION_TAP);
                            return true;
                        }
                    }
                    listener.onKey(key, swipe);
                } else {
                    listener.onKey(key, KeyboardLayouts.ACTION_TAP);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                handler.removeCallbacks(longPressRunnable);
                handler.removeCallbacks(repeatRunnable);
                pressedKey = null;
                pressedRect = null;
                repeating = false;
                if (keyPopup != null) {
                    keyPopup.dismissAlt();
                    keyPopup.dismissPreview();
                }
                invalidate();
                return true;
            }
        }
        return super.onTouchEvent(event);
    }

    private boolean isLetterKey(KeyboardLayouts.Key key) {
        return key != null && key.code != null && key.code.startsWith("letter:");
    }

    private String displayLabel(KeyboardLayouts.Key key) {
        if (key == null) return "";
        if ("space".equals(key.code)) return languageLabel;
        String label = key.label;
        if (key.code.startsWith("letter:") && shiftActive) return label.toUpperCase();
        return label;
    }

    private InputFeedbacks.SoundEffect soundEffectFor(KeyboardLayouts.Key key) {
        if (key == null) return InputFeedbacks.SoundEffect.STANDARD;
        if ("space".equals(key.code)) return InputFeedbacks.SoundEffect.SPACE_BAR;
        if ("delete".equals(key.code)) return InputFeedbacks.SoundEffect.DELETE;
        if ("enter".equals(key.code)) return InputFeedbacks.SoundEffect.RETURN;
        return InputFeedbacks.SoundEffect.STANDARD;
    }

    private RectF findRect(KeyboardLayouts.Key key) {
        for (int r = 0; r < rows.size(); r++) {
            for (int c = 0; c < rows.get(r).size(); c++) {
                if (rows.get(r).get(c) == key) {
                    RectF out = new RectF();
                    appearanceRect(keyRects.get(r).get(c), out);
                    return out;
                }
            }
        }
        return null;
    }

    private RectF overlayRect(RectF rect) {
        int[] loc = new int[2];
        getLocationOnScreen(loc);
        RectF out = new RectF();
        out.left = keyPopup.toOverlayX(loc[0] + rect.left);
        out.top = keyPopup.toOverlayY(loc[1] + rect.top);
        out.right = keyPopup.toOverlayX(loc[0] + rect.right);
        out.bottom = keyPopup.toOverlayY(loc[1] + rect.bottom);
        return out;
    }

    private KeyboardLayouts.Key keyAt(float x, float y) {
        for (int r = 0; r < keyRects.size(); r++) {
            for (int c = 0; c < keyRects.get(r).size(); c++) {
                if (keyRects.get(r).get(c).contains(x, y)) return rows.get(r).get(c);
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
