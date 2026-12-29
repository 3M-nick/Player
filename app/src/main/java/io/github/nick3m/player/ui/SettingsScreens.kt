package io.github.nick3m.player.ui

import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nick3m.player.BuildConfig
import io.github.nick3m.player.data.Accent
import io.github.nick3m.player.data.BackupException
import io.github.nick3m.player.data.EqPreset
import io.github.nick3m.player.data.ThemeMode
import io.github.nick3m.player.data.foldersToHide
import io.github.nick3m.player.data.isHidden
import io.github.nick3m.player.data.restoreBackup
import io.github.nick3m.player.data.writeBackup
import io.github.nick3m.player.playback.eqInfo
import java.io.IOException
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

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
    val hidden by settings.hidden.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenBar("Nastavení", ui.back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            MediaRow("Ekvalizér", "Předvolby, pásma a zesílení basů", { ui.open(Dest.EQ) }, { IconTile(Icons.Default.Equalizer) })
            MediaRow(
                "Skryté složky", if (hidden.isEmpty()) "Třeba hlasové zprávy" else "Počet: ${hidden.size}",
                { ui.open(Dest.FOLDERS) }, { IconTile(Icons.Default.VisibilityOff) },
            )
            BackupRows(ui)
            Column(Modifier.padding(horizontal = 16.dp)) {
                Section("Vzhled")
                Choice(ThemeMode.entries, look.mode, { it.label }) { settings.setLook(look.copy(mode = it)) }
                Section("Barva")
                Choice(Accent.entries, look.accent, { it.label }) { settings.setLook(look.copy(accent = it)) }
                Section("Soukromí")
                Text("Aplikace nemá oprávnění k internetu, takže nemůže nic odeslat ani zobrazit reklamu. Playlisty, záložky a historie jsou jen v tomto telefonu a odinstalací se smažou, pokud si neuložíš zálohu. Záloha není šifrovaná a je z ní vidět, co posloucháš.")
                Section("O aplikaci")
                Text("Player ${BuildConfig.VERSION_NAME}")
            }
        }
    }
}

/** Soubor vybírá uživatel v systémovém okně, takže aplikace nepotřebuje přístup k úložišti. */
@Composable
private fun BackupRows(ui: Ui) {
    val app = ui.app
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var restoring by remember { mutableStateOf<Uri?>(null) }

    fun run(failure: String, block: suspend () -> String) = scope.launch {
        ui.message(
            try {
                block()
            } catch (e: BackupException) {
                e.message ?: failure
            } catch (e: IOException) {
                Log.e("Backup", failure, e)
                failure
            } catch (e: SecurityException) {
                Log.e("Backup", failure, e)
                failure
            },
        )
    }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) run("Zálohu se nepodařilo uložit") {
            (context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Soubor nejde otevřít")).use { app.writeBackup(it) }
            "Záloha je uložená"
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoring = it }

    MediaRow("Uložit zálohu", "Playlisty, záložky, historie a nastavení", { create.launch("Player-zaloha-${LocalDate.now()}.json") }, { IconTile(Icons.Default.Save) })
    MediaRow("Obnovit ze zálohy", "Nahradí současné playlisty a nastavení", { open.launch(arrayOf("*/*")) }, { IconTile(Icons.Default.Restore) })

    restoring?.let { uri ->
        AlertDialog(
            onDismissRequest = { restoring = null },
            title = { Text("Obnovit ze zálohy?") },
            text = { Text("Současné playlisty, záložky, historie a nastavení se nahradí obsahem zálohy. Soubory s hudbou se nezmění.") },
            confirmButton = {
                TextButton({
                    restoring = null
                    run("Zálohu se nepodařilo načíst") {
                        (context.contentResolver.openInputStream(uri) ?: throw IOException("Soubor nejde otevřít")).use { app.restoreBackup(it) }
                        "Obnoveno ze zálohy"
                    }
                }) { Text("Obnovit") }
            },
            dismissButton = { TextButton({ restoring = null }) { Text("Zrušit") } },
        )
    }
}

@Composable
fun HiddenFoldersScreen(ui: Ui) {
    val settings = ui.app.settings
    val hidden by settings.hidden.collectAsStateWithLifecycle()
    val folders = remember(ui.library, hidden) { (foldersToHide(ui.library.all) + hidden).distinct().sorted() }
    Column(Modifier.fillMaxSize()) {
        ScreenBar("Skryté složky", ui.back)
        Text(
            "Vypnutá složka i s podsložkami zmizí ze seznamů a hledání. V playlistech a historii skladby zůstanou.",
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn {
            items(folders) { folder ->
                val byParent = isHidden(folder, hidden - folder)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(folder.trimEnd('/').substringAfterLast('/'), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (byParent) "Skryto s nadřazenou složkou" else folder,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        folder !in hidden && !byParent, { show -> settings.setHidden(if (show) hidden - folder else hidden + folder) },
                        enabled = !byParent,
                    )
                }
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
