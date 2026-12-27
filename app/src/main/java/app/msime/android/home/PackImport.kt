package app.msime.android.home

import android.content.res.Resources
import app.msime.android.R
import app.msime.android.packs.PackException
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackProblem
import app.msime.android.packs.PackStore
import java.io.File
import java.io.InputStream

private const val LARGEST_COPY = 80L * 1024 * 1024
private const val CHUNK = 64 * 1024

internal fun stagePack(store: PackStore, scratch: File, name: String, input: InputStream): PackStore.Staged {
    scratch.mkdirs()
    val copy = File.createTempFile("pack", ".zip", scratch)
    try {
        copyAtMost(input, copy)
        return store.stage(copy, name)
    } finally {
        copy.delete()
    }
}

private fun copyAtMost(input: InputStream, destination: File) {
    destination.outputStream().use { output ->
        val buffer = ByteArray(CHUNK)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return
            total += count
            if (total > LARGEST_COPY) throw PackException(PackProblem.ARCHIVE_TOO_LARGE)
            output.write(buffer, 0, count)
        }
    }
}

internal fun Resources.describePackFailure(error: Throwable): String {
    val refusal = error as? PackException ?: PackException(PackProblem.NOT_STORED, error.javaClass.simpleName)
    val message = when (refusal.problem) {
        PackProblem.NOT_ZIP -> R.string.packs_error_not_zip
        PackProblem.ARCHIVE_TOO_LARGE -> R.string.packs_error_archive_too_large
        PackProblem.ARCHIVE_DAMAGED -> R.string.packs_error_archive_damaged
        PackProblem.TOO_MANY_ENTRIES -> R.string.packs_error_too_many_entries
        PackProblem.ENTRY_NAME -> R.string.packs_error_entry_name
        PackProblem.SYMLINK -> R.string.packs_error_symlink
        PackProblem.DUPLICATE_ENTRY -> R.string.packs_error_duplicate_entry
        PackProblem.FILE_TOO_LARGE -> R.string.packs_error_file_too_large
        PackProblem.TOTAL_TOO_LARGE -> R.string.packs_error_total_too_large
        PackProblem.SIZE_MISMATCH -> R.string.packs_error_size_mismatch
        PackProblem.NESTED_DIRECTORY -> R.string.packs_error_nested_directory
        PackProblem.NO_MANIFEST -> R.string.packs_error_no_manifest
        PackProblem.MANIFEST_TOO_LARGE -> R.string.packs_error_manifest_too_large
        PackProblem.MANIFEST_UNREADABLE -> R.string.packs_error_manifest_unreadable
        PackProblem.FIELD -> R.string.packs_error_field
        PackProblem.UNKNOWN_KEY -> R.string.packs_error_unknown_key
        PackProblem.PACK_FILES -> R.string.packs_error_pack_files
        PackProblem.DATA_FILE -> R.string.packs_error_data_file
        PackProblem.RESERVED_ID -> R.string.packs_error_reserved_id
        PackProblem.UNSUPPORTED_KIND -> R.string.packs_error_unsupported_kind
        PackProblem.NOT_STORED -> R.string.packs_error_not_stored
    }
    return getString(message, refusal.detail)
}

internal fun kindName(kind: PackKind): Int = when (kind) {
    PackKind.SOUND -> R.string.packs_kind_sound
    PackKind.COMMAND_TABLE -> R.string.packs_kind_command_table
    PackKind.PHRASE_TABLE -> R.string.packs_kind_phrase_table
    PackKind.HELPCODE -> R.string.packs_kind_helpcode
    PackKind.WORDBOOK -> R.string.packs_kind_wordbook
    PackKind.SYMBOL_SET -> R.string.packs_kind_symbol_set
    PackKind.MUSIC, PackKind.EFFECT, PackKind.SCRIPT -> R.string.packs_title
}
