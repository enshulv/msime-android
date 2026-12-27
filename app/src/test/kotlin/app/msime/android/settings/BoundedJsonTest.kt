/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import app.msime.android.net.Decoded
import app.msime.android.net.FailureKind
import app.msime.android.net.NetResult
import app.msime.android.net.decode
import app.msime.android.services.ai.AiActions
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BoundedJsonTest {
    private fun nested(levels: Int) = "[".repeat(levels) + "]".repeat(levels)

    private fun accepted(member: String) = SettingsTransfer.isValid("""{"a":$member}""")

    @Test
    fun sixtyFourLevelsAreRead() = assertTrue(accepted(nested(63)))

    @Test
    fun aSixtyFifthLevelIsRefused() = assertFalse(accepted(nested(64)))

    @Test
    fun moreElementsThanTheLimitAreRefused() = assertFalse(accepted("[" + "0,".repeat(200_000) + "0]"))

    @Test
    fun bracketsAndCommasInsideStringsAreNotCounted() {
        val inside = "[{,".repeat(100_000)
        assertTrue(accepted(""""\"$inside""""))
        assertTrue(accepted("""'\'$inside'"""))
    }

    @Test
    fun aQuoteInACommentDoesNotHideTheNesting() {
        assertFalse(accepted("""1 /* " */, "b": ${nested(80)}"""))
        assertFalse(accepted("1 // \"\n, \"b\": ${nested(80)}"))
        assertFalse(accepted("1 # '\n, \"b\": ${nested(80)}"))
    }

    @Test
    fun aQuoteInsideABareWordDoesNotHideTheNesting() {
        assertFalse(accepted("""y", "b": ${nested(80)}"""))
        assertFalse(SettingsTransfer.isValid("""{a=>y', "b": ${nested(80)}}"""))
    }

    @Test
    fun aReplyNestedDeepEnoughToOverflowTheParserIsNotJson() {
        val body = """{"data":""" + nested(100_000) + "}"
        val decoded = NetResult.Success(200, emptyMap(), body.toByteArray()).decode(AiActions::parseModels)
        assertEquals(FailureKind.NOT_JSON, (decoded as Decoded.Failed).kind)
    }

    @Test
    fun everyTextHandedToTheParserIsBoundedFirst() {
        val built = listOf(
            "syllables",
            "fields(",
            "words",
            "target.body",
            "value",
            "symbols",
            "strip?",
            "records",
            "items",
            "brought.renamed"
        )
        val handedOver = Regex("""\b(?:JSONObject|JSONArray|JSONTokener)\(([^)"]+)""")
        val unbounded = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            file.readLines().mapNotNull { line ->
                val handed = handedOver.find(line)?.groupValues?.get(1)
                val reference = "::JSONObject" in line || "::JSONArray" in line
                val exempt = handed == null || handed.startsWith("boundedJson(") ||
                    built.any { handed.startsWith(it) }
                "${file.name}: ${line.trim()}".takeIf { reference || !exempt }
            }
        }.toList()
        assertEquals(emptyList<String>(), unbounded)
    }
}
