package app.msime.android.theme

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import app.msime.android.R
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors

private const val VALUE_SHARE = 0.5f

object Ui {
    fun dp(c: Context, v: Float): Int = Math.round(v * c.resources.displayMetrics.density)

    fun attrColor(c: Context, attr: Int): Int = MaterialColors.getColor(c, attr, "Ui")

    private val regularTypeface = java.util.concurrent.atomic.AtomicReference<Typeface>()
    private val mediumTypeface = java.util.concurrent.atomic.AtomicReference<Typeface>()

    fun regular(c: Context): Typeface =
        regularTypeface.get() ?: (ResourcesCompat.getFont(c, R.font.noto_sans_sc_regular) ?: Typeface.DEFAULT)
            .also(regularTypeface::set)

    fun medium(c: Context): Typeface =
        mediumTypeface.get() ?: (ResourcesCompat.getFont(c, R.font.noto_sans_sc_medium) ?: Typeface.DEFAULT_BOLD)
            .also(mediumTypeface::set)

    fun card(c: Context): MaterialCardView = DesignRows.card(c)

    fun sectionHeader(c: Context, text: String): TextView = DesignRows.sectionHeader(c, text)

    fun bigTitle(c: Context, text: String): TextView = DesignRows.bigTitle(c, text)

    fun navRow(
        c: Context,
        iconRes: Int,
        title: String,
        subtitle: String?,
        value: String?,
        onClick: View.OnClickListener?
    ): LinearLayout = DesignRows.navRow(c, iconRes, title, subtitle, value, onClick)

    fun row(
        c: Context,
        iconRes: Int,
        title: String,
        subtitle: String?,
        trailing: View?,
        onClick: View.OnClickListener?
    ): LinearLayout = DesignRows.row(c, iconRes, title, subtitle, trailing, onClick)

    fun chevron(c: Context): ImageView = DesignRows.endIcon(c, R.drawable.ic_design_chevron_right)

    fun dropdown(c: Context): ImageView = DesignRows.endIcon(c, R.drawable.ic_design_arrow_drop_down)

    fun editIcon(c: Context): ImageView = DesignRows.endIcon(c, R.drawable.ic_design_edit)

    fun switchView(c: Context): CompoundButton = DesignSwitch(c)

    fun switchRow(
        c: Context,
        title: String,
        subtitle: String?,
        checked: Boolean,
        onChange: (Boolean) -> Unit
    ): LinearLayout {
        val sw = switchView(c)
        sw.isChecked = checked
        sw.setOnCheckedChangeListener { _, isChecked -> onChange(isChecked) }
        val row = DesignRows.row(c, 0, title, subtitle, sw, null)
        row.setOnClickListener { sw.toggle() }
        return row
    }

    fun valueRow(parent: LinearLayout, c: Context, title: String, value: String, onClick: (() -> Unit)?): TextView =
        valueRow(parent, c, title, value, R.drawable.ic_design_arrow_drop_down, onClick)

    fun valueRow(
        parent: LinearLayout,
        c: Context,
        title: String,
        value: String,
        endIcon: Int,
        onClick: (() -> Unit)? = null
    ): TextView {
        val colors = Design.colors(c)
        val row = LinearLayout(c)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(c, Design.ROW_MIN_HEIGHT_DP)
        row.setPadding(
            dp(c, Design.ROW_INSET_DP),
            dp(c, Design.ROW_VERTICAL_DP),
            dp(c, Design.ROW_INSET_DP),
            dp(c, Design.ROW_VERTICAL_DP)
        )
        val texts = LinearLayout(c)
        texts.orientation = LinearLayout.VERTICAL
        val titleView = TextView(c)
        titleView.text = title
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.ROW_TITLE_SP)
        titleView.typeface = regular(c)
        titleView.setTextColor(colors.onSurface)
        titleView.includeFontPadding = false
        DesignRows.lineHeight(titleView, Design.ROW_TITLE_SP, 1.4f)
        texts.addView(titleView)
        val valueView = TextView(c)
        valueView.text = value
        valueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.SUPPORTING_SP)
        valueView.typeface = regular(c)
        valueView.setTextColor(colors.onSurfaceVariant)
        valueView.includeFontPadding = false
        DesignRows.lineHeight(valueView, Design.SUPPORTING_SP, 1.45f)
        valueView.maxLines = 1
        valueView.ellipsize = TextUtils.TruncateAt.END
        valueView.maxWidth = (c.resources.displayMetrics.widthPixels * VALUE_SHARE).toInt()
        val valueParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        valueParams.topMargin = dp(c, 1f)
        texts.addView(valueView, valueParams)
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(DesignRows.endIcon(c, endIcon))
        if (onClick != null) {
            row.isClickable = true
            row.isFocusable = true
            row.background = Design.ripple(c, DesignRows.pressedTint(c), Design.ROW_RADIUS_DP)
            row.setOnClickListener { onClick() }
        }
        parent.addView(
            row,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        return valueView
    }

    fun button(c: Context, text: String, outlined: Boolean): MaterialButton {
        val colors = Design.colors(c)
        val b = MaterialButton(c)
        b.text = text
        b.isAllCaps = false
        b.typeface = medium(c)
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.BUTTON_TEXT_SP)
        b.setTextColor(if (outlined) colors.onSecondaryContainer else colors.onPrimary)
        b.backgroundTintList = ColorStateList.valueOf(if (outlined) colors.secondaryContainer else colors.primary)
        b.cornerRadius = dp(c, Design.BUTTON_RADIUS_DP)
        val inset = dp(c, (Design.TOUCH_TARGET_DP - Design.BUTTON_HEIGHT_DP) / 2f)
        b.insetTop = inset
        b.insetBottom = inset
        b.minHeight = dp(c, Design.TOUCH_TARGET_DP)
        b.minimumHeight = dp(c, Design.TOUCH_TARGET_DP)
        b.minimumWidth = dp(c, Design.TOUCH_TARGET_DP)
        b.minWidth = dp(c, Design.TOUCH_TARGET_DP)
        b.setPadding(
            dp(c, Design.BUTTON_PADDING_DP),
            0,
            dp(c, Design.BUTTON_PADDING_DP),
            0
        )
        return b
    }

    fun circle(color: Int): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.OVAL
        d.setColor(color)
        return d
    }
}
