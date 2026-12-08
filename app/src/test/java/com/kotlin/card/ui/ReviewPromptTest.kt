package com.kotlin.card.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ReviewPromptTest {

    @Test
    fun `asks at the third and twentieth finished action and nowhere else`() {
        val asks = (1..100).filter(ReviewPrompt::isAskMoment)
        assertEquals(listOf(ReviewPrompt.FIRST_ASK, ReviewPrompt.SECOND_ASK), asks)
        assertEquals(listOf(3, 20), asks)
    }
}
