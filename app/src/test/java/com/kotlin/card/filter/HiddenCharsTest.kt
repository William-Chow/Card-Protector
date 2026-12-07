package com.kotlin.card.filter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bridge from the text engine to pictures: which characters of a string end
 * up covered. Written as the visible residue — the input with every hidden
 * character replaced by `#` — so each case reads like the text screen's output.
 */
class HiddenCharsTest {

    private val lastFour = MaskPolicy('*')

    private fun residue(text: String, policy: MaskPolicy = lastFour): String {
        val hidden = hiddenCharacters(text, policy).hidden
        return text.mapIndexed { i, c -> if (hidden[i]) '#' else c }.joinToString("")
    }

    @Test
    fun `a card keeps exactly the digits the reveal setting keeps`() {
        assertEquals("#### #### #### 1111", residue("4111 1111 1111 1111"))
        assertEquals("4111 11## #### 1111", residue("4111 1111 1111 1111", MaskPolicy('*', 6, 4)))
        assertEquals("################", residue("4111111111111111", MaskPolicy('*', 0, 0)))
    }

    @Test
    fun `nothing is hidden in ordinary text`() {
        val text = "Order shipped on 12 March, see you soon"
        assertFalse(hiddenCharacters(text, lastFour).any)
        assertEquals(text, residue(text))
    }

    @Test
    fun `values that are rewritten rather than masked are still located`() {
        // An email keeps its first character and its domain.
        val email = residue("Contact: siti.aminah@sekolah.edu.my")
        assertTrue(email, email.startsWith("Contact: s"))
        assertTrue(email, email.endsWith("@sekolah.edu.my"))
        assertTrue(email, "iti.aminah" !in email)
    }

    @Test
    fun `phone numbers keep the parts the text screen keeps`() {
        assertEquals("Tel: ##-#### #678", residue("Tel: 03-1234 5678"))
    }

    @Test
    fun `several values in one block are each located`() {
        val text = "Kad 4111111111111111\nIC 901231-14-5678\nCVV 123"
        val shown = residue(text)
        assertTrue(shown, "4111111111111111" !in shown)
        assertTrue(shown, "901231" !in shown)
        assertTrue(shown, "123" !in shown.substringAfterLast("CVV"))
        assertEquals(3, hiddenCharacters(text, lastFour).counts.values.sum())
    }

    @Test
    fun `counts match the text engine`() {
        for (sample in SENSITIVE_SAMPLES) {
            assertEquals(
                sample,
                Redactor.redactAllInText(sample, lastFour).counts,
                hiddenCharacters(sample, lastFour).counts
            )
        }
    }

    @Test
    fun `where masking keeps the length, exactly the masked characters are hidden`() {
        // The picture may never show more than the text screen would. Values the
        // engine rewrites to a different length (an IP's octets, a link's path)
        // are covered by the counts test above and the cases before it.
        for (sample in SENSITIVE_SAMPLES) {
            val masked = Redactor.redactAllInText(sample, MaskPolicy('\u2588')).output
            val hidden = hiddenCharacters(sample, lastFour).hidden
            assertTrue(sample, hidden.any { it })
            if (masked.length != sample.length) continue
            for (i in sample.indices) {
                assertEquals("$sample at $i", masked[i] == '\u2588' && sample[i] != '\u2588', hidden[i])
            }
        }
    }
}
