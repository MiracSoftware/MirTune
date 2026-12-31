package com.mir.mirtune

import android.media.audiofx.EnvironmentalReverb
import android.util.Log

/**
 * Çevresel yankı. Genel karışıma takılınca bu telefonda duyulmuyor (mikrofonla ölçüldü),
 * bu yüzden çalan uygulamanın kendi ses oturumuna takılır. Ardından gelen genel efekt
 * alt sınırı ve limiteri yine uyguladığı için hoparlör koruması değişmez.
 */
class Ambience private constructor(private val fx: EnvironmentalReverb, val session: Int) {
    /** amount: 0.5 hafif, 1 güçlü. */
    fun set(amount: Float) {
        val strong = amount > 0.75f
        fx.decayTime = if (strong) 1200 else 700
        fx.decayHFRatio = 700
        fx.diffusion = 1000
        fx.density = 1000
        fx.roomHFLevel = -600
        fx.roomLevel = (if (strong) -500 else -900).toShort()
        fx.reverbLevel = (if (strong) 600 else -200).toShort()
        fx.enabled = true
    }

    fun release() = fx.release()

    companion object {
        /** Oturuma takılamıyorsa null. */
        fun create(session: Int): Ambience? {
            var fx: EnvironmentalReverb? = null
            return try {
                Ambience(EnvironmentalReverb(1000, session).also { fx = it }, session)
            } catch (e: RuntimeException) {
                Log.w("MirTune", "Yankı kurulamadı: $session", e)
                fx?.release()
                null
            }
        }
    }
}
