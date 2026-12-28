/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialVault
import app.msime.android.data.COMMON_PHRASE_CODE
import app.msime.android.data.PhraseBook
import app.msime.android.data.Tally
import app.msime.android.data.backup.mainEngineThread
import app.msime.android.data.openPhraseBook
import app.msime.android.data.openSeedRepository
import app.msime.android.net.COMMUNITY_ADDRESS
import app.msime.android.net.DiagnosticNetLog
import app.msime.android.net.NetClient
import app.msime.android.net.NetworkGate
import app.msime.android.services.NetworkNotices
import app.msime.android.settings.SettingsStore
import app.msime.android.skin.SkinLibrary
import java.util.concurrent.Executor
import java.util.concurrent.Executors

private const val MOST_PHRASES_AT_ONCE = 50
private const val MOST_CHARACTERS_AT_ONCE = 8_000

internal fun phraseBatches(texts: List<String>): List<List<String>> {
    val batches = ArrayList<List<String>>()
    var batch = ArrayList<String>()
    var characters = 0
    for (text in texts) {
        val full = batch.size == MOST_PHRASES_AT_ONCE || characters + text.length > MOST_CHARACTERS_AT_ONCE
        if (batch.isNotEmpty() && full) {
            batches += batch
            batch = ArrayList()
            characters = 0
        }
        batch += text
        characters += text.length
    }
    if (batch.isNotEmpty()) batches += batch
    return batches
}

internal class InstalledPhrases(private val context: Context, private val engine: Executor) : PhraseStore {
    override fun texts(): Set<String> = withBook { book -> engine.onEngine { book.texts(COMMON_PHRASE_CODE) } }

    override fun add(texts: List<String>): Tally? = withBook { book ->
        var total = Tally(0, 0, 0)
        for (batch in phraseBatches(texts)) {
            val written = engine.onEngine { book.add(COMMON_PHRASE_CODE, batch) } ?: return@withBook null
            total = Tally(total.added + written.added, total.present + written.present, total.refused + written.refused)
        }
        total
    }

    private fun <T> withBook(action: (PhraseBook) -> T): T {
        val book = engine.onEngine { openPhraseBook(context) }
        return try {
            action(book)
        } finally {
            engine.onEngine { book.close() }
        }
    }
}

internal class CommunityServices(
    context: Context,
    address: String,
    val gate: NetworkGate,
    editor: CredentialEditor,
    vault: CredentialVault
) {
    val main: Executor = Handler(Looper.getMainLooper()).let { handler -> Executor { handler.post(it) } }
    val background: Executor =
        Executors.newCachedThreadPool { Thread(it, "msime-community").apply { isDaemon = true } }
    val library = SkinLibrary.of(context)
    private val client = NetClient(
        settings = SettingsStore(context),
        gate = gate,
        deliver = main,
        log = DiagnosticNetLog.of(context),
        credentials = vault
    )
    private val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    val account = DeviceAccount(address, version, editor, { client.execute(it) })
    val api = CommunityApi(address, version, { client.execute(it) }, account)
    private val phrases = InstalledPhrases(context, mainEngineThread)
    private val dictionaries = SharedDictionaries({ openSeedRepository(context) }, mainEngineThread)
    val acquisition = Acquisition(api, library, phrases, dictionaries)

    fun held(): Held = Held.of(library, phrases, dictionaries)

    companion object {
        private var shared: CommunityServices? = null

        fun of(context: Context): CommunityServices = shared ?: live(context.applicationContext).also { shared = it }

        fun replace(services: CommunityServices?) {
            shared = services
        }

        private fun live(context: Context) = CommunityServices(
            context,
            COMMUNITY_ADDRESS,
            NetworkNotices.gate(context, SettingsStore(context)) { false },
            CredentialEditor.open(context),
            CredentialVault.open(context)
        )
    }
}
