package com.kotlin.card.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallGraceTest {

    private val installed = 1_800_000_000_000L
    private val hour = 60 * 60 * 1000L

    @Test
    fun `no interstitial during the first day after install`() {
        assertTrue(inInstallGrace(installed, installed))
        assertTrue(inInstallGrace(installed, installed + 23 * hour))
    }

    @Test
    fun `interstitials allowed from a full day after install`() {
        assertFalse(inInstallGrace(installed, installed + 24 * hour))
        assertFalse(inInstallGrace(installed, installed + 30 * 24 * hour))
    }

    @Test
    fun `a clock set back before the install counts as the install day`() {
        assertTrue(inInstallGrace(installed, installed - hour))
    }
}
