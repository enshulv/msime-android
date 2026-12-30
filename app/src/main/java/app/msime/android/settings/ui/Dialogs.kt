package app.msime.android.settings.ui

import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListAdapter
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import app.msime.android.theme.Design
import app.msime.android.theme.Ui
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class Dialogs(private val context: Context, private val display: TraditionalDisplay) {
    private fun builder(title: String) = MaterialAlertDialogBuilder(context).setTitle(display.text(title))

    private fun show(builder: MaterialAlertDialogBuilder): AlertDialog {
        val dialog = builder.show()
        style(dialog)
        dialog.window?.decorView?.let(display::apply)
        return dialog
    }

    private fun style(dialog: AlertDialog) {
        val colors = Design.colors(context)
        val window = dialog.window ?: return
        window.setBackgroundDrawable(Design.rounded(context, colors.surfaceContainerHigh, Design.DIALOG_RADIUS_DP))
        val width = context.resources.displayMetrics.widthPixels - Ui.dp(context, 36f) * 2
        window.setLayout(maxOf(width, Ui.dp(context, 240f)), ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.findViewById<TextView>(com.google.android.material.R.id.alertTitle)?.let {
            it.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.DIALOG_TITLE_SP)
            it.typeface = Ui.medium(context)
            it.setTextColor(colors.onSurface)
            it.includeFontPadding = false
        }
        dialog.findViewById<TextView>(android.R.id.message)?.let {
            it.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            it.typeface = Ui.regular(context)
            it.setTextColor(colors.onSurfaceVariant)
            it.setLineSpacing(Ui.dp(context, 2f).toFloat(), 1f)
        }
        for (which in intArrayOf(
            DialogInterface.BUTTON_POSITIVE,
            DialogInterface.BUTTON_NEGATIVE,
            DialogInterface.BUTTON_NEUTRAL
        )) {
            dialog.getButton(which)?.let { button ->
                button.isAllCaps = false
                button.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.BUTTON_TEXT_SP)
                button.typeface = Ui.medium(context)
                button.setTextColor(colors.primary)
                button.minWidth = 0
                button.minimumWidth = 0
                button.setPadding(
                    Ui.dp(context, 12f),
                    0,
                    Ui.dp(context, 12f),
                    0
                )
            }
        }
    }

    fun message(title: String, text: String) {
        show(builder(title).setMessage(display.text(text)).setPositiveButton(R.string.close, null))
    }

    fun confirm(title: String, text: String, onAccept: () -> Unit, onDecline: () -> Unit) {
        show(
            builder(title)
                .setMessage(display.text(text))
                .setPositiveButton(R.string.agree) { _, _ -> onAccept() }
                .setNegativeButton(R.string.cancel) { dialog, _ -> dialog.cancel() }
                .setOnCancelListener { onDecline() }
        )
    }

    fun pick(
        title: String,
        labels: List<String>,
        current: Int,
        disabled: Map<Int, String> = emptyMap(),
        onPick: (Int) -> Unit
    ) {
        val items = labels.map(display::text)
        val listener = DialogInterface.OnClickListener { dialog, which ->
            if (which !in disabled) {
                onPick(which)
                dialog.dismiss()
            }
        }
        val builder = builder(title).setSingleChoiceItems(
            choices(items, current, disabled),
            current,
            listener
        )
        val dialog = builder.show()
        styleSheet(dialog)
        dialog.window?.decorView?.let(display::apply)
    }

    private fun choices(items: List<CharSequence>, current: Int, disabled: Map<Int, String>): ListAdapter =
        object : ArrayAdapter<CharSequence>(
            context,
            com.google.android.material.R.layout.mtrl_alert_select_dialog_singlechoice,
            android.R.id.text1,
            items
        ) {
            override fun areAllItemsEnabled(): Boolean = false

            override fun isEnabled(position: Int): Boolean = position !in disabled

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val colors = Design.colors(context)
                val row = LinearLayout(context)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.minimumHeight = Ui.dp(context, Design.OPTION_HEIGHT_DP)
                row.setPadding(
                    Ui.dp(context, Design.OPTION_INSET_DP),
                    0,
                    Ui.dp(context, Design.OPTION_INSET_DP),
                    0
                )
                val text = TextView(context)
                text.text = items[position]
                text.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.OPTION_TEXT_SP)
                val selected = position == current
                text.typeface = if (selected) Ui.medium(context) else Ui.regular(context)
                text.setTextColor(if (selected) colors.primary else colors.onSurface)
                row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                val check = ImageView(context)
                check.setImageResource(R.drawable.ic_design_check)
                check.setColorFilter(colors.primary)
                val size = Ui.dp(context, 20f)
                check.visibility = if (selected) View.VISIBLE else View.INVISIBLE
                row.addView(check, LinearLayout.LayoutParams(size, size))
                val reason = disabled[position]
                row.isEnabled = reason == null
                row.alpha = if (reason == null) 1f else 0.38f
                row.contentDescription = reason?.let {
                    display.text(context.getString(R.string.setting_unavailable, items[position], it))
                }
                return row
            }
        }

    private fun styleSheet(dialog: AlertDialog) {
        val colors = Design.colors(context)
        val window = dialog.window ?: return
        window.setGravity(Gravity.BOTTOM)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        val shape = GradientDrawable()
        shape.shape = GradientDrawable.RECTANGLE
        shape.setColor(colors.surfaceContainerLow)
        shape.cornerRadii = FloatArray(8) { index ->
            if (index < 4) Ui.dp(context, Design.SHEET_RADIUS_DP).toFloat() else 0f
        }
        window.setBackgroundDrawable(shape)
        dialog.findViewById<TextView>(com.google.android.material.R.id.alertTitle)?.let {
            it.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.SHEET_TITLE_SP)
            it.typeface = Ui.medium(context)
            it.setTextColor(colors.onSurface)
            it.includeFontPadding = false
        }
        val panel = dialog.findViewById<ViewGroup>(com.google.android.material.R.id.parentPanel) ?: return
        panel.setPadding(0, 0, 0, Ui.dp(context, 30f))
        val grab = FrameLayout(context)
        val bar = View(context)
        bar.background = Design.rounded(context, ColorUtils.setAlphaComponent(colors.outline, 153), 2f)
        val barParams = FrameLayout.LayoutParams(
            Ui.dp(context, Design.SHEET_GRAB_WIDTH_DP),
            Ui.dp(context, Design.SHEET_GRAB_HEIGHT_DP),
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        )
        barParams.topMargin = Ui.dp(context, 14f)
        grab.addView(bar, barParams)
        panel.addView(
            grab,
            0,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, 30f))
        )
        dialog.listView?.isVerticalScrollBarEnabled = false
    }

    fun pickMany(title: String, labels: List<String>, chosen: BooleanArray, onDone: (BooleanArray) -> Unit) {
        val items = labels.map(display::text).toTypedArray()
        show(
            builder(title)
                .setMultiChoiceItems(items, chosen) { _, which, checked -> chosen[which] = checked }
                .setPositiveButton(R.string.confirm) { _, _ -> onDone(chosen) }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    fun text(
        title: String,
        current: String,
        lines: Int = 1,
        secret: Boolean = false,
        note: String? = null,
        onDone: (String) -> Unit
    ) {
        val colors = Design.colors(context)
        val field = EditText(context)
        field.inputType = when {
            secret -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            lines > 1 -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            else -> InputType.TYPE_CLASS_TEXT
        }
        field.minLines = lines
        field.setText(current)
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.OPTION_TEXT_SP)
        field.typeface = Ui.regular(context)
        field.setTextColor(colors.onSurface)
        field.setHintTextColor(colors.onSurfaceVariant)
        field.setBackground(Design.rounded(context, colors.surfaceContainerHighest, Design.FIELD_RADIUS_DP))
        field.setPadding(
            Ui.dp(context, 16f),
            Ui.dp(context, 14f),
            Ui.dp(context, 16f),
            Ui.dp(context, 14f)
        )
        field.minimumHeight = Ui.dp(context, Design.FIELD_HEIGHT_DP)
        show(
            builder(title)
                .setMessage(note?.let(display::text))
                .setView(padded(field, vertical = 8f))
                .setPositiveButton(R.string.confirm) { _, _ -> onDone(field.text.toString()) }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    fun slide(title: String, max: Int, range: IntProgression, current: Int, unit: String, onDone: (Int) -> Unit) {
        val colors = Design.colors(context)
        val column = LinearLayout(context)
        column.orientation = LinearLayout.VERTICAL
        val value = TextView(context)
        val bar = SeekBar(context)
        fun chosen() = minOf(max, range.first + bar.progress * range.step)
        bar.max = (max - range.first + range.step - 1) / range.step
        bar.progress = (current - range.first) / range.step
        bar.contentDescription = display.text(title)
        bar.progressTintList = ColorStateList.valueOf(colors.primary)
        bar.progressBackgroundTintList = ColorStateList.valueOf(colors.secondaryContainer)
        bar.thumbTintList = ColorStateList.valueOf(colors.primary)
        bar.splitTrack = false
        value.text = "${chosen()}$unit"
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.OPTION_TEXT_SP)
        value.typeface = Ui.medium(context)
        value.setTextColor(colors.primary)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                value.text = "${chosen()}$unit"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        column.addView(value)
        column.addView(bar)
        show(
            builder(title)
                .setView(padded(column, vertical = 8f))
                .setPositiveButton(R.string.confirm) { _, _ -> onDone(chosen()) }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun padded(view: View, vertical: Float = 0f): FrameLayout {
        val frame = FrameLayout(context)
        val side = Ui.dp(context, 24f)
        frame.setPadding(side, Ui.dp(context, vertical), side, 0)
        frame.addView(view)
        return frame
    }
}
