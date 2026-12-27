package app.msime.android.packs

private val INTEGER = Regex("[+-]?(0|[1-9](_?[0-9])*)")
private const val BLANKS = " \t"
private const val VALUE_END = ",]}\n\r#"
private const val TRIPLE = 3
private const val SHORT_UNICODE = 4
private const val LONG_UNICODE = 8
private const val HEX = 16
private const val DEEPEST = 16
private const val LONGEST_SCALAR = 64

fun parseToml(text: String): Map<String, Any> = TomlReader(text.removePrefix("\uFEFF")).document()

private class TomlReader(private val text: String) {
    private var at = 0

    fun document(): Map<String, Any> {
        val root = LinkedHashMap<String, Any>()
        var table: MutableMap<String, Any> = root
        while (skipLines()) {
            if (peek() == '[') {
                table = header(root)
            } else {
                assign(table, 0)
            }
            endOfLine()
        }
        return root
    }

    private fun header(root: MutableMap<String, Any>): MutableMap<String, Any> {
        at++
        val array = peek() == '['
        if (array) at++
        val path = key()
        expect(']')
        if (array) expect(']')
        val parent = descend(root, path.dropLast(1))
        val name = path.last()
        if (!array) return descend(parent, listOf(name))
        @Suppress("UNCHECKED_CAST")
        val list = parent.getOrPut(name) { ArrayList<Any>() } as ArrayList<Any>
        val added = LinkedHashMap<String, Any>()
        list.add(added)
        return added
    }

    @Suppress("UNCHECKED_CAST")
    private fun descend(from: MutableMap<String, Any>, path: List<String>): MutableMap<String, Any> {
        var table = from
        for (name in path) {
            val next = table.getOrPut(name) { LinkedHashMap<String, Any>() }
            val inner = if (next is ArrayList<*>) next.last() else next
            table = inner as MutableMap<String, Any>
        }
        return table
    }

    private fun assign(table: MutableMap<String, Any>, depth: Int) {
        val path = key()
        expect('=')
        blanks()
        val target = descend(table, path.dropLast(1))
        require(target.put(path.last(), value(depth)) == null)
    }

    private fun key(): List<String> {
        val parts = ArrayList<String>()
        while (true) {
            blanks()
            parts += when (peek()) {
                '"' -> basic()

                '\'' -> literal()

                else -> {
                    val start = at
                    while (at < text.length && isBare(text[at])) at++
                    require(at > start)
                    text.substring(start, at)
                }
            }
            blanks()
            if (peek() != '.') return parts
            at++
        }
    }

    private fun isBare(char: Char): Boolean =
        char in 'A'..'Z' || char in 'a'..'z' || char in '0'..'9' || char == '_' || char == '-'

    private fun value(depth: Int): Any {
        require(depth < DEEPEST)
        return when {
            text.startsWith("\"\"\"", at) -> longString('"')
            text.startsWith("'''", at) -> longString('\'')
            peek() == '"' -> basic()
            peek() == '\'' -> literal()
            peek() == '[' -> array(depth + 1)
            peek() == '{' -> inline(depth + 1)
            else -> scalar()
        }
    }

    private fun array(depth: Int): List<Any> {
        at++
        val items = ArrayList<Any>()
        while (true) {
            require(skipLines())
            if (peek() == ']') break
            items += value(depth)
            require(skipLines())
            if (peek() != ',') break
            at++
        }
        expect(']')
        return items
    }

    private fun inline(depth: Int): Map<String, Any> {
        at++
        val table = LinkedHashMap<String, Any>()
        blanks()
        while (peek() != '}') {
            assign(table, depth)
            blanks()
            if (peek() != ',') break
            at++
            blanks()
        }
        expect('}')
        return table
    }

    private fun scalar(): Any {
        val start = at
        while (at < text.length && text[at] !in VALUE_END) at++
        val word = text.substring(start, at).trim()
        require(word.length <= LONGEST_SCALAR)
        return when {
            word == "true" -> true
            word == "false" -> false
            INTEGER.matches(word) -> word.replace("_", "").toLong()
            else -> requireNotNull(word.takeIf { it.isNotEmpty() && (it.first().isDigit() || it.first() in "+-in") })
        }
    }

    private fun basic(): String {
        expect('"')
        val out = StringBuilder()
        while (true) {
            val next = take()
            if (next == '"') return out.toString()
            require(next != '\n')
            if (next == '\\') escape(out) else out.append(next)
        }
    }

    private fun literal(): String {
        expect('\'')
        val end = text.indexOf('\'', at)
        require(end >= 0)
        val content = text.substring(at, end)
        require('\n' !in content)
        at = end + 1
        return content
    }

    private fun longString(quote: Char): String {
        at += TRIPLE
        if (text.startsWith("\r\n", at)) {
            at += 2
        } else if (peek() == '\n') {
            at++
        }
        val closing = quote.toString().repeat(TRIPLE)
        val out = StringBuilder()
        while (!text.startsWith(closing, at)) {
            val next = take()
            if (next != '\\' || quote == '\'') {
                out.append(next)
            } else if (peek()?.isWhitespace() == true) {
                while (peek()?.isWhitespace() == true) at++
            } else {
                escape(out)
            }
        }
        at += TRIPLE
        while (peek() == quote) out.append(take())
        return out.toString()
    }

    private fun escape(out: StringBuilder) {
        when (val next = take()) {
            'b' -> out.append('\b')
            't' -> out.append('\t')
            'n' -> out.append('\n')
            'f' -> out.append('\u000C')
            'r' -> out.append('\r')
            '"', '\\' -> out.append(next)
            'u' -> out.appendCodePoint(code(SHORT_UNICODE))
            'U' -> out.appendCodePoint(code(LONG_UNICODE))
            else -> throw IllegalArgumentException()
        }
    }

    private fun code(length: Int): Int {
        require(at + length <= text.length)
        val code = text.substring(at, at + length).toInt(HEX)
        at += length
        return code
    }

    private fun skipLines(): Boolean {
        while (at < text.length) {
            when (text[at]) {
                ' ', '\t', '\r', '\n' -> at++
                '#' -> comment()
                else -> return true
            }
        }
        return false
    }

    private fun endOfLine() {
        blanks()
        if (peek() == '#') comment()
        if (peek() == '\r') at++
        require(at >= text.length || take() == '\n')
    }

    private fun comment() {
        while (at < text.length && text[at] != '\n') at++
    }

    private fun blanks() {
        while (at < text.length && text[at] in BLANKS) at++
    }

    private fun peek(): Char? = text.getOrNull(at)

    private fun take(): Char {
        require(at < text.length)
        return text[at++]
    }

    private fun expect(wanted: Char) {
        blanks()
        require(take() == wanted)
    }
}
