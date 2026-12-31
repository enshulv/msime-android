/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.content.Intent
import app.msime.android.R
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.core.MsimeEngine
import app.msime.android.data.GlyphFilter
import app.msime.android.data.PhraseBook
import app.msime.android.data.RecentItems
import app.msime.android.dictionary.DictionaryActivity
import app.msime.android.engine.PanelFind
import app.msime.android.engine.panelSearch
import app.msime.android.engine.takesSemicolon
import app.msime.android.keyboard.KeyPopup
import app.msime.android.keyboard.KeyboardView
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.panels.KeyboardPanel
import app.msime.android.panels.PanelTab
import app.msime.android.privacy.DeviceLock
import app.msime.android.privacy.PrivacyGate
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

fun rememberRecent(context: Context, privacy: PrivacyGate, text: String) =
    privacy.permit()?.let { RecentItems(context).record(it, text) }

fun unifiedPanel(
    service: Context,
    themed: () -> Context,
    privacy: PrivacyGate,
    languages: LanguageState,
    screen: () -> KeyboardScreen,
    engine: () -> MsimeEngine
): UnifiedPanelController {
    val recents = RecentItems(service)
    val packs = PackStore.at(service.filesDir)
    val contents = PanelContents(
        japaneseTables(service, languages, engine),
        recents,
        { use -> readPacks({ packs.enabled(PackKind.SYMBOL_SET) }, use) },
        service.getString(R.string.panel_tab_kaomoji),
        CommonSymbols(service.getString(R.string.panel_common_symbols)) {
            languages.mode == MsimeEngine.MODE_CHINESE && SettingsStore(service).showsChinesePunctuation()
        },
        GlyphFilter::displayable
    )
    val environment = object : UnifiedPanelController.Environment {
        override val context: Context get() = themed()

        override val keys: KeyboardView? get() = screen().keyboard

        override fun copy(text: String) = service.copyToClipboard("item", text)

        override fun notify(text: String) {
            service.toast(text)
        }
    }
    val search = PanelSearch(searching(themed, screen, engine), contents) { tab, text ->
        recents.remember(privacy.permit(), tab, text)
    }
    return UnifiedPanelController(environment, contents, recents, search, privacy::permit)
}

private const val MOST_FOUND = 60

private fun searching(themed: () -> Context, screen: () -> KeyboardScreen, engine: () -> MsimeEngine) =
    object : PanelSearch.Environment {
        override val context: Context get() = themed()

        override val popup: KeyPopup? get() = screen().popup

        override val keys: KeyboardView? get() = screen().keyboard

        override val takesSemicolon: Boolean get() = engine().takesSemicolon()

        override fun find(tab: PanelTab, typed: String): List<PanelFind> {
            val group = when (tab) {
                PanelTab.EMOJI -> 'E'
                PanelTab.KAOMOJI -> 'M'
                PanelTab.SYMBOL -> 'S'
                PanelTab.RECENT -> return emptyList()
            }
            return engine().panelSearch(group, typed, MOST_FOUND)
        }

        override fun open(panel: KeyboardPanel) = screen().openSurface(Surface.Custom(panel))

        override fun back(tab: PanelTab, locked: Boolean) = screen().backFromSearch(tab, locked)
    }

fun clipboardPanel(
    service: Context,
    themed: () -> Context,
    popup: () -> KeyPopup?,
    settings: SettingsStore,
    privacy: PrivacyGate,
    lock: DeviceLock,
    history: ClipboardHistory,
    engine: () -> MsimeEngine
): ClipboardController {
    val environment = object : ClipboardController.Environment {
        override val context: Context get() = themed()

        override fun popup() = popup.invoke()

        override fun notify(text: String) {
            service.toast(text)
        }

        override fun clipboardLimit() = settings.clipboardLimit()

        override fun clipboardEnabled() = settings.clipboardEnabled()

        override fun turnOnClipboard() = settings.setBool(SettingKeys.UtilityClipboardHistory.STORAGE, true)

        override fun addPhrase() = service.startActivity(
            Intent(service, DictionaryActivity::class.java)
                .putExtra(DictionaryActivity.EXTRA_ADD_PHRASE, true)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
        )
    }
    return ClipboardController(environment, history, { PhraseBook(engine()) }, lock, privacy::permit)
}
