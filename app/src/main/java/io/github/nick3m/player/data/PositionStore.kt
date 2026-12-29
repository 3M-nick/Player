package io.github.nick3m.player.data

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Místa, kde skončil poslech dlouhých nahrávek, podle [Song.key]. */
class PositionStore(private val prefs: SharedPreferences) {
    private val _state = MutableStateFlow(
        prefs.all.entries.mapNotNull { (key, value) -> (value as? Long)?.let { key to it } }.toMap(),
    )
    val state: StateFlow<Map<String, Long>> = _state

    fun save(song: Song, positionMs: Long) {
        if (!song.isLong) return
        when {
            positionMs < IGNORED_START_MS -> Unit // pouhé otevření nesmí přepsat dřívější místo
            positionMs > song.durationMs - FINISHED_MS -> clear(song)
            else -> {
                _state.value += song.key to positionMs
                prefs.edit { putLong(song.key, positionMs) }
            }
        }
    }

    fun replace(positions: Map<String, Long>) {
        _state.value = positions
        prefs.edit {
            clear()
            positions.forEach { (key, position) -> putLong(key, position) }
        }
    }

    fun moved(map: Map<String, String>) {
        val old = _state.value.filterKeys(map::containsKey)
        if (old.isEmpty()) return
        // Má-li nový soubor už vlastní místo, je novější, a proto platí.
        replace(old.mapKeys { map.getValue(it.key) } + (_state.value - old.keys))
    }

    fun clear(song: Song) {
        if (song.key !in _state.value) return
        _state.value -= song.key
        prefs.edit { remove(song.key) }
    }

    private companion object {
        const val IGNORED_START_MS = 5_000L
        const val FINISHED_MS = 30_000L
    }
}
