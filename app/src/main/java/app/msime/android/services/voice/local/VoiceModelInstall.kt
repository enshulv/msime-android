package app.msime.android.services.voice.local

import android.content.Context
import app.msime.android.resources.InstallResult
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceState
import app.msime.android.resources.SPEECH_DETECTOR
import app.msime.android.resources.optionalResources

sealed interface VoiceModelState {
    data object Ready : VoiceModelState

    data class Missing(val bytes: Long, val failure: InstallResult?) : VoiceModelState

    data class Downloading(val received: Long, val total: Long) : VoiceModelState

    data class Unpacking(val percent: Int) : VoiceModelState
}

class VoiceModelInstall(private val resources: OptionalResources) {
    private class Pending(val total: Long, var done: Long = 0) {
        var current = ""
    }

    private var pending: Pending? = null
    private val failures = mutableMapOf<LocalAsrModel, InstallResult>()

    fun state(model: LocalAsrModel): VoiceModelState {
        val running = bundle(model).firstNotNullOfOrNull { id -> progress(id)?.let { id to it } }
        val queued = pending
        return when {
            queued != null -> fetching(queued, running?.second)
            installed(model) -> VoiceModelState.Ready
            running != null -> fetching(Pending(bytes(listOf(running.first))), running.second)
            else -> VoiceModelState.Missing(bytes(missing(model)), failures[model])
        }
    }

    fun start(model: LocalAsrModel, meteredAllowed: Boolean, done: (InstallResult) -> Unit) {
        if (pending != null) return
        val wanted = missing(model)
        failures.remove(model)
        if (wanted.isEmpty()) return done(InstallResult.INSTALLED)
        val queue = Pending(bytes(wanted))
        pending = queue
        fetch(model, queue, wanted, meteredAllowed, done)
    }

    fun cancel() {
        val queue = pending
        pending = null
        if (queue != null) {
            resources.cancel(queue.current)
        } else {
            (LocalAsrModel.values().map { it.id } + SPEECH_DETECTOR).forEach(resources::cancel)
        }
    }

    private fun fetch(
        model: LocalAsrModel,
        queue: Pending,
        wanted: List<String>,
        meteredAllowed: Boolean,
        done: (InstallResult) -> Unit
    ) {
        val id = wanted.first()
        queue.current = id
        resources.download(id, meteredAllowed) { result ->
            if (pending !== queue) return@download
            val rest = wanted.drop(1)
            if (result == InstallResult.INSTALLED && rest.isNotEmpty()) {
                queue.done += bytes(listOf(id))
                fetch(model, queue, rest, meteredAllowed, done)
                return@download
            }
            pending = null
            val quiet = result == InstallResult.INSTALLED || result == InstallResult.CANCELLED ||
                result == InstallResult.NEEDS_METERED_CONSENT
            if (!quiet) failures[model] = result
            done(result)
        }
    }

    private fun fetching(queue: Pending, running: ResourceState?): VoiceModelState = when (running) {
        is ResourceState.Unpacking ->
            VoiceModelState.Unpacking((running.done * 100 / maxOf(running.total, 1)).toInt())

        is ResourceState.Downloading -> VoiceModelState.Downloading(queue.done + running.received, queue.total)

        else -> VoiceModelState.Downloading(queue.done, queue.total)
    }

    private fun progress(id: String): ResourceState? = resources.state(id)
        .takeIf { it is ResourceState.Downloading || it is ResourceState.Unpacking }

    private fun bundle(model: LocalAsrModel) = listOf(model.id, SPEECH_DETECTOR)

    private fun installed(model: LocalAsrModel): Boolean =
        resources.ready(model.id) != null && (!model.needsDetector || resources.ready(SPEECH_DETECTOR) != null)

    private fun missing(model: LocalAsrModel) = bundle(model).filter { resources.ready(it) == null }

    private fun bytes(ids: List<String>): Long = resources.catalog.filter { it.id in ids }.sumOf { it.bytes }
}

private var shared: Pair<OptionalResources, VoiceModelInstall>? = null

fun voiceModelInstall(context: Context): VoiceModelInstall {
    val resources = optionalResources(context)
    return shared?.takeIf { it.first === resources }?.second
        ?: VoiceModelInstall(resources).also { shared = resources to it }
}
