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
import kotlin.math.max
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
                    val (level, deep) = bassLevels(fft, visualizer.samplingRate)
                    detector.step(level, deep, s)?.let { play(context, it) }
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

    fun release() {
        handler.post {
            handler.removeCallbacks(loop)
            visualizer.release()
            thread.quitSafely()
        }
    }

    companion object {
        /** (40-200 Hz bantlarının en güçlüsü, en alt bant), 0..1. */
        fun bassLevels(fft: ByteArray, samplingRateMilliHz: Int): Pair<Float, Float> {
            val binHz = samplingRateMilliHz / 1000f / fft.size
            var level = 0f
            var deep = 0f
            var k = 1
            while (k * binHz <= 200f && k < fft.size / 2) {
                val re = fft[2 * k].toFloat()
                val im = fft[2 * k + 1].toFloat()
                val value = min(1f, sqrt(re * re + im * im) / 128f)
                if (k == 1) deep = value
                level = max(level, value)
                k++
            }
            return level to deep
        }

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

        // Telefon uygulamalara frekans ayarı açmıyor; doku için hazır dokunuşlar kullanılır.
        private fun effect(vibrator: Vibrator, p: Pulse): VibrationEffect {
            val primitive = when (p.texture) {
                Texture.FLAT -> null
                Texture.SOFT -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                Texture.SHARP -> VibrationEffect.Composition.PRIMITIVE_CLICK
                Texture.HEAVY -> VibrationEffect.Composition.PRIMITIVE_THUD
            }
            return if (primitive != null && vibrator.areAllPrimitivesSupported(primitive)) {
                VibrationEffect.startComposition().addPrimitive(primitive, p.intensity.coerceIn(0f, 1f)).compose()
            } else {
                VibrationEffect.createOneShot(p.ms, (p.intensity * 255).roundToInt().coerceIn(1, 255))
            }
        }
    }
}
