package app.msime.android.keyboard

import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

data class Neighbour(val key: Char, val odds: Int)

data class Landing(val neighbours: List<Neighbour>)

private const val AS_LIKELY_AS_TYPED = 100
private val SPELLING_DIGITS = '2'..'9'
private const val NEIGHBOURS = 3
private const val FINGER_SPREAD_IN_KEY_STEPS = 0.36f

internal fun landingOn(
    rows: List<List<KeyboardLayouts.Key>>,
    cells: List<List<RectF>>,
    pressed: KeyboardLayouts.Key,
    x: Float,
    y: Float
): Landing? {
    if (codeOf(pressed.action) == null) return null
    val family = pressed.action.javaClass
    var own: RectF? = null
    var step = 0f
    val others = ArrayList<Pair<Char, RectF>>()
    for (row in rows.indices) {
        for (column in rows[row].indices) {
            val key = rows[row][column]
            val cell = cells[row][column]
            if (key === pressed) {
                own = cell
                step = stepBetweenKeys(rows[row], cells[row], column)
            } else if (key.action.javaClass == family) {
                codeOf(key.action)?.let { others.add(it to cell) }
            }
        }
    }
    val under = own ?: return null
    if (step <= 0f) return null
    val rowStep = if (pressed.action is KeyAction.Letter) step else stepBetweenRows(cells, under) ?: step
    fun missed(cell: RectF): Float {
        val across = (x - cell.centerX()) / (FINGER_SPREAD_IN_KEY_STEPS * step)
        val down = (y - cell.centerY()) / (FINGER_SPREAD_IN_KEY_STEPS * rowStep)
        return across * across + down * down
    }
    val likely = others.sortedBy { missed(it.second) }.take(NEIGHBOURS).map { (key, cell) ->
        val odds = (AS_LIKELY_AS_TYPED * exp(-(missed(cell) - missed(under)) / 2)).roundToInt()
        Neighbour(key, odds.coerceAtMost(AS_LIKELY_AS_TYPED))
    }
    return if (likely.isEmpty()) null else Landing(likely)
}

private fun stepBetweenRows(cells: List<List<RectF>>, pressed: RectF): Float? = cells
    .mapNotNull { row -> row.firstOrNull()?.let { abs(it.centerY() - pressed.centerY()) } }
    .filter { it > 0f }
    .minOrNull()

private fun codeOf(action: KeyAction): Char? = when (action) {
    is KeyAction.Letter -> action.char.lowercaseChar()
    is KeyAction.Digit -> action.digit.takeIf { it in SPELLING_DIGITS }
    is KeyAction.Group -> action.code
    else -> null
}

private fun stepBetweenKeys(row: List<KeyboardLayouts.Key>, cells: List<RectF>, pressed: Int): Float {
    val beside = listOf(pressed - 1, pressed + 1).filter {
        row.getOrNull(it)?.action?.javaClass == row[pressed].action.javaClass
    }
    return beside.minOfOrNull { abs(cells[it].centerX() - cells[pressed].centerX()) } ?: cells[pressed].width()
}
