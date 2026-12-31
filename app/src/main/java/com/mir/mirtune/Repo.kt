package com.mir.mirtune

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

data class Status(
    val running: Boolean = false,
    val speaker: Boolean = true,
    val global: Boolean = true,
    val sessions: Int = 0,
    val error: String? = null,
)

/** Arayüz, servis ve kutucuğun ortak durumu. */
object Repo {
    val settings = MutableStateFlow(Settings())
    val status = MutableStateFlow(Status())
    val bypass = MutableStateFlow(false)   // "Orijinali duy" basılıyken true
    val tileAdded = MutableStateFlow(false) // hızlı panelde tuş var mı
    val saved = MutableStateFlow(emptyList<SavedPreset>())
    var surroundSupported = false
        private set
    private var loaded = false

    private fun prefs(c: Context) = c.getSharedPreferences("mirtune", Context.MODE_PRIVATE)

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        // Telefonun özelliği: bir kez denenir, desteklenmiyorsa anahtar hiç gösterilmez.
        surroundSupported = Surround.create()?.also { it.release() } != null
        val p = prefs(c)
        settings.value = Settings(
            gains = decodeGains(p.getString("gains", null)),
            bass = p.getFloat("bass", 0f),
            floorHz = p.getFloat("floor", MIN_FLOOR_HZ).coerceAtLeast(MIN_FLOOR_HZ),
            limiterDb = p.getFloat("limiter", MAX_LIMITER_DB).coerceAtMost(MAX_LIMITER_DB),
            smart = p.getBoolean("smart", false),
            outdoor = p.getBoolean("outdoor", false),
            customGains = p.getString("customGains", null)?.let(::decodeGains),
            customBass = p.getFloat("customBass", 0f),
            outdoorFloorHz = p.getFloat("outdoorFloor", OUTDOOR_FLOOR_HZ).coerceAtLeast(OUTDOOR_FLOOR_HZ),
            usage = Usage.entries.firstOrNull { it.name == p.getString("usage", null) } ?: Usage.MUZIK,
            surround = p.getBoolean("surround", false),
            musicGains = p.getString("musicGains", null)?.let(::decodeGains),
            musicBass = p.getFloat("musicBass", 0f),
            spatial = p.getFloat("spatial", 0f).coerceIn(0f, 1f),
        ).rememberCustom()
        tileAdded.value = p.getBoolean("tileAdded", false)
        saved.value = decodePresets(p.getString("saved", null))
    }

    fun setTileAdded(c: Context, added: Boolean) {
        tileAdded.value = added
        prefs(c).edit().putBoolean("tileAdded", added).apply()
    }

    fun savePresets(c: Context, list: List<SavedPreset>) {
        saved.value = list
        prefs(c).edit().putString("saved", encodePresets(list)).apply()
    }

    fun update(c: Context, new: Settings) {
        val s = new.rememberCustom()
        settings.value = s
        prefs(c).edit()
            .putString("gains", encodeGains(s.gains))
            .putFloat("bass", s.bass)
            .putFloat("floor", s.floorHz)
            .putFloat("limiter", s.limiterDb)
            .putBoolean("smart", s.smart)
            .putBoolean("outdoor", s.outdoor)
            .putString("customGains", s.customGains?.let(::encodeGains))
            .putFloat("customBass", s.customBass)
            .putFloat("outdoorFloor", s.outdoorFloorHz)
            .putString("usage", s.usage.name)
            .putBoolean("surround", s.surround)
            .putString("musicGains", s.musicGains?.let(::encodeGains))
            .putFloat("musicBass", s.musicBass)
            .putFloat("spatial", s.spatial)
            .apply()
    }
}
