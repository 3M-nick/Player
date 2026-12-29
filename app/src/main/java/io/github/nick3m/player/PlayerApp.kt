package io.github.nick3m.player

import android.app.Application
import android.content.Context
import io.github.nick3m.player.data.MusicLibrary
import io.github.nick3m.player.data.PositionStore
import io.github.nick3m.player.data.Settings
import io.github.nick3m.player.data.UserDataStore
import io.github.nick3m.player.playback.PlayerConnection
import java.io.File
import kotlinx.coroutines.MainScope

/** Drží objekty společné pro obrazovky i službu na pozadí. */
class PlayerApp : Application() {
    private val scope = MainScope()
    val library by lazy { MusicLibrary(this, scope) }
    val userData by lazy { UserDataStore(File(filesDir, "userdata.json"), scope) }
    val settings by lazy { Settings(getSharedPreferences("settings", MODE_PRIVATE)) }
    val positions by lazy { PositionStore(getSharedPreferences("positions", MODE_PRIVATE)) }
    val player by lazy { PlayerConnection(this) }
}

val Context.app: PlayerApp get() = applicationContext as PlayerApp
