/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class DictionaryWordingTest {
    @Test
    fun aOneLinePhraseIsShownAsItIs() {
        assertEquals("早上好", phrasePreview("早上好"))
    }

    @Test
    fun onlyTheFirstLineIsShownAndTheRestIsMarked() {
        assertEquals("第一行↵", phrasePreview("第一行\n第二行"))
    }

    @Test
    fun aVeryLongPhraseIsCutToItsFirstThirtyTwoCharacters() {
        assertEquals("好".repeat(199), phrasePreview("好".repeat(199)))
        assertEquals("好".repeat(32), phrasePreview("好".repeat(200)))
    }

    @Test
    fun cuttingNeverSplitsASupplementaryCharacter() {
        val rare = "\uD840\uDC00"
        assertEquals(rare.repeat(32), phrasePreview(rare.repeat(200)))
    }

    @Test
    fun theImportSummaryNamesFailedFilesOnlyWhenThereAreSeveral() {
        val resources = RuntimeEnvironment.getApplication().resources
        val counted = "成功导入 3 条，跳过 1 条（已存在），失败 2 条"
        val some = ImportCounts(3, 1, 2)
        assertEquals(counted, importSummary(resources, some, files = 1, failedFiles = 1))
        assertEquals("$counted，失败文件 1 个", importSummary(resources, some, files = 2, failedFiles = 1))
        assertEquals(
            "成功导入 3 条，跳过 0 条（已存在），失败 0 条",
            importSummary(resources, ImportCounts(3, 0, 0), files = 2, failedFiles = 0)
        )
    }
}
