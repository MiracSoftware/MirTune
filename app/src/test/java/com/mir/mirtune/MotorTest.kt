package com.mir.mirtune

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotorTest {
    private val all = Settings(sources = 31, vibe = 1f, kickStyle = 2)

    @Test fun pulseRateMatchesThePitch() {
        for (hz in listOf(36f, 38f, 42f, 48f, 56f)) {
            val taps = pulseTrain(hz, 8, 0.5f)
            // İlk dokunuştan son dokunuşa kadar geçen süre.
            val span = taps.drop(1).sumOf { it.delayMs } + 7 * CLICK_MS
            assertEquals(hz, 7000f / span, 0.6f)
        }
    }

    @Test fun motorNeverPassesTheCapUnlessBoosted() {
        val now = System.currentTimeMillis()
        assertEquals(SAFE_POWER, powerCap(all, now), 0f)
        assertEquals(1f, powerCap(all.copy(boostUntil = now + 1000), now), 0f)
        assertEquals(SAFE_POWER, powerCap(all.copy(boostUntil = now - 1), now), 0f)
        assertEquals(SAFE_POWER, powerCap(all.copy(boostUntil = now + 2 * BOOST_MS), now), 0f)
        val play = Conductor().next(Beat(subHz = 40f, subLevel = 1f), all, 1000) as Command.Train
        assertTrue(play.taps.all { it.scale <= SAFE_POWER })
    }

    // Tam genlik yalnızca kısa darbede; uzun adımlar sınırın altında kalır.
    @Test fun fullAmplitudeIsOnlyUsedForShortPunches() {
        for (style in KICK_STYLES.indices) for (ms in listOf(20f, 100f)) {
            val steps = kickShape(style, ms, SAFE_POWER)
            assertTrue(steps.all { it.power <= SAFE_POWER || it.ms <= PUNCH_BODY_MS })
            assertEquals(1f, steps.first().power, 0f)
        }
    }

    @Test fun kickInterruptsSubWithItsOwnTextureThenSubReturns() {
        val c = Conductor()
        val sub = Beat(subHz = 40f, subLevel = 1f)
        assertTrue(c.next(sub, all, 1000) is Command.Train)
        assertNull(c.next(sub, all, 1040))                       // süren dizi kesilmez
        val hit = c.next(sub.copy(kick = true), all, 1050) as Command.Hit
        assertEquals(0f, hit.steps.first().power, 0f)            // önce kısa sessizlik
        assertEquals(kickShape(all.kickStyle, all.kickMs, SAFE_POWER), hit.steps.drop(1))
        assertNull(c.next(sub, all, 1080))                       // sub kick'i kesmez
        assertTrue(c.next(sub, all, 1200) is Command.Train)
        assertEquals(Command.Cancel, c.next(Beat(), all, 1220))  // nota bitti
        assertNull(c.next(Beat(), all, 1230))
    }

    @Test fun subDoesNotCutAKickShort() {
        val c = Conductor()
        assertTrue(c.next(Beat(kick = true), all, 1000) is Command.Hit)
        assertNull(c.next(Beat(subHz = 40f, subLevel = 1f), all, 1010))
        assertTrue(c.next(Beat(subHz = 40f, subLevel = 1f), all, 1200) is Command.Train)
    }

    @Test fun playingSessionsAreReadFromTheSystemDump() {
        val dump = """
          AudioPlaybackConfiguration piid:1 type:android.media.AudioTrack u/pid:10307/25862 state:started attr:AudioAttributes: usage=USAGE_MEDIA content=CONTENT_TYPE_MUSIC flags=0xA00  sessionId:2224481 mutedState:none
          AudioPlaybackConfiguration piid:2 type:android.media.AudioTrack u/pid:10400/100 state:paused attr:AudioAttributes: usage=USAGE_MEDIA content=CONTENT_TYPE_MUSIC flags=0x0  sessionId:55 mutedState:none
          AudioPlaybackConfiguration piid:3 type:android.media.AudioTrack u/pid:10503/7 state:started attr:AudioAttributes: usage=USAGE_MEDIA content=CONTENT_TYPE_UNKNOWN flags=0x0  sessionId:77 mutedState:none
          AudioPlaybackConfiguration piid:4 type:android.media.AudioTrack u/pid:1000/9 state:started attr:AudioAttributes: usage=USAGE_ASSISTANCE_SONIFICATION content=CONTENT_TYPE_SONIFICATION flags=0x0  sessionId:88 mutedState:none
        """.trimIndent()
        assertEquals(listOf(2224481), parseSessions(dump, 10503))
    }

    @Test fun onlyChosenSourcesVibrate() {
        val beat = Beat(kick = true, drum = true, guitar = true, voice = 1f, subHz = 40f, subLevel = 1f)
        assertNull(Conductor().next(beat, Settings(), 1000))
        val drums = Conductor().next(beat, Settings(sources = Source.DRUM.bit, vibe = 1f), 1000) as Command.Hit
        assertEquals(punch(SAFE_POWER * 0.75f), drums.steps.single())
    }

    // Tek dokunuşluk dizi bu telefonda hiç çalmıyor: tek vuruşlar düz titreşim olmalı.
    @Test fun everySingleHitIsAPlainVibration() {
        for (source in listOf(Source.KICK, Source.DRUM, Source.GUITAR, Source.VOCAL)) {
            val beat = Beat(kick = true, drum = true, guitar = true, voice = 1f)
            for (style in KICK_STYLES.indices) {
                val command = Conductor().next(beat, Settings(sources = source.bit, kickStyle = style), 1000)
                assertTrue("$source $style", command is Command.Hit)
            }
        }
    }

    @Test fun kickStylesDiffer() {
        assertEquals(KICK_STYLES.size, KICK_STYLES.indices.map { kickShape(it, 35f, 0.7f) }.toSet().size)
    }

    @Test fun amplitudeFollowsTheMeasuredMotorCurve() {
        assertTrue(amplitude(SAFE_POWER) in 52..62)
        assertEquals(255, amplitude(1f))
        assertEquals(0, amplitude(0f))
        val all = (1..100).map { amplitude(it / 100f) }
        assertEquals(all.sorted(), all)
    }
}
