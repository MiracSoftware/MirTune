package com.mir.mirtune

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class CalibrationTest {
    private val quiet = List(CAL_BANDS.size) { -100f }

    private fun tone(hz: Float, amplitude: Double) =
        ShortArray(24000) { (sin(2 * PI * hz * it / 48000) * amplitude * 32767).toInt().toShort() }

    @Test fun toneLevelIsMeasured() {
        assertEquals(-6f, toneLevelDb(tone(1000f, 0.5), 48000, 1000f), 0.3f)
        assertTrue(toneLevelDb(tone(1000f, 0.5), 48000, 3000f) < -60f)
    }

    @Test fun tinnySpeakerGetsBassUpAndTrebleDown() {
        // 125..8k: bas zayıf, üst bölge güçlü.
        val g = calibrationGains(listOf(-45f, -35f, -28f, -25f, -20f, -18f, -22f), quiet)!!
        assertEquals(CAL_MAX_BOOST, g[2], 0f)   // 125
        assertEquals(CAL_MAX_BOOST, g[3], 0f)   // 250
        assertTrue(g[7] < 0f)                   // 4k kısılır
        assertEquals(0f, g[0], 0f)
        assertEquals(0f, g[9], 0f)
        assertTrue(g.all { it in CAL_MAX_CUT..CAL_MAX_BOOST })
    }

    @Test fun unheardRoomGivesNoResult() {
        assertNull(calibrationGains(List(7) { -60f }, List(7) { -62f }))
    }
}
