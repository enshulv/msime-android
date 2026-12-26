/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.persona

import java.io.File
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class JudgeTest {
    @Test
    fun agreesWithTheDeviceDriverOnEveryVector() {
        val vectors = JSONArray(File("../tests/e2e/personas/judge_vectors.json").readText(Charsets.UTF_8))
        assertEquals(true, vectors.length() > 0)
        for (i in 0 until vectors.length()) {
            val vector = vectors.getJSONObject(i)
            val expected = vector.getString("expected")
            val actual = vector.getString("actual")
            val issues = vector.getJSONArray("issues")
            val wanted = List(issues.length()) {
                val issue = issues.getJSONObject(it)
                Difference(
                    issue.getString("kind"),
                    issue.getInt("at"),
                    issue.getString("expected"),
                    issue.getString("got")
                )
            }
            assertEquals("$expected / $actual", wanted, Judge.differences(expected, actual))
        }
    }
}
