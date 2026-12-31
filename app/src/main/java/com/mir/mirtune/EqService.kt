package com.mir.mirtune

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.service.quicksettings.TileService
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Ekolayzeri açık tutan ön plan servisi. */
class EqService : Service() {
    private val engines = mutableMapOf<Int, Engine>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var audio: AudioManager
    private var surround: Surround? = null
    private var haptics: Haptics? = null
    private var sessions: Sessions? = null
    private var ambience: Ambience? = null
    private var ambienceAmount = 0f
    private var global = true
    private var speaker = true
    private var started = false

    private val refreshRoute = Runnable { updateRoute() }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = scheduleRoute()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = scheduleRoute()
    }

    // Yalnızca genel efekt kurulamazsa kullanılır.
    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, 0)
            if (id <= 0) return
            if (intent.action == AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION) {
                attach(id)
            } else {
                engines.remove(id)?.release()
            }
            publish()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (!started) start()
        return START_STICKY
    }

    private fun start() {
        started = true
        Repo.load(this)
        audio = getSystemService(AudioManager::class.java)
        global = attach(0)
        if (!global) {
            val filter = IntentFilter().apply {
                addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
            }
            registerReceiver(sessionReceiver, filter, RECEIVER_EXPORTED)
        }
        surround = Surround.create()
        sessions = Sessions(this) { Repo.session.value = it }
        audio.registerAudioDeviceCallback(deviceCallback, handler)
        updateRoute()
        scope.launch {
            Repo.settings.collect { s ->
                val params = engineParams(s)
                engines.values.forEach { safely { it.apply(params) } }
                enableEngines()
            }
        }
        scope.launch { Repo.bypass.collect { enableEngines() } }
        scope.launch { Repo.session.collect { enableEngines() } }
        scope.launch {
            while (true) {
                Updater.check(this@EqService)
                Updater.notifyIfAvailable(this@EqService)
                delay(UPDATE_EVERY_MS)
            }
        }
        refreshTile()
    }

    private fun attach(id: Int): Boolean {
        engines.remove(id)?.release()
        return try {
            val engine = Engine(id)
            engine.apply(engineParams(Repo.settings.value))
            engine.enabled = speaker && !Repo.bypass.value
            engines[id] = engine
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Efekt kurulamadı, oturum $id", e)
            false
        }
    }

    private fun scheduleRoute() {
        handler.removeCallbacks(refreshRoute)
        handler.postDelayed(refreshRoute, 600)
    }

    private fun updateRoute() {
        speaker = isSpeakerRoute(audio)
        enableEngines()
        publish()
    }

    private fun enableEngines() {
        val on = speaker && !Repo.bypass.value
        engines.values.forEach { safely { it.enabled = on } }
        surround?.let { safely { it.enabled = on && Repo.settings.value.surround } }
        val s = Repo.settings.value
        if (on && s.sources != 0) {
            if (haptics == null) haptics = Haptics.create(this) { sessions?.refreshSoon() }
        } else {
            haptics?.release()
            haptics = null
        }
        ambient(if (on) s.spatial else 0f)
    }

    /** 3B açıkken çalan uygulamanın oturumuna çevresel yankı takılır. */
    private fun ambient(amount: Float) {
        val session = Repo.session.value
        if (ambience != null && (amount <= 0f || ambience?.session != session)) {
            ambience?.let { safely { it.release() } }
            ambience = null
        }
        if (amount <= 0f || session == null) return
        if (ambience == null) {
            ambience = Ambience.create(session)
            ambienceAmount = 0f
        }
        // Yankı yalnızca kademe değişince yeniden ayarlanır; her ayar hareketinde değil.
        if (amount != ambienceAmount) {
            ambience?.let { safely { it.set(amount) } }
            ambienceAmount = amount
        }
    }

    private fun publish() {
        Repo.status.value = Status(
            running = true,
            speaker = speaker,
            global = global,
            sessions = if (global) 0 else engines.size,
        )
        getSystemService(NotificationManager::class.java).notify(1, notification())
    }

    private fun safely(block: () -> Unit) {
        try {
            block()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Efekt güncellenemedi", e)
        }
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Ekolayzer", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, EqService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_eq)
            .setContentTitle("MirTune açık")
            .setContentText(if (speaker) "Hoparlör ayarı uygulanıyor" else "Hoparlör kullanılmıyor, beklemede")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Kapat", stop).build())
            .setOngoing(true)
            .build()
    }

    private fun refreshTile() =
        TileService.requestListeningState(this, ComponentName(this, EqTile::class.java))

    override fun onDestroy() {
        if (started) {
            handler.removeCallbacks(refreshRoute)
            audio.unregisterAudioDeviceCallback(deviceCallback)
            if (!global) unregisterReceiver(sessionReceiver)
        }
        scope.cancel()
        Repo.bypass.value = false
        engines.values.forEach { safely { it.release() } }
        engines.clear()
        haptics?.release()
        haptics = null
        sessions?.release()
        sessions = null
        ambience?.let { safely { it.release() } }
        ambience = null
        Repo.session.value = null
        surround?.let { safely { it.release() } }
        surround = null
        Repo.status.value = Status()
        refreshTile()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MirTune"
        private const val CHANNEL = "eq"
        private const val UPDATE_EVERY_MS = 6 * 60 * 60 * 1000L
        private const val ACTION_STOP = "com.mir.mirtune.STOP"

        fun start(c: Context) {
            c.startForegroundService(Intent(c, EqService::class.java))
        }

        fun stop(c: Context) {
            c.stopService(Intent(c, EqService::class.java))
        }
    }
}

/** Medya sesi şu anda telefonun kendi hoparlöründen mi çıkıyor? */
fun isSpeakerRoute(audio: AudioManager): Boolean {
    val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
    val devices = audio.getAudioDevicesForAttributes(media)
    return devices.isEmpty() || devices.any {
        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER || it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE
    }
}
