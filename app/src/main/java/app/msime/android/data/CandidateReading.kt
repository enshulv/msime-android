package app.msime.android.data

private const val LOOKED_UP_BY_PARTS = "radical"

fun isSpelledReading(annotation: String, source: String): Boolean =
    source != LOOKED_UP_BY_PARTS && annotation.isNotEmpty() && annotation.all { it in 'a'..'z' || it == '\'' }
