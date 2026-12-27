/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.resources

import java.util.ServiceLoader

interface ResourceProvider {
    val resources: List<ResourceSpec>
}

fun providedResources(): List<ResourceSpec> =
    ServiceLoader.load(ResourceProvider::class.java, ResourceProvider::class.java.classLoader).flatMap { it.resources }
