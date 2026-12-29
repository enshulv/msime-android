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
    private const val TABLES = "helpcode"
    private const val REGISTRY = "assets.toml"
    private val COMMENT = Regex("""(?s)<!--.*?-->\s*""")
    private val BLANK_LINES = Regex("""\n\s*\n""")
    private const val VIEW_LENGTH = 4000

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
        LICENSES -> listOf("" to context.getString(R.string.home_licenses_message)) + licenses(context)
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
        val tableNotices = context.assets.list(TABLES).orEmpty().filter { it.endsWith(".md") }.sorted()
        fun open(path: String) = context.assets.open(path).bufferedReader().use { it.readText() }
        fun read(name: String) = open("$DIRECTORY/$name")
        val components = if (REGISTRY in files) {
            Notices.assets(read(REGISTRY)).map { it.path.substringAfterLast('/') to component(context, it) }
        } else {
            emptyList()
        }
        val paths = (files - REGISTRY).map { it to "$DIRECTORY/$it" } +
            tableNotices.map { "$TABLES/$it" to "$TABLES/$it" }
        val texts = paths.flatMap { (name, path) ->
            pieces(open(path).replace(COMMENT, "")).mapIndexed { index, piece ->
                (if (index == 0) name else "") to piece
            }
        }
        return texts + components
    }

    private fun pieces(text: String): List<String> {
        val pieces = mutableListOf<String>()
        val piece = StringBuilder()
        for (paragraph in text.split(BLANK_LINES).flatMap { it.chunked(VIEW_LENGTH) }) {
            if (piece.isNotEmpty() && piece.length + paragraph.length > VIEW_LENGTH) {
                pieces.add(piece.toString())
                piece.clear()
            }
            if (piece.isNotEmpty()) piece.append("\n\n")
            piece.append(paragraph)
        }
        if (piece.isNotEmpty()) pieces.add(piece.toString())
        return pieces
    }
}
