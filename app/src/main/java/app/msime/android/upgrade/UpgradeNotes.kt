package app.msime.android.upgrade

import android.content.SharedPreferences

private const val UNSUPPORTED = "unsupported"
private const val NOTICES = "notices"

class BroughtPhrases(val coded: Int, val common: Int, val mixedIn: Boolean)

private fun recordedLeftBehind(state: SharedPreferences): Set<String> = state.getStringSet(UNSUPPORTED, null).orEmpty()

private fun recordedNotices(state: SharedPreferences): Set<String> = state.getStringSet(NOTICES, null).orEmpty()

internal fun recordedContentLeftBehind(state: SharedPreferences, legacy: LegacyData): List<String> {
    val unread = keepsFailure(state, Category.PHRASES) && legacy.phraseTables.isDirectory
    val skins = keepsFailure(state, Category.SKINS) || keepsFailure(state, Category.SKIN_CHOICES)
    val unknownNotices = recordedNotices(state).filter { NoteKind.of(it) == null }
    return recordedLeftBehind(state).toList() + unknownNotices +
        listOfNotNull(
            Note(NoteKind.DISABLED_PHRASES, "?").stored.takeIf { unread },
            Note(NoteKind.SKINS_UNFINISHED, "?").stored.takeIf { skins }
        )
}

internal class UpgradeNotes(private val state: SharedPreferences) {
    fun listed(): Set<String> = recordedLeftBehind(state)

    fun notices(): Set<String> = recordedNotices(state)

    fun list(items: List<Note>) {
        if (items.isEmpty()) return
        state.edit().putStringSet(UNSUPPORTED, listed() + items.map { it.stored }).commit()
    }

    fun record(items: Collection<Note>) {
        state.edit().putStringSet(UNSUPPORTED, listed() + items.map { it.stored }).commit()
    }

    fun unlist(items: Set<String>) {
        if (listed().any(items::contains)) state.edit().putStringSet(UNSUPPORTED, listed() - items).commit()
    }

    fun withdraw(editor: SharedPreferences.Editor, item: Note) {
        editor.putStringSet(UNSUPPORTED, listed() - item.stored)
    }

    fun note(notice: Note) {
        state.edit().putStringSet(NOTICES, notices() + notice.stored).commit()
    }

    fun noteCount(kind: NoteKind, count: Int) {
        if (count > 0) replaceNotice(kind, count)
    }

    private fun replaceNotice(kind: NoteKind, count: Int) {
        val others = notices().filterNot { NoteKind.of(it) == kind }.toSet()
        state.edit().putStringSet(NOTICES, others + Note(kind, count).stored).commit()
    }

    fun noteBuiltIn(words: Int) {
        if (words <= 0) return
        replaceNotice(NoteKind.BUILTIN_WORDS, words)
    }

    fun counted(kind: NoteKind): Int =
        notices().firstOrNull { NoteKind.of(it) == kind }?.substringAfter(':')?.toIntOrNull() ?: 0

    fun broughtTranslations(): Int = counted(NoteKind.TRANSLATION_ENTRIES)
}
