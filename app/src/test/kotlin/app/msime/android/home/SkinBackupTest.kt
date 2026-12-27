/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import app.msime.android.data.backup.RestoreMode
import app.msime.android.settings.SettingsStore
import app.msime.android.skin.Look
import app.msime.android.skin.MAX_SKINS
import app.msime.android.skin.SkinChoice
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinLibrary
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SkinBackupTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val library get() = SkinLibrary.of(context)
    private val choice get() = SkinChoice.of(context)
    private val settings get() = SettingsStore(context).raw()

    @Before
    fun clear() {
        settings.edit().clear().commit()
        File(context.filesDir, SkinLibrary.DIRECTORY).deleteRecursively()
    }

    private fun backup(vararg skins: Pair<String, SkinDesign>): File {
        val other = SkinLibrary(Files.createTempDirectory("other").toFile()) { 1 }
        skins.forEach { (id, design) -> other.save(id, design, id) }
        return Files.createTempDirectory("copied").toFile().also { other.copyTo(it) }
    }

    private fun put(dark: Boolean, value: String) {
        val key = if (dark) "android.keyboard_skin_dark" else "android.keyboard_skin_light"
        settings.edit().putString(key, value).commit()
    }

    private fun picked(dark: Boolean) = when (val look = choice.picked(dark)) {
        is Look.Design -> "design:${look.id}"
        is Look.Theme -> "theme:${look.id}"
        null -> null
    }

    private fun restore(
        directory: File?,
        incomingLight: String,
        incomingDark: String,
        mode: RestoreMode = RestoreMode.FILE,
        settingsRestored: Boolean = true
    ) = SkinBackup(context)
        .restorer(mode)
        .also {
            put(false, incomingLight)
            put(true, incomingDark)
        }
        .invoke(directory, settingsRestored)

    @Test
    fun theChosenSkinFollowsItIntoTheCopyMadeForIt() {
        library.save("本机", SkinDesign(accent = 1), "s")

        restore(backup("s" to SkinDesign(accent = 2)), "design:s", "theme:ink")

        val copy = library.list().last()
        assertEquals("design:${copy.id}" to "theme:ink", picked(false) to picked(true))
        assertEquals(SkinDesign(accent = 2), library.design(copy.id))
    }

    @Test
    fun aChoiceWhoseSkinDidNotArriveLeavesTheChoiceMadeHere() {
        library.save("本机", SkinDesign(), "here")
        choice.choose(false, Look.Design("here", SkinDesign()))

        val counts = restore(backup(), "design:gone", "design:gone")

        assertEquals("design:here" to null, picked(false) to picked(true))
        assertEquals(0 to 0, counts.failed to counts.full)
    }

    @Test
    fun aChosenSkinThatCouldNotBeReadDoesNotFallToTheOneHereWithItsName() {
        library.save("本机同名", SkinDesign(accent = 1), "s")
        library.save("本机", SkinDesign(), "here")
        choice.choose(false, Look.Design("here", SkinDesign()))
        val directory = backup("s" to SkinDesign(accent = 2))
        File(directory, "1.json").writeText("{")

        restore(directory, "design:s", "theme:ink")

        assertEquals("design:here" to "theme:ink", picked(false) to picked(true))
    }

    @Test
    fun aChosenSkinThatDidNotFitDoesNotFallToTheOneHereWithItsName() {
        library.save("本机同名", SkinDesign(accent = 1), "s")
        repeat(MAX_SKINS - 1) { library.save("占位$it", SkinDesign(), "held$it") }
        choice.choose(false, Look.Design("held0", SkinDesign()))

        val counts = restore(backup("s" to SkinDesign(accent = 2)), "design:s", "theme:ink")

        assertEquals("design:held0" to "theme:ink", picked(false) to picked(true))
        assertEquals(1, counts.full)
    }

    @Test
    fun whenTheSettingsCouldNotBeRestoredTheChoiceDoesNotMoveToTheCopy() {
        library.save("本机", SkinDesign(accent = 1), "s")
        choice.choose(false, Look.Design("s", SkinDesign()))

        restore(backup("s" to SkinDesign(accent = 2)), "design:s", "theme:ink", settingsRestored = false)

        assertEquals("design:s", picked(false))
        assertEquals(2, library.list().size)
    }

    @Test
    fun aBackupWithoutSkinsLeavesTheChoicesMadeHere() {
        library.save("本机", SkinDesign(), "here")
        choice.choose(false, Look.Design("here", SkinDesign()))
        choice.choose(true, Look.Theme("night"))

        restore(null, "theme:paper", "design:elsewhere")

        assertEquals("design:here" to "theme:night", picked(false) to picked(true))
        assertEquals(listOf("here"), library.list().map { it.id })
    }

    @Test
    fun aSnapshotWithSkinsMergesThemAndTheChoiceFollows() {
        library.save("本机", SkinDesign(accent = 1), "s")
        choice.choose(false, Look.Design("s", SkinDesign()))

        restore(backup("s" to SkinDesign(accent = 2)), "design:s", "design:s", RestoreMode.SYNC)

        val copy = library.list().last()
        assertEquals(listOf("s", copy.id), library.list().map { it.id })
        assertEquals("design:s" to "design:${copy.id}", picked(false) to picked(true))
    }
}
