package com.kotlin.card.photo

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Reads the text in a picture, on the device.
 *
 * ML Kit's *bundled* Latin recogniser: the model ships inside the app, so this
 * works offline from the first launch and never waits on a model download. The
 * picture and the text read from it stay in memory and are never sent anywhere;
 * ML Kit itself reports only anonymous diagnostics such as timings (see the
 * privacy policy).
 */
object PhotoScanner {

    /**
     * Above this height-to-width ratio a picture is read in horizontal slices.
     * A long scrolling screenshot handed over whole is scaled down by the
     * recogniser until its text is too small to read.
     */
    private const val SLICE_RATIO = 1.8f

    /** How far consecutive slices overlap, as a fraction of the width. */
    private const val SLICE_OVERLAP = 0.25f

    suspend fun scan(bitmap: Bitmap): List<OcrBlock> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val width = bitmap.width
            val height = bitmap.height
            if (height <= width * SLICE_RATIO) {
                return recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
                    .textBlocks.map { toBlock(it, 0f) }
            }
            val sliceHeight = (width * SLICE_RATIO).toInt()
            val overlap = (width * SLICE_OVERLAP).toInt()
            val blocks = ArrayList<OcrBlock>()
            var top = 0
            while (true) {
                val bottom = minOf(height, top + sliceHeight)
                val slice = Bitmap.createBitmap(bitmap, 0, top, width, bottom - top)
                val text = recognizer.process(InputImage.fromBitmap(slice, 0)).await()
                if (slice !== bitmap) slice.recycle()
                // Each block belongs to exactly one slice: the one whose core —
                // the slice minus half the overlap at each inner edge — holds the
                // block's centre. A block cut by a slice edge is then read whole
                // by the neighbour that holds its centre.
                val coreTop = if (top == 0) 0 else top + overlap / 2
                val coreBottom = if (bottom == height) height else bottom - overlap / 2
                for (block in text.textBlocks) {
                    val box = block.boundingBox ?: continue
                    val centre = top + box.exactCenterY()
                    if (centre >= coreTop && centre < coreBottom) blocks += toBlock(block, top.toFloat())
                }
                if (bottom == height) break
                top = bottom - overlap
            }
            return blocks
        } finally {
            recognizer.close()
        }
    }

    /**
     * One recognised block as text plus a box per character: lines joined with
     * a line break, words with a space, neither of which has a box of its own.
     */
    private fun toBlock(block: Text.TextBlock, dy: Float): OcrBlock {
        val text = StringBuilder()
        val boxes = ArrayList<Box?>()
        block.lines.forEachIndexed { lineIndex, line ->
            if (lineIndex > 0) {
                text.append('\n')
                boxes += null
            }
            line.elements.forEachIndexed { elementIndex, element ->
                if (elementIndex > 0 && !touches(line.elements[elementIndex - 1], element)) {
                    text.append(' ')
                    boxes += null
                }
                appendElement(element, dy, text, boxes)
            }
        }
        return OcrBlock(text.toString(), boxes)
    }

    /**
     * Whether two neighbouring words are really one, split by the reader. It
     * reads `siti.aminah@gmail.com` as `siti.aminah` and `@gmail.com`; joined
     * back with a space, that is no longer an address and nothing gets covered.
     * Only a split at an `@` is undone, and only when the two sit closer than a
     * normal word space.
     */
    private fun touches(left: Text.Element, right: Text.Element): Boolean {
        if (!left.text.endsWith('@') && !right.text.startsWith('@')) return false
        val a = left.boundingBox ?: return false
        val b = right.boundingBox ?: return false
        return b.left - a.right < maxOf(a.height(), b.height()) * 0.3f
    }

    private fun appendElement(element: Text.Element, dy: Float, text: StringBuilder, boxes: MutableList<Box?>) {
        val symbols = element.symbols
        if (symbols.isNotEmpty() && symbols.joinToString("") { it.text } == element.text) {
            val word = element.boundingBox
            symbols.forEachIndexed { index, symbol ->
                val box = symbol.boundingBox?.let { Rect(it) } ?: word
                // Per-letter boxes run tighter than the word's own box, so a
                // cover that starts at a word's first letter could leave a
                // sliver of that letter showing. Stretch the outer letters to the
                // word's edges.
                if (box != null && word != null && box !== word) {
                    if (index == 0) box.left = minOf(box.left, word.left)
                    if (index == symbols.lastIndex) box.right = maxOf(box.right, word.right)
                }
                appendSpread(symbol.text, box, dy, text, boxes)
            }
        } else {
            appendSpread(element.text, element.boundingBox, dy, text, boxes)
        }
    }

    /**
     * Give each character of [chars] an equal horizontal share of [rect]. Exact
     * for a single symbol, and close enough for a word whose symbols the
     * recogniser did not report.
     */
    private fun appendSpread(chars: String, rect: Rect?, dy: Float, text: StringBuilder, boxes: MutableList<Box?>) {
        if (chars.isEmpty()) return
        text.append(chars)
        if (rect == null) {
            repeat(chars.length) { boxes += null }
            return
        }
        val step = rect.width().toFloat() / chars.length
        for (i in chars.indices) {
            val left = rect.left + step * i
            boxes += Box(left, rect.top + dy, left + step, rect.bottom + dy)
        }
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { continuation.resume(it) }
    addOnFailureListener { continuation.resumeWithException(it) }
    addOnCanceledListener { continuation.cancel() }
}
