package app.msime.android.upgrade

import android.content.SharedPreferences

enum class Category {
    SETTINGS,
    SECRETS,
    WORDS,
    PHRASES,
    COMMON_PHRASES,
    PENDING,
    HELPCODES,
    CLIPBOARD,
    TRANSLATIONS,
    RECENTS,
    APP_MODES,
    SKINS,
    SKIN_CHOICES,
    STATISTICS,
    PACKS,
    DICTIONARIES
}

private const val KEY_STORE_TRIES = 3
private const val NO_LEGACY_DATA = "no_legacy_data"
private const val COPIES_OWED = "shuangpin_copies_owed"
private const val COPYING = "copying_shuangpin_copies"
internal const val CRASHED = "Crashed"
internal const val WAITING_SETTINGS = "waiting_settings"
private const val PREPARE = "prepare"
private val AT_START = setOf(Category.SETTINGS, Category.RECENTS, Category.APP_MODES)

internal sealed interface Progress {
    object Open : Progress

    object Done : Progress

    class Failed(val reason: String) : Progress
}

internal fun progressOf(state: SharedPreferences, category: Category): Progress {
    if (state.getBoolean(doneKey(category), false)) return Progress.Done
    return state.getString(failureKey(category), null)?.let(Progress::Failed) ?: Progress.Open
}

internal fun gaveUp(state: SharedPreferences, category: Category): Boolean =
    state.getBoolean(forsakenKey(category), false)

internal fun keepsFailure(state: SharedPreferences, category: Category): Boolean =
    progressOf(state, category) is Progress.Failed && !gaveUp(state, category)

internal fun keepsFailedKinds(state: SharedPreferences): Boolean = Category.values().any { keepsFailure(state, it) }

internal fun releasedDataSettled(state: SharedPreferences): Boolean =
    state.getBoolean(NO_LEGACY_DATA, false) || Category.values().all { progressOf(state, it) != Progress.Open }

internal fun attemptPiece(category: Category, index: Any): String = "${category.name}:$index"

private fun doneKey(category: Category): String = "done_${category.name}"

private fun failureKey(category: Category): String = "failed_${category.name}"

private fun forsakenKey(category: Category): String = "forsaken_${category.name}"

private fun failureCountKey(category: Category): String = "fails_${category.name}"

internal class UpgradeProgress(
    private val state: SharedPreferences,
    private val legacy: LegacyData,
    private val notes: UpgradeNotes,
    private val attempts: MigrationAttempts,
    private val build: Long
) {
    fun done(category: Category): Boolean = progressOf(state, category) == Progress.Done

    fun failures(): Map<Category, String> = Category.values().mapNotNull { category ->
        (progressOf(state, category) as? Progress.Failed)?.let { category to it.reason }
    }.toMap()

    fun timesFailed(category: Category): Int = state.getInt(failureCountKey(category), 0)

    fun paused(category: Category): Boolean = category == Category.SECRETS && timesFailed(category) >= KEY_STORE_TRIES

    fun forsook(category: Category): Boolean = gaveUp(state, category)

    fun unforsaken(): List<Category> = failures().keys.filterNot(::forsook).sorted()

    fun forsake(category: Category) {
        state.edit().putBoolean(forsakenKey(category), true).commit()
    }

    fun settled(): Boolean = releasedDataSettled(state)

    fun noLegacyData(): Boolean = state.getBoolean(NO_LEGACY_DATA, false)

    fun recordNoLegacyData() {
        state.edit().putBoolean(NO_LEGACY_DATA, true).commit()
    }

    fun pending(): Boolean = !noLegacyData() &&
        (Category.values().any { !done(it) && !forsook(it) } || copiesDue())

    private fun copiesDue(): Boolean = state.getBoolean(COPIES_OWED, false) && legacy.present() && legacy.readable()

    fun copying(): Boolean = state.getBoolean(COPYING, false)

    fun openOrShelveCopies() {
        if (done(Category.WORDS) && copiesDue()) {
            state.edit().putBoolean(COPYING, true).remove(doneKey(Category.WORDS)).commit()
        } else if (copying() && legacy.present() && !legacy.readable()) {
            state.edit().putBoolean(doneKey(Category.WORDS), true).remove(failureKey(Category.WORDS))
                .remove(COPYING).commit()
        }
    }

    fun oweCopies(owed: Boolean) {
        if (state.getBoolean(COPIES_OWED, false) == owed) return
        state.edit().putBoolean(COPIES_OWED, owed).commit()
        val note = Note(NoteKind.SHUANGPIN_COPIES_OWED)
        if (owed) notes.list(listOf(note)) else notes.unlist(setOf(note.stored))
    }

    fun finish(category: Category) {
        val editor = state.edit().putBoolean(doneKey(category), true).remove(failureKey(category))
            .remove(failureCountKey(category))
        if (category == Category.WORDS && copying()) {
            editor.remove(COPYING).remove(COPIES_OWED)
            notes.withdraw(editor, Note(NoteKind.SHUANGPIN_COPIES_OWED))
        }
        editor.commit()
    }

    fun fail(category: Category, reason: String) {
        state.edit().putString(failureKey(category), reason)
            .putInt(failureCountKey(category), timesFailed(category) + 1).commit()
    }

    private fun failWithoutCounting(category: Category, reason: String) {
        state.edit().putString(failureKey(category), reason).commit()
    }

    fun retry() {
        val failed = unforsaken()
        val skipped = attempts.skippedKinds().map(Category::valueOf)
        val editor = state.edit()
        for (category in failed) editor.remove(failureKey(category))
        for (category in failed.filter(::paused)) editor.remove(failureCountKey(category))
        for (category in skipped) editor.remove(doneKey(category))
        if (Category.WORDS in skipped) editor.remove(COPYING)
        editor.commit()
        for (category in failed + skipped) attempts.forget(category.name)
    }

    fun forgiveAfterUpdate() {
        if (!attempts.newBuild(build) || !legacy.present()) return
        val editor = state.edit()
        for (kind in attempts.skippedKinds()) editor.remove("done_$kind")
        if (Category.WORDS.name in attempts.skippedKinds()) editor.remove(COPYING)
        for (category in Category.values().filter { paused(it) && !forsook(it) }) {
            editor.remove(failureKey(category)).remove(failureCountKey(category))
        }
        editor.commit()
        attempts.forgiveAll(build)
    }

    fun reopenFailed() {
        val editor = state.edit()
        for (category in Category.values().filterNot { it in AT_START || done(it) || paused(it) || forsook(it) }) {
            editor.remove(failureKey(category))
        }
        editor.commit()
    }

    fun abandon(error: Throwable) {
        val reason = error.javaClass.simpleName
        for (category in Category.values().filterNot { done(it) || it in failures() }) {
            if (category == Category.SECRETS) failWithoutCounting(category, reason) else fail(category, reason)
        }
        attempts.leave()
    }

    fun once(category: Category, bringOver: () -> Unit) {
        if (done(category)) return
        try {
            bringOver()
            finish(category)
        } catch (error: Throwable) {
            fail(category, error.javaClass.simpleName)
        }
    }

    fun attempt(category: Category, prepare: () -> Prepared): Prepared? {
        if (done(category) || paused(category) || forsook(category)) return null
        if (category == Category.SECRETS && !done(Category.SETTINGS)) {
            if (Category.SETTINGS in failures()) {
                failWithoutCounting(category, WAITING_SETTINGS)
            }
            return null
        }
        val piece = attemptPiece(category, PREPARE)
        if (attempts.deadly(piece)) {
            fail(category, CRASHED)
            return null
        }
        attempts.enter(piece)
        val prepared = try {
            prepare()
        } catch (error: Throwable) {
            fail(category, error.javaClass.simpleName)
            null
        }
        attempts.leave()
        return prepared
    }
}
