package io.github.nick3m.player.data

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlin.math.ln
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray

enum class ThemeMode(val label: String) { SYSTEM("Podle systému"), LIGHT("Světlý"), DARK("Tmavý") }
enum class Accent(val label: String) {
    SYSTEM("Podle tapety"), VIOLET("Fialová"), AMBER("Jantarová"), TEAL("Tyrkysová"), ROSE("Růžová")
}

data class Look(val mode: ThemeMode = ThemeMode.SYSTEM, val accent: Accent = Accent.VIOLET)

/** Zisky jsou v milibelech (100 mB = 1 dB), jak je používá Android. */
data class EqSettings(val enabled: Boolean = false, val gains: List<Int> = emptyList(), val bass: Int = 0)

data class SavedQueue(val keys: List<String>, val index: Int, val positionMs: Long, val shuffle: Boolean, val repeat: Int)

class Settings(private val prefs: SharedPreferences) {
    private val _look = MutableStateFlow(
        Look(enumOr(prefs.getString("mode", null), ThemeMode.SYSTEM), enumOr(prefs.getString("accent", null), Accent.VIOLET)),
    )
    val look: StateFlow<Look> = _look

    private val _eq = MutableStateFlow(
        EqSettings(
            prefs.getBoolean("eq_on", false),
            prefs.getString("eq_gains", "").orEmpty().split(',').mapNotNull { it.toIntOrNull() },
            prefs.getInt("eq_bass", 0),
        ),
    )
    val eq: StateFlow<EqSettings> = _eq

    private val _speed = MutableStateFlow(prefs.getFloat("speed", 1f))
    /** Rychlost dlouhých nahrávek; hudba hraje vždy normálně. */
    val speed: StateFlow<Float> = _speed

    fun setSpeed(speed: Float) {
        _speed.value = speed
        prefs.edit { putFloat("speed", speed) }
    }

    fun setLook(look: Look) {
        _look.value = look
        prefs.edit { putString("mode", look.mode.name); putString("accent", look.accent.name) }
    }

    fun setEq(eq: EqSettings) {
        _eq.value = eq
        prefs.edit {
            putBoolean("eq_on", eq.enabled); putString("eq_gains", eq.gains.joinToString(",")); putInt("eq_bass", eq.bass)
        }
    }

    fun saveQueue(keys: List<String>) = prefs.edit { putString("queue", JSONArray(keys).toString()) }

    fun savePosition(index: Int, positionMs: Long, shuffle: Boolean, repeat: Int) = prefs.edit {
        putInt("q_index", index); putLong("q_pos", positionMs); putBoolean("q_shuffle", shuffle); putInt("q_repeat", repeat)
    }

    fun loadQueue() = SavedQueue(
        prefs.getString("queue", null)?.let { JSONArray(it).strings() }.orEmpty(),
        prefs.getInt("q_index", 0), prefs.getLong("q_pos", 0),
        prefs.getBoolean("q_shuffle", false), prefs.getInt("q_repeat", 0),
    )

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T) =
        enumValues<T>().firstOrNull { it.name == name } ?: default
}

/** Předvolba je křivka (frekvence v Hz → dB); počet pásem se liší podle telefonu, proto se dopočítává. */
enum class EqPreset(val label: String, private vararg val curve: Pair<Int, Double>) {
    FLAT("Neutrální", 1000 to 0.0),
    BASS("Basy", 60 to 6.0, 230 to 4.0, 910 to 0.0, 14000 to 0.0),
    ROCK("Rock", 60 to 5.0, 230 to 3.0, 910 to -1.0, 3600 to 3.0, 14000 to 5.0),
    POP("Pop", 60 to -1.0, 230 to 2.0, 910 to 5.0, 3600 to 1.0, 14000 to -2.0),
    JAZZ("Jazz", 60 to 4.0, 230 to 2.0, 910 to -2.0, 3600 to 2.0, 14000 to 5.0),
    CLASSICAL("Klasika", 60 to 5.0, 230 to 3.0, 910 to -2.0, 3600 to 4.0, 14000 to 4.0),
    VOICE("Hlas", 60 to -3.0, 230 to 0.0, 910 to 4.0, 3600 to 4.0, 14000 to 0.0);

    fun gains(centersHz: List<Int>): List<Int> = centersHz.map { hz ->
        val right = curve.indexOfFirst { it.first >= hz }
        val db = when (right) {
            -1 -> curve.last().second
            0 -> curve.first().second
            else -> {
                val (f0, g0) = curve[right - 1]
                val (f1, g1) = curve[right]
                g0 + (g1 - g0) * ln(hz.toDouble() / f0) / ln(f1.toDouble() / f0)
            }
        }
        (db * 100).toInt()
    }
}
