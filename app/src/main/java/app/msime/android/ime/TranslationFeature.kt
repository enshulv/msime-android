/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialStatus
import app.msime.android.credentials.CredentialVault
import app.msime.android.data.CustomTranslations
import app.msime.android.data.SourceUse
import app.msime.android.data.isSpelledReading
import app.msime.android.data.usedAs
import app.msime.android.engine.loadsCodeTable
import app.msime.android.engine.simplifiedText
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.net.DiagnosticNetLog
import app.msime.android.net.NetClient
import app.msime.android.net.NetFeature
import app.msime.android.privacy.PrivacyGate
import app.msime.android.resources.optionalResources
import app.msime.android.services.NetworkNotices
import app.msime.android.services.ai.AiProviders
import app.msime.android.services.translation.AiTranslationTarget
import app.msime.android.services.translation.CandidateTranslator
import app.msime.android.services.translation.OnlineTranslator
import app.msime.android.services.translation.Scheduled
import app.msime.android.services.translation.Scheduler
import app.msime.android.services.translation.TranslationCache
import app.msime.android.services.translation.TranslationServices
import app.msime.android.services.translation.VisibleCandidate
import app.msime.android.services.translation.translationPreferences
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

class TranslationFeature(
    private val context: Context,
    private val settings: SettingsStore,
    privacy: PrivacyGate,
    private val input: InputController,
    mode: () -> Int,
    private val refresh: () -> Unit,
    private val engine: () -> MsimeEngine
) : KeyboardFeature {
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val credentials = CredentialEditor.open(context)
    private val client = NetClient(
        settings,
        NetworkNotices.gate(context, settings) { privacy.sensitive },
        context.mainExecutor,
        DiagnosticNetLog.of(context),
        credentials = CredentialVault.open(context)
    )
    private val services = TranslationServices(
        preferences = { settings.translationPreferences() },
        account = { (credentials.status(it) as? CredentialStatus.Filled)?.lastFour },
        ai = ::aiTarget,
        epochMillis = System::currentTimeMillis,
        nonce = { UUID.randomUUID().toString() }
    )
    private val online = OnlineTranslator(
        services = services,
        send = client::send,
        cache = TranslationCache(File(context.noBackupFilesDir, TranslationCache.FILE_NAME), io = io),
        scheduler = scheduler(),
        clock = SystemClock::elapsedRealtime,
        onUpdated = ::redraw
    )
    private val glosses = ShippedGlosses(context, optionalResources(context), ::glossArrived)
    private val translator = CandidateTranslator(
        preferences = { settings.translationPreferences() },
        custom = CustomTranslations(File(context.filesDir, CustomTranslations.FILE_NAME)),
        chineseGloss = glosses.chinese,
        englishGloss = glosses.english,
        phonetics = glosses.phonetics,
        online = online,
        simplified = ::simplified,
        japanese = { mode() == MsimeEngine.MODE_JAPANESE }
    )
    private val commit = TranslationCommit({ enabled }) { translator.senses(it) }

    private var bar: CandidateView? = null
    private var expanded: ExpandedCandidateView? = null
    private var candidates: List<MsimeEngine.Candidate> = emptyList()

    var onAnswer: (() -> Unit)? = null

    val enabled: Boolean
        get() = settings.translationPreferences().let { it.chineseOn || it.englishOn }

    val choosingSense: Boolean
        get() = commit.choosing != null

    fun hasDictionaryEntry(candidate: MsimeEngine.Candidate) = translator.hasDictionaryEntry(candidate.visible())

    fun dictionaryEntry(candidate: MsimeEngine.Candidate) = translator.dictionaryEntry(candidate.visible())

    fun lookingUp(candidate: MsimeEngine.Candidate) = translator.lookingUp(candidate.visible())

    fun candidate(index: Int): MsimeEngine.Candidate? = candidates.getOrNull(index)

    fun translate(index: Int): Boolean {
        when (val action = commit.translate(candidates.map { it.visible() }, index)) {
            is TranslationAction.Commit -> input.replaceComposition(action.text)
            is TranslationAction.Choose -> refresh()
            TranslationAction.Ignore -> Unit
            TranslationAction.PassThrough -> return false
        }
        return true
    }

    override fun attached(root: View) {
        val strip: CandidateView = root.findViewById(R.id.candidate_view)
        val grid: ExpandedCandidateView = root.findViewById(R.id.expanded_container)
        strip.comment = ::comment
        strip.onPageChanged = ::viewUpdated
        grid.comment = ::comment
        grid.onPageChanged = ::viewUpdated
        bar = strip
        expanded = grid
    }

    override fun inputStarted(info: EditorInfo?, restarting: Boolean) {
        leave()
        services.refresh()
    }

    override fun inputViewFinished() = leave()

    override fun viewUpdated() {
        val strip = bar?.takeIf { it.visibility == View.VISIBLE }
        val grid = expanded?.takeIf { it.visibility == View.VISIBLE }
        val onScreen = strip?.visibleCandidates() ?: grid?.visibleCandidates() ?: emptyList()
        if (onScreen.isEmpty()) candidates = emptyList()
        translator.show(onScreen.filter { !it.source.usedAs(SourceUse.MADE_BY_APP) }.map { it.visible() })
    }

    override fun listed(candidates: List<MsimeEngine.Candidate>): List<MsimeEngine.Candidate> {
        this.candidates = candidates
        val senses = commit.choosing ?: return candidates
        val back = context.getString(R.string.candidate_senses_back)
        return (listOf(back) + senses).map { MsimeEngine.Candidate(it, "", SENSE_SOURCE, 0) }
    }

    override fun picked(index: Int): Boolean {
        if (commit.choosing == null) return false
        if (index == 0) {
            commit.dismiss()
            refresh()
        } else {
            commit.pick(index - 1)?.let(input::replaceComposition)
        }
        return true
    }

    override fun softKey() {
        if (commit.choosing == null) return
        commit.dismiss()
        refresh()
    }

    override fun key(event: KeyEvent): Boolean {
        if (KeyEvent.isModifierKey(event.keyCode)) return false
        if (commit.choosing != null) {
            softKey()
            if (event.keyCode == KeyEvent.KEYCODE_BACK) return true
        }
        if (!event.isCtrlPressed || event.isShiftPressed || event.isAltPressed || event.isMetaPressed) return false
        return when (val code = event.keyCode) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> translate(0)
            in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> translate(code - KeyEvent.KEYCODE_1)
            else -> false
        }
    }

    override fun destroyed() {
        client.cancelAll()
        glosses.close()
        io.shutdown()
    }

    private fun glossArrived() {
        viewUpdated()
        redraw()
        onAnswer?.invoke()
    }

    private fun leave() {
        commit.dismiss()
        candidates = emptyList()
        onAnswer = null
        glosses.forget()
        client.cancelInput()
        translator.show(emptyList())
    }

    private fun comment(candidate: MsimeEngine.Candidate): String {
        if (candidate.source.usedAs(SourceUse.MADE_BY_APP)) return candidate.annotation
        val note = noteOf(candidate)
        val translation = translator.annotations(listOf(candidate.visible())).single()
        return translation?.comment(note) ?: note
    }

    private fun noteOf(candidate: MsimeEngine.Candidate): String {
        val note = candidate.annotation
        val repeatsTyping = isSpelledReading(note, candidate.source) && !settings.showCandidateComment() && !codeHint()
        return if (repeatsTyping) "" else note
    }

    private fun codeHint(): Boolean = engine().scheme.loadsCodeTable && settings.read(SettingKeys.InputWubiCodeHint)

    private fun simplified(text: String): String {
        val traditional =
            settings.read(SettingKeys.InputCharacterSet)
        return if (traditional) engine().simplifiedText(text) else text
    }

    private fun aiTarget(): AiTranslationTarget? = AiProviders(settings, credentials).translationTarget()?.let {
        AiTranslationTarget(it.provider, it.address, it.headers, it.body, it.secrets)
    }

    private fun redraw() {
        bar?.invalidate()
        expanded?.invalidate()
    }

    private fun scheduler() = Scheduler { delayMillis, task ->
        val run = Runnable { task() }
        handler.postDelayed(run, delayMillis)
        Scheduled { handler.removeCallbacks(run) }
    }

    private fun MsimeEngine.Candidate.visible() = VisibleCandidate(text, source)

    private companion object {
        const val SENSE_SOURCE = "sense"
        const val NO_PROVIDER = "none"
    }
}
