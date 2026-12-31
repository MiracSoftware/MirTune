package com.mir.mirtune

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.DynamicsProcessing.EqBand
import android.media.audiofx.DynamicsProcessing.Limiter
import android.media.audiofx.DynamicsProcessing.MbcBand

/** Tek bir ses oturumuna (0 = genel karışım) bağlı Dynamics Processing efekti. */
class Engine(sessionId: Int, frameMs: Float = FRAME_MS) {
    private val fx: DynamicsProcessing

    init {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2,
            true, BAND_EDGES.size,
            true, BANDS,
            false, 0,
            true,
        ).setPreferredFrameDuration(frameMs).build()
        fx = DynamicsProcessing(PRIORITY, sessionId, config)
    }

    fun apply(p: EngineParams) {
        fx.setInputGainAllChannelsTo(p.inputGainDb)
        listOf(p.bandGainsDb, p.rightGainsDb).forEachIndexed { channel, gains ->
            gains.forEachIndexed { i, gain ->
                fx.setPreEqBandByChannelIndex(channel, i, EqBand(true, BAND_EDGES[i], gain))
            }
        }
        check(p.dynamics.size == BANDS)
        p.dynamics.forEachIndexed { i, b ->
            fx.setMbcBandAllChannelsTo(
                i,
                MbcBand(true, b.upToHz, b.attackMs, b.releaseMs, b.ratio, b.thresholdDb, 6f, -90f, 1f, 0f, b.gainDb),
            )
        }
        fx.setLimiterAllChannelsTo(Limiter(true, true, 0, 1f, 80f, 50f, p.limiterDb, 0f))
    }

    var enabled: Boolean
        get() = fx.enabled
        set(value) {
            fx.enabled = value
        }

    val hasControl: Boolean get() = fx.hasControl()

    fun release() = fx.release()

    companion object {
        private const val PRIORITY = 1000
        private const val BANDS = 5
        const val FRAME_MS = 40f
    }
}
