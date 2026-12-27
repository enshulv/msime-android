package app.msime.android.services.sync

internal class Revision private constructor(private val seconds: Long, private val random: Long) :
    Comparable<Revision> {
    override fun compareTo(other: Revision): Int = compareValuesBy(this, other, { it.seconds }, { it.random })

    override fun toString() = "$seconds-$random"

    companion object {
        private val PATTERN = Regex("([0-9]+)-([0-9]+)")

        fun of(seconds: Long, random: Long) = Revision(seconds, random)

        fun parse(text: String): Revision? {
            val (seconds, random) = PATTERN.matchEntire(text)?.destructured ?: return null
            return Revision(seconds.toLongOrNull() ?: return null, random.toLongOrNull() ?: return null)
        }
    }
}
