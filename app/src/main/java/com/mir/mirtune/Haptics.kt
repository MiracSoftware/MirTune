package com.mir.mirtune

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.HandlerThread
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Çalan sesin bas bölgesini (genel karışım) izleyip telefonu titretir.
 * Mikrofon izni gerekir (Visualizer için); ses kaydedilmez.
 */
class Haptics private constructor(private val context: Context, private val visualizer: Visualizer) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val thread = HandlerThread("titresim").apply { start() }
    private val handler = Handler(thread.looper)
    private val detector = BeatDetector()
    private val fft = ByteArray(visualizer.captureSize)

    private val loop = object : Runnable {
        override fun run() {
            try {
                if (audio.isMusicActive && visualizer.getFft(fft) == Visualizer.SUCCESS) {
                    val s = Repo.settings.value
                    detector.step(bassLevel(), s.kick, s.sub, s.vibe)?.let { play(context, it) }
                }
            } catch (e: RuntimeException) {
                Log.w("MirTune", "Titreşim döngüsü", e)
            }
            handler.postDelayed(this, 20)
        }
    }

    init {
        handler.post(loop)
    }

    /** 40..170 Hz arasındaki enerji, 0..1. */
    private fun bassLevel(): Float {
        val binHz = visualizer.samplingRate / 1000f / fft.size
        var sum = 0f
        for (k in 1 until fft.size / 2) {
            val hz = k * binHz
            if (hz > 170f) break
            if (hz < 40f) continue
            val re = fft[2 * k].toFloat()
            val im = fft[2 * k + 1].toFloat()
            sum += re * re + im * im
        }
        return min(1f, sqrt(sum) / 128f)
    }

    fun release() {
        handler.post {
            handler.removeCallbacks(loop)
            visualizer.release()
            thread.quitSafely()
        }
    }

    companion object {
        /** İzin yoksa veya efekt kurulamazsa null. */
        fun create(context: Context): Haptics? {
            var v: Visualizer? = null
            return try {
                val vis = Visualizer(0).also { v = it }
                vis.enabled = false
                vis.captureSize = Visualizer.getCaptureSizeRange()[1]
                vis.scalingMode = Visualizer.SCALING_MODE_NORMALIZED
                vis.enabled = true
                Haptics(context.applicationContext, vis)
            } catch (e: RuntimeException) {
                Log.w("MirTune", "Titreşim kurulamadı", e)
                v?.release()
                null
            }
        }

        fun play(context: Context, pulse: Pulse) {
            val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
            if (!vibrator.hasVibrator() || pulse.intensity <= 0.02f) return
            vibrator.vibrate(effect(vibrator, pulse), VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
        }

        // Telefon destekliyorsa frekans da (sharpness) ayarlanır, yoksa yalnızca güç.
        private fun effect(vibrator: Vibrator, p: Pulse): VibrationEffect =
            if (vibrator.areEnvelopeEffectsSupported()) {
                VibrationEffect.BasicEnvelopeBuilder()
                    .setInitialSharpness(p.sharpness)
                    .addControlPoint(p.intensity, p.sharpness, p.ms / 2)
                    .addControlPoint(0f, p.sharpness, p.ms / 2)
                    .build()
            } else {
                VibrationEffect.createOneShot(p.ms, (p.intensity * 255).roundToInt().coerceIn(1, 255))
            }
    }
}
