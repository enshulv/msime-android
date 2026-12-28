package app.msime.android.services.sync

import app.msime.android.net.FailureKind
import java.io.File

class MemoryStore {
    val files = linkedMapOf<String, ByteArray>()
    val failing = mutableSetOf<String>()
    val calls = mutableListOf<String>()

    internal val store = object : RemoteStore {
        override fun list(directory: String): Remote<List<RemoteEntry>> {
            calls.add("list $directory")
            if ("list $directory" in failing) return Remote.Failed(500, "", FailureKind.REJECTED)
            val prefix = "$directory/"
            return Remote.Ok(
                files.filterKeys { it.startsWith(prefix) && '/' !in it.removePrefix(prefix) }
                    .map { RemoteEntry(it.key.removePrefix(prefix), it.value.size.toLong()) }
            )
        }

        override fun download(path: String, target: File): Remote<Unit> {
            calls.add("get $path")
            if ("get $path" in failing) return Remote.Failed(500, "", FailureKind.REJECTED)
            val bytes = files[path] ?: return Remote.Failed(404, "", FailureKind.REJECTED)
            target.writeBytes(bytes)
            return Remote.Ok(Unit)
        }

        override fun upload(path: String, source: File, proceed: () -> Boolean): Remote<Unit> {
            calls.add("put $path")
            if ("put $path" in failing || failing.any { it == "put-suffix" && path.endsWith(".json") }) {
                return Remote.Failed(507, "full", FailureKind.REJECTED)
            }
            files[path] = source.readBytes()
            return Remote.Ok(Unit)
        }

        override fun delete(path: String): Remote<Unit> {
            calls.add("delete $path")
            files.remove(path)
            return Remote.Ok(Unit)
        }

        override fun test(): ConnectionStatus = ConnectionStatus.Connected
    }
}
