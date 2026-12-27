/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.persona

import app.msime.android.core.AssetInstaller
import app.msime.android.editor.Editors
import app.msime.android.service.application
import java.io.File
import org.json.JSONArray

private const val SHOWN_FAILURES = 10
private const val SHOWN_CALLS = 40

fun typeDay(plan: Plan, model: String, messages: List<Message>) {
    AssetInstaller.userDataDir(application).deleteRecursively()
    val typist = Typist(plan, Editors.named.getValue(model)())
    val records = try {
        messages.map { typist.type(it) }
    } finally {
        typist.close()
    }
    val verdict = judgeRound(KnownRed.ALL, plan, model, records)
    val report = File("build/persona/${plan.persona}/${plan.seed}/$model.json")
    report.parentFile?.mkdirs()
    report.writeText(JSONArray(records.map { it.json(plan, model) }).toString(1), Charsets.UTF_8)
    val failed = verdict.failed
    val outdated = verdict.outdated.joinToString("") {
        "fixed, delete this registration: persona=${it.persona} model=${it.model} seed=${it.seed} " +
            "input=${it.input} kind=${it.kind} reason=${it.reason}\n"
    }
    if (failed.isEmpty()) {
        if (outdated.isNotEmpty()) throw AssertionError(outdated)
        return
    }
    val told = failed.take(SHOWN_FAILURES).joinToString("\n") { record ->
        "persona=${plan.persona} model=$model seed=${plan.seed} mid=${record.message.mid} " +
            "expect=${record.message.expect} sent=${record.sent} issues=${record.issues}\n  " +
            Record.replay(plan.persona, plan.seed, model, record.message.mid)
    } + "\nfirst calls of ${failed.first().message.mid}:\n" + failed.first().calls.take(SHOWN_CALLS).joinToString("\n")
    throw AssertionError("$outdated${failed.size} of ${records.size} messages failed, full report $report\n$told")
}
