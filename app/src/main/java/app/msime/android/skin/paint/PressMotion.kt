/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import app.msime.android.skin.PressAnimation

private const val PRESSED_SCALE = 0.94f
private const val PRESSED_DROP_DP = 1f
private val BOUNCE_SCALES = floatArrayOf(0.86f, 1.08f, 1f)
private const val LIFT_DP = 6f
private const val LIFT_GROWTH = 0.1f
private const val RIPPLE_SPREAD_DP = 10f
private const val GLOW_SPREAD_DP = 14f
private const val GLOW_ALPHA = 0.35f

data class KeyPose(val scale: Float = 1f, val dropDp: Float = 0f)

data class Halo(val spreadDp: Float, val alpha: Float, val filled: Boolean)

object PressMotion {
    const val PRESS_MS = 60L
    const val RELEASE_MS = 180L
    const val FLOURISH_MS = 400L

    fun press(sincePress: Long, sinceRelease: Long?): KeyPose {
        val depth = if (sinceRelease == null) {
            share(sincePress, PRESS_MS)
        } else {
            share(sincePress - sinceRelease, PRESS_MS) * (1f - eased(sinceRelease, RELEASE_MS))
        }
        return KeyPose(1f - (1f - PRESSED_SCALE) * depth, PRESSED_DROP_DP * depth)
    }

    fun flourish(kind: PressAnimation, elapsed: Long, from: Float): KeyPose {
        if (elapsed >= FLOURISH_MS) return KeyPose()
        val progress = eased(elapsed, FLOURISH_MS)
        return when (kind) {
            PressAnimation.BOUNCE -> KeyPose(along(floatArrayOf(from, *BOUNCE_SCALES), progress))

            PressAnimation.LIFT -> {
                val height = along(floatArrayOf(0f, 1f, 0f), progress)
                KeyPose(1f + LIFT_GROWTH * height, -LIFT_DP * height)
            }

            PressAnimation.NONE, PressAnimation.RIPPLE, PressAnimation.GLOW -> KeyPose()
        }
    }

    fun halo(kind: PressAnimation, elapsed: Long): Halo? {
        if (elapsed >= FLOURISH_MS) return null
        val progress = eased(elapsed, FLOURISH_MS)
        return when (kind) {
            PressAnimation.RIPPLE -> Halo(RIPPLE_SPREAD_DP * progress, 1f - progress, filled = false)
            PressAnimation.GLOW -> Halo(GLOW_SPREAD_DP * progress, GLOW_ALPHA * (1f - progress), filled = true)
            PressAnimation.NONE, PressAnimation.BOUNCE, PressAnimation.LIFT -> null
        }
    }

    private fun share(elapsed: Long, duration: Long): Float = (elapsed.toFloat() / duration).coerceIn(0f, 1f)

    private fun eased(elapsed: Long, duration: Long): Float {
        val left = 1f - share(elapsed, duration)
        return 1f - left * left
    }

    private fun along(stops: FloatArray, progress: Float): Float {
        val at = progress * (stops.size - 1)
        val index = at.toInt().coerceAtMost(stops.size - 2)
        return stops[index] + (stops[index + 1] - stops[index]) * (at - index)
    }
}
