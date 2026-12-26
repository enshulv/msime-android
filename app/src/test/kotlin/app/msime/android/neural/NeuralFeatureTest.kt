/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.neural

import android.content.Context
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.Departure
import app.msime.android.engine.EngineScheme
import app.msime.android.engine.leave
import app.msime.android.ime.KeyboardExtension
import app.msime.android.ime.KeyboardHost
import app.msime.android.resources.FetchResult
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceFetcher
import app.msime.android.resources.providedResources
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ui.StoredSettings
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ServiceLoader
import java.util.concurrent.Executor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NeuralFeatureTest {
    private companion object {
        const val NINE_KEY_GRID = 0
    }

    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val engine = MsimeEngine()
    private val direct = Executor { it.run() }
    private val fetcher = ResourceFetcher { _, _, _, _ -> FetchResult.FAILED }
    private val preferences get() = SettingsStore(context).raw()
    private var browsing = false
    private var refreshed = 0

    @Before
    fun loadDictionary() {
        engine.init(File("src/main/assets/dict/pinyin.msd").absolutePath, "", "")
    }

    @After
    fun release() {
        engine.close()
        preferences.edit().clear().commit()
    }

    private fun resources(model: ByteArray?): OptionalResources {
        val root = folder.newFolder()
        if (model != null) {
            val directory = File(root, NEURAL_MODEL)
            File(directory, "g1").mkdirs()
            File(directory, "g1/$NEURAL_MODEL_FILE").writeBytes(model)
            File(directory, "current").writeText("g1\nrerank-v2\n")
        }
        return OptionalResources(root, listOf(neuralModelSpec), fetcher, { false }, direct, direct)
    }

    private fun feature(model: ByteArray?): NeuralFeature {
        val host = KeyboardHost(context, engine, { "" }, { browsing }, { refreshed++ })
        return NeuralFeature(host, resources(model), preferences, direct, direct)
    }

    private fun type() {
        engine.leave(Departure.CANCELLED)
        for (letter in "tashiyigehaoren") engine.inputLetter(letter)
    }

    private fun listed() = engine.candidates().map { it.text to it.source }

    private fun sentences() = listed().filter { it.second == "sentence" }.map { it.first }

    @Test
    fun theSentenceTheModelPrefersIsListedBeforeTheLatticeOne() {
        val feature = feature(unigramModel('她'))
        type()
        val before = listed()
        val lattice = sentences()

        feature.viewUpdated()

        assertEquals("他是一个好人", lattice.first())
        assertEquals(listOf("她是一个好人") + lattice, sentences())
        assertEquals(before, listed().filter { it.first != "她是一个好人" })
        assertEquals(1, refreshed)
    }

    @Test
    fun withoutAModelTheCandidatesAreUntouched() {
        for (model in listOf(null, ByteArray(0), "not a model".toByteArray(), unigramModel('她').copyOf(200))) {
            val feature = feature(model)
            type()
            val before = listed()

            feature.viewUpdated()
            feature.destroyed()

            assertEquals(before, listed())
        }
        assertEquals(0, refreshed)
    }

    @Test
    fun turningTheSettingOffLeavesTheCandidatesAlone() {
        preferences.edit().putBoolean("association.sentence_neural_keyboard", false).commit()
        val feature = feature(unigramModel('她'))
        type()
        val before = listed()

        feature.viewUpdated()

        assertEquals(before, listed())
    }

    @Test
    fun theHighlightedCandidateIsNotReplacedWhileBrowsing() {
        val feature = feature(unigramModel('她'))
        type()
        val before = listed()
        browsing = true

        feature.viewUpdated()

        assertEquals(before, listed())
    }

    private fun typeOnTheNineKeyGrid() {
        engine.leave(Departure.CANCELLED)
        for (digit in "827449443426736") engine.inputDigit(digit)
    }

    @Test
    fun aLateResultLeavesTheHighlightedNineKeyCandidateToBeCommitted() {
        engine.setScheme(EngineScheme.NINE_KEY)
        engine.setGrid(NINE_KEY_GRID)
        val later = mutableListOf<Runnable>()
        val host = KeyboardHost(context, engine, { "" }, { browsing }, { refreshed++ })
        val main = Executor { later.add(it) }
        val feature = NeuralFeature(host, resources(unigramModel('她')), preferences, direct, main)
        fun deliver() {
            while (later.isNotEmpty()) later.removeAt(0).run()
        }
        deliver()

        typeOnTheNineKeyGrid()
        val before = listed()
        feature.viewUpdated()
        deliver()
        assertNotEquals(before, listed())

        typeOnTheNineKeyGrid()
        val shown = listed()
        assertEquals(before, shown)
        feature.viewUpdated()
        browsing = true
        val highlighted = shown[1].first
        deliver()

        assertEquals(shown, listed())
        assertEquals(highlighted, engine.select(1))
    }

    @Test
    fun theNeuralSentenceFollowsTheLatticeSettingUntilItIsSetItself() {
        fun choices() = rankingChoices(preferences)
        val entry = SettingCatalog.entries.single { it.key == "association.sentence_neural_keyboard" }

        assertEquals(RankingChoices(sentence = true, words = false), choices())
        preferences.edit().putBoolean("opt_sentence", false).commit()
        assertEquals(RankingChoices(sentence = false, words = false), choices())
        assertEquals(false, StoredSettings.read(preferences, entry))
        preferences.edit().putBoolean("association.sentence_neural_keyboard", true).commit()
        assertTrue(choices().sentence)
        assertEquals(true, StoredSettings.read(preferences, entry))
        preferences.edit().putBoolean("association.context_candidate_rerank", true).commit()
        assertTrue(choices().words)
    }

    @Test
    fun theFeatureAndItsModelAreFoundThroughTheServiceFiles() {
        val extensions = ServiceLoader.load(KeyboardExtension::class.java, javaClass.classLoader).toList()

        assertEquals(listOf(NeuralExtension::class.java), extensions.map { it.javaClass })
        val spec = providedResources().single { it.id == NEURAL_MODEL }
        assertEquals(
            "https://github.com/metasequoiaime/chinese-ime-lm/releases/download/rerank-v2-safetensors/" +
                "rerank-6x256.safetensors",
            spec.url
        )
        assertEquals(8_420_392, spec.bytes)
        assertEquals(R.string.licence_apache, spec.licence)
    }

    @Test
    fun withoutAModelNoWorkIsQueuedForAnyKey() {
        var queued = 0
        val counting = Executor {
            queued++
            it.run()
        }
        val host = KeyboardHost(context, engine, { error("context read") }, { false }, { refreshed++ })
        val feature = NeuralFeature(host, resources(null), preferences, counting, direct)
        type()

        feature.viewUpdated()
        feature.inputViewFinished()

        assertEquals(0, queued)
    }

    @Test
    fun withoutAModelTheServiceExtensionStartsNoThread() {
        fun running() = Thread.getAllStackTraces().keys.count { it.name == "msime-neural" && it.isAlive }
        val before = running()
        val host = KeyboardHost(context, engine, { "" }, { false }, { refreshed++ })
        val feature = NeuralExtension().create(host)
        type()

        feature.viewUpdated()
        feature.inputViewFinished()

        assertEquals(before, running())
        feature.destroyed()
    }

    private fun unigramModel(favoured: Char): ByteArray {
        val characters = listOf("他", "她", "它", favoured.toString()).distinct()
        val vocabulary = listOf("<pad>", "<unk>", "<bos>") + characters
        val width = 4
        val shapes = linkedMapOf(
            "tok.weight" to listOf(vocabulary.size, width),
            "pos.weight" to listOf(64, width),
            "ln_f.weight" to listOf(width),
            "ln_f.bias" to listOf(width)
        )
        for (name in listOf("ln1", "ln2")) {
            shapes["blocks.0.$name.weight"] = listOf(width)
            shapes["blocks.0.$name.bias"] = listOf(width)
        }
        val matrices = mapOf("qkv" to (3 to 1), "proj" to (1 to 1), "fc" to (4 to 1), "out" to (1 to 4))
        for ((name, size) in matrices) {
            shapes["blocks.0.$name.weight"] = listOf(size.first * width, size.second * width)
            shapes["blocks.0.$name.bias"] = listOf(size.first * width)
        }
        val data = ByteArrayOutputStream()
        val entries = shapes.map { (name, shape) ->
            val values = FloatArray(shape.fold(1, Int::times))
            if (name == "tok.weight") values[vocabulary.indexOf(favoured.toString()) * width] = 8f
            if (name == "ln_f.bias") values[0] = 1f
            val start = data.size()
            val bytes = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            values.forEach { bytes.putFloat(it) }
            data.write(bytes.array())
            "\"$name\":{\"dtype\":\"F32\",\"shape\":$shape,\"data_offsets\":[$start,${data.size()}]}"
        }
        val config = "{\\\"vocab\\\":${vocabulary.size},\\\"n_layer\\\":1,\\\"n_head\\\":1," +
            "\\\"n_embd\\\":$width,\\\"context\\\":64}"
        val tokens = vocabulary.joinToString(",", "[", "]") { "\\\"$it\\\"" }
        val metadata = "\"__metadata__\":{\"config\":\"$config\",\"vocab\":\"$tokens\"}"
        val header = (listOf(metadata) + entries).joinToString(",", "{", "}").toByteArray()
        val size = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(header.size.toLong()).array()
        return size + header + data.toByteArray()
    }
}
