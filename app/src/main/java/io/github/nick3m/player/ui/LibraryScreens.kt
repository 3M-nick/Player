package io.github.nick3m.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nick3m.player.data.GroupType
import io.github.nick3m.player.data.Song
import io.github.nick3m.player.data.SongSort
import io.github.nick3m.player.data.countSongs
import io.github.nick3m.player.data.formatDuration
import io.github.nick3m.player.data.grouped
import io.github.nick3m.player.data.search
import io.github.nick3m.player.data.sortedFor
import kotlinx.coroutines.launch

enum class SmartList(val label: String, val icon: ImageVector) {
    FAVORITES("Oblíbené", Icons.Default.Favorite),
    RECENT("Naposledy přehrané", Icons.Default.History),
    MOST("Nejhranější", Icons.AutoMirrored.Filled.TrendingUp),
    ADDED("Nedávno přidané", Icons.Default.NewReleases);

    fun songs(ui: Ui): List<Song> = when (this) {
        FAVORITES -> ui.songs(ui.user.favorites)
        RECENT -> ui.songs(ui.user.recent)
        MOST -> ui.songs(ui.user.plays.entries.sortedByDescending { it.value }.map { it.key }).take(100)
        ADDED -> ui.library.songs.sortedFor(SongSort.ADDED).take(100)
    }
}

private val GroupType.icon
    get() = when (this) {
        GroupType.ALBUM -> Icons.Default.Album
        GroupType.ARTIST -> Icons.Default.Person
        GroupType.FOLDER -> Icons.Default.Folder
        GroupType.GENRE -> Icons.Default.Category
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenBar(title: String, onBack: (() -> Unit)?, actions: @Composable () -> Unit = {}) = TopAppBar(
    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    navigationIcon = { if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zpět") } },
    actions = { actions() },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(ui: Ui) {
    val tabs = listOf("Skladby", "Playlisty") + GroupType.entries.map { it.label }
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        ScreenBar("Moje hudba", null) {
            Row {
                IconButton({ ui.open(Dest.SEARCH) }) { Icon(Icons.Default.Search, "Hledat") }
                IconButton({ ui.open(Dest.SETTINGS) }) { Icon(Icons.Default.Settings, "Nastavení") }
            }
        }
        PrimaryScrollableTabRow(pager.currentPage, edgePadding = 8.dp, containerColor = Color.Transparent) {
            tabs.forEachIndexed { i, tab ->
                Tab(pager.currentPage == i, { scope.launch { pager.animateScrollToPage(i) } }, text = { Text(tab) }, unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            when {
                page == 1 -> PlaylistsTab(ui)
                !ui.library.loaded -> Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                }
                ui.library.songs.isEmpty() && ui.library.all.isNotEmpty() -> EmptyState(
                    "Všechny složky jsou skryté", "Vrátíš je v Nastavení, v položce Skryté složky.",
                )
                ui.library.songs.isEmpty() -> EmptyState(
                    "V telefonu není žádná hudba",
                    "Nahraj skladby (MP3, FLAC, AAC, OGG, WAV) třeba do složky Music. Objeví se tu samy.",
                )
                page == 0 -> SongsTab(ui)
                else -> GroupsTab(ui, GroupType.entries[page - 2])
            }
        }
    }
}

@Composable
private fun SongsTab(ui: Ui) {
    var sort by rememberSaveable { mutableStateOf(SongSort.TITLE) }
    val songs = remember(ui.library, sort) { ui.library.songs.sortedFor(sort) }
    SongList(ui, songs, sortMenu = {
        OverflowMenu(SongSort.entries.map { MenuAction(it.label) { sort = it } }, Icons.AutoMirrored.Filled.Sort, "Řadit: ${sort.label}")
    })
}

@Composable
private fun GroupsTab(ui: Ui, type: GroupType) {
    val groups = remember(ui.library) { ui.library.songs.grouped(type) }
    LazyColumn(Modifier.fillMaxSize()) {
        items(groups, { it.key }) { group ->
            MediaRow(
                group.title, group.subtitle, { ui.open("${Dest.GROUP}${type.name}:${group.key}") },
                leading = {
                    if (type == GroupType.ALBUM) Artwork(group.songs[0].id, Modifier.size(52.dp)) else IconTile(type.icon)
                },
                trailing = {
                    val hide = MenuAction("Skrýt složku") {
                        ui.app.settings.run { setHidden(hidden.value + group.key) }
                        ui.message("Skryto. Zpět ji vrátíš v Nastavení.")
                    }
                    CollectionMenu(ui, group.songs, listOfNotNull(hide.takeIf { type == GroupType.FOLDER && group.key.isNotEmpty() }))
                },
            )
        }
    }
}

@Composable
private fun CollectionMenu(ui: Ui, songs: List<Song>, extra: List<MenuAction> = emptyList()) {
    val actions = if (songs.isEmpty()) extra else listOf(
        MenuAction("Přehrát") { ui.app.player.play(songs) },
        MenuAction("Zamíchat") { ui.app.player.shuffle(songs) },
        MenuAction("Přidat do fronty") { ui.app.player.enqueue(songs); ui.message("Přidáno do fronty: ${countSongs(songs.size)}") },
        MenuAction("Přidat do playlistu") { ui.addToPlaylist(songs) },
    ) + extra
    if (actions.isNotEmpty()) OverflowMenu(actions)
}

@Composable
private fun PlaylistsTab(ui: Ui) {
    var naming by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize()) {
        items(SmartList.entries) { list ->
            MediaRow(list.label, countSongs(list.songs(ui).size), { ui.open(Dest.SMART + list.name) }, { IconTile(list.icon) })
        }
        items(ui.user.playlists, { it.id }) { list ->
            val songs = ui.songs(list.keys)
            MediaRow(
                list.name, countSongs(songs.size), { ui.open("${Dest.PLAYLIST}${list.id}") },
                { IconTile(Icons.AutoMirrored.Filled.QueueMusic) }, trailing = { CollectionMenu(ui, songs) },
            )
        }
        item { MediaRow("Nový playlist", "Vytvořit prázdný", { naming = true }, { IconTile(Icons.Default.Add) }) }
    }
    if (naming) NameDialog("Nový playlist", onDismiss = { naming = false }) { ui.app.userData.createPlaylist(it) }
}

@Composable
fun SongList(
    ui: Ui, songs: List<Song>,
    sortMenu: (@Composable () -> Unit)? = null, extra: (Int) -> List<MenuAction> = { emptyList() },
) {
    val context = LocalContext.current
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button({ ui.app.player.play(songs) }) {
                    Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Přehrát")
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton({ ui.app.player.shuffle(songs) }) {
                    Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Zamíchat")
                }
                Spacer(Modifier.weight(1f))
                sortMenu?.invoke()
            }
        }
        itemsIndexed(songs, { _, s -> s.id }) { index, song ->
            val resume = ui.positions[song.key]
            val length = formatDuration(song.durationMs)
            MediaRow(
                song.title, if (resume != null) "${formatDuration(resume)} z $length · ${song.artist}" else "${song.artist} · $length", { ui.app.player.play(songs, index) },
                leading = { Artwork(song.id, Modifier.size(52.dp)) },
                active = ui.player.songId == song.id,
                trailing = {
                    val restart = MenuAction("Přehrát od začátku") { ui.app.positions.clear(song); ui.app.player.play(songs, index) }
                    OverflowMenu(
                        listOfNotNull(
                            restart.takeIf { resume != null },
                            MenuAction("Přehrát jako další") { ui.app.player.playNext(song); ui.message("Zahraje jako další") },
                            MenuAction("Přidat do fronty") { ui.app.player.enqueue(listOf(song)); ui.message("Přidáno do fronty") },
                            MenuAction("Přidat do playlistu") { ui.addToPlaylist(listOf(song)) },
                            MenuAction(if (song.key in ui.user.favorites) "Odebrat z oblíbených" else "Přidat do oblíbených") {
                                ui.app.userData.toggleFavorite(song.key)
                            },
                        ) + extra(index) + MenuAction("Sdílet") { shareSong(context, song) },
                    )
                },
            )
        }
    }
}

@Composable
fun GroupScreen(ui: Ui, encoded: String) {
    val type = GroupType.valueOf(encoded.substringBefore(':'))
    val key = encoded.substringAfter(':')
    val group = remember(ui.library, encoded) { ui.library.songs.grouped(type).firstOrNull { it.key == key } }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(group?.title ?: type.label, ui.back) { group?.let { CollectionMenu(ui, it.songs) } }
        if (group != null) SongList(ui, group.songs) else EmptyState("Nic tu není", "Skladby byly z telefonu odstraněny.")
    }
}

@Composable
fun SmartScreen(ui: Ui, list: SmartList) {
    val songs = list.songs(ui)
    Column(Modifier.fillMaxSize()) {
        ScreenBar(list.label, ui.back) { CollectionMenu(ui, songs) }
        if (songs.isNotEmpty()) SongList(ui, songs)
        else EmptyState("Zatím prázdné", if (list == SmartList.FAVORITES) "Skladbu přidáš srdíčkem v přehrávači." else "Seznam se naplní poslechem.")
    }
}

@Composable
fun PlaylistScreen(ui: Ui, id: Long) {
    val list = ui.user.playlists.firstOrNull { it.id == id }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    if (list == null) return
    val songs = ui.songs(list.keys)
    val store = ui.app.userData
    Column(Modifier.fillMaxSize()) {
        ScreenBar(list.name, ui.back) {
            CollectionMenu(ui, songs, listOf(MenuAction("Přejmenovat") { renaming = true }, MenuAction("Smazat playlist") { deleting = true }))
        }
        if (songs.isEmpty()) EmptyState("Playlist je prázdný", "V nabídce u skladby zvol Přidat do playlistu.")
        else SongList(ui, songs) { i ->
            buildList {
                if (i > 0) add(MenuAction("Posunout nahoru") { store.swapInPlaylist(id, songs[i].key, songs[i - 1].key) })
                if (i < songs.lastIndex) add(MenuAction("Posunout dolů") { store.swapInPlaylist(id, songs[i].key, songs[i + 1].key) })
                add(MenuAction("Odebrat z playlistu") { store.removeFromPlaylist(id, songs[i].key) })
            }
        }
    }
    if (renaming) NameDialog("Přejmenovat playlist", list.name, { renaming = false }) { store.renamePlaylist(id, it) }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Smazat playlist ${list.name}?") },
        text = { Text("Soubory s hudbou v telefonu zůstanou.") },
        confirmButton = { TextButton({ deleting = false; ui.back(); store.deletePlaylist(id) }) { Text("Smazat") } },
        dismissButton = { TextButton({ deleting = false }) { Text("Zrušit") } },
    )
}

@Composable
fun SearchScreen(ui: Ui) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(ui.library, query) { ui.library.songs.search(query) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        TextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(12.dp).focusRequester(focus),
            placeholder = { Text("Skladba, interpret nebo album") }, singleLine = true, shape = MaterialTheme.shapes.extraLarge,
            leadingIcon = { IconButton(ui.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zpět") } },
            trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Close, "Vymazat") } },
            colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
        )
        when {
            results.isNotEmpty() -> SongList(ui, results)
            query.isNotBlank() -> EmptyState("Nic nenalezeno", "Zkus kratší text. Háčky a čárky psát nemusíš.")
        }
    }
}
