/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.os.Looper
import app.msime.android.engine.Departure
import app.msime.android.engine.leave
import app.msime.android.keyboard.KeyAction
import app.msime.android.resources.ENGLISH_PHRASES
import app.msime.android.resources.FetchResult
import app.msime.android.resources.InstallResult
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceFetcher
import app.msime.android.resources.ResourceSpec
import app.msime.android.resources.providedResources
import app.msime.android.resources.resourceCatalog
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EnglishPhrasesServiceTest {
    private companion object {
        const val SETTLE = 10
    }

    @get:Rule
    val folder = TemporaryFolder()

    private val phrases = File("../tests/resources/phrases_fixture.msd").readBytes()
    private val shared = Class.forName("app.msime.android.resources.AppResourcesKt")
        .getDeclaredField("shared")
        .also { it.isAccessible = true }
    private lateinit var resources: OptionalResources

    @Before
    fun substituteResources() {
        val digest = MessageDigest.getInstance("SHA-256").digest(phrases).joinToString("") { "%02x".format(it) }
        val listed = resourceCatalog.first { it.id == ENGLISH_PHRASES }
        val spec = ResourceSpec(
            id = listed.id,
            name = listed.name,
            purpose = listed.purpose,
            version = listed.version,
            url = listed.url,
            bytes = phrases.size.toLong(),
            sha256 = digest,
            licence = listed.licence,
            attribution = listed.attribution,
            unpack = listed.unpack
        )
        resources = OptionalResources(
            folder.newFolder("resources"),
            (resourceCatalog + providedResources()).map { if (it.id == ENGLISH_PHRASES) spec else it },
            ResourceFetcher { _, _, _, _ -> FetchResult.FAILED },
            { false },
            application.mainExecutor,
            Executor { it.run() }
        )
        shared.set(null, resources)
    }

    @After
    fun restoreResources() {
        shared.set(null, null)
    }

    private fun install() =
        assertEquals(InstallResult.INSTALLED, resources.import(ENGLISH_PHRASES, phrases.inputStream()))

    private fun ServiceHarness.first(letters: String): String? {
        engine.leave(Departure.CANCELLED)
        type(letters)
        return candidateStrip.visibleCandidates().firstOrNull()?.text
    }

    private fun english() = ServiceHarness().also { it.press(KeyAction.Language) }

    @Test
    fun theKeyboardFollowsThePhrasesBeingImportedAndDeleted() {
        val harness = english()
        assertNotEquals("according to", harness.first("accordingt"))

        install()
        assertEquals("according to", settling("according to") { harness.first("accordingt") })

        resources.delete(ENGLISH_PHRASES)
        assertNotEquals("according to", settling("accordingt") { harness.first("accordingt") })
    }

    @Test
    fun aKeyboardStartedWithThePhrasesInstalledOffersThem() {
        install()
        assertEquals("according to", english().first("accordingt"))
    }

    @Test
    fun aPhraseIsAnnotatedWithItsOwnGloss() {
        settingsPreferences().edit().putBoolean("general.english_candidate_translations", true).commit()
        install()
        val harness = english().also { it.type("accordingt") }
        assertEquals("根据；按照", settling("根据；按照") { harness.noteOf("according to") })
    }

    private fun ServiceHarness.strip() = candidateStrip.visibleCandidates().map { it.text }

    private fun ServiceHarness.listed() = engine.candidates().take(strip().size).map { it.text }

    private fun composing(): ServiceHarness = english().also {
        it.type("alot")
        repeat(SETTLE) { idle() }
    }

    private fun ServiceHarness.tapFirstAfterTheResourcesChanged() {
        repeat(SETTLE) { idle() }
        val shown = strip()
        assertEquals(listed(), shown)
        edits.clear()
        keys.onCandidateSelected(0)
        assertEquals(shown.first(), committed.single().trim())
    }

    @Test
    fun theStripFollowsAnImportWhileComposing() {
        val harness = composing()
        install()
        harness.tapFirstAfterTheResourcesChanged()
    }

    @Test
    fun theStripFollowsADeletionWhileComposing() {
        install()
        val harness = composing()
        resources.delete(ENGLISH_PHRASES)
        harness.tapFirstAfterTheResourcesChanged()
    }

    @Test
    fun aNoticeAboutThePhrasesThatArrivesAfterTheServiceIsGoneIsIgnored() {
        val harness = ServiceHarness()
        install()
        harness.service.onDestroy()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun aGlossAskedBeforeTheImportIsFoundAfterIt() {
        settingsPreferences().edit().putBoolean("general.english_candidate_translations", true).commit()
        val harness = english().also { it.type("giveup") }
        repeat(SETTLE) { idle() }
        install()
        repeat(SETTLE) { idle() }
        harness.engine.leave(Departure.CANCELLED)
        harness.type("giveup")
        assertEquals("放弃", settling("放弃") { harness.noteOf("give up") })
    }

    @Test
    fun chineseInputOffersNoPhrases() {
        install()
        val harness = ServiceHarness()
        assertNotEquals("according to", harness.first("accordingt"))
        assertEquals(false, harness.engine.candidates().any { it.source == "english_phrase" })
    }
}
