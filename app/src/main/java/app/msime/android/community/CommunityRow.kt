/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import android.content.Context
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.skin.paint.SkinPreview
import app.msime.android.theme.Ui
import com.google.android.material.button.MaterialButton
import java.util.Locale

private const val TEN_THOUSAND = 10_000
private const val DESCRIPTION_LINES = 3

enum class Offer { GET, GETTING, UPDATE, USE, ADDED }

internal fun categoryName(category: SkinCategory): Int = when (category) {
    SkinCategory.NATURE -> R.string.community_category_nature
    SkinCategory.GUOFENG -> R.string.community_category_guofeng
    SkinCategory.ACG -> R.string.community_category_acg
    SkinCategory.CUTE -> R.string.community_category_cute
    SkinCategory.FOOD -> R.string.community_category_food
    SkinCategory.TECH -> R.string.community_category_tech
    SkinCategory.MINIMAL -> R.string.community_category_minimal
    SkinCategory.OTHER -> R.string.community_category_other
}

internal fun subtitle(context: Context, work: Work): String = when (work) {
    is SkinWork -> context.getString(
        R.string.community_skin_line,
        context.getString(categoryName(work.category)),
        work.author,
        uses(context, work.downloads)
    )

    is ResourceWork -> {
        val count = when (val content = work.content) {
            is ResourceContent.Words -> content.words.size
            is ResourceContent.Phrases -> content.texts.size
        }
        context.getString(R.string.community_resource_line, work.author, count)
    }
}

private fun uses(context: Context, downloads: Long): String = if (downloads < TEN_THOUSAND) {
    context.getString(R.string.community_uses, downloads.toString())
} else {
    val shortened = String.format(Locale.ROOT, "%.1f", downloads / TEN_THOUSAND.toDouble())
    context.getString(R.string.community_uses_ten_thousands, shortened)
}

internal class CommunityRow(context: Context) : LinearLayout(context) {
    private val preview = ImageView(context)
    private val title = text(16f, Ui.medium(context), com.google.android.material.R.attr.colorOnSurface)
    private val line = text(12f, Ui.regular(context), com.google.android.material.R.attr.colorOnSurfaceVariant)
    private val description = text(13f, Ui.regular(context), com.google.android.material.R.attr.colorOnSurfaceVariant)
    private val button: MaterialButton = Ui.button(context, "", false)

    init {
        orientation = VERTICAL
        val side = Ui.dp(context, 16f)
        setPadding(side, Ui.dp(context, 8f), side, Ui.dp(context, 8f))
        val height = (resources.displayMetrics.widthPixels - 2 * side) / 2
        preview.scaleType = ImageView.ScaleType.FIT_XY
        addView(preview, LayoutParams(LayoutParams.MATCH_PARENT, height))
        val words = LinearLayout(context)
        words.orientation = VERTICAL
        description.maxLines = DESCRIPTION_LINES
        description.ellipsize = TextUtils.TruncateAt.END
        listOf(title, line, description).forEach(words::addView)
        val foot = LinearLayout(context)
        foot.gravity = Gravity.CENTER_VERTICAL
        foot.addView(words, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        button.minHeight = Ui.dp(context, 48f)
        button.minimumHeight = button.minHeight
        button.minWidth = Ui.dp(context, 48f)
        foot.addView(
            button,
            LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = Ui.dp(context, 12f) }
        )
        addView(foot)
    }

    private fun text(size: Float, face: android.graphics.Typeface, colour: Int): TextView {
        val view = TextView(context)
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        view.typeface = face
        view.setTextColor(Ui.attrColor(context, colour))
        return view
    }

    fun nameTheButton() {
        button.contentDescription = context.getString(R.string.community_action_on, button.text, title.text)
    }

    fun bind(work: Work, offer: Offer, act: () -> Unit) {
        preview.visibility = if (work is SkinWork) VISIBLE else GONE
        if (work is SkinWork) {
            preview.setImageDrawable(SkinPreview(work.design, resources.displayMetrics.density))
            preview.contentDescription = context.getString(R.string.community_preview, work.name)
        }
        title.text = work.name
        line.text = subtitle(context, work)
        description.text = work.description
        description.visibility = if (work.description.isEmpty()) GONE else VISIBLE
        button.text = context.getString(
            when (offer) {
                Offer.GET -> R.string.community_get
                Offer.GETTING -> R.string.community_getting
                Offer.UPDATE -> R.string.community_update
                Offer.USE -> R.string.community_use
                Offer.ADDED -> R.string.community_added
            }
        )
        button.isEnabled = offer != Offer.GETTING && offer != Offer.ADDED
        button.setOnClickListener { act() }
    }
}
