package app.msime.android.panels

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.handwriting.HandwritingNotice
import app.msime.android.handwriting.HandwritingState
import app.msime.android.handwriting.ModelDownload
import app.msime.android.handwriting.NoticeAction
import app.msime.android.handwriting.Stroke
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.paintPanel
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val REPEAT_MILLIS = 60L

@SuppressLint("ViewConstructor")
class HandwritingPanel(context: Context, strokeWidthDp: Int = 4) : LinearLayout(context) {
    interface Listener {
        fun onCanvasSize(width: Float, height: Float)
        fun onStroke(stroke: Stroke)
        fun onBackspace()
        fun onClear()
        fun onSpace()
        fun onEnter()
        fun onPunctuation(key: Char)
        fun onKeyboard()
        fun onNoticeAction(action: NoticeAction)
    }

    var listener: Listener? = null
        set(value) {
            field = value
            if (canvas.width > 0) value?.onCanvasSize(canvas.width.toFloat(), canvas.height.toFloat())
        }

    val canvas = InkCanvasView(context)

    private val palette = ThemeManager.keyboardPalette(context)
    private val message = TextView(context)
    private val actionRow = LinearLayout(context)
    private val notice = LinearLayout(context)

    private val punctuationKeys = LinkedHashMap<Char, TextView>()

    init {
        orientation = VERTICAL
        paintPanel(palette.keyboardColor)
        canvas.style(palette.keyText, strokeWidthDp)
        canvas.onStroke = { listener?.onStroke(it) }
        canvas.onSize = { width, height -> listener?.onCanvasSize(width, height) }

        val writing = FrameLayout(context)
        if (ThemeManager.keyboardSkin(context) != null) writing.setBackgroundColor(palette.keyBackground)
        writing.addView(canvas, FrameLayout.LayoutParams(MATCH, MATCH))
        notice.orientation = VERTICAL
        notice.gravity = Gravity.CENTER
        message.gravity = Gravity.CENTER
        message.setTextColor(palette.candidateComment)
        message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        message.setPadding(dp(12), dp(4), dp(12), dp(4))
        actionRow.gravity = Gravity.CENTER
        notice.addView(message)
        notice.addView(actionRow)
        notice.visibility = View.GONE
        writing.addView(notice, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))

        val side = column()
        side.addView(backspaceKey().flush(), keyParams(vertical = true))
        side.addView(key(R.string.handwriting_clear) { listener?.onClear() }.flush(), keyParams(vertical = true))
        side.addView(key(R.string.handwriting_enter) { listener?.onEnter() }.flush(), keyParams(vertical = true))

        val sideways = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val upper = if (sideways) column() else LinearLayout(context)
        if (sideways) {
            orientation = HORIZONTAL
            upper.addView(writing, LayoutParams(MATCH, 0, 1f))
            addView(upper, LayoutParams(0, MATCH, 1f))
            addView(side, LayoutParams(dp(56), MATCH))
        } else {
            upper.addView(writing, LayoutParams(0, MATCH, 1f))
            upper.addView(side, LayoutParams(dp(56), MATCH))
            addView(upper, LayoutParams(MATCH, 0, 1f))
        }

        val bottom = LinearLayout(context)
        bottom.addView(key(R.string.handwriting_keyboard) { listener?.onKeyboard() }.flush(), keyParams(weight = 1.5f))
        bottom.addView(punctuationKey("，", ',').flush(), keyParams())
        bottom.addView(key(R.string.handwriting_space) { listener?.onSpace() }.flush(), keyParams(weight = 3f))
        bottom.addView(punctuationKey("。", '.').flush(), keyParams())
        bottom.addView(punctuationKey("？", '?').flush(), keyParams())
        bottom.addView(punctuationKey("！", '!').flush(), keyParams())
        (if (sideways) upper else this).addView(bottom, LayoutParams(MATCH, dp(52)))
    }

    fun render(state: HandwritingState) {
        canvas.strokes = state.strokes
        val current = state.notice
        notice.visibility = if (current == null) View.GONE else View.VISIBLE
        actionRow.removeAllViews()
        if (current == null) return
        message.text = textOf(current)
        for (action in current.actions) {
            actionRow.addView(
                key(labelOf(action)) { listener?.onNoticeAction(action) },
                LayoutParams(WRAP, dp(48)).apply { setMargins(dp(4), 0, dp(4), 0) }
            )
        }
    }

    private fun textOf(notice: HandwritingNotice): String = when (notice) {
        HandwritingNotice.NoResult -> context.getString(R.string.handwriting_no_result)

        HandwritingNotice.Failed -> context.getString(R.string.handwriting_failed)

        HandwritingNotice.TooManyStrokes -> context.getString(R.string.handwriting_too_many_strokes)

        HandwritingNotice.ModelBroken -> context.getString(R.string.handwriting_model_broken)

        HandwritingNotice.Unavailable -> context.getString(R.string.handwriting_unavailable)

        is HandwritingNotice.Downloading ->
            context.getString(R.string.handwriting_downloading, (notice.fraction * 100).roundToInt())

        is HandwritingNotice.ModelMissing -> missingText(notice.download)
    }

    private fun missingText(download: ModelDownload?): String {
        val needed = context.getString(R.string.handwriting_model_missing)
        if (download == null) return needed
        val megabytes = ceil(download.bytes / 1_000_000.0).toInt()
        return needed + "\n" + context.getString(
            R.string.handwriting_model_terms,
            megabytes,
            context.getString(download.source),
            context.getString(download.license)
        )
    }

    private fun labelOf(action: NoticeAction): Int = when (action) {
        NoticeAction.DOWNLOAD -> R.string.handwriting_download
        NoticeAction.IMPORT -> R.string.handwriting_import
        NoticeAction.REDOWNLOAD -> R.string.handwriting_redownload
        NoticeAction.SWITCH_INPUT_METHOD -> R.string.handwriting_switch_input_method
    }

    private fun column() = LinearLayout(context).also { it.orientation = VERTICAL }

    private fun key(label: Int, action: () -> Unit) = key(context.getString(label), action)

    fun showMarks(mark: (Char) -> String) = punctuationKeys.forEach { (key, view) ->
        view.text = mark(key)
        view.contentDescription = view.text
    }

    private fun punctuationKey(label: String, key: Char) =
        key(label) { listener?.onPunctuation(key) }.also { punctuationKeys[key] = it }

    private fun key(label: String, action: () -> Unit): TextView {
        val view = TextView(context)
        view.text = label
        view.contentDescription = label
        view.gravity = Gravity.CENTER
        view.minWidth = dp(48)
        view.minHeight = dp(48)
        view.setPadding(dp(8), 0, dp(8), 0)
        view.setTextColor(palette.keyText)
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        view.background = GradientDrawable().apply {
            setColor(palette.keyBackground)
            cornerRadius = dp(8).toFloat()
        }
        view.isFocusable = true
        view.setOnClickListener { action() }
        return view
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun backspaceKey(): TextView {
        val view = key(R.string.handwriting_backspace) { listener?.onBackspace() }
        val repeat = object : Runnable {
            override fun run() {
                listener?.onBackspace()
                view.postDelayed(this, REPEAT_MILLIS)
            }
        }
        view.setOnLongClickListener {
            repeat.run()
            true
        }
        view.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                view.removeCallbacks(repeat)
            }
            false
        }
        view.addOnAttachStateChangeListener(object : OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(attached: View) {}

            override fun onViewDetachedFromWindow(detached: View) {
                view.removeCallbacks(repeat)
            }
        })
        return view
    }

    private fun TextView.flush(): TextView {
        val gap = dp(KEY_GAP)
        background = InsetDrawable(background, gap)
        setPadding(dp(8) + gap, gap, dp(8) + gap, gap)
        minWidth = dp(48) + gap * 2
        minHeight = dp(48) + gap * 2
        return this
    }

    private fun keyParams(weight: Float = 1f, vertical: Boolean = false): LayoutParams =
        if (vertical) LayoutParams(MATCH, 0, weight) else LayoutParams(0, MATCH, weight)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private companion object {
        const val MATCH = LayoutParams.MATCH_PARENT
        const val KEY_GAP = 2
        const val WRAP = LayoutParams.WRAP_CONTENT
    }
}
