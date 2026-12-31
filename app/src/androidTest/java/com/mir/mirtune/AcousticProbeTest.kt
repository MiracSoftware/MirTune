package com.mir.mirtune

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

/** Gerçek akustik ölçüm: hoparlörden ton çalar, mikrofonla dinler. Sessiz oda ister. */
class AcousticProbeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val freqs = listOf(45f, 60f, 80f, 100f, 130f, 170f, 220f, 280f, 350f, 500f, 800f, 1200f, 2000f, 3000f, 5000f, 8000f)

    @SuppressLint("MissingPermission")
    private fun sweep(name: String, settings: Settings?) {
        val record = AudioRecord(
            MediaRecorder.AudioSource.UNPROCESSED, 48000,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, 96000,
        )
        val engine = settings?.let { s -> Engine(0).also { it.apply(engineParams(s)); it.enabled = true } }
        try {
            record.startRecording()
            val room = Calibrator.read(record, 1200)
            val levels = freqs.map { toneLevelDb(Calibrator.playAndRecord(record, it), 48000, it) }
            val noise = freqs.map { toneLevelDb(room.copyOfRange(room.size - 33600, room.size), 48000, it) }
            Log.i("MirProbe", "$name " + freqs.indices.joinToString(" ") { "%.0f:%.1f(%.0f)".format(freqs[it], levels[it], noise[it]) })
        } finally {
            engine?.release()
            record.release()
        }
    }

    @Test fun probe() {
        sweep("off", null)
        sweep("ev", Settings().with(PRESETS.first { it.name == "808" }))
        sweep("acik", Settings(outdoor = true).with(PRESETS.first { it.name == "808" }))
    }
}
