package io.github.nick3m.player.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nick3m.player.PlayerApp
import io.github.nick3m.player.data.LibraryState
import io.github.nick3m.player.data.Song
import io.github.nick3m.player.data.UserData
import io.github.nick3m.player.data.countSongs
import io.github.nick3m.player.playback.PlayerUi
import kotlinx.coroutines.launch

/** Vše, co obrazovky potřebují číst a volat. */
class Ui(
    val app: PlayerApp,
    val library: LibraryState,
    val user: UserData,
    val player: PlayerUi,
    val positions: Map<String, Long>,
    val open: (String) -> Unit,
    val back: () -> Unit,
    val addToPlaylist: (List<Song>) -> Unit,
    val message: (String) -> Unit,
) {
    val current: Song? get() = player.songId?.let(library.byId::get)
    fun songs(keys: Collection<String>): List<Song> = keys.mapNotNull(library.byKey::get)
}

/** Cíle navigace jsou texty, aby přežily otočení obrazovky i ukončení procesu. */
object Dest {
    const val HOME = "home"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val EQ = "eq"
    const val FOLDERS = "folders"
    const val GROUP = "group:"
    const val PLAYLIST = "playlist:"
    const val SMART = "smart:"
}

@Composable
fun Root(app: PlayerApp) {
    val look by app.settings.look.collectAsStateWithLifecycle()
    PlayerTheme(look) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            var checks by remember { mutableIntStateOf(0) }
            val granted = remember(checks) { app.library.hasPermission() }
            if (granted) Main(app) else PermissionScreen(app) { checks++ }
        }
    }
}

@Composable
private fun PermissionScreen(app: PlayerApp, onChecked: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var refused by rememberSaveable { mutableStateOf(false) }
    fun done() { scope.launch { app.library.ensureLoaded() }; onChecked() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refused = !it
        done()
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { done() }
    EmptyState(
        "Povol přístup k hudbě",
        "Přehrávač potřebuje číst zvukové soubory v telefonu. K internetu, fotkám ani kontaktům přístup nemá.",
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Button({ ask.launch(Manifest.permission.READ_MEDIA_AUDIO) }) { Text("Povolit přístup") }
            if (refused) TextButton({
                settings.launch(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            }) { Text("Otevřít nastavení aplikace") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Main(app: PlayerApp) {
    val library by app.library.state.collectAsStateWithLifecycle()
    val user by app.userData.state.collectAsStateWithLifecycle()
    val player by app.player.ui.collectAsStateWithLifecycle()
    val positions by app.positions.state.collectAsStateWithLifecycle()
    val error by app.player.error.collectAsStateWithLifecycle()
    var stack by rememberSaveable { mutableStateOf(listOf(Dest.HOME)) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf<List<Song>?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val screens = rememberSaveableStateHolder()

    val ui = Ui(
        app, library, user, player, positions,
        open = { showPlayer = false; if (stack.last() != it) stack = stack + it },
        back = { if (stack.size > 1) stack = stack.dropLast(1) },
        addToPlaylist = { adding = it },
        message = { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(it) } },
    )
    LaunchedEffect(error) {
        error?.let { ui.message(it); app.player.error.value = null }
    }
    BackHandler(stack.size > 1 && !showPlayer) { ui.back() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                val dest = stack.last()
                screens.SaveableStateProvider(dest) {
                    when {
                        dest == Dest.SEARCH -> SearchScreen(ui)
                        dest == Dest.SETTINGS -> SettingsScreen(ui)
                        dest == Dest.FOLDERS -> HiddenFoldersScreen(ui)
                        dest == Dest.EQ -> EqualizerScreen(ui)
                        dest.startsWith(Dest.GROUP) -> GroupScreen(ui, dest.removePrefix(Dest.GROUP))
                        dest.startsWith(Dest.PLAYLIST) -> PlaylistScreen(ui, dest.removePrefix(Dest.PLAYLIST).toLong())
                        dest.startsWith(Dest.SMART) -> SmartScreen(ui, SmartList.valueOf(dest.removePrefix(Dest.SMART)))
                        else -> HomeScreen(ui)
                    }
                }
            }
            if (ui.current != null) MiniPlayer(ui) { showPlayer = true }
        }
        AnimatedVisibility(showPlayer && ui.current != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            BackHandler { showPlayer = false }
            NowPlayingScreen(ui) { showPlayer = false }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp))
    }

    adding?.let { songs ->
        var naming by remember { mutableStateOf(false) }
        fun finish(name: String) { adding = null; ui.message("Přidáno do playlistu $name") }
        if (naming) {
            NameDialog("Nový playlist", onDismiss = { adding = null }) { name ->
                app.userData.createPlaylist(name, songs.map { it.key })
                finish(name)
            }
        } else {
            ModalBottomSheet({ adding = null }) {
                LazyColumn {
                    item { MediaRow("Nový playlist", countSongs(songs.size), { naming = true }, { IconTile(Icons.Default.Add) }) }
                    items(user.playlists.size) { i ->
                        val list = user.playlists[i]
                        MediaRow(list.name, countSongs(ui.songs(list.keys).size), {
                            app.userData.addToPlaylist(list.id, songs.map { it.key })
                            finish(list.name)
                        }, { IconTile(Icons.AutoMirrored.Filled.QueueMusic) })
                    }
                }
            }
        }
    }
}
