/*
 * SPDX-License-Identifier: LGPL-2.1-or-later AND GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Clipboard window adapted from fcitx5-android input/clipboard/ClipboardUi.kt,
 * ClipboardEntryUi.kt and ClipboardStateMachine.kt.
 */
package app.msime.android.clipboard

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.msime.android.R
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.paintPanel

class ClipboardPanel(context: Context) : LinearLayout(context) {
    enum class Tab(val title: Int) {
        HISTORY(R.string.clipboard_title),
        PHRASES(R.string.clipboard_phrases)
    }

    interface Listener {
        fun onBack()
        fun onTab(tab: Tab)
        fun onManage(anchor: View)
        fun onCardTap(text: String)
        fun onCardMenu(anchor: View, text: String)
        fun onTurnOn()
        fun onAddPhrase()
        fun onCancelSelecting()
        fun onDeleteSelected()
    }

    data class Card(val text: String, val pinned: Boolean, val selected: Boolean)

    sealed interface Content {
        data class Cards(val cards: List<Card>, val selecting: Boolean = false) : Content

        data object Empty : Content

        data object NoPhrases : Content

        data object Off : Content

        data object Hidden : Content

        data object Locked : Content
    }

    data class Page(val tab: Tab, val content: Content, val manageable: Boolean)

    private var colorBg = 0
    private var colorEntry = 0
    private var colorCard = 0
    private var colorPinned = 0
    private var colorOnPinned = 0
    private var colorText = 0
    private var colorHint = 0
    private var colorAccent = 0
    private var colorOnAccent = 0
    private var colorKey = 0
    private var colorKeyText = 0
    private var regular: Typeface = Typeface.DEFAULT
    private var medium: Typeface = Typeface.DEFAULT_BOLD

    private val backView = ImageView(context)
    private val cancelView = headerButton(R.string.clipboard_cancel) { listener?.onCancelSelecting() }
    private val segments = LinearLayout(context)
    private val segmentViews = Tab.entries.associateWith { tab ->
        TextView(context).apply {
            setText(tab.title)
            gravity = Gravity.CENTER
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, HEADER_SP)
            minWidth = dp(TOUCH)
            setOnClickListener { listener?.onTab(tab) }
        }
    }
    private val countView = TextView(context)
    private val manageView = headerButton(R.string.clipboard_manage) { listener?.onManage(it) }
    private val deleteView = headerButton(R.string.clipboard_delete_selected) { listener?.onDeleteSelected() }
    private val scroll = ScrollView(context)
    private val list = LinearLayout(context)
    private val notice = LinearLayout(context)
    private val noticeView = TextView(context)
    private val turnOnView = TextView(context)

    private var listener: Listener? = null
    private var page = Page(Tab.HISTORY, Content.Empty, manageable = false)

    init {
        orientation = VERTICAL
        addView(header(), LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(HEADER_HEIGHT)))
        addView(body(), LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        applyColors()
        render()
    }

    private fun header(): View {
        val header = LinearLayout(context)
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(4f), 0, dp(4f), 0)

        backView.setImageResource(R.drawable.ic_material_chevron_left)
        backView.scaleType = ImageView.ScaleType.CENTER
        backView.contentDescription = context.getString(R.string.clipboard_back)
        backView.setOnClickListener { listener?.onBack() }
        header.addView(slot(backView, cancelView, Gravity.START))

        val middle = FrameLayout(context)
        for (view in segmentViews.values) {
            segments.addView(view, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(TOUCH.toFloat())))
        }
        middle.addView(segments, centred())
        countView.gravity = Gravity.CENTER
        countView.setTextSize(TypedValue.COMPLEX_UNIT_SP, HEADER_SP)
        middle.addView(countView, centred())
        header.addView(middle, LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))

        header.addView(slot(manageView, deleteView, Gravity.END))
        return header
    }

    private fun slot(first: View, second: View, side: Int): View {
        val slot = FrameLayout(context)
        slot.minimumWidth = dp(SIDE)
        for (view in listOf(first, second)) {
            slot.addView(
                view,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(TOUCH.toFloat()), side)
            )
        }
        first.minimumWidth = dp(TOUCH.toFloat())
        second.minimumWidth = dp(TOUCH.toFloat())
        slot.layoutParams = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        return slot
    }

    private fun headerButton(label: Int, action: (View) -> Unit) = TextView(context).apply {
        setText(label)
        contentDescription = text
        gravity = Gravity.CENTER
        isSingleLine = true
        setTextSize(TypedValue.COMPLEX_UNIT_SP, HEADER_SP)
        setPadding(dp(8f), 0, dp(8f), 0)
        minWidth = dp(TOUCH.toFloat())
        setOnClickListener(action)
    }

    private fun body(): View {
        val body = FrameLayout(context)
        list.orientation = VERTICAL
        list.setPadding(dp(8f), dp(2f), dp(8f), dp(6f))
        scroll.addView(
            list,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        body.addView(scroll, fill())

        notice.orientation = VERTICAL
        notice.gravity = Gravity.CENTER
        notice.setPadding(dp(16f), 0, dp(16f), 0)
        noticeView.gravity = Gravity.CENTER
        noticeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        notice.addView(noticeView)
        turnOnView.gravity = Gravity.CENTER
        turnOnView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        turnOnView.setPadding(dp(24f), dp(10f), dp(24f), dp(10f))
        turnOnView.minHeight = dp(TOUCH.toFloat())
        turnOnView.setOnClickListener {
            if (page.content == Content.NoPhrases) listener?.onAddPhrase() else listener?.onTurnOn()
        }
        notice.addView(
            turnOnView,
            LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8f) }
        )
        body.addView(notice, fill())
        return body
    }

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun show(next: Page) {
        val moved = next.tab != page.tab
        page = next
        render()
        if (moved) scroll.scrollTo(0, 0)
    }

    fun refreshColors() {
        applyColors()
        render()
    }

    private fun applyColors() {
        val palette = ThemeManager.keyboardPalette(context)
        colorBg = palette.keyboardColor
        colorEntry = palette.keyBackground
        colorCard = palette.keyBackground
        colorPinned = palette.primaryContainer
        colorOnPinned = palette.onPrimaryContainer
        colorText = palette.keyText
        colorHint = palette.candidateComment
        colorAccent = palette.activeBackground
        colorOnAccent = palette.activeForeground
        colorKey = palette.altKeyBackground
        colorKeyText = palette.altKeyText
        regular = ThemeManager.keyboardTypeface(context, false)
        medium = ThemeManager.keyboardTypeface(context, true)

        paintPanel(colorBg)
        backView.imageTintList = ColorStateList.valueOf(colorText)
        for (view in listOf(cancelView, manageView, deleteView, countView)) {
            view.setTextColor(colorText)
            view.typeface = medium
        }
        segments.background = null
        noticeView.setTextColor(colorHint)
        noticeView.typeface = regular
        turnOnView.setTextColor(colorOnAccent)
        turnOnView.typeface = medium
        turnOnView.background = pill(colorAccent, TOUCH / 2f)
    }

    private fun render() {
        val content = page.content
        val cards = (content as? Content.Cards)?.cards.orEmpty()
        val selecting = (content as? Content.Cards)?.selecting == true
        val picked = cards.count { it.selected }
        renderHeader(selecting, picked)
        list.removeAllViews()
        for (card in cards) list.addView(row(card, selecting), cardPlace())
        scroll.visibility = if (content is Content.Cards) VISIBLE else GONE
        notice.visibility = if (content is Content.Cards) GONE else VISIBLE
        val offered = offered(content)
        turnOnView.visibility = if (offered == null) GONE else VISIBLE
        offered?.let { turnOnView.setText(it) }
        sentence(content)?.let { noticeView.setText(it) }
    }

    private fun renderHeader(selecting: Boolean, picked: Int) {
        backView.visibility = if (selecting) GONE else VISIBLE
        cancelView.visibility = if (selecting) VISIBLE else GONE
        segments.visibility = if (selecting) GONE else VISIBLE
        countView.visibility = if (selecting) VISIBLE else GONE
        countView.text = context.getString(R.string.clipboard_selected, picked)
        manageView.visibility = when {
            selecting -> GONE
            page.manageable -> VISIBLE
            else -> INVISIBLE
        }
        deleteView.visibility = if (selecting) VISIBLE else GONE
        deleteView.text = context.getString(R.string.clipboard_delete_selected, picked)
        deleteView.contentDescription = deleteView.text
        deleteView.isEnabled = picked > 0
        deleteView.alpha = if (picked > 0) 1f else FADED
        for ((tab, view) in segmentViews) {
            val chosen = tab == page.tab
            view.isSelected = chosen
            view.setTextColor(if (chosen) colorKeyText else colorHint)
            view.typeface = if (chosen) medium else regular
            val inset = dp((TOUCH - 34) / 2f)
            view.background = if (chosen) {
                android.graphics.drawable.InsetDrawable(pill(colorEntry, 17f), 0, inset, 0, inset)
            } else {
                null
            }
            view.setPadding(dp(SEGMENT_SIDE), 0, dp(SEGMENT_SIDE), 0)
        }
    }

    private fun offered(content: Content): Int? = when (content) {
        Content.Off -> R.string.clipboard_turn_on
        Content.NoPhrases -> R.string.clipboard_add_phrase
        else -> null
    }

    private fun sentence(content: Content): Int? = when (content) {
        is Content.Cards -> null
        Content.Empty -> R.string.clipboard_empty
        Content.NoPhrases -> R.string.clipboard_no_phrases
        Content.Off -> R.string.clipboard_off
        Content.Hidden -> R.string.clipboard_hidden
        Content.Locked -> R.string.clipboard_locked
    }

    private fun row(card: Card, selecting: Boolean): View {
        val row = LinearLayout(context)
        row.gravity = Gravity.CENTER_VERTICAL
        row.background = face(card.pinned, card.selected)

        val body = TextView(context)
        body.text = if (card.pinned) context.getString(R.string.clipboard_pinned, card.text) else card.text
        body.setTextColor(if (card.pinned) colorOnPinned else colorText)
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        body.typeface = regular
        body.maxLines = 2
        body.ellipsize = TextUtils.TruncateAt.END
        body.gravity = Gravity.CENTER_VERTICAL
        body.minHeight = dp(CARD_HEIGHT)
        body.setPadding(dp(13f), dp(10f), if (selecting) dp(13f) else 0, dp(10f))
        body.isSelected = card.selected
        body.setOnClickListener { listener?.onCardTap(card.text) }
        body.setOnLongClickListener {
            listener?.onCardMenu(it, card.text)
            true
        }
        row.addView(body, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (!selecting) {
            val more = ImageView(context)
            more.setImageResource(R.drawable.ic_more_vertical)
            more.imageTintList = ColorStateList.valueOf(colorHint)
            more.scaleType = ImageView.ScaleType.CENTER
            more.contentDescription = context.getString(R.string.clipboard_more)
            more.setOnClickListener { listener?.onCardMenu(it, card.text) }
            row.addView(more, LayoutParams(dp(TOUCH.toFloat()), dp(CARD_HEIGHT.toFloat())))
        }
        return row
    }

    private fun face(pinned: Boolean, selected: Boolean): Drawable =
        pill(if (pinned) colorPinned else colorCard, 16f).apply {
            if (selected) setStroke(dp(2f), colorAccent)
        }

    private fun cardPlace() = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        .apply { setMargins(dp(2f), dp(4f), dp(2f), dp(4f)) }

    private fun pill(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun fill() = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )

    private fun centred() = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        dp(TOUCH.toFloat()),
        Gravity.CENTER
    )

    private fun dp(value: Float): Int = Math.round(value * resources.displayMetrics.density)

    private fun dp(value: Int): Int = dp(value.toFloat())

    private companion object {
        const val HEADER_HEIGHT = 52f
        const val HEADER_SP = 14f
        const val TOUCH = 44
        const val SEGMENT_SIDE = 14f
        const val SIDE = 56f
        const val CARD_HEIGHT = 48
        const val FADED = 0.4f
    }
}
