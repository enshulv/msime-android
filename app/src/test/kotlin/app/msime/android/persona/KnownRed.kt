/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.persona

const val DAILY_SEED = 20261225L
const val MIXED_MESSAGE = "发我一个link吧"

data class KnownRed(
    val persona: String,
    val model: String,
    val seed: Long,
    val input: String,
    val kind: String,
    val reason: String
) {
    companion object {
        val ALL = emptyList<KnownRed>()
    }
}

class Verdict(val failed: List<Record>, val outdated: List<KnownRed>)

fun judgeRound(known: List<KnownRed>, plan: Plan, model: String, records: List<Record>): Verdict {
    val here = known.filter { it.persona == plan.persona && it.model == model && it.seed == plan.seed }
    val hit = HashSet<KnownRed>()
    records.forEach { record ->
        record.issues.forEach { issue ->
            val entry = here.firstOrNull { it.input == record.message.expect && it.kind == issue.getString("kind") }
            if (entry != null) {
                hit.add(entry)
                issue.put("known", entry.reason)
            }
        }
    }
    val typed = records.map { it.message.expect }.toSet()
    val planned = plan.messages.map { it.expect }.toSet()
    return Verdict(
        records.filter { record ->
            record.issues.any { !it.has("known") && it.getString("kind") != "not-selectable" }
        },
        here.filter { it !in hit && (it.input in typed || it.input !in planned) }
    )
}
