package com.mir.mirtune

/** Tek titreşim vuruşu. intensity 0..1, sharpness: 1'e yakın keskin, 0'a yakın tok. */
data class Pulse(val ms: Long, val intensity: Float, val sharpness: Float)

fun kickPulse(kick: Float, vibe: Float) =
    if (kick >= 1f) Pulse(35, vibe, 0.8f) else Pulse(60, 0.55f * vibe, 0.4f)

fun subPulse(sub: Float, vibe: Float, level: Float) = Pulse(60, (sub * vibe * level).coerceIn(0f, 1f) * 0.8f, 0.15f)

/**
 * 20 ms'de bir gelen bas seviyesinden (0..1) titreşim üretir.
 * Ani yükseliş = kick; yüksek kalan bas = 808. Android'e bağımlı değil.
 */
class BeatDetector {
    private var average = 0f
    private var sinceKick = 100
    private var held = 0

    fun step(level: Float, kick: Float, sub: Float, vibe: Float): Pulse? {
        val rise = level - average
        average += (level - average) * 0.2f
        sinceKick++
        held = if (level > SUB_LEVEL) held + 1 else 0
        if (vibe <= 0f) return null
        if (kick > 0f && level > KICK_LEVEL && rise > KICK_RISE && sinceKick >= KICK_GAP) {
            sinceKick = 0
            return kickPulse(kick, vibe)
        }
        // Kick vuruşu bitmeden 808 titreşimi onu kesmesin; her 40 ms'de bir yenilenir.
        if (sub > 0f && held >= SUB_HOLD && sinceKick > 3 && held % 2 == 0) return subPulse(sub, vibe, level)
        return null
    }

    private companion object {
        const val KICK_LEVEL = 0.3f
        const val KICK_RISE = 0.18f
        const val KICK_GAP = 7    // 140 ms
        const val SUB_LEVEL = 0.25f
        const val SUB_HOLD = 6    // 120 ms
    }
}
