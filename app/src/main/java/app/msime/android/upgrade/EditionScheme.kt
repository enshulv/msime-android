package app.msime.android.upgrade

import app.msime.android.settings.ReleasedEdition
import app.msime.android.settings.SettingKeys

private const val WUBI_SCHEME = 2
private const val ZHUYIN_SCHEME = 3
private val WUBI_VERSIONS = listOf("wubi86", "wubi98", "wubixsj")

internal class EditionScheme(val values: Map<String, Any>, val replacement: Map<String, Any>)

internal fun editionScheme(edition: ReleasedEdition?, wubiProfile: String, values: Map<String, Any>): EditionScheme {
    val chosen = setOf(SettingKeys.InputSchema.STORAGE, SettingKeys.InputMode.STORAGE)
    val others = values - chosen
    return when (edition) {
        ReleasedEdition.WUBI -> EditionScheme(
            others - SettingKeys.InputWubiSchema.STORAGE,
            mapOf(
                SettingKeys.InputSchema.STORAGE to WUBI_SCHEME,
                SettingKeys.InputWubiSchema.STORAGE to WUBI_VERSIONS.indexOf(wubiProfile).coerceAtLeast(0)
            )
        )

        ReleasedEdition.JAPANESE -> EditionScheme(others, mapOf(SettingKeys.InputMode.STORAGE to true))

        ReleasedEdition.ZHUYIN -> EditionScheme(others, mapOf(SettingKeys.InputSchema.STORAGE to ZHUYIN_SCHEME))

        ReleasedEdition.VIETNAMESE, ReleasedEdition.TIBETAN -> EditionScheme(others, emptyMap())

        ReleasedEdition.PINYIN, null -> EditionScheme(values, emptyMap())
    }
}
