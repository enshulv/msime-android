/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import app.msime.android.data.dataExecutor

class LazyPreview(private val load: () -> Drawable?) : Drawable() {
    private var asked = false
    var shown: Drawable? = null
        private set

    override fun draw(canvas: Canvas) {
        shown?.let {
            it.bounds = bounds
            it.draw(canvas)
        }
        if (asked) return
        asked = true
        val main = Handler(Looper.getMainLooper())
        dataExecutor.execute {
            val loaded = load() ?: return@execute
            main.post {
                shown = loaded
                invalidateSelf()
            }
        }
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
