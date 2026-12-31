/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.os.Handler
import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialStatus
import app.msime.android.credentials.CredentialVault
import app.msime.android.net.DiagnosticNetLog
import app.msime.android.net.NetClient
import app.msime.android.privacy.PrivacyGate
import app.msime.android.services.NetworkNotices
import app.msime.android.services.ai.AiProviders
import app.msime.android.services.translation.AiTranslationTarget
import app.msime.android.services.translation.Scheduled
import app.msime.android.services.translation.Scheduler
import app.msime.android.services.translation.TranslationServices
import app.msime.android.services.translation.translationPreferences
import app.msime.android.settings.SettingsStore
import java.util.UUID

fun translationClient(context: Context, settings: SettingsStore, privacy: PrivacyGate) = NetClient(
    settings,
    NetworkNotices.gate(context, settings) { privacy.sensitive },
    context.mainExecutor,
    DiagnosticNetLog.of(context),
    credentials = CredentialVault.open(context)
)

fun translationServices(context: Context, settings: SettingsStore): TranslationServices {
    val credentials = CredentialEditor.open(context)
    return TranslationServices(
        preferences = { settings.translationPreferences() },
        account = { (credentials.status(it) as? CredentialStatus.Filled)?.lastFour },
        ai = {
            AiProviders(settings, credentials).translationTarget()?.let {
                AiTranslationTarget(it.provider, it.address, it.headers, it.body, it.secrets)
            }
        },
        epochMillis = System::currentTimeMillis,
        nonce = { UUID.randomUUID().toString() }
    )
}

fun Handler.asScheduler() = Scheduler { delayMillis, task ->
    val run = Runnable { task() }
    postDelayed(run, delayMillis)
    Scheduled { removeCallbacks(run) }
}
