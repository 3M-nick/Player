package io.github.nick3m.player

import android.app.Application
import android.content.Context
import io.github.nick3m.player.data.MusicLibrary
import io.github.nick3m.player.data.PositionStore
import io.github.nick3m.player.data.PrintStore
import io.github.nick3m.player.data.Settings
import io.github.nick3m.player.data.Song
import io.github.nick3m.player.data.UserDataStore
import io.github.nick3m.player.data.findMoved
import io.github.nick3m.player.playback.PlayerConnection
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.withContext

/** Drží objekty společné pro obrazovky i službu na pozadí. */
class PlayerApp : Application() {
    private val scope = MainScope()
    val library by lazy { MusicLibrary(this, scope, settings.hidden, ::onScan) }
    val prints by lazy { PrintStore(File(filesDir, "prints.json")) }
    val userData by lazy { UserDataStore(File(filesDir, "userdata.json"), scope) }
    val settings by lazy { Settings(getSharedPreferences("settings", MODE_PRIVATE)) }
    val positions by lazy { PositionStore(getSharedPreferences("positions", MODE_PRIVATE)) }

    fun usedKeys(): Set<String> = userData.state.value.usedKeys() + positions.state.value.keys + settings.loadQueue().keys

    /** Přesunuté soubory najde podle otisku a opraví na ně odkazy. */
    private suspend fun onScan(songs: List<Song>) {
        val used = usedKeys()
        val moved = withContext(Dispatchers.Default) { findMoved(used, prints.get(), songs) }
        if (moved.isNotEmpty()) {
            userData.moved(moved)
            positions.moved(moved)
            settings.movedInQueue(moved)
        }
        withContext(Dispatchers.IO) { prints.update(songs, used - moved.keys) }
    }

    val player by lazy { PlayerConnection(this) }
}

val Context.app: PlayerApp get() = applicationContext as PlayerApp
