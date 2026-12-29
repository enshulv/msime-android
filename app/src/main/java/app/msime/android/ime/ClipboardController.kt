/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.view.View
import app.msime.android.R
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.clipboard.ClipboardPanel
import app.msime.android.data.COMMON_PHRASE_CODE
import app.msime.android.data.Kept
import app.msime.android.data.PhraseBook
import app.msime.android.keyboard.KeyPopup
import app.msime.android.panels.KeyboardPanel
import app.msime.android.privacy.DeviceLock
import app.msime.android.privacy.RecordPermit

class ClipboardController(
    private val environment: Environment,
    private val history: ClipboardHistory,
    private val phrases: () -> PhraseBook,
    private val lock: DeviceLock,
    private val permit: () -> RecordPermit?
) : KeyboardPanel,
    ClipboardPanel.Listener {
    interface Environment {
        val context: Context

        fun popup(): KeyPopup?

        fun notify(text: String)

        fun clipboardLimit(): Int

        fun clipboardEnabled(): Boolean

        fun turnOnClipboard()

        fun addPhrase()
    }

    private var tab = ClipboardPanel.Tab.HISTORY
    private var picked: MutableSet<String>? = null
    private var actions: KeyboardPanel.Actions? = null
    private var listedWhileLocked = false
    private var stopWatching: (() -> Unit)? = lock.whenLocking { if (actions != null) render() }

    private var created: ClipboardPanel? = null

    private val panel: ClipboardPanel
        get() = created?.takeIf { it.context === environment.context }
            ?: ClipboardPanel(environment.context).also {
                it.setListener(this)
                created = it
            }

    override val title: String get() = environment.context.getString(R.string.clipboard_title)

    override val description: String get() = environment.context.getString(R.string.chrome_clipboard_hint)

    override val view: View get() = panel

    override val listedInMenu = false

    override val coversTopRow = true

    override fun opened(actions: KeyboardPanel.Actions) {
        this.actions = actions
        tab = ClipboardPanel.Tab.HISTORY
        picked = null
        history.setLimit(environment.clipboardLimit())
        render()
    }

    override fun closed() {
        actions = null
        picked = null
    }

    fun changed() {
        if (actions != null && tab == ClipboardPanel.Tab.HISTORY) render()
    }

    fun inputStarted() {
        if (actions != null) render()
    }

    fun followLock() {
        if (actions != null && lock.locked != listedWhileLocked) render()
    }

    fun release() {
        stopWatching?.invoke()
        stopWatching = null
    }

    private fun refusedWhileLocked(): Boolean {
        if (!lock.locked) return false
        picked = null
        render()
        return true
    }

    fun showPhrases() {
        tab = ClipboardPanel.Tab.PHRASES
        render()
    }

    fun refreshColors() {
        created?.refreshColors()
    }

    private fun render() {
        listedWhileLocked = lock.locked
        panel.show(
            when {
                listedWhileLocked -> ClipboardPanel.Page(tab, ClipboardPanel.Content.Locked, manageable = false)
                tab == ClipboardPanel.Tab.PHRASES -> phrasePage()
                else -> historyPage()
            }
        )
    }

    private fun phrasePage(): ClipboardPanel.Page {
        val cards = phrases().list(COMMON_PHRASE_CODE).map { ClipboardPanel.Card(it, pinned = false, selected = false) }
        val content = if (cards.isEmpty()) ClipboardPanel.Content.NoPhrases else ClipboardPanel.Content.Cards(cards)
        return ClipboardPanel.Page(tab, content, manageable = false)
    }

    private fun historyPage(): ClipboardPanel.Page {
        if (permit() == null) return ClipboardPanel.Page(tab, ClipboardPanel.Content.Hidden, manageable = false)
        val entries = history.entryList()
        if (!environment.clipboardEnabled()) {
            return ClipboardPanel.Page(tab, ClipboardPanel.Content.Off, manageable = entries.any { !it.pinned })
        }
        if (entries.isEmpty()) {
            picked = null
            return ClipboardPanel.Page(tab, ClipboardPanel.Content.Empty, manageable = false)
        }
        val chosen = picked
        chosen?.retainAll(entries.mapTo(HashSet()) { it.text })
        val cards = entries.map { ClipboardPanel.Card(it.text, it.pinned, chosen?.contains(it.text) == true) }
        return ClipboardPanel.Page(tab, ClipboardPanel.Content.Cards(cards, chosen != null), manageable = true)
    }

    override fun onBack() {
        actions?.close()
    }

    override fun onTab(tab: ClipboardPanel.Tab) {
        this.tab = tab
        picked = null
        render()
    }

    override fun onManage(anchor: View) {
        if (refusedWhileLocked()) return
        val items = ArrayList<KeyPopup.MenuItem>()
        if (environment.clipboardEnabled()) {
            items.add(
                item(R.string.clipboard_select) {
                    picked = LinkedHashSet()
                    render()
                }
            )
        }
        val unpinned = history.entryList().count { !it.pinned }
        if (unpinned > 0) items.add(item(R.string.clipboard_clear) { confirmClearing(anchor, unpinned) })
        environment.popup()?.showMenu(anchor, items)
    }

    private fun confirmClearing(anchor: View, unpinned: Int) {
        val clear = environment.context.getString(R.string.clipboard_clear_unpinned, unpinned)
        environment.popup()?.showMenu(
            anchor,
            listOf(
                KeyPopup.MenuItem(clear) {
                    history.clear(keepPinned = true)
                    changed()
                },
                item(R.string.clipboard_cancel) {}
            )
        )
    }

    override fun onCardTap(text: String) {
        if (refusedWhileLocked()) return
        val chosen = picked
        if (chosen != null) {
            if (!chosen.remove(text)) chosen.add(text)
            render()
            return
        }
        val current = actions ?: return
        current.paste(text)
        current.close()
    }

    override fun onCardMenu(anchor: View, text: String) {
        if (refusedWhileLocked() || picked != null) return
        val items = if (tab == ClipboardPanel.Tab.PHRASES) phraseMenu(text) else historyMenu(text)
        environment.popup()?.showMenu(anchor, items)
    }

    private fun phraseMenu(text: String) = listOf(
        item(R.string.panel_delete) {
            phrases().remove(COMMON_PHRASE_CODE, text)
            render()
        }
    )

    private fun historyMenu(text: String): List<KeyPopup.MenuItem> {
        val pinned = history.isPinned(text)
        return listOf(
            item(if (pinned) R.string.panel_unpin else R.string.panel_pin) {
                history.setPinned(text, !pinned)
                changed()
            },
            item(R.string.panel_delete) {
                history.remove(text)
                changed()
            },
            item(R.string.clipboard_keep_phrase) { keepAsPhrase(text) }
        )
    }

    private fun keepAsPhrase(text: String) {
        val allowed = permit() ?: return
        val told = when (phrases().keep(allowed, text)) {
            Kept.ADDED -> R.string.clipboard_phrase_kept
            Kept.ALREADY -> R.string.clipboard_phrase_held
            Kept.REFUSED -> R.string.clipboard_phrase_refused
        }
        environment.notify(environment.context.getString(told))
    }

    override fun onTurnOn() {
        if (refusedWhileLocked() || permit() == null) return
        environment.turnOnClipboard()
        render()
    }

    override fun onAddPhrase() {
        if (refusedWhileLocked()) return
        environment.addPhrase()
    }

    override fun onCancelSelecting() {
        picked = null
        render()
    }

    override fun onDeleteSelected() {
        picked?.forEach { history.remove(it) }
        picked = null
        render()
    }

    private fun item(label: Int, action: () -> Unit) = KeyPopup.MenuItem(environment.context.getString(label), action)
}
