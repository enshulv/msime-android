package app.msime.android.packs

private const val MOST_GROUPS = 32
private const val TITLE_BYTES = 48
private const val KEYWORD_BYTES = 256
private const val MOST_ITEMS = 512
private const val LONGEST_ITEM = 64
private const val MOST_IN_PACK = 2048

internal fun symbolGroups(fields: Fields): PackContent.SymbolSet {
    val titles = HashSet<Pair<SymbolTab, String>>()
    var total = 0
    val groups = fields.tables("groups", 1..MOST_GROUPS).map { group ->
        group.only("tab", "title", "keywords", "items")
        val written = group.string("tab")
        val tab = SymbolTab.values().firstOrNull { it.id == written } ?: refuse(PackProblem.FIELD, group.name("tab"))
        val title = group.text("title", TITLE_BYTES).also { group.check("title", titles.add(tab to it)) }
        val keywords = group.optionalText("keywords", KEYWORD_BYTES)
        val items = group.strings("items", 1..MOST_ITEMS)
        group.check("items", items.all { plain(it) && it.length <= LONGEST_ITEM })
        group.check("items", items.toSet().size == items.size)
        total += items.size
        group.check("items", total <= MOST_IN_PACK)
        SymbolGroup(tab, title, keywords, items)
    }
    return PackContent.SymbolSet(groups)
}
