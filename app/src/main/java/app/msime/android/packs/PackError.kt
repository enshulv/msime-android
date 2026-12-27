package app.msime.android.packs

enum class PackProblem {
    NOT_ZIP,
    ARCHIVE_TOO_LARGE,
    ARCHIVE_DAMAGED,
    TOO_MANY_ENTRIES,
    ENTRY_NAME,
    SYMLINK,
    DUPLICATE_ENTRY,
    FILE_TOO_LARGE,
    TOTAL_TOO_LARGE,
    SIZE_MISMATCH,
    NESTED_DIRECTORY,
    NO_MANIFEST,
    MANIFEST_TOO_LARGE,
    MANIFEST_UNREADABLE,
    FIELD,
    UNKNOWN_KEY,
    PACK_FILES,
    DATA_FILE,
    RESERVED_ID,
    UNSUPPORTED_KIND,
    NOT_STORED
}

class PackException(val problem: PackProblem, val detail: String = "") : Exception("$problem $detail")

internal fun refuse(problem: PackProblem, detail: String = ""): Nothing = throw PackException(problem, detail)
