/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data.custom

import app.msime.android.home.describe
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS")
class LayoutErrorContractTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "contracts/layout_errors.toml").isFile }

    private fun contract(): List<Triple<Int, String, Int>> =
        File(root, "contracts/layout_errors.toml").readText().split("[[error]]").drop(1).map { block ->
            val id = Regex("id = (\\d+)").find(block)!!.groupValues[1].toInt()
            val name = Regex("name = \"(\\w+)\"").find(block)!!.groupValues[1]
            val args = Regex("args = \\[(.*)]").find(block)!!.groupValues[1]
            Triple(id, name, args.split(',').count { it.isNotBlank() })
        }

    @Test
    fun theApplicationKnowsEveryCodeOfTheContract() {
        assertEquals(
            contract().map { it.first to it.second },
            LayoutErrorCode.values().map { it.id to it.name.lowercase() }
        )
    }

    @Test
    fun theEngineNumbersTheSameCodes() {
        val header = File(root, "engine/include/msime/schemes/shuangpin_layout.h").readText()
        val numbered = Regex("(\\w+) = (\\d+),").findAll(header.substringAfter("enum class LayoutErrorCode"))
            .map { match ->
                val name = match.groupValues[1].replace(Regex("(?<!^)(?=[A-Z])"), "_").lowercase()
                match.groupValues[2].toInt() to name
            }.toList()

        assertEquals(contract().map { it.first to it.second }, numbered)
    }

    @Test
    fun everyCodeIsWordedWithItsArgumentsInEnglish() {
        val resources = RuntimeEnvironment.getApplication().resources
        for ((id, name, count) in contract()) {
            val args = List(count) { "arg$it" }
            val text = resources.describe(LayoutErrorCode.problem((listOf("$id") + args).joinToString("\t")))
            assertEquals(name, emptyList<String>(), args.filterNot { it in text })
            assertEquals(name, false, Regex("\\p{IsHan}|%").containsMatchIn(text))
        }
    }
}
