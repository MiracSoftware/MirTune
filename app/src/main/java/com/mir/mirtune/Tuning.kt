package com.mir.mirtune

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** Kullanıcının ayarları. Android'e bağımlı değil, bilgisayarda test edilir. */
data class Settings(
    val gains: List<Float> = List(SLIDER_HZ.size) { 0f },
    val bass: Float = 0f,          // 0..1
    val floorHz: Float = MIN_FLOOR_HZ, // bunun altı hoparlöre gönderilmez
    val limiterDb: Float = MAX_LIMITER_DB,
    val smart: Boolean = false,    // sese göre daha güçlü uyarlama
    val outdoor: Boolean = false,  // açık hava modu
    val customGains: List<Float>? = null, // "Özel" modu: kullanıcının son kendi ayarı
    val customBass: Float = 0f,
    val outdoorFloorHz: Float = OUTDOOR_FLOOR_HZ, // açık havanın kendi alt sınırı
    val usage: Usage = Usage.MUZIK,
    val surround: Boolean = false, // sanal surround (telefon destekliyorsa)
    val musicGains: List<Float>? = null, // film/oyuna geçmeden önceki müzik ayarı
    val musicBass: Float = 0f,
    val spatial: Float = 0f, // 3B genişlik: 0 kapalı, 0.5 hafif, 1 güçlü
)

/** Kullanım amacı. Mesafe, hoparlörler arası ~16 cm'ye göre kaba bir öneridir. */
enum class Usage(val title: String, val distance: String) {
    MUZIK("Müzik", "30–50 cm"),
    FILM("Film", "yaklaşık 30 cm"),
    OYUN("Oyun", "yaklaşık 30 cm"),
}

val SLIDER_HZ = listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)

/** Motorun bantları: bas bölgesi daha sık. Değer = bandın üst sınırı (Hz). */
val BAND_EDGES = listOf(50f, 75f, 105f, 150f, 210f, 300f, 420f, 700f, 1400f, 2800f, 5600f, 11300f, 20000f)
private val BAND_CENTERS = listOf(35f, 62f, 90f, 125f, 180f, 250f, 355f, 540f, 1000f, 2000f, 4000f, 8000f, 15000f)

const val MAX_GAIN_DB = 12f
// Hoparlör koruması: çalınamayan frekanslar kısılır, bas yükseltmesi sınırlıdır.
const val MIN_FLOOR_HZ = 75f       // S24 Ultra hoparlörünün en dip frekansı
const val OUTDOOR_FLOOR_HZ = 100f  // açık havada güç duyulan basa ayrılır
const val LOW_CUT_DB = -12f        // alt sınırın altı (ekolayzerde ve sıkıştırıcıda ayrı ayrı)
const val MAX_BASS_DB = 10f        // bas bölgesinde toplam yükseltme sınırı
const val BASS_GAIN_DB = 10f       // bas gücünün istediği yükseltme
const val MAX_DYNAMIC_DB = 8f      // bunun en fazla bu kadarı verilir
const val DEEP_GUARD_DB = 3f       // 105 Hz altında koni daha çok yorulur: bu kadar az yükselt
const val BASS_TOP_HZ = 350f
const val MAX_LIMITER_DB = -2f     // tepelerde pay bırakılır, çatlamayı önler
// 3B: 420 Hz üstünde iki hoparlöre birbirini tamamlayan farklar verilir; bas ortada ve tok kalır.
private const val SPATIAL_DB = 3f
private const val SPATIAL_FULL_DB = 1.5f // gövde ve parlaklık desteği
private val SPATIAL_SPLIT = mapOf(7 to 1f, 8 to -0.5f, 9 to 0.5f, 10 to -1f, 11 to 1f, 12 to -1f) // bant → sol

/** Dinamik (çok bantlı) sıkıştırıcının tek bandı. */
data class Band(
    val upToHz: Float,
    val ratio: Float = 1f,
    val thresholdDb: Float = 0f,
    val gainDb: Float = 0f,       // sıkıştırmadan sonra eklenir, sıkıştırıcı bunu geri yutamaz
    val attackMs: Float = 10f,
    val releaseMs: Float = 120f,
)

data class EngineParams(
    val inputGainDb: Float,
    val bandGainsDb: List<Float>,   // kaydırıcılar (sol hoparlör)
    val dynamics: List<Band>,
    val limiterDb: Float,
    val rightGainsDb: List<Float> = bandGainsDb,
)

/** Kaydırıcı değerlerinden istenen frekanstaki kazanç (logaritmik ara değer). */
fun userGainAt(gains: List<Float>, hz: Float): Float {
    if (hz <= SLIDER_HZ.first()) return gains.first()
    if (hz >= SLIDER_HZ.last()) return gains.last()
    val hi = SLIDER_HZ.indexOfFirst { it >= hz }
    val lo = hi - 1
    val t = (ln(hz / SLIDER_HZ[lo]) / ln(SLIDER_HZ[hi] / SLIDER_HZ[lo]))
    return gains[lo] + (gains[hi] - gains[lo]) * t
}

fun floorMin(s: Settings) = if (s.outdoor) OUTDOOR_FLOOR_HZ else MIN_FLOOR_HZ

fun floorFor(s: Settings) = max(if (s.outdoor) s.outdoorFloorHz else s.floorHz, floorMin(s))

fun Settings.withFloor(hz: Float) =
    if (outdoor) copy(outdoorFloorHz = max(hz, OUTDOOR_FLOOR_HZ)) else copy(floorHz = max(hz, MIN_FLOOR_HZ))

/**
 * Ayarlardan motor değerlerini üretir. Değerler çalarken değişmez; sese uyarlamayı
 * sıkıştırıcının kendisi yapar: kısık bas tam yükselir, yüksek bas daha az.
 */
fun engineParams(s: Settings): EngineParams {
    val floor = floorFor(s)
    val boost = min(BASS_GAIN_DB * s.bass, MAX_DYNAMIC_DB)

    val eq = BAND_CENTERS.map { hz ->
        val full = if (hz in 105f..BASS_TOP_HZ || hz >= 10000f) SPATIAL_FULL_DB * s.spatial else 0f
        val user = (userGainAt(s.gains, hz) + full).coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB)
        when {
            hz < floor -> min(user, 0f) + LOW_CUT_DB
            hz < 105f -> min(user, MAX_BASS_DB - boost - DEEP_GUARD_DB)
            hz <= BASS_TOP_HZ -> min(user, MAX_BASS_DB - boost)
            else -> user
        }
    }

    var ratio = 1f + 2f * s.bass + (if (s.outdoor) 1f else 0f) + (if (s.smart) 1f else 0f)
    var threshold = when {
        s.smart -> -24f
        s.outdoor -> -22f
        else -> -20f
    }
    // Kaydırıcıyla bas yükseltildiyse, bas gücü sıfır olsa da tepeler sıkıştırılır.
    val raised = BAND_CENTERS.indices.any { BAND_CENTERS[it] in floor..BASS_TOP_HZ && eq[it] > 0f }
    if (raised) {
        ratio = max(ratio, 3f)
        threshold = min(threshold, -14f)
    }

    val air = if (s.outdoor) 1.5f else 0f      // açık havada orta sesler de desteklenir
    val dynamics = listOf(
        Band(floor, gainDb = LOW_CUT_DB),
        Band(BASS_TOP_HZ, ratio, threshold, boost, attackMs = 10f, releaseMs = 150f),
        Band(900f, gainDb = 2f * s.bass + air),
        Band(
            6000f,
            ratio = 1f + s.bass + (if (s.smart) 1f else 0f),
            thresholdDb = if (s.smart) -28f else -24f,
            gainDb = air,
        ),
        Band(20000f, gainDb = -2f * s.bass),
    )
    // Ana ses kısılmaz; tepeleri limiter tutar.
    fun side(sign: Float) = eq.mapIndexed { i, db ->
        (db + sign * SPATIAL_DB * s.spatial * (SPATIAL_SPLIT[i] ?: 0f)).coerceIn(-24f, MAX_GAIN_DB)
    }
    return EngineParams(0f, side(1f), dynamics, min(MAX_LIMITER_DB, s.limiterDb), side(-1f))
}

data class Preset(val name: String, val gains: List<Float>, val bass: Float)

val PRESETS = listOf(
    Preset("Düz", List(10) { 0f }, 0f),
    Preset("Bas", listOf(0f, 0f, 3f, 2f, 0f, 0f, 0f, 0f, 1f, 1f), 0.8f),
    Preset("808", listOf(0f, 0f, 4f, 3f, 0f, -2f, -4f, -4f, -2f, 0f), 1f),
    Preset("Vokal", listOf(-3f, -2f, -1f, 0f, 2f, 4f, 4f, 2f, 0f, -1f), 0.2f),
    Preset("Tiz", listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 5f), 0.2f),
    Preset("Gece", listOf(-4f, -3f, -1f, 1f, 2f, 2f, 1f, 0f, -1f, -2f), 0.3f),
)

val FILM_PRESETS = listOf(
    Preset("Sinema", listOf(0f, 0f, 2f, 2f, 0f, 0f, 1f, 1f, 1f, 1f), 0.6f),
    Preset("Diyalog", listOf(-4f, -3f, -2f, -1f, 1f, 3f, 4f, 3f, 0f, -1f), 0.2f),
    Preset("Gece", listOf(-4f, -3f, -2f, 0f, 2f, 3f, 3f, 1f, -2f, -3f), 0.4f),
)

val GAME_PRESETS = listOf(
    Preset("Aksiyon", listOf(0f, 0f, 3f, 2f, 0f, -1f, 0f, 2f, 2f, 1f), 0.8f),
    Preset("Adım sesi", listOf(-4f, -4f, -3f, -1f, 0f, 2f, 4f, 5f, 3f, 1f), 0f),
)

fun presetsFor(u: Usage) = when (u) {
    Usage.MUZIK -> PRESETS
    Usage.FILM -> FILM_PRESETS
    Usage.OYUN -> GAME_PRESETS
}

/** Kullanım değişince o türün ilk modu gelir; müzik ayarı saklanıp geri verilir. */
fun Settings.withUsage(u: Usage): Settings {
    if (u == usage) return this
    val kept = if (usage == Usage.MUZIK) copy(musicGains = gains, musicBass = bass) else this
    val next = kept.copy(usage = u, surround = u != Usage.MUZIK)
    return if (u == Usage.MUZIK) {
        next.copy(gains = next.musicGains ?: PRESETS[0].gains, bass = next.musicBass)
    } else {
        next.with(presetsFor(u)[0])
    }
}

fun Settings.with(p: Preset) = copy(gains = p.gains, bass = p.bass)

fun Settings.matches(p: Preset) = gains == p.gains && bass == p.bass

fun Settings.isCustom() = presetsFor(usage).none { matches(it) }

/** Hazır modlardan farklı bir ayar yapıldıysa "Özel" olarak saklar. */
fun Settings.rememberCustom() = if (isCustom()) copy(customGains = gains, customBass = bass) else this

fun Settings.withCustom() = customGains?.let { copy(gains = it, bass = customBass) } ?: this

fun encodeGains(g: List<Float>) = g.joinToString(",")

fun decodeGains(s: String?): List<Float> {
    val list = s?.split(",")?.mapNotNull { it.toFloatOrNull() }
    return if (list?.size == SLIDER_HZ.size) list else List(SLIDER_HZ.size) { 0f }
}
