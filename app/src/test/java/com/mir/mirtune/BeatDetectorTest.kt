package com.mir.mirtune

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeatDetectorTest {
    @Test fun suddenBassIsAKickOnlyOnce() {
        val d = BeatDetector()
        repeat(10) { assertNull(d.step(0.05f, 1f, 0f, 1f)) }
        assertEquals(kickPulse(1f, 1f), d.step(0.8f, 1f, 0f, 1f))
        assertNull(d.step(0.8f, 1f, 0f, 1f))
    }

    @Test fun heldBassGivesLowRumble() {
        val d = BeatDetector()
        val pulses = (1..30).mapNotNull { d.step(0.6f, 0f, 1f, 1f) }
        assertTrue(pulses.size > 5)
        assertTrue(pulses.all { it.sharpness < 0.3f && it.intensity <= 1f })
    }

    @Test fun nothingWhenOff() {
        val d = BeatDetector()
        repeat(30) { assertNull(d.step(if (it % 10 == 0) 1f else 0f, 0f, 0f, 1f)) }
    }
}
