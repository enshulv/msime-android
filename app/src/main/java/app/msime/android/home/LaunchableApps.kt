/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Intent
import android.content.pm.PackageManager

fun launchableApps(packages: PackageManager): Map<String, String> {
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return packages.queryIntentActivities(launcher, 0)
        .map { it.activityInfo.applicationInfo }
        .distinctBy { it.packageName }
        .map { it.packageName to packages.getApplicationLabel(it).toString() }
        .sortedBy { (_, label) -> label.lowercase() }
        .toMap()
}
