package io.github.nick3m.player.ui

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import io.github.nick3m.player.data.Bookmark
import io.github.nick3m.player.data.Song
import io.github.nick3m.player.data.formatDuration
import io.github.nick3m.player.playback.Sleep
import io.github.nick3m.player.playback.SleepTimer
import io.github.nick3m.player.playback.parseSleepMinutes
import kotlinx.coroutines.delay

/** Pozice se čte opakovaně, jen když hudba hraje a obrazovka je vidět. */
@Composable
private fun position(ui: Ui): State<Long> =
    produceState(ui.app.player.positionMs(), ui.player.songId, ui.player.playing, ui.player.jumps) {
        do {
            value = ui.app.player.positionMs()
            delay(500)
        } while (ui.player.playing)
    }

@Composable
fun MiniPlayer(ui: Ui, onOpen: () -> Unit) {
    val song = ui.current ?: return
    val position by position(ui)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.clickable(onClickLabel = "Otevřít přehrávač", onClick = onOpen).navigationBarsPadding()) {
            LinearProgressIndicator({ fraction(position, song.durationMs) }, Modifier.fillMaxWidth().height(2.dp), drawStopIndicator = {})
            Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(song.id, Modifier.size(46.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Text(
                        song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(ui.app.player::toggle) { PlayPauseIcon(ui.player.playing) }
                IconButton(ui.app.player::next) { Icon(Icons.Default.SkipNext, "Další") }
            }
        }
    }
}

private fun fraction(position: Long, duration: Long) = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f

@Composable
private fun PlayPauseIcon(playing: Boolean, modifier: Modifier = Modifier) =
    Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pozastavit" else "Přehrát", modifier)

@Composable
fun NowPlayingScreen(ui: Ui, onClose: () -> Unit) {
    val song = ui.current ?: return
    var showQueue by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    val window = LocalWindowInfo.current.containerSize
    // Surface pohltí dotyky, aby neprošly na seznam pod přehrávačem.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.systemBarsPadding().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(Icons.Default.KeyboardArrowDown, "Zavřít přehrávač") }
                Text(
                    song.album, Modifier.weight(1f).padding(horizontal = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton({ ui.open(Dest.EQ) }) { Icon(Icons.Default.Equalizer, "Ekvalizér") }
            }
            if (window.width > window.height) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Artwork(song.id, Modifier.fillMaxHeight(.9f).aspectRatio(1f), 1000, 20.dp)
                    Spacer(Modifier.width(24.dp))
                    Controls(ui, song, { showSleep = true }, { showBookmarks = true }, { showQueue = true })
                }
            } else {
                Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp), Alignment.Center) {
                    Artwork(song.id, Modifier.aspectRatio(1f, matchHeightConstraintsFirst = false), 1000, 24.dp)
                }
                Controls(ui, song, { showSleep = true }, { showBookmarks = true }, { showQueue = true })
                Spacer(Modifier.height(20.dp))
            }
        }
    }
    if (showQueue) QueueSheet(ui) { showQueue = false }
    if (showBookmarks) BookmarkSheet(ui, song) { showBookmarks = false }
    if (showSleep) SleepDialog { showSleep = false }
}

@Composable
private fun Controls(ui: Ui, song: Song, onSleep: () -> Unit, onBookmarks: () -> Unit, onQueue: () -> Unit) {
    val player = ui.app.player
    val sleep by SleepTimer.state.collectAsStateWithLifecycle()
    val on = MaterialTheme.colorScheme.primary
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(song.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val favorite = song.key in ui.user.favorites
            IconButton({ ui.app.userData.toggleFavorite(song.key) }) {
                Icon(
                    if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    if (favorite) "Odebrat z oblíbených" else "Přidat do oblíbených",
                    tint = if (favorite) on else LocalContentColor.current,
                )
            }
        }
        SeekBar(ui, song)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IconButton(player::toggleShuffle) {
                Icon(Icons.Default.Shuffle, if (ui.player.shuffle) "Náhodné pořadí zapnuto" else "Náhodné pořadí vypnuto", tint = if (ui.player.shuffle) on else LocalContentColor.current)
            }
            IconButton(player::previous, Modifier.size(56.dp)) { Icon(Icons.Default.SkipPrevious, "Předchozí", Modifier.size(38.dp)) }
            FilledIconButton(player::toggle, Modifier.size(72.dp)) { PlayPauseIcon(ui.player.playing, Modifier.size(38.dp)) }
            IconButton(player::next, Modifier.size(56.dp)) { Icon(Icons.Default.SkipNext, "Další", Modifier.size(38.dp)) }
            IconButton(player::cycleRepeat) {
                val label = when (ui.player.repeat) {
                    Player.REPEAT_MODE_ALL -> "Opakovat vše"
                    Player.REPEAT_MODE_ONE -> "Opakovat skladbu"
                    else -> "Opakování vypnuto"
                }
                Icon(
                    if (ui.player.repeat == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, label,
                    tint = if (ui.player.repeat == Player.REPEAT_MODE_OFF) LocalContentColor.current else on,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
            IconButton(onSleep) {
                Icon(Icons.Default.Bedtime, if (sleep != null) "Časovač vypnutí běží" else "Časovač vypnutí", tint = if (sleep != null) on else LocalContentColor.current)
            }
            IconButton({ ui.addToPlaylist(listOf(song)) }) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Přidat do playlistu") }
            if (song.isLong) IconButton(onBookmarks) { Icon(Icons.Default.Bookmarks, "Záložky") }
            IconButton(onQueue) { Icon(Icons.AutoMirrored.Filled.QueueMusic, "Fronta") }
        }
    }
}

@Composable
private fun SeekBar(ui: Ui, song: Song) {
    val position by position(ui)
    var dragged by remember(song.id) { mutableStateOf<Float?>(null) }
    // Po puštění držíme cíl, než ho služba potvrdí, jinak by posuvník na okamžik skočil zpět.
    LaunchedEffect(position) { dragged = null }
    val duration = ui.app.player.durationMs() ?: song.durationMs
    val shown = dragged?.let { (it * duration).toLong() } ?: position
    Slider(
        value = dragged ?: fraction(position, duration),
        onValueChange = { dragged = it },
        onValueChangeFinished = { dragged?.let { ui.app.player.seekTo((it * duration).toLong()) } },
        modifier = Modifier.padding(top = 12.dp),
    )
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(formatDuration(shown), style = MaterialTheme.typography.labelMedium)
        if (song.isLong) SpeedButton(ui)
        Text(formatDuration(duration), style = MaterialTheme.typography.labelMedium)
    }
    if (song.isLong) SkipButtons(ui)
}

private class Skip(val seconds: Int, val label: String, val spoken: String)

private val skips = listOf(
    Skip(5, "5 s", "5 sekund"), Skip(10, "10 s", "10 sekund"), Skip(30, "30 s", "30 sekund"), Skip(60, "1 min", "1 minutu"),
)

/** Skoky a rychlost jsou pro mluvené slovo; u hudby se nezobrazují. */
@Composable
private fun SkipButtons(ui: Ui) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        listOf(-1 to "Zpět", 1 to "Vpřed").forEach { (direction, name) ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Text(name, Modifier.width(48.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                skips.forEach { skip ->
                    FilledTonalButton(
                        { ui.app.player.skipBy(direction * skip.seconds * 1_000L) },
                        Modifier.weight(1f).height(40.dp).semantics { contentDescription = "$name o ${skip.spoken}" },
                        contentPadding = PaddingValues(0.dp),
                    ) { Text(skip.label, maxLines = 1) }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun SpeedButton(ui: Ui) {
    val speed by ui.app.settings.speed.collectAsStateWithLifecycle()
    val skipSilence by ui.app.settings.skipSilence.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton({ open = true }) { Text("Rychlost ${speedLabel(speed)}") }
        DropdownMenu(open, { open = false }) {
            listOf(.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach {
                DropdownMenuItem(
                    { Text(speedLabel(it), fontWeight = if (it == speed) FontWeight.Bold else null) },
                    { open = false; ui.app.settings.setSpeed(it) },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                { Text("Přeskakovat ticho") }, { ui.app.settings.setSkipSilence(!skipSilence) },
                trailingIcon = { Checkbox(skipSilence, null) },
            )
        }
    }
}

private fun speedLabel(speed: Float) = "$speed×".replace(".0×", "×").replace('.', ',')

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(ui: Ui, onDismiss: () -> Unit) {
    val state = rememberLazyListState((ui.player.index - 1).coerceAtLeast(0))
    ModalBottomSheet(onDismiss) {
        Text("Fronta", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        LazyColumn(state = state) {
            itemsIndexed(ui.player.queue) { i, id ->
                val song = ui.library.byId[id]
                MediaRow(
                    song?.title ?: "Nedostupná skladba", song?.artist.orEmpty(), { ui.app.player.jumpTo(i) },
                    leading = { Artwork(id, Modifier.size(44.dp)) }, active = i == ui.player.index,
                    trailing = { IconButton({ ui.app.player.removeFromQueue(i) }) { Icon(Icons.Default.Close, "Odebrat z fronty") } },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookmarkSheet(ui: Ui, song: Song, onDismiss: () -> Unit) {
    val store = ui.app.userData
    val position by position(ui)
    val bookmarks = ui.user.bookmarks.filter { it.key == song.key }.sortedBy { it.positionMs }
    var renaming by remember { mutableStateOf<Bookmark?>(null) }
    ModalBottomSheet(onDismiss) {
        Text("Záložky", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        LazyColumn {
            item {
                MediaRow(
                    "Přidat záložku", "Na místo ${formatDuration(position)}",
                    { store.addBookmark(Bookmark(song.key, ui.app.player.positionMs(), "Záložka ${bookmarks.size + 1}")) },
                    leading = { IconTile(Icons.Default.Add) },
                )
            }
            items(bookmarks) { mark ->
                MediaRow(
                    mark.name, formatDuration(mark.positionMs), { ui.app.player.seekTo(mark.positionMs) },
                    leading = { IconTile(Icons.Default.Bookmark) },
                    trailing = {
                        OverflowMenu(listOf(
                            MenuAction("Přejmenovat") { renaming = mark },
                            MenuAction("Smazat záložku") { store.deleteBookmark(mark) },
                        ))
                    },
                )
            }
        }
    }
    renaming?.let { mark -> NameDialog("Přejmenovat záložku", mark.name, { renaming = null }) { store.renameBookmark(mark, it) } }
}

@Composable
private fun SleepDialog(onDismiss: () -> Unit) {
    var custom by rememberSaveable { mutableStateOf("") }
    val minutes = parseSleepMinutes(custom)
    val sleep by SleepTimer.state.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Zastavit hudbu") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when (val s = sleep) {
                    is Sleep.At -> Text("Zbývá asi ${(s.elapsed - SystemClock.elapsedRealtime()) / 60_000 + 1} min")
                    Sleep.EndOfTrack -> Text("Zastaví se na konci skladby")
                    null -> Unit
                }
                listOf(15, 30, 45).forEach { TextButton({ SleepTimer.minutes(it); onDismiss() }) { Text("Za $it minut") } }
                TextButton({ SleepTimer.endOfTrack(); onDismiss() }) { Text("Na konci skladby") }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        custom, { custom = it.filter(Char::isDigit).take(3) }, Modifier.weight(1f),
                        label = { Text("Vlastní (min)") }, singleLine = true,
                        isError = custom.isNotEmpty() && minutes == null,
                        supportingText = { Text("1 až 720 minut") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    TextButton({ minutes?.let(SleepTimer::minutes); onDismiss() }, enabled = minutes != null) { Text("Nastavit") }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Zavřít") } },
        dismissButton = { if (sleep != null) TextButton({ SleepTimer.cancel(); onDismiss() }) { Text("Vypnout časovač") } },
    )
}
