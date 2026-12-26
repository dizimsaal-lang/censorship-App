package com.example.censorship

/**
 * Character span within raw text identified as a blacklisted term.
 * [startIndex] is inclusive and [endIndex] is exclusive in the original raw string.
 */
data class TextMatchSpan(
    val startIndex: Int,
    val endIndex: Int,
    val matchedWord: String
)

/**
 * Parsed blacklist partitioned into normalized single terms, multi-word phrases, and blocked domain substrings.
 */
data class CompiledBlacklist(
    val singleWords: Set<String>,
    val phrases: List<List<String>>,
    val domainRules: Set<String>
)

/**
 * Shared text normalization and matching utility used across Pebble's Accessibility, OCR, and Audio engines.
 */
object CensorMatcher {

    private val RESTRICTED_ADULT_DOMAINS = setOf(
        "pornhub.com",
        "xvideos.com",
        "xnxx.com",
        "xhamster.com",
        "redtube.com",
        "youporn.com",
        "onlyfans.com",
        "chaturbate.com",
        "brazzers.com",
        "rule34.xxx"
    )

    private val RESTRICTED_OMNIBOX_KEYWORDS = setOf(
        "pornhub",
        "xvideos",
        "xnxx",
        "xhamster",
        "redtube",
        "youporn",
        "onlyfans",
        "chaturbate",
        "brazzers",
        "rule34"
    )

    private val LEET_MAP = mapOf(
        '4' to 'a',
        '@' to 'a',
        '0' to 'o',
        '3' to 'e',
        '1' to 'i',
        '!' to 'i',
        '$' to 's',
        '5' to 's',
        '7' to 't'
    )

    private val OBFUSCATION_SEPARATORS = setOf('*', '.', '-', '_', '~', '\u200B', '\u200C', '\u200D', '\uFEFF')

    /**
     * Converts leetspeak characters and strips non-alphanumeric noise into a lowercase canonical form.
     */
    fun normalizeTerm(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw.lowercase()) {
            val mapped = LEET_MAP[ch] ?: ch
            if (mapped.isLetterOrDigit()) {
                sb.append(mapped)
            }
        }
        return sb.toString()
    }

    /**
     * Compiles user-configured raw blacklist entries into normalized single words, phrases, and domain filters.
     */
    fun compileBlacklist(rawEntries: Collection<String>): CompiledBlacklist {
        val singleWords = linkedSetOf<String>()
        val phrases = mutableListOf<List<String>>()
        val domains = linkedSetOf<String>()

        for (entry in rawEntries) {
            val trimmed = entry.trim().lowercase()
            if (trimmed.isEmpty()) continue

            if (trimmed.contains('.') && !trimmed.contains(' ')) {
                domains.add(trimmed)
                val normalizedDomain = normalizeTerm(trimmed)
                if (normalizedDomain.length >= 4) {
                    singleWords.add(normalizedDomain)
                }
                continue
            }

            val parts = trimmed.split(Regex("\\s+")).map { normalizeTerm(it) }.filter { it.isNotEmpty() }
            if (parts.size == 1) {
                singleWords.add(parts[0])
            } else if (parts.size > 1) {
                phrases.add(parts)
                val joined = parts.joinToString("")
                if (joined.length >= 4) {
                    singleWords.add(joined)
                }
            }
        }
        return CompiledBlacklist(singleWords = singleWords, phrases = phrases, domainRules = domains)
    }

    /**
     * Finds exact raw character spans in [rawText] that match any term in [blacklist].
     * Detects normal words, compound/leetspeak tokens (e.g. "p@ssw0rd"), spaced obfuscations
     * (e.g. "p a s s w o r d"), and multi-word phrases without smearing adjacent normal words.
     */
    fun findVisualMatches(rawText: String, blacklist: CompiledBlacklist): List<TextMatchSpan> {
        if (rawText.isBlank()) return emptyList()
        if (blacklist.singleWords.isEmpty() && blacklist.phrases.isEmpty()) return emptyList()

        val matches = mutableListOf<TextMatchSpan>()
        val tokens = tokenizeWithIndices(rawText)

        // 1. Check individual tokens (and compact normalized forms)
        val normalizedTokens = ArrayList<Pair<TokenSpan, String>>(tokens.size)
        for (token in tokens) {
            val norm = normalizeTokenForVisual(token.raw)
            normalizedTokens.add(token to norm)
            if (norm.isEmpty()) continue

            for (bad in blacklist.singleWords) {
                if (isTokenMatch(norm, bad)) {
                    matches.add(TextMatchSpan(token.start, token.end, bad))
                    break
                }
            }
        }

        // 2. Check multi-word blacklisted phrases across adjacent tokens
        for (phraseParts in blacklist.phrases) {
            val size = phraseParts.size
            if (normalizedTokens.size < size) continue
            for (i in 0..(normalizedTokens.size - size)) {
                var allMatch = true
                for (j in 0 until size) {
                    if (normalizedTokens[i + j].second != phraseParts[j]) {
                        allMatch = false
                        break
                    }
                }
                if (allMatch) {
                    val start = normalizedTokens[i].first.start
                    val end = normalizedTokens[i + size - 1].first.end
                    matches.add(TextMatchSpan(start, end, phraseParts.joinToString(" ")))
                }
            }
        }

        // 3. Check spaced-out single-character runs (e.g. "s e c r e t" or "p 4 s s w 0 r d")
        var runStart = 0
        while (runStart < normalizedTokens.size) {
            val (firstToken, firstNorm) = normalizedTokens[runStart]
            if (firstNorm.length in 1..2 && firstToken.raw.length <= 3) {
                var runEnd = runStart
                while (runEnd + 1 < normalizedTokens.size) {
                    val nextNorm = normalizedTokens[runEnd + 1].second
                    if (nextNorm.length in 1..2 && normalizedTokens[runEnd + 1].first.raw.length <= 3) {
                        runEnd++
                    } else {
                        break
                    }
                }
                if (runEnd - runStart >= 2) {
                    val collapsed = StringBuilder()
                    val charToTokenIdx = mutableListOf<Int>()
                    for (idx in runStart..runEnd) {
                        val norm = normalizedTokens[idx].second
                        for (c in norm) {
                            collapsed.append(c)
                            charToTokenIdx.add(idx)
                        }
                    }
                    val combinedStr = collapsed.toString()
                    for (bad in blacklist.singleWords) {
                        if (bad.length < 3) continue
                        val pos = combinedStr.indexOf(bad)
                        if (pos != -1 && pos + bad.length - 1 < charToTokenIdx.size) {
                            val startTok = normalizedTokens[charToTokenIdx[pos]].first
                            val endTok = normalizedTokens[charToTokenIdx[pos + bad.length - 1]].first
                            matches.add(TextMatchSpan(startTok.start, endTok.end, bad))
                        }
                    }
                }
                runStart = runEnd + 1
            } else {
                runStart++
            }
        }

        return mergeOverlappingSpans(matches)
    }

    /**
     * Checks transcribed spoken text from Vosk ASR against [blacklist] using word boundaries
     * so benign substrings (e.g. "hello" vs "hell") do not false-trigger audio bleeps.
     */
    fun findSpokenMatch(spokenText: String, blacklist: CompiledBlacklist): String? {
        if (spokenText.isBlank()) return null
        val words = spokenText.lowercase()
            .split(Regex("\\s+"))
            .map { normalizeTerm(it) }
            .filter { it.isNotEmpty() }

        if (words.isEmpty()) return null

        for (word in words) {
            for (bad in blacklist.singleWords) {
                if (isSpokenTokenMatch(word, bad)) {
                    return bad
                }
            }
        }

        for (phrase in blacklist.phrases) {
            val size = phrase.size
            if (words.size < size) continue
            for (i in 0..(words.size - size)) {
                var ok = true
                for (j in 0 until size) {
                    if (words[i + j] != phrase[j]) {
                        ok = false
                        break
                    }
                }
                if (ok) return phrase.joinToString(" ")
            }
        }
        return null
    }

    /**
     * Checks whether a browser address bar string matches a built-in explicit domain,
     * a restricted omnibox search query, or a user-configured blocked domain rule (e.g. "reddit.com").
     */
    fun findRestrictedDomainMatch(addressText: String, blacklist: CompiledBlacklist): String? {
        val candidate = addressText.trim().lowercase()
        if (candidate.isEmpty() || candidate.contains('\n') || candidate.length > 180) return null

        val queryTokens = candidate.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        for (keyword in RESTRICTED_OMNIBOX_KEYWORDS) {
            if (keyword in queryTokens) {
                return keyword
            }
        }

        // Only apply URL domain matching when the omnibox text looks like a domain/URL
        val looksLikeUrl = candidate.contains('.') && !candidate.contains(' ')
        if (!looksLikeUrl) return null

        val hostPortion = candidate
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore(':')

        for (domain in RESTRICTED_ADULT_DOMAINS) {
            if (hostPortion == domain || hostPortion.endsWith(".$domain")) {
                return domain
            }
        }
        if (hostPortion.endsWith(".xxx") || hostPortion.endsWith(".adult") || hostPortion.endsWith(".porn")) {
            return hostPortion
        }
        for (rule in blacklist.domainRules) {
            if (hostPortion == rule || hostPortion.endsWith(".$rule")) {
                return rule
            }
        }
        return null
    }

    private fun isTokenMatch(normalizedToken: String, badWord: String): Boolean {
        if (normalizedToken == badWord) return true
        // Avoid false positives like "class" matching "ass" on short <= 3-char filter words
        if (badWord.length <= 3) {
            return false
        }
        return normalizedToken.contains(badWord)
    }

    private fun isSpokenTokenMatch(spokenWord: String, badWord: String): Boolean {
        if (spokenWord == badWord) return true
        if (badWord.length <= 3) {
            return spokenWord == "${badWord}s"
        }
        return spokenWord == "${badWord}s" ||
            spokenWord == "${badWord}ed" ||
            spokenWord == "${badWord}ing" ||
            spokenWord == "${badWord}er" ||
            (spokenWord.length <= badWord.length + 4 && spokenWord.startsWith(badWord))
    }

    private fun normalizeTokenForVisual(rawToken: String): String {
        val sb = StringBuilder(rawToken.length)
        val lower = rawToken.lowercase()
        for (i in lower.indices) {
            val ch = lower[i]
            if (ch in OBFUSCATION_SEPARATORS) continue
            // Treat '!' as leetspeak 'i' only inside or before another character, not trailing punctuation
            if (ch == '!') {
                val hasLetterAfter = (i + 1 < lower.length) && lower[i + 1].isLetterOrDigit()
                if (hasLetterAfter) sb.append('i')
                continue
            }
            val mapped = LEET_MAP[ch] ?: ch
            if (mapped.isLetterOrDigit()) {
                sb.append(mapped)
            }
        }
        return sb.toString()
    }

    private data class TokenSpan(val raw: String, val start: Int, val end: Int)

    private fun tokenizeWithIndices(text: String): List<TokenSpan> {
        val result = mutableListOf<TokenSpan>()
        var idx = 0
        val n = text.length
        while (idx < n) {
            while (idx < n && text[idx].isWhitespace()) idx++
            if (idx >= n) break
            val start = idx
            while (idx < n && !text[idx].isWhitespace()) idx++
            result.add(TokenSpan(text.substring(start, idx), start, idx))
        }
        return result
    }

    private fun mergeOverlappingSpans(spans: List<TextMatchSpan>): List<TextMatchSpan> {
        if (spans.size <= 1) return spans
        val sorted = spans.sortedBy { it.startIndex }
        val merged = mutableListOf(sorted[0])
        for (i in 1 until sorted.size) {
            val current = sorted[i]
            val prev = merged.last()
            if (current.startIndex <= prev.endIndex) {
                merged[merged.lastIndex] = prev.copy(
                    endIndex = maxOf(prev.endIndex, current.endIndex)
                )
            } else {
                merged.add(current)
            }
        }
        return merged
    }
}
