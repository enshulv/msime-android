/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.IBinder
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.settings.SettingsStore
import app.msime.android.theme.ThemeManager
import kotlin.math.roundToInt

private const val WIDTH_DP = 272f
private const val EDGE_DP = 24f
private const val RADIUS_DP = 24f
private const val ROW_DP = 50f
private const val CHECK_DP = 20f
private const val DIM = 0.32f
private const val LEAST_CONTRAST = 4.5
private const val RIPPLE_ALPHA = 0x1F
private const val DETAIL_ALPHA = 0xA6

private val LANGUAGES = linkedMapOf(
    MsimeEngine.MODE_CHINESE to R.string.language_chinese,
    MsimeEngine.MODE_JAPANESE to R.string.language_japanese,
    MsimeEngine.MODE_ENGLISH to R.string.language_english
)

class LanguagePicker(private val context: Context, private val token: () -> IBinder?) {
    private var dialog: Dialog? = null

    fun show(current: Int, choose: (Int) -> Unit) {
        dismiss()
        val owner = token() ?: return
        dialog = Dialog(context).also {
            it.requestWindowFeature(Window.FEATURE_NO_TITLE)
            it.setContentView(centred(card(current, choose)))
            it.window?.let { window -> place(window, owner) }
            it.show()
        }
    }

    fun dismiss(): Boolean {
        val open = dialog?.isShowing == true
        dialog?.dismiss()
        dialog = null
        return open
    }

    private fun place(window: Window, owner: IBinder) {
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.attributes = window.attributes.also {
            it.token = owner
            it.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
            it.width = MATCH_PARENT
            it.height = MATCH_PARENT
            it.dimAmount = DIM
        }
    }

    private fun centred(card: View): View = FrameLayout(context).apply {
        val width = minOf(dp(WIDTH_DP), context.resources.displayMetrics.widthPixels - 2 * dp(EDGE_DP))
        addView(card, FrameLayout.LayoutParams(width, WRAP_CONTENT, Gravity.CENTER))
        setOnClickListener { dismiss() }
    }

    private fun card(current: Int, choose: (Int) -> Unit): View {
        val palette = ThemeManager.keyboardPalette(context)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10f), dp(18f), dp(10f), dp(8f))
        }
        val title = text(R.string.language_picker_title, 16f, palette.popupText, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(12f))
            isAccessibilityHeading = true
        }
        list.addView(title, MATCH_PARENT, WRAP_CONTENT)
        val settings = SettingsStore(context)
        for ((mode, name) in LANGUAGES) {
            val row = row(palette, name, spaceName(mode, settings), chosen = mode == current)
            row.setOnClickListener {
                dismiss()
                if (mode != current) choose(mode)
            }
            list.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).also { it.bottomMargin = dp(2f) })
        }
        val other = text(R.string.language_other_keyboard, 13f, linkColour(palette), bold = true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(40f)
            setPadding(dp(16f), 0, dp(16f), 0)
            background = touched(null, palette.popupText)
            setOnClickListener {
                dismiss()
                context.getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
            }
        }
        val foot = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
        list.addView(other, foot.also { it.gravity = Gravity.END })
        return ScrollView(context).apply {
            background = round(palette.popupBackground, RADIUS_DP)
            clipToOutline = true
            isVerticalScrollBarEnabled = false
            isClickable = true
            addView(list)
        }
    }

    private fun row(palette: ThemeManager.Palette, name: Int, detail: String, chosen: Boolean): View {
        val ink = if (chosen) palette.activeForeground else palette.popupText
        val names = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(name, 15f, ink))
            addView(text(detail, 11.5f, ColorUtils.setAlphaComponent(ink, DETAIL_ALPHA)))
        }
        val check = ImageView(context).apply {
            setImageResource(R.drawable.ic_design_check)
            setColorFilter(ink)
            visibility = if (chosen) View.VISIBLE else View.INVISIBLE
        }
        return LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(ROW_DP)
            setPadding(dp(14f), dp(6f), dp(14f), dp(6f))
            background = touched(if (chosen) palette.activeBackground else null, palette.popupText)
            isSelected = chosen
            contentDescription = "${context.getString(name)} $detail"
            addView(check, dp(CHECK_DP), dp(CHECK_DP))
            addView(names, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).also { it.marginStart = dp(14f) })
        }
    }

    private fun linkColour(palette: ThemeManager.Palette): Int {
        val accent = ThemeManager.palette(context).primary
        val ground = ColorUtils.setAlphaComponent(palette.popupBackground, 0xFF)
        return if (ColorUtils.calculateContrast(accent, ground) >= LEAST_CONTRAST) accent else palette.popupText
    }

    private fun text(words: Int, size: Float, ink: Int, bold: Boolean = false) =
        text(context.getString(words), size, ink, bold)

    private fun text(words: String, size: Float, ink: Int, bold: Boolean = false) = TextView(context).apply {
        text = words
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(ink)
        typeface = ThemeManager.keyboardTypeface(context, bold) ?: if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        includeFontPadding = false
        if (size < 13f) setPadding(0, dp(3f), 0, 0)
    }

    private fun touched(fill: Int?, ink: Int) = RippleDrawable(
        ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, RIPPLE_ALPHA)),
        fill?.let { round(it, ROW_DP / 2f) },
        round(Color.WHITE, ROW_DP / 2f)
    )

    private fun round(fill: Int, radius: Float) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Float): Int = (value * context.resources.displayMetrics.density).roundToInt()
}
