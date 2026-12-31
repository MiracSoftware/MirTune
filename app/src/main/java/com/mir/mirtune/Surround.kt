package com.mir.mirtune

import android.media.AudioFormat
import android.media.audiofx.Virtualizer
import android.util.Log

/**
 * Genel karışıma hoparlör için sanal surround (transaural) ekler.
 * Her telefon desteklemez; desteklemiyorsa hiçbir şey açılmaz. 5.1 veya Dolby Atmos değildir.
 */
@Suppress("DEPRECATION") // genel oturum için başka bir sistem efekti yok
class Surround private constructor(private val fx: Virtualizer) {
    var enabled: Boolean
        get() = fx.enabled
        set(value) {
            fx.enabled = value
        }

    fun release() = fx.release()

    companion object {
        private const val STRENGTH: Short = 600 // 0..1000; yüksek değer sesi bozabilir

        /** Hoparlörde desteklenmiyorsa null. */
        fun create(): Surround? {
            var fx: Virtualizer? = null
            return try {
                val v = Virtualizer(0, 0).also { fx = it }
                val mode = Virtualizer.VIRTUALIZATION_MODE_TRANSAURAL
                if (v.canVirtualize(AudioFormat.CHANNEL_OUT_STEREO, mode) && v.forceVirtualizationMode(mode)) {
                    v.setStrength(STRENGTH)
                    Surround(v)
                } else {
                    v.release()
                    null
                }
            } catch (e: RuntimeException) {
                Log.w("MirTune", "Sanal surround kurulamadı", e)
                fx?.release()
                null
            }
        }
    }
}
