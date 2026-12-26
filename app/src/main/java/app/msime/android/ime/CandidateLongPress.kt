/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.speech.tts.TextToSpeech
import android.view.View
import android.widget.Toast
import app.msime.android.R
import app.msime.android.candidates.CandidateMenuItem
import app.msime.android.candidates.candidateMenu
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.candidateActions
import app.msime.android.engine.fixCandidate
import app.msime.android.engine.fixedPosition
import app.msime.android.keyboard.KeyPopup
import app.msime.android.privacy.PrivacyGate
import app.msime.android.settings.SettingsStore
import java.util.Locale

class CandidateLongPress(
    private val context: Context,
    private val popup: () -> KeyPopup?,
    private val privacy: PrivacyGate,
    private val translation: TranslationFeature,
    settings: SettingsStore,
    editing: Editing
) : KeyboardFeature {
    class Editing(
        val chinese: () -> Boolean,
        val engine: () -> MsimeEngine,
        val selectHan: (Int, Boolean) -> Unit,
        val copy: (label: String, text: String) -> Unit,
        val refresh: () -> Unit
    )

    private var speaker: TextToSpeech? = null
    private var canSpeak = false
    private var anchor: View? = null

    private val words = CandidateMenu(
        CandidateMenu.Actions(
            chinese = editing.chinese,
            capabilities = { editing.engine().candidateActions(it) },
            fixedPosition = { editing.engine().fixedPosition(it) },
            fix = { permit, text, position ->
                if (!editing.engine().fixCandidate(permit, text, position)) {
                    toast(context.getString(R.string.candidate_not_fixed))
                }
                editing.refresh()
            },
            pin = { permit, it ->
                val pinned = editing.engine().pinCandidate(permit, it)
                toast(
                    if (pinned) {
                        context.getString(R.string.candidate_pinned, it)
                    } else {
                        context.getString(R.string.candidate_cannot_pin)
                    }
                )
                editing.refresh()
            },
            delete = { permit, it ->
                val deleted = editing.engine().deleteCandidate(permit, it)
                toast(
                    if (deleted) {
                        context.getString(R.string.candidate_deleted, it)
                    } else {
                        context.getString(R.string.candidate_delete_failed)
                    }
                )
                editing.refresh()
            },
            copy = {
                editing.copy("candidate", it)
                toast(context.getString(R.string.candidate_copied))
            },
            selectHan = editing.selectHan
        ),
        settings,
        context::getString
    )

    override fun attached(root: View) {
        if (speaker != null) return
        speaker = TextToSpeech(context) { status -> canSpeak = status == TextToSpeech.SUCCESS }
    }

    override fun destroyed() {
        speaker?.shutdown()
        speaker = null
    }

    fun show(index: Int, text: String, over: View, screenX: Int, screenY: Int) {
        anchor = over
        present(index, text, screenX, screenY)
    }

    private fun present(index: Int, text: String, screenX: Int, screenY: Int) {
        val menu = popup() ?: return
        menu.showMenuAt(screenX, screenY, items(index, text))
        val shown = menu.menuShown
        val awaited = translation.candidate(index)?.takeIf { it.text == text && translation.lookingUp(it) }
        translation.onAnswer = awaited?.let {
            {
                val stillOpen = menu.isMenuShowing && menu.menuShown == shown
                if (stillOpen && translation.candidate(index) == it && !translation.lookingUp(it)) {
                    present(index, text, screenX, screenY)
                }
            }
        }
    }

    fun items(index: Int, text: String): List<KeyPopup.MenuItem> {
        if (translation.choosingSense) return listOf(words.copy(text))
        val held = translation.candidate(index)?.text
        return offered(index, text).map { it.onlyWhile { translation.candidate(index)?.text == held } }
    }

    private fun KeyPopup.MenuItem.onlyWhile(current: () -> Boolean): KeyPopup.MenuItem =
        KeyPopup.MenuItem(label, choices.map { it.onlyWhile(current) }) { if (current()) action() }

    private fun offered(index: Int, text: String): List<KeyPopup.MenuItem> {
        val candidate = translation.candidate(index)?.takeIf { it.text == text }
        val extras = candidate?.let {
            candidateMenu(
                it.source,
                translation.hasDictionaryEntry(it),
                translation.enabled,
                speaks(text),
                privacy.sensitive
            )
        }.orEmpty()
        return words.items(index, text, candidate?.let { privacy.permit() }) +
            extras.mapNotNull { extra(it, index, text, candidate) }
    }

    private fun extra(
        kind: CandidateMenuItem,
        index: Int,
        text: String,
        candidate: MsimeEngine.Candidate?
    ): KeyPopup.MenuItem? = when (kind) {
        CandidateMenuItem.LOOK_UP -> entry(R.string.candidate_look_up) {
            val meaning = candidate?.let(translation::dictionaryEntry)
            val over = anchor
            if (meaning != null && over != null) popup()?.showMenu(over, listOf(KeyPopup.MenuItem(meaning) {}))
        }

        CandidateMenuItem.TRANSLATE -> entry(R.string.candidate_translate) { translation.translate(index) }

        CandidateMenuItem.SPEAK -> entry(R.string.candidate_speak) {
            speaker?.language = speechLocale(text)
            speaker?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "candidate")
        }
    }

    private fun speaks(text: String): Boolean {
        val voice = speaker?.takeIf { canSpeak } ?: return false
        return voice.isLanguageAvailable(speechLocale(text)) >= TextToSpeech.LANG_AVAILABLE
    }

    private fun entry(label: Int, action: () -> Unit) = KeyPopup.MenuItem(context.getString(label), action)

    private fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}

internal fun speechLocale(text: String): Locale {
    val scripts = text.codePoints().toArray().map { Character.UnicodeScript.of(it) }
    return when {
        scripts.any { it in KANA } -> Locale.JAPANESE
        Character.UnicodeScript.HAN in scripts -> Locale.CHINESE
        else -> Locale.ENGLISH
    }
}

private val KANA = setOf(Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA)
