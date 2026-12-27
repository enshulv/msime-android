/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import app.msime.android.data.WordKind
import app.msime.android.data.custom.ImportDetail
import app.msime.android.data.custom.ImportProblem
import app.msime.android.data.custom.TranslationSummary
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class ImportTextTest {
    private val resources get() = RuntimeEnvironment.getApplication().resources
    private val han = Regex("\\p{IsHan}")

    private val details = listOf(
        ImportDetail.TableStored(3, 6),
        ImportDetail.TranslationsStored(TranslationSummary(2, emptyList())),
        ImportDetail.TranslationsStored(TranslationSummary(1, (2..11).toList()))
    )

    private val problems = listOf(
        ImportProblem.WriteFailed,
        ImportProblem.LayoutTooLarge,
        ImportProblem.LayoutUnreadable,
        ImportProblem.NoTableLine(listOf(2, 3)),
        ImportProblem.NoTableLine(emptyList()),
        ImportProblem.NoTranslationLine(listOf(1))
    )

    @Test
    fun theChineseWordingIsUnchanged() {
        assertEquals(
            listOf(
                "收了 3 个字，跳过 6 行",
                "2 条",
                "1 条，坏行 10 行：第 2、3、4、5、6、7、8、9 等行"
            ),
            details.map { resources.describe(it) }
        )
        assertEquals(
            listOf(
                "写入失败",
                "方案文件超过 64 KiB",
                "文件读不出来，需要 UTF-8 文本",
                "没有一行可用，第 2、3 行不是「字=码」的写法",
                "没有一行可用",
                "没有一行可用，第 1 行不是「源词<Tab>译文」"
            ),
            problems.map { resources.describe(it) }
        )
        assertEquals("水杉IME-五笔新世纪用户词库.txt", exportFileName(resources, WordKind.WUBI_NEW_CENTURY))
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun nothingIsChineseInEnglish() {
        val shown = details.map { resources.describe(it) } + problems.map { resources.describe(it) } +
            WordKind.values().map { exportFileName(resources, it) }

        assertEquals(emptyList<String>(), shown.filter(han::containsMatchIn))
        assertEquals("msime-pinyin-user-dictionary.txt", exportFileName(resources, WordKind.PINYIN))
    }
}
