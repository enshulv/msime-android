package app.msime.android.settings.ui

data class Asset(val path: String, val source: String, val license: String, val credits: List<String>)

object Notices {
    private val FIELD = Regex("""^(path|source|license)\s*=\s*"(.*)"\s*$""")
    private val CREDITS = Regex("""^credits\s*=\s*\[(.*)]\s*$""")
    private val QUOTED = Regex(""""((?:[^"\\]|\\.)*)"""")
    private val ESCAPE = Regex("""\\(.)""")

    fun assets(registry: String): List<Asset> = registry.split("[[asset]]").drop(1).map { block ->
        val lines = block.lines()
        val fields = lines.mapNotNull(FIELD::matchEntire)
            .associate { it.groupValues[1] to it.groupValues[2] }
        val credits = lines.firstNotNullOfOrNull(CREDITS::matchEntire)?.groupValues?.get(1).orEmpty()
        Asset(
            fields["path"].orEmpty(),
            fields["source"].orEmpty(),
            fields["license"].orEmpty(),
            QUOTED.findAll(credits).map { ESCAPE.replace(it.groupValues[1], "$1") }.toList()
        )
    }
}
