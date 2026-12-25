package app.msime.android.settings.ui

data class Asset(val path: String, val source: String, val license: String)

object Notices {
    private val FIELD = Regex("""^(path|source|license)\s*=\s*"(.*)"\s*$""")

    fun assets(registry: String): List<Asset> = registry.split("[[asset]]").drop(1).map { block ->
        val fields = block.lines().mapNotNull(FIELD::matchEntire)
            .associate { it.groupValues[1] to it.groupValues[2] }
        Asset(fields["path"].orEmpty(), fields["source"].orEmpty(), fields["license"].orEmpty())
    }
}
