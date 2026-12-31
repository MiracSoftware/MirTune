package com.mir.mirtune

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class SignalTest {
    private fun signal(seconds: Float, value: (t: Double) -> Double) =
        FloatArray((seconds * SAMPLE_RATE).toInt()) { value(it.toDouble() / SAMPLE_RATE).toFloat() }

    private fun tone(hz: Double, t: Double, amp: Double) = amp * sin(2 * PI * hz * t)

    /** 0,5 saniyede bir, 68 Hz'lik kısa vuruş. */
    private fun kick(t: Double, amp: Double = 0.5): Double {
        val since = t % 0.5
        return tone(68.0, since, amp) * exp(-since / 0.05)
    }

    private fun run(audio: FloatArray, analyzer: Analyzer = Analyzer()) =
        (audio.indices step 480).map { analyzer.push(audio.copyOfRange(it, minOf(it + 480, audio.size))) }

    @Test fun subPitchIsFollowed() {
        var phase = 0.0
        val audio = FloatArray(SAMPLE_RATE * 3) {
            val hz = if (it < SAMPLE_RATE) 36.0 else if (it < SAMPLE_RATE * 2) 38.0 else 48.0
            phase += 2 * PI * hz / SAMPLE_RATE
            val t = it.toDouble() / SAMPLE_RATE
            (0.25 * sin(phase) + tone(440.0, t, 0.2)).toFloat()
        }
        val beats = run(audio)
        assertEquals(36f, beats[80].subHz, 1f)
        assertEquals(38f, beats[180].subHz, 1f)
        assertEquals(48f, beats[280].subHz, 1f)
        assertTrue(beats[10].subHz > 0f) // yaklaşık 100 ms içinde başlar
    }

    @Test fun kickIsNotSub() {
        val beats = run(signal(3f) { kick(it) })
        assertEquals(6.0, beats.count { it.kick }.toDouble(), 1.0)
        assertEquals(0, beats.count { it.subHz > 0f })
    }

    @Test fun kickAndSubTogether() {
        val beats = run(signal(3f) { kick(it) + tone(42.0, it, 0.2) })
        assertTrue(beats.count { it.kick } >= 5)
        assertTrue(beats.drop(50).count { it.subHz in 40f..44f } > 200)
    }

    @Test fun gapAboveSubAndVoiceDoNotVibrate() {
        assertEquals(0, run(signal(1f) { tone(60.0, it, 0.4) }).count { it.subHz > 0f })
        val voice = run(signal(2f) { tone(500.0, it, 0.3) })
        assertEquals(0, voice.count { it.subHz > 0f })
        assertTrue(voice.drop(20).count { it.kick } == 0)
        assertTrue(voice.drop(20).all { it.voice > 0f })
    }

    @Test fun subStopsWithTheNote() {
        val beats = run(signal(2f) { if (it < 1.0) tone(45.0, it, 0.3) else 0.0 })
        assertTrue(beats[90].subHz > 0f)
        assertEquals(0f, beats[112].subHz, 0f) // en geç 120 ms sonra
    }

    @Test fun quietSongNeedsNoSensitivitySetting() {
        val loud = run(signal(4f) { kick(it, 0.8) }).count { it.kick }
        val quiet = run(signal(4f) { kick(it, 0.08) }).count { it.kick }
        assertEquals(loud, quiet)
    }

    @Test fun overlappingWindowsAreJoined() {
        val random = Random(3)
        val source = ByteArray(20000) { random.nextInt(256).toByte() }
        val stitcher = Stitcher()
        var end = 1024
        var total = stitcher.add(source.copyOfRange(0, end), 0).size
        while (end + 700 < source.size) {
            val step = 300 + random.nextInt(400)
            end += step
            total += stitcher.add(source.copyOfRange(end - 1024, end), step + random.nextInt(-40, 40)).size
        }
        assertEquals(end, total)
    }
}
