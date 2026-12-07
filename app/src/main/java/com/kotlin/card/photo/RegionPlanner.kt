package com.kotlin.card.photo

import com.kotlin.card.filter.MAX_ALIGNED_CHARS
import com.kotlin.card.filter.MaskPolicy
import com.kotlin.card.filter.SensitiveType
import com.kotlin.card.filter.hiddenCharacters

/**
 * A rectangle in image pixels. Plain Kotlin rather than `android.graphics.RectF`
 * so the planning below runs in JVM unit tests.
 */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom

    fun union(other: Box): Box = Box(
        minOf(left, other.left), minOf(top, other.top),
        maxOf(right, other.right), maxOf(bottom, other.bottom)
    )

    fun inflate(by: Float): Box = Box(left - by, top - by, right + by, bottom + by)

    fun offset(dx: Float, dy: Float): Box = Box(left + dx, top + dy, right + dx, bottom + dy)

    /** Intersection over union, 0 when the two do not touch. */
    fun overlap(other: Box): Float {
        val w = minOf(right, other.right) - maxOf(left, other.left)
        val h = minOf(bottom, other.bottom) - maxOf(top, other.top)
        if (w <= 0f || h <= 0f) return 0f
        val shared = w * h
        return shared / (width * height + other.width * other.height - shared)
    }

    companion object {
        /** The box spanned by two corners given in any order. */
        fun spanning(x1: Float, y1: Float, x2: Float, y2: Float): Box =
            Box(minOf(x1, x2), minOf(y1, y2), maxOf(x1, x2), maxOf(y1, y2))
    }
}

/**
 * Text read out of a picture, one entry in [boxes] per `Char` of [text]: where
 * that character sits, or null for a separator the reader inserted itself (the
 * space between two words, the line break between two lines).
 */
class OcrBlock(val text: String, val boxes: List<Box?>) {
    init {
        require(text.length == boxes.size) { "One box per character" }
    }
}

/** What to cover, and what was found, for one picture. */
class RegionPlan(val regions: List<Box>, val counts: Map<SensitiveType, Int>)

/**
 * Characters that may sit between two hidden ones inside a single cover: the
 * dash in a phone number, the spaces in a card number, the dots in an IP. A
 * cover that stops at each of them reads as several boxes over one value.
 */
private fun isBridge(c: Char): Boolean = c == ' ' || c == '-' || c == '.' || c == '/' || c == ' '

/**
 * Decide which parts of a picture to cover, from the text read out of it.
 *
 * Each block runs through the same redactor as typed text, so a picture is
 * covered by exactly the rules the Text and Card screens use — including the
 * Reveal setting for card numbers. The characters the redactor hides become
 * covers, one per hidden run on each line, padded so the edges of the glyphs do
 * not show.
 */
fun planRegions(blocks: List<OcrBlock>, policy: MaskPolicy): RegionPlan {
    val regions = ArrayList<Box>()
    val counts = LinkedHashMap<SensitiveType, Int>()
    for (block in blocks) {
        for (piece in alignable(block)) {
            if (piece.text.isBlank()) continue
            val found = hiddenCharacters(piece.text, policy)
            for ((type, count) in found.counts) counts[type] = (counts[type] ?: 0) + count
            if (found.any) regions += coversFor(piece, found.hidden)
        }
    }
    return RegionPlan(dedupe(regions), counts)
}

/**
 * [block] itself when it is short enough to align in one go, otherwise its
 * lines, and any line still too long in fixed-size pieces. Splitting can only
 * lose context that spans the cut — a label on one line and its value on the
 * next — never a value on a single line shorter than the piece.
 */
private fun alignable(block: OcrBlock): List<OcrBlock> {
    if (block.text.length <= MAX_ALIGNED_CHARS) return listOf(block)
    val pieces = ArrayList<OcrBlock>()
    var start = 0
    fun emit(from: Int, until: Int) {
        var first = from
        while (first < until) {
            val last = minOf(until, first + MAX_ALIGNED_CHARS)
            pieces += OcrBlock(block.text.substring(first, last), block.boxes.subList(first, last))
            first = last
        }
    }
    for (index in block.text.indices) {
        if (block.text[index] == '\n') {
            emit(start, index)
            start = index + 1
        }
    }
    emit(start, block.text.length)
    return pieces
}

private fun coversFor(block: OcrBlock, hidden: BooleanArray): List<Box> {
    val covers = ArrayList<Box>()
    val text = block.text
    var run: Box? = null
    var index = 0
    fun close() {
        run?.let { box -> covers += box.inflate(maxOf(2f, box.height * 0.15f)) }
        run = null
    }
    while (index < text.length) {
        val c = text[index]
        when {
            c == '\n' -> close()
            hidden[index] -> {
                val box = block.boxes[index]
                if (box != null) run = run?.union(box) ?: box
            }
            isBridge(c) && run != null -> {
                // Keep the run open only if the next character that is not a
                // bridge, on this line, is hidden too.
                var ahead = index + 1
                while (ahead < text.length && isBridge(text[ahead])) ahead++
                if (ahead >= text.length || text[ahead] == '\n' || !hidden[ahead]) close()
            }
            else -> close()
        }
        index++
    }
    close()
    return covers
}

/** Drop covers that duplicate one already planned, as overlapping reads produce. */
private fun dedupe(regions: List<Box>): List<Box> {
    val kept = ArrayList<Box>(regions.size)
    for (box in regions) {
        if (kept.none { it.overlap(box) > 0.6f }) kept += box
    }
    return kept
}
