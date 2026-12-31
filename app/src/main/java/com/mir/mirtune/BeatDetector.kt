package com.mir.mirtune

import kotlin.math.roundToInt

/** Titreşim dokusu. FLAT süresi ayarlanabilen düz titreşim; diğerleri telefonun hazır dokunuşları. */
enum class Texture { FLAT, SOFT, SHARP, HEAVY }

data class Pulse(val ms: Long, val intensity: Float, val texture: Texture = Texture.FLAT)

val KICK_STYLES = listOf("Düz" to Texture.FLAT, "Tok" to Texture.SOFT, "Keskin" to Texture.SHARP, "Ağır" to Texture.HEAVY)
val SUB_STYLES = listOf("Akıcı" to Texture.FLAT, "Tırtıklı" to Texture.SOFT)

fun kickPulse(s: Settings): Pulse {
    val power = s.vibe * if (s.kick >= 1f) 1f else 0.55f
    return Pulse(s.kickMs.roundToInt().toLong(), power, KICK_STYLES.getOrElse(s.kickStyle) { KICK_STYLES[0] }.second)
}

/** [left] kuyruğun kalan oranı (1 = yeni başladı); titreşim sonuna doğru zayıflar. */
fun subPulse(s: Settings, left: Float) = Pulse(
    90,
    (s.sub * s.vibe * (0.25f + 0.55f * left)).coerceIn(0f, 1f),
    SUB_STYLES.getOrElse(s.subStyle) { SUB_STYLES[0] }.second,
)

/**
 * 20 ms'de bir gelen seviyelerden titreşim üretir. level: 40-200 Hz'in en güçlüsü, deep: en alt bant.
 * Genel karışımda derin bas kısılmış okunduğu için 808 kuyruğu vuruştan başlatılır ve
 * derin bas kesilince durur. Android'e bağımlı değil.
 */
class BeatDetector {
    private var average = 0f
    private var deepAverage = 0f
    private var sinceHit = 100
    private var tail = 0      // 808 kuyruğunun kalan kare sayısı
    private var tailLength = 1

    fun step(level: Float, deep: Float, s: Settings): Pulse? {
        val rise = level - average
        average += (level - average) * 0.2f
        deepAverage += (deep - deepAverage) * 0.4f
        sinceHit++
        if (tail > 0) tail--
        if (s.vibe <= 0f) return null

        val scale = 1.5f - s.sens // hassasiyet arttıkça eşikler düşer
        if (level > HIT_LEVEL * scale && rise > HIT_RISE * scale && sinceHit >= HIT_GAP) {
            sinceHit = 0
            tailLength = (s.tailMs / FRAME_MS).roundToInt().coerceAtLeast(1)
            tail = tailLength
            if (s.kick > 0f) return kickPulse(s)
        }
        if (sinceHit > 4 && deepAverage < DEEP_MIN * scale) tail = 0
        // Kick bitmeden 808 onu kesmesin; 60 ms'de bir yenilenir.
        return if (s.sub > 0f && tail > 0 && sinceHit >= 3 && sinceHit % 3 == 0) {
            subPulse(s, tail.toFloat() / tailLength)
        } else {
            null
        }
    }

    private companion object {
        const val FRAME_MS = 20f
        const val HIT_LEVEL = 0.3f
        const val HIT_RISE = 0.18f
        const val HIT_GAP = 7     // 140 ms
        const val DEEP_MIN = 0.045f
    }
}
