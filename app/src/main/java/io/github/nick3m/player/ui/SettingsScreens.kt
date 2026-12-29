package io.github.nick3m.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nick3m.player.BuildConfig
import io.github.nick3m.player.data.Accent
import io.github.nick3m.player.data.EqPreset
import io.github.nick3m.player.data.ThemeMode
import io.github.nick3m.player.playback.eqInfo
import kotlin.math.roundToInt

@Composable
private fun Section(text: String) =
    Text(text, Modifier.padding(top = 20.dp, bottom = 6.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(options: List<T>, selected: T?, label: (T) -> String, onPick: (T) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(it == selected, { onPick(it) }, { Text(label(it)) }) }
    }

@Composable
fun SettingsScreen(ui: Ui) {
    val settings = ui.app.settings
    val look by settings.look.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenBar("Nastavení", ui.back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            MediaRow("Ekvalizér", "Předvolby, pásma a zesílení basů", { ui.open(Dest.EQ) }, { IconTile(Icons.Default.Equalizer) })
            Column(Modifier.padding(horizontal = 16.dp)) {
                Section("Vzhled")
                Choice(ThemeMode.entries, look.mode, { it.label }) { settings.setLook(look.copy(mode = it)) }
                Section("Barva")
                Choice(Accent.entries, look.accent, { it.label }) { settings.setLook(look.copy(accent = it)) }
                Section("Soukromí")
                Text("Aplikace nemá oprávnění k internetu, takže nemůže nic odeslat ani zobrazit reklamu. Playlisty, oblíbené a statistiky zůstávají jen v tomto telefonu a odinstalací se smažou.")
                Section("O aplikaci")
                Text("Player ${BuildConfig.VERSION_NAME}")
            }
        }
    }
}

@Composable
fun EqualizerScreen(ui: Ui) {
    val settings = ui.app.settings
    val eq by settings.eq.collectAsStateWithLifecycle()
    val info by eqInfo.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenBar("Ekvalizér", ui.back) { Switch(eq.enabled, { settings.setEq(eq.copy(enabled = it)) }, Modifier.padding(end = 12.dp)) }
        val device = info
        if (device == null) {
            EmptyState("Ekvalizér není dostupný", "Telefon ho aplikaci nenabídl. Zkus přehrávač zavřít a znovu otevřít.")
            return@Column
        }
        val gains = List(device.centersHz.size) { eq.gains.getOrElse(it) { 0 } }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Section("Předvolby")
            Choice(EqPreset.entries, EqPreset.entries.firstOrNull { it.gains(device.centersHz) == gains }, { it.label }) {
                settings.setEq(eq.copy(enabled = true, gains = it.gains(device.centersHz)))
            }
            Section("Pásma")
            device.centersHz.forEachIndexed { band, hz ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (hz >= 1000) "${(hz / 100f).roundToInt() / 10f} kHz".replace(".0 ", " ").replace('.', ',') else "$hz Hz", Modifier.width(76.dp))
                    Slider(
                        gains[band].toFloat(), { v -> settings.setEq(eq.copy(gains = gains.toMutableList().also { it[band] = v.roundToInt() })) },
                        Modifier.weight(1f), enabled = eq.enabled, valueRange = device.minGain.toFloat()..device.maxGain.toFloat(),
                    )
                    Text("${(gains[band] / 100f).roundToInt()} dB", Modifier.width(56.dp).padding(start = 8.dp))
                }
            }
            if (device.hasBass) {
                Section("Zesílení basů")
                Slider(eq.bass.toFloat(), { settings.setEq(eq.copy(bass = it.roundToInt())) }, Modifier.fillMaxWidth(), enabled = eq.enabled, valueRange = 0f..1000f)
            }
        }
    }
}
