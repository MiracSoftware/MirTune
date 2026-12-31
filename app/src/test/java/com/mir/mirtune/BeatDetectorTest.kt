package com.mir.mirtune

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeatDetectorTest {
    private val both = Settings(kick = 1f, sub = 1f, vibe = 1f, tailMs = 400f)

    private fun BeatDetector.run(frames: Int, level: Float, deep: Float, s: Settings) =
        (1..frames).mapNotNull { step(level, deep, s) }

    @Test fun suddenBassIsOneKick() {
        val d = BeatDetector()
        assertTrue(d.run(10, 0.05f, 0.02f, both).isEmpty())
        assertEquals(kickPulse(both), d.step(0.8f, 0.3f, both))
        assertNull(d.step(0.8f, 0.3f, both))
    }

    @Test fun tailFollowsHitAndFades() {
        val d = BeatDetector()
        d.step(0.9f, 0.4f, both)
        val tail = d.run(40, 0.1f, 0.08f, both)
        assertTrue(tail.size >= 4)
        assertTrue(tail.first().intensity > tail.last().intensity)
        assertTrue(d.run(20, 0.1f, 0.08f, both).isEmpty())
    }

    @Test fun tailStopsWhenDeepBassStops() {
        val d = BeatDetector()
        d.step(0.9f, 0.4f, both)
        assertTrue(d.run(40, 0.05f, 0f, both.copy(tailMs = 800f)).size <= 2)
    }

    @Test fun sensitivityAndOff() {
        assertNull(BeatDetector().step(0.25f, 0.1f, both.copy(sens = 0.2f)))
        assertEquals(kickPulse(both.copy(sens = 1f)), BeatDetector().step(0.25f, 0.1f, both.copy(sens = 1f)))
        val off = BeatDetector()
        repeat(30) { assertNull(off.step(if (it % 10 == 0) 1f else 0f, 0.5f, Settings())) }
    }
}
