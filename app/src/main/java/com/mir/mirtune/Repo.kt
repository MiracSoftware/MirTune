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
    val session = MutableStateFlow<Int?>(null) // başka uygulamanın çalan ses oturumu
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
            outdoor = p.getBoolean("outdoor", false),
            outdoorFloorHz = p.getFloat("outdoorFloor", OUTDOOR_FLOOR_HZ).coerceAtLeast(OUTDOOR_FLOOR_HZ),
            usage = Usage.entries.firstOrNull { it.name == p.getString("usage", null) } ?: Usage.MUZIK,
            surround = p.getBoolean("surround", false),
            musicMode = p.getString("musicMode", null)?.ifEmpty { null },
            // Eski sürümde mod kaydedilmiyordu: son uygulanan değerler "Özel" olarak kalır.
            mode = p.getString("mode", null)?.ifEmpty { null },
            // 2.2 ve öncesi: ayrı kick ve 808 ayarı vardı.
            sources = p.getInt(
                "sources",
                (if (p.getFloat("kick", 0f) > 0f) Source.KICK.bit else 0) or
                    (if (p.getFloat("sub", 0f) > 0f) Source.SUB.bit else 0),
            ),
            vibe = p.getFloat("vibe", 0.7f),
            kickStyle = p.getInt("kickStyle", 0),
            kickMs = p.getFloat("kickMs", 35f),
            subLo = p.getFloat("subLo", 36f),
            subHi = p.getFloat("subHi", 56f),
            boostUntil = p.getLong("boostUntil", 0),
            spatial = p.getFloat("spatial", 0f).coerceIn(0f, 1f),
        )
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

    fun update(c: Context, s: Settings) {
        settings.value = s
        prefs(c).edit()
            .putString("gains", encodeGains(s.gains))
            .putFloat("bass", s.bass)
            .putFloat("floor", s.floorHz)
            .putFloat("limiter", s.limiterDb)
            .putBoolean("outdoor", s.outdoor)
            .putFloat("outdoorFloor", s.outdoorFloorHz)
            .putString("usage", s.usage.name)
            .putBoolean("surround", s.surround)
            .putString("musicMode", s.musicMode.orEmpty())
            .putString("mode", s.mode.orEmpty())
            .putInt("sources", s.sources)
            .putFloat("vibe", s.vibe)
            .putInt("kickStyle", s.kickStyle)
            .putFloat("kickMs", s.kickMs)
            .putFloat("subLo", s.subLo)
            .putFloat("subHi", s.subHi)
            .putLong("boostUntil", s.boostUntil)
            .putFloat("spatial", s.spatial)
            .apply()
    }
}
