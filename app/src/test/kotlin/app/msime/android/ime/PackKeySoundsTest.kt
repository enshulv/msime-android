package app.msime.android.ime

import app.msime.android.keyboard.SoundEffect
import app.msime.android.packs.BUILT_IN_SOUNDS
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.packs.SampleFile
import app.msime.android.packs.SamplePool
import app.msime.android.packs.manifest
import app.msime.android.packs.wave
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PackKeySoundsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val store = PackStore.at(context.filesDir)
    private var hidden = false
    private val pools = mutableListOf<FakePool>()
    private val sounds = PackKeySounds(context, { hidden }) { FakePool().also(pools::add) }

    private class FakePool : SamplePool {
        val loaded = mutableListOf<String>()
        val played = mutableListOf<Pair<String, Float>>()
        var released = false

        override fun load(sample: SampleFile): Int {
            loaded.add(
                when (sample) {
                    is SampleFile.Asset -> sample.path
                    is SampleFile.Stored -> "${sample.file.parentFile?.name}/${sample.file.name}"
                }
            )
            return loaded.size
        }

        override fun play(sample: Int, volume: Float): Boolean {
            played.add(loaded[sample - 1] to volume)
            return true
        }

        override fun release() {
            released = true
        }
    }

    private fun install(id: String, body: String, vararg files: String) {
        val directory = File(context.filesDir, "packs/sound/$id").apply { mkdirs() }
        File(directory, "plugin.toml").writeText(manifest("sound", id, "[sounds]\n$body"))
        for (file in files) File(directory, file).writeBytes(wave())
    }

    private fun chose(id: String) {
        assertTrue(store.setEnabled(PackKind.SOUND, id, true))
        refresh()
    }

    private fun refresh() {
        sounds.refresh()
        awaitPacks()
    }

    private fun heard(effect: SoundEffect): String {
        assertTrue(sounds.play(effect, 40))
        return pools.last().played.last().first
    }

    @Test
    fun withNoPackChosenTheSystemSoundIsLeftToPlay() {
        refresh()

        assertFalse(sounds.play(SoundEffect.STANDARD, 40))
        assertTrue(pools.isEmpty())
    }

    @Test
    fun everyBuiltInPackShipsItsFourSamples() {
        for (id in BUILT_IN_SOUNDS) {
            for (name in listOf("key", "space", "enter", "backspace")) {
                val bytes = context.assets.open("sounds/$id/$name.wav").use { it.readBytes() }
                assertEquals("RIFF", String(bytes, 0, 4))
            }
        }
        assertEquals(5, BUILT_IN_SOUNDS.size)
    }

    @Test
    fun aBuiltInPackPlaysItsOwnSampleForEachKindOfKey() {
        chose("msime-typewriter")

        assertEquals("sounds/msime-typewriter/key.wav", heard(SoundEffect.STANDARD))
        assertEquals("sounds/msime-typewriter/space.wav", heard(SoundEffect.SPACE_BAR))
        assertEquals("sounds/msime-typewriter/enter.wav", heard(SoundEffect.RETURN))
        assertEquals("sounds/msime-typewriter/backspace.wav", heard(SoundEffect.DELETE))
        assertEquals(0.4f, pools.last().played.last().second, 0.001f)
    }

    @Test
    fun aVolumeLeftAtTheDefaultPlaysAtHalf() {
        chose("default")

        assertTrue(sounds.play(SoundEffect.STANDARD, 0))

        assertEquals(0.5f, pools.last().played.last().second, 0.001f)
    }

    @Test
    fun anImportedPackFallsBackToItsDefaultSample() {
        install("tap", "default = \"a.wav\"\nenter = \"b.wav\"", "a.wav", "b.wav")
        chose("tap")

        assertEquals("tap/a.wav", heard(SoundEffect.SPACE_BAR))
        assertEquals("tap/b.wav", heard(SoundEffect.RETURN))
        assertEquals(2, pools.last().loaded.size)
    }

    @Test
    fun aPasswordFieldHearsOneSoundFromTheDefaultPack() {
        chose("default")
        hidden = true

        assertEquals("sounds/default/key.wav", heard(SoundEffect.SPACE_BAR))
        assertEquals("sounds/default/key.wav", heard(SoundEffect.DELETE))
    }

    @Test
    fun aPasswordFieldHearsNothingFromAnyOtherPack() {
        chose("msime-bubble")
        hidden = true

        assertTrue(sounds.play(SoundEffect.STANDARD, 40))

        assertTrue(pools.last().played.isEmpty())
    }

    @Test
    fun changingOrDeletingTheChoiceReleasesWhatWasLoaded() {
        install("tap", "default = \"a.wav\"", "a.wav")
        chose("tap")
        val first = pools.last()

        refresh()
        assertEquals(1, pools.size)

        assertTrue(store.remove(PackKind.SOUND, "tap"))
        refresh()

        assertTrue(first.released)
        assertFalse(sounds.play(SoundEffect.STANDARD, 40))
    }

    @Test
    fun aChoiceThatCannotBeLoadedLeavesTheSystemSound() {
        chose("never-installed")

        assertFalse(sounds.play(SoundEffect.STANDARD, 40))
    }

    @Test
    fun samplesThatArriveAfterTheKeyboardIsGoneAreNotLoaded() {
        assertTrue(store.setEnabled(PackKind.SOUND, "default", true))
        sounds.refresh()
        sounds.release()
        awaitPacks()

        assertTrue(pools.isEmpty())
    }
}
