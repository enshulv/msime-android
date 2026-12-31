/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

class ToolbarRules(val factory: List<String>, val capacity: Int)

class ToolbarOrder private constructor(val tools: List<ToolbarTool>, private val rules: ToolbarRules) {
    val ids: List<String> get() = tools.map { it.id }

    val full: Boolean get() = tools.size >= rules.capacity

    fun toggle(tool: ToolbarTool): ToolbarOrder? = when {
        tool in tools -> ToolbarOrder(tools - tool, rules)
        full -> null
        else -> ToolbarOrder(tools + tool, rules)
    }

    fun move(tool: ToolbarTool, index: Int): ToolbarOrder {
        if (tool !in tools) return this
        val moved = (tools - tool).toMutableList()
        moved.add(index.coerceIn(0, moved.size), tool)
        return ToolbarOrder(moved, rules)
    }

    fun restored(): ToolbarOrder = of(rules.factory, rules)

    companion object {
        fun of(ids: List<String>, rules: ToolbarRules): ToolbarOrder = ToolbarOrder(
            ids.mapNotNull(ToolbarTool::of).filter {
                it in ToolbarTool.arrangeable
            }.distinct().take(rules.capacity),
            rules
        )
    }
}
