/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import app.msime.android.R
import app.msime.android.keyboard.PreeditChip
import app.msime.android.skin.opaque
import app.msime.android.skin.paint.Backdrop
import app.msime.android.skin.paint.SkinPhotos
import app.msime.android.theme.ThemeManager

private const val LIGHT_SURFACE = 0.5

class SkinSurfaces {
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
        root.background = BottomPadding(root, plain)
        val bar = ThemeManager.keyboardPalette(context).barColor
        root.findViewById<PreeditChip>(R.id.preedit_chip).ground = ColorUtils.compositeColors(bar, plain)
        window?.let { navigationBar(it, plain) }
    }

    private fun navigationBar(window: Window, color: Int) {
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        @Suppress("DEPRECATION")
        window.navigationBarColor = color
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars =
            ColorUtils.calculateLuminance(color) > LIGHT_SURFACE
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
