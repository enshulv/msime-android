package app.msime.android.theme

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import androidx.core.graphics.ColorUtils
import com.google.android.material.R as MaterialR

class DesignColors(
    val light: Boolean,
    val surface: Int,
    val bg: Int,
    val card: Int,
    val pane: Int,
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val tertiaryContainer: Int,
    val onTertiaryContainer: Int,
    val surfaceContainerLowest: Int,
    val surfaceContainerLow: Int,
    val surfaceContainer: Int,
    val surfaceContainerHigh: Int,
    val surfaceContainerHighest: Int,
    val surfaceDim: Int,
    val onSurface: Int,
    val onSurfaceVariant: Int,
    val outline: Int,
    val outlineVariant: Int,
    val error: Int,
    val onError: Int,
    val inverseSurface: Int,
    val inverseOnSurface: Int
)

object Design {
    const val PAGE_INSET_DP = 16f
    const val APP_BAR_HEIGHT_DP = 56f
    const val ROW_MIN_HEIGHT_DP = 60f
    const val NAV_ROW_HEIGHT_DP = 66f
    const val ROW_INSET_DP = 18f
    const val ROW_VERTICAL_DP = 10f
    const val ROW_COLUMN_VERTICAL_DP = 14f
    const val ROW_GAP_DP = 2f
    const val ROW_RADIUS_DP = 5f
    const val GROUP_RADIUS_DP = 22f
    const val ICON_TILE_DP = 40f
    const val ICON_TILE_RADIUS_DP = 14f
    const val ICON_TILE_GLYPH_DP = 21f
    const val SHEET_RADIUS_DP = 28f
    const val FAB_HEIGHT_DP = 54f
    const val SWITCH_WIDTH_DP = 46f
    const val SWITCH_HEIGHT_DP = 27f
    const val SWITCH_THUMB_DP = 15f
    const val SWITCH_THUMB_ON_DP = 21f
    const val SWITCH_GAP_DP = 6f
    const val SWITCH_MOVE_MS = 280L

    const val TITLE_LARGE_SP = 30f
    const val TITLE_SMALL_SP = 18f
    const val ROW_TITLE_SP = 15.5f
    const val SUPPORTING_SP = 13f
    const val GROUP_LABEL_SP = 13f
    const val VALUE_SP = 13.5f

    const val SECTION_TOP_DP = 22f
    const val SECTION_FIRST_TOP_DP = 4f
    const val SECTION_SIDE_DP = 12f
    const val SECTION_BOTTOM_DP = 8f

    const val SEGMENT_HEIGHT_DP = 38f
    const val SEGMENT_RADIUS_DP = 6f
    const val SEGMENT_PILL_RADIUS_DP = 19f
    const val CHIP_HEIGHT_DP = 32f
    const val CHIP_RADIUS_DP = 9f
    const val CHIP_PADDING_DP = 13f

    const val BUTTON_HEIGHT_DP = 38f
    const val BUTTON_RADIUS_DP = 19f
    const val BUTTON_PADDING_DP = 20f
    const val BUTTON_TEXT_SP = 14f
    const val SMALL_BUTTON_HEIGHT_DP = 32f

    const val SEARCH_HEIGHT_DP = 52f
    const val SEARCH_RADIUS_DP = 26f
    const val BRAND_HEIGHT_DP = 104f
    const val BRAND_LOGO_DP = 50f
    const val BRAND_TEXT_SP = 27f
    const val BRAND_INSET_DP = 24f

    const val SLIDER_TRACK_DP = 14f
    const val SLIDER_HEIGHT_DP = 28f
    const val SLIDER_THUMB_WIDTH_DP = 4f
    const val SLIDER_THUMB_HEIGHT_DP = 28f
    const val SLIDER_THUMB_RING_DP = 5f

    const val DIALOG_RADIUS_DP = 28f
    const val DIALOG_TITLE_SP = 21f
    const val OPTION_HEIGHT_DP = 50f
    const val OPTION_INSET_DP = 24f
    const val OPTION_TEXT_SP = 15.5f
    const val FIELD_HEIGHT_DP = 52f
    const val FIELD_RADIUS_DP = 14f
    const val SHEET_TITLE_SP = 20f
    const val SHEET_GRAB_WIDTH_DP = 32f
    const val SHEET_GRAB_HEIGHT_DP = 4f

    const val END_ICON_DP = 20f
    const val END_ICON_INSET_DP = -4f

    val PRESSED_ALPHA = 0x1C
    val PRESSED_TINT: Int = Color.argb(PRESSED_ALPHA, 255, 255, 255)

    private val colorCache = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<android.content.res.Resources.Theme, DesignColors>()
    )

    fun colors(c: Context): DesignColors {
        val theme = c.theme
        colorCache[theme]?.let { return it }
        val computed = computeColors(c)
        colorCache[theme] = computed
        return computed
    }

    private fun computeColors(c: Context): DesignColors {
        val surface = Ui.attrColor(c, MaterialR.attr.colorSurface)
        val light = ColorUtils.calculateLuminance(surface) > 0.5
        val containerLowest = Ui.attrColor(c, MaterialR.attr.colorSurfaceContainerLowest)
        val containerLow = Ui.attrColor(c, MaterialR.attr.colorSurfaceContainerLow)
        val container = Ui.attrColor(c, MaterialR.attr.colorSurfaceContainer)
        val containerHigh = Ui.attrColor(c, MaterialR.attr.colorSurfaceContainerHigh)
        val containerHighest = Ui.attrColor(c, MaterialR.attr.colorSurfaceContainerHighest)
        val dim = Ui.attrColor(c, MaterialR.attr.colorSurfaceDim)
        return DesignColors(
            light = light,
            surface = surface,
            bg = if (light) container else dim,
            card = if (light) containerLowest else containerHigh,
            pane = containerLow,
            primary = Ui.attrColor(c, androidx.appcompat.R.attr.colorPrimary),
            onPrimary = Ui.attrColor(c, MaterialR.attr.colorOnPrimary),
            primaryContainer = Ui.attrColor(c, MaterialR.attr.colorPrimaryContainer),
            onPrimaryContainer = Ui.attrColor(c, MaterialR.attr.colorOnPrimaryContainer),
            secondaryContainer = Ui.attrColor(c, MaterialR.attr.colorSecondaryContainer),
            onSecondaryContainer = Ui.attrColor(c, MaterialR.attr.colorOnSecondaryContainer),
            tertiaryContainer = Ui.attrColor(c, MaterialR.attr.colorTertiaryContainer),
            onTertiaryContainer = Ui.attrColor(c, MaterialR.attr.colorOnTertiaryContainer),
            surfaceContainerLowest = containerLowest,
            surfaceContainerLow = containerLow,
            surfaceContainer = container,
            surfaceContainerHigh = containerHigh,
            surfaceContainerHighest = containerHighest,
            surfaceDim = dim,
            onSurface = Ui.attrColor(c, MaterialR.attr.colorOnSurface),
            onSurfaceVariant = Ui.attrColor(c, MaterialR.attr.colorOnSurfaceVariant),
            outline = Ui.attrColor(c, MaterialR.attr.colorOutline),
            outlineVariant = Ui.attrColor(c, MaterialR.attr.colorOutlineVariant),
            error = Ui.attrColor(c, MaterialR.attr.colorError),
            onError = Ui.attrColor(c, MaterialR.attr.colorOnError),
            inverseSurface = Ui.attrColor(c, MaterialR.attr.colorSurfaceInverse),
            inverseOnSurface = Ui.attrColor(c, MaterialR.attr.colorOnSurfaceInverse)
        )
    }

    fun rounded(c: Context, color: Int, radiusDp: Float): GradientDrawable {
        val shape = GradientDrawable()
        shape.shape = GradientDrawable.RECTANGLE
        shape.setColor(color)
        shape.cornerRadius = Ui.dp(c, radiusDp).toFloat()
        return shape
    }

    fun roundedCorners(c: Context, color: Int, radiiDp: FloatArray): GradientDrawable {
        val shape = GradientDrawable()
        shape.shape = GradientDrawable.RECTANGLE
        shape.setColor(color)
        shape.cornerRadii = FloatArray(8) { Ui.dp(c, radiiDp[it / 2]).toFloat() }
        return shape
    }

    fun stroked(c: Context, color: Int, radiusDp: Float, strokeDp: Float, strokeColor: Int): GradientDrawable =
        rounded(c, color, radiusDp).apply {
            setStroke(Ui.dp(c, strokeDp), strokeColor)
        }

    fun ripple(c: Context, tint: Int, maskRadiusDp: Float?, content: Drawable? = null): Drawable {
        val mask = maskRadiusDp?.let { rounded(c, Color.WHITE, it) }
        return RippleDrawable(ColorStateList.valueOf(tint), content, mask)
    }
}
