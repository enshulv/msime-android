/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.persona

import org.json.JSONObject

data class Difference(val kind: String, val at: Int, val expected: String, val got: String) {
    fun json(): JSONObject = JSONObject().put("kind", kind).put("at", at).put("expected", expected).put("got", got)
}

object Judge {
    fun differences(expected: String, actual: String): List<Difference> {
        val want = points(expected)
        val have = points(actual)
        val cost = Array(want.size + 1) { i -> IntArray(have.size + 1) { j -> if (i == 0 || j == 0) i + j else 0 } }
        fun swapped(i: Int, j: Int) = i > 1 && j > 1 && want[i - 1] == have[j - 2] &&
            want[i - 2] == have[j - 1] && want[i - 1] != want[i - 2]
        fun replaced(i: Int, j: Int) = if (want[i - 1] == have[j - 1]) 0 else 1
        for (i in 1..want.size) {
            for (j in 1..have.size) {
                cost[i][j] = minOf(cost[i - 1][j] + 1, cost[i][j - 1] + 1, cost[i - 1][j - 1] + replaced(i, j))
                if (swapped(i, j)) cost[i][j] = minOf(cost[i][j], cost[i - 2][j - 2] + 1)
            }
        }
        val found = ArrayList<Difference>()
        var i = want.size
        var j = have.size
        while (i > 0 || j > 0) {
            if (swapped(i, j) && cost[i][j] == cost[i - 2][j - 2] + 1) {
                val before = want[i - 2] + want[i - 1]
                found.add(Difference("swapped", i - 2, before, have[j - 2] + have[j - 1]))
                i -= 2
                j -= 2
            } else if (i > 0 && j > 0 && cost[i][j] == cost[i - 1][j - 1] + replaced(i, j)) {
                if (want[i - 1] != have[j - 1]) found.add(Difference("wrong", i - 1, want[i - 1], have[j - 1]))
                i--
                j--
            } else if (i > 0 && cost[i][j] == cost[i - 1][j] + 1) {
                found.add(Difference("missing", i - 1, want[i - 1], ""))
                i--
            } else {
                found.add(Difference("extra", i, "", have[j - 1]))
                j--
            }
        }
        return found.reversed()
    }

    private fun points(text: String): List<String> = text.codePoints().toArray().map { String(Character.toChars(it)) }
}
