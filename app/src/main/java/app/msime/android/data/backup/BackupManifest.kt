package app.msime.android.data.backup

import app.msime.android.settings.boundedJson
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal class ManifestItem(val path: String, val size: Long, val crc32: Long)

internal sealed interface ParsedManifest {
    class Items(val items: List<ManifestItem>) : ParsedManifest

    class Refused(val problem: ArchiveProblem) : ParsedManifest
}

internal object BackupManifest {
    private const val FORMAT = "metasequoia-user-data"
    private const val VERSION = 1
    private const val VERSION_WITH_PACKS = 2

    fun encode(items: List<ManifestItem>): String {
        val array = JSONArray()
        for (item in items) {
            array.put(JSONObject().put("path", item.path).put("size", item.size).put("crc32", item.crc32))
        }
        val version = if (items.any { BackupPaths.isPack(it.path) }) VERSION_WITH_PACKS else VERSION
        return JSONObject().put("format", FORMAT).put("version", version).put("items", array).toString()
    }

    fun parse(text: String): ParsedManifest = try {
        val root = JSONObject(boundedJson(text))
        val version = root.getInt("version")
        when {
            root.getString("format") != FORMAT || version < VERSION -> refused(ArchiveProblem.UNKNOWN_FORMAT)
            version > VERSION_WITH_PACKS -> refused(ArchiveProblem.NEWER_VERSION)
            else -> ParsedManifest.Items(items(root.getJSONArray("items")))
        }
    } catch (e: JSONException) {
        refused(ArchiveProblem.UNKNOWN_FORMAT)
    } catch (e: NumberFormatException) {
        refused(ArchiveProblem.UNKNOWN_FORMAT)
    }

    private fun refused(problem: ArchiveProblem) = ParsedManifest.Refused(problem)

    private fun items(array: JSONArray): List<ManifestItem> = (0 until array.length()).map {
        val item = array.getJSONObject(it)
        val checksum = item.get("crc32")
        ManifestItem(
            item.getString("path"),
            item.getLong("size"),
            if (checksum is String) checksum.toLong(16) else item.getLong("crc32")
        )
    }
}
