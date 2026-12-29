/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.resources

import java.util.ServiceLoader

interface ResourceProvider {
    val resources: List<ResourceSpec>
}

fun providedResources(): List<ResourceSpec> =
    ServiceLoader.load(ResourceProvider::class.java, ResourceProvider::class.java.classLoader).flatMap { it.resources }
