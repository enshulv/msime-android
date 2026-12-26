/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.persona

import app.msime.android.editor.Editors
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val PERSONAS = listOf(
    "quanpin_chat",
    "nine_one_hand",
    "heavy_user",
    "wubi_short",
    "zhuyin_short",
    "k14_chat",
    "k18_chat",
    "english_chat",
    "mixed_chat"
)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h800dp-mdpi")
class PersonaFullTest {
    private fun listed(name: String): List<String> =
        System.getProperty("msime.persona.$name").orEmpty().split(',').filter { it.isNotBlank() }

    private fun seeds(): List<Long> = listed("seeds").flatMap { part ->
        val ends = part.split('-').map { it.trim().toLong() }
        (ends.first()..ends.last()).toList()
    }

    @Test
    fun everyMessageInEveryEditor() {
        val seeds = seeds()
        assumeTrue(seeds.isNotEmpty())
        val models = listed("models").ifEmpty { Editors.named.keys.toList() }
        val only = listed("only")
        val personas = listed("names").ifEmpty { PERSONAS }
        val failures = ArrayList<String>()
        for ((persona, seed) in personas.flatMap { name -> seeds.map { name to it } }) {
            val plan = Plan.generate(persona, seed)
            val messages = plan.messages.filter { only.isEmpty() || it.mid in only }
            for (model in models) {
                try {
                    typeDay(plan, model, messages)
                } catch (failure: AssertionError) {
                    failures.add(failure.message.orEmpty())
                }
            }
        }
        if (failures.isNotEmpty()) throw AssertionError(failures.joinToString("\n\n"))
    }
}
