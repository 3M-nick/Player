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

class LibraryState(val songs: List<Song> = emptyList(), val loaded: Boolean = false) {
    val byId: Map<Long, Song> = songs.associateBy { it.id }
    val byKey: Map<String, Song> = songs.associateBy { it.key }
}

/** Seznam hudby ze systémové databáze MediaStore. Soubory se pouze čtou. */
class MusicLibrary(private val context: Context, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = _state
    private val mutex = Mutex()
    private var observing = false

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
            _state.value = LibraryState(withContext(Dispatchers.IO) { query() }, loaded = true)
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
            Media.DISPLAY_NAME, Media.VOLUME_NAME, Media.DURATION, Media.TRACK, Media.DATE_ADDED,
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
                    artist = text(2, "Neznámý interpret"),
                    album = text(3, "Neznámé album"),
                    albumId = c.getLong(4),
                    genre = text(5, "Bez žánru"),
                    folder = folder,
                    durationMs = duration,
                    track = c.getInt(10),
                    addedAt = c.getLong(11),
                )
            }
        }
        return result
    }
}
