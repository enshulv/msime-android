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

class LazyPreview(private val load: (Int, Int) -> Drawable?) : Drawable() {
    @Volatile private var asked = 0

    @Volatile private var wanted = false
    var shown: Drawable? = null
        private set

    fun want(width: Int, height: Int) {
        if (wanted || width <= 0 || height <= 0) return
        wanted = true
        val request = ++asked
        val main = Handler(Looper.getMainLooper())
        dataExecutor.execute {
            if (!wanted || request != asked) return@execute
            val loaded = load(width, height) ?: return@execute
            main.post {
                if (!wanted || request != asked) return@post
                shown = loaded
                invalidateSelf()
            }
        }
    }

    fun release() {
        if (!wanted) return
        wanted = false
        shown = null
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        shown?.let {
            it.bounds = bounds
            it.draw(canvas)
        }
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
