package com.mir.mirtune

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.AudioEffect
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log

private val PLAYER = Regex("""u/pid:(\d+)/\d+ state:started .*usage=USAGE_(?:MEDIA|GAME) .*sessionId:(\d+)""")

/** "dumpsys audio" çıktısından, başka uygulamaların o an çalan ses oturumları. */
fun parseSessions(dump: String, ownUid: Int): List<Int> =
    PLAYER.findAll(dump).filter { it.groupValues[1].toInt() != ownUid }
        .map { it.groupValues[2].toInt() }.filter { it > 0 }.toList()

/**
 * Sub bas yalnızca çalan uygulamanın kendi ses oturumunda okunabiliyor (telefonun hoparlör yolu
 * genel karışımda onu siliyor). Oturum numarası iki yoldan öğrenilir: uygulama kendisi bildirir
 * veya (USB'den DUMP izni verildiyse) sistemin ses dökümünden okunur. Yalnızca numara alınır.
 */
class Sessions(private val context: Context, private val onChange: (Int?) -> Unit) {
    // Sistem dökümünü okumak sürebilir: ana iş parçacığında yapılmaz.
    private val thread = HandlerThread("oturum").apply { start() }
    private val handler = Handler(thread.looper)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val announced = mutableListOf<Int>()
    private val canDump =
        context.checkSelfPermission(Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED

    private val refreshLater = Runnable { refresh() }

    private val playback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) = refreshSoon()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, 0)
            if (id <= 0) return
            val open = intent.action == AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION
            handler.post {
                announced.remove(id)
                if (open) announced.add(id)
                refresh()
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        audio.registerAudioPlaybackCallback(playback, handler)
        refreshSoon()
    }

    fun refreshSoon() {
        handler.removeCallbacks(refreshLater)
        handler.postDelayed(refreshLater, 250)
    }

    private fun refresh() {
        val dumped = if (canDump) dump() else emptyList()
        // Hiçbiri çalmıyorsa null: bir sonraki değişiklikte yeniden bakılır.
        onChange(dumped.lastOrNull() ?: announced.lastOrNull())
    }

    private fun dump(): List<Int> = try {
        val process = ProcessBuilder("/system/bin/dumpsys", "audio").redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        parseSessions(text, Process.myUid())
    } catch (e: java.io.IOException) {
        Log.w("MirTune", "Ses oturumları okunamadı", e)
        emptyList()
    }

    fun release() {
        handler.removeCallbacks(refreshLater)
        audio.unregisterAudioPlaybackCallback(playback)
        context.unregisterReceiver(receiver)
        thread.quitSafely()
    }
}
