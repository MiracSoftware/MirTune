package com.mir.mirtune

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

data class Calibration(
    val running: Boolean = false,
    val progress: Float = 0f,
    val message: String? = null,
    val previous: Settings? = null,   // "Geri al" için
)

/** Hoparlörden ton çalar, mikrofondan dinler ve ekolayzeri buna göre ayarlar. */
object Calibrator {
    val state = MutableStateFlow(Calibration())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private const val RATE = 48000
    private const val TONE_MS = 1100
    private const val SKIP_MS = 400

    fun start(context: Context) {
        if (state.value.running) return
        val app = context.applicationContext
        val audio = app.getSystemService(AudioManager::class.java)
        if (!isSpeakerRoute(audio)) {
            state.value = Calibration(message = "Önce kulaklık veya Bluetooth bağlantısını kes.")
            return
        }
        if (audio.isMusicActive) {
            state.value = Calibration(message = "Önce çalan sesi durdur.")
            return
        }
        state.value = Calibration(running = true, message = "Sessiz ol, telefonu oynatma.")
        val wasOn = Repo.status.value.running
        // Ölçüm MirTune efekti olmadan yapılır.
        if (wasOn) EqService.stop(app)
        scope.launch {
            var result: Calibration
            try {
                delay(800)
                val before = Repo.settings.value
                val gains = measure()
                result = if (gains == null) {
                    Calibration(message = "Ölçülemedi. Sesi biraz aç, sessiz bir yerde tekrar dene.")
                } else {
                    Repo.update(app, before.copy(gains = gains, bass = CAL_BASS, mode = null))
                    Calibration(message = "Kalibrasyon uygulandı.", previous = before)
                }
            } catch (e: RuntimeException) {
                Log.w("MirTune", "Kalibrasyon başarısız", e)
                result = Calibration(message = "Mikrofon veya ses çıkışı açılamadı.")
            }
            state.value = result
            if (wasOn || result.previous != null) {
                try {
                    EqService.start(app)
                } catch (e: IllegalStateException) {
                    Log.w("MirTune", "Servis başlatılamadı", e)
                }
            }
        }
    }

    fun undo(context: Context) {
        val previous = state.value.previous ?: return
        Repo.update(context, previous)
        state.value = Calibration(message = "Önceki ayara dönüldü.")
    }

    @SuppressLint("MissingPermission")   // izin, düğmeye basınca istenir
    private fun measure(): List<Float>? {
        val bytes = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = AudioRecord(
            MediaRecorder.AudioSource.UNPROCESSED, RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(bytes, RATE),
        )
        try {
            check(record.state == AudioRecord.STATE_INITIALIZED) { "mikrofon" }
            record.startRecording()
            val room = read(record, 1500)
            val tones = CAL_BANDS.flatMap { calTones(it) }
            val levels = tones.mapIndexed { i, hz ->
                val heard = playAndRecord(record, hz)
                state.value = state.value.copy(progress = (i + 1f) / tones.size)
                toneLevelDb(heard, RATE, hz)
            }
            val signal = levels.chunked(3).map(::averageDb)
            // Oda gürültüsü aynı frekanslarda ve aynı uzunlukta parçalarda ölçülür.
            val part = room.copyOfRange(room.size - RATE * (TONE_MS - SKIP_MS) / 1000, room.size)
            val noise = CAL_BANDS.map { band -> averageDb(calTones(band).map { toneLevelDb(part, RATE, it) }) }
            Log.i("MirTune", "Ölçüm sinyal=$signal gürültü=$noise")
            return calibrationGains(signal, noise)
        } finally {
            record.release()
        }
    }

    internal fun read(record: AudioRecord, ms: Int): ShortArray {
        val data = ShortArray(RATE * ms / 1000)
        var done = 0
        while (done < data.size) {
            val n = record.read(data, done, data.size - done)
            check(n > 0) { "kayıt okunamadı: $n" }
            done += n
        }
        return data
    }

    internal fun playAndRecord(record: AudioRecord, hz: Float, amplitude: Int = 12000): ShortArray {
        val length = RATE * TONE_MS / 1000
        val fade = RATE / 50
        val data = ShortArray(length) {
            val edge = min(1f, min(it, length - 1 - it).toFloat() / fade)
            (sin(2 * PI * hz * it / RATE) * edge * amplitude).toInt().toShort()
        }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(length * 2)
            .build()
        try {
            track.write(data, 0, length)
            track.play()
            val heard = read(record, TONE_MS)
            // Başlangıçtaki gecikme ve geçiş atılır.
            return heard.copyOfRange(RATE * SKIP_MS / 1000, heard.size)
        } finally {
            track.release()
        }
    }
}
