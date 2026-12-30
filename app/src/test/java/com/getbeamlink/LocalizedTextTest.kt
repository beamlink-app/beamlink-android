package com.getbeamlink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Text on screen comes from string resources, and every text exists in both languages. */
class LocalizedTextTest {
    /** Names whose default (English) text is Korean on purpose: a language is listed in its own name. */
    private val koreanInDefault = setOf("language_korean")

    @Test
    fun kotlinLiteralsHaveNoKoreanText() {
        val sources = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("no Kotlin sources found", sources.size > 40)
        val found = sources.flatMap { file ->
            LiteralScanner(file.readText()).koreanLines().map { line -> "${file.path}:$line" }
        }
        assertEquals("move this text to values/ and values-ko/strings.xml", emptyList<String>(), found)
    }

    @Test
    fun theScannerReadsLiteralsNotComments() {
        val quote = "\""
        val source = listOf(
            "// ${quote}주석$quote",
            "/* /* ${quote}주석$quote */ 주석 */ val a = '\"' // 주석",
            "val b = ${quote}글$quote",
            "val c = $quote\${if (x) { ${quote}글$quote } else ${quote}a$quote} // b$quote",
            "val d = $quote\\$quote 글$quote",
            "val e = $quote$quote$quote",
            "  글 $quote",
            "$quote$quote$quote // 주석",
            "val f = '글'",
            "val g = ${quote}http://a$quote // 주석",
        ).joinToString("\n")
        assertEquals(listOf(3, 4, 5, 7, 9), LiteralScanner(source).koreanLines())
    }

    @Test
    fun bothLanguagesHaveTheSameTextsAndPlaceholders() {
        val english = texts("values")
        val korean = texts("values-ko")
        assertTrue("no strings found", english.size > 100)
        assertEquals("missing in values-ko", emptySet<String>(), english.keys - korean.keys)
        assertEquals("missing in values", emptySet<String>(), korean.keys - english.keys)

        // A plural has as many forms as its language needs; each form takes the same arguments.
        val different = english.keys.filter { name ->
            (english.getValue(name) + korean.getValue(name)).map(::placeholders).distinct().size != 1
        }
        assertEquals("placeholders differ", emptyList<String>(), different)
    }

    @Test
    fun defaultTextsAreNotKorean() {
        val korean = texts("values").filterValues { forms -> forms.any { it.any(::isHangul) } }.keys
        assertEquals(koreanInDefault, korean)
    }

    /** Translatable strings and plurals of one language: name to its forms (one for a string). */
    private fun texts(folder: String): Map<String, List<String>> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/$folder/strings.xml")).documentElement
        fun elements(parent: Element, tag: String) =
            parent.getElementsByTagName(tag).let { nodes -> (0 until nodes.length).map { nodes.item(it) as Element } }
        fun translatable(element: Element) = element.getAttribute("translatable") != "false"
        return elements(root, "string").filter(::translatable)
            .associate { it.getAttribute("name") to listOf(it.textContent) } +
            elements(root, "plurals").filter(::translatable)
                .associate { "plurals/" + it.getAttribute("name") to elements(it, "item").map(Element::getTextContent) }
    }

    private fun placeholders(text: String): List<String> =
        Regex("%(\\d+\\$)?[-#+ 0,(]*\\d*(\\.\\d+)?[a-zA-Z]").findAll(text).map { it.value }.sorted().toList()
}

private fun isHangul(char: Char): Boolean = Character.UnicodeScript.of(char.code) == Character.UnicodeScript.HANGUL

/** Finds Korean inside string and character literals: templates, raw strings and nested comments included. */
private class LiteralScanner(private val source: String) {
    private var at = 0
    private val hits = sortedSetOf<Int>()

    fun koreanLines(): List<Int> {
        code(inTemplate = false)
        return hits.map { hit -> source.substring(0, hit).count { it == '\n' } + 1 }.distinct()
    }

    private fun code(inTemplate: Boolean) {
        var depth = 0
        while (at < source.length) {
            when {
                source.startsWith("//", at) -> at = source.indexOf('\n', at).takeIf { it >= 0 } ?: source.length
                source.startsWith("/*", at) -> comment()
                source.startsWith(RAW, at) -> string(RAW)
                source[at] == '"' -> string("\"")
                source[at] == '\'' -> character()
                source[at] == '}' && inTemplate && depth == 0 -> {
                    at++
                    return
                }
                else -> {
                    if (source[at] == '{') depth++
                    if (source[at] == '}') depth--
                    at++
                }
            }
        }
    }

    private fun comment() {
        var depth = 0
        do {
            when {
                source.startsWith("/*", at) -> { depth++; at += 2 }
                source.startsWith("*/", at) -> { depth--; at += 2 }
                else -> at++
            }
        } while (depth > 0 && at < source.length)
    }

    private fun string(quote: String) {
        at += quote.length
        while (at < source.length && !source.startsWith(quote, at)) {
            when {
                source.startsWith("\${", at) -> {
                    at += 2
                    code(inTemplate = true)
                }
                source[at] == '\\' && quote != RAW -> at += 2
                else -> literal()
            }
        }
        at += quote.length
        // A raw string may end in quotes of its own.
        if (quote == RAW) while (at < source.length && source[at] == '"') at++
    }

    private fun character() {
        at++
        while (at < source.length && source[at] != '\'') if (source[at] == '\\') at += 2 else literal()
        at++
    }

    private fun literal() {
        if (isHangul(source[at])) hits += at
        at++
    }

    private companion object {
        const val RAW = "\"\"\""
    }
}
