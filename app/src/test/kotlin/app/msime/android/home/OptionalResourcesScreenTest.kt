/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.Departure
import app.msime.android.engine.leave
import app.msime.android.ime.DownloadedLanguageModel
import app.msime.android.ime.LanguageModelFeature
import app.msime.android.ime.TINY_LANGUAGE_MODEL
import app.msime.android.resources.FetchResult
import app.msime.android.resources.LANGUAGE_MODEL
import app.msime.android.resources.LANGUAGE_MODEL_FILE
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceFetcher
import app.msime.android.resources.ResourceSpec
import app.msime.android.resources.resourceCatalog
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.Executor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class OptionalResourcesScreenTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val model = Base64.getDecoder().decode(TINY_LANGUAGE_MODEL)
    private val direct = Executor { it.run() }
    private val engine = MsimeEngine()
    private val shared = Class.forName("app.msime.android.resources.AppResourcesKt")
        .getDeclaredField("shared")
        .also { it.isAccessible = true }
    private lateinit var resources: OptionalResources

    @Before
    fun loadDictionary() {
        engine.init(File("src/main/assets/dict/pinyin.msd").absolutePath, "", "")
    }

    @After
    fun release() {
        engine.close()
        shared.set(null, null)
    }

    private fun installTinyModel() {
        val listed = resourceCatalog.first { it.id == LANGUAGE_MODEL }
        val spec = ResourceSpec(
            id = listed.id,
            name = listed.name,
            purpose = listed.purpose,
            version = listed.version,
            url = listed.url,
            bytes = model.size.toLong(),
            sha256 = MessageDigest.getInstance("SHA-256").digest(model).joinToString("") { "%02x".format(it) },
            licence = listed.licence,
            attribution = listed.attribution,
            unpack = listed.unpack
        )
        val fetcher = ResourceFetcher { _, _, _, _ -> FetchResult.FAILED }
        resources = OptionalResources(folder.newFolder("resources"), listOf(spec), fetcher, { false }, direct, direct)
        shared.set(null, resources)
        resources.import(LANGUAGE_MODEL, model.inputStream())
    }

    private fun installedFile(): File = resources.ready(LANGUAGE_MODEL)!!.file(LANGUAGE_MODEL_FILE)

    private fun flipped(bytes: ByteArray) =
        bytes.copyOf().also { it[it.size - 2] = (it[it.size - 2].toInt() xor 1).toByte() }

    private fun startKeyboard() = LanguageModelFeature(engine, DownloadedLanguageModel(resources), direct, direct)

    private fun sentences(): List<String> {
        engine.leave(Departure.CANCELLED)
        for (letter in "tashiyigehenhaoderen") engine.inputLetter(letter)
        return engine.candidates().map { "${it.source}:${it.text}" }
    }

    private fun page() = Robolectric.buildActivity(OptionalResourcesActivity::class.java).setup().get()

    private fun OptionalResourcesActivity.says(start: String) = screen().any { it.startsWith(start) }

    private fun assertADamagedModelIsLeftOut(damage: (ByteArray) -> ByteArray) {
        val without = sentences()
        installTinyModel()
        installedFile().writeBytes(damage(model))

        startKeyboard()

        assertEquals(without, sentences())
        assertEquals(true, page().says("不可用"))

        resources.import(LANGUAGE_MODEL, model.inputStream())
        assertEquals("sentence:它是一个很好的人", sentences().first { it.startsWith("sentence:") })
        assertEquals(false, page().says("不可用"))
    }

    @Test
    fun aModelWithOneRottedByteIsLeftOutUntilItIsInstalledAgain() = assertADamagedModelIsLeftOut(::flipped)

    @Test
    fun aTruncatedModelIsLeftOutUntilItIsInstalledAgain() = assertADamagedModelIsLeftOut { it.copyOf(it.size / 2) }

    @Test
    fun anEmptiedModelIsLeftOutUntilItIsInstalledAgain() = assertADamagedModelIsLeftOut { ByteArray(0) }

    @Test
    fun thePageChecksTheModelItselfAndOffersToReplaceOrDeleteIt() {
        installTinyModel()
        installedFile().writeBytes(flipped(model))

        val page = page()
        val name = page.getString(R.string.resource_language_model)
        fun described(view: View): Sequence<View> = sequence {
            yield(view)
            if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(described(view.getChildAt(i)))
        }

        assertEquals(true, page.says("不可用"))
        assertEquals(1, described(page.window.decorView).count { it.contentDescription == "重新下载 $name" })
        page.tap(name)
        val sheet = ShadowDialog.getLatestDialog().window!!.decorView
        val offered = described(sheet).filterIsInstance<Button>().filter { it.isShown }.map { "${it.text}" }.toList()
        assertEquals(listOf("重新下载", "从文件导入", "查看许可", "删除"), offered)
    }

    @Test
    fun aFileThatWasAlreadyCheckedIsNotReadAgainUntilItChanges() {
        val without = sentences()
        installTinyModel()
        startKeyboard()
        val checked = installedFile()
        val stamp = checked.lastModified()

        checked.writeBytes(flipped(model))
        checked.setLastModified(stamp)
        startKeyboard()
        assertEquals("sentence:它是一个很好的人", sentences().first { it.startsWith("sentence:") })

        checked.setLastModified(stamp + 2000)
        startKeyboard()
        assertEquals(without, sentences())
    }

    @Test
    fun aDictionaryNothingReadsIsNotOfferedForDownloadOrImport() {
        val page = Robolectric.buildActivity(OptionalResourcesActivity::class.java).setup().get()
        val shown = page.screen().toSet()
        val read = listOf(R.string.resource_japanese, R.string.resource_english_phrases)
        val unread = listOf(
            R.string.resource_pack_disciplines,
            R.string.resource_pack_works,
            R.string.resource_pack_places,
            R.string.resource_pack_names
        )

        assertEquals(read.map(page::getString), read.map(page::getString).filter(shown::contains))
        assertEquals(emptyList<String>(), unread.map(page::getString).filter(shown::contains))
    }
}
