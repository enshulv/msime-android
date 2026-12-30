package app.msime.android.settings.ui

import android.content.Context
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.theme.Design
import app.msime.android.theme.Ui

private class NoMinimumDrawable(private val inner: android.graphics.drawable.Drawable) :
    android.graphics.drawable.Drawable() {
    override fun draw(canvas: android.graphics.Canvas) {
        inner.setBounds(bounds)
        inner.draw(canvas)
    }

    override fun setAlpha(alpha: Int) {
        inner.alpha = alpha
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        inner.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT

    override fun getIntrinsicWidth(): Int = -1

    override fun getIntrinsicHeight(): Int = -1

    override fun getMinimumWidth(): Int = 0

    override fun getMinimumHeight(): Int = 0
}

class AboutPage(private val context: Context, private val openDocument: (String) -> Unit) {
    private val info = context.packageManager.getPackageInfo(context.packageName, 0)
    private val version = "${info.versionName} (${info.longVersionCode})"

    fun hero(): View {
        val colors = Design.colors(context)
        val frame = FrameLayout(context)
        frame.clipChildren = true
        val frond = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.ic_design_frond)?.mutate()
        if (frond != null) {
            frond.setTint(colors.primary)
            val rotate = android.graphics.drawable.RotateDrawable()
            rotate.drawable = frond
            rotate.setAlpha(51)
            rotate.fromDegrees = 0f
            rotate.toDegrees = -20f
            rotate.level = 10000
            val base = Design.rounded(context, colors.primaryContainer, Design.SHEET_RADIUS_DP)
            val layer = android.graphics.drawable.LayerDrawable(arrayOf(base, rotate))
            layer.setLayerWidth(1, Ui.dp(context, 420f))
            layer.setLayerHeight(1, Ui.dp(context, 266f))
            layer.setLayerInset(1, -Ui.dp(context, 20f), Ui.dp(context, 10f), 0, 0)
            frame.background = NoMinimumDrawable(layer)
        } else {
            frame.background = Design.rounded(context, colors.primaryContainer, Design.SHEET_RADIUS_DP)
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.bottomMargin = Ui.dp(context, 8f)
        frame.layoutParams = params
        val column = LinearLayout(context)
        column.orientation = LinearLayout.VERTICAL
        column.gravity = Gravity.CENTER_HORIZONTAL
        column.setPadding(0, Ui.dp(context, 34f), 0, Ui.dp(context, 28f))
        frame.addView(
            column,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
        )
        val logo = ImageView(context)
        logo.setImageResource(R.drawable.ic_design_logo)
        val logoHeight = Ui.dp(context, 88f)
        val logoWidth = Math.round(logoHeight * 896f / 1266f)
        val logoParams = LinearLayout.LayoutParams(logoWidth, logoHeight)
        logoParams.bottomMargin = Ui.dp(context, 14f)
        column.addView(logo, logoParams)
        val name = TextView(context)
        name.text = context.getString(R.string.app_name)
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        name.typeface = Ui.medium(context)
        name.setTextColor(colors.onPrimaryContainer)
        name.includeFontPadding = false
        column.addView(
            name,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        val ver = TextView(context)
        ver.text = "${context.getString(R.string.version)} $version"
        ver.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        ver.typeface = Ui.regular(context)
        ver.setTextColor(ColorUtils.setAlphaComponent(colors.onPrimaryContainer, 217))
        ver.includeFontPadding = false
        val verParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        verParams.topMargin = Ui.dp(context, 2f)
        column.addView(ver, verParams)
        return frame
    }

    fun helpSection(card: LinearLayout) {
        link(card, R.string.quick_start, null) { openDocument(DocumentPage.HELP) }
        link(card, R.string.faq, null) { openDocument(DocumentPage.FAQ) }
        link(card, R.string.manual, MANUAL) { Links.open(context, MANUAL) }
    }

    fun feedbackSection(card: LinearLayout) {
        link(card, R.string.issues, ISSUES) { Links.open(context, ISSUES) }
        link(card, R.string.qq_group, QQ_GROUP) { Links.copy(context, QQ_GROUP) }
        link(card, R.string.telegram, TELEGRAM) { Links.open(context, TELEGRAM) }
        link(card, R.string.copy_diagnostics, context.getString(R.string.report_advice)) {
            Links.copy(context, diagnostics())
        }
    }

    fun aboutSection(card: LinearLayout) {
        val row = Ui.row(context, 0, context.getString(R.string.version), version, null, null)
        row.setOnLongClickListener {
            Links.copy(context, version)
            true
        }
        card.addView(row)
        link(card, R.string.website, WEBSITE) { Links.open(context, WEBSITE) }
        link(card, R.string.licenses, null) { openDocument(DocumentPage.LICENSES) }
        link(card, R.string.privacy, null) { openDocument(DocumentPage.PRIVACY) }
    }

    private fun link(card: LinearLayout, title: Int, subtitle: String?, action: () -> Unit) {
        val label = context.getString(title)
        card.addView(Ui.row(context, 0, label, subtitle, Ui.chevron(context)) { action() })
    }

    private fun diagnostics(): String {
        val schema = LocalizedCatalog.entries(context).first { it.key == SettingKeys.InputSchema.KEY }
        val control = schema.control as SettingControl.Choice
        val stored = StoredSettings.read(SettingsStore(context).raw(), schema)
        return context.getString(
            R.string.diagnostics,
            version,
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "${Build.MANUFACTURER} ${Build.MODEL}",
            control.labels[control.values.indexOf(stored)]
        )
    }

    private companion object {
        const val MANUAL = "https://github.com/metasequoiaime/msime-android#readme"
        const val ISSUES = "https://github.com/metasequoiaime/msime-android/issues"
        const val QQ_GROUP = "829919142"
        const val TELEGRAM = "https://t.me/msimegroup"
        const val WEBSITE = "https://msime.app/"
    }
}
