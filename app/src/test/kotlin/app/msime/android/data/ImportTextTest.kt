/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Test

private const val SAMPLE = "水杉\tshui shan\n"

class ImportTextTest {
    private fun read(bytes: ByteArray, limit: Long = 1024) = readImportText(ByteArrayInputStream(bytes), limit)

    private fun mark(vararg bytes: Int) = ByteArray(bytes.size) { bytes[it].toByte() }

    private fun text(value: String) = ImportText.Read(value)

    @Test
    fun utf8IsReadWithOrWithoutAByteOrderMark() {
        assertEquals(text(SAMPLE), read(SAMPLE.toByteArray(Charsets.UTF_8)))
        assertEquals(text(SAMPLE), read(mark(0xEF, 0xBB, 0xBF) + SAMPLE.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun utf16IsReadByItsByteOrderMark() {
        assertEquals(text(SAMPLE), read(mark(0xFF, 0xFE) + SAMPLE.toByteArray(Charsets.UTF_16LE)))
        assertEquals(text(SAMPLE), read(mark(0xFE, 0xFF) + SAMPLE.toByteArray(Charsets.UTF_16BE)))
    }

    @Test
    fun bytesThatAreNotUtf8AreReadAsGb18030() {
        val chinese = "中国\tzhong guo\n"
        assertEquals(text(chinese), read(chinese.toByteArray(charset("GB18030"))))
    }

    @Test
    fun anEmptyFileIsReportedAsEmpty() {
        assertEquals(ImportText.Empty, read(ByteArray(0)))
        assertEquals(ImportText.Empty, read(mark(0xEF, 0xBB, 0xBF)))
    }

    @Test
    fun aFileOverTheLimitIsRefusedWholeAndOneAtTheLimitIsNot() {
        assertEquals(text("abcd"), read("abcd".toByteArray(), limit = 4))
        assertEquals(ImportText.TooLarge, read("abcde".toByteArray(), limit = 4))
    }
}
