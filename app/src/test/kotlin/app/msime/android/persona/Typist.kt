/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.persona

import android.content.pm.ApplicationInfo
import android.view.KeyEvent
import app.msime.android.editor.EditorModel
import app.msime.android.service.ServiceHarness
import app.msime.android.service.settingsPreferences
import java.io.FileDescriptor
import java.io.PrintWriter
import java.io.StringWriter
import org.json.JSONArray
import org.json.JSONObject

private const val PICKS = 5
private const val PAGES = 5
private const val POLL = 50L

private val ASCII_MARKS = mapOf(
    '\uFF0C' to ',',
    '\u3002' to '.',
    '\uFF1F' to '?',
    '\uFF01' to '!',
    '\uFF1A' to ':',
    '\uFF1B' to ';',
    '\uFF08' to '(',
    '\uFF09' to ')'
)

private fun ascii(text: String) = String(CharArray(text.length) { ASCII_MARKS[text[it]] ?: text[it] })

private fun Message.withAsciiMarks() = copy(
    expect = ascii(expect),
    steps = steps.map { step ->
        step.copy(text = ascii(step.text), actions = step.actions.map { it.copy(emoji = it.emoji?.let(::ascii)) })
    }
)

private fun Message.onOneLine(): Message {
    val kept = steps.filter { it.kind != "newline" }
    val moved = interruption?.let { it.copy(before = steps.take(it.before).count { step -> step.kind != "newline" }) }
    return copy(expect = expect.replace("\n", ""), steps = kept, interruption = moved)
}

private class Shown(val preedit: String, val candidates: List<String>, val highlight: Int, val page: Int)

class Record(val message: Message) {
    var keys = 0
    var words = 0
    var firstHits = 0
    var shown = 0
    var step = 0
    var after: String? = null
    var sent: String? = null
    var calls = emptyList<String>()
    val issues = ArrayList<JSONObject>()
    val missed = ArrayList<String>()

    fun add(found: List<Difference>) {
        found.forEach { difference ->
            val issue = difference.json().put("step", step)
            after?.let { issue.put("after", it) }
            issues.add(issue)
        }
    }

    fun add(kind: String, at: Int, expected: String, got: String) = add(listOf(Difference(kind, at, expected, got)))

    fun json(plan: Plan, model: String): JSONObject = JSONObject()
        .put("mid", message.mid)
        .put("driver", "unit")
        .put("editor", model)
        .put("persona", plan.persona)
        .put("seed", plan.seed)
        .put("chars", message.expect.codePointCount(0, message.expect.length))
        .put("keys", keys)
        .put("words", words)
        .put("first_hits", firstHits)
        .put("shown", shown)
        .put("issues", JSONArray(issues))
        .put("missed", JSONArray(missed))
        .put("sent", sent)
        .put("calls", JSONArray(if (issues.isEmpty()) emptyList() else calls))
        .put("replay", replay(plan.persona, plan.seed, model, message.mid))

    companion object {
        fun replay(persona: String, seed: Long, model: String, mid: String) =
            "bash gradlew testDebugUnitTest --tests app.msime.android.persona.PersonaFullTest " +
                "-PpersonaNames=$persona -PpersonaSeeds=$seed -PpersonaModels=$model -PpersonaOnly=$mid"
    }
}

class Typist(private val plan: Plan, private val editor: EditorModel) {
    private var keyboard = open()
    private val fingers = Fingers { keyboard.keyboardView }

    private fun open(): ServiceHarness {
        val edit = settingsPreferences().edit().clear()
        plan.preferences.keys().forEach { key ->
            when (val value = plan.preferences.get(key)) {
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                else -> edit.putString(key, value.toString())
            }
        }
        edit.commit()
        return ServiceHarness(editor).also {
            val info = it.service.applicationInfo
            info.flags = info.flags or ApplicationInfo.FLAG_DEBUGGABLE
        }
    }

    fun close() = keyboard.service.onDestroy()

    fun type(planned: Message): Record {
        val marked = if (editor.keepsAsciiMarks) planned.withAsciiMarks() else planned
        val message = if (editor.keepsLineBreaks) marked else marked.onOneLine()
        val record = Record(message)
        val from = editor.journal.size
        try {
            write(message, record)
        } catch (failure: Exception) {
            record.add("crash", 0, "", failure.stackTraceToString().take(FAILURE_LENGTH))
        }
        record.calls = editor.journal.drop(from)
        return record
    }

    private fun write(message: Message, record: Record) {
        editor.clearByApp()
        editor.settle()
        val sentBefore = editor.sent.size
        var base = ""
        message.steps.forEachIndexed { number, step ->
            record.step = number
            val interruption = message.interruption?.takeIf { it.before == number }
            if (interruption != null) {
                base = interrupt(interruption, step, base, record)
                if (interruption.type == "app_clear") {
                    message.steps.take(number).forEach { base = perform(it, base, record) }
                }
            }
            base = perform(step, base, record)
            if (step.kind == "newline" && editor.sent.size != sentBefore) {
                record.add("missent", 0, "", editor.sent[sentBefore])
                return
            }
        }
        if (editor.sent.size != sentBefore) record.add("missent", 0, "", editor.sent[sentBefore])
        editor.send()
        editor.advance(plan.settle)
        val sent = editor.sent.drop(sentBefore)
        record.sent = sent.lastOrNull()
        if (sent != listOf(message.expect)) {
            val found = Judge.differences(message.expect, sent.lastOrNull().orEmpty())
            if (found.isEmpty()) {
                record.add("missent", 0, message.expect, sent.toString())
            } else {
                record.add(found)
            }
        }
    }

    private fun interrupt(interruption: Interruption, step: Step, base: String, record: Record): String {
        var half = ""
        if (interruption.midComposition && step.kind == "chinese") {
            half = step.keys.take(maxOf(1, step.keys.length / 2))
            act(typed(half))
            editor.settle()
            if (editor.tellsTheKeyboard) half = editor.beforeCursor.removePrefix(base)
        }
        when (interruption.type) {
            "app_clear" -> editor.clearByApp()

            "rotate" -> {
                keyboard.service.onFinishInputView(false)
                keyboard.service.onStartInput(editor.info, true)
                keyboard.service.onStartInputView(editor.info, true)
            }

            "kill" -> {
                keyboard.service.onDestroy()
                editor.connection.finishComposingText()
                editor.settle()
                keyboard = open()
            }

            else -> {
                keyboard.service.onFinishInputView(true)
                keyboard.service.onFinishInput()
                keyboard.service.onStartInput(editor.info, false)
                keyboard.service.onStartInputView(editor.info, false)
            }
        }
        editor.settle()
        record.after = interruption.type
        val text = editor.beforeCursor
        val allowed = if (interruption.type == "app_clear") "" else base
        val plain = bare(text)
        val kept = if (interruption.type == "app_clear") "" else half
        val accepted = listOf(allowed, allowed + kept).map(::bare)
        if (plain !in accepted) record.add(Judge.differences(allowed, text))
        val extra = maxOf(0, text.codePointCount(0, text.length) - allowed.codePointCount(0, allowed.length))
        val unnoticed = interruption.type == "app_clear" && !editor.tellsTheKeyboard
        val leftover = if (unnoticed) view()?.preedit.orEmpty().count { it.isLetter() } else 0
        val presses = leftover + extra + if (editor.offered.isEmpty()) 0 else 1
        act(List(presses) { Action.tap("delete", plan.firstPause) })
        return allowed
    }

    private fun bare(text: String) = text.replace(" ", "").replace("'", "")

    private fun perform(step: Step, base: String, record: Record): String {
        val expected = base + step.text
        val chinese = step.kind == "chinese"
        record.keys += step.actions.sumOf { if (it.emoji != null) EMOJI_KEYS else 1 }
        var promised: Shown? = null
        if (chinese) {
            record.words++
            act(step.actions.dropLast(1))
            promised = view()
            expectEveryKey(step, promised, record)
            if (promised != null && promised.page > 0) record.add("stale-page", base.length, "0", "${promised.page}")
            act(step.actions.takeLast(1))
        } else {
            act(step.actions)
        }
        val (text, late) = watch(expected)
        val wrong = text != expected
        if (chinese) {
            if (step.actions.last().tap in COMMITTING) asShown(promised, promised?.highlight ?: -1, base, text, record)
            if (wrong) return choose(step, base, text, record)
            record.firstHits++
        }
        if (wrong) record.add(Judge.differences(expected, text))
        record.add(late)
        return text
    }

    private fun expectEveryKey(step: Step, shown: Shown?, record: Record) {
        if (!plan.preeditSpellsKeys || step.actions.last().tap !in COMMITTING) return
        val spelled = shown?.preedit.orEmpty().filter { it.isLetter() }.lowercase()
        if (spelled.isEmpty() || spelled == step.keys) return
        val rolled = step.actions.any { it.roll }
        record.add("lost-key", 0, step.keys, spelled)
        record.issues.last().put("rolled", rolled)
    }

    private fun watch(expected: String): Pair<String, List<Difference>> {
        var waited = 0L
        while (editor.beforeCursor != expected && waited < plan.limit) {
            editor.advance(POLL)
            waited += POLL
        }
        if (editor.beforeCursor != expected) return editor.beforeCursor to emptyList()
        val issues = ArrayList<Difference>()
        if (waited > plan.budget) issues.add(Difference("late", expected.length, expected, "$waited ms"))
        editor.advance(plan.settle)
        if (editor.beforeCursor != expected) issues.add(Difference("changed-later", 0, expected, editor.beforeCursor))
        return editor.beforeCursor to issues
    }

    private fun asShown(shown: Shown?, index: Int, base: String, text: String, record: Record) {
        val candidate = shown?.candidates?.getOrNull(index) ?: return
        record.shown++
        if (!text.startsWith(base + candidate.trimEnd('*'))) {
            record.add("shown-differs", base.length, candidate, text.drop(base.length))
        }
    }

    private fun choose(step: Step, base: String, first: String, record: Record): String {
        var committed = first
        for (index in 1..PICKS) {
            if (!committed.startsWith(base)) {
                record.add(Judge.differences(base + step.text, committed))
                return committed
            }
            val added = committed.codePointCount(base.length, committed.length)
            act(List(added) { Action.tap("delete", plan.firstPause) })
            act(typed(step.keys))
            while (keyboard.candidateStrip.page > 0) keyboard.candidateStrip.prevPage()
            var shown = view()
            var found = -1
            for (page in 0 until PAGES) {
                found = shown?.candidates?.indexOfFirst { it.trimEnd('*') == step.text } ?: -1
                if (found >= 0 || shown == null) break
                keyboard.candidateStrip.nextPage()
                record.keys++
                shown = view()
            }
            if (found < 0) {
                act(List(step.keys.length) { Action.tap("delete", plan.firstPause) })
                committed = first
                break
            }
            val strip = keyboard.candidateStrip
            if (index ==
                1
            ) {
                record.missed.add("${step.keys} ${step.text} ${strip.pages.startOf(strip.page) + found + 1}")
            }
            keyboard.keys.onCandidateSelected(strip.pages.startOf(strip.page) + found)
            record.keys += added + step.keys.length + 1
            val (text, late) = watch(base + step.text)
            committed = text
            asShown(shown, found, base, committed, record)
            if (committed == base + step.text) {
                record.add(late.filter { it.kind != "late" })
                return committed
            }
        }
        record.add("not-selectable", base.length, step.text, committed.drop(base.length))
        keyboard.input.commit(step.text)
        editor.settle()
        return base + step.text
    }

    private fun act(actions: List<Action>) {
        var index = 0
        while (index < actions.size) {
            val action = actions[index]
            editor.advance(action.pause)
            val tap = action.tap
            val next = actions.getOrNull(index + 1)
            when {
                action.emoji != null -> keyboard.input.commit(action.emoji)

                action.swipe != null -> fingers.swipe(action.swipe, action.up)

                tap != null && action.hardware -> press(tap)

                tap != null && action.roll && next?.tap != null -> {
                    fingers.overlap(tap, next.tap) { editor.advance(next.pause) }
                    index++
                }

                tap != null -> fingers.tap(tap)
            }
            index++
        }
    }

    private fun press(key: String) {
        val shifted = SHIFTED[key]
        if (shifted != null) {
            editor.shifted(shifted)
            return
        }
        val name = HARDWARE_NAMES[key] ?: key.uppercase()
        val code = KeyEvent.keyCodeFromString("KEYCODE_$name")
        check(code != KeyEvent.KEYCODE_UNKNOWN) { "no hardware key for $key" }
        editor.hardware(code)
    }

    private fun typed(keys: String) =
        keys.map { Action.tap(if (it == FIRST_TONE) "space" else it.toString(), plan.firstPause) }

    private fun view(): Shown? {
        val written = StringWriter()
        PrintWriter(written).use { keyboard.service.dump(FileDescriptor(), it, emptyArray()) }
        val line = written.toString().lines().singleOrNull { it.startsWith(DUMP) } ?: return null
        val state = JSONObject(line.removePrefix(DUMP))
        val listed = state.getJSONArray("candidates")
        val words = List(listed.length()) { listed.getString(it) }
        return Shown(state.getString("preedit"), words, state.getInt("highlight"), state.getInt("page"))
    }

    private companion object {
        const val DUMP = "MSIME-DUMP "
        val COMMITTING = setOf("space", "enter")
        const val FIRST_TONE = '\u2420'
        val HARDWARE_NAMES = mapOf(
            "delete" to "DEL",
            "," to "COMMA",
            "\uFF0C" to "COMMA",
            "." to "PERIOD",
            "\u3002" to "PERIOD"
        )
        val SHIFTED = mapOf("\uFF08" to KeyEvent.KEYCODE_9, "\uFF09" to KeyEvent.KEYCODE_0)
        const val EMOJI_KEYS = 3
        const val FAILURE_LENGTH = 500
    }
}
