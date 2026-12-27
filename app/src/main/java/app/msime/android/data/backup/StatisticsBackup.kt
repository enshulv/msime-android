package app.msime.android.data.backup

import app.msime.android.data.statistics.CarriedOver
import app.msime.android.data.statistics.CharCounts
import app.msime.android.data.statistics.DayStats
import app.msime.android.data.statistics.HourStats
import app.msime.android.data.statistics.Snapshot
import app.msime.android.data.statistics.StatisticsStore
import app.msime.android.data.statisticsExecutor
import app.msime.android.settings.MAX_OWN_FILE_JSON_ELEMENTS
import app.msime.android.settings.boundedJson
import java.time.DateTimeException
import java.time.LocalDate
import java.util.concurrent.Executor
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

class StatisticsBackup(private val store: StatisticsStore, private val writer: Executor = statisticsExecutor) :
    StatisticsPort {
    override fun export(): String? {
        val snapshot = writer.await { store.read() }
        if (snapshot == Snapshot()) return null
        val days = JSONArray()
        for (day in snapshot.days) days.put(encode(day))
        val hours = JSONArray()
        for (hour in snapshot.hours) {
            hours.put(
                JSONObject().put("date", hour.date.toString()).put("hour", hour.hour)
                    .put("chars", hour.chars).put("active_ms", hour.activeMillis)
            )
        }
        val result = JSONObject().put("days", days).put("hours", hours)
        snapshot.carriedOver?.let {
            result.put("carried_over", JSONObject().put("chars", it.chars).put("key_presses", it.keyPresses))
        }
        return result.toString()
    }

    override fun replace(text: String): Boolean {
        val snapshot = try {
            decode(JSONObject(boundedJson(text, MAX_OWN_FILE_JSON_ELEMENTS)))
        } catch (e: JSONException) {
            null
        } catch (e: DateTimeException) {
            null
        } ?: return false
        return writer.await { store.replace(snapshot) }
    }

    private fun encode(day: DayStats) = JSONObject()
        .put("date", day.date.toString())
        .put("chinese", day.chars.chinese)
        .put("latin", day.chars.latin)
        .put("digit", day.chars.digit)
        .put("punctuation", day.chars.punctuation)
        .put("other", day.chars.other)
        .put("active_ms", day.activeMillis)
        .put("key_presses", day.keyPresses)
        .put("first_choices", day.firstChoices)
        .put("selections", day.selections)

    private fun decode(root: JSONObject): Snapshot? {
        val days = objects(root.getJSONArray("days")).map { decodeDay(it) ?: return null }
        val hours = objects(root.getJSONArray("hours")).map { decodeHour(it) ?: return null }
        val carried = root.optJSONObject("carried_over")?.let {
            CarriedOver(count(it, "chars") ?: return null, count(it, "key_presses") ?: return null)
        }
        return Snapshot(days, hours, carried)
    }

    private fun decodeDay(day: JSONObject): DayStats? {
        val chars = CharCounts(
            small(day, "chinese") ?: return null,
            small(day, "latin") ?: return null,
            small(day, "digit") ?: return null,
            small(day, "punctuation") ?: return null,
            small(day, "other") ?: return null
        )
        return DayStats(
            LocalDate.parse(day.getString("date")),
            chars,
            count(day, "active_ms") ?: return null,
            count(day, "key_presses") ?: return null,
            count(day, "first_choices") ?: return null,
            count(day, "selections") ?: return null
        )
    }

    private fun decodeHour(hour: JSONObject): HourStats? {
        val index = small(hour, "hour")?.takeIf { it < HOURS } ?: return null
        return HourStats(
            LocalDate.parse(hour.getString("date")),
            index,
            count(hour, "chars") ?: return null,
            count(hour, "active_ms") ?: return null
        )
    }

    private fun objects(array: JSONArray) = (0 until array.length()).map { array.getJSONObject(it) }

    private fun count(source: JSONObject, name: String): Long? = source.getLong(name).takeIf { it >= 0 }

    private fun small(source: JSONObject, name: String): Int? =
        count(source, name)?.takeIf { it <= Int.MAX_VALUE }?.toInt()

    private companion object {
        const val HOURS = 24
    }
}
