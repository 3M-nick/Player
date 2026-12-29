package io.github.nick3m.player.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log
import io.github.nick3m.player.data.EqSettings

/** Systémové zvukové efekty navázané jen na zvuk této aplikace. */
class AudioEffects(sessionId: Int) {
    private val equalizer = create { Equalizer(0, sessionId) }
    private val bass = create { BassBoost(0, sessionId) }?.takeIf { it.strengthSupported }

    val info: EqInfo? = equalizer?.let { eq ->
        EqInfo(
            centersHz = List(eq.numberOfBands.toInt()) { eq.getCenterFreq(it.toShort()) / 1000 },
            minGain = eq.bandLevelRange[0].toInt(),
            maxGain = eq.bandLevelRange[1].toInt(),
            hasBass = bass != null,
        )
    }

    fun apply(settings: EqSettings) {
        // Efekt může převzít jiná aplikace nebo selhat ovladač; hudba kvůli tomu nesmí přestat hrát.
        guarded {
            equalizer?.let { eq ->
                for (band in 0 until eq.numberOfBands) {
                    val gain = settings.gains.getOrElse(band) { 0 }
                        .coerceIn(eq.bandLevelRange[0].toInt(), eq.bandLevelRange[1].toInt())
                    eq.setBandLevel(band.toShort(), gain.toShort())
                }
                eq.enabled = settings.enabled
            }
        }
        guarded {
            bass?.let {
                it.setStrength(settings.bass.coerceIn(0, 1000).toShort())
                it.enabled = settings.enabled && settings.bass > 0
            }
        }
    }

    fun release() {
        equalizer?.release()
        bass?.release()
    }

    private fun <T> create(block: () -> T): T? = guarded(block)

    private fun <T> guarded(block: () -> T): T? = try {
        block()
    } catch (e: RuntimeException) {
        Log.w("AudioEffects", "Efekt není dostupný", e)
        null
    }
}
