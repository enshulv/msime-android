package app.msime.android.settings.ui

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.settings.SettingEntry
import app.msime.android.theme.Design
import app.msime.android.theme.DesignRows
import app.msime.android.theme.DesignSegmented
import app.msime.android.theme.Ui
import app.msime.android.theme.designChip
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

sealed interface RowGroup {
    val titleRes: Int
    val keys: List<String>
}

class ChipRow(override val titleRes: Int, val members: Map<String, Int>, val blockedRes: Int? = null) : RowGroup {
    override val keys: List<String> = members.keys.toList()
}

class ModeRow(
    override val titleRes: Int,
    val modes: List<Mode>,
    val overriddenBy: String? = null,
    val overriddenRes: Int = 0
) : RowGroup {
    class Mode(val labelRes: Int, val hintRes: Int?, vararg val values: Pair<String, Boolean>)

    override val keys: List<String> = modes.flatMap { mode -> mode.values.map { it.first } }.distinct()
}

class GroupedRows(
    private val context: Context,
    private val display: TraditionalDisplay,
    private val rows: SettingRows,
    private val entries: Map<String, SettingEntry>
) {
    fun add(parent: LinearLayout, group: RowGroup): View = when (group) {
        is ChipRow -> chips(parent, group)
        is ModeRow -> modes(parent, group)
    }

    private fun entry(key: String): SettingEntry = entries.getValue(key)

    private fun say(res: Int): String = display.text(context.getString(res)).toString()

    private fun chips(parent: LinearLayout, group: ChipRow): View {
        val holder = block(group)
        val chips = ChipGroup(context)
        chips.chipSpacingHorizontal = Ui.dp(context, Design.CHIP_GAP_DP)
        chips.chipSpacingVertical = 0
        holder.addView(chips, below(Design.CHIP_TOUCH_GAP_DP))
        holder.setPadding(holder.paddingLeft, holder.paddingTop, holder.paddingRight, Ui.dp(context, 6f))
        val caption = caption(holder)
        var showing = false
        val members = linkedMapOf<SettingEntry, Chip>()
        for ((key, label) in group.members) {
            val entry = entry(key)
            lateinit var chip: Chip
            chip = designChip(context, say(label), rows.stored(entry) == true) { checked ->
                if (showing) return@designChip
                val state = rows.state(entry)
                if (state.stopped) {
                    showing = true
                    chip.isChecked = !checked
                    showing = false
                    explain(caption, state.message)
                } else {
                    rows.change(entry, checked)
                }
            }
            chip.tag = key
            chip.setEnsureMinTouchTargetSize(true)
            members[entry] = chip
            chips.addView(chip)
        }
        parent.addView(holder)
        rows.follow(holder, members.keys.toList()) {
            showing = true
            val reasons = linkedSetOf<String>()
            for ((entry, chip) in members) {
                val state = rows.state(entry)
                val unavailable = state.stopped && !state.keepsOne
                chip.visibility = if (rows.absent(entry)) View.GONE else View.VISIBLE
                chip.isChecked = rows.stored(entry) == true
                chip.isEnabled = !unavailable
                chip.alpha = if (unavailable) UNAVAILABLE_ALPHA else 1f
                chip.contentDescription = listOf(entry.title, state.message.takeIf { unavailable }.orEmpty())
                    .filter { it.isNotEmpty() }
                    .joinToString("\n") { display.text(it) }
                val noted = unavailable || !state.stopped
                if (noted && chip.visibility == View.VISIBLE) reasons.add(state.message)
            }
            showing = false
            val shown = members.values.any { it.visibility == View.VISIBLE }
            holder.visibility = if (shown) View.VISIBLE else View.GONE
            reasons.remove("")
            val shared = group.blockedRes?.takeIf { reasons.size > 1 }
            explain(caption, shared?.let(::say) ?: reasons.joinToString("\n"))
        }
        return holder
    }

    private fun modes(parent: LinearLayout, group: ModeRow): View {
        val holder = block(group)
        holder.tag = group.keys.first()
        fun current() = group.modes.indexOfLast { mode ->
            mode.values.all { (key, value) -> rows.stored(entry(key)) == value }
        }.coerceAtLeast(0)
        val segmented = DesignSegmented(context)
        segmented.show(group.modes.map { say(it.labelRes) }, current()) { which ->
            val chosen = group.modes[which]
            val takesOver = group.overriddenBy?.takeIf { chosen.hintRes != null }
            val values = chosen.values.toList() + listOfNotNull(takesOver?.let { it to false })
            rows.change(values.map { (key, value) -> entry(key) to value })
        }
        holder.addView(segmented, below(Design.BLOCK_GAP_DP))
        val caption = caption(holder)
        parent.addView(holder)
        rows.follow(holder, group.keys.map(::entry)) {
            segmented.select(current())
            val overridden = group.overriddenBy?.let { rows.stored(entry(it)) == true } == true
            val hint = if (overridden) group.overriddenRes else group.modes[current()].hintRes
            explain(caption, hint?.let(::say).orEmpty())
        }
        return holder
    }

    private fun block(group: RowGroup): LinearLayout {
        val holder = LinearLayout(context)
        holder.orientation = LinearLayout.VERTICAL
        holder.setPadding(
            Ui.dp(context, Design.ROW_INSET_DP),
            Ui.dp(context, Design.ROW_COLUMN_VERTICAL_DP),
            Ui.dp(context, Design.ROW_INSET_DP),
            Ui.dp(context, Design.ROW_COLUMN_VERTICAL_DP)
        )
        val title = TextView(context)
        title.text = say(group.titleRes)
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Design.ROW_TITLE_SP)
        title.typeface = Ui.regular(context)
        title.setTextColor(Design.colors(context).onSurface)
        title.includeFontPadding = false
        DesignRows.lineHeight(title, Design.ROW_TITLE_SP, 1.4f)
        holder.addView(title)
        return holder
    }

    private fun caption(holder: LinearLayout): TextView {
        val view = DesignRows.bodyText(context, "")
        view.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        DesignRows.lineHeight(view, Design.SUPPORTING_SP, 1.45f)
        holder.addView(view, below(Design.BLOCK_GAP_DP))
        return view
    }

    private fun explain(caption: TextView, text: String) {
        val shown = display.text(text).toString()
        if (caption.text.toString() != shown) caption.text = shown
        caption.visibility = if (shown.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun below(gap: Float) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = Ui.dp(context, gap) }

    private companion object {
        const val UNAVAILABLE_ALPHA = 0.38f
    }
}
