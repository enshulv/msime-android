/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.msime.android.R
import app.msime.android.resources.ENGLISH_PHRASES
import app.msime.android.resources.HANDWRITING_ENGLISH
import app.msime.android.resources.HANDWRITING_SIMPLIFIED
import app.msime.android.resources.JAPANESE_DICTIONARY
import app.msime.android.resources.ResourceState
import app.msime.android.resources.SENSE_VOICE_MODEL
import app.msime.android.resources.SENTENCE_SPEECH_MODEL
import app.msime.android.resources.SPEECH_DETECTOR
import app.msime.android.resources.STREAMING_SPEECH_MODEL
import app.msime.android.theme.Design
import app.msime.android.theme.DesignRows
import app.msime.android.theme.Ui
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.progressindicator.CircularProgressIndicator

private const val MARK_DP = 48f
private const val MARK_DISC_DP = 40f
private const val MARK_GLYPH_DP = 20f
private const val RING_DP = 3f
private const val PERCENT = 100

internal val ResourceState.busy: Boolean
    get() = this is ResourceState.Downloading || this is ResourceState.Unpacking

internal enum class ResourceSection(val titleRes: Int) {
    SENTENCE(R.string.resources_section_sentence),
    SPEECH(R.string.resources_section_speech),
    HANDWRITING(R.string.resources_section_handwriting),
    DICTIONARY(R.string.resources_section_dictionary);

    companion object {
        fun of(id: String): ResourceSection = when (id) {
            STREAMING_SPEECH_MODEL, SENTENCE_SPEECH_MODEL, SENSE_VOICE_MODEL, SPEECH_DETECTOR -> SPEECH
            HANDWRITING_SIMPLIFIED, HANDWRITING_ENGLISH -> HANDWRITING
            JAPANESE_DICTIONARY, ENGLISH_PHRASES -> DICTIONARY
            else -> SENTENCE
        }
    }
}

internal class ResourceRow(private val context: Context, private val name: String, open: () -> Unit) {
    class Mark(val icon: Int, val label: Int, val act: () -> Unit)

    private val brief = DesignRows.bodyText(context, "")
    private val disc = ImageView(context)
    private val ring = CircularProgressIndicator(context)
    private val control = FrameLayout(context)
    val view: LinearLayout = DesignRows.row(context, 0, name, null, control) { open() }

    init {
        val colors = Design.colors(context)
        val texts = view.getChildAt(0) as LinearLayout
        brief.maxLines = 2
        brief.ellipsize = android.text.TextUtils.TruncateAt.END
        DesignRows.lineHeight(brief, Design.SUPPORTING_SP, 1.45f)
        texts.addView(brief)
        ring.indicatorSize = Ui.dp(context, MARK_DISC_DP)
        ring.trackThickness = Ui.dp(context, RING_DP)
        ring.trackColor = colors.secondaryContainer
        ring.setIndicatorColor(colors.primary)
        val whole = Ui.dp(context, MARK_DP)
        control.addView(ring, FrameLayout.LayoutParams(whole, whole, Gravity.CENTER))
        val size = Ui.dp(context, MARK_DISC_DP)
        control.addView(disc, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
        disc.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val inset = (size - Ui.dp(context, MARK_GLYPH_DP)) / 2
        disc.setPadding(inset, inset, inset, inset)
        val params = LinearLayout.LayoutParams(whole, whole)
        params.marginStart = Ui.dp(context, 8f)
        control.layoutParams = params
        view.setPadding(
            view.paddingLeft,
            view.paddingTop,
            Ui.dp(context, Design.ROW_VERTICAL_DP),
            view.paddingBottom
        )
    }

    fun show(text: String, state: ResourceState, mark: Mark?) {
        val colors = Design.colors(context)
        if (brief.text.toString() != text) brief.text = text
        val problem = state is ResourceState.Unavailable
        brief.setTextColor(if (problem) colors.error else colors.onSurfaceVariant)
        ring.visibility = if (state.busy) View.VISIBLE else View.GONE
        when (state) {
            is ResourceState.Downloading -> ring.progress = share(state.received, state.total)
            is ResourceState.Unpacking -> ring.progress = share(state.done, state.total)
            else -> Unit
        }
        disc.setImageResource(mark?.icon ?: R.drawable.ic_design_check_circle_fill)
        disc.setColorFilter(if (mark == null || state.busy) colors.primary else colors.onSecondaryContainer)
        disc.background = when {
            mark == null || state.busy -> null
            else -> Design.rounded(context, colors.secondaryContainer, MARK_DISC_DP / 2f)
        }
        control.contentDescription = mark?.let { "${context.getString(it.label)} $name" }
        control.setOnClickListener(mark?.let { shown -> View.OnClickListener { shown.act() } })
        control.isClickable = mark != null
        control.isFocusable = mark != null
    }

    private fun share(done: Long, total: Long): Int = (done * PERCENT / maxOf(total, 1)).toInt()
}

internal class ResourceSheet(private val context: Context, facts: Facts) {
    class Facts(val name: String, val purpose: String, val numbers: List<Pair<String, String>>, val credit: String)

    class Action(val button: View) {
        var wanted: (ResourceState) -> Boolean = { true }

        fun shownWhen(rule: (ResourceState) -> Boolean) {
            wanted = rule
        }
    }

    private val dialog = BottomSheetDialog(context)
    private val column = LinearLayout(context)
    private val status = DesignRows.bodyText(context, "")
    private val actions = mutableListOf<Action>()

    init {
        val colors = Design.colors(context)
        column.orientation = LinearLayout.VERTICAL
        val side = Ui.dp(context, Design.OPTION_INSET_DP)
        column.setPadding(side, side, side, side)
        val radius = Design.SHEET_RADIUS_DP
        column.background = Design.roundedCorners(
            context,
            colors.surfaceContainerLow,
            floatArrayOf(radius, radius, 0f, 0f)
        )
        val title = TextView(context)
        title.text = facts.name
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Design.SHEET_TITLE_SP)
        title.typeface = Ui.medium(context)
        title.setTextColor(colors.onSurface)
        title.isAccessibilityHeading = true
        column.addView(title)
        val purpose = DesignRows.bodyText(context, facts.purpose)
        DesignRows.lineHeight(purpose, Design.SUPPORTING_SP, 1.45f)
        column.addView(purpose, spaced(6f))
        val numbers = LinearLayout(context)
        numbers.background = Design.rounded(context, colors.card, Design.ROW_INSET_DP)
        val pad = Ui.dp(context, Design.ROW_COLUMN_VERTICAL_DP)
        numbers.setPadding(0, pad, 0, pad)
        for ((label, value) in facts.numbers) numbers.addView(number(label, value), share())
        column.addView(numbers, spaced(16f))
        column.addView(status, spaced(14f))
        val credit = DesignRows.bodyText(context, facts.credit)
        credit.setTextIsSelectable(true)
        DesignRows.lineHeight(credit, Design.SUPPORTING_SP, 1.5f)
        column.addView(credit, spaced(10f))
        val scroll = ScrollView(context)
        scroll.addView(column)
        dialog.setContentView(scroll)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
        (scroll.parent as View).setBackgroundColor(android.graphics.Color.TRANSPARENT)
    }

    fun action(label: Int, primary: Boolean, act: () -> Unit): Action {
        val button = Ui.button(context, context.getString(label), !primary)
        button.setOnClickListener {
            dialog.dismiss()
            act()
        }
        column.addView(button, spaced(if (actions.isEmpty()) 18f else 8f))
        return Action(button).also(actions::add)
    }

    fun show(text: String, state: ResourceState) {
        if (status.text.toString() != text) status.text = text
        actions.forEach { it.button.visibility = if (it.wanted(state)) View.VISIBLE else View.GONE }
    }

    fun closed(then: () -> Unit) = dialog.setOnDismissListener { then() }

    fun show() = dialog.show()

    private fun number(label: String, value: String): View {
        val cell = LinearLayout(context)
        cell.orientation = LinearLayout.VERTICAL
        cell.gravity = Gravity.CENTER
        cell.addView(DesignRows.bodyText(context, label).apply { gravity = Gravity.CENTER })
        val shown = DesignRows.bodyText(context, value)
        shown.gravity = Gravity.CENTER
        shown.typeface = Ui.medium(context)
        shown.setTextColor(Design.colors(context).onSurface)
        shown.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Design.BUTTON_TEXT_SP)
        cell.addView(shown, spaced(3f))
        return cell
    }

    private fun share() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

    private fun spaced(top: Float) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = Ui.dp(context, top) }
}
