package app.msime.android.upgrade

import app.msime.android.data.statistics.CarriedOver
import app.msime.android.data.statistics.CharCounts
import app.msime.android.data.statistics.DayStats
import app.msime.android.data.statistics.HourStats
import app.msime.android.data.statistics.Snapshot
import app.msime.android.settings.MAX_OWN_FILE_JSON_ELEMENTS
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.boundedJson
import java.time.LocalDate
import org.json.JSONObject

private val COUNTED = listOf("han", "latin", "number", "punctuation")

internal class OldStatistics(val settings: Map<String, Any>, val snapshot: Snapshot)

internal fun planStatistics(file: String): OldStatistics {
    val old = JSONObject(boundedJson(file, MAX_OWN_FILE_JSON_ELEMENTS))
    val totals = old.group("days")
    val details = old.group("dailyDetails")
    val dates = (totals.keys().asSequence() + details.keys().asSequence()).toSortedSet()
    val days = dates.map { day(old, it) }
    val hours = old.group("dailyHours").let { hourly ->
        hourly.keys().asSequence().sorted().flatMap { date ->
            val chars = hourly.getJSONArray(date)
            (0 until chars.length()).asSequence()
                .filter { chars.getLong(it) > 0 }
                .map { HourStats(LocalDate.parse(date), it, chars.getLong(it), 0) }
        }.toList()
    }
    val earlier = old.optLong("total") - dates.sumOf { totals.optLong(it) }
    val settings = LinkedHashMap<String, Any>()
    (old.opt("enabled") as? Boolean)?.let { settings[SettingKeys.StatisticsEnabled.STORAGE] = it }
    (old.opt("retention") as? String)?.takeIf { it in SettingKeys.StatisticsRetention.VALUES }
        ?.let { settings[SettingKeys.StatisticsRetention.STORAGE] = it }
    return OldStatistics(settings, Snapshot(days, hours, earlier.takeIf { it > 0 }?.let { CarriedOver(it, 0) }))
}

private fun day(old: JSONObject, date: String): DayStats {
    val characters = old.group("dailyDetails").group(date).group("characters")
    val (chinese, latin, digit, punctuation) = COUNTED.map { characters.optInt(it) }
    val counted = chinese + latin + digit + punctuation
    val total = old.group("days").optInt(date, characters.keys().asSequence().sumOf { characters.optInt(it) })
    val keys = old.group("dailyKeys").group(date)
    return DayStats(
        LocalDate.parse(date),
        CharCounts(chinese, latin, digit, punctuation, (total - counted).coerceAtLeast(0)),
        old.group("dailyActiveMs").optLong(date),
        keys.keys().asSequence().sumOf { keys.optLong(it) },
        0,
        0
    )
}
