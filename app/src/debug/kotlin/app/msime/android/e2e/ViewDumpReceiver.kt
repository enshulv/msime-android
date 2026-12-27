/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.e2e

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.widget.TextView
import androidx.annotation.RequiresApi
import java.io.File

// 安卓 10 的 uiautomator 不列输入法窗口，界面一直在动时它也取不到树；这里从进程内写出同样的格式
@RequiresApi(Build.VERSION_CODES.Q)
class ViewDumpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val out = StringBuilder("<?xml version='1.0' encoding='UTF-8' ?><hierarchy>")
        for (root in WindowInspector.getGlobalWindowViews()) write(context, root, out)
        out.append("</hierarchy>")
        val temp = File(context.filesDir, "e2e_tree.tmp")
        temp.writeText(out.toString())
        temp.renameTo(File(context.filesDir, "e2e_tree.xml"))
    }

    private fun write(context: Context, view: View, out: StringBuilder) {
        if (!view.isShown) return
        val at = IntArray(2)
        view.getLocationOnScreen(at)
        val shown = Rect()
        if (!view.getLocalVisibleRect(shown)) return
        val id = if (view.id == View.NO_ID) "" else runCatching { view.resources.getResourceName(view.id) }.getOrDefault("")
        out.append("<node")
        attribute(out, "class", view.accessibilityClassName.toString())
        attribute(out, "package", context.packageName)
        attribute(out, "resource-id", id)
        attribute(out, "text", (view as? TextView)?.text?.toString().orEmpty())
        attribute(out, "content-desc", view.contentDescription?.toString().orEmpty())
        // 同 uiautomator：bounds 是露在外面的部分；整块的范围另记在 full
        attribute(out, "bounds", box(at, shown.left, shown.top, shown.right, shown.bottom))
        attribute(out, "full", box(at, 0, 0, view.width, view.height))
        out.append('>')
        if (view is ViewGroup) for (i in 0 until view.childCount) write(context, view.getChildAt(i), out)
        out.append("</node>")
    }

    private fun box(at: IntArray, left: Int, top: Int, right: Int, bottom: Int) =
        "[${at[0] + left},${at[1] + top}][${at[0] + right},${at[1] + bottom}]"

    private fun attribute(out: StringBuilder, name: String, value: String) {
        out.append(' ').append(name).append("=\"")
        for (c in value) {
            when {
                c == '&' -> out.append("&amp;")
                c == '<' -> out.append("&lt;")
                c == '"' -> out.append("&quot;")
                c < ' ' -> out.append(' ')
                else -> out.append(c)
            }
        }
        out.append('"')
    }
}
