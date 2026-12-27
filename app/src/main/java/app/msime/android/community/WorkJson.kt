/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import app.msime.android.skin.SkinDesign
import org.json.JSONArray
import org.json.JSONObject

private const val LONGEST_NAME = 32
private const val LONGEST_DESCRIPTION = 280
private const val LONGEST_AUTHOR = 128
private const val MOST_ITEMS_PER_PAGE = 20
private const val MOST_WORDS = 128
private const val LONGEST_CODE = 256
private const val LONGEST_WORD = 1024
private const val MOST_PHRASES = 200
private const val LONGEST_PHRASE = 2000

private val UUID = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

internal fun workId(text: String): String? = text.takeIf { UUID.matches(it) && it.any { c -> c != '0' && c != '-' } }
    ?.lowercase()

internal fun <T : Any> pageOf(reply: JSONObject, key: String, work: (JSONObject) -> T?): Page<T>? {
    val items = reply.optJSONArray(key)?.takeIf { it.length() <= MOST_ITEMS_PER_PAGE } ?: return null
    val works = items.objects().mapNotNull(work)
    return Page(works, items.length(), reply.opt("has_more") == true)
}

internal fun skinWork(item: JSONObject, design: (JSONObject) -> SkinDesign?): SkinWork? {
    val head = head(item) ?: return null
    val drawn = item.optJSONObject("design")?.let(design) ?: return null
    val category = SkinCategory.entries.firstOrNull { it.id == item.opt("category") } ?: SkinCategory.OTHER
    val downloads = item.optLong("downloads").coerceAtLeast(0)
    return SkinWork(head.id, head.name, head.description, head.author, category, downloads, drawn)
}

internal fun resourceWork(item: JSONObject, kind: ResourceKind): ResourceWork? {
    if (item.opt("kind") != kind.id) return null
    val head = head(item) ?: return null
    val revision = item.optLong("revision")
    if (revision < 1) return null
    val content = item.optJSONObject("content")?.let { content(it, kind) } ?: return null
    return ResourceWork(head.id, head.name, head.description, head.author, revision, content)
}

private class Head(val id: String, val name: String, val description: String, val author: String)

private fun head(item: JSONObject): Head? {
    val id = item.text("id")?.let(::workId) ?: return null
    val name = item.text("name")?.takeIf { it.isLine(LONGEST_NAME) } ?: return null
    val author = item.text("author")?.takeIf { it.isLine(LONGEST_AUTHOR) } ?: return null
    val description = item.text("description").orEmpty()
    if (description.characters() > LONGEST_DESCRIPTION || !description.controlsOnly("\n\t")) return null
    return Head(id, name, description, author)
}

private fun content(json: JSONObject, kind: ResourceKind): ResourceContent? = when (kind) {
    ResourceKind.DICTIONARY ->
        json.optJSONArray("entries")?.objects()?.mapNotNull(::sharedWord)
            ?.distinctBy { Triple(it.kind, it.code, it.word) }?.take(MOST_WORDS)
            ?.takeIf { it.isNotEmpty() }?.let(ResourceContent::Words)

    ResourceKind.PHRASE ->
        json.optJSONArray("phrases")?.objects()?.mapNotNull(::sharedPhrase)
            ?.distinct()?.take(MOST_PHRASES)
            ?.takeIf { it.isNotEmpty() }?.let(ResourceContent::Phrases)
}

private fun sharedWord(entry: JSONObject): SharedWord? {
    val kind = entry.text("kind")?.takeIf { it.isLine(LONGEST_NAME) } ?: return null
    val code = entry.text("code")?.takeIf { it.isFilled(LONGEST_CODE) } ?: return null
    val word = entry.text("word")?.takeIf { it.isFilled(LONGEST_WORD) } ?: return null
    val weight = entry.optLong("weight", -1)
    return if (weight < 0) null else SharedWord(kind, code, word, weight)
}

private fun sharedPhrase(entry: JSONObject): String? = entry.text("text")?.takeIf {
    it.isNotBlank() && it.length <= LONGEST_PHRASE && it.controlsOnly("\n")
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

private fun JSONObject.text(key: String): String? = opt(key) as? String

private fun String.characters(): Int = codePointCount(0, length)

private fun String.controlsOnly(allowed: String): Boolean = none { it.isISOControl() && it !in allowed }

private fun String.isFilled(longest: Int): Boolean = isNotEmpty() && characters() <= longest && controlsOnly("")

private fun String.isLine(longest: Int): Boolean = isFilled(longest) && trim() == this
