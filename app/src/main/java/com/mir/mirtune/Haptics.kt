package com.mir.mirtune

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/**
 * Çalan sesi izleyip telefonu titretir. Mümkünse çalan uygulamanın kendi oturumu dinlenir
 * (sub bas dahil); değilse genel karışım. Mikrofon izni gerekir (Visualizer için), ses kaydedilmez.
 */
class Haptics private constructor(private val context: Context, private val onSilence: () -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val thread = HandlerThread("titresim").apply { start() }
    private val handler = Handler(thread.looper)
    private val conductor = Conductor()
    private var analyzer = Analyzer()
    private var stitcher = Stitcher()
    private var visualizer: Visualizer? = null
    private var session = -1
    private var readAt = 0L
    private var heardAt = 0L

    private val loop = object : Runnable {
        override fun run() {
            try {
                attach(Repo.session.value ?: 0)
                if (audio.isMusicActive) listen()
            } catch (e: RuntimeException) {
                Log.w("MirTune", "Titreşim döngüsü", e)
            }
            handler.postDelayed(this, POLL_MS)
        }
    }

    init {
        handler.post(loop)
    }

    private fun attach(id: Int) {
        if (id == session) return
        var v: Visualizer? = null
        try {
            val vis = Visualizer(id).also { v = it }
            vis.enabled = false
            vis.captureSize = Visualizer.getCaptureSizeRange()[1]
            // Kendi oturumunda ses olduğu gibi; genel karışım kısık geldiği için yükseltilerek.
            vis.scalingMode = if (id == 0) Visualizer.SCALING_MODE_NORMALIZED else Visualizer.SCALING_MODE_AS_PLAYED
            vis.enabled = true
            visualizer?.release()
            visualizer = vis
            session = id
            analyzer = Analyzer()
            stitcher = Stitcher()
            heardAt = SystemClock.elapsedRealtime()
        } catch (e: RuntimeException) {
            Log.w("MirTune", "Ses oturumu dinlenemedi: $id", e)
            v?.release()
            if (id != 0 && Repo.session.value == id) Repo.session.value = null
        }
    }

    private fun listen() {
        val vis = visualizer ?: return
        val wave = ByteArray(vis.captureSize)
        if (vis.getWaveForm(wave) != Visualizer.SUCCESS) return
        val now = SystemClock.elapsedRealtimeNanos()
        val expected = ((now - readAt) * SAMPLE_RATE / 1_000_000_000L).coerceIn(0L, wave.size.toLong()).toInt()
        readAt = now
        val ms = now / 1_000_000
        val s = Repo.settings.value
        analyzer.subLo = s.subLo
        analyzer.subHi = s.subHi
        val samples = stitcher.add(wave, expected)
        // Dinlenen oturum susmuş ama müzik çalıyorsa (yeni parça, başka uygulama) yeniden bak.
        if (samples.any { it != 0f }) heardAt = ms
        else if (ms - heardAt > 1500) {
            heardAt = ms
            onSilence()
        }
        conductor.next(analyzer.push(samples), s, ms)?.let { play(context, it) }
    }

    fun release() {
        handler.post {
            handler.removeCallbacks(loop)
            visualizer?.release()
            vibrator(context).cancel()
            thread.quitSafely()
        }
    }

    companion object {
        private const val POLL_MS = 8L
        private const val RESEND_MS = 8L

        /** İzin yoksa veya ses dinlenemiyorsa null. */
        fun create(context: Context, onSilence: () -> Unit): Haptics? = try {
            Visualizer(0).release()
            Haptics(context.applicationContext, onSilence)
        } catch (e: RuntimeException) {
            Log.w("MirTune", "Titreşim kurulamadı", e)
            null
        }

        private fun vibrator(context: Context): Vibrator =
            context.getSystemService(VibratorManager::class.java).defaultVibrator

        fun play(context: Context, command: Command) {
            val vibrator = vibrator(context)
            if (!vibrator.hasVibrator()) return
            val effect = when (command) {
                Command.Cancel -> return vibrator.cancel()
                is Command.Hit -> hit(command.steps)
                is Command.Train -> VibrationEffect.startComposition().apply {
                    command.taps.forEach {
                        addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, it.scale.coerceIn(0f, 1f), it.delayMs)
                    }
                }.compose()
            }
            val media = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA)
            vibrator.vibrate(effect, media)
            if (command is Command.Train) {
                // S24 Ultra dokunuş dizisinde bir önceki gönderileni çalıyor (ivmeölçerle ölçüldü);
                // kısa arayla ikinci kez gönderilince istenen dizi çalıyor.
                SystemClock.sleep(RESEND_MS)
                vibrator.vibrate(effect, media)
            }
        }

        private fun hit(steps: List<Step>): VibrationEffect =
            if (steps.size == 1) VibrationEffect.createOneShot(steps[0].ms, amplitude(steps[0].power))
            else VibrationEffect.createWaveform(
                steps.map { it.ms }.toLongArray(), steps.map { amplitude(it.power) }.toIntArray(), -1,
            )
    }
}
