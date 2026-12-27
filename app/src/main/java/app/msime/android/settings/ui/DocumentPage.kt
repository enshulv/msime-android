package app.msime.android.settings.ui

import android.content.Context
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.theme.Ui

object DocumentPage {
    const val HELP = "help"
    const val FAQ = "faq"
    const val LICENSES = "licenses"
    const val PRIVACY = "privacy"

    private const val DIRECTORY = "notices"
    private const val REGISTRY = "assets.toml"
    private val COMMENT = Regex("""(?s)<!--.*?-->\s*""")

    fun title(document: String): Int = when (document) {
        HELP -> R.string.quick_start
        FAQ -> R.string.faq
        LICENSES -> R.string.licenses
        else -> R.string.privacy
    }

    fun build(context: Context, parent: LinearLayout, document: String) {
        for ((heading, body) in paragraphs(context, document)) {
            if (heading.isNotEmpty()) parent.addView(Ui.sectionHeader(context, heading))
            val view = TextView(context)
            view.text = body
            view.textSize = 13f
            view.typeface = Ui.regular(context)
            view.setTextIsSelectable(true)
            parent.addView(view)
        }
    }

    private fun paragraphs(context: Context, document: String): List<Pair<String, String>> = when (document) {
        HELP -> pairs(context, R.array.help_topics)
        FAQ -> pairs(context, R.array.faq_topics)
        LICENSES -> licenses(context)
        else -> pairs(context, R.array.privacy_topics)
    }

    private fun pairs(context: Context, array: Int): List<Pair<String, String>> =
        context.resources.getStringArray(array).map { it.substringBefore('|') to it.substringAfter('|') }

    private fun component(context: Context, asset: Asset): String {
        val heading = context.getString(R.string.component, asset.license, asset.source)
        return (listOf(heading) + asset.credits).joinToString("\n")
    }

    private fun licenses(context: Context): List<Pair<String, String>> {
        val files = context.assets.list(DIRECTORY).orEmpty().sorted()
        fun read(name: String) = context.assets.open("$DIRECTORY/$name").bufferedReader().use { it.readText() }
        val components = if (REGISTRY in files) {
            Notices.assets(read(REGISTRY)).map { it.path.substringAfterLast('/') to component(context, it) }
        } else {
            emptyList()
        }
        return (files - REGISTRY).map { it to read(it).replace(COMMENT, "") } + components
    }
}
