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
        val play = Conductor().next(Beat(kick = true, subHz = 40f, subLevel = 1f), all, 1000) as Command.Train
        assertTrue(play.taps.all { it.scale <= SAFE_POWER })
    }

    @Test fun subContinuesThroughKickAndStopsWithTheNote() {
        val c = Conductor()
        val sub = Beat(subHz = 40f, subLevel = 1f)
        assertTrue(c.next(sub, all, 1000) is Command.Train)
        assertNull(c.next(sub, all, 1040))                       // süren dizi kesilmez
        val both = c.next(sub.copy(kick = true), all, 1050) as Command.Train
        assertTrue(both.taps.size > 1 && both.taps[0].scale > both.taps[1].scale)
        assertEquals(Command.Cancel, c.next(Beat(), all, 1070))  // nota bitti
        assertNull(c.next(Beat(), all, 1080))
    }

    @Test fun subDoesNotCutAKickShort() {
        val c = Conductor()
        assertTrue(c.next(Beat(kick = true), all, 1000) is Command.Hit)
        assertNull(c.next(Beat(subHz = 40f, subLevel = 1f), all, 1010))
        assertTrue(c.next(Beat(subHz = 40f, subLevel = 1f), all, 1050) is Command.Train)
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
        val drums = Conductor().next(beat, Settings(sources = Source.DRUM.bit), 1000) as Command.Hit
        assertEquals(16L, drums.steps.single().ms)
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
        assertTrue(amplitude(SAFE_POWER) in 40..48)
        assertEquals(255, amplitude(1f))
        val all = (0..100).map { amplitude(it / 100f) }
        assertEquals(all.sorted(), all)
    }
}
