/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View
import android.view.Window
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import app.msime.android.skin.opaque
import app.msime.android.skin.paint.Backdrop
import app.msime.android.skin.paint.SkinPhotos
import app.msime.android.theme.ThemeManager

class SkinSurfaces {
    private var plainNavigationBar: Int? = null

    fun apply(root: View, window: Window?) {
        val context = root.context
        val design = ThemeManager.keyboardSkin(context)
        SkinPhotos.keepOnly(design?.photo)
        val column: View = root.findViewById(R.id.panel_root)
        val frame: View = root.findViewById(R.id.one_handed_frame)
        val solid = design?.background?.opaque() ?: ThemeManager.releasedBackground(context)
        val plain = solid ?: ColorUtils.compositeColors(
            ThemeManager.keyboardPalette(context).keyboardColor,
            ContextCompat.getColor(context, R.color.kb_bg)
        )
        if (design == null) {
            column.setBackgroundColor(plain)
            frame.setBackgroundColor(plain)
        } else {
            column.background = null
            frame.background = Backdrop(design, context.resources.displayMetrics.density)
        }
        root.background = solid?.let { BottomPadding(root, it) }
        navigationBar(window, solid)
    }

    private fun navigationBar(window: Window?, solid: Int?) {
        val target = window ?: return
        @Suppress("DEPRECATION")
        if (solid != null) {
            if (plainNavigationBar == null) plainNavigationBar = target.navigationBarColor
            target.navigationBarColor = solid
        } else {
            plainNavigationBar?.let { target.navigationBarColor = it }
            plainNavigationBar = null
        }
    }
}

private class BottomPadding(private val view: View, color: Int) : Drawable() {
    private val paint = Paint().apply { this.color = color }

    override fun draw(canvas: Canvas) {
        val top = (bounds.bottom - view.paddingBottom).toFloat()
        canvas.drawRect(bounds.left.toFloat(), top, bounds.right.toFloat(), bounds.bottom.toFloat(), paint)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
