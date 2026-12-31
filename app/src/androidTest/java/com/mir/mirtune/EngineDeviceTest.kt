package com.mir.mirtune

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.audiofx.Visualizer
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * Gerçek cihazda: bir sinüs çalar ve efektten sonraki seviyeyi ölçer.
 * Ölçücü dB olarak doğrusal değil (Galaxy S24 Ultra), bu yüzden yalnızca değişimin yönü denetlenir.
 */
class EngineDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dumpMillis =
        InstrumentationRegistry.getArguments().getString("dumpMillis")?.toLong() ?: 0L
    private val audio = context.getSystemService(AudioManager::class.java)

    fun tone(hz: Int): AudioTrack {
        val rate = 48000
        val data = ShortArray(rate) { (sin(2 * PI * hz * it / rate) * 16000).toInt().toShort() }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(rate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(data.size * 2)
            .build()
        track.write(data, 0, data.size)
        track.setLoopPoints(0, data.size, -1)
        return track
    }

    /** Ölçülen RMS, desibelin yüzde biri cinsinden (mB). */
    fun rms(vis: Visualizer): Float {
        Thread.sleep(1200)
        val m = Visualizer.MeasurementPeakRms()
        var sum = 0f
        repeat(5) {
            vis.getMeasurementPeakRms(m)
            sum += m.mRms
            Thread.sleep(100)
        }
        return sum / 5
    }

    fun visualizer(session: Int) = Visualizer(session).apply {
        enabled = false
        measurementMode = Visualizer.MEASUREMENT_MODE_PEAK_RMS
        scalingMode = Visualizer.SCALING_MODE_AS_PLAYED
        enabled = true
    }

    /** Efekti sesin oturumuna bağlar, düz ve ayarlı seviye arasındaki farkı dB olarak döndürür. */
    private fun measure(toneHz: Int, changed: Settings): Float {
        val track = tone(toneHz)
        val session = track.audioSessionId
        // Oturum ölçücüsü efektten önceye yerleşiyor; bu yüzden karışımın çıkışı (0) ölçülür.
        // Bir önceki testin sesi birkaç saniye "çalıyor" görünebilir.
        repeat(100) { if (audio.isMusicActive) Thread.sleep(100) }
        assertTrue("başka bir ses çalıyor, ölçüm güvenilmez", !audio.isMusicActive)
        // Önce müzik başlar: genel efekt, o sırada ses akan çıkışa kurulur.
        track.play()
        Thread.sleep(800)
        val anchor = Engine(0)
        val vis = visualizer(0)
        var created: Engine? = null
        try {
            val engine = Engine(session).also { created = it }
            engine.apply(engineParams(Settings()))
            engine.enabled = true
            Thread.sleep(dumpMillis)
            val flat = rms(vis)
            engine.apply(engineParams(changed))
            val after = rms(vis)
            engine.apply(engineParams(Settings()))
            Log.i("MirTuneTest", "back=${rms(vis)}")
            Log.i("MirTuneTest", "tone=$toneHz flat=$flat after=$after control=${engine.hasControl}")
            println("flat=$flat after=$after")
            assertTrue("ses ölçülemedi: $flat", flat > -9000f)
            return (after - flat) / 100f
        } finally {
            created?.release()
            vis.release()
            anchor.release()
            track.release()
        }
    }

    private fun gain(index: Int, db: Float) = Settings(gains = List(10) { if (it in index - 1..index + 1) db else 0f })

    @Test fun eqCutLowersLevelOnOwnSession() {
        val diff = measure(1000, gain(5, -12f))
        Log.i("MirTuneTest", "RESULT own-cut $diff dB")
        assertTrue("fark $diff dB", diff < -1.5f)
    }

    @Test fun eqBoostRaisesLevelOnOwnSession() {
        val diff = measure(1000, gain(5, 8f))
        Log.i("MirTuneTest", "RESULT own-boost $diff dB")
        assertTrue("fark $diff dB", diff > 1f)
    }

    @Test fun bassLowCutAppliesBelowFloor() {
        val diff = measure(60, Settings(bass = 1f, floorHz = 120f))
        Log.i("MirTuneTest", "RESULT low-cut $diff dB")
        assertTrue("fark $diff dB", diff < -0.5f)   // etki zayıf: ölçülen yaklaşık -1 dB
    }

    // Genel karışımda ölçücü efektten önce kaldığı için seviye ölçülemiyor; kurulum ve kontrol denetlenir.
    @Test fun globalEffectCanBeControlled() {
        val engine = Engine(0)
        try {
            engine.apply(engineParams(gain(5, -12f)))
            engine.enabled = true
            assertTrue(engine.enabled)
            assertTrue(engine.hasControl)
        } finally {
            engine.release()
        }
    }

    /** Servis sessizken açılır, müzik sonra başlar. Zincirin yeri dışarıdan dumpsys ile okunur. */
    @Test fun serviceThenMusic() {
        audio.isMusicActive
        EqService.start(context)
        Thread.sleep(2000)
        Log.i("MirTuneTest", "PHASE idle status=${Repo.status.value}")
        Thread.sleep(3000)
        val track = tone(440)
        track.play()
        Thread.sleep(1500)
        Log.i("MirTuneTest", "PHASE playing status=${Repo.status.value}")
        Thread.sleep(4000)
        track.release()
        EqService.stop(context)
        Thread.sleep(1000)
        assertTrue(!Repo.status.value.running)
    }

    /** Telefonun hoparlörde sanal surround verip vermediğini kayda yazar. */
    @Test fun surroundSupportAnswers() {
        val surround = Surround.create()
        Log.i("MirTuneTest", "RESULT surround=${surround != null}")
        surround?.release()
    }

    @Test fun routeDetectionAnswers() {
        Log.i("MirTuneTest", "RESULT speaker=${isSpeakerRoute(audio)}")
    }
}
