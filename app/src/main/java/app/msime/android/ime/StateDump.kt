/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.pm.ApplicationInfo
import android.view.View
import app.msime.android.R
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.PreeditChip
import app.msime.android.privacy.PrivacyGate
import java.io.PrintWriter
import org.json.JSONArray
import org.json.JSONObject

private const val PREFIX = "MSIME-DUMP "

class StateDump(private val application: ApplicationInfo, private val privacy: PrivacyGate, private val root: View?) {
    fun write(out: PrintWriter) {
        if (application.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        out.println(PREFIX + stateOf(root.takeIf { privacy.showsContent }))
    }

    private fun stateOf(root: View?): JSONObject {
        val strip = root?.findViewById<CandidateView>(R.id.candidate_view)?.takeIf { it.visibility == View.VISIBLE }
        val chip = root?.findViewById<PreeditChip>(R.id.preedit_chip)?.takeIf { it.visibility == View.VISIBLE }
        return JSONObject()
            .put("preedit", chip?.getText().orEmpty())
            .put("candidates", JSONArray(strip?.shownLabels.orEmpty()))
            .put("highlight", strip?.shownHighlight ?: -1)
            .put("page", strip?.page ?: 0)
    }
}
