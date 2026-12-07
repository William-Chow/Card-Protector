package com.kotlin.card.photo

import com.kotlin.card.filter.MaskPolicy
import com.kotlin.card.filter.SensitiveType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionPlannerTest {

    private val policy = MaskPolicy('*')

    /**
     * Lay [lines] out the way a text reader reports them: every character 10px
     * wide and 20px tall, one line every 30px, words separated by a space that
     * has no box of its own.
     */
    private fun block(vararg lines: String, top: Float = 0f): OcrBlock {
        val text = StringBuilder()
        val boxes = ArrayList<Box?>()
        lines.forEachIndexed { row, line ->
            if (row > 0) {
                text.append('\n')
                boxes += null
            }
            line.forEachIndexed { col, c ->
                text.append(c)
                val y = top + row * 30f
                boxes += if (c == ' ') null else Box(col * 10f, y, col * 10f + 10f, y + 20f)
            }
        }
        return OcrBlock(text.toString(), boxes)
    }

    @Test
    fun `one card number becomes one cover that leaves the last four visible`() {
        val plan = planRegions(listOf(block("Card 4111 1111 1111 1111")), policy)
        assertEquals(1, plan.regions.size)
        val cover = plan.regions.single()
        // "Card " is 5 characters; the hidden part runs to the end of the third
        // group of four, i.e. characters 5..18, so x from 50 to 190.
        assertTrue(cover.left <= 50f && cover.left > 40f)
        assertTrue(cover.right >= 190f && cover.right < 200f)
        assertEquals(mapOf(SensitiveType.CARD to 1), plan.counts)
    }

    @Test
    fun `covers never span two lines`() {
        val plan = planRegions(
            listOf(block("Kad 4111111111111111", "IC 901231-14-5678")),
            policy
        )
        assertEquals(2, plan.regions.size)
        val (first, second) = plan.regions.sortedBy { it.top }
        assertTrue(first.bottom < second.top)
    }

    @Test
    fun `nothing sensitive plans nothing`() {
        val plan = planRegions(listOf(block("Thanks for your order!", "See you soon")), policy)
        assertTrue(plan.regions.isEmpty())
        assertTrue(plan.counts.isEmpty())
    }

    @Test
    fun `blocks too long to align at once are split by line and still covered`() {
        val filler = "Nothing to see on this line at all"
        val lines = List(60) { filler } + "IC 901231-14-5678"
        val plan = planRegions(listOf(block(*lines.toTypedArray())), policy)
        assertEquals(1, plan.regions.size)
        assertEquals(mapOf(SensitiveType.MY_NRIC to 1), plan.counts)
    }

    @Test
    fun `the same value read twice is covered once`() {
        val plan = planRegions(
            listOf(block("4111 1111 1111 1111"), block("4111 1111 1111 1111")),
            policy
        )
        assertEquals(1, plan.regions.size)
    }
}
