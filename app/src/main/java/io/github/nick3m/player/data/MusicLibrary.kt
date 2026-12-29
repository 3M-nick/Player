package io.github.nick3m.player.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Media
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * @property all vše v telefonu; playlisty a historie z něj hledají i ve skrytých složkách
 * @property songs jen to, co se má nabízet
 */
class LibraryState(val all: List<Song> = emptyList(), hidden: Set<String> = emptySet(), val loaded: Boolean = false) {
    val songs: List<Song> = all.filterNot { isHidden(it.folder, hidden) }
    val byId: Map<Long, Song> = all.associateBy { it.id }
    val byKey: Map<String, Song> = all.associateBy { it.key }
}

/** Seznam hudby ze systémové databáze MediaStore. Soubory se pouze čtou. */
class MusicLibrary(
    private val context: Context,
    private val scope: CoroutineScope,
    private val hidden: StateFlow<Set<String>>,
    /** Dostane každé nové načtení dřív, než ho uvidí obrazovky. */
    private val onScan: suspend (List<Song>) -> Unit,
) {
    private val _state = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = _state
    private val mutex = Mutex()
    private var observing = false

    init {
        scope.launch {
            hidden.collect { folders -> _state.value.let { if (it.loaded) _state.value = LibraryState(it.all, folders, true) } }
        }
    }

    fun hasPermission() =
        context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED

    suspend fun ensureLoaded(): LibraryState {
        if (!_state.value.loaded) reload(onlyIfMissing = true)
        return _state.value
    }

    suspend fun reload(onlyIfMissing: Boolean = false) {
        if (!hasPermission()) return
        mutex.withLock {
            if (onlyIfMissing && _state.value.loaded) return
            observe()
            val songs = withContext(Dispatchers.IO) { query() }
            onScan(songs)
            _state.value = LibraryState(songs, hidden.value, loaded = true)
        }
    }

    /** Nově nahraná hudba se objeví sama. Změny chodí v dávkách, proto krátké čekání. */
    private fun observe() {
        if (observing) return
        observing = true
        val changes = Channel<Unit>(Channel.CONFLATED)
        context.contentResolver.registerContentObserver(
            Media.EXTERNAL_CONTENT_URI, true,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { changes.trySend(Unit) }
            },
        )
        scope.launch {
            for (change in changes) {
                delay(1_500)
                reload()
            }
        }
    }

    private fun query(): List<Song> {
        val columns = arrayOf(
            Media._ID, Media.TITLE, Media.ARTIST, Media.ALBUM, Media.ALBUM_ID, Media.GENRE, Media.RELATIVE_PATH,
            Media.DISPLAY_NAME, Media.VOLUME_NAME, Media.DURATION, Media.TRACK, Media.DATE_ADDED, Media.SIZE,
        )
        val result = ArrayList<Song>()
        context.contentResolver.query(Media.EXTERNAL_CONTENT_URI, columns, "${Media.IS_MUSIC} != 0", null, null)?.use { c ->
            fun text(i: Int, fallback: String) =
                c.getString(i)?.takeUnless { it.isBlank() || it == MediaStore.UNKNOWN_STRING } ?: fallback
            while (c.moveToNext()) {
                // Jiné aplikace ukládají mezi hudbu i zálohy; bez délky to není přehratelný zvuk.
                val duration = c.getLong(9)
                if (duration <= 0) continue
                val folder = c.getString(6).orEmpty()
                val name = c.getString(7).orEmpty()
                result += Song(
                    id = c.getLong(0),
                    key = "${c.getString(8)}:$folder$name",
                    title = text(1, name),
                    artist = text(2, "Unknown"),
                    album = text(3, "Neznámé album"),
                    albumId = c.getLong(4),
                    genre = text(5, "Bez žánru"),
                    folder = folder,
                    durationMs = duration,
                    track = c.getInt(10),
                    addedAt = c.getLong(11),
                    size = c.getLong(12),
                )
            }
        }
        return result
    }
}
