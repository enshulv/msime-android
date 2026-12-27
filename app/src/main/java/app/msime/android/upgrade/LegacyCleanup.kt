package app.msime.android.upgrade

import android.content.Context
import app.msime.android.settings.releasedPreferences
import app.msime.android.settings.upgradeRecords
import java.io.File

private val FILES = listOf(
    "bootstrap",
    "MSIME",
    "clipboard-visitor",
    "voice-models",
    "sound-packs",
    "diagnostics",
    "telemetry",
    "runtime-options.json",
    "cloud-clipboard-keystore",
    "keyboard-skin-hint.json",
    "debug",
    "notices",
    "voice-handoff",
    "bootstrap.lock"
)

private const val OLD_TEMPLATES = "CommunityLibrary.json"
private const val KEPT_TEMPLATES = "community_replies.json"

private val PREFERENCES = listOf(
    "msime_home_v1", "msime_onboarding_v1", "msime_sync_v1", "msime_auth_pending", "msime_ai_skin",
    "msime_install_notice_v1", "statistics-authentication", "android-clipboard-mode", "android-clipboard-capture",
    "android-input-modes", "android-emoji-recents", "android-symbol-recents", "keyboard-layout-hint",
    "msime_account_session_v2", "msime_account_session_v1",
    "msime_anonymous_session_v1", "msime_anonymous_account_v1", "learning-keystore"
)

fun keepsReleasedContent(context: Context, files: File = context.filesDir): Boolean {
    val legacy = LegacyData(files)
    val counted = LeftBehind(legacy, files, File(context.cacheDir, "upgrade"), releasedPreferences(context)).content()
    val records = upgradeRecords(context)
    val gaveUpPacks = gaveUp(records, Category.PACKS)
    val packsWaiting = packsOnlyThere(legacy, files).any { !gaveUpPacks || !isPackKind(it.parentFile!!) }
    return packsWaiting || anyNotYetBroughtOver(counted.map { it.stored } + recordedContentLeftBehind(records, legacy))
}

fun removeReleasedData(context: Context, files: File = context.filesDir): Boolean {
    val records = upgradeRecords(context)
    if (!releasedDataSettled(records) || keepsFailedKinds(records)) return false
    if (keepsReleasedContent(context, files)) return false
    val templates = File(files, OLD_TEMPLATES)
    if (templates.isFile) templates.renameTo(File(files, KEPT_TEMPLATES))
    for (name in FILES) File(files, name).deleteRecursively()
    for (name in PREFERENCES) context.deleteSharedPreferences(name)
    return true
}
