package com.mir.mirtune

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TuningTest {
    @Test fun flatSettingsOnlyProtectTheSpeaker() {
        val p = engineParams(Settings())
        BAND_EDGES.indices.forEach { i ->
            if (BAND_EDGES[i] > 75f) assertEquals(0f, p.bandGainsDb[i], 0f) else assertEquals(LOW_CUT_DB, p.bandGainsDb[i], 0f)
        }
        assertEquals(0f, p.inputGainDb, 0f)
        assertTrue(p.dynamics.all { it.ratio == 1f })
        assertEquals(LOW_CUT_DB, p.dynamics[0].gainDb, 0f)
        assertTrue(p.dynamics.drop(1).all { it.gainDb == 0f })
    }

    @Test fun sliderValuesAreInterpolatedOnLogScale() {
        val g = List(10) { if (it == 5) 6f else 0f }   // yalnızca 1 kHz
        assertEquals(6f, userGainAt(g, 1000f), 0.001f)
        assertEquals(3f, userGainAt(g, 707.1f), 0.01f)
        assertEquals(0f, userGainAt(g, 500f), 0.001f)
        assertEquals(0f, userGainAt(g, 20f), 0f)
    }

    @Test fun bassBoostIsLimitedToProtectTheSpeaker() {
        val p = engineParams(Settings(gains = List(10) { 12f }, bass = 1f, smart = true))
        BAND_EDGES.indices.filter { BAND_EDGES[it] <= BASS_TOP_HZ }.forEach {
            assertTrue(p.bandGainsDb[it] + p.dynamics[1].gainDb <= MAX_BASS_DB)
        }
        assertTrue(p.bandGainsDb[0] <= LOW_CUT_DB)
    }

    @Test fun floorNeverGoesBelowSpeakerLimit() {
        assertEquals(MIN_FLOOR_HZ, floorFor(Settings(floorHz = 20f)), 0f)
        assertEquals(OUTDOOR_FLOOR_HZ, floorFor(Settings(outdoor = true)), 0f)
    }

    @Test fun outdoorCompressesMoreAndKeepsDeepBassOut() {
        val home = engineParams(Settings(bass = 0.8f))
        val out = engineParams(Settings(bass = 0.8f, outdoor = true))
        assertTrue(out.dynamics[1].ratio > home.dynamics[1].ratio)
        assertTrue(out.dynamics[0].upToHz > home.dynamics[0].upToHz)
        assertTrue(out.dynamics[2].gainDb > home.dynamics[2].gainDb)
    }

    @Test fun boostNeverLowersVolumeAndLimiterNeverAboveZero() {
        val p = engineParams(Settings(gains = List(10) { 12f }, limiterDb = 5f))
        assertEquals(0f, p.inputGainDb, 0f)
        assertEquals(MAX_LIMITER_DB, p.limiterDb, 0f)
    }

    @Test fun presetsAndStorageRoundTrip() {
        (PRESETS + FILM_PRESETS + GAME_PRESETS).forEach {
            assertEquals(10, it.gains.size)
            assertTrue(it.bass <= 0.55f)
        }
        val s = Settings(gains = List(10) { 2f })
        assertEquals(s.gains, decodeGains(encodeGains(s.gains)))
        assertEquals(List(10) { 0f }, decodeGains("bozuk"))
    }

    @Test fun modesNeverTouchOwnSettings() {
        val own = Settings(gains = List(10) { 2f }, bass = 0.3f)
        val bass = own.with(PRESETS[1])
        assertEquals(own.gains, bass.gains)
        assertEquals(PRESETS[1].gains, bass.activeGains())
        assertEquals(PRESETS[1].bass, bass.activeBass(), 0f)
        assertEquals(own.gains, bass.copy(mode = null).activeGains())
        assertEquals(engineParams(bass), engineParams(bass.copy(gains = List(10) { -6f })))
    }

    @Test fun outdoorFloorIsSeparateAndNeverBelow100() {
        val out = Settings(outdoor = true).withFloor(80f)
        assertEquals(OUTDOOR_FLOOR_HZ, floorFor(out), 0f)
        val raised = out.withFloor(150f)
        assertEquals(150f, floorFor(raised), 0f)
        assertEquals(MIN_FLOOR_HZ, floorFor(raised.copy(outdoor = false)), 0f)
    }

    @Test fun usageSwitchRestoresMusicMode() {
        val music = Settings().with(PRESETS[2])
        val film = music.withUsage(Usage.FILM)
        assertTrue(film.matches(FILM_PRESETS[0]) && film.surround && !film.isCustom())
        val back = film.withUsage(Usage.OYUN).withUsage(Usage.MUZIK)
        assertTrue(back.matches(PRESETS[2]) && !back.surround)
        assertTrue(Settings().withUsage(Usage.OYUN).withUsage(Usage.MUZIK).isCustom())
    }

    @Test fun bandListsMatch() {
        assertEquals(BAND_EDGES.size, engineParams(Settings()).bandGainsDb.size)
    }
}
