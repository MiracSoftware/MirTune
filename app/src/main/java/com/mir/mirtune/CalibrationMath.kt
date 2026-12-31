package com.mir.mirtune

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/** Ölçülen kaydırıcı bantları (Hz). 31-62 Hz hoparlörden çıkmaz, 16 kHz mikrofonda güvenilmez. */
val CAL_BANDS = listOf(125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f)

/** Her bantta üç ton çalınır; odanın tek frekanstaki yansımaları ortalanır. */
fun calTones(band: Float) = listOf(band * 0.84f, band, band * 1.19f)

/** Bas ağırlıklı hedef: alt-orta dolgun, tiz hafif yumuşak (dB, orta bölgeye göre). */
private val TARGET = mapOf(
    125f to 6f, 250f to 5f, 500f to 2f, 1000f to 0f, 2000f to -1f, 4000f to -3f, 8000f to -2f,
)

const val CAL_STRENGTH = 0.6f      // mikrofon da kusurlu olduğu için farkın yalnızca bir kısmı düzeltilir
const val CAL_MAX_BOOST = 6f
const val CAL_MAX_CUT = -8f
const val CAL_MIN_SNR_DB = 10f
const val CAL_BASS = 0.5f

/** Kayıttaki tek bir frekansın gücü, dB (Goertzel). */
fun toneLevelDb(samples: ShortArray, rate: Int, hz: Float): Float {
    val coeff = 2 * cos(2 * PI * hz / rate)
    var s1 = 0.0
    var s2 = 0.0
    for (i in samples.indices) {
        val window = 0.5 - 0.5 * cos(2 * PI * i / (samples.size - 1))
        val s0 = samples[i] / 32768.0 * window + coeff * s1 - s2
        s2 = s1
        s1 = s0
    }
    val power = s1 * s1 + s2 * s2 - coeff * s1 * s2
    val amplitude = 4 * kotlin.math.sqrt(power.coerceAtLeast(0.0)) / samples.size
    return (20 * log10(amplitude + 1e-9)).toFloat()
}

/** Birkaç tonun güç ortalaması, dB. */
fun averageDb(levels: List<Float>): Float =
    (10 * log10(levels.map { 10.0.pow(it / 10.0) }.average())).toFloat()

/**
 * Bant ölçümlerinden 10 kaydırıcı değeri üretir.
 * [signal] ve [noise] CAL_BANDS sırasındadır. Orta bölge duyulamadıysa null döner.
 */
fun calibrationGains(signal: List<Float>, noise: List<Float>): List<Float>? {
    val heard = CAL_BANDS.indices.map { signal[it] - noise[it] >= CAL_MIN_SNR_DB }
    val mids = CAL_BANDS.indices.filter { CAL_BANDS[it] in 500f..4000f && heard[it] }
    if (mids.size < 3) return null
    val reference = mids.map { signal[it] }.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }
    val byBand = CAL_BANDS.indices.associate { i ->
        val target = TARGET.getValue(CAL_BANDS[i])
        // Duyulmayan bas bandı: hoparlör zayıf kabul edilip sınır kadar yükseltilir.
        val gain = when {
            heard[i] -> (target - (signal[i] - reference)) * CAL_STRENGTH
            CAL_BANDS[i] < 500f -> CAL_MAX_BOOST
            else -> 0f
        }
        CAL_BANDS[i] to gain.coerceIn(CAL_MAX_CUT, CAL_MAX_BOOST).roundToInt().toFloat()
    }
    return SLIDER_HZ.map { byBand[it] ?: 0f }
}
