package app.msime.android.engine

private val SHORTENED = setOf("phrase")

fun shownShortened(name: String): Boolean = name in SHORTENED
