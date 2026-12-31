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
    val outdoorFloorHz: Float = OUTDOOR_FLOOR_HZ, // açık havanın kendi alt sınırı
    val usage: Usage = Usage.MUZIK,
    val surround: Boolean = false, // sanal surround (telefon destekliyorsa)
    val musicMode: String? = null, // film/oyuna geçmeden önceki müzik modu
    val mode: String? = null, // hazır modun adı; null = Özel (gains ve bass elle ayarlanır)
    val kick: Float = 0f, // titreşim: 0 kapalı, 0.5 yumuşak, 1 vurucu
    val sub: Float = 0f, // 808 titreşimi: 0 kapalı, 0.5 hafif, 1 güçlü
    val vibe: Float = 0.7f, // titreşim gücü
    val kickStyle: Int = 0, // KICK_STYLES sırası
    val kickMs: Float = 35f, // düz kick titreşiminin süresi
    val subStyle: Int = 0, // SUB_STYLES sırası
    val tailMs: Float = 300f, // 808 titreşiminin en uzun süresi
    val sens: Float = 0.5f, // vuruş hassasiyeti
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
private const val BOX_CUT_DB = 2f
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
    val gains = s.activeGains()
    val bass = s.activeBass()
    val floor = floorFor(s)
    val boost = min(BASS_GAIN_DB * bass, MAX_DYNAMIC_DB)

    val eq = BAND_CENTERS.map { hz ->
        val box = if (hz in 355f..600f) BOX_CUT_DB * bass else 0f // "kutu" hissi veren bölge
        val full = if (hz in 105f..BASS_TOP_HZ || hz >= 10000f) SPATIAL_FULL_DB * s.spatial else 0f
        val user = (userGainAt(gains, hz) + full - box).coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB)
        when {
            hz < floor -> min(user, 0f) + LOW_CUT_DB
            hz < 105f -> min(user, MAX_BASS_DB - boost - DEEP_GUARD_DB)
            hz <= BASS_TOP_HZ -> min(user, MAX_BASS_DB - boost)
            else -> user
        }
    }

    var ratio = 1f + 2f * bass + (if (s.outdoor) 1f else 0f) + (if (s.smart) 1f else 0f)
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
        Band(900f, gainDb = air),
        Band(
            6000f,
            ratio = 1f + bass + (if (s.smart) 1f else 0f),
            thresholdDb = if (s.smart) -28f else -24f,
            gainDb = air,
        ),
        Band(20000f, gainDb = -2f * bass),
    )
    // Ana ses kısılmaz; tepeleri limiter tutar.
    fun side(sign: Float) = eq.mapIndexed { i, db ->
        (db + sign * SPATIAL_DB * s.spatial * (SPATIAL_SPLIT[i] ?: 0f)).coerceIn(-24f, MAX_GAIN_DB)
    }
    return EngineParams(0f, side(1f), dynamics, min(MAX_LIMITER_DB, s.limiterDb), side(-1f))
}

data class Preset(val name: String, val gains: List<Float>, val bass: Float)

// Mod değerleri arka planda uygulanır. Bas gücü 0.55'i geçmez: daha yükseği "kutudan" duyuluyor.
private fun preset(name: String, bass: Float, vararg gains: Int) = Preset(name, gains.map { it.toFloat() }, bass)

val PRESETS = listOf(
    preset("Düz", 0f, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
    preset("Bas", 0.5f, 0, 0, 3, 0, -3, -1, 0, 0, 1, 1),
    preset("808", 0.55f, 0, 0, 4, 1, -3, -3, -3, -2, -1, 0),
    preset("Vokal", 0.2f, -3, -2, -2, -1, 0, 3, 4, 2, 0, -1),
    preset("Tiz", 0.2f, 0, 0, 0, -1, -2, 1, 2, 4, 5, 5),
    preset("Gece", 0.3f, -4, -3, -1, 0, 0, 2, 1, 0, -1, -2),
)

val FILM_PRESETS = listOf(
    preset("Sinema", 0.45f, 0, 0, 2, 0, -2, 0, 1, 2, 1, 1),
    preset("Diyalog", 0.2f, -4, -3, -2, -2, 0, 3, 4, 3, 0, -1),
    preset("Gece", 0.35f, -4, -3, -2, -1, 1, 3, 3, 1, -2, -3),
)

val GAME_PRESETS = listOf(
    preset("Aksiyon", 0.4f, 0, 0, 2, 0, -3, -1, 1, 3, 4, 3),
    preset("Adım sesi", 0f, -4, -4, -3, -2, -2, 1, 3, 5, 5, 3),
)

fun presetsFor(u: Usage) = when (u) {
    Usage.MUZIK -> PRESETS
    Usage.FILM -> FILM_PRESETS
    Usage.OYUN -> GAME_PRESETS
}

fun Settings.preset() = presetsFor(usage).firstOrNull { it.name == mode }

fun Settings.activeGains() = preset()?.gains ?: gains

fun Settings.activeBass() = preset()?.bass ?: bass

fun Settings.isCustom() = preset() == null

/** Kullanım değişince o türün ilk modu gelir; müzik modu saklanıp geri verilir. */
fun Settings.withUsage(u: Usage): Settings {
    if (u == usage) return this
    val kept = if (usage == Usage.MUZIK) copy(musicMode = mode) else this
    return kept.copy(
        usage = u,
        surround = u != Usage.MUZIK,
        mode = if (u == Usage.MUZIK) kept.musicMode else presetsFor(u)[0].name,
    )
}

fun Settings.with(p: Preset) = copy(mode = p.name)

fun Settings.matches(p: Preset) = mode == p.name

fun encodeGains(g: List<Float>) = g.joinToString(",")

fun decodeGains(s: String?): List<Float> {
    val list = s?.split(",")?.mapNotNull { it.toFloatOrNull() }
    return if (list?.size == SLIDER_HZ.size) list else List(SLIDER_HZ.size) { 0f }
}
