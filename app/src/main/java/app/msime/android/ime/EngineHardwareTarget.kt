/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.engine.activeMode
import app.msime.android.engine.enter

interface HardwareHost {
    val ready: Boolean
    val direct: Boolean
    val mode: Int
    val scheme: Int
    val panelOpen: Boolean
    val app: String?
    val pageSize: Int
    val page: Int
    val numeric: Boolean
        get() = false
    val fullWidth: Boolean
        get() = false

    fun commit(text: String)
    fun commitPair(opening: String, closing: String)
    fun refresh()
    fun keyed()
    fun chose(index: Int)
    fun discardComposition()
    fun show(highlight: Int)
    fun closePanel()
    fun switchToEnglish()
    fun toggle(shortcut: Shortcut)
    fun punctuationLocked()
}

class EngineHardwareTarget(private val engine: MsimeEngine, private val host: HardwareHost) : HardwareTarget {
    private val composer = Composer(engine::composing, engine::preedit, engine::space, engine::commitRaw)

    override fun screen(): HardwareScreen {
        val composing = host.ready && engine.composing()
        return HardwareScreen(
            ready = host.ready,
            direct = host.direct,
            mode = host.mode,
            scheme = host.scheme,
            composing = composing,
            raw = if (composing) engine.raw() else "",
            candidates = if (composing) engine.candidates().map { it.text } else emptyList(),
            pageSize = host.pageSize,
            page = host.page,
            panelOpen = host.panelOpen,
            app = host.app,
            numeric = host.numeric,
            fullWidth = host.fullWidth,
            inQuickMode = composing && engine.activeMode() != null
        )
    }

    override fun feed(char: Char): Boolean {
        val result = engine.inputLetterAsTyped(char)
        if (result.accepted && char.isLetter()) host.keyed()
        if (result.accepted) deliver(result.commit)
        return result.accepted
    }

    override fun keyedLiteral(char: Char) = deliver(widened(char).toString())

    override fun finish(highlight: Int) {
        if (!engine.composing()) return
        if (engine.candidates().isNotEmpty()) select(highlight)
        if (engine.composing()) deliver(composer.drain())
    }

    private fun widened(char: Char): Char = if (char == ' ') IDEOGRAPHIC_SPACE else char + ASCII_TO_FULL_WIDTH

    override fun punctuate(char: Char, literal: Boolean) {
        val prefix = composer.drain()
        val mark = if (literal) char.toString() else engine.punctuation(char)
        val closing = if (literal) "" else engine.closingPair(char)
        if (closing.isEmpty()) {
            deliver(prefix + mark)
        } else {
            host.commitPair(prefix + mark, closing)
            host.refresh()
        }
    }

    override fun space() {
        val offered = engine.candidates().isNotEmpty()
        val text = engine.space()
        if (offered && text.isNotEmpty()) host.chose(0)
        deliver(text)
    }

    override fun select(index: Int) {
        host.chose(index)
        deliver(engine.select(index))
    }

    override fun selectEdge(index: Int, last: Boolean) {
        host.chose(index)
        deliver(engine.selectHan(index, last))
    }

    override fun commitRaw() = deliver(if (engine.activeMode() != null) engine.enter() else engine.commitRaw())

    override fun commitQuanpin() {
        val pinyin = engine.reading().syllables.joinToString("") { it.text }
        if (pinyin.isEmpty()) {
            commitRaw()
            return
        }
        engine.clear()
        deliver(pinyin)
    }

    override fun backspace() {
        engine.backspace()
        if (!engine.composing()) host.discardComposition()
        host.refresh()
    }

    override fun cancel() {
        engine.clear()
        host.discardComposition()
        host.refresh()
    }

    override fun commitJapanese(form: JapaneseForm) = Unit

    override fun deleteForward() = Unit

    override fun moveCaret(delta: Int) = Unit

    override fun closePanel() = host.closePanel()

    override fun switchToEnglish() = host.switchToEnglish()

    override fun toggle(shortcut: Shortcut) = host.toggle(shortcut)

    override fun punctuationLocked() = host.punctuationLocked()

    override fun show(highlight: Int) = host.show(highlight)

    private fun deliver(text: String) {
        if (text.isNotEmpty()) host.commit(text)
        host.refresh()
    }

    private companion object {
        const val IDEOGRAPHIC_SPACE = '\u3000'
        const val ASCII_TO_FULL_WIDTH = 0xFEE0
    }
}
