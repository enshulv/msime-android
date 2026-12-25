package app.msime.android.handwriting

data class InkPoint(val x: Float, val y: Float, val timeMillis: Long)

typealias Stroke = List<InkPoint>

data class Ink(val strokes: List<Stroke>, val width: Float, val height: Float)

internal fun InkPoint.within(width: Float, height: Float) =
    copy(x = x.coerceIn(0f, maxOf(0f, width)), y = y.coerceIn(0f, maxOf(0f, height)))
