/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.theme

import android.view.View
import app.msime.android.skin.paint.SurfaceWindow

fun View.paintPanel(plain: Int) {
    if (ThemeManager.keyboardSkin(context) == null) setBackgroundColor(plain) else background = null
}

fun View.paintSurface(plain: Int) {
    val design = ThemeManager.keyboardSkin(context)
    if (design != null) return SurfaceWindow.cover(this, design)
    SurfaceWindow.uncover(this)
    setBackgroundColor(plain)
}
