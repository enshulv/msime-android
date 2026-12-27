package app.msime.android.packs

private const val MOST_COMMANDS = 256
private const val TITLE_BYTES = 48
private const val LONGEST_TEMPLATE = 199
private val TRIGGER = Regex("[a-z]{1,32}")

internal fun commands(fields: Fields): PackContent.CommandTable {
    val triggers = HashSet<String>()
    val rows = fields.tables("commands", 1..MOST_COMMANDS).map { row ->
        row.only("trigger", "title", "template")
        val trigger = row.string("trigger")
        row.check("trigger", TRIGGER.matches(trigger) && triggers.add(trigger))
        val title = row.text("title", TITLE_BYTES)
        val template = row.string("template")
        row.check("template", plain(template) && template.length <= LONGEST_TEMPLATE)
        val longest = CommandTemplate.parse(template)?.longest()
        row.check(
            "template",
            longest != null && longest.length <= LONGEST_TEMPLATE && longest.none { it.isISOControl() }
        )
        Command(trigger, title, template)
    }
    return PackContent.CommandTable(rows)
}
