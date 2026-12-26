/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import app.msime.android.core.MsimeEngine
import app.msime.android.engine.loadJapaneseDictionary
import app.msime.android.settings.SettingKeys
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JapaneseTraditionalServiceTest {
    @get:Rule
    val scratch = TemporaryFolder()

    private fun dictionaryWithKuni(): File {
        val source = scratch.newFolder("source")
        File("../tests/japanese/fixtures/J").copyRecursively(source, overwrite = true)
        File(source, "dictionary00.txt").appendText("こく\t1\t1\t100\t国\n")
        val packed = File(scratch.root, "japanese.dat")
        val builder = ProcessBuilder(
            "python3",
            "-B",
            "../tools/build_japanese.py",
            "build",
            source.path,
            packed.path
        ).inheritIO().start()
        assertEquals(0, builder.waitFor())
        return packed
    }

    @Test
    fun japaneseCandidatesStayAsWrittenWithTraditionalOutputOn() {
        settingsPreferences().edit()
            .putBoolean(SettingKeys.InputCharacterSet.STORAGE, true)
            .putBoolean("japanese_mode", true)
            .commit()
        val harness = ServiceHarness()
        assertEquals(MsimeEngine.MODE_JAPANESE, harness.languageMode)
        assertTrue(harness.engine.loadJapaneseDictionary(dictionaryWithKuni().absolutePath))

        harness.type("koku")

        val offered = harness.engine.candidates().map { it.text }
        assertTrue(offered.toString(), "国" in offered && "國" !in offered)
    }

    @Test
    fun theSameSwitchConvertsChineseCandidates() {
        settingsPreferences().edit().putBoolean(SettingKeys.InputCharacterSet.STORAGE, true).commit()
        val harness = ServiceHarness()

        harness.type("guo")

        val offered = harness.engine.candidates().map { it.text }
        assertTrue(offered.toString(), "國" in offered)
    }
}
