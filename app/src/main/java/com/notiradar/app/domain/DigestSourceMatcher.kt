package com.notiradar.app.domain

import java.text.Normalizer
import java.util.Locale

internal class DigestSourceMatcher(messages: List<DigestInputMessage>) {
    private val byGroup = messages.groupBy { it.group }
    private val groupsByNormalizedName = byGroup.keys.groupBy(::normalizeText)
    private val normalizedContent = messages.associateWith { normalizeQuote(it.content) }

    fun match(group: String, quote: String): DigestEvidence? {
        val normalized = normalizeQuote(quote)
        if (normalized.isEmpty()) return null
        val actualGroup = if (group in byGroup) group else {
            groupsByNormalizedName[normalizeText(group)]?.singleOrNull() ?: return null
        }
        val candidates = byGroup.getValue(actualGroup)
        if (candidates.any { quote in it.content }) return DigestEvidence(actualGroup, quote)
        val closest = candidates.filter { normalized in normalizedContent.getValue(it) }
            .minByOrNull { it.content.length } ?: return null
        return DigestEvidence(actualGroup, closest.content)
    }

    private companion object {
        val whitespace = Regex("""[\s\p{Z}]+""")
        // Keep punctuation that changes numbers such as 17:00 or 2.5.
        val decorativePunctuation = Regex("""[,、!?"'“”‘’;…()\[\]{}《》〈〉]|(?<!\d)[.:]|[.:](?!\d)""")

        fun normalizeText(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace(whitespace, "")

        fun normalizeQuote(text: String): String = normalizeText(text)
            .replace('。', '.')
            .replace(decorativePunctuation, "")
    }
}

internal data class DigestEvidence(val group: String, val quote: String)
