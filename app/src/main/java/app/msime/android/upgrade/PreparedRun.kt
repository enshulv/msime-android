package app.msime.android.upgrade

import java.io.File

private const val REFUSED = "Refused"
private const val NOT_STORED = "NotStored"

interface UserDataTarget : AutoCloseable {
    fun stage(file: File) {}

    fun importWords(words: File): Boolean

    fun merge(snapshot: File): Boolean

    fun unplaced(words: File): Int = 0

    fun builtInNow(snapshot: File): Int = 0

    fun inCodeTable(dictionary: String, code: String, word: String): Boolean = false

    fun persist(): Boolean = true

    fun keepSwitchedOff(words: File, name: String, source: String): Boolean = false

    override fun close() {}
}

internal class Step(val file: File? = null, val records: Int = 0, val run: (UserDataTarget) -> Boolean)

class Prepared internal constructor(
    internal val category: Category,
    internal val steps: List<Step>,
    internal val confirm: (UserDataTarget) -> Boolean = { true }
)

internal fun nothingToApply(category: Category): Prepared = Prepared(category, listOf(Step { true }))

class PreparedRun internal constructor(
    prepared: List<Prepared>,
    private val target: UserDataTarget,
    private val progress: UpgradeProgress,
    private val attempts: MigrationAttempts,
    private val scratch: UpgradeScratch
) {
    private val remaining = ArrayDeque(prepared.filterNot { progress.done(it.category) })
    private val applied = ArrayList<Prepared>()
    private var next = 0

    fun announce() {
        while (true) {
            val item = remaining.firstOrNull() ?: break
            val piece = attemptPiece(item.category, next)
            if (!attempts.deadly(piece)) return attempts.enter(piece)
            val records = item.steps[next].records
            if (records > 0) attempts.skip(piece, records)
            advance(item)
        }
        attempts.leave()
    }

    fun step(): Boolean {
        val item = remaining.firstOrNull() ?: return false
        try {
            if (item.steps[next].run(target)) {
                advance(item)
            } else {
                progress.fail(item.category, REFUSED)
                drop()
            }
        } catch (error: Throwable) {
            progress.fail(item.category, error.javaClass.simpleName)
            drop()
        }
        return true
    }

    fun seal() {
        for (item in applied) {
            try {
                if (item.confirm(target)) progress.finish(item.category) else progress.fail(item.category, NOT_STORED)
            } catch (error: Throwable) {
                progress.fail(item.category, error.javaClass.simpleName)
            }
        }
        applied.clear()
        if (remaining.isEmpty()) {
            attempts.leave()
            scratch.clear()
        }
    }

    private fun advance(item: Prepared) {
        if (++next < item.steps.size) return
        applied.add(item)
        drop()
    }

    private fun drop() {
        remaining.removeFirst()
        next = 0
    }
}
