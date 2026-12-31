package app.msime.android.theme

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.PathInterpolator
import android.widget.Button
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import com.google.android.material.chip.Chip

class DesignSwitch @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    CompoundButton(context, attrs) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()
    private val check = ContextCompat.getDrawable(context, R.drawable.ic_design_check)
    private val ease = PathInterpolator(0.2f, 0f, 0f, 1f)
    private var progress = if (isChecked) 1f else 0f
    private var animator: ValueAnimator? = null

    init {
        setWillNotDraw(false)
        buttonDrawable = null
    }

    override fun getAccessibilityClassName(): CharSequence = "android.widget.Switch"

    override fun setChecked(checked: Boolean) {
        val changed = checked != isChecked
        super.setChecked(checked)
        if (!changed) return
        animateTo(if (checked) 1f else 0f)
    }

    private fun animateTo(target: Float) {
        animator?.cancel()
        if (!isLaidOut) {
            progress = target
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(progress, target).apply {
            duration = Design.SWITCH_MOVE_MS
            interpolator = ease
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = resolveSize(Ui.dp(context, Design.SWITCH_WIDTH_DP), widthMeasureSpec)
        val height = resolveSize(Ui.dp(context, Design.SWITCH_HEIGHT_DP), heightMeasureSpec)
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        val colors = Design.colors(context)
        val w = width.toFloat()
        val h = height.toFloat()
        val inset = Ui.dp(context, 1f).toFloat()
        bounds.set(inset, inset, w - inset, h - inset)
        val radius = bounds.height() / 2f
        trackPaint.color = ColorUtils.blendARGB(colors.surfaceContainerHighest, colors.primary, progress)
        canvas.drawRoundRect(bounds, radius, radius, trackPaint)
        strokePaint.strokeWidth = Ui.dp(context, 2f).toFloat()
        strokePaint.color = ColorUtils.blendARGB(colors.outline, colors.primary, progress)
        canvas.drawRoundRect(bounds, radius, radius, strokePaint)
        val offCenter = Ui.dp(context, Design.SWITCH_GAP_DP + Design.SWITCH_THUMB_DP / 2f).toFloat()
        val onCenter = offCenter + Ui.dp(
            context,
            Design.SWITCH_WIDTH_DP - Design.SWITCH_GAP_DP - Design.SWITCH_THUMB_ON_DP
        ).toFloat()
        val center = offCenter + (onCenter - offCenter) * progress
        val thumbRadius = Ui.dp(
            context,
            Design.SWITCH_THUMB_DP / 2f + (Design.SWITCH_THUMB_ON_DP - Design.SWITCH_THUMB_DP) / 2f * progress
        ).toFloat()
        thumbPaint.color = ColorUtils.blendARGB(colors.outline, colors.onPrimary, progress)
        canvas.drawCircle(center, h / 2f, thumbRadius, thumbPaint)
        val mark = check ?: return
        val size = Ui.dp(context, 10f)
        val alpha = (progress * 255f).toInt().coerceIn(0, 255)
        mark.mutate().setTint(colors.primary)
        mark.alpha = alpha
        mark.setBounds(
            (center - size / 2f).toInt(),
            (h / 2f - size / 2f).toInt(),
            (center + size / 2f).toInt(),
            (h / 2f + size / 2f).toInt()
        )
        mark.draw(canvas)
    }
}

class DesignSegmented @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {
    private var labels: List<String> = emptyList()
    private var selected = 0
    private var listener: ((Int) -> Unit)? = null

    init {
        orientation = HORIZONTAL
    }

    fun show(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
        labels = options
        selected = selectedIndex
        listener = onSelect
        removeAllViews()
        val height = Ui.dp(context, Design.SEGMENT_HEIGHT_DP)
        for ((index, label) in options.withIndex()) {
            val item = TextView(context)
            item.text = label
            item.gravity = Gravity.CENTER
            item.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.VALUE_SP)
            item.typeface = Ui.medium(context)
            item.includeFontPadding = false
            item.maxLines = 1
            item.setPadding(Ui.dp(context, 8f), 0, Ui.dp(context, 8f), 0)
            item.isClickable = true
            item.isFocusable = true
            item.setOnClickListener { choose(index) }
            item.announceAsChoice()
            val lines = LinearLayout.LayoutParams(0, height, 1f)
            if (index > 0) lines.marginStart = Ui.dp(context, 2f)
            addView(item, lines)
        }
        paint()
    }

    fun select(index: Int) {
        selected = index
        paint()
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        for (index in 0 until childCount) getChildAt(index).isEnabled = enabled
    }

    private fun choose(index: Int) {
        if (!isEnabled) return
        listener?.invoke(index)
    }

    private fun paint() {
        val colors = Design.colors(context)
        for (index in 0 until childCount) {
            val item = getChildAt(index) as TextView
            val checked = index == selected
            item.isSelected = checked
            val shape = segmentShape(colors, index, checked)
            item.background = Design.ripple(context, pressedTint(colors), null, shape)
            item.setTextColor(if (checked) colors.onPrimary else colors.onSecondaryContainer)
        }
    }

    private fun segmentShape(colors: DesignColors, index: Int, checked: Boolean): Drawable {
        val start = Design.SEGMENT_PILL_RADIUS_DP
        val middle = Design.SEGMENT_RADIUS_DP
        val radii = when {
            checked -> floatArrayOf(start, start, start, start)
            index == 0 -> floatArrayOf(start, middle, middle, start)
            index == labels.lastIndex -> floatArrayOf(middle, start, start, middle)
            else -> floatArrayOf(middle, middle, middle, middle)
        }
        return Design.roundedCorners(
            context,
            if (checked) colors.primary else colors.secondaryContainer,
            radii
        )
    }

    companion object {
        fun pressedTint(colors: DesignColors): Int = ColorUtils.setAlphaComponent(colors.onSurface, 0x1C)
    }
}

internal fun View.announceAsChoice() {
    accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = RadioButton::class.java.name
            info.isCheckable = true
            info.isChecked = host.isSelected
        }
    }
}

internal fun View.announceAsButton() {
    accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = Button::class.java.name
        }
    }
}

internal fun designChip(context: Context, label: String, checked: Boolean, onChecked: (Boolean) -> Unit): Chip {
    val colors = Design.colors(context)
    val chip = Chip(context)
    chip.text = label
    chip.typeface = Ui.medium(context)
    chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.VALUE_SP)
    chip.isCheckable = true
    chip.isChecked = checked
    chip.isChipIconVisible = false
    chip.isCheckedIconVisible = true
    chip.checkedIcon = ContextCompat.getDrawable(context, R.drawable.ic_design_check)
    chip.checkedIconTint = ColorStateList.valueOf(colors.onSecondaryContainer)
    chip.chipMinHeight = Ui.dp(context, Design.CHIP_HEIGHT_DP).toFloat()
    chip.shapeAppearanceModel = chip.shapeAppearanceModel.toBuilder()
        .setAllCornerSizes(Ui.dp(context, Design.CHIP_RADIUS_DP).toFloat())
        .build()
    chip.chipStartPadding = Ui.dp(context, Design.CHIP_PADDING_DP).toFloat()
    chip.chipEndPadding = Ui.dp(context, Design.CHIP_PADDING_DP).toFloat()
    chip.textStartPadding = 0f
    chip.textEndPadding = 0f
    chip.iconStartPadding = Ui.dp(context, 5f).toFloat()
    chip.chipStrokeWidth = Ui.dp(context, 1f).toFloat()
    chip.chipStrokeColor = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
        intArrayOf(Color.TRANSPARENT, colors.outlineVariant)
    )
    chip.chipBackgroundColor = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
        intArrayOf(colors.secondaryContainer, Color.TRANSPARENT)
    )
    chip.setTextColor(
        ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(colors.onSecondaryContainer, colors.onSurfaceVariant)
        )
    )
    chip.setOnCheckedChangeListener { _, now -> onChecked(now) }
    return chip
}
