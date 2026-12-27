/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewTreeObserver
import app.msime.android.skin.SkinDesign

class SurfaceWindow private constructor(private val view: View, design: SkinDesign) :
    Drawable(),
    Drawable.Callback,
    View.OnAttachStateChangeListener {
    private val surface = Backdrop(design, view.resources.displayMetrics.density)

    private var drawnAt = Rect()

    private val follow = ViewTreeObserver.OnPreDrawListener {
        if (place() != drawnAt) invalidateSelf()
        true
    }

    init {
        surface.callback = this
    }

    override fun draw(canvas: Canvas) {
        val place = place()
        drawnAt = place
        val saved = canvas.save()
        canvas.clipRect(bounds)
        canvas.translate(-place.left.toFloat(), -place.top.toFloat())
        surface.setBounds(0, 0, place.width(), place.height())
        surface.draw(canvas)
        canvas.restoreToCount(saved)
    }

    private fun place(): Rect {
        var left = 0
        var top = 0
        var current = view
        var host = current.parent as? View
        while (host != null) {
            left += current.left - host.scrollX
            top += current.top - host.scrollY
            if (host.background is Backdrop) return Rect(left, top, left + host.width, top + host.height)
            current = host
            host = current.parent as? View
        }
        return Rect(0, 0, view.width, view.height)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE

    override fun invalidateDrawable(who: Drawable) = invalidateSelf()

    override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) = scheduleSelf(what, `when`)

    override fun unscheduleDrawable(who: Drawable, what: Runnable) = unscheduleSelf(what)

    override fun onViewAttachedToWindow(attached: View) = attached.viewTreeObserver.addOnPreDrawListener(follow)

    override fun onViewDetachedFromWindow(detached: View) = detached.viewTreeObserver.removeOnPreDrawListener(follow)

    companion object {
        fun cover(view: View, design: SkinDesign) {
            uncover(view)
            val window = SurfaceWindow(view, design)
            view.background = window
            view.addOnAttachStateChangeListener(window)
            if (view.isAttachedToWindow) window.onViewAttachedToWindow(view)
        }

        fun uncover(view: View) {
            val window = view.background as? SurfaceWindow ?: return
            view.removeOnAttachStateChangeListener(window)
            if (view.isAttachedToWindow) window.onViewDetachedFromWindow(view)
            view.background = null
        }
    }
}
