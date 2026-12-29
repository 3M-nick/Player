package io.github.nick3m.player.playback

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import io.github.nick3m.player.data.Song
import java.util.concurrent.ExecutionException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class PlayerUi(
    val songId: Long? = null,
    val index: Int = 0,
    val playing: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val queue: List<Long> = emptyList(),
    /** Roste s každým posunem, aby se čas překreslil i při pozastavení. */
    val jumps: Int = 0,
)

/** Spojení obrazovek se službou. Obrazovky nikdy nesahají na přehrávač přímo. */
class PlayerConnection(private val context: Context) {
    private val _ui = MutableStateFlow(PlayerUi())
    val ui: StateFlow<PlayerUi> = _ui
    val error = MutableStateFlow<String?>(null)
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    fun connect() {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val pending = MediaController.Builder(context, token).buildAsync()
        future = pending
        pending.addListener({
            if (future !== pending) return@addListener
            try {
                controller = pending.get().also { it.addListener(listener); publish(it, queueChanged = true) }
            } catch (e: ExecutionException) {
                Log.e("PlayerConnection", "Služba přehrávání není dostupná", e)
                error.value = "Přehrávání se nepodařilo spustit"
                future = null
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun disconnect() {
        future?.let(MediaController::releaseFuture)
        future = null
        controller = null
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) =
            publish(player, events.contains(Player.EVENT_TIMELINE_CHANGED), events.contains(Player.EVENT_POSITION_DISCONTINUITY))

        override fun onPlayerError(e: PlaybackException) {
            error.value = "Skladbu nejde přehrát"
        }
    }

    private fun publish(p: Player, queueChanged: Boolean, jumped: Boolean = false) {
        _ui.value = PlayerUi(
            songId = p.currentMediaItem?.mediaId?.toLongOrNull(),
            index = p.currentMediaItemIndex,
            playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playbackState != Player.STATE_IDLE,
            shuffle = p.shuffleModeEnabled,
            repeat = p.repeatMode,
            queue = if (queueChanged) List(p.mediaItemCount) { p.getMediaItemAt(it).mediaId.toLongOrNull() ?: -1 } else _ui.value.queue,
            jumps = _ui.value.jumps + if (jumped) 1 else 0,
        )
    }

    fun positionMs(): Long = controller?.currentPosition ?: 0
    fun durationMs(): Long? = controller?.duration?.takeIf { it != C.TIME_UNSET }

    fun play(songs: List<Song>, index: Int = 0) = start(songs, index, shuffle = false)
    fun shuffle(songs: List<Song>) = start(songs, songs.indices.random(), shuffle = true)

    private fun start(songs: List<Song>, index: Int, shuffle: Boolean) = with {
        shuffleModeEnabled = shuffle
        setMediaItems(songs.map(Song::toMediaItem), index, 0)
        prepare()
        play()
    }

    fun playNext(song: Song) = with { addMediaItem(if (mediaItemCount == 0) 0 else currentMediaItemIndex + 1, song.toMediaItem()) }
    fun enqueue(songs: List<Song>) = with { addMediaItems(songs.map(Song::toMediaItem)) }
    fun removeFromQueue(index: Int) = with { removeMediaItem(index) }

    fun toggle() = with {
        if (_ui.value.playing) pause() else {
            if (playbackState == Player.STATE_ENDED) seekToDefaultPosition()
            if (playbackState == Player.STATE_IDLE) prepare()
            play()
        }
    }

    fun next() = with { seekToNextMediaItem() }
    fun previous() = with { seekToPrevious() }
    fun skipBy(ms: Long) = with {
        val target = (currentPosition + ms).coerceAtLeast(0)
        seekTo(if (duration == C.TIME_UNSET) target else target.coerceAtMost(duration))
    }
    fun seekTo(ms: Long) = with { seekTo(ms) }
    fun jumpTo(index: Int) = with { seekToDefaultPosition(index); prepare(); play() }
    fun toggleShuffle() = with { shuffleModeEnabled = !shuffleModeEnabled }
    fun cycleRepeat() = with {
        repeatMode = when (repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    private inline fun with(block: MediaController.() -> Unit) { controller?.block() }
}
