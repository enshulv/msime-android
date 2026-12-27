package app.msime.android.data

enum class SourceUse {
    RECENT,
    GENERATED,
    UNTRANSLATED,
    TRANSLATED_BY_ENTRY,
    RERANK_POOL,
    MADE_BY_APP
}

private val SOURCE_USES: Map<String, Set<SourceUse>> = mapOf(
    "quanpin" to setOf(
        SourceUse.RERANK_POOL
    ),
    "jianpin" to setOf(
        SourceUse.RERANK_POOL
    ),
    "fuzzy" to setOf(
        SourceUse.RERANK_POOL
    ),
    "sentence" to setOf(
        SourceUse.RERANK_POOL
    ),
    "prefix" to setOf(
        SourceUse.RERANK_POOL
    ),
    "user" to setOf(
        SourceUse.RERANK_POOL
    ),
    "english_phrase" to setOf(
        SourceUse.TRANSLATED_BY_ENTRY
    ),
    "ninekey" to setOf(
        SourceUse.RERANK_POOL
    ),
    "symbol" to setOf(
        SourceUse.RECENT,
        SourceUse.GENERATED,
        SourceUse.UNTRANSLATED
    ),
    "emoji" to setOf(
        SourceUse.RECENT,
        SourceUse.GENERATED,
        SourceUse.UNTRANSLATED
    ),
    "kaomoji" to setOf(
        SourceUse.RECENT,
        SourceUse.GENERATED,
        SourceUse.UNTRANSLATED
    ),
    "datetime" to setOf(
        SourceUse.GENERATED,
        SourceUse.UNTRANSLATED
    ),
    "vmode" to setOf(
        SourceUse.GENERATED
    ),
    "sense" to setOf(
        SourceUse.MADE_BY_APP
    ),
    "panel" to setOf(
        SourceUse.MADE_BY_APP
    )
)

fun String.usedAs(use: SourceUse): Boolean = use in SOURCE_USES[this].orEmpty()
