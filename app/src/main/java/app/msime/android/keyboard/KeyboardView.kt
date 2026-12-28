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

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeProvider
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import app.msime.android.input.InputFeedbacks
import app.msime.android.settings.SettingsStore
import app.msime.android.skin.SkinDesign
import app.msime.android.theme.ThemeManager
import java.util.Locale

class KeyboardView : View {
    interface Listener {
        fun onKey(key: KeyboardLayouts.Key, action: Int)
        fun onHeightChanged()
        fun onHoldReleased(key: KeyboardLayouts.Key, cancelled: Boolean) {}
        fun onRepeat(key: KeyboardLayouts.Key): Boolean {
            onKey(key, KeyboardLayouts.ACTION_TAP)
            return true
        }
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
    private val facePath = Path()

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

    private var layout = KeyboardLayout.QWERTY
    private var rows: List<List<KeyboardLayouts.Key>> = ArrayList()
    private val keyRects = ArrayList<List<RectF>>()

    private var pointer = NO_POINTER
    private var pressedKey: KeyboardLayouts.Key? = null

    var leadingFraction = 0f
        set(value) {
            if (field == value) return
            field = value
            relayoutIfSized()
            invalidate()
        }

    val shownLayout: KeyboardLayout
        get() = layout
    private var alternatives: KeyAlternatives? = null
    private var pressedRect: RectF? = null
    private var downX = 0f
    private var downY = 0f
    private var spaceLastX = 0f
    private var spaceAccum = 0f
    private var longPressFired = false
    private var repeating = false
    private var slidOnPopup = false
    private var swiped = false
    private var swipeAction = -1
    private var shiftActive = false
    private var languageLabel = "拼音"
    var languageBadge = "中"
        private set
    private var composingChinese = false
    private var newlineAllowed = false
    private var columnReach = 0f
    private var swipeTable = SwipeTable(emptyMap())
    private var chinesePunctuation = true
    private var fullWidth = false
    private var markFaces: Map<Char, String> = emptyMap()
    private var literalField = false

    private val spoken = SpokenNodes(this, ::spokenKeys)
    var secretField = false
        set(value) {
            field = value
            spoken.changed()
        }
    private var skin: SkinDrawing? = null
    val skinDesign: SkinDesign? get() = skin?.design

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
    private var cursorQuietUntil = 0L
    private var keyboardHeightPercent = 0

    private var compactRows = false
    private val mainHandler = Handler(Looper.getMainLooper())

    private val longPressRunnable = Runnable {
        val key = pressedKey ?: return@Runnable
        longPressFired = true
        InputFeedbacks.haptic(this@KeyboardView, true)
        val offered = offeredBy(key)
        val popup = keyPopup
        val rect = pressedRect
        if (offered != null && popup != null && rect != null) {
            alternatives = offered
            popup.dismissPreview()
            popup.showAltKeyboard(overlayRect(popup, rect), offered.labels)
        } else {
            if (key.action !is KeyAction.Letter) popup?.dismissPreview()
            listener?.onKey(key, KeyboardLayouts.ACTION_LONG_PRESS)
        }
    }

    private val repeatRunnable = object : Runnable {
        override fun run() {
            val key = pressedKey
            if (key == null || key.action != KeyAction.Delete) return
            if (!repeating) {
                repeating = true
                InputFeedbacks.haptic(this@KeyboardView, true)
            }
            if (listener?.onRepeat(key) != false) mainHandler.postDelayed(this, REPEAT_INTERVAL_MS)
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
        setBackgroundColor(Color.TRANSPARENT)
        isHapticFeedbackEnabled = false
        isSoundEffectsEnabled = false
        textPaint.textAlign = Paint.Align.CENTER
        subPaint.textAlign = Paint.Align.CENTER
        loadFonts(context)
        iconShift = ContextCompat.getDrawable(context, R.drawable.ic_material_arrow_upward)
        iconDelete = ContextCompat.getDrawable(context, R.drawable.ic_material_backspace)
        iconEnter = ContextCompat.getDrawable(context, R.drawable.ic_material_keyboard_return)
        iconSearch = ContextCompat.getDrawable(context, R.drawable.ic_material_search)
        iconArrow = ContextCompat.getDrawable(context, R.drawable.ic_material_arrow_forward)
        iconGlobe = ContextCompat.getDrawable(context, R.drawable.ic_material_language)
        iconMood = ContextCompat.getDrawable(context, R.drawable.ic_material_mood)
    }

    private fun loadFonts(context: Context) {
        regularTypeface = ThemeManager.keyboardTypeface(context, false)
        mediumTypeface = ThemeManager.keyboardTypeface(context, true)
        textPaint.typeface = regularTypeface
        subPaint.typeface = regularTypeface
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

    fun setSwipeSymbols(table: SwipeTable, chinesePunctuation: Boolean, fullWidth: Boolean) {
        swipeTable = table
        this.chinesePunctuation = chinesePunctuation
        this.fullWidth = fullWidth
        spoken.changed()
        invalidate()
    }

    fun refreshColors() {
        val context = context
        settings = SettingsStore(context)
        loadPrefs(context)
        applyPalette(context)
        loadFonts(context)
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
        useSkin(ThemeManager.keyboardSkin(context))
        colorSub = if (skin == null) pal.altKeyText else pal.candidateComment
        colorFnText = pal.altKeyText
        colorIcon = pal.keyText
        colorKeyShadow = borderColour(pal)
        colorSpace = pal.spaceBar
        colorSpacePressed = ColorUtils.compositeColors(pal.keyPressHighlight, pal.spaceBar)
        subPaint.color = colorSub
    }

    private fun borderColour(pal: ThemeManager.Palette): Int {
        val window = ColorUtils.compositeColors(pal.backgroundColor, Color.BLACK)
        val behind = ColorUtils.compositeColors(pal.keyboardColor, window)
        val own = ColorUtils.compositeColors(pal.keyShadow, behind)
        if (ColorUtils.calculateContrast(own, behind) >= BORDER_CONTRAST) return pal.keyShadow
        return ColorUtils.setAlphaComponent(pal.keyText, BORDER_ALPHA)
    }

    private fun useSkin(design: SkinDesign?) {
        if (design == skin?.design) return
        skin = design?.let { SkinDrawing(it, resources.displayMetrics.density) }
    }

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun setKeyPopup(popup: KeyPopup?) {
        keyPopup = popup
        popup?.refreshColors()
    }

    fun setLanguage(space: String, badge: String) {
        if (space != languageLabel || badge != languageBadge) {
            languageLabel = space
            languageBadge = badge
            spoken.changed()
            invalidate()
        }
    }

    fun setComposingChinese(composing: Boolean) {
        if (composingChinese != composing) {
            composingChinese = composing
            spoken.changed()
            invalidate()
        }
    }

    fun setNewlineAllowed(allowed: Boolean) {
        if (newlineAllowed != allowed) {
            newlineAllowed = allowed
            spoken.changed()
            invalidate()
        }
    }

    fun columnBounds(width: Int, height: Int): Rect {
        val right = Math.round(width * leadingFraction)
        if (layout.columnRows >= rows.size) return Rect(0, 0, right, height)
        val reach = layout.columnReach(rows.size, height - dp(BOTTOM_INSET_DP), rowGap())
        return Rect(
            Math.round(dp(layout.sideInsetDp) + keyHMarginPx),
            Math.round(keyVMarginPx),
            right,
            Math.round(reach - keyVMarginPx)
        )
    }

    val columnCornerRadius: Float
        get() = if (layout.columnRows >= rows.size) 0f else keyRadiusPx

    fun setEnterIcon(icon: String?) {
        val next = icon ?: "enter"
        if (next != enterIcon) {
            enterIcon = next
            enterIsSearch = "search" == next
            spoken.changed()
            invalidate()
        }
    }

    fun setLayout(layout: KeyboardLayout) {
        this.layout = layout
        skin?.forgetMotions()
        rows = layout.rows()
        keyRects.clear()
        for (row in rows) {
            keyRects.add(List(row.size) { RectF() })
        }
        relayoutIfSized()
        spoken.changed()
        requestLayout()
        invalidate()
    }

    private fun relayoutIfSized() {
        if (width > 0 && height > 0) {
            layoutRects(width, height)
        }
    }

    fun setShiftActive(active: Boolean) {
        shiftActive = active
        spoken.changed()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = if (keyboardHeightPercent > 0) {
            val screenH = resources.displayMetrics.heightPixels
            Math.round(screenH * keyboardHeightPercent / 100f)
        } else {
            fitToScreen(Math.round(dp(layout.heightDp) + dp(BOTTOM_INSET_DP)))
        }
        setMeasuredDimension(width, height)
    }

    private fun fitToScreen(natural: Int): Int {
        if (resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE) return natural
        val share = if (rows.size >= TALL_LAYOUT_ROWS) LANDSCAPE_SHARE_TALL else LANDSCAPE_SHARE
        return minOf(natural, Math.round(resources.displayMetrics.heightPixels * share))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutRects(w, h)
        listener?.onHeightChanged()
    }

    private fun layoutRects(w: Int, h: Int) {
        val usableH = h - dp(BOTTOM_INSET_DP)
        compactRows = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val gap = rowGap()
        layout.place(rows, keyRects, w.toFloat(), usableH, dp(1f), gap / dp(1f), w * leadingFraction)
        columnReach = if (layout.columnRows >= rows.size) h.toFloat() else layout.columnReach(rows.size, usableH, gap)
    }

    private fun rowGap(): Float {
        val sideways = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return dp(if (sideways) LANDSCAPE_ROW_GAP_DP else layout.rowGapDp)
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
        val drawRect = RectF()
        val now = SystemClock.uptimeMillis()
        for (r in rows.indices) {
            for (c in rows[r].indices) {
                val key = rows[r][c]
                appearanceRect(keyRects[r][c], drawRect)
                val saved = canvas.save()
                skin?.pose(canvas, key, drawRect, now)
                drawKey(canvas, key, drawRect)
                canvas.restoreToCount(saved)
            }
        }
        val skin = skin ?: return
        skin.halos(canvas, now, strokePaint, colorAccent, ::findRect)
        if (skin.moving(now)) postInvalidateOnAnimation()
    }

    private fun labelLift(keyHeight: Float): Float {
        if (!compactRows) return 0f
        return crampedLabelLift(keyHeight, subPaint.fontMetrics.descent, dp(SUB_LABEL_BASELINE_DP))
    }

    private fun drawFace(canvas: Canvas, key: KeyboardLayouts.Key, drawRect: RectF) {
        val pressed = key === pressedKey
        val circle = "circle" == key.icon
        val isEnter = key.action == KeyAction.Enter
        val isSpace = key.action == KeyAction.Space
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
        if (keyBorder && !keyBorderStroke) drawShadow(canvas, drawRect, radius, bgColor)
        paint.color = bgColor
        canvas.drawRoundRect(drawRect, radius, radius, paint)
        if (keyBorder && keyBorderStroke) {
            strokePaint.style = Paint.Style.STROKE
            strokePaint.strokeWidth = maxOf(1f, dp(1f))
            strokePaint.color = colorKeyShadow
            canvas.drawRoundRect(drawRect, radius, radius, strokePaint)
        }
    }

    private fun drawShadow(canvas: Canvas, face: RectF, radius: Float, faceColour: Int) {
        val saved = canvas.save()
        if (Color.alpha(faceColour) < OPAQUE) {
            facePath.reset()
            facePath.addRoundRect(face, radius, radius, Path.Direction.CW)
            canvas.clipOutPath(facePath)
        }
        paint.color = colorKeyShadow
        canvas.drawRoundRect(face.left, face.top + dp(1f), face.right, face.bottom + dp(1f), radius, radius, paint)
        canvas.restoreToCount(saved)
    }

    private fun drawKey(canvas: Canvas, key: KeyboardLayouts.Key, drawRect: RectF) {
        val cornerHints = layout.cornerHints
        val circle = "circle" == key.icon
        val isEnter = key.action == KeyAction.Enter
        val isSpace = key.action == KeyAction.Space
        val skin = skin
        val skinned = skin?.key(canvas, key, drawRect, shiftActive && !composingChinese)
        if (skin == null) drawFace(canvas, key, drawRect)
        val functionText = skinned?.ink ?: colorFnText
        val textColor = skinned?.ink ?: if (circle || isEnter) {
            colorOnAccent
        } else if (key.function) {
            colorFnText
        } else {
            colorText
        }

        if ("emoji_comma" == key.icon) {
            drawEmojiComma(canvas, drawRect, printed(key), if (skin == null) colorFnText else colorSub, functionText)
            return
        }
        if ("shift" == key.icon && composingChinese) {
            drawCentred(canvas, separatorFace(), drawRect, functionText, 16f)
            return
        }
        if (key.action == KeyAction.Retype) {
            val ink = if (responds(key)) functionText else ColorUtils.setAlphaComponent(functionText, DISABLED_ALPHA)
            drawCentred(canvas, retypeFace(), drawRect, ink, 16f)
            return
        }
        if (namesLetters(key)) {
            drawLetterGroup(canvas, key, drawRect, textColor)
            return
        }
        if (key.icon.isNotEmpty() && !circle && !namesLanguage(key)) {
            val icon = if (isEnter) enterIcon else key.icon
            val iconColor = skinned?.ink ?: if (circle || isEnter) {
                colorOnAccent
            } else if (key.function) {
                colorFnText
            } else {
                colorIcon
            }
            drawIcon(canvas, icon, drawRect, iconColor)
            return
        }
        textPaint.color = if (skin != null && isSpace) colorSub else textColor
        textPaint.typeface = regularTypeface
        val cx = drawRect.centerX()
        val cy = drawRect.centerY()
        var label = printed(key)
        if (isSpace) label = languageLabel
        if (namesLanguage(key)) label = languageBadge
        if (shiftActive) label = shifted(key.action, label)
        if (cornerHints && key.subLabel.isNotEmpty() && key.action is KeyAction.Letter) {
            subPaint.color = colorSub
            subPaint.typeface = regularTypeface
            subPaint.textSize = sp(11f)
            drawCorner(canvas, cornerSymbol(key), drawRect)
            textPaint.textSize = sp(26f)
            val fm = textPaint.fontMetrics
            drawLabel(canvas, label, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint)
        } else if (!cornerHints && key.subLabel.isNotEmpty() && !key.function) {
            subPaint.color = colorSub
            subPaint.typeface = regularTypeface
            subPaint.textSize = sp(10f)
            val lift = labelLift(drawRect.height())
            textPaint.textSize = sp(24f)
            val fm = textPaint.fontMetrics
            drawLabel(canvas, label, cx, cy - dp(5f) - lift - (fm.ascent + fm.descent) / 2f, textPaint)
            drawLabel(canvas, hint(key), cx, cy + dp(SUB_LABEL_BASELINE_DP) - lift, subPaint)
        } else {
            var textSize = 26f
            if (key.action == KeyAction.Digit('0')) {
                textSize = 22f
            } else if ("?123" == key.label) {
                textSize = 18f
            } else if (isSpace) {
                textSize = 13f
            } else if (key.function || namesLanguage(key)) {
                textSize = 18f
            } else if (label.length > 2) {
                textSize = 14f
            }
            textPaint.textSize = sp(textSize)
            val fm = textPaint.fontMetrics
            drawLabel(canvas, label, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint)
        }
    }

    private fun drawCentred(canvas: Canvas, label: String, rect: RectF, ink: Int, size: Float) {
        textPaint.color = ink
        textPaint.typeface = regularTypeface
        textPaint.textSize = sp(size)
        val fm = textPaint.fontMetrics
        drawLabel(canvas, label, rect.centerX(), rect.centerY() - (fm.ascent + fm.descent) / 2f, textPaint)
    }

    private fun drawLetterGroup(canvas: Canvas, key: KeyboardLayouts.Key, rect: RectF, ink: Int) {
        subPaint.color = colorSub
        subPaint.typeface = regularTypeface
        subPaint.textSize = sp(11f)
        drawCorner(canvas, key.label, rect)
        val size = when {
            key.action != KeyAction.Digit('1') -> 20f
            composingChinese -> 18f
            else -> 16f
        }
        drawCentred(canvas, letterFace(key), rect, ink, size)
    }

    private fun namesLetters(key: KeyboardLayouts.Key): Boolean =
        !layout.cornerHints && key.action is KeyAction.Digit && key.subLabel.isNotEmpty()

    private fun letterFace(key: KeyboardLayouts.Key): String = when {
        key.action != KeyAction.Digit('1') -> key.subLabel.uppercase(Locale.ROOT)
        composingChinese -> separatorFace()
        else -> hint(key)
    }

    private fun separatorFace(): String = context.getString(R.string.key_face_separator)

    private fun retypeFace(): String =
        context.getString(if (composingChinese) R.string.key_face_retype else R.string.key_face_newline)

    private fun responds(key: KeyboardLayouts.Key): Boolean =
        key.action != KeyAction.Retype || composingChinese || newlineAllowed

    private fun drawLabel(canvas: Canvas, label: String, x: Float, baseline: Float, ink: Paint) {
        skin?.label(canvas, label, x, baseline, ink) ?: canvas.drawText(label, x, baseline, ink)
    }

    private fun drawCorner(canvas: Canvas, symbol: String, rect: RectF) {
        val x = rect.right - dp(6f)
        val baseline = rect.top + dp(14f)
        skin?.corner(canvas, symbol, x, baseline, subPaint) ?: canvas.drawText(symbol, x, baseline, subPaint)
    }

    private fun drawEmojiComma(canvas: Canvas, rect: RectF, mark: String, moodColor: Int, markColor: Int) {
        val mood = iconMood
        if (mood != null) {
            val size = dp(18f)
            val cx = rect.centerX()
            val cy = rect.top + dp(17f)
            mood.setTint(moodColor)
            mood.setBounds(
                Math.round(cx - size / 2),
                Math.round(cy - size / 2),
                Math.round(cx + size / 2),
                Math.round(cy + size / 2)
            )
            mood.draw(canvas)
        }
        textPaint.color = markColor
        textPaint.typeface = regularTypeface
        textPaint.textSize = sp(18f)
        val fm = textPaint.fontMetrics
        drawLabel(canvas, mark, rect.centerX(), rect.bottom - dp(8f) - fm.descent, textPaint)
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

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = spoken

    override fun dispatchHoverEvent(event: MotionEvent): Boolean =
        spoken.hover(event) || super.dispatchHoverEvent(event)

    private fun spokenKeys(): List<SpokenNode> {
        val hidden = withheldFromSpeech(context, secretField)
        return rows.indices.flatMap { r ->
            rows[r].indices.map { c -> spokenKey(rows[r][c], keyRects[r][c], hidden) }
        }
    }

    private fun spokenKey(key: KeyboardLayouts.Key, cell: RectF, hidden: Boolean): SpokenNode {
        val secret = hidden && typesText(key.action)
        val alternatives = if (secret) null else offeredBy(key)
        val said = spokenName(key)
        val longPressable = !secret && alternatives == null && key.action != KeyAction.Delete
        return SpokenNode(
            bounds = cell,
            name = if (secret) context.getString(R.string.key_spoken_hidden) else said,
            click = { listener?.onKey(key, KeyboardLayouts.ACTION_TAP) },
            longClick = if (longPressable) {
                { listener?.onKey(key, KeyboardLayouts.ACTION_LONG_PRESS) }
            } else {
                null
            },
            selected = key.action == KeyAction.Shift && shiftActive,
            actions = alternatives?.labels.orEmpty().map { label -> label to { type(alternatives!!, label) } },
            content = listOf(key.action, said, alternatives?.labels.orEmpty().toList())
        )
    }

    private fun spokenName(key: KeyboardLayouts.Key): String {
        val words = context
        return when {
            key.action == KeyAction.Delete -> words.getString(R.string.key_spoken_delete)

            key.action == KeyAction.Enter -> words.getString(spokenEnter())

            key.action == KeyAction.Shift -> words.getString(
                if (composingChinese) R.string.key_spoken_separator else R.string.key_spoken_shift
            )

            key.action == KeyAction.Space -> if (languageLabel == words.getString(R.string.key_spoken_space)) {
                languageLabel
            } else {
                words.getString(R.string.key_spoken_space_in, languageLabel)
            }

            namesLanguage(key) -> words.getString(R.string.key_spoken_language, languageBadge)

            key.label == "?123" || key.action == KeyAction.Symbols -> words.getString(R.string.key_spoken_symbols)

            key.action == KeyAction.NumberPage -> words.getString(R.string.key_spoken_numbers)

            key.action == KeyAction.Retype -> retypeFace()

            key.action == KeyAction.Digit('1') && composingChinese && namesLetters(key) ->
                words.getString(R.string.key_spoken_separator)

            !layout.cornerHints && key.subLabel.isNotEmpty() && !key.function -> "${printed(key)} ${hint(key)}"

            else -> displayLabel(key)
        }
    }

    private fun spokenEnter(): Int = when (enterIcon) {
        "search" -> R.string.key_spoken_search
        "send" -> R.string.key_spoken_send
        "next" -> R.string.key_spoken_next
        "go" -> R.string.key_spoken_go
        else -> R.string.key_spoken_enter
    }

    private fun offeredBy(key: KeyboardLayouts.Key): KeyAlternatives? {
        val japanese = layout === KeyboardLayout.ROMAJI || layout === KeyboardLayout.JIS
        if (japanese && (key.action == KeyAction.Punctuation(',') || key.action == KeyAction.Punctuation('.'))) {
            return KeyAlternatives.marks(PunctuationMarks.JAPANESE) {
                markFace(it) ?: PunctuationMarks.japaneseFace(it)
            }
        }
        if (key.action == KeyAction.Punctuation('.') && key.alternates.isEmpty()) {
            return KeyAlternatives.marks(PunctuationMarks.BUBBLE, ::bubbleFace)
        }
        val printed = if (key.action is KeyAction.Letter) factorySymbol(key) else ""
        return KeyAlternatives.of(key.action, key.alternates, printed, chinesePunctuation)?.shownAs(::typedForm)
    }

    private fun factorySymbol(key: KeyboardLayouts.Key): String {
        val letter = (key.action as KeyAction.Letter).char.toString()
        return swipeTable.entries[letter] ?: key.subLabel
    }

    private fun type(offered: KeyAlternatives, label: String) {
        listener?.onKey(
            KeyboardLayouts.Key(label, "", offered.action(label), 1f, false),
            KeyboardLayouts.ACTION_TAP
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val index = event.actionIndex
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                release()
                pointer = event.getPointerId(index)
                press(event.getX(index), event.getY(index))
            }

            MotionEvent.ACTION_MOVE -> {
                val moved = event.findPointerIndex(pointer)
                if (moved >= 0) {
                    val x = event.getX(moved)
                    val y = event.getY(moved)
                    drag(x, y, x + event.rawX - event.getX(0), y + event.rawY - event.getY(0))
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
                if (event.getPointerId(index) == pointer) release()

            MotionEvent.ACTION_CANCEL -> cancelPress()

            else -> return super.onTouchEvent(event)
        }
        return true
    }

    private fun press(x: Float, y: Float) {
        downX = x
        downY = y
        spaceLastX = x
        spaceAccum = 0f
        longPressFired = false
        repeating = false
        swiped = false
        slidOnPopup = false
        swipeAction = -1
        pressedRect = null
        val key = keyAt(x, y)?.takeIf(::responds)
        pressedKey = key
        if (key == null) return
        pressedRect = findRect(key)
        skin?.press(key, SystemClock.uptimeMillis(), ValueAnimator.areAnimatorsEnabled())
        InputFeedbacks.haptic(this, false)
        InputFeedbacks.sound(context, soundEffectFor(key))
        val popup = keyPopup
        val rect = pressedRect
        if (popup != null && rect != null && popupOnKeyPress) {
            if (printsSymbol(key.action)) {
                if (namesLetters(key)) {
                    popup.showPreview(overlayRect(popup, rect), letterFace(key), key.label)
                } else {
                    popup.showPreview(overlayRect(popup, rect), displayLabel(key), cornerSymbol(key))
                }
            }
        }
        if (key.action == KeyAction.Delete) {
            mainHandler.postDelayed(repeatRunnable, longPressDelay.toLong())
        } else {
            mainHandler.postDelayed(longPressRunnable, longPressDelay.toLong())
        }
        invalidate()
    }

    private fun drag(x: Float, y: Float, rawX: Float, rawY: Float) {
        val key = pressedKey ?: return
        val popup = keyPopup
        if (popup != null && popup.isAltShowing) {
            val slide = dp(POPUP_SLOP_DP)
            if (Math.abs(x - downX) > slide || Math.abs(y - downY) > slide) slidOnPopup = true
            if (slidOnPopup) popup.onMove(popup.toOverlayX(rawX), popup.toOverlayY(rawY))
            return
        }
        val dx = x - downX
        val dy = y - downY
        val slop = dp(16f)
        if (key.action == KeyAction.Space && spaceSwipeCursor) {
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
                    stepCursor(key, KeyboardLayouts.ACTION_SWIPE_RIGHT)
                }
                while (spaceAccum < -step) {
                    spaceAccum += step
                    stepCursor(key, KeyboardLayouts.ACTION_SWIPE_LEFT)
                }
            }
            return
        }
        if (!swiped && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
            swiped = true
            mainHandler.removeCallbacks(longPressRunnable)
            if (!repeating) mainHandler.removeCallbacks(repeatRunnable)
            popup?.dismissPreview()
            swipeAction = if (Math.abs(dx) > Math.abs(dy)) {
                if (dx > 0) KeyboardLayouts.ACTION_SWIPE_RIGHT else KeyboardLayouts.ACTION_SWIPE_LEFT
            } else {
                if (dy > 0) KeyboardLayouts.ACTION_SWIPE_DOWN else KeyboardLayouts.ACTION_SWIPE_UP
            }
            if (key.action == KeyAction.Delete && swipeAction == KeyboardLayouts.ACTION_SWIPE_LEFT && !repeating) {
                InputFeedbacks.haptic(this, false)
            }
        }
    }

    private fun stepCursor(key: KeyboardLayouts.Key, direction: Int) {
        listener?.onKey(key, direction)
        val now = SystemClock.uptimeMillis()
        if (now < cursorQuietUntil) return
        cursorQuietUntil = now + InputFeedbacks.cursorTick(this) + CURSOR_QUIET_MS
    }

    private fun release() {
        if (pointer == NO_POINTER) return
        pointer = NO_POINTER
        mainHandler.removeCallbacks(longPressRunnable)
        mainHandler.removeCallbacks(repeatRunnable)
        val key = pressedKey
        val swipe = swipeAction
        val longPress = longPressFired
        val wasRepeating = repeating
        key?.let { skin?.release(it, SystemClock.uptimeMillis()) }
        pressedKey = null
        pressedRect = null
        repeating = false
        invalidate()
        val popup = keyPopup
        if (popup != null && popup.isAltShowing) {
            val alt = popup.commitAlt()
            val chosen = alternatives
            if (alt != null && chosen != null) {
                type(chosen, alt)
            }
            return
        }
        popup?.releasePreview()
        val listener = listener
        if (key == null || listener == null) return
        if (wasRepeating) return
        if (longPress) return listener.onHoldReleased(key, false)
        if (swiped && key.action == KeyAction.Space) return
        if (swiped && swipe != -1) {
            val factory = SwipeSymbols.symbolFor(key, swipe, symbolSwipe())
            if (factory == null || !typeSwipeSymbol(listener, key, swipe, factory)) listener.onKey(key, swipe)
        } else {
            listener.onKey(key, KeyboardLayouts.ACTION_TAP)
        }
    }

    private fun cancelPress() {
        pointer = NO_POINTER
        mainHandler.removeCallbacks(longPressRunnable)
        mainHandler.removeCallbacks(repeatRunnable)
        if (longPressFired) pressedKey?.let { listener?.onHoldReleased(it, true) }
        longPressFired = false
        pressedKey?.let { skin?.release(it, SystemClock.uptimeMillis()) }
        pressedKey = null
        pressedRect = null
        repeating = false
        keyPopup?.dismissAlt()
        keyPopup?.dismissPreview()
        invalidate()
    }

    private fun typeSwipeSymbol(listener: Listener, key: KeyboardLayouts.Key, swipe: Int, factory: String): Boolean {
        val letter = (key.action as? KeyAction.Letter ?: return false).char.toString()
        val output = swipeTable.output(letter, factory, chinesePunctuation, fullWidth)
        val typed = when (output) {
            SwipeOutput.Nothing -> return !composingChinese
            is SwipeOutput.Punctuation -> KeyAction.Punctuation(output.ascii)
            is SwipeOutput.Literal -> KeyAction.Literal(output.text)
        }
        val sent = if (composingChinese) KeyAction.Swiped(key, swipe, symbolOf(output)) else typed
        listener.onKey(KeyboardLayouts.Key("", "", sent, 1f, false), KeyboardLayouts.ACTION_TAP)
        return true
    }

    private fun symbolOf(output: SwipeOutput): String = when (output) {
        SwipeOutput.Nothing -> ""
        is SwipeOutput.Punctuation -> output.ascii.toString()
        is SwipeOutput.Literal -> output.text
    }

    fun setMarkFaces(faces: Map<Char, String>, literalField: Boolean) {
        markFaces = faces
        this.literalField = literalField
        spoken.changed()
        invalidate()
    }

    fun markFace(mark: Char): String? = markFaces[mark]

    val showsChineseMarks: Boolean get() = markFace('.')?.let { it == ChineseMarks.face(".") } ?: cornersChinese

    private val cornersChinese: Boolean get() = chinesePunctuation && !literalField

    fun bubbleFace(mark: Char): String = if (showsChineseMarks) {
        PunctuationMarks.face(mark, true)
    } else {
        SwipeTable.shown(mark.toString(), false, fullWidth)
    }

    private fun typedForm(symbol: String): String = SwipeTable.shown(symbol, cornersChinese, fullWidth)

    private fun hint(key: KeyboardLayouts.Key): String {
        if (key.action != KeyAction.Digit('1') || markFaces.isEmpty()) return key.subLabel
        return NINE_ONE_MARKS.map { markFaces.getValue(it) }.joinToString("")
    }

    private fun printed(key: KeyboardLayouts.Key): String {
        val mark = (key.action as? KeyAction.Punctuation)?.ascii
        val marking = layout.marksOnEveryKey || mark == ',' || mark == '.' || (mark == ';' && !composingChinese)
        return mark?.takeIf { marking }?.let(::markFace) ?: key.label
    }

    private fun cornerSymbol(key: KeyboardLayouts.Key): String {
        val action = key.action as? KeyAction.Letter ?: return hint(key)
        return swipeTable.face(action.char.toString(), key.subLabel, cornersChinese, fullWidth)
    }

    private fun symbolSwipe(): Int? = when (swipeSymbolDirection) {
        SettingsStore.SWIPE_SYMBOL_DOWN -> KeyboardLayouts.ACTION_SWIPE_DOWN
        SettingsStore.SWIPE_SYMBOL_NONE -> null
        else -> KeyboardLayouts.ACTION_SWIPE_UP
    }

    private fun displayLabel(key: KeyboardLayouts.Key): String {
        if (key.action == KeyAction.Space) return languageLabel
        if (namesLanguage(key)) return languageBadge
        return if (shiftActive) shifted(key.action, printed(key)) else printed(key)
    }

    private fun shifted(action: KeyAction, label: String): String = when {
        action is KeyAction.Letter -> label.uppercase(Locale.getDefault())
        action is KeyAction.Kana && action.tap.code >= ASCII_END -> action.held.toString()
        else -> label
    }

    private fun namesLanguage(key: KeyboardLayouts.Key): Boolean =
        key.action == KeyAction.Language && (key.icon == "globe" || key.label == "中/英")

    private fun soundEffectFor(key: KeyboardLayouts.Key): SoundEffect {
        if (key.action == KeyAction.Space) return SoundEffect.SPACE_BAR
        if (key.action == KeyAction.Delete) return SoundEffect.DELETE
        if (key.action == KeyAction.Enter) return SoundEffect.RETURN
        return SoundEffect.STANDARD
    }

    private fun printsSymbol(action: KeyAction): Boolean =
        action is KeyAction.Letter || action is KeyAction.Digit || action is KeyAction.Punctuation ||
            action is KeyAction.Zhuyin || action is KeyAction.Kana || action is KeyAction.Code ||
            action is KeyAction.Direct || action is KeyAction.Group || action is KeyAction.Literal

    private fun typesText(action: KeyAction): Boolean = when (action) {
        KeyAction.Delete, KeyAction.Enter, KeyAction.Language, KeyAction.Symbols, KeyAction.ModeLetters,
        KeyAction.NumberPage, KeyAction.Retype -> false

        KeyAction.Shift -> composingChinese

        else -> true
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
        if (x < width * leadingFraction && y < columnReach) return null
        val faces = keyRects.map { row -> row.map { appearanceRect(it, RectF()) } }
        return keyNearest(faces, x, y)?.let { rows[it.row][it.column] }
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    @Suppress("DEPRECATION")
    private fun sp(value: Float): Float = value * resources.displayMetrics.scaledDensity

    companion object {
        private const val ASCII_END = 128
        private const val NINE_ONE_MARKS = ",.?!"
        const val REPEAT_INTERVAL_MS = 50L
        const val CURSOR_QUIET_MS = 50L
        private const val NO_POINTER = -1
        private const val BOTTOM_INSET_DP = 5f
        private const val BORDER_ALPHA = 0x47
        private const val BORDER_CONTRAST = 1.4
        private const val OPAQUE = 255
        private const val LANDSCAPE_ROW_GAP_DP = 4f
        private const val SUB_LABEL_BASELINE_DP = 16f
        private const val DISABLED_ALPHA = 0x61
        private const val POPUP_SLOP_DP = 8f
        private const val TALL_LAYOUT_ROWS = 5
        internal const val LANDSCAPE_SHARE = 0.45f
        private const val LANDSCAPE_SHARE_TALL = 0.55f
    }
}
