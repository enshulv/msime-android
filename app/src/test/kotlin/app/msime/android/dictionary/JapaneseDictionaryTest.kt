/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.dictionary

import android.view.View
import android.view.ViewGroup
import app.msime.android.core.MsimeEngine
import app.msime.android.data.DictionaryEntry
import app.msime.android.data.DictionaryRepository
import app.msime.android.data.EntryError
import app.msime.android.data.EntryPage
import app.msime.android.data.WordKind
import app.msime.android.home.DictionaryMessages
import com.google.android.material.tabs.TabLayout
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class JapaneseDictionaryTest {
    private fun withRepository(test: (DictionaryRepository) -> Unit) {
        val folder = File(RuntimeEnvironment.getApplication().filesDir, "japanese-words").apply { mkdirs() }
        MsimeEngine().use { engine ->
            engine.init(
                File(folder, "pinyin.dict").absolutePath,
                File(folder, "english.dict").absolutePath,
                folder.absolutePath
            )
            test(DictionaryRepository(engine))
        }
    }

    private fun DictionaryRepository.listed(query: String) =
        (entries(WordKind.JAPANESE).page(query, 0, 10) as EntryPage.Found).entries

    private fun entry(key: String, text: String, weight: Long) = DictionaryEntry(key, text, weight, WordKind.JAPANESE)

    @Test
    fun aWordIsStoredUnderItsHiraganaReadingAndFoundByRomaji() = withRepository { repository ->
        val saved = repository.save(WordKind.JAPANESE, null, "端っこ", "hashi", null)

        assertEquals(EntryError.NONE, saved.error)
        assertEquals(listOf(entry("はし", "端っこ", 10000)), repository.listed("has"))
        assertEquals("端っこ\tはし\t10000\n", repository.export(WordKind.JAPANESE))
    }

    @Test
    fun anImportReportsTheLineWhoseReadingCannotBeRead() = withRepository { repository ->
        val report = repository.import(WordKind.JAPANESE, "東京\ttoukyou\n甲\tq1\n", false)

        assertEquals(1, report.imported)
        assertEquals(listOf(2), report.failures.map { it.line })
        assertEquals(listOf(EntryError.JAPANESE_READING), report.failures.map { it.error })
    }

    @Test
    fun thePageHasAJapaneseTabAndSaysWhatALineLooksLike() {
        val screen = Robolectric.buildActivity(DictionaryActivity::class.java).setup().get()

        fun tabs(view: View): List<String> = when (view) {
            is TabLayout -> (0 until view.tabCount).map { view.getTabAt(it)!!.text.toString() }
            is ViewGroup -> (0 until view.childCount).flatMap { tabs(view.getChildAt(it)) }
            else -> emptyList()
        }

        assertTrue("日语" in tabs(screen.findViewById(android.R.id.content)))
        assertEquals(
            "格式错误，应为：词语<Tab>读音[<Tab>权重]",
            DictionaryMessages(screen).error(EntryError.FORMAT, WordKind.JAPANESE)
        )
    }
}
