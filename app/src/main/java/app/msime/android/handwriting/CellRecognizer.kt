package app.msime.android.handwriting

private const val LINE_RATIO = 1.6f
private const val TOUCHING_GAP = 0.05f
private const val JOINED_WIDTH = 1.2f
private const val OVERLONG_WIDTH = 1.4f
private const val MAX_CELLS = 8

class CellRecognizer(private val single: HandwritingRecognizer) : HandwritingRecognizer by single {
    override fun offer(language: HandwritingLanguage) = single.offer(language)

    override fun recognize(request: RecognitionRequest): Recognition {
        if (single.abilities.wholeLine ||
            request.language == HandwritingLanguage.ENGLISH
        ) {
            return single.recognize(request)
        }
        val cells = cellsOf(request.ink.strokes)
        if (cells.size !in 2..MAX_CELLS) return single.recognize(request)
        val readings = cells.map { cell ->
            val result = single.recognize(request.copy(ink = request.ink.copy(strokes = cell)))
            if (result !is Recognition.Candidates) return result
            result.texts.filter { it.isNotEmpty() }
        }
        if (readings.any { it.isEmpty() }) return single.recognize(request)
        return Recognition.Candidates(combine(readings))
    }

    private fun combine(readings: List<List<String>>): List<String> {
        val best = readings.map { it.first() }
        val combined = linkedSetOf(best.joinToString(""))
        for (rank in 1 until readings.maxOf { it.size }) {
            for ((cell, texts) in readings.withIndex()) {
                val text = texts.getOrNull(rank) ?: continue
                combined.add(best.toMutableList().also { it[cell] = text }.joinToString(""))
            }
        }
        return combined.take(MAX_CANDIDATES)
    }
}

private class Span(val start: Float, val end: Float, val strokes: List<Stroke>) {
    val length get() = end - start

    fun join(other: Span) = Span(minOf(start, other.start), maxOf(end, other.end), strokes + other.strokes)
}

private fun cellsOf(strokes: List<Stroke>): List<List<Stroke>> {
    val points = strokes.flatten()
    if (points.isEmpty()) return listOf(strokes)
    val width = points.maxOf { it.x } - points.minOf { it.x }
    val height = points.maxOf { it.y } - points.minOf { it.y }
    val size = minOf(width, height)
    if (maxOf(width, height) < LINE_RATIO * size) return listOf(strokes)

    val along: (InkPoint) -> Float = if (width >= height) InkPoint::x else InkPoint::y
    val spans = strokes.map { Span(it.minOf(along), it.maxOf(along), listOf(it)) }.sortedBy { it.start }
    val parts = joinNeighbours(spans) { current, next -> next.start - current.end <= TOUCHING_GAP * size }
    val cells = joinNeighbours(parts) { current, next -> current.join(next).length <= JOINED_WIDTH * size }
    return cells.flatMap { cut(it, size) }.map { it.strokes }
}

private fun joinNeighbours(spans: List<Span>, belong: (Span, Span) -> Boolean): List<Span> {
    val joined = mutableListOf<Span>()
    for (span in spans) {
        val last = joined.lastOrNull()
        if (last != null && belong(last, span)) joined[joined.lastIndex] = last.join(span) else joined.add(span)
    }
    return joined
}

private fun cut(cell: Span, size: Float): List<Span> {
    if (cell.length <= OVERLONG_WIDTH * size || cell.strokes.size < 2 || size <= 0f) return listOf(cell)
    val vertical = cell.strokes.flatten().let { points ->
        points.maxOf { it.y } - points.minOf { it.y } > points.maxOf { it.x } - points.minOf { it.x }
    }
    val along: (InkPoint) -> Float = if (vertical) InkPoint::y else InkPoint::x
    fun span(stroke: Stroke) = Span(stroke.minOf(along), stroke.maxOf(along), listOf(stroke))
    val ordered = cell.strokes.map(::span).sortedBy { it.start + it.end }
    val widest = (1 until ordered.size).maxBy {
        ordered[it].start + ordered[it].end - ordered[it - 1].start - ordered[it - 1].end
    }
    return listOf(ordered.take(widest), ordered.drop(widest)).flatMap { half ->
        cut(half.reduce(Span::join), size)
    }
}
