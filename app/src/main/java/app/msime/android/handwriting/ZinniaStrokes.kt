package app.msime.android.handwriting

import kotlin.math.roundToInt

internal const val ZINNIA_SIDE = 1000
private const val ZINNIA_FILL = 0.8f
private const val MAX_STROKES = 64
private const val MAX_POINTS = 512

internal class ZinniaStrokes(val strokeSizes: IntArray, val points: IntArray)

internal fun prepareForZinnia(ink: Ink): ZinniaStrokes? {
    if (ink.strokes.size > MAX_STROKES) return null
    val all = ink.strokes.flatten()
    if (all.isEmpty()) return null
    val left = all.minOf { it.x }
    val right = all.maxOf { it.x }
    val top = all.minOf { it.y }
    val bottom = all.maxOf { it.y }
    val long = maxOf(right - left, bottom - top)
    val scale = if (long > 0f) ZINNIA_SIDE * ZINNIA_FILL / long else 0f

    fun place(value: Float, middle: Float) = (ZINNIA_SIDE / 2f + (value - middle) * scale).roundToInt()

    val strokes = ink.strokes.map(::thin)
    val points = strokes.flatten().flatMap {
        listOf(place(it.x, (left + right) / 2f), place(it.y, (top + bottom) / 2f))
    }
    return ZinniaStrokes(strokes.map { it.size }.toIntArray(), points.toIntArray())
}

private fun thin(stroke: Stroke): Stroke {
    if (stroke.size <= MAX_POINTS) return stroke
    val step = (stroke.size - 1).toDouble() / (MAX_POINTS - 1)
    return List(MAX_POINTS) { stroke[(it * step).roundToInt()] }
}
