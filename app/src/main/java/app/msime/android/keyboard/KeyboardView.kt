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
package app.msime.android.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import app.msime.android.input.InputFeedbacks
import app.msime.android.settings.SettingsStore
import app.msime.android.theme.ThemeManager
import java.util.Locale

class KeyboardView : View {
    interface Listener {
        fun onKey(key: KeyboardLayouts.Key, action: Int)
        fun onHeightChanged()
    }

    private var colorBg = 0
    private var colorKey = 0
    private var colorKeyPressed = 0
    private var colorFn = 0
    private var colorFnPressed = 0
    private var colorAccent = 0
    private var colorAccentPressed = 0
    private var colorOnAccent = 0
    private var colorText = 0
    private var colorSub = 0
    private var colorFnText = 0
    private var colorIcon = 0
    private var colorKeyShadow = 0
    private var colorSpace = 0
    private var colorSpacePressed = 0

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var regularTypeface: Typeface = Typeface.DEFAULT
    private var mediumTypeface: Typeface = Typeface.DEFAULT_BOLD
    private var iconShift: Drawable? = null
    private var iconDelete: Drawable? = null
    private var iconEnter: Drawable? = null
    private var iconSearch: Drawable? = null
    private var iconArrow: Drawable? = null
    private var iconGlobe: Drawable? = null
    private var iconMood: Drawable? = null

    private var enterIcon = "enter"
    private var enterIsSearch = false

    private var layout = LAYOUT_QWERTY
    private var rows: List<List<KeyboardLayouts.Key>> = ArrayList()
    private val keyRects = ArrayList<List<RectF>>()

    private var pressedKey: KeyboardLayouts.Key? = null
    private var pressedRect: RectF? = null
    private var downX = 0f
    private var downY = 0f
    private var spaceLastX = 0f
    private var spaceAccum = 0f
    private var longPressFired = false
    private var repeating = false
    private var swiped = false
    private var swipeAction = -1
    private var shiftActive = false
    private var languageLabel = "拼音"
    private var composingChinese = false

    private var keyPopup: KeyPopup? = null
    private lateinit var settings: SettingsStore

    private var keyRadiusPx = 0f
    private var keyHMarginPx = 0f
    private var keyVMarginPx = 0f
    private var keyBorder = false
    private var keyBorderStroke = false
    private var popupOnKeyPress = true
    private var swipeSymbolDirection = SettingsStore.SWIPE_SYMBOL_DOWN
    private var spaceSwipeCursor = true
    private var longPressDelay = 300
    private var keyboardHeightPercent = 0

    private val mainHandler = Handler(Looper.getMainLooper())

    private val longPressRunnable = Runnable {
        val key = pressedKey ?: return@Runnable
        longPressFired = true
        InputFeedbacks.haptic(this@KeyboardView, true, false)
        val code = key.code
        if (code.startsWith("letter:")) {
            val preset = KeyboardLayouts.popupPreset(KeyboardLayouts.codeLabel(code))
            val popup = keyPopup
            val rect = pressedRect
            if (preset != null && preset.isNotEmpty() && popup != null && rect != null) {
                popup.dismissPreview()
                popup.showAltKeyboard(overlayRect(popup, rect), preset)
            } else {
                listener?.onKey(key, KeyboardLayouts.ACTION_LONG_PRESS)
            }
        } else {
            keyPopup?.dismissPreview()
            listener?.onKey(key, KeyboardLayouts.ACTION_LONG_PRESS)
        }
    }

    private val repeatRunnable = object : Runnable {
        override fun run() {
            val key = pressedKey
            if (key == null || key.code != "delete") return
            if (!repeating) {
                repeating = true
                InputFeedbacks.haptic(this@KeyboardView, true, false)
            }
            listener?.onKey(key, KeyboardLayouts.ACTION_TAP)
            mainHandler.postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }

    private var listener: Listener? = null

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init(context)
    }

    constructor(context: Context) : super(context) {
        init(context)
    }

    private fun init(context: Context) {
        settings = SettingsStore(context)
        loadPrefs(context)
        applyPalette(context)
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        isHapticFeedbackEnabled = false
        isSoundEffectsEnabled = false
        textPaint.textAlign = Paint.Align.CENTER
        subPaint.textAlign = Paint.Align.CENTER
        val noto = ResourcesCompat.getFont(context, R.font.noto_sans_sc_regular)
        val notoMedium = ResourcesCompat.getFont(context, R.font.noto_sans_sc_medium)
        if (noto != null) {
            regularTypeface = noto
            textPaint.typeface = noto
            subPaint.typeface = noto
        }
        if (notoMedium != null) mediumTypeface = notoMedium
        iconShift = ContextCompat.getDrawable(context, R.drawable.ic_material_arrow_upward)
        iconDelete = ContextCompat.getDrawable(context, R.drawable.ic_material_backspace)
        iconEnter = ContextCompat.getDrawable(context, R.drawable.ic_material_keyboard_return)
        iconSearch = ContextCompat.getDrawable(context, R.drawable.ic_material_search)
        iconArrow = ContextCompat.getDrawable(context, R.drawable.ic_material_arrow_forward)
        iconGlobe = ContextCompat.getDrawable(context, R.drawable.ic_material_language)
        iconMood = ContextCompat.getDrawable(context, R.drawable.ic_material_mood)
    }

    private fun loadPrefs(context: Context) {
        keyRadiusPx = dp(ThemeManager.keyRadiusDp(context).toFloat())
        keyHMarginPx = dp(ThemeManager.keyHMarginDp(context).toFloat())
        keyVMarginPx = dp(ThemeManager.keyVMarginDp(context).toFloat())
        keyBorder = ThemeManager.keyBorder(context)
        keyBorderStroke = ThemeManager.keyBorderStroke(context)
        popupOnKeyPress = settings.popupOnKeyPress()
        swipeSymbolDirection = settings.swipeSymbolDirection()
        spaceSwipeCursor = settings.spaceSwipeCursor()
        longPressDelay = settings.longPressDelay()
        keyboardHeightPercent = ThemeManager.keyboardHeightPercent(context)
    }

    fun refreshColors() {
        val context = context
        settings = SettingsStore(context)
        loadPrefs(context)
        applyPalette(context)
        keyPopup?.refreshColors()
        requestLayout()
        invalidate()
    }

    private fun applyPalette(context: Context) {
        val pal = ThemeManager.keyboardPalette(context)
        colorBg = pal.keyboardColor
        colorKey = pal.keyBackground
        colorKeyPressed = ColorUtils.compositeColors(pal.keyPressHighlight, pal.keyBackground)
        colorFn = pal.altKeyBackground
        colorFnPressed = ColorUtils.compositeColors(pal.keyPressHighlight, pal.altKeyBackground)
        colorAccent = pal.accentKeyBackground
        colorAccentPressed = ColorUtils.compositeColors(pal.keyPressHighlight, pal.accentKeyBackground)
        colorOnAccent = pal.accentKeyText
        colorText = pal.keyText
        colorSub = pal.altKeyText
        colorFnText = pal.altKeyText
        colorIcon = pal.keyText
        colorKeyShadow = pal.keyShadow
        colorSpace = pal.spaceBar
        colorSpacePressed = ColorUtils.compositeColors(pal.keyPressHighlight, pal.spaceBar)
        subPaint.color = colorSub
    }

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun setKeyPopup(popup: KeyPopup?) {
        keyPopup = popup
        popup?.refreshColors()
    }

    fun setLanguageLabel(label: String?) {
        if (label != null && label != languageLabel) {
            languageLabel = label
            invalidate()
        }
    }

    fun setComposingChinese(composing: Boolean) {
        if (composingChinese != composing) {
            composingChinese = composing
            invalidate()
        }
    }

    fun setEnterIsSearch(search: Boolean) {
        enterIsSearch = search
        setEnterIcon(if (search) "search" else "enter")
    }

    fun setEnterIcon(icon: String?) {
        val next = icon ?: "enter"
        if (next != enterIcon) {
            enterIcon = next
            enterIsSearch = "search" == next
            invalidate()
        }
    }

    fun setLayout(layout: Int) {
        this.layout = layout
        if (layout == LAYOUT_QWERTY) {
            rows = KeyboardLayouts.qwerty()
        } else if (layout == LAYOUT_NINE_KEY) {
            rows = KeyboardLayouts.nineKey()
        } else if (layout == LAYOUT_ZHUYIN) {
            rows = KeyboardLayouts.zhuyin()
        }
        keyRects.clear()
        for (row in rows) {
            keyRects.add(List(row.size) { RectF() })
        }
        relayoutIfSized()
        requestLayout()
        invalidate()
    }

    private fun relayoutIfSized() {
        if (width > 0 && height > 0) {
            layoutRects(width, height)
        }
    }

    fun getLayout(): Int = layout

    fun setShiftActive(active: Boolean) {
        shiftActive = active
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = if (keyboardHeightPercent > 0) {
            val screenH = resources.displayMetrics.heightPixels
            Math.round(screenH * keyboardHeightPercent / 100f)
        } else if (layout == LAYOUT_QWERTY) {
            Math.round(dp(236f) + dp(BOTTOM_INSET_DP))
        } else {
            Math.round(width * 0.95f + dp(BOTTOM_INSET_DP))
        }
        setMeasuredDimension(width, height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutRects(w, h)
        listener?.onHeightChanged()
    }

    private fun layoutRects(w: Int, h: Int) {
        val usableH = h - dp(BOTTOM_INSET_DP)
        if (layout == LAYOUT_QWERTY) {
            val side = dp(5f)
            val hGap = dp(6f)
            val vGap = dp(12f)
            val unit = (w - side * 2 - hGap * 9) / 10f
            val rowHeight = (usableH - vGap * 3) / 4f
            for (r in rows.indices) {
                val row = rows[r]
                val y = r * (rowHeight + vGap)
                var totalWeight = 0f
                for (key in row) totalWeight += key.weight
                val rowWidth = unit * totalWeight + hGap * (row.size - 1)
                var x = (w - rowWidth) / 2f
                for (c in row.indices) {
                    val kw = unit * row[c].weight
                    keyRects[r][c].set(x, y, x + kw, y + rowHeight)
                    x += kw + hGap
                }
            }
            return
        }
        val pad = dp(6f)
        val vGap = dp(10f)
        val rowCount = rows.size
        val rowHeight = (usableH - vGap * (rowCount - 1)) / maxOf(1, rowCount)
        for (r in rows.indices) {
            val row = rows[r]
            var totalWeight = 0f
            for (key in row) totalWeight += key.weight
            val rowWidth = w - pad * 2
            val inner = rowWidth - pad * (row.size - 1)
            var x = pad
            val y = r * (rowHeight + vGap)
            for (c in row.indices) {
                val kw = inner * row[c].weight / totalWeight
                keyRects[r][c].set(x, y, x + kw, y + rowHeight)
                x += kw + pad
            }
        }
    }

    private fun appearanceRect(cell: RectF, out: RectF): RectF {
        out.set(
            cell.left + keyHMarginPx,
            cell.top + keyVMarginPx,
            cell.right - keyHMarginPx,
            cell.bottom - keyVMarginPx
        )
        return out
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val qwerty = layout == LAYOUT_QWERTY
        val drawRect = RectF()
        for (r in rows.indices) {
            for (c in rows[r].indices) {
                val key = rows[r][c]
                val cell = keyRects[r][c]
                appearanceRect(cell, drawRect)
                val pressed = key === pressedKey
                val circle = "circle" == key.icon
                val isEnter = "enter" == key.code
                val isSpace = "space" == key.code
                val radius = keyRadiusPx
                val bgColor = if (circle || isEnter) {
                    if (pressed) colorAccentPressed else colorAccent
                } else if (isSpace) {
                    if (pressed) colorSpacePressed else colorSpace
                } else if (key.function) {
                    if (pressed) colorFnPressed else colorFn
                } else {
                    if (pressed) colorKeyPressed else colorKey
                }
                if (keyBorder && !keyBorderStroke) {
                    paint.color = colorKeyShadow
                    canvas.drawRoundRect(
                        drawRect.left,
                        drawRect.top + dp(1f),
                        drawRect.right,
                        drawRect.bottom + dp(1f),
                        radius,
                        radius,
                        paint
                    )
                }
                paint.color = bgColor
                canvas.drawRoundRect(drawRect, radius, radius, paint)
                if (keyBorder && keyBorderStroke) {
                    strokePaint.style = Paint.Style.STROKE
                    strokePaint.strokeWidth = maxOf(1f, dp(1f))
                    strokePaint.color = colorKeyShadow
                    canvas.drawRoundRect(drawRect, radius, radius, strokePaint)
                }

                if ("emoji_comma" == key.icon) {
                    drawEmojiComma(canvas, drawRect)
                    continue
                }
                if ("shift" == key.icon && composingChinese) {
                    textPaint.color = colorFnText
                    textPaint.typeface = regularTypeface
                    textPaint.textSize = sp(22f)
                    val sfm = textPaint.fontMetrics
                    canvas.drawText(
                        "词",
                        drawRect.centerX(),
                        drawRect.centerY() - (sfm.ascent + sfm.descent) / 2f,
                        textPaint
                    )
                    continue
                }
                if (key.icon.isNotEmpty() && !circle) {
                    val icon = if (isEnter) enterIcon else key.icon
                    val iconColor = if (circle || isEnter) {
                        colorOnAccent
                    } else if (key.function) {
                        colorFnText
                    } else {
                        colorIcon
                    }
                    drawIcon(canvas, icon, drawRect, iconColor)
                    continue
                }
                val textColor = if (circle || isEnter) {
                    colorOnAccent
                } else if (key.function) {
                    colorFnText
                } else {
                    colorText
                }
                textPaint.color = textColor
                textPaint.typeface = regularTypeface
                val cx = drawRect.centerX()
                val cy = drawRect.centerY()
                var label = key.label
                if (isSpace) label = languageLabel
                if (key.code.startsWith("letter:") && shiftActive) label = label.uppercase(Locale.getDefault())
                if (qwerty && key.subLabel.isNotEmpty() && key.code.startsWith("letter:")) {
                    subPaint.color = colorSub
                    subPaint.typeface = regularTypeface
                    subPaint.textSize = sp(11f)
                    canvas.drawText(key.subLabel, drawRect.right - dp(6f), drawRect.top + dp(14f), subPaint)
                    textPaint.textSize = sp(26f)
                    val fm = textPaint.fontMetrics
                    canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint)
                } else if (!qwerty && key.subLabel.isNotEmpty() && !key.function) {
                    textPaint.textSize = sp(24f)
                    val fm = textPaint.fontMetrics
                    canvas.drawText(label, cx, cy - dp(5f) - (fm.ascent + fm.descent) / 2f, textPaint)
                    subPaint.color = colorSub
                    subPaint.typeface = regularTypeface
                    subPaint.textSize = sp(10f)
                    canvas.drawText(key.subLabel, cx, cy + dp(16f), subPaint)
                } else {
                    var textSize = 26f
                    if ("?123" == key.label) {
                        textSize = 18f
                    } else if (isSpace) {
                        textSize = 13f
                    } else if (key.function) {
                        textSize = 18f
                    } else if (label.length > 2) {
                        textSize = 14f
                    }
                    textPaint.textSize = sp(textSize)
                    val fm = textPaint.fontMetrics
                    canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint)
                }
            }
        }
    }

    private fun drawEmojiComma(canvas: Canvas, rect: RectF) {
        val mood = iconMood
        if (mood != null) {
            val size = dp(18f)
            val cx = rect.centerX()
            val cy = rect.top + dp(17f)
            mood.setTint(colorFnText)
            mood.setBounds(
                Math.round(cx - size / 2),
                Math.round(cy - size / 2),
                Math.round(cx + size / 2),
                Math.round(cy + size / 2)
            )
            mood.draw(canvas)
        }
        textPaint.color = colorFnText
        textPaint.typeface = regularTypeface
        textPaint.textSize = sp(18f)
        val fm = textPaint.fontMetrics
        canvas.drawText("，", rect.centerX(), rect.bottom - dp(8f) - fm.descent, textPaint)
    }

    private fun drawIcon(canvas: Canvas, icon: String, rect: RectF, color: Int) {
        val drawable = when (icon) {
            "shift" -> iconShift
            "delete" -> iconDelete
            "enter" -> iconEnter
            "search" -> iconSearch
            "send", "next", "go" -> iconArrow
            "globe" -> iconGlobe
            else -> return
        } ?: return
        val half = dp(12f)
        val cx = rect.centerX()
        val cy = rect.centerY()
        drawable.setTint(color)
        drawable.setBounds(
            Math.round(cx - half),
            Math.round(cy - half),
            Math.round(cx + half),
            Math.round(cy + half)
        )
        drawable.draw(canvas)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                spaceLastX = x
                spaceAccum = 0f
                longPressFired = false
                repeating = false
                swiped = false
                swipeAction = -1
                pressedRect = null
                val key = keyAt(x, y)
                pressedKey = key
                if (key == null) return true
                pressedRect = findRect(key)
                InputFeedbacks.haptic(this, false, false)
                InputFeedbacks.sound(context, soundEffectFor(key))
                val popup = keyPopup
                val rect = pressedRect
                if (popup != null && rect != null && popupOnKeyPress) {
                    val code = key.code
                    val symbolKey = code.startsWith("letter:") || code.startsWith("nine:") ||
                        code.startsWith("punct:") || code.startsWith("zhuyin:")
                    if (symbolKey) {
                        popup.showPreview(overlayRect(popup, rect), displayLabel(key), key.subLabel)
                    }
                }
                if ("delete" == key.code) {
                    mainHandler.postDelayed(repeatRunnable, longPressDelay.toLong())
                } else {
                    mainHandler.postDelayed(longPressRunnable, longPressDelay.toLong())
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val key = pressedKey ?: return true
                val popup = keyPopup
                if (popup != null && popup.isAltShowing) {
                    popup.onMove(popup.toOverlayX(event.rawX), popup.toOverlayY(event.rawY))
                    return true
                }
                val dx = x - downX
                val dy = y - downY
                val slop = dp(16f)
                if ("space" == key.code && spaceSwipeCursor) {
                    if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                        swiped = true
                        mainHandler.removeCallbacks(longPressRunnable)
                        popup?.dismissPreview()
                        val delta = x - spaceLastX
                        spaceLastX = x
                        spaceAccum += delta
                        val step = dp(22f)
                        while (spaceAccum > step) {
                            spaceAccum -= step
                            listener?.onKey(key, KeyboardLayouts.ACTION_SWIPE_RIGHT)
                        }
                        while (spaceAccum < -step) {
                            spaceAccum += step
                            listener?.onKey(key, KeyboardLayouts.ACTION_SWIPE_LEFT)
                        }
                    }
                    return true
                }
                if (!swiped && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                    swiped = true
                    mainHandler.removeCallbacks(longPressRunnable)
                    popup?.dismissPreview()
                    swipeAction = if (Math.abs(dx) > Math.abs(dy)) {
                        if (dx > 0) KeyboardLayouts.ACTION_SWIPE_RIGHT else KeyboardLayouts.ACTION_SWIPE_LEFT
                    } else {
                        if (dy > 0) KeyboardLayouts.ACTION_SWIPE_DOWN else KeyboardLayouts.ACTION_SWIPE_UP
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                mainHandler.removeCallbacks(longPressRunnable)
                mainHandler.removeCallbacks(repeatRunnable)
                val key = pressedKey
                val swipe = swipeAction
                val longPress = longPressFired
                val wasRepeating = repeating
                pressedKey = null
                pressedRect = null
                repeating = false
                invalidate()
                val popup = keyPopup
                if (popup != null && popup.isAltShowing) {
                    val alt = popup.commitAlt()
                    if (alt != null) {
                        listener?.onKey(
                            KeyboardLayouts.Key(alt, "", "raw:$alt", 1f, false),
                            KeyboardLayouts.ACTION_TAP
                        )
                    }
                    return true
                }
                popup?.dismissPreview()
                val listener = listener
                if (key == null || listener == null) return true
                InputFeedbacks.haptic(this, false, true)
                if (wasRepeating) return true
                if (longPress) return true
                if (swiped && "space" == key.code) return true
                if (swiped && swipe != -1) {
                    if (isLetterKey(key) && swipeSymbolDirection != SettingsStore.SWIPE_SYMBOL_NONE &&
                        key.subLabel.isNotEmpty()
                    ) {
                        val wanted = if (swipeSymbolDirection == SettingsStore.SWIPE_SYMBOL_DOWN) {
                            KeyboardLayouts.ACTION_SWIPE_DOWN
                        } else {
                            KeyboardLayouts.ACTION_SWIPE_UP
                        }
                        if (swipe == wanted) {
                            val sym = key.subLabel
                            listener.onKey(
                                KeyboardLayouts.Key(sym, "", "raw:$sym", 1f, false),
                                KeyboardLayouts.ACTION_TAP
                            )
                            return true
                        }
                    }
                    listener.onKey(key, swipe)
                } else {
                    listener.onKey(key, KeyboardLayouts.ACTION_TAP)
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                mainHandler.removeCallbacks(longPressRunnable)
                mainHandler.removeCallbacks(repeatRunnable)
                pressedKey = null
                pressedRect = null
                repeating = false
                keyPopup?.dismissAlt()
                keyPopup?.dismissPreview()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun isLetterKey(key: KeyboardLayouts.Key): Boolean = key.code.startsWith("letter:")

    private fun displayLabel(key: KeyboardLayouts.Key): String {
        if ("space" == key.code) return languageLabel
        val label = key.label
        if (key.code.startsWith("letter:") && shiftActive) return label.uppercase(Locale.getDefault())
        return label
    }

    private fun soundEffectFor(key: KeyboardLayouts.Key): InputFeedbacks.SoundEffect {
        if ("space" == key.code) return InputFeedbacks.SoundEffect.SPACE_BAR
        if ("delete" == key.code) return InputFeedbacks.SoundEffect.DELETE
        if ("enter" == key.code) return InputFeedbacks.SoundEffect.RETURN
        return InputFeedbacks.SoundEffect.STANDARD
    }

    private fun findRect(key: KeyboardLayouts.Key): RectF? {
        for (r in rows.indices) {
            for (c in rows[r].indices) {
                if (rows[r][c] === key) {
                    val out = RectF()
                    appearanceRect(keyRects[r][c], out)
                    return out
                }
            }
        }
        return null
    }

    private fun overlayRect(popup: KeyPopup, rect: RectF): RectF {
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val out = RectF()
        out.left = popup.toOverlayX(loc[0] + rect.left)
        out.top = popup.toOverlayY(loc[1] + rect.top)
        out.right = popup.toOverlayX(loc[0] + rect.right)
        out.bottom = popup.toOverlayY(loc[1] + rect.bottom)
        return out
    }

    private fun keyAt(x: Float, y: Float): KeyboardLayouts.Key? {
        for (r in keyRects.indices) {
            for (c in keyRects[r].indices) {
                if (keyRects[r][c].contains(x, y)) return rows[r][c]
            }
        }
        return null
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    @Suppress("DEPRECATION")
    private fun sp(value: Float): Float = value * resources.displayMetrics.scaledDensity

    companion object {
        const val LAYOUT_QWERTY = 0
        const val LAYOUT_NINE_KEY = 1
        const val LAYOUT_ZHUYIN = 3

        private const val REPEAT_INTERVAL_MS = 50L
        private const val BOTTOM_INSET_DP = 5f
    }
}
