package com.mir.mirtune

import kotlin.math.abs
import kotlin.math.roundToInt

// Çözümlemeden titreşim komutu üretir. Android'e bağımlı değil.

/** Titreşim kaynakları; Settings.sources bunların bit toplamıdır. */
enum class Source(val bit: Int, val title: String) {
    KICK(1, "Kick"), SUB(2, "Sub bas"), DRUM(4, "Davul"), GUITAR(8, "Gitar"), VOCAL(16, "Vokal")
}

fun Settings.has(s: Source) = sources and s.bit != 0

fun Settings.toggled(s: Source) = copy(sources = sources xor s.bit)

const val SAFE_POWER = 0.85f              // ölçülen tam gücün oranı; motor varsayılan olarak bunu geçmez
const val BOOST_MS = 60 * 60 * 1000L      // "sınırları zorla" bir saat sürer

fun boosted(s: Settings, now: Long) = s.boostUntil - now in 1..BOOST_MS

fun powerCap(s: Settings, now: Long) = if (boosted(s, now)) 1f else SAFE_POWER

const val CLICK_MS = 14 // dizideki bir dokunuşun S24 Ultra'da ivmeölçerle ölçülen süresi

data class Tap(val scale: Float, val delayMs: Int)

/** Tek vuruşun bir parçası: [ms] boyunca [power] güçte (motorun tam gücüne oranla). */
data class Step(val ms: Long, val power: Float)

sealed interface Command {
    data class Train(val taps: List<Tap>) : Command // sub: hazır dokunuş dizisi, en az iki dokunuş
    data class Hit(val steps: List<Step>) : Command // tek vuruş: düz titreşim
    data object Cancel : Command
}

/**
 * İstenen motor gücünü (0..1) genlik değerine çevirir. S24 Ultra'da ivmeölçerle ölçüldü: motor genlik 70'te
 * neredeyse tam güce ulaşıyor, %85 güç yaklaşık 57 genlik demek. Genliği 0,85×255 vermek tam güç olurdu.
 */
fun amplitude(power: Float): Int {
    if (power <= 0f) return 0 // dalga biçiminde sessiz adım
    val p = power.coerceAtMost(1f)
    val i = CURVE.indexOfFirst { p <= it.first }.coerceAtLeast(1)
    val (p0, a0) = CURVE[i - 1]
    val (p1, a1) = CURVE[i]
    return (a0 + (a1 - a0) * (p - p0) / (p1 - p0)).roundToInt()
}

private val CURVE = listOf(
    0f to 16, 0.30f to 20, 0.42f to 28, 0.58f to 36, 0.69f to 44, 0.81f to 52, 0.97f to 70, 1f to 255,
)

val KICK_STYLES = listOf("Düz", "Tok", "Keskin", "Ağır")

// Tam genlikli darbenin süresi: motor tam gücünün %85'inin altında kalır (ivmeölçerle ölçüldü:
// tek başına 17 ms %80, ardından gövde gelirken 25 ms %84).
const val PUNCH_MS = 17
const val PUNCH_BODY_MS = 25

/**
 * Vuruşun "dık" diye başlaması için kısa, tam genlikli darbe. Genlik düşürülüp süre uzatılınca "zızt" oluyor;
 * bu yüzden güç, darbenin süresiyle ayarlanır. [body]: darbeden sonra titreşim sürecek mi.
 */
fun punch(power: Float, body: Boolean = false): Step {
    val full = if (body) PUNCH_BODY_MS else PUNCH_MS
    return Step((full * power / SAFE_POWER).roundToInt().coerceIn(6, full + 5).toLong(), 1f)
}

/** Kick dokuları: hepsi darbeyle başlar, ardından gelen gövdeyle ayrılır. */
fun kickShape(style: Int, ms: Float, power: Float): List<Step> = when (style) {
    1 -> listOf(punch(power * 0.7f, body = true), Step(40, power * 0.8f), Step(30, power * 0.55f))
    2 -> listOf(punch(power * 0.9f))
    3 -> listOf(punch(power, body = true), Step(70, power), Step(40, power * 0.7f))
    else -> {
        val first = punch(power * 0.8f, body = true)
        val rest = ms.roundToInt() - first.ms
        if (rest >= 10) listOf(first, Step(rest, power * 0.7f)) else listOf(punch(power * 0.9f))
    }
}

/**
 * [hz] hızında vuracak dokunuş dizisi. Motorun kendi titreşim frekansı değiştirilemiyor;
 * sub basın perdesi vuruş sıklığıyla verilir. Aralıklar 1 ms'ye yuvarlanır, hata birikmez.
 */
fun pulseTrain(hz: Float, count: Int, scale: Float): List<Tap> {
    val period = 1000f / hz
    var used = 0
    return List(count) { i ->
        val delay = if (i == 0) 0 else (i * period - used - CLICK_MS).roundToInt().coerceAtLeast(0)
        used += delay + if (i == 0) 0 else CLICK_MS
        Tap(scale, delay)
    }
}

/** Tek motoru paylaştırır: kick her şeyin önünde, sonra sub, davul, gitar, vokal. */
class Conductor {
    private var subUntil = 0L   // süren sub dizisinin bittiği an; 0 = yok
    private var subFrom = 0L
    private var subHz = 0f
    private var busyUntil = 0L  // kısa vuruş bitene kadar daha zayıfı onu kesmesin
    private var voiceAt = 0L
    private var kickUntil = 0L  // tek kick vuruşu bitmeden sub dizisi onu kesmesin

    fun next(beat: Beat, s: Settings, now: Long): Command? {
        val power = s.vibe * powerCap(s, System.currentTimeMillis())
        val kick = beat.kick && s.has(Source.KICK)
        // Kick kendi dokusuyla tek başına vurur; sub onun ardından sürer.
        if (!kick && s.has(Source.SUB) && beat.subHz > 0f) {
            val changed = abs(beat.subHz - subHz) > 1.5f && now - subFrom >= 60
            if (subUntil != 0L && now < subUntil && !changed) return null
            if (subUntil == 0L && now < kickUntil) return null
            val period = 1000f / beat.subHz
            val count = (SUB_CHUNK_MS / period).roundToInt().coerceIn(3, 8)
            val level = power * (0.35f + 0.4f * beat.subLevel)
            val taps = pulseTrain(beat.subHz, count, level)
            subHz = beat.subHz
            subFrom = now
            subUntil = now + (count * period).roundToInt()
            return Command.Train(taps)
        }
        val stopped = subUntil != 0L
        val ringing = stopped && now < subUntil
        subUntil = 0L
        subHz = 0f
        if (kick) {
            var steps = kickShape(s.kickStyle, s.kickMs, power)
            // Sub sürerken önce kısa bir sessizlik: vuruş titreşimin içinde kaybolmasın.
            if (ringing) steps = listOf(Step(QUIET_MS, 0f)) + steps
            val length = steps.sumOf { it.ms }
            busyUntil = now + maxOf(90, length + SPIN_MS)
            // Sub geç başlamasın diye uzun vuruşun kuyruğu kesilebilir.
            kickUntil = now + minOf(length, 100) + SPIN_MS + CLEAR_MS
            return Command.Hit(steps)
        }
        if (now >= busyUntil) {
            val hit = when {
                beat.drum && s.has(Source.DRUM) -> punch(power * 0.75f)
                beat.guitar && s.has(Source.GUITAR) -> Step(25, power * 0.65f)
                else -> null
            }
            if (hit != null) {
                busyUntil = now + 70
                return Command.Hit(listOf(hit))
            }
            if (s.has(Source.VOCAL) && beat.voice > 0f && now >= voiceAt) {
                voiceAt = now + 60
                return Command.Hit(listOf(Step(20, power * (0.5f + 0.5f * beat.voice))))
            }
        }
        return if (stopped) Command.Cancel else null
    }

    private companion object {
        const val SUB_CHUNK_MS = 120f
        const val SPIN_MS = 30L // motorun harekete geçme süresi
        const val QUIET_MS = 25L
        const val CLEAR_MS = 40L // kick'ten sonra sub dönmeden önceki boşluk
    }
}
