package app.msime.android.resources

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipException
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val RUNS_BYTES = 146_685
private const val RUNS_SHA256 = "5417b600ad2289390428f3475795dc5ce4238874a413da3f9cd063b2bb4b560d"
private const val PLENTY = 1L shl 20

private typealias Members = List<Pair<String, String>>

class TarBz2Test {
    @get:Rule
    val folder = TemporaryFolder()

    private fun inflate(data: ByteArray): ByteArray =
        Bzip2InputStream(ByteArrayInputStream(data)).use { it.readBytes() }

    private fun extract(data: ByteArray, members: Members, into: File, limit: Long = PLENTY): Boolean =
        extractTarBz2(ByteArrayInputStream(data), into, limit, PLENTY.coerceAtMost(limit * 4)) { entry ->
            members.firstOrNull { entry.endsWith(it.first) }?.second
        }

    private fun archive(data: ByteArray, members: Members, limit: Long = PLENTY): Pair<Boolean, List<String>> {
        val into = folder.newFolder()
        val done = extract(data, members, into, limit)
        return done to into.listFiles().orEmpty().map { it.name }.sorted()
    }

    private val wanted = listOf(".int8.onnx" to "encoder.onnx", "tokens.txt" to "tokens.txt")

    @Test
    fun aStreamInflatesToItsOriginalBytes() {
        assertArrayEquals("hello hello hello\n".toByteArray(), inflate(Bz2Fixtures.HELLO))
        assertEquals(0, inflate(Bz2Fixtures.EMPTY).size)
    }

    @Test
    fun severalBlocksAndLongRunsSurvive() {
        val plain = inflate(Bz2Fixtures.RUNS)

        assertEquals(RUNS_BYTES, plain.size)
        val digest = MessageDigest.getInstance("SHA-256").digest(plain).joinToString("") { "%02x".format(it) }
        assertEquals(RUNS_SHA256, digest)
    }

    @Test
    fun joinedStreamsReadAsOne() {
        assertArrayEquals("first second".toByteArray(), inflate(Bz2Fixtures.JOINED))
    }

    @Test
    fun readingOneByteAtATimeGivesTheSameBytes() {
        val out = ByteArrayOutputStream()
        Bzip2InputStream(ByteArrayInputStream(Bz2Fixtures.HELLO)).use { input ->
            while (true) {
                val next = input.read()
                if (next < 0) break
                out.write(next)
            }
        }

        assertArrayEquals("hello hello hello\n".toByteArray(), out.toByteArray())
    }

    @Test
    fun aFlippedByteIsReportedAsCorrupt() {
        val broken = Bz2Fixtures.RUNS.copyOf()
        broken[broken.size / 2] = (broken[broken.size / 2].toInt() xor 0x10).toByte()

        assertThrows(ZipException::class.java) { inflate(broken) }
    }

    @Test
    fun truncationAndForeignDataAreReportedAsCorrupt() {
        assertThrows(ZipException::class.java) { inflate(Bz2Fixtures.HELLO.copyOf(Bz2Fixtures.HELLO.size - 6)) }
        assertThrows(ZipException::class.java) { inflate("PK not bzip2".toByteArray()) }
        assertThrows(ZipException::class.java) { inflate(ByteArray(0)) }
    }

    @Test
    fun randomDamageNeverEscapesAsAnythingButCorrupt() {
        val random = Random(7)
        repeat(300) {
            val broken = Bz2Fixtures.USTAR.copyOf()
            repeat(1 + random.nextInt(4)) { broken[random.nextInt(broken.size)] = random.nextInt().toByte() }
            val failure = runCatching { archive(broken, wanted) }.exceptionOrNull()
            if (failure != null) assertEquals(ZipException::class.java, failure.javaClass)
        }
    }

    @Test
    fun onlyTheListedMembersAreWrittenUnderTheirOwnNames() {
        for (data in listOf(Bz2Fixtures.USTAR, Bz2Fixtures.GNU, Bz2Fixtures.PAX)) {
            val (done, files) = archive(data, wanted)

            assertEquals(true, done)
            assertEquals(listOf("encoder.onnx", "tokens.txt"), files)
        }
    }

    @Test
    fun aMemberKeepsItsContent() {
        val into = folder.newFolder()
        extract(Bz2Fixtures.USTAR, wanted, into)

        assertEquals("a 0\nb 1\n", into.resolve("tokens.txt").readText())
        assertEquals(1280L, into.resolve("encoder.onnx").length())
    }

    @Test
    fun namesTooLongForTheHeaderAreStillMatched() {
        for (data in listOf(Bz2Fixtures.GNU, Bz2Fixtures.PAX)) {
            val (_, files) = archive(data, listOf("n".repeat(20) + ".onnx" to "long.onnx"))

            assertEquals(listOf("long.onnx"), files)
        }
    }

    @Test
    fun aMemberOverTheLimitStopsTheExtraction() {
        val (done, _) = archive(Bz2Fixtures.USTAR, wanted, limit = 1279)

        assertEquals(false, done)
    }

    @Test
    fun skippedDataCountsAgainstAnOverallLimit() {
        val (done, _) = archive(Bz2Fixtures.RUNS_TAR, wanted, limit = 1024)

        assertEquals(false, done)
    }

    @Test
    fun hostileNamesCannotLeaveTheTargetDirectory() {
        val into = folder.newFolder("inside", "deep")
        extract(Bz2Fixtures.HOSTILE, wanted, into)

        assertEquals(listOf("tokens.txt"), into.list().orEmpty().toList())
        assertEquals(listOf("deep"), into.parentFile!!.list().orEmpty().toList())
    }

    @Test
    fun aTargetNameThatIsAPathIsRefused() {
        assertThrows(ZipException::class.java) {
            archive(Bz2Fixtures.USTAR, listOf("tokens.txt" to "../tokens.txt"))
        }
    }

    @Test
    fun theCheckpointStopsTheExtractionInsideAMember() {
        val into = folder.newFolder()

        assertThrows(IllegalStateException::class.java) {
            extractTarBz2(ByteArrayInputStream(Bz2Fixtures.USTAR), into, PLENTY, PLENTY, { error("stop") }) {
                "everything"
            }
        }

        assertEquals(0L, into.resolve("everything").length())
    }

    @Test
    fun aLinkIsNotWritten() {
        val (_, files) = archive(Bz2Fixtures.LINK, wanted)

        assertEquals(emptyList<String>(), files)
    }
}
