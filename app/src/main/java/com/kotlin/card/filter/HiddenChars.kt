package com.kotlin.card.filter

/**
 * A glyph from Unicode's private use area. Text read out of a picture never
 * contains it, so in the alignment below it can never be mistaken for a
 * character the redactor kept.
 */
private const val HIDE = ''

/**
 * The longest text [hiddenCharacters] aligns in one piece. The alignment is
 * quadratic in time and memory (one byte per cell), so a caller with more text
 * than this splits it — by line, for a picture — before asking.
 */
const val MAX_ALIGNED_CHARS = 1_200

/**
 * Which characters of a text the redactor hides, for covering them on a picture
 * of that text rather than rewriting the text itself.
 *
 * [hidden] has one entry per `Char` of the input. [counts] is what the redactor
 * found, exactly as [RedactResult.counts] reports it.
 */
class HiddenChars(val hidden: BooleanArray, val counts: Map<SensitiveType, Int>) {
    val any: Boolean get() = hidden.any { it }
}

/**
 * Run the redactor over [text] and report which of its characters did not
 * survive.
 *
 * The redactor's output is not position-aligned with its input — an email or a
 * link is rewritten, not masked glyph for glyph — so the answer comes from a
 * longest-common-subsequence alignment of input against output, with every
 * masked position written as [HIDE]. A character of the input that the
 * alignment cannot match was masked or rewritten away. Where the same letter
 * could align in two places the choice is arbitrary, but both candidates are
 * that same letter, so what stays visible on the picture is the same either way.
 *
 * Only [MaskPolicy.cardKeepLeading] and [MaskPolicy.cardKeepTrailing] of
 * [policy] matter; its mask glyph is replaced.
 */
fun hiddenCharacters(text: String, policy: MaskPolicy): HiddenChars {
    require(text.length <= MAX_ALIGNED_CHARS) {
        "Split text longer than $MAX_ALIGNED_CHARS before aligning it"
    }
    val result = Redactor.redactAllInText(text, policy.copy(maskChar = HIDE))
    val out = result.output
    val hidden = BooleanArray(text.length)
    if (out == text) return HiddenChars(hidden, result.counts)

    // Trim what is identical at both ends; it is usually most of the text, and
    // it keeps the quadratic part small.
    var head = 0
    val shorter = minOf(text.length, out.length)
    while (head < shorter && text[head] == out[head]) head++
    var tail = 0
    while (tail < shorter - head && text[text.length - 1 - tail] == out[out.length - 1 - tail]) tail++

    val a = text.substring(head, text.length - tail)
    val b = out.substring(head, out.length - tail)
    val n = a.length
    val m = b.length
    if (m == 0) {
        for (i in 0 until n) hidden[head + i] = true
        return HiddenChars(hidden, result.counts)
    }

    // lengths[i][j] = LCS of a[i..] and b[j..], rolled into two rows; the
    // traceback needs the full table, kept as one byte per cell: which move won.
    val moves = ByteArray((n + 1) * (m + 1))
    var next = IntArray(m + 1)
    var row = IntArray(m + 1)
    for (i in n - 1 downTo 0) {
        for (j in m - 1 downTo 0) {
            val move: Byte
            val length: Int
            if (a[i] == b[j] && b[j] != HIDE) {
                length = next[j + 1] + 1
                move = MATCH
            } else if (next[j] >= row[j + 1]) {
                length = next[j]
                move = SKIP_INPUT
            } else {
                length = row[j + 1]
                move = SKIP_OUTPUT
            }
            row[j] = length
            moves[i * (m + 1) + j] = move
        }
        val swap = next
        next = row
        row = swap
        row.fill(0)
    }

    var i = 0
    var j = 0
    while (i < n && j < m) {
        when (moves[i * (m + 1) + j]) {
            MATCH -> { i++; j++ }
            SKIP_INPUT -> { hidden[head + i] = true; i++ }
            else -> j++
        }
    }
    while (i < n) hidden[head + i++] = true
    return HiddenChars(hidden, result.counts)
}

private const val MATCH: Byte = 1
private const val SKIP_INPUT: Byte = 2
private const val SKIP_OUTPUT: Byte = 3
