/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.zhuyinActive
import app.msime.android.keyboard.CandidatePages
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

class HardwareInput(
    private val engine: () -> MsimeEngine?,
    private val editor: EditorGateway,
    private val languages: LanguageState,
    private val settings: SettingsStore,
    private val records: ServiceRecords,
    private val surface: Surface
) : HardwareHost {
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
        fun leaveComposition()
        fun languageChanged()
        fun notify(text: String)
    }

    private var controller: HardwareController? = null
    private var owner: MsimeEngine? = null
    var switchedScheme = false
        private set
    override var app: String? = null
        private set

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
        if (panelOpen) {
            surface.closePanel()
            return true
        }
        val composing = engine()?.takeIf { it.composing() } ?: return false
        composing.clear()
        surface.refresh()
        return true
    }

    fun softKey() {
        surface.strip()?.numberByPage = false
        val engine = engine() ?: return
        if (!switchedScheme) return
        if (engine.composing()) editor.commit(engine.raw())
        engine.clear()
        engine.setScheme(MsimeEngine.SCHEME_NINE_KEY)
        switchedScheme = false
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
        engine.setScheme(scheme)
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
            repeat = event.repeatCount
        )
    }

    private fun openGrid(): ExpandedCandidateView? = surface.grid()?.takeIf { it.visibility == View.VISIBLE }

    override val ready: Boolean
        get() = surface.engineReady && editor.connected && surface.editorAttached
    override val numeric: Boolean
        get() = EditorTraits.isNumeric(editor.inputType)
    override val fullWidth: Boolean
        get() = settings.getBool(SettingKeys.AndroidFullWidth.STORAGE, SettingKeys.AndroidFullWidth.DEFAULT)
    override val direct: Boolean
        get() = languages.direct
    override val mode: Int
        get() = languages.mode
    override val scheme: Int
        get() = EngineConfigurator.fullKeyboardScheme(settings)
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

    override fun commit(text: String) {
        editor.commit(text)
    }

    override fun commitPair(opening: String, closing: String) {
        commit(opening + closing)
        editor.moveLeft()
    }

    override fun refresh() = surface.refresh()

    override fun keyed() = records.letterKey()

    override fun chose(index: Int) {
        if (languages.mode == MsimeEngine.MODE_CHINESE) records.selected(index)
    }

    override fun discardComposition() = editor.discardComposing()

    override fun closePanel() = surface.closePanel()

    override fun switchToEnglish() {
        surface.leaveComposition()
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
                surface.leaveComposition()
                languages.toggleJapanese()
                surface.languageChanged()
                surface.notify(modeName(languages.mode))
            }

            Shortcut.ENGLISH_CANDIDATES -> {
                if (!languages.offersEnglishCandidates) return false
                surface.leaveComposition()
                val mode = languages.toggleEnglishCandidates() ?: return false
                surface.languageChanged()
                surface.notify(modeName(mode))
            }
        }
        return true
    }

    override fun punctuationLocked() = surface.notify("标点已锁定")

    private companion object {
        const val DEFAULT_PAGE = 6
    }
}
