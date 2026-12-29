package io.github.nick3m.player.playback

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Vlastnosti ekvalizéru daného telefonu; null, dokud služba neběží nebo když ho telefon nemá. */
data class EqInfo(val centersHz: List<Int>, val minGain: Int, val maxGain: Int, val hasBass: Boolean)

val eqInfo = MutableStateFlow<EqInfo?>(null)

sealed interface Sleep {
    /** Čas podle [SystemClock.elapsedRealtime], který neovlivní přenastavení hodin. */
    data class At(val elapsed: Long) : Sleep
    data object EndOfTrack : Sleep
}

/** Nejvýš 12 hodin; null znamená neplatný vstup. */
fun parseSleepMinutes(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..720 }

object SleepTimer {
    private val _state = MutableStateFlow<Sleep?>(null)
    val state: StateFlow<Sleep?> = _state
    fun minutes(n: Int) { _state.value = Sleep.At(SystemClock.elapsedRealtime() + n * 60_000L) }
    fun endOfTrack() { _state.value = Sleep.EndOfTrack }
    fun cancel() { _state.value = null }
}
