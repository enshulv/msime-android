/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.neural

import android.content.Context
import android.content.SharedPreferences
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.neural.NeuralModel
import app.msime.android.engine.neural.applyRanking
import app.msime.android.engine.neural.prepareRanking
import app.msime.android.ime.KeyboardExtension
import app.msime.android.ime.KeyboardFeature
import app.msime.android.ime.KeyboardHost
import app.msime.android.ime.LanguageModelLoader
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceProvider
import app.msime.android.resources.ResourceSpec
import app.msime.android.resources.Unpack
import app.msime.android.resources.optionalResources
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

const val NEURAL_MODEL = "neural-keyboard-model"
const val NEURAL_MODEL_FILE = "rerank-6x256.safetensors"

private const val NEURAL_MODEL_RELEASE =
    "https://github.com/metasequoiaime/chinese-ime-lm/releases/download/rerank-v2-safetensors"

val neuralModelSpec = ResourceSpec(
    id = NEURAL_MODEL,
    name = R.string.resource_neural,
    purpose = R.string.resource_neural_purpose,
    version = "rerank-v2",
    url = "$NEURAL_MODEL_RELEASE/$NEURAL_MODEL_FILE",
    bytes = 8_420_392,
    sha256 = "6582643f0aa6f28d07717d752b20adf09f92ae240c6813bc48e35c016df64dfe",
    licence = R.string.licence_apache,
    attribution = R.string.resource_neural_attribution,
    unpack = Unpack.Single(NEURAL_MODEL_FILE)
)

class NeuralResources : ResourceProvider {
    override val resources = listOf(neuralModelSpec)
}

fun rankingChoices(preferences: SharedPreferences): RankingChoices {
    val lattice = preferences.read(SettingKeys.AssociationSentenceWordlattice)
    return RankingChoices(
        sentence = preferences.getBoolean(SettingKeys.AssociationSentenceNeuralKeyboard.STORAGE, lattice),
        words = preferences.read(SettingKeys.AssociationContextCandidateRerank)
    )
}

private class EngineRanking(private val engine: MsimeEngine, private val model: () -> NeuralModel?) : RankingSource {
    override fun composingVersion(): Long? =
        if (model() != null && engine.composing()) engine.compositionVersion() else null

    override fun prepare(choices: RankingChoices): RankingJob? {
        val loaded = model() ?: return null
        val job = engine.prepareRanking(choices.sentence, choices.words) ?: return null
        return object : RankingJob {
            override fun run(context: String) = loaded.run(job, context)

            override fun apply() = engine.applyRanking(job)

            override fun cancel() = job.cancel()

            override fun free() = job.free()
        }
    }
}

class NeuralFeature(
    host: KeyboardHost,
    resources: OptionalResources,
    preferences: SharedPreferences,
    private val background: Executor,
    main: Executor,
    open: (String) -> NeuralModel? = NeuralModel.Companion::open
) : KeyboardFeature {
    private var model: NeuralModel? = null
    private val scheduler = RankingScheduler(
        EngineRanking(host.engine) { model },
        background,
        main,
        { rankingChoices(preferences) },
        host.contextBefore,
        host.browsing,
        host.refresh
    )
    private val loader = LanguageModelLoader(
        background,
        main,
        { resources.ready(NEURAL_MODEL)?.file(NEURAL_MODEL_FILE)?.path },
        open,
        ::replace
    )
    private val watching = resources.observe(NEURAL_MODEL, loader::refresh)

    init {
        loader.refresh()
    }

    private fun replace(next: NeuralModel?) {
        val previous = model
        model = next
        scheduler.forget()
        previous?.let { background.execute(it::close) }
    }

    override fun viewUpdated() = scheduler.refresh()

    override fun inputViewFinished() = scheduler.close()

    override fun destroyed() {
        watching.close()
        loader.close()
        scheduler.close()
        replace(null)
        (background as? ExecutorService)?.shutdown()
    }
}

class NeuralExtension : KeyboardExtension {
    override fun create(host: KeyboardHost): KeyboardFeature {
        val context: Context = host.context
        val background = Executors.newSingleThreadExecutor { Thread(it, "msime-neural").apply { isDaemon = true } }
        val preferences = SettingsStore(context).raw()
        return NeuralFeature(host, optionalResources(context), preferences, background, context.mainExecutor)
    }
}
