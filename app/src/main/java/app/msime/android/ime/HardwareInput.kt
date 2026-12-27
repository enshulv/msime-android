/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.Departure
import app.msime.android.engine.EngineScheme
import app.msime.android.engine.activeMode
import app.msime.android.engine.closeListing
import app.msime.android.engine.leave
import app.msime.android.engine.spellsZhuyin
import app.msime.android.engine.zhuyinActive
import app.msime.android.keyboard.CandidatePages
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read

class HardwareInput(
    private val engine: () -> MsimeEngine?,
    private val editor: EditorGateway,
    private val languages: LanguageState,
    private val settings: SettingsStore,
    private val writer: Writer,
    private val surface: Surface
) : HardwareHost {
    interface Writer {
        fun composed(text: String)

        fun hardwarePunctuation(ascii: Char, literal: Boolean, highlight: Int)

        fun literal(text: String)

        fun finish(highlight: Int)

        fun keyed()

        fun chose(index: Int)
    }

    interface Surface {
        val engineReady: Boolean
        val panelOpen: Boolean
        val editorAttached: Boolean

        fun ensureShown(): Boolean
        fun strip(): CandidateView?
        fun grid(): ExpandedCandidateView?
        fun refresh()
        fun closePanel()
        fun toolbarAction(action: String)
        fun languageChanged()
        fun notify(message: Int)
    }

    private var controller: HardwareController? = null
    private var owner: MsimeEngine? = null
    private var switchedScheme = false
    override var app: String? = null
        private set

    val browsing: Boolean
        get() = controller?.browsing == true

    fun start(app: String?) {
        this.app = app
        switchedScheme = false
        controller?.reset()
    }

    fun keyDown(event: KeyEvent): Boolean {
        val engine = engine() ?: return false
        val stroke = stroke(event)
        val controller = controllerFor(engine)
        if (startsComposition(engine, stroke) && !surface.ensureShown()) {
            controller.interrupt()
            return false
        }
        useFullKeyboard(engine, stroke)
        if (stroke.typed() != null) surface.strip()?.numberByPage = true
        val handled = controller.onKeyDown(stroke, event.eventTime)
        if (handled && surface.panelOpen && engine.composing()) surface.closePanel()
        return handled
    }

    fun keyUp(event: KeyEvent): Boolean {
        val engine = engine() ?: return false
        return controllerFor(engine).onKeyUp(event.keyCode, event.eventTime)
    }

    fun claimedElsewhere(): Boolean {
        controller?.interrupt()
        return true
    }

    fun dismissLayer(): Boolean {
        if (engine()?.closeListing() == true) {
            if (panelOpen) surface.closePanel()
            surface.refresh()
            return true
        }
        if (panelOpen) {
            surface.closePanel()
            return true
        }
        val composing = engine()?.takeIf { it.composing() } ?: return false
        if (composing.activeMode() == null) return false
        composing.leave(Departure.CANCELLED)
        surface.refresh()
        return true
    }

    fun softKey() {
        surface.strip()?.numberByPage = false
        val engine = engine() ?: return
        if (!switchedScheme) return
        val typed = engine.leave(Departure.SOFT_KEYBOARD_TOOK_OVER).text
        if (typed.isNotEmpty()) editor.commit(typed)
        engine.writeScheme(EngineScheme.NINE_KEY)
        switchedScheme = false
        surface.refresh()
    }

    private fun controllerFor(engine: MsimeEngine): HardwareController {
        controller?.takeIf { owner === engine }?.let { return it }
        owner = engine
        return HardwareController(EngineHardwareTarget(engine, this)) { HardwareBindings.read(settings) }
            .also { controller = it }
    }

    private fun startsComposition(engine: MsimeEngine, stroke: Stroke): Boolean {
        if (!ready || direct || numeric || stroke.ctrl || stroke.alt || stroke.meta || engine.composing()) return false
        val zhuyin = engine.zhuyinActive()
        return stroke.char?.let { it <= '~' && (it.isLetter() || (zhuyin && it > ' ')) } == true
    }

    private fun useFullKeyboard(engine: MsimeEngine, stroke: Stroke) {
        if (settings.keyboardType() == SettingsStore.KEYBOARD_26) return
        if (!ready || numeric || stroke.ctrl || stroke.alt || stroke.meta) return
        val letter = stroke.char?.takeIf { it <= '~' && it.isLetter() }
        if (letter == null || engine.composing()) return
        engine.writeScheme(scheme)
        switchedScheme = true
    }

    private fun stroke(event: KeyEvent): Stroke {
        val unmodified = (KeyEvent.META_CTRL_MASK or KeyEvent.META_ALT_MASK or KeyEvent.META_META_MASK).inv()
        val code = event.getUnicodeChar(event.metaState and unmodified)
        val printable = code > 0 && code and KeyCharacterMap.COMBINING_ACCENT == 0 && code <= Char.MAX_VALUE.code
        return Stroke(
            keyCode = event.keyCode,
            char = if (printable) code.toChar() else null,
            shift = event.isShiftPressed,
            ctrl = event.isCtrlPressed,
            alt = event.isAltPressed,
            meta = event.isMetaPressed,
            capsLock = event.isCapsLockOn,
            repeat = event.repeatCount,
            scanCode = event.scanCode
        )
    }

    private fun openGrid(): ExpandedCandidateView? = surface.grid()?.takeIf { it.visibility == View.VISIBLE }

    override val ready: Boolean
        get() = surface.engineReady && editor.connected && surface.editorAttached
    override val numeric: Boolean
        get() = EditorTraits.isNumeric(editor.inputType)
    override val addressBreaks: String
        get() = EditorTraits.addressBreaks(editor.inputType)
    override val fullWidth: Boolean
        get() = settings.read(SettingKeys.AndroidFullWidth)
    override val direct: Boolean
        get() = languages.direct
    override val mode: Int
        get() = languages.mode
    override val scheme: EngineScheme
        get() {
            val full = EngineConfigurator.fullKeyboardScheme(settings)
            val gridZhuyin = full.spellsZhuyin && settings.keyboardType() != SettingsStore.KEYBOARD_26
            return if (gridZhuyin) EngineScheme.QUANPIN else full
        }
    override val jis: Boolean
        get() = jisKana(settings)
    override val panelOpen: Boolean
        get() = surface.panelOpen || openGrid() != null
    override val listOpen: Boolean
        get() = openGrid() != null
    override val pageSize: Int
        get() = openGrid()?.pageLength ?: surface.strip()?.pageLength ?: DEFAULT_PAGE
    override val page: Int
        get() = openGrid()?.currentPage ?: surface.strip()?.page ?: 0
    override val split: CandidatePages?
        get() {
            val zhuyin = engine()?.zhuyinActive() == true
            return openGrid()?.pagesNumberedFrom(if (zhuyin) 1 else 0) ?: surface.strip()?.pages
        }

    override fun show(highlight: Int) {
        surface.strip()?.highlight(highlight)
        openGrid()?.highlight(highlight)
    }

    override fun commit(text: String) = writer.composed(text)
    override fun literal(text: String) = writer.literal(text)
    override fun finish(highlight: Int) = writer.finish(highlight)
    override fun keyed() = writer.keyed()
    override fun chose(index: Int) = writer.chose(index)

    override fun punctuate(char: Char, literal: Boolean, highlight: Int) =
        writer.hardwarePunctuation(char, literal, highlight)

    override fun refresh() = surface.refresh()

    override fun closePanel() = surface.closePanel()

    override fun switchToEnglish() {
        languages.toEnglish()
        surface.languageChanged()
        surface.notify(modeName(languages.mode))
    }

    override fun toggle(shortcut: Shortcut): Boolean {
        when (shortcut) {
            Shortcut.LANGUAGE -> surface.toolbarAction("lang")

            Shortcut.FULL_WIDTH -> surface.toolbarAction("width")

            Shortcut.PUNCTUATION -> surface.toolbarAction("punct")

            Shortcut.CHARACTER_SET -> surface.toolbarAction("trad")

            Shortcut.JAPANESE -> {
                languages.toggleJapanese()
                surface.languageChanged()
                surface.notify(modeName(languages.mode))
            }

            Shortcut.ENGLISH_CANDIDATES -> {
                val mode = languages.toggleEnglishCandidates() ?: return false
                surface.languageChanged()
                surface.notify(modeName(mode))
            }
        }
        return true
    }

    override fun punctuationLocked() = surface.notify(R.string.punctuation_locked)

    private companion object {
        const val DEFAULT_PAGE = 6
    }
}
