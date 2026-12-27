package app.msime.android.settings.ui

import android.content.Context
import android.content.DialogInterface
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListAdapter
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.msime.android.R
import app.msime.android.theme.Ui
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class Dialogs(private val context: Context, private val display: TraditionalDisplay) {
    private fun builder(title: String) = MaterialAlertDialogBuilder(context).setTitle(display.text(title))

    private fun show(builder: MaterialAlertDialogBuilder): AlertDialog {
        val dialog = builder.show()
        dialog.window?.decorView?.let(display::apply)
        return dialog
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
        val items = labels.map(display::text).toTypedArray()
        val listener = DialogInterface.OnClickListener { dialog, which ->
            if (which !in disabled) {
                onPick(which)
                dialog.dismiss()
            }
        }
        val builder = builder(title)
        if (disabled.isEmpty()) {
            builder.setSingleChoiceItems(items, current, listener)
        } else {
            builder.setSingleChoiceItems(choices(items, disabled), current, listener)
        }
        show(builder)
    }

    private fun choices(items: Array<CharSequence>, disabled: Map<Int, String>): ListAdapter =
        object : ArrayAdapter<CharSequence>(
            context,
            com.google.android.material.R.layout.mtrl_alert_select_dialog_singlechoice,
            android.R.id.text1,
            items
        ) {
            override fun areAllItemsEnabled(): Boolean = false

            override fun isEnabled(position: Int): Boolean = position !in disabled

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent)
                val reason = disabled[position]
                view.isEnabled = reason == null
                view.contentDescription = reason?.let {
                    display.text(context.getString(R.string.setting_unavailable, items[position], it))
                }
                return view
            }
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
        val field = EditText(context)
        field.inputType = when {
            secret -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            lines > 1 -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            else -> InputType.TYPE_CLASS_TEXT
        }
        field.minLines = lines
        field.setText(current)
        show(
            builder(title)
                .setMessage(note?.let(display::text))
                .setView(padded(field))
                .setPositiveButton(R.string.confirm) { _, _ -> onDone(field.text.toString()) }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    fun slide(title: String, max: Int, range: IntProgression, current: Int, unit: String, onDone: (Int) -> Unit) {
        val column = LinearLayout(context)
        column.orientation = LinearLayout.VERTICAL
        val value = TextView(context)
        val bar = SeekBar(context)
        fun chosen() = minOf(max, range.first + bar.progress * range.step)
        bar.max = (max - range.first + range.step - 1) / range.step
        bar.progress = (current - range.first) / range.step
        bar.contentDescription = display.text(title)
        value.text = "${chosen()}$unit"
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
                .setView(padded(column))
                .setPositiveButton(R.string.confirm) { _, _ -> onDone(chosen()) }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun padded(view: View): FrameLayout {
        val frame = FrameLayout(context)
        val side = Ui.dp(context, 24f)
        frame.setPadding(side, Ui.dp(context, 8f), side, 0)
        frame.addView(view)
        return frame
    }
}
