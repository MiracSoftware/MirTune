package com.mir.mirtune

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

// Çalan sesin çözümlenmesi. Android'e bağımlı değil, bilgisayarda test edilir.

const val SAMPLE_RATE = 48000

/**
 * Visualizer üst üste binen kısa pencereler verir. Ortak kısmı bulup yalnızca yeni örnekleri
 * döndürür; böylece kesintisiz dalga elde edilir.
 */
class Stitcher {
    private var last: ByteArray? = null

    /** [expected]: önceki pencereden beri geçen süreye karşılık gelen örnek sayısı. */
    fun add(window: ByteArray, expected: Int): FloatArray {
        val previous = last
        last = window.copyOf()
        val from = if (previous == null) 0 else window.size - newCount(previous, window, expected)
        return FloatArray(window.size - from) { ((window[from + it].toInt() and 0xFF) - 128) / 128f }
    }

    private fun newCount(a: ByteArray, b: ByteArray, expected: Int): Int {
        val n = b.size
        if (expected >= n) return n
        for (d in 0 until n) {
            val low = expected - d
            if (low in 0 until n && overlaps(a, b, low)) return low
            val high = expected + d
            if (d > 0 && high in 0 until n && overlaps(a, b, high)) return high
        }
        return n
    }

    private fun overlaps(a: ByteArray, b: ByteArray, shift: Int): Boolean {
        for (i in shift until a.size) if (a[i] != b[i - shift]) return false
        return true
    }
}

private class Biquad(
    private val b0: Float, private val b1: Float, private val b2: Float,
    private val a1: Float, private val a2: Float,
) {
    private var z1 = 0f
    private var z2 = 0f

    fun step(x: Float): Float {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    companion object {
        private fun make(hz: Float, rate: Int, q: Float, b: (Float, Float) -> Triple<Float, Float, Float>): Biquad {
            val w = (2 * PI * hz / rate).toFloat()
            val alpha = sin(w) / (2 * q)
            val a0 = 1 + alpha
            val (b0, b1, b2) = b(cos(w), alpha)
            return Biquad(b0 / a0, b1 / a0, b2 / a0, -2 * cos(w) / a0, (1 - alpha) / a0)
        }

        fun low(hz: Float, rate: Int, q: Float) = make(hz, rate, q) { c, _ -> Triple((1 - c) / 2, 1 - c, (1 - c) / 2) }
        fun high(hz: Float, rate: Int, q: Float) = make(hz, rate, q) { c, _ -> Triple((1 + c) / 2, -(1 + c), (1 + c) / 2) }
        fun band(hz: Float, rate: Int, q: Float) = make(hz, rate, q) { _, al -> Triple(al, 0f, -al) }
    }
}

/**
 * Ani yükselişi bulur. Eşik sabit değil: son birkaç saniyenin en yüksek seviyesine göre
 * kendini ayarlar, bu yüzden hassasiyet ayarı gerekmez.
 */
private class Onset(private val floor: Float, private val share: Float) {
    private var peak = 0f
    private val recent = FloatArray(8) // 80 ms
    private var at = 0
    private var since = 100

    fun step(level: Float): Boolean {
        peak = max(level, peak * PEAK_DECAY)
        val low = recent.min()
        recent[at] = level
        at = (at + 1) % recent.size
        since++
        val hit = since >= 14 && level > max(floor, share * peak) && level > low * 1.6f && level - low > 0.25f * peak
        if (hit) since = 0
        return hit
    }
}

private const val PEAK_DECAY = 0.99769f // 10 ms'lik adımda, 3 saniyede yarıya

/** Bir okumada olanlar. subHz = 0 ise sub bas yok. */
data class Beat(
    val kick: Boolean = false,
    val drum: Boolean = false,
    val guitar: Boolean = false,
    val voice: Float = 0f,   // 0..1
    val subHz: Float = 0f,
    val subLevel: Float = 0f, // 0..1, son saniyelerin en güçlüsüne göre
)

/** Sub bas [subLo]-[subHi] Hz, kick 63-75 Hz. */
class Analyzer(var subLo: Float = 36f, var subHi: Float = 56f) {
    private val antiAlias = listOf(Biquad.low(160f, SAMPLE_RATE, 0.54f), Biquad.low(160f, SAMPLE_RATE, 1.31f))
    private val kickBand = listOf(Biquad.band(68.5f, LOW_RATE, 3f), Biquad.band(68.5f, LOW_RATE, 3f))
    private val drumBand = Biquad.high(2500f, SAMPLE_RATE, 0.71f)
    private val guitarBand = listOf(Biquad.high(200f, SAMPLE_RATE, 0.71f), Biquad.low(1200f, SAMPLE_RATE, 0.71f))
    private val voiceBand = listOf(Biquad.high(350f, SAMPLE_RATE, 0.71f), Biquad.low(3200f, SAMPLE_RATE, 0.71f))

    private val kickOnset = Onset(0.012f, 0.45f)
    private val drumOnset = Onset(0.012f, 0.4f)
    private val guitarOnset = Onset(0.02f, 0.4f)

    private val ring = FloatArray(WINDOW) // 2 kHz, son 100 ms
    private var ringAt = 0
    private var samples = 0
    private var kickMax = 0f
    private var drumSum = 0f
    private var guitarSum = 0f
    private var voiceSum = 0f
    private var voicePeak = 0f
    private var sinceDrum = 100
    private var subPeak = 0f
    private var subRun = 0
    private var subMiss = 0
    private var subHz = 0f
    private var subLevel = 0f

    /** Yeni örnekleri işler, bu sırada olanları döndürür. */
    fun push(audio: FloatArray): Beat {
        var kick = false
        var drum = false
        var guitar = false
        var voice = 0f
        for (x in audio) {
            var low = x
            antiAlias.forEach { low = it.step(low) }
            val d = drumBand.step(x)
            drumSum += d * d
            var g = x
            guitarBand.forEach { g = it.step(g) }
            guitarSum += g * g
            var v = x
            voiceBand.forEach { v = it.step(v) }
            voiceSum += v * v
            samples++
            if (samples % DECIMATE == 0) {
                ring[ringAt] = low
                ringAt = (ringAt + 1) % WINDOW
                var k = low
                kickBand.forEach { k = it.step(k) }
                kickMax = max(kickMax, abs(k))
            }
            if (samples == HOP) {
                samples = 0
                val drumLevel = sqrt(drumSum / HOP)
                val guitarLevel = sqrt(guitarSum / HOP)
                val voiceLevel = sqrt(voiceSum / HOP)
                drumSum = 0f
                guitarSum = 0f
                voiceSum = 0f
                if (kickOnset.step(kickMax)) kick = true
                kickMax = 0f
                sinceDrum++
                if (drumOnset.step(drumLevel)) {
                    drum = true
                    sinceDrum = 0
                }
                // Gitar: davul vuruşuyla aynı ana denk gelmeyen orta frekans yükselişi.
                if (guitarOnset.step(guitarLevel) && sinceDrum > 3) guitar = true
                voicePeak = max(voiceLevel, voicePeak * PEAK_DECAY)
                voice = if (voiceLevel > max(0.015f, 0.3f * voicePeak)) (voiceLevel / voicePeak).coerceAtMost(1f) else 0f
                findSub()
            }
        }
        return Beat(kick, drum, guitar, voice, subHz, subLevel)
    }

    private fun findSub() {
        val amp = FloatArray(BINS)
        for (b in 0 until BINS) {
            var re = 0f
            var im = 0f
            for (i in 0 until WINDOW) {
                val x = ring[(ringAt + i) % WINDOW]
                re += x * COS[b][i]
                im += x * SIN[b][i]
            }
            amp[b] = sqrt(re * re + im * im) * 4f / WINDOW
        }
        val strongest = amp.max()
        var best = -1
        for (b in 1 until BINS - 1) {
            val hz = FIRST_HZ + b
            val isPeak = amp[b] >= amp[b - 1] && amp[b] > amp[b + 1]
            if (isPeak && hz >= subLo - 0.5f && hz <= subHi + 0.5f && (best < 0 || amp[b] > amp[best])) best = b
        }
        subPeak *= PEAK_DECAY
        val found = best >= 0 && amp[best] > max(SUB_MIN, 0.3f * subPeak) && amp[best] > 0.25f * strongest
        if (!found) {
            subRun = 0
            if (++subMiss >= 2) {
                subHz = 0f
                subLevel = 0f
            }
            return
        }
        subMiss = 0
        subPeak = max(subPeak, amp[best])
        // Tepe iki adım arasındaysa gerçek frekansı tahmin et.
        val l = amp[best - 1]
        val c = amp[best]
        val r = amp[best + 1]
        val curve = l - 2 * c + r
        val hz = FIRST_HZ + best + if (curve < 0f) 0.5f * (l - r) / curve else 0f
        val steady = subRun == 0 || abs(hz - lastHz) <= 3f
        subRun = if (steady) subRun + 1 else 1
        lastHz = hz
        // Kısa bir kick sub sayılmasın: başlamak için 30 ms aynı perdede kalmalı.
        if (subHz > 0f || subRun >= 3) {
            subHz = hz.coerceIn(subLo, subHi)
            subLevel = (c / subPeak).coerceIn(0f, 1f)
        }
    }

    private var lastHz = 0f

    private companion object {
        const val DECIMATE = 24
        const val LOW_RATE = SAMPLE_RATE / DECIMATE
        const val HOP = SAMPLE_RATE / 100
        const val WINDOW = 200
        const val FIRST_HZ = 28
        const val BINS = 66 // 28..93 Hz
        const val SUB_MIN = 0.012f
        val HANN = FloatArray(WINDOW) { (0.5 - 0.5 * cos(2 * PI * it / (WINDOW - 1))).toFloat() }
        val COS = Array(BINS) { b -> FloatArray(WINDOW) { HANN[it] * cos(2 * PI * (FIRST_HZ + b) * it / LOW_RATE).toFloat() } }
        val SIN = Array(BINS) { b -> FloatArray(WINDOW) { HANN[it] * sin(2 * PI * (FIRST_HZ + b) * it / LOW_RATE).toFloat() } }
    }
}
