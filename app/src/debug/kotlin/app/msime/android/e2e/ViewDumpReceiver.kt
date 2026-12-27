/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.e2e

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inspector.WindowInspector
import android.widget.TextView
import androidx.annotation.RequiresApi
import java.io.File

// 安卓 10 的 uiautomator 不列输入法窗口，界面一直在动时它也取不到树；这里从进程内写出同样的格式
@RequiresApi(Build.VERSION_CODES.Q)
class ViewDumpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val out = StringBuilder("<?xml version='1.0' encoding='UTF-8' ?><hierarchy>")
        val screen = screenOf(context)
        for (root in WindowInspector.getGlobalWindowViews()) write(context, root, screen, out)
        out.append("</hierarchy>")
        val temp = File(context.filesDir, "e2e_tree.tmp")
        temp.writeText(out.toString())
        temp.renameTo(File(context.filesDir, "e2e_tree.xml"))
    }

    // bounds 是整块与屏幕、与各层父视图（含滚动区）相交后露出的部分，整块另记在 full。
    // 不用 getLocalVisibleRect：它带着视图自身的滚动量，对话框按钮的横坐标会偏出屏幕几十万像素
    private fun write(context: Context, view: View, clip: Rect, out: StringBuilder) {
        if (!view.isShown) return
        val at = IntArray(2)
        view.getLocationOnScreen(at)
        val full = Rect(at[0], at[1], at[0] + view.width, at[1] + view.height)
        val visible = Rect(full)
        if (!visible.intersect(clip)) return
        val id = if (view.id == View.NO_ID) "" else runCatching { view.resources.getResourceName(view.id) }.getOrDefault("")
        out.append("<node")
        attribute(out, "class", view.accessibilityClassName.toString())
        attribute(out, "package", context.packageName)
        attribute(out, "resource-id", id)
        attribute(out, "text", (view as? TextView)?.text?.toString().orEmpty())
        attribute(out, "content-desc", view.contentDescription?.toString().orEmpty())
        attribute(out, "bounds", box(visible))
        attribute(out, "full", box(full))
        out.append('>')
        if (view is ViewGroup) for (i in 0 until view.childCount) write(context, view.getChildAt(i), visible, out)
        out.append("</node>")
    }

    private fun screenOf(context: Context): Rect {
        val windows = context.getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return windows.maximumWindowMetrics.bounds
        val size = Point()
        @Suppress("DEPRECATION")
        windows.defaultDisplay.getRealSize(size)
        return Rect(0, 0, size.x, size.y)
    }

    private fun box(rect: Rect) = "[${rect.left},${rect.top}][${rect.right},${rect.bottom}]"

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
