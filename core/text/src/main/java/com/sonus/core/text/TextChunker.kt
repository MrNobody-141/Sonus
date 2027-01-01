package com.sonus.core.text

/**
 * Splits arbitrary-length text into engine-sized chunks (ARCHITECTURE.md §7).
 *
 * Why this exists: upstream `neutts_synthesize*` speaks at most ~30 s of audio per
 * call and refuses longer text, so "no limit" input is realised here — the engine
 * is fed a *stream* of chunks, never the whole text.
 *
 * Strategy (deterministic, unit-tested):
 *  1. Split on sentence boundaries (`. ! ? …` and CJK `。！？`), keeping punctuation.
 *  2. Greedily pack sentences into chunks up to [maxChars].
 *  3. A single sentence longer than [maxChars] is split on clause punctuation,
 *     then on whitespace, then hard-cut — never silently dropped.
 * Guarantees: joining the output with single spaces reproduces the input modulo
 * whitespace normalisation; no empty chunks; order preserved.
 */
object TextChunker {

    /** ~30 s of speech ≈ 400–500 chars; 450 leaves headroom for slow voices. Tunable per voice later. */
    const val DEFAULT_MAX_CHARS = 450

    private val sentenceEnders = charArrayOf('.', '!', '?', '…', '。', '！', '？')
    private val clauseEnders = charArrayOf(',', ';', ':', '—', '–', '،', '、')

    fun chunk(text: String, maxChars: Int = DEFAULT_MAX_CHARS): List<String> {
        require(maxChars >= 20) { "maxChars too small: $maxChars" }
        val normalized = text.replace(Regex("\\s+"), " ").trim()
        if (normalized.isEmpty()) return emptyList()

        val sentences = splitSentences(normalized)
        val out = mutableListOf<String>()
        var current = StringBuilder()

        fun flush() {
            if (current.isNotEmpty()) { out += current.toString().trim(); current.clear() }
        }

        for (sentence in sentences) {
            for (piece in splitLong(sentence, maxChars)) {
                if (current.isEmpty()) {
                    current.append(piece)
                } else if (current.length + 1 + piece.length <= maxChars) {
                    current.append(' ').append(piece)
                } else {
                    flush(); current.append(piece)
                }
            }
        }
        flush()
        return out
    }

    /** Split after sentence-ending punctuation that is followed by space/end (avoids splitting decimals like 3.14). */
    internal fun splitSentences(text: String): List<String> {
        val out = mutableListOf<String>()
        var start = 0
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c in sentenceEnders) {
                val nextIsSpaceOrEnd = i + 1 >= text.length || text[i + 1].isWhitespace() ||
                    text[i + 1] in sentenceEnders
                val prevIsDigit = i > 0 && text[i - 1].isDigit()
                if (nextIsSpaceOrEnd && !(prevIsDigit && c == '.')) {
                    out += text.substring(start, i + 1).trim()
                    start = i + 1
                }
            }
            i++
        }
        if (start < text.length) out += text.substring(start).trim()
        return out.filter { it.isNotEmpty() }
    }

    /** Break one over-long sentence down to <= [maxChars] pieces without losing words. */
    internal fun splitLong(text: String, maxChars: Int): List<String> {
        if (text.length <= maxChars) return listOf(text)
        val clauses = mutableListOf<String>()
        var start = 0
        for (i in text.indices) {
            if (text[i] in clauseEnders && i + 1 < text.length && text[i + 1] == ' ') {
                clauses += text.substring(start, i + 1).trim()
                start = i + 2
            }
        }
        if (start < text.length) clauses += text.substring(start).trim()

        val out = mutableListOf<String>()
        var current = StringBuilder()
        fun push(piece: String) {
            when {
                piece.isEmpty() -> Unit
                current.isEmpty() -> current.append(piece)
                current.length + 1 + piece.length <= maxChars -> current.append(' ').append(piece)
                else -> { out += current.toString().trim(); current.clear(); current.append(piece) }
            }
        }
        for (clause in clauses.filter { it.isNotEmpty() }) {
            if (clause.length <= maxChars) push(clause)
            else for (word in clause.split(' ')) {
                if (word.length <= maxChars) push(word)
                else { // single huge token (URL etc.): hard-cut, still lossless
                    var s = 0
                    while (s < word.length) {
                        val e = minOf(s + maxChars, word.length)
                        push(word.substring(s, e)); s = e
                    }
                }
            }
        }
        if (current.isNotEmpty()) out += current.toString().trim()
        return out.filter { it.isNotEmpty() }
    }
}
