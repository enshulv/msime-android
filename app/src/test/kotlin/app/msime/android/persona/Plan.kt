/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.persona

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

data class Action(
    val tap: String?,
    val swipe: String?,
    val emoji: String?,
    val pause: Long,
    val roll: Boolean = false,
    val up: Boolean = false,
    val hardware: Boolean = false
) {
    companion object {
        fun tap(key: String, pause: Long) = Action(key, null, null, pause)
    }
}

data class Step(val kind: String, val text: String, val keys: String, val actions: List<Action>)

data class Interruption(val type: String, val before: Int, val midComposition: Boolean)

data class Message(val mid: String, val expect: String, val steps: List<Step>, val interruption: Interruption?)

data class Plan(
    val persona: String,
    val seed: Long,
    val preferences: JSONObject,
    val firstPause: Long,
    val budget: Long,
    val limit: Long,
    val settle: Long,
    val messages: List<Message>,
    val preeditSpellsKeys: Boolean
) {
    companion object {
        private const val NOTICE_PAUSE = 70L

        fun generate(persona: String, seed: Long): Plan {
            val root = checkNotNull(File(checkNotNull(System.getProperty("user.dir"))).parentFile)
            val out = File(root, "app/build/persona/$persona/$seed")
            val python = if (checkNotNull(System.getProperty("os.name")).startsWith("Windows")) "python" else "python3"
            val script = File(root, "tests/e2e/personas/persona_run.py").path
            val command = listOf(python, "-B", script, persona, "--plan", "--seed", "$seed", "--out", out.path)
            val process = ProcessBuilder(command).redirectErrorStream(true).start()
            val said = process.inputStream.bufferedReader().readText()
            check(process.waitFor() == 0) { said }
            return parse(File(out, "plan.jsonl").readLines(Charsets.UTF_8))
        }

        fun parse(lines: List<String>): Plan {
            val header = JSONObject(lines.first())
            check(header.getString("format") == "msime-plan/1") { header.toString() }
            return Plan(
                header.getString("persona"),
                header.getLong("seed"),
                header.getJSONObject("prefs"),
                NOTICE_PAUSE,
                header.getLong("budget_ms"),
                header.getLong("limit_ms"),
                header.getLong("settle_ms"),
                lines.drop(1).filter { it.isNotBlank() }.map { message(JSONObject(it)) },
                header.optString("layout", "qwerty") == "qwerty" &&
                    header.getJSONObject("prefs").optInt("chinese_scheme", 0) == 0 &&
                    !header.getJSONObject("prefs").optBoolean("japanese_mode")
            )
        }

        private fun message(json: JSONObject) = Message(
            json.getString("mid"),
            json.getString("expect"),
            json.getJSONArray("steps").objects().map(::step),
            json.optJSONObject("interruption")?.let {
                Interruption(it.getString("type"), it.getInt("before"), it.getBoolean("mid_composition"))
            }
        )

        private fun step(json: JSONObject) = Step(
            json.getString("kind"),
            json.getString("text"),
            json.optString("keys"),
            json.getJSONArray("actions").objects().map {
                Action(
                    it.optString("tap").ifEmpty { null },
                    it.optString("swipe").ifEmpty { null },
                    it.optString("emoji").ifEmpty { null },
                    it.getLong("pause"),
                    it.optBoolean("roll"),
                    it.optBoolean("up"),
                    it.optBoolean("hw")
                )
            }
        )

        private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
    }
}
