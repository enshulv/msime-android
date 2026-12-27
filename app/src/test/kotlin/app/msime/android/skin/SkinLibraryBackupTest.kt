/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin

import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SkinLibraryBackupTest {
    private fun folder() = Files.createTempDirectory("skins").toFile()

    private var now = 100L
    private val home = folder()
    private val from = SkinLibrary(home) { now++ }
    private val to = SkinLibrary(folder()) { now++ }
    private val photo = SkinPhoto(byteArrayOf(-1, -40, -1, 7))

    private fun copied(): File = folder().also { assertEquals(0, from.copyTo(it)) }

    private fun records() = home.listFiles().orEmpty().filter { it.name != "index.json" }.toSet()

    private fun saved(id: String, design: SkinDesign = SkinDesign()): File {
        val before = records()
        from.save(id, design, id)
        return (records() - before).single()
    }

    private fun restored(directory: File) = to.also { it.importFrom(directory, "（导入）") }.everything()

    private fun SkinLibrary.everything() = list().map { it to design(it.id) }

    private fun SkinLibrary.fill(count: Int) = repeat(count) { save("占位$it", SkinDesign(), "held$it") }

    @Test
    fun aFreshLibraryComesBackWithTheSameNamesOrderTimesAndPhotos() {
        from.save("乙", SkinDesign(accent = 2, photo = photo), "b")
        from.save("甲", SkinDesign(accent = 1), "a")

        val outcome = to.importFrom(copied(), "（导入）")

        assertEquals(from.everything(), to.everything())
        assertEquals(mapOf("a" to "a", "b" to "b"), outcome.ids)
        assertEquals(0 to 0, outcome.failed to outcome.full)
    }

    @Test
    fun aSkinAlreadyHereIsNotDoubledAndADifferingOneIsKeptBesideIt() {
        from.save("同", SkinDesign(accent = 1), "same")
        from.save("改", SkinDesign(accent = 2), "changed")
        to.save("同", SkinDesign(accent = 1), "same")
        to.save("本机改过", SkinDesign(accent = 3), "changed")
        val directory = copied()

        val first = to.importFrom(directory, "（导入）")
        to.importFrom(directory, "（导入）")

        assertEquals(listOf("同", "本机改过", "改（导入）"), to.list().map { it.name })
        assertEquals(SkinDesign(accent = 3), to.design("changed"))
        assertEquals(SkinDesign(accent = 2), to.design(first.ids.getValue("changed")))
    }

    @Test
    fun skinsThatDoNotFitAreCountedAndNothingHereIsDropped() {
        from.save("一", SkinDesign(accent = 1), "one")
        from.save("二", SkinDesign(accent = 2), "two")
        from.save("三", SkinDesign(accent = 3), "three")
        to.fill(MAX_SKINS - 1)

        val outcome = to.importFrom(copied(), "（导入）")

        assertEquals(2 to 0, outcome.full to outcome.failed)
        assertEquals(MAX_SKINS, to.list().size)
        assertEquals((0 until MAX_SKINS - 1).map { "held$it" } + "one", to.list().map { it.id })
    }

    @Test
    fun aBrokenCutShortOrOversizedRecordCostsOnlyThatSkin() {
        listOf("a", "b", "c", "d", "e").forEach { from.save(it, SkinDesign(), it) }
        val directory = copied()
        val records = directory.listFiles().orEmpty().filter { it.name != "index.json" }
            .sortedBy { it.name.removeSuffix(".json").toInt() }
        records[0].writeText("[]")
        records[1].writeText(records[1].readText().dropLast(20))
        records[2].writeText("[".repeat(100_000))
        records[3].appendText(" ".repeat(3 shl 20))

        val outcome = to.importFrom(directory, "（导入）")

        assertEquals(4, outcome.failed)
        assertEquals(listOf("e"), to.list().map { it.id })
    }

    @Test
    fun aRecordTheIndexNamesButTheBackupLacksIsCounted() {
        from.save("甲", SkinDesign(), "a")
        val directory = copied()
        File(directory, "index.json").writeText("""["1.json","9.json","../x.json"]""")

        val outcome = to.importFrom(directory, "（导入）")

        assertEquals(2, outcome.failed)
        assertEquals(listOf("a"), to.list().map { it.id })
    }

    @Test
    fun aBrokenIndexStillBringsEveryRecord() {
        from.save("甲", SkinDesign(), "a")
        from.save("乙", SkinDesign(), "b")
        val directory = copied()
        File(directory, "index.json").writeText("[")

        to.importFrom(directory, "（导入）")

        assertEquals(listOf("a", "b"), to.list().map { it.id })
    }

    @Test
    fun aRecordLeftHalfWrittenIsExportedAsTheLibraryReadsIt() {
        val record = saved("a", SkinDesign(accent = 1, photo = photo))
        val whole = record.readText()
        File(record.path + ".bak").writeText(whole)
        record.writeText(whole.dropLast(40))
        val directory = folder()

        assertEquals(0, from.copyTo(directory))

        assertEquals(SkinDesign(accent = 1, photo = photo), restored(directory).single().second)
    }

    @Test
    fun aRecordThatOnlyItsEarlierCopyHoldsIsStillExported() {
        val record = saved("a", SkinDesign(accent = 1))
        assertTrue(record.renameTo(File(record.path + ".bak")))
        val directory = folder()

        assertEquals(0, from.copyTo(directory))

        assertEquals(listOf("a"), restored(directory).map { it.first.id })
    }

    @Test
    fun skinsThatCannotBeReadAreCountedAndTheOthersStillGo() {
        val missing = saved("missing")
        val broken = saved("broken")
        val unreadable = saved("unreadable")
        saved("kept")
        assertTrue(missing.delete())
        broken.writeText("{")
        assertTrue(unreadable.delete() && unreadable.mkdir())
        val directory = folder()

        assertEquals(3, from.copyTo(directory))

        val outcome = to.importFrom(directory, "（导入）")
        assertEquals(listOf("kept"), to.list().map { it.id })
        assertEquals(0, outcome.failed)
    }

    @Test
    fun theLibraryCanBeReadWhileASkinIsBeingWrittenOut() {
        saved("a")
        saved("b")
        val directory = folder()
        val waits = mutableListOf<Boolean>()

        from.copyTo(directory) { file, text ->
            val reader = thread { from.list() }
            reader.join(5_000)
            waits.add(reader.isAlive)
            file.writeText(text)
        }

        assertEquals(listOf(false, false, false), waits)
    }

    @Test
    fun aSkinDeletedDuringTheExportIsNeitherWrittenNorCounted() {
        saved("a")
        saved("b")
        val directory = folder()

        val left = from.copyTo(directory) { file, text ->
            from.delete("b")
            file.writeText(text)
        }

        assertEquals(0, left)
        assertEquals(listOf("a"), restored(directory).map { it.first.id })
    }

    @Test
    fun aNameTheIndexRepeatsIsTakenOnce() {
        saved("a")
        val directory = copied()
        File(directory, "index.json").writeText(List(1_000) { "\"1.json\"" }.toString())
        to.fill(MAX_SKINS)

        val outcome = to.importFrom(directory, "（导入）")

        assertEquals(1 to 0, outcome.full to outcome.failed)
    }

    @Test
    fun namesBeyondTheLimitAreNotReadAndCountAsNotFitting() {
        val directory = copied()
        File(directory, "index.json").writeText(List(MAX_SKINS + 300) { "\"${it + 1}.json\"" }.toString())

        val outcome = to.importFrom(directory, "（导入）")

        assertEquals(MAX_SKINS to 300, outcome.failed to outcome.full)
    }

    @Test
    fun aNameThatLeavesTheFolderIsNotRead() {
        saved("a")
        val outer = copied()
        val inner = File(outer, "inner").apply { mkdirs() }
        File(inner, "index.json").writeText("""["../1.json"]""")

        val outcome = to.importFrom(inner, "（导入）")

        assertEquals(1, outcome.failed)
        assertTrue(to.list().isEmpty())
    }

    @Test
    fun anOversizedIndexIsNotReadAndTheRecordsStillArrive() {
        saved("a")
        val directory = copied()
        File(directory, "index.json").writeText("[" + " ".repeat(3 shl 20) + "]")

        to.importFrom(directory, "（导入）")

        assertEquals(listOf("a"), to.list().map { it.id })
    }

    @Test
    fun anEmptyLibraryStillWritesItsIndex() {
        assertEquals(listOf("index.json"), copied().list().orEmpty().toList())
    }
}
