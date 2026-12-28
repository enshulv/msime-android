package app.msime.android.keyboard

import android.graphics.RectF
import kotlin.math.exp
import kotlin.math.roundToInt

data class Neighbour(val key: Char, val odds: Int)

data class Landing(val neighbours: List<Neighbour>)

private const val AS_LIKELY_AS_TYPED = 100
private const val NEIGHBOURS = 3
private const val FINGER_SPREAD_IN_KEY_WIDTHS = 0.36f

internal fun landingOn(
    rows: List<List<KeyboardLayouts.Key>>,
    cells: List<List<RectF>>,
    pressed: KeyboardLayouts.Key,
    x: Float,
    y: Float
): Landing? {
    if (pressed.action !is KeyAction.Letter) return null
    var own = Float.NaN
    var width = 0f
    val others = ArrayList<Pair<Char, Float>>()
    for (row in rows.indices) {
        for (column in rows[row].indices) {
            val key = rows[row][column]
            val cell = cells[row][column]
            val dx = x - cell.centerX()
            val dy = y - cell.centerY()
            val squared = dx * dx + dy * dy
            val action = key.action
            if (key === pressed) {
                own = squared
                width = cell.width()
            } else if (action is KeyAction.Letter) {
                others.add(action.char.lowercaseChar() to squared)
            }
        }
    }
    if (own.isNaN() || width <= 0f) return null
    val spread = FINGER_SPREAD_IN_KEY_WIDTHS * width
    val likely = others.sortedBy { it.second }.take(NEIGHBOURS).map { (key, squared) ->
        val odds = (AS_LIKELY_AS_TYPED * exp(-(squared - own) / (2 * spread * spread))).roundToInt()
        Neighbour(key, odds.coerceAtMost(AS_LIKELY_AS_TYPED))
    }
    return if (likely.isEmpty()) null else Landing(likely)
}
