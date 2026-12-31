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

const val SAFE_POWER = 0.7f               // motor varsayılan olarak bunu geçmez
const val BOOST_MS = 60 * 60 * 1000L      // "sınırları zorla" bir saat sürer

fun boosted(s: Settings, now: Long) = s.boostUntil - now in 1..BOOST_MS

fun powerCap(s: Settings, now: Long) = if (boosted(s, now)) 1f else SAFE_POWER

/** Telefonun hazır dokunuşu. ms: S24 Ultra'da ivmeölçerle ölçülen süresi. */
enum class Touch(val ms: Int) { LOW_TICK(11), TICK(5), CLICK(14), THUD(300) }

data class Tap(val touch: Touch, val scale: Float, val delayMs: Int)

sealed interface Command {
    data class Play(val taps: List<Tap>) : Command
    data class Shot(val ms: Long, val scale: Float) : Command // süresi ayarlanabilen düz kick
    data object Cancel : Command
}

val KICK_STYLES = listOf("Düz" to null, "Tok" to Touch.LOW_TICK, "Keskin" to Touch.CLICK, "Ağır" to Touch.THUD)

/**
 * [hz] hızında vuracak dokunuş dizisi. Motorun kendi titreşim frekansı değiştirilemiyor;
 * sub basın perdesi vuruş sıklığıyla verilir. Aralıklar 1 ms'ye yuvarlanır, hata birikmez.
 */
fun pulseTrain(hz: Float, count: Int, scale: Float): List<Tap> {
    val period = 1000f / hz
    var used = 0
    return List(count) { i ->
        val delay = if (i == 0) 0 else (i * period - used - Touch.CLICK.ms).roundToInt().coerceAtLeast(0)
        used += delay + if (i == 0) 0 else Touch.CLICK.ms
        Tap(Touch.CLICK, scale, delay)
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
        val style = KICK_STYLES.getOrElse(s.kickStyle) { KICK_STYLES[0] }.second
        if (s.has(Source.SUB) && beat.subHz > 0f) {
            val changed = abs(beat.subHz - subHz) > 1.5f && now - subFrom >= 60
            if (!kick && subUntil != 0L && now < subUntil && !changed) return null
            if (!kick && subUntil == 0L && now < kickUntil) return null
            val period = 1000f / beat.subHz
            val count = (SUB_CHUNK_MS / period).roundToInt().coerceIn(3, 8)
            val level = power * (0.35f + 0.4f * beat.subLevel)
            var taps = pulseTrain(beat.subHz, count, level)
            // Kick + sub: ilk vuruş tam güçte, ardından sub devam eder.
            if (kick) taps = listOf(Tap(Touch.CLICK, power, 0)) + taps.drop(1)
            subHz = beat.subHz
            subFrom = now
            subUntil = now + (count * period).roundToInt()
            return Command.Play(taps)
        }
        val stopped = subUntil != 0L
        subUntil = 0L
        subHz = 0f
        if (kick) {
            busyUntil = now + 90
            kickUntil = now + if (style == Touch.THUD) 120 else 40
            return if (style == null) Command.Shot(s.kickMs.roundToInt().toLong(), power)
            else Command.Play(listOf(Tap(style, power, 0)))
        }
        if (now >= busyUntil) {
            val tap = when {
                beat.drum && s.has(Source.DRUM) -> Tap(Touch.TICK, power, 0)
                beat.guitar && s.has(Source.GUITAR) -> Tap(Touch.CLICK, power * 0.6f, 0)
                else -> null
            }
            if (tap != null) {
                busyUntil = now + 70
                return Command.Play(listOf(tap))
            }
            if (s.has(Source.VOCAL) && beat.voice > 0f && now >= voiceAt) {
                voiceAt = now + 60
                return Command.Play(listOf(Tap(Touch.LOW_TICK, power * (0.3f + 0.6f * beat.voice), 0)))
            }
        }
        return if (stopped) Command.Cancel else null
    }

    private companion object {
        const val SUB_CHUNK_MS = 120f
    }
}
