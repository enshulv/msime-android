package app.msime.android.services.sync

import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

internal fun parseXml(body: ByteArray): Element? {
    if (String(body, Charsets.ISO_8859_1).contains("<!DOCTYPE", ignoreCase = true)) return null
    return try {
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(body.inputStream()).documentElement
    } catch (e: Exception) {
        null
    }
}

internal val Element.localTag: String get() = tagName.substringAfter(':')

internal fun Element.children(name: String? = null): List<Element> {
    val found = mutableListOf<Element>()
    var node: Node? = firstChild
    while (node != null) {
        if (node is Element && (name == null || node.localTag == name)) found.add(node)
        node = node.nextSibling
    }
    return found
}

internal fun Element.descendants(name: String): List<Element> =
    children().flatMap { (if (it.localTag == name) listOf(it) else emptyList()) + it.descendants(name) }

internal fun Element.text(name: String): String? = descendants(name).firstOrNull()?.textContent?.trim()
