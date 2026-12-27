package app.msime.android.packs

import java.time.LocalDateTime
import java.time.format.TextStyle
import java.time.temporal.IsoFields
import java.util.Locale

private const val DATE_FORMAT = "%Y-%m-%d"
private const val TIME_FORMAT = "%H:%M"
private const val SUPPORTED = "%aAbhBcCdDeFgGHIjklmMpPrRSTuUVwWxXyY"
private const val PADDING = "-_0"
private const val HOURS = 12
private const val CENTURY = 100
private const val WEEK = 7
private val LONGEST_MOMENTS = listOf(
    LocalDateTime.of(2000, 9, 27, 22, 58, 58),
    LocalDateTime.of(2000, 12, 27, 22, 58, 58)
)

private sealed interface Piece {
    class Text(val text: String) : Piece

    class Formatted(val format: String) : Piece

    object Weekday : Piece
}

class CommandTemplate private constructor(private val pieces: List<Piece>) {
    fun expand(moment: LocalDateTime): String = buildString {
        for (piece in pieces) {
            when (piece) {
                is Piece.Text -> append(piece.text)
                is Piece.Formatted -> append(strftime(piece.format, moment))
                is Piece.Weekday -> append(moment.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.SIMPLIFIED_CHINESE))
            }
        }
    }

    internal fun longest(): String = LONGEST_MOMENTS.map(::expand).maxByOrNull { it.length }.orEmpty()

    companion object {
        fun parse(template: String): CommandTemplate? {
            val pieces = ArrayList<Piece>()
            var at = 0
            while (at < template.length) {
                val open = template.indexOfAny(charArrayOf('{', '}'), at)
                if (open < 0) {
                    pieces.add(Piece.Text(template.substring(at)))
                    break
                }
                val close = template.indexOfAny(charArrayOf('{', '}'), open + 1)
                if (template[open] != '{' || close < 0 || template[close] != '}') return null
                pieces.add(Piece.Text(template.substring(at, open)))
                pieces.add(placeholder(template.substring(open + 1, close)) ?: return null)
                at = close + 1
            }
            return CommandTemplate(pieces)
        }

        private fun placeholder(body: String): Piece? {
            val name = body.substringBefore(':')
            val format = body.substringAfter(':', "")
            return when {
                name == "weekday" && ':' !in body -> Piece.Weekday
                name == "date" -> formatted(format.ifEmpty { DATE_FORMAT })
                name == "time" -> formatted(format.ifEmpty { TIME_FORMAT })
                else -> null
            }
        }

        private fun formatted(format: String): Piece? {
            var at = 0
            while (at < format.length) {
                if (format[at] != '%') {
                    at++
                    continue
                }
                var letter = at + 1
                if (letter < format.length && format[letter] in PADDING) letter++
                if (letter >= format.length || format[letter] !in SUPPORTED) return null
                at = letter + 1
            }
            return Piece.Formatted(format)
        }
    }
}

private fun strftime(format: String, moment: LocalDateTime): String = buildString {
    var at = 0
    while (at < format.length) {
        if (format[at] != '%') {
            append(format[at++])
            continue
        }
        var letter = at + 1
        val padding = format[letter].takeIf { it in PADDING }
        if (padding != null) letter++
        append(field(format[letter], padding, moment))
        at = letter + 1
    }
}

private fun number(value: Int, width: Int, own: Char, padding: Char?): String = when (padding ?: own) {
    '-' -> value.toString()
    '_' -> value.toString().padStart(width, ' ')
    else -> value.toString().padStart(width, '0')
}

private fun LocalDateTime.shortDay() = dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)

private fun LocalDateTime.shortMonth() = month.getDisplayName(TextStyle.SHORT, Locale.US)

private fun field(letter: Char, padding: Char?, at: LocalDateTime): String {
    fun zero(value: Int, width: Int = 2) = number(value, width, '0', padding)
    fun spaced(value: Int) = number(value, 2, '_', padding)
    val twelve = (at.hour + HOURS - 1) % HOURS + 1
    val meridiem = if (at.hour < HOURS) "AM" else "PM"
    val sundayFirst = at.dayOfWeek.value % WEEK
    return when (letter) {
        '%' -> "%"

        'a' -> at.shortDay()

        'A' -> at.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US)

        'b', 'h' -> at.shortMonth()

        'B' -> at.month.getDisplayName(TextStyle.FULL, Locale.US)

        'c' -> "${at.shortDay()} ${at.shortMonth()} ${number(at.dayOfMonth, 2, '_', null)} " +
            "${strftime("%H:%M:%S", at)} ${at.year}"

        'C' -> zero(at.year / CENTURY)

        'd' -> zero(at.dayOfMonth)

        'D', 'x' -> strftime("%m/%d/%y", at)

        'e' -> spaced(at.dayOfMonth)

        'F' -> strftime("%Y-%m-%d", at)

        'g' -> zero(at.get(IsoFields.WEEK_BASED_YEAR) % CENTURY)

        'G' -> zero(at.get(IsoFields.WEEK_BASED_YEAR), 4)

        'H' -> zero(at.hour)

        'I' -> zero(twelve)

        'j' -> zero(at.dayOfYear, 3)

        'k' -> spaced(at.hour)

        'l' -> spaced(twelve)

        'm' -> zero(at.monthValue)

        'M' -> zero(at.minute)

        'p' -> meridiem

        'P' -> meridiem.lowercase(Locale.US)

        'r' -> "${strftime("%I:%M:%S", at)} $meridiem"

        'R' -> strftime("%H:%M", at)

        'S' -> zero(at.second)

        'T', 'X' -> strftime("%H:%M:%S", at)

        'u' -> at.dayOfWeek.value.toString()

        'U' -> zero((at.dayOfYear + WEEK - 1 - sundayFirst) / WEEK)

        'V' -> zero(at.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))

        'w' -> (sundayFirst + 1).toString()

        'W' -> zero((at.dayOfYear + WEEK - 1 - (at.dayOfWeek.value - 1)) / WEEK)

        'y' -> zero(at.year % CENTURY)

        'Y' -> zero(at.year, 4)

        else -> ""
    }
}
