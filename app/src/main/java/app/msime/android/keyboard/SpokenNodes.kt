/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import java.util.concurrent.atomic.AtomicInteger

private val issued = AtomicInteger()

class SpokenNode(
    val bounds: RectF,
    val name: String,
    val click: () -> Unit,
    val longClick: (() -> Unit)? = null,
    val longClickName: String? = null,
    val selected: Boolean = false,
    val actions: List<Pair<String, () -> Unit>> = emptyList(),
    val content: Any = name
)

class SpokenNodes(private val host: View, private val nodes: () -> List<SpokenNode>) : AccessibilityNodeProvider() {
    private var focused = NONE
    private var hovered = NONE
    private var ids = emptyMap<Pair<Any, Int>, Int>()
    private var announced = emptyList<Int>()

    private val manager get() = host.context.getSystemService(AccessibilityManager::class.java)

    private fun numbered(): Map<Int, SpokenNode> {
        val seen = HashMap<Any, Int>()
        val kept = HashMap<Pair<Any, Int>, Int>()
        val current = LinkedHashMap<Int, SpokenNode>()
        for (node in nodes()) {
            val content = node.content to (seen[node.content] ?: 0).also { seen[node.content] = it + 1 }
            val id = ids[content] ?: issued.getAndIncrement()
            kept[content] = id
            current[id] = node
        }
        ids = kept
        return current
    }

    override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? {
        val current = numbered()
        if (virtualViewId == HOST_VIEW_ID) {
            @Suppress("DEPRECATION")
            val info = AccessibilityNodeInfo.obtain(host)
            host.onInitializeAccessibilityNodeInfo(info)
            current.keys.forEach { info.addChild(host, it) }
            return info
        }
        val node = current[virtualViewId] ?: return null

        @Suppress("DEPRECATION")
        val info = AccessibilityNodeInfo.obtain(host, virtualViewId)
        info.packageName = host.context.packageName
        info.className = BUTTON_CLASS
        info.setParent(host)
        info.contentDescription = node.name
        info.isEnabled = true
        info.isVisibleToUser = host.isShown
        info.isSelected = node.selected
        info.isAccessibilityFocused = focused == virtualViewId
        val inParent = Rect().also { node.bounds.roundOut(it) }
        @Suppress("DEPRECATION")
        info.setBoundsInParent(inParent)
        val origin = IntArray(2).also(host::getLocationOnScreen)
        info.setBoundsInScreen(Rect(inParent).apply { offset(origin[0], origin[1]) })
        info.isClickable = true
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
        if (node.longClick != null) {
            info.isLongClickable = true
            info.addAction(
                AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, node.longClickName)
            )
        }
        node.actions.forEachIndexed { index, (label, _) ->
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(FIRST_CUSTOM_ACTION + index, label))
        }
        info.addAction(
            if (focused == virtualViewId) {
                AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS
            } else {
                AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS
            }
        )
        return info
    }

    override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
        if (virtualViewId == HOST_VIEW_ID) return host.performAccessibilityAction(action, arguments)
        val node = numbered()[virtualViewId] ?: return false
        when (action) {
            AccessibilityNodeInfo.ACTION_CLICK -> {
                node.click()
                send(virtualViewId, AccessibilityEvent.TYPE_VIEW_CLICKED)
            }

            AccessibilityNodeInfo.ACTION_LONG_CLICK -> (node.longClick ?: return false)()

            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                focused = virtualViewId
                send(virtualViewId, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
                host.invalidate()
            }

            AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> {
                focused = NONE
                send(virtualViewId, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
                host.invalidate()
            }

            else -> (node.actions.getOrNull(action - FIRST_CUSTOM_ACTION)?.second ?: return false)()
        }
        return true
    }

    fun hover(event: MotionEvent): Boolean {
        if (manager?.isTouchExplorationEnabled != true) return false
        val under = if (event.actionMasked == MotionEvent.ACTION_HOVER_EXIT) {
            NONE
        } else {
            numbered().entries.firstOrNull { it.value.bounds.contains(event.x, event.y) }?.key ?: NONE
        }
        if (under != hovered) {
            send(under, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER)
            send(hovered, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
            hovered = under
        }
        return true
    }

    fun changed() {
        if (manager?.isEnabled != true) return
        val current = numbered()
        announced = current.keys.toList()
        if (focused != NONE && focused !in current) {
            send(focused, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
            focused = NONE
            host.invalidate()
        }
        if (hovered !in current) hovered = NONE

        @Suppress("DEPRECATION")
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        event.contentChangeTypes = AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
        event.setSource(host)
        host.parent?.requestSendAccessibilityEvent(host, event)
    }

    fun drawn() {
        if (manager?.isEnabled == true && numbered().keys.toList() != announced) changed()
    }

    private fun send(id: Int, type: Int) {
        if (id == NONE || manager?.isEnabled != true) return

        @Suppress("DEPRECATION")
        val event = AccessibilityEvent.obtain(type)
        event.packageName = host.context.packageName
        event.className = BUTTON_CLASS
        event.contentDescription = numbered()[id]?.name
        event.setSource(host, id)
        host.parent?.requestSendAccessibilityEvent(host, event)
    }

    private companion object {
        const val NONE = -1
        const val BUTTON_CLASS = "android.widget.Button"
        const val FIRST_CUSTOM_ACTION = 0x01000000
    }
}
