/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import androidx.annotation.StringRes
import app.msime.android.R
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.data.BundledDictionaries
import app.msime.android.data.QuickPhraseLoader
import app.msime.android.data.diagnostics.DiagnosticEvent
import app.msime.android.data.diagnostics.diagnosticLog
import app.msime.android.settings.SettingsStore

enum class LoadProblem(@StringRes val notice: Int, val worthRetrying: Boolean) {
    NO_SPACE(R.string.load_no_space, true),
    DICTIONARY(R.string.load_dictionary_failed, true),
    USER_DATA(R.string.load_user_data_unreadable, false)
}

class LoadOutcome(val problem: LoadProblem?, val cause: Throwable? = null, val pinyinMissing: Boolean = false)

class EngineStartup(
    private val context: Context,
    private val settings: SettingsStore,
    private val japanese: JapaneseSupport,
    private val freeBytes: () -> Long = { context.filesDir.usableSpace }
) {
    private var cause: Throwable? = null

    fun load(target: MsimeEngine): LoadOutcome {
        cause = null
        var opened = dictionaries(target)
        if (opened != BOTH && !target.closed) {
            AssetInstaller.forgetInstall(context)
            opened = dictionaries(target)
        }
        remembered(target)
        return LoadOutcome(problem(target, opened == BOTH), cause, opened.first.not() && !target.closed)
    }

    private fun dictionaries(target: MsimeEngine): Pair<Boolean, Boolean> =
        attempt(target) { BundledDictionaries.open(target, context) } to
            attempt(target) { BundledDictionaries.loadZhuyin(target, context) }

    private fun remembered(target: MsimeEngine) {
        attempt(target) { target.importUserDictionary(AssetInstaller.userDictFile(context).absolutePath) }
        attempt(target) {
            japanese.load(target)
            true
        }
        attempt(target) {
            QuickPhraseLoader(
                { settings.getString(SettingsStore.K_QUICK_PHRASES, "") },
                target::importQuickPhrases,
                { settings.setString(SettingsStore.K_QUICK_PHRASES, null) }
            ).load()
            true
        }
    }

    private fun problem(target: MsimeEngine, opened: Boolean): LoadProblem? = when {
        target.closed -> null
        !opened -> if (freeBytes() < NEEDED_BYTES) LoadProblem.NO_SPACE else LoadProblem.DICTIONARY
        !target.userDataReadable() -> LoadProblem.USER_DATA
        else -> null
    }

    private fun attempt(target: MsimeEngine, step: () -> Boolean): Boolean {
        if (target.closed) return false
        return try {
            step()
        } catch (error: Throwable) {
            if (!target.closed) {
                cause = error
                diagnosticLog(context).failure(DiagnosticEvent.DICTIONARY_FAILED, error)
            }
            false
        }
    }

    private companion object {
        const val NEEDED_BYTES = 100L * 1024 * 1024
        val BOTH = true to true
    }
}
