package app.msime.android.settings.ui

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.settings.NetworkConsent
import app.msime.android.settings.ProxyAddress
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingEntry
import app.msime.android.settings.SettingsStore
import app.msime.android.theme.FontLibrary
import app.msime.android.theme.Fonts
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

fun interface WriteRule {
    fun write(value: Any, revert: () -> Unit, apply: () -> Unit)
}

class SettingRows(
    private val context: Context,
    private val display: TraditionalDisplay,
    private val rules: Map<String, WriteRule>,
    private val importFont: (SettingEntry) -> Unit,
    private val changed: (SettingEntry) -> Unit
) {
    private val preferences = SettingsStore(context).raw()
    private val dialogs = Dialogs(context, display)

    fun add(parent: LinearLayout, entry: SettingEntry): View {
        val row = when (val control = entry.control) {
            is SettingControl.Switch -> switch(entry)
            is SettingControl.Choice -> choice(entry, control)
            is SettingControl.Range -> range(entry, control)
            is SettingControl.Flags -> flags(entry, control)
            is SettingControl.Text -> text(entry)
            is SettingControl.Selection -> selection(entry, control)
            is SettingControl.TextList -> textList(entry)
            is SettingControl.Table -> text(entry)
            SettingControl.Secret -> error("no secret setting is placed on a settings page")
        }
        parent.addView(row)
        return row
    }

    private fun write(entry: SettingEntry, value: Any, revert: () -> Unit = {}, after: () -> Unit = {}) {
        val apply = {
            StoredSettings.write(preferences, entry, value)
            after()
            changed(entry)
        }
        val rule = rules[entry.key]
        if (rule == null) apply() else rule.write(value, revert, apply)
    }

    private fun switch(entry: SettingEntry): View {
        var toggle: CompoundButton? = null
        val current = StoredSettings.read(preferences, entry) == true
        val row = Ui.switchRow(context, entry.title, entry.summary, current) { checked ->
            val button = toggle ?: return@switchRow
            val revert = { button.isChecked = !checked }
            val store = { write(entry, checked, revert) }
            if (checked && entry.notice.isNotEmpty()) afterNotice(entry, revert, store) else store()
        }
        toggle = descendant(row)
        toggle?.contentDescription = display.text(entry.title)
        return row
    }

    private fun afterNotice(entry: SettingEntry, revert: () -> Unit, store: () -> Unit) {
        val consent = NetworkConsent(context)
        if (!consent.needsNotice(entry.key, entry.notice)) return store()
        val accept = {
            consent.accept(entry.key, entry.notice)
            store()
        }
        dialogs.confirm(entry.title, entry.notice, accept, revert)
    }

    private fun descendant(view: View): CompoundButton? {
        if (view is CompoundButton) return view
        if (view !is ViewGroup) return null
        return (0 until view.childCount).firstNotNullOfOrNull { descendant(view.getChildAt(it)) }
    }

    private fun value(entry: SettingEntry, shown: () -> String, onClick: (refresh: () -> Unit) -> Unit): View {
        val holder = LinearLayout(context)
        holder.orientation = LinearLayout.VERTICAL
        var label: TextView? = null
        val refresh = { label?.text = display.text(shown()) }
        label = Ui.valueRow(holder, context, entry.title, shown()) { onClick(refresh) }
        if (entry.summary.isNotEmpty()) holder.addView(caption(entry.summary))
        return holder
    }

    private fun caption(text: String): TextView {
        val view = TextView(context)
        view.text = text
        view.textSize = 12f
        view.typeface = Ui.regular(context)
        return view
    }

    private fun choice(entry: SettingEntry, control: SettingControl.Choice): View {
        if (control.values.all { it is Boolean }) return switch(entry)
        fun index() = control.values.indexOf(StoredSettings.read(preferences, entry))
        val shown = { control.labels.getOrElse(index()) { StoredSettings.read(preferences, entry).toString() } }
        return value(entry, shown) { refresh ->
            dialogs.pick(entry.title, control.labels, index()) { which ->
                write(entry, control.values[which], after = refresh)
            }
        }
    }

    private fun range(entry: SettingEntry, control: SettingControl.Range): View {
        fun current() = StoredSettings.read(preferences, entry) as Long
        val shown = {
            control.labels.getOrNull(control.choices.indexOf(current())) ?: "${current()}${control.unit}"
        }
        return value(entry, shown) { refresh ->
            if (control.choices.isEmpty()) {
                val steps = IntProgression.fromClosedRange(control.min.toInt(), control.max.toInt(), control.step)
                dialogs.slide(entry.title, control.max.toInt(), steps, current().toInt(), control.unit) {
                    write(entry, it.toLong(), after = refresh)
                }
            } else {
                val labels = control.labels.ifEmpty { control.choices.map { "$it${control.unit}" } }
                dialogs.pick(entry.title, labels, control.choices.indexOf(current())) { which ->
                    write(entry, control.choices[which], after = refresh)
                }
            }
        }
    }

    private fun flags(entry: SettingEntry, control: SettingControl.Flags): View {
        val holder = LinearLayout(context)
        holder.orientation = LinearLayout.VERTICAL
        holder.addView(Ui.row(context, 0, entry.title, entry.summary, null, null))
        val group = ChipGroup(context)
        group.chipSpacingHorizontal = Ui.dp(context, 6f)
        control.labels.forEachIndexed { index, label ->
            val bit = 1 shl index
            val chip = Chip(context)
            chip.text = label
            chip.typeface = Ui.regular(context)
            chip.isCheckable = true
            chip.isChecked = (StoredSettings.read(preferences, entry) as Int) and bit != 0
            chip.setOnCheckedChangeListener { _, checked ->
                val bits = StoredSettings.read(preferences, entry) as Int
                write(entry, if (checked) bits or bit else bits and bit.inv())
            }
            group.addView(chip)
        }
        holder.addView(group)
        return holder
    }

    private fun text(entry: SettingEntry): View = when (entry.editor) {
        "font" -> font(entry)

        "color" -> color(entry)

        "proxy" -> freeText(entry) {
            if (it.isBlank()) "" else ProxyAddress.parse(it)?.toString()
        }

        else -> freeText(entry) { it.trim() }
    }

    private fun freeText(entry: SettingEntry, accept: (String) -> String?): View {
        fun current() = StoredSettings.read(preferences, entry) as String
        return value(entry, { current().ifEmpty { context.getString(R.string.not_set) } }) { refresh ->
            dialogs.text(entry.title, current()) { typed ->
                val accepted = accept(typed)
                if (accepted == null) {
                    dialogs.message(entry.title, context.getString(R.string.invalid_value))
                } else {
                    write(entry, accepted, after = refresh)
                }
            }
        }
    }

    private fun color(entry: SettingEntry): View {
        val values = listOf(AUTO_COLOR) + ThemeManager.PRESET_COLORS.map { "#%06X".format(it and 0xFFFFFF) }
        val labels = listOf(context.getString(R.string.follow_theme)) + ThemeManager.PRESET_NAMES
        fun current() = StoredSettings.read(preferences, entry) as String
        val shown = { labels.getOrElse(values.indexOf(current())) { current() } }
        return value(entry, shown) { refresh ->
            dialogs.pick(entry.title, labels, values.indexOf(current())) {
                write(entry, values[it], after = refresh)
            }
        }
    }

    private fun font(entry: SettingEntry): View {
        val default = (entry.control as SettingControl.Text).default
        val library = Fonts.library(context)
        fun values() = listOf(default, Fonts.SYSTEM) + library.choices()
        fun label(choice: String) = when (choice) {
            default -> default.ifEmpty { context.getString(R.string.follow_chinese_font) }
            Fonts.SYSTEM -> context.getString(R.string.system_font)
            else -> choice.removePrefix(FontLibrary.PREFIX)
        }
        fun current() = (StoredSettings.read(preferences, entry) as String).takeIf { it in values() } ?: default
        return value(entry, { label(current()) }) { refresh ->
            val choices = values()
            val labels = choices.map(::label) + context.getString(R.string.import_font)
            dialogs.pick(entry.title, labels, choices.indexOf(current())) { which ->
                if (which == choices.size) importFont(entry) else write(entry, choices[which], after = refresh)
            }
        }
    }

    private fun selection(entry: SettingEntry, control: SettingControl.Selection): View {
        fun current() = (StoredSettings.read(preferences, entry) as List<*>).map { it.toString() }
        val shown = { current().joinToString("、") { control.labels[control.values.indexOf(it)] } }
        return value(entry, shown) { refresh ->
            val chosen = BooleanArray(control.values.size) { control.values[it] in current() }
            dialogs.pickMany(entry.title, control.labels, chosen) { picked ->
                val values = control.values.filterIndexed { index, _ -> picked[index] }
                write(entry, values.take(control.max), after = refresh)
            }
        }
    }

    private fun textList(entry: SettingEntry): View {
        fun current() = (StoredSettings.read(preferences, entry) as List<*>).map { it.toString() }
        val shown = { current().joinToString("、").ifEmpty { context.getString(R.string.not_set) } }
        return value(entry, shown) { refresh ->
            dialogs.text(entry.title, current().joinToString("\n"), lines = 4) { typed ->
                val values = typed.split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                write(entry, values, after = refresh)
            }
        }
    }

    private companion object {
        const val AUTO_COLOR = "auto"
    }
}
