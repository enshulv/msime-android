/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import app.msime.android.skin.PressAnimation
import app.msime.android.skin.paint.Halo
import app.msime.android.skin.paint.KeyPose
import app.msime.android.skin.paint.PressMotion

internal class KeyMotions {
    private class Motion(
        val key: KeyboardLayouts.Key,
        val pressedAt: Long,
        val animated: Boolean,
        val fromScale: Float
    ) {
        var releasedAt: Long? = null

        fun flourishing(now: Long) = animated && now - pressedAt < PressMotion.FLOURISH_MS

        fun rising(now: Long) = releasedAt?.let { animated && now - it < PressMotion.RELEASE_MS } == true

        fun sinking(now: Long) = animated && releasedAt == null && now - pressedAt < PressMotion.PRESS_MS

        fun finished(now: Long) = releasedAt != null && !flourishing(now) && !rising(now)

        fun press(now: Long): KeyPose {
            val released = releasedAt
            if (animated) return PressMotion.press(now - pressedAt, released?.let { now - it })
            return if (released == null) PressMotion.press(PressMotion.PRESS_MS, null) else KeyPose()
        }

        fun pose(now: Long, kind: PressAnimation): KeyPose {
            val held = press(now)
            if (!animated) return held
            val flourish = PressMotion.flourish(kind, now - pressedAt, fromScale)
            return KeyPose(held.scale * flourish.scale, held.dropDp + flourish.dropDp)
        }
    }

    private val running = mutableListOf<Motion>()

    fun press(key: KeyboardLayouts.Key, now: Long, animated: Boolean) {
        val earlier = running.firstOrNull { it.key === key }
        val scale = earlier?.pose(now, PressAnimation.BOUNCE)?.scale ?: 1f
        running.removeAll { it.key === key || it.finished(now) }
        running.add(Motion(key, now, animated, scale))
    }

    fun release(key: KeyboardLayouts.Key, now: Long) {
        running.firstOrNull { it.key === key && it.releasedAt == null }?.releasedAt = now
    }

    fun pose(key: KeyboardLayouts.Key, now: Long, kind: PressAnimation): KeyPose =
        running.firstOrNull { it.key === key }?.pose(now, kind) ?: KeyPose()

    fun halos(now: Long, kind: PressAnimation): List<Pair<KeyboardLayouts.Key, Halo>> {
        if (running.isEmpty()) return emptyList()
        return running.filter { it.animated }.mapNotNull { motion ->
            PressMotion.halo(kind, now - motion.pressedAt)?.let { motion.key to it }
        }
    }

    fun moving(now: Long, kind: PressAnimation): Boolean = running.any {
        it.sinking(now) || it.rising(now) || (kind != PressAnimation.NONE && it.flourishing(now))
    }

    fun clear() = running.clear()
}
