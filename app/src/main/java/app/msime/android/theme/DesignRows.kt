package app.msime.android.theme

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import com.google.android.material.card.MaterialCardView

private class GapDrawable(private val gap: Int, fill: Int) : Drawable() {
    private val paint = Paint().apply { color = fill }

    override fun draw(canvas: Canvas) {
        val rect = bounds
        canvas.drawRect(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat(), paint)
    }

    override fun getIntrinsicHeight(): Int = gap

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

object DesignRows {
    fun lineHeight(view: TextView, sp: Float, factor: Float) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            val px = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                sp,
                view.resources.displayMetrics
            )
            view.setLineHeight(Math.round(px * factor))
        }
    }

    fun pressedTint(c: Context): Int {
        val colors = Design.colors(c)
        return ColorUtils.setAlphaComponent(colors.onSurface, 0x1C)
    }

    fun card(c: Context): MaterialCardView {
        val colors = Design.colors(c)
        val card = MaterialCardView(c)
        card.setCardBackgroundColor(colors.card)
        card.radius = Ui.dp(c, Design.GROUP_RADIUS_DP).toFloat()
        card.cardElevation = 0f
        card.strokeWidth = 0
        card.setContentPadding(0, 0, 0, 0)
        card.clipToOutline = true
        card.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        val inner = LinearLayout(c)
        inner.orientation = LinearLayout.VERTICAL
        inner.showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        inner.dividerDrawable = GapDrawable(Ui.dp(c, Design.ROW_GAP_DP), colors.bg)
        card.addView(
            inner,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        return card
    }

    fun sectionHeader(c: Context, text: String): TextView {
        val colors = Design.colors(c)
        val view = TextView(c)
        view.text = text
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.GROUP_LABEL_SP)
        view.typeface = Ui.medium(c)
        view.setTextColor(colors.primary)
        view.includeFontPadding = false
        lineHeight(view, Design.GROUP_LABEL_SP, 1.4f)
        view.setPadding(
            Ui.dp(c, Design.SECTION_SIDE_DP),
            0,
            Ui.dp(c, Design.SECTION_SIDE_DP),
            0
        )
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        params.topMargin = Ui.dp(c, Design.SECTION_TOP_DP)
        params.bottomMargin = Ui.dp(c, Design.SECTION_BOTTOM_DP)
        view.layoutParams = params
        return view
    }

    fun bigTitle(c: Context, text: String): TextView {
        val colors = Design.colors(c)
        val view = TextView(c)
        view.text = text
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.TITLE_LARGE_SP)
        view.typeface = Ui.medium(c)
        view.setTextColor(colors.onSurface)
        view.includeFontPadding = false
        view.letterSpacing = -0.01f
        lineHeight(view, Design.TITLE_LARGE_SP, 1.25f)
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        params.setMargins(Ui.dp(c, 8f), Ui.dp(c, 8f), Ui.dp(c, 8f), Ui.dp(c, 20f))
        view.layoutParams = params
        return view
    }

    fun bodyText(c: Context, text: CharSequence): TextView {
        val colors = Design.colors(c)
        val view = TextView(c)
        view.text = text
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.SUPPORTING_SP)
        view.typeface = Ui.regular(c)
        view.setTextColor(colors.onSurfaceVariant)
        view.includeFontPadding = false
        return view
    }

    fun tile(c: Context, iconRes: Int): LinearLayout {
        val colors = Design.colors(c)
        val tile = LinearLayout(c)
        tile.gravity = Gravity.CENTER
        tile.background = Design.rounded(c, colors.secondaryContainer, Design.ICON_TILE_RADIUS_DP)
        val icon = ImageView(c)
        icon.setImageResource(iconRes)
        icon.setColorFilter(colors.onSecondaryContainer)
        val size = Ui.dp(c, Design.ICON_TILE_GLYPH_DP)
        tile.addView(icon, LinearLayout.LayoutParams(size, size))
        return tile
    }

    fun endIcon(c: Context, iconRes: Int): ImageView {
        val colors = Design.colors(c)
        val icon = ImageView(c)
        icon.setImageResource(iconRes)
        icon.setColorFilter(colors.onSurfaceVariant)
        val size = Ui.dp(c, Design.END_ICON_DP)
        val params = LinearLayout.LayoutParams(size, size)
        params.marginStart = Ui.dp(c, 14f)
        icon.layoutParams = params
        icon.translationX = Ui.dp(c, -Design.END_ICON_INSET_DP).toFloat()
        return icon
    }

    fun row(
        c: Context,
        iconRes: Int,
        title: String,
        subtitle: String?,
        trailing: View?,
        onClick: View.OnClickListener?
    ): LinearLayout {
        val colors = Design.colors(c)
        val row = LinearLayout(c)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = Ui.dp(c, Design.ROW_MIN_HEIGHT_DP)
        row.setPadding(
            Ui.dp(c, Design.ROW_INSET_DP),
            Ui.dp(c, Design.ROW_VERTICAL_DP),
            Ui.dp(c, Design.ROW_INSET_DP),
            Ui.dp(c, Design.ROW_VERTICAL_DP)
        )
        row.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        if (onClick != null) {
            row.isClickable = true
            row.isFocusable = true
            row.background = Design.ripple(c, pressedTint(c), Design.ROW_RADIUS_DP)
            row.setOnClickListener(onClick)
        }
        if (iconRes != 0) {
            val icon = ImageView(c)
            icon.setImageResource(iconRes)
            icon.setColorFilter(colors.onSurfaceVariant)
            val size = Ui.dp(c, 22f)
            val params = LinearLayout.LayoutParams(size, size)
            params.marginEnd = Ui.dp(c, 14f)
            row.addView(icon, params)
        }
        val texts = LinearLayout(c)
        texts.orientation = LinearLayout.VERTICAL
        val titleView = TextView(c)
        titleView.text = title
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.ROW_TITLE_SP)
        titleView.typeface = Ui.regular(c)
        titleView.setTextColor(colors.onSurface)
        titleView.includeFontPadding = false
        lineHeight(titleView, Design.ROW_TITLE_SP, 1.4f)
        texts.addView(titleView)
        if (!subtitle.isNullOrEmpty()) {
            val sub = TextView(c)
            sub.text = subtitle
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.SUPPORTING_SP)
            sub.typeface = Ui.regular(c)
            sub.setTextColor(colors.onSurfaceVariant)
            sub.includeFontPadding = false
            lineHeight(sub, Design.SUPPORTING_SP, 1.45f)
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.topMargin = Ui.dp(c, 1f)
            texts.addView(sub, params)
        }
        val textParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(texts, textParams)
        if (trailing != null) {
            if (trailing is CompoundButton) trailing.contentDescription = title
            val params = trailing.layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            if (params.marginStart == 0) params.marginStart = Ui.dp(c, 14f)
            row.addView(trailing, params)
        }
        return row
    }

    fun navRow(
        c: Context,
        iconRes: Int,
        title: String,
        subtitle: String?,
        value: String?,
        onClick: View.OnClickListener?
    ): LinearLayout {
        val colors = Design.colors(c)
        val row = LinearLayout(c)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = Ui.dp(c, Design.NAV_ROW_HEIGHT_DP)
        row.setPadding(
            Ui.dp(c, Design.ROW_INSET_DP),
            Ui.dp(c, Design.ROW_VERTICAL_DP),
            Ui.dp(c, Design.ROW_INSET_DP),
            Ui.dp(c, Design.ROW_VERTICAL_DP)
        )
        row.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        if (onClick != null) {
            row.isClickable = true
            row.isFocusable = true
            row.background = Design.ripple(c, pressedTint(c), Design.ROW_RADIUS_DP)
            row.setOnClickListener(onClick)
        }
        if (iconRes != 0) {
            val tile = tile(c, iconRes)
            val tileSize = Ui.dp(c, Design.ICON_TILE_DP)
            val tileParams = LinearLayout.LayoutParams(tileSize, tileSize)
            tileParams.marginEnd = Ui.dp(c, 14f)
            row.addView(tile, tileParams)
        }
        val texts = LinearLayout(c)
        texts.orientation = LinearLayout.VERTICAL
        val titleView = TextView(c)
        titleView.text = title
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.ROW_TITLE_SP)
        titleView.typeface = Ui.regular(c)
        titleView.setTextColor(colors.onSurface)
        titleView.includeFontPadding = false
        lineHeight(titleView, Design.ROW_TITLE_SP, 1.4f)
        texts.addView(titleView)
        if (!subtitle.isNullOrEmpty()) {
            val sub = TextView(c)
            sub.text = subtitle
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.SUPPORTING_SP)
            sub.typeface = Ui.regular(c)
            sub.setTextColor(colors.onSurfaceVariant)
            sub.includeFontPadding = false
            lineHeight(sub, Design.SUPPORTING_SP, 1.45f)
            sub.maxLines = 1
            sub.ellipsize = android.text.TextUtils.TruncateAt.END
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.topMargin = Ui.dp(c, 1f)
            texts.addView(sub, params)
        }
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (!value.isNullOrEmpty()) {
            val trailing = TextView(c)
            trailing.text = value
            trailing.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.VALUE_SP)
            trailing.typeface = Ui.regular(c)
            trailing.setTextColor(colors.onSurfaceVariant)
            trailing.includeFontPadding = false
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.marginStart = Ui.dp(c, 14f)
            row.addView(trailing, params)
        }
        row.addView(endIcon(c, R.drawable.ic_design_chevron_right))
        return row
    }

    fun hitHeader(c: Context, iconRes: Int, title: String, onClick: View.OnClickListener): LinearLayout {
        val colors = Design.colors(c)
        val row = LinearLayout(c)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = Ui.dp(c, 52f)
        row.setPadding(Ui.dp(c, Design.ROW_INSET_DP), Ui.dp(c, 10f), Ui.dp(c, Design.ROW_INSET_DP), Ui.dp(c, 10f))
        row.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        row.isClickable = true
        row.isFocusable = true
        row.background = Design.ripple(c, pressedTint(c), Design.ROW_RADIUS_DP)
        row.setOnClickListener(onClick)
        val icon = ImageView(c)
        icon.setImageResource(iconRes)
        icon.setColorFilter(colors.primary)
        val iconSize = Ui.dp(c, 21f)
        val iconParams = LinearLayout.LayoutParams(iconSize, iconSize)
        iconParams.marginEnd = Ui.dp(c, 14f)
        row.addView(icon, iconParams)
        val label = TextView(c)
        label.text = title
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.ROW_TITLE_SP)
        label.typeface = Ui.medium(c)
        label.setTextColor(colors.onSurface)
        label.includeFontPadding = false
        lineHeight(label, Design.ROW_TITLE_SP, 1.4f)
        row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(endIcon(c, R.drawable.ic_design_chevron_right))
        return row
    }

    fun hitRow(
        c: Context,
        title: String,
        subtitle: String?,
        trailing: String?,
        onClick: View.OnClickListener
    ): LinearLayout {
        val colors = Design.colors(c)
        val row = LinearLayout(c)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = Ui.dp(c, 48f)
        row.setPadding(Ui.dp(c, 53f), Ui.dp(c, 8f), Ui.dp(c, Design.ROW_INSET_DP), Ui.dp(c, 8f))
        row.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        row.isClickable = true
        row.isFocusable = true
        row.background = Design.ripple(c, pressedTint(c), Design.ROW_RADIUS_DP)
        row.setOnClickListener(onClick)
        val texts = LinearLayout(c)
        texts.orientation = LinearLayout.VERTICAL
        val label = TextView(c)
        label.text = title
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        label.typeface = Ui.regular(c)
        label.setTextColor(colors.onSurface)
        label.includeFontPadding = false
        lineHeight(label, 15f, 1.45f)
        texts.addView(label)
        if (!subtitle.isNullOrEmpty()) {
            val sub = TextView(c)
            sub.text = subtitle
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.SUPPORTING_SP)
            sub.typeface = Ui.regular(c)
            sub.setTextColor(colors.onSurfaceVariant)
            sub.includeFontPadding = false
            lineHeight(sub, Design.SUPPORTING_SP, 1.45f)
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.topMargin = Ui.dp(c, 1f)
            texts.addView(sub, params)
        }
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (!trailing.isNullOrEmpty()) {
            val value = TextView(c)
            value.text = trailing
            value.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.VALUE_SP)
            value.typeface = Ui.regular(c)
            value.setTextColor(colors.onSurfaceVariant)
            value.includeFontPadding = false
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.marginStart = Ui.dp(c, 14f)
            row.addView(value, params)
        }
        return row
    }
}
