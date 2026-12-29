package app.msime.android.handwriting

private const val LINE_RATIO = 1.6f
private const val TOUCHING_GAP = 0.05f
private const val JOINED_WIDTH = 1.2f
private const val OVERLONG_WIDTH = 1.4f
private const val MAX_CELLS = 8
private const val APART_GAP = 0.1f
private const val APART_LENGTH = 0.5f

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
        val whole = single.recognize(request) as? Recognition.Candidates
        return Recognition.Candidates(rank(whole?.texts.orEmpty(), combine(readings), standApart(cells)))
    }

    private fun rank(whole: List<String>, strings: List<String>, apart: Boolean): List<String> {
        val ranked = if (apart) {
            strings.take(1) + whole.take(1) + strings.subList(1, minOf(4, strings.size)) +
                whole.drop(1).take(1) + strings.drop(4)
        } else {
            whole.take(1) + strings.take(1) + whole.drop(1)
        }
        return ranked.distinct().take(MAX_CANDIDATES)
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

private class Span(val start: Float, val end: Float, val written: List<Int>) {
    val length get() = end - start

    fun join(other: Span) = Span(minOf(start, other.start), maxOf(end, other.end), written + other.written)
}

private fun cellsOf(strokes: List<Stroke>): List<List<Stroke>> {
    val points = strokes.flatten()
    if (points.isEmpty()) return listOf(strokes)
    val size = shortSide(points)
    if (longSide(points) < LINE_RATIO * size) return listOf(strokes)

    val along = axisOf(points)
    val spans = strokes.indices.map { spanOf(strokes, it, along) }.sortedBy { it.start }
    val parts = joinNeighbours(spans) { current, next -> next.start - current.end <= TOUCHING_GAP * size }
    val cells = joinNeighbours(parts) { current, next -> current.join(next).length <= JOINED_WIDTH * size }
    return cells.flatMap { cut(strokes, it, size) }.map { cell -> cell.written.sorted().map(strokes::get) }
}

private fun standApart(cells: List<List<Stroke>>): Boolean {
    val points = cells.flatten().flatten()
    val size = shortSide(points)
    val along = axisOf(points)
    val extents = cells.map { cell -> cell.flatten().let { it.minOf(along) to it.maxOf(along) } }
    return extents.all { (start, end) -> end - start >= APART_LENGTH * size } &&
        extents.zipWithNext().all { (current, next) -> next.first - current.second >= APART_GAP * size }
}

private fun width(points: List<InkPoint>) = points.maxOf { it.x } - points.minOf { it.x }

private fun height(points: List<InkPoint>) = points.maxOf { it.y } - points.minOf { it.y }

private fun shortSide(points: List<InkPoint>) = minOf(width(points), height(points))

private fun longSide(points: List<InkPoint>) = maxOf(width(points), height(points))

private fun axisOf(points: List<InkPoint>): (InkPoint) -> Float =
    if (width(points) >= height(points)) InkPoint::x else InkPoint::y

private fun spanOf(strokes: List<Stroke>, index: Int, along: (InkPoint) -> Float) =
    Span(strokes[index].minOf(along), strokes[index].maxOf(along), listOf(index))

private fun joinNeighbours(spans: List<Span>, belong: (Span, Span) -> Boolean): List<Span> {
    val joined = mutableListOf<Span>()
    for (span in spans) {
        val last = joined.lastOrNull()
        if (last != null && belong(last, span)) joined[joined.lastIndex] = last.join(span) else joined.add(span)
    }
    return joined
}

private fun cut(strokes: List<Stroke>, cell: Span, size: Float): List<Span> {
    if (cell.length <= OVERLONG_WIDTH * size || cell.written.size < 2 || size <= 0f) return listOf(cell)
    val along = axisOf(cell.written.flatMap(strokes::get))
    val ordered = cell.written.map { spanOf(strokes, it, along) }.sortedBy { it.start + it.end }
    val widest = (1 until ordered.size).maxBy {
        ordered[it].start + ordered[it].end - ordered[it - 1].start - ordered[it - 1].end
    }
    return listOf(ordered.take(widest), ordered.drop(widest)).flatMap { half ->
        cut(strokes, half.reduce(Span::join), size)
    }
}
