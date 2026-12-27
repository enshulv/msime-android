package app.msime.android.theme

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import com.google.android.material.materialswitch.MaterialSwitch

private const val VALUE_SHARE = 0.55f

object Ui {
    fun dp(c: Context, v: Float): Int = Math.round(v * c.resources.displayMetrics.density)

    fun attrColor(c: Context, attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        if (c.theme.resolveAttribute(attr, tv, true)) return tv.data
        return fallback
    }

    fun regular(c: Context): Typeface = ResourcesCompat.getFont(c, R.font.noto_sans_sc_regular) ?: Typeface.DEFAULT

    fun medium(c: Context): Typeface = ResourcesCompat.getFont(c, R.font.noto_sans_sc_medium) ?: Typeface.DEFAULT_BOLD

    fun card(c: Context): MaterialCardView {
        val card = MaterialCardView(c)
        card.setCardBackgroundColor(
            attrColor(c, com.google.android.material.R.attr.colorSurfaceContainerLow, 0xFFF0F5EE.toInt())
        )
        card.radius = dp(c, 20f).toFloat()
        card.cardElevation = 0f
        card.setContentPadding(dp(c, 16f), dp(c, 6f), dp(c, 16f), dp(c, 6f))
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(c, 12f)
        card.layoutParams = lp
        val inner = LinearLayout(c)
        inner.orientation = LinearLayout.VERTICAL
        card.addView(
            inner,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        return card
    }

    fun sectionHeader(c: Context, text: String): TextView {
        val tv = TextView(c)
        tv.text = text
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        tv.typeface = medium(c)
        tv.setTextColor(attrColor(c, com.google.android.material.R.attr.colorPrimary, 0xFF2E6B4F.toInt()))
        tv.setPadding(dp(c, 8f), dp(c, 14f), dp(c, 8f), dp(c, 6f))
        return tv
    }

    fun row(
        c: Context,
        iconRes: Int,
        title: String,
        subtitle: String?,
        trailing: View?,
        onClick: View.OnClickListener?
    ): LinearLayout {
        val row = LinearLayout(c)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(c, 52f)
        row.setPadding(0, dp(c, 6f), 0, dp(c, 6f))
        row.isClickable = true
        row.isFocusable = true
        val ripple = TypedValue()
        if (c.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) {
            row.setBackgroundResource(ripple.resourceId)
        }
        if (iconRes != 0) {
            val icon = ImageView(c)
            icon.setImageResource(iconRes)
            icon.setColorFilter(
                attrColor(c, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF414942.toInt())
            )
            val ilp = LinearLayout.LayoutParams(dp(c, 22f), dp(c, 22f))
            ilp.setMargins(0, 0, dp(c, 14f), 0)
            row.addView(icon, ilp)
        }
        val texts = LinearLayout(c)
        texts.orientation = LinearLayout.VERTICAL
        val titleView = TextView(c)
        titleView.text = title
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        titleView.typeface = regular(c)
        titleView.setTextColor(attrColor(c, com.google.android.material.R.attr.colorOnSurface, 0xFF191D18.toInt()))
        texts.addView(titleView)
        if (!subtitle.isNullOrEmpty()) {
            val sub = TextView(c)
            sub.text = subtitle
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            sub.typeface = regular(c)
            sub.setTextColor(
                attrColor(c, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF414942.toInt())
            )
            texts.addView(sub)
        }
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (trailing is CompoundButton) trailing.contentDescription = title
        if (trailing != null) {
            row.addView(
                trailing,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(c, 12f) }
            )
        }
        if (onClick != null) row.setOnClickListener(onClick)
        return row
    }

    fun chevron(c: Context): ImageView {
        val chevron = ImageView(c)
        chevron.setImageResource(R.drawable.ic_material_chevron_right)
        chevron.setColorFilter(
            attrColor(c, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF414942.toInt())
        )
        return chevron
    }

    fun switchView(c: Context): MaterialSwitch {
        val sw = MaterialSwitch(c)
        sw.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        return sw
    }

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
        val row = row(c, 0, title, subtitle, sw, null)
        row.setOnClickListener { sw.toggle() }
        return row
    }

    fun valueRow(parent: LinearLayout, c: Context, title: String, value: String, onClick: (() -> Unit)?): TextView {
        val valueView = TextView(c)
        valueView.text = value
        valueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        valueView.typeface = regular(c)
        valueView.setTextColor(attrColor(c, com.google.android.material.R.attr.colorPrimary, 0xFF2E6B4F.toInt()))
        valueView.gravity = Gravity.END
        valueView.maxWidth = (c.resources.displayMetrics.widthPixels * VALUE_SHARE).toInt()
        val trailing = LinearLayout(c)
        trailing.orientation = LinearLayout.HORIZONTAL
        trailing.gravity = Gravity.CENTER_VERTICAL
        trailing.addView(valueView)
        val chevron = chevron(c)
        val clp = LinearLayout.LayoutParams(dp(c, 20f), dp(c, 20f))
        clp.setMargins(dp(c, 2f), 0, 0, 0)
        trailing.addView(chevron, clp)
        val listener = if (onClick != null) View.OnClickListener { onClick() } else null
        val row = row(c, 0, title, null, trailing, listener)
        parent.addView(row)
        return valueView
    }

    fun button(c: Context, text: String, outlined: Boolean): MaterialButton {
        val b = MaterialButton(
            c,
            null,
            if (outlined) {
                com.google.android.material.R.attr.materialButtonOutlinedStyle
            } else {
                com.google.android.material.R.attr.materialButtonStyle
            }
        )
        b.text = text
        b.isAllCaps = false
        b.typeface = regular(c)
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        b.minHeight = dp(c, 44f)
        b.insetTop = dp(c, 4f)
        b.insetBottom = dp(c, 4f)
        return b
    }

    fun circle(color: Int): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.OVAL
        d.setColor(color)
        return d
    }
}
