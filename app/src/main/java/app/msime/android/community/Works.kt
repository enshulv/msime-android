/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import app.msime.android.skin.SkinDesign

data class Search(val words: String = "", val category: SkinCategory? = null)

enum class SkinCategory(val id: String) {
    NATURE("nature"),
    GUOFENG("guofeng"),
    ACG("acg"),
    CUTE("cute"),
    FOOD("food"),
    TECH("tech"),
    MINIMAL("minimal"),
    OTHER("other")
}

enum class ResourceKind(val id: String) { DICTIONARY("dictionary"), PHRASE("phrase") }

data class SharedWord(val kind: String, val code: String, val word: String, val weight: Long)

sealed interface ResourceContent {
    data class Words(val words: List<SharedWord>) : ResourceContent

    data class Phrases(val texts: List<String>) : ResourceContent
}

sealed interface Work {
    val id: String
    val name: String
    val description: String
    val author: String
}

data class SkinWork(
    override val id: String,
    override val name: String,
    override val description: String,
    override val author: String,
    val category: SkinCategory,
    val downloads: Long,
    val design: SkinDesign
) : Work

data class ResourceWork(
    override val id: String,
    override val name: String,
    override val description: String,
    override val author: String,
    val revision: Long,
    val content: ResourceContent
) : Work

class Page<out T>(val works: List<T>, val received: Int, val hasMore: Boolean)

enum class CommunityError { NOT_ALLOWED, OFFLINE, RATE_LIMITED, GONE, SERVER, BAD_RESPONSE }

sealed interface Answer<out T> {
    data class Got<T>(val value: T) : Answer<T>

    data class Failed(val error: CommunityError) : Answer<Nothing>
}
