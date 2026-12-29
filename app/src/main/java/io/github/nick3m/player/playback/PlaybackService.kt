package io.github.nick3m.player.playback

import android.app.PendingIntent
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import io.github.nick3m.player.MainActivity
import io.github.nick3m.player.app
import io.github.nick3m.player.widget.PlayerWidget
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val SKIP_MS = 30_000L

/** Přehrává na popředí systému (foreground service), takže hudba hraje i se zavřenou aplikací. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val scope = MainScope()
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private var effects: AudioEffects? = null
    private var ticker: Job? = null
    private var listenedMs = 0L
    private var measuredAt: Long? = null
    private var counted = false
    private var errorsInRow = 0

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true, // při hovoru se hudba ztlumí nebo zastaví
            )
            .setHandleAudioBecomingNoisy(true) // po odpojení sluchátek nezačne hrát nahlas
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(SKIP_MS)
            .setSeekForwardIncrementMs(SKIP_MS)
            .build()
        val audioSession = getSystemService(AudioManager::class.java).generateAudioSessionId()
        player.audioSessionId = audioSession
        player.addListener(listener)
        session = MediaSession.Builder(this, player)
            .setCallback(callback)
            .setSessionActivity(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
        effects = AudioEffects(audioSession).also { eqInfo.value = it.info }
        scope.launch { app.settings.eq.collect { effects?.apply(it) } }
        scope.launch { app.settings.speed.collect { applyLongMode() } }
        scope.launch { app.settings.skipSilence.collect { applyLongMode() } }
        scope.launch { SleepTimer.state.collectLatest(::runSleepTimer) }
        scope.launch {
            val saved = savedQueue() ?: return@launch
            if (player.mediaItemCount == 0) restore(saved)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        savePosition()
        PlayerWidget.update(this, player.currentMediaItem?.mediaMetadata, playing = false)
        SleepTimer.cancel()
        eqInfo.value = null
        effects?.release()
        session.release()
        player.release()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun runSleepTimer(sleep: Sleep?) {
        player.pauseAtEndOfMediaItems = sleep == Sleep.EndOfTrack
        if (sleep is Sleep.At) {
            delay(sleep.elapsed - SystemClock.elapsedRealtime())
            player.pause()
            SleepTimer.cancel()
        }
    }

    private suspend fun savedQueue(): MediaItemsWithStartPosition? {
        val saved = app.settings.loadQueue()
        val byKey = app.library.ensureLoaded().byKey
        val songs = saved.keys.map { byKey[it] }
        val current = songs.getOrNull(saved.index)
        val available = songs.filterNotNull().ifEmpty { return null }
        // Smazané soubory posunou pořadí, proto index dopočítáme z toho, co před ním zbylo.
        val index = songs.take(saved.index).count { it != null }.coerceAtMost(available.lastIndex)
        return MediaItemsWithStartPosition(available.map { it.toMediaItem() }, index, if (current != null) saved.positionMs else 0)
    }

    /** Vrátí poslední frontu pozastavenou. */
    private fun restore(saved: MediaItemsWithStartPosition) {
        app.settings.loadQueue().let {
            player.shuffleModeEnabled = it.shuffle
            player.repeatMode = it.repeat
        }
        player.setMediaItems(saved.mediaItems, saved.startIndex, saved.startPositionMs)
        player.prepare() // bez otevřeného souboru by nešlo posouvat místo před spuštěním
    }

    private fun savePosition() {
        if (player.mediaItemCount == 0) return
        song(player.currentMediaItem)?.let { app.positions.save(it, player.currentPosition) }
        app.settings.savePosition(
            player.currentMediaItemIndex, player.currentPosition, player.shuffleModeEnabled, player.repeatMode,
        )
    }

    private fun song(item: MediaItem?) = item?.mediaId?.toLongOrNull()?.let(app.library.state.value.byId::get)

    /** Rychlost a tlačítka ±30 s mají smysl u mluveného slova, hudbu nechávají být. */
    private fun applyLongMode() {
        val long = song(player.currentMediaItem)?.isLong == true
        player.skipSilenceEnabled = long && app.settings.skipSilence.value
        player.setPlaybackSpeed(if (long) app.settings.speed.value else 1f)
        session.setMediaButtonPreferences(if (long) skipButtons else emptyList())
    }

    private val skipButtons = listOf(
        CommandButton.Builder(CommandButton.ICON_SKIP_BACK_30).setPlayerCommand(Player.COMMAND_SEEK_BACK)
            .setDisplayName("Zpět o 30 sekund").setSlots(CommandButton.SLOT_OVERFLOW).build(),
        CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_30).setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
            .setDisplayName("Vpřed o 30 sekund").setSlots(CommandButton.SLOT_OVERFLOW).build(),
    )

    private fun updateWidget() = PlayerWidget.update(this, player.currentMediaItem?.mediaMetadata, player.isPlaying)

    /** Do statistik se skladba započítá po 20 s poslechu, u kratších v polovině. */
    private fun countListening() {
        // Měří se skutečný čas, aby se neztratily úseky mezi krátkými výpadky zvuku.
        val now = SystemClock.elapsedRealtime()
        listenedMs += now - (measuredAt ?: now)
        measuredAt = if (player.isPlaying) now else null
        val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: return
        if (counted || listenedMs < minOf(20_000L, duration / 2)) return
        counted = true
        song(player.currentMediaItem)?.let { app.userData.recordPlay(it.key) }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            ticker?.cancel()
            countListening()
            if (isPlaying) {
                errorsInRow = 0
                ticker = scope.launch {
                    var seconds = 0
                    while (isActive) {
                        delay(1_000)
                        countListening()
                        if (++seconds % 10 == 0) savePosition()
                    }
                }
            } else {
                savePosition()
            }
            updateWidget()
        }

        /** Při odchodu na jinou nahrávku uloží přesné místo té předchozí. */
        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            if (old.windowUid != new.windowUid || reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                song(old.mediaItem)?.let { app.positions.save(it, old.positionMs) }
            } else if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                savePosition()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            listenedMs = 0
            measuredAt = if (player.isPlaying) SystemClock.elapsedRealtime() else null
            counted = false
            applyLongMode()
            val resume = song(mediaItem)?.let { app.positions.state.value[it.key] }
            if (resume != null && player.currentPosition < 1_000) player.seekTo(resume)
            savePosition()
            updateWidget()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) SleepTimer.cancel()
        }

        override fun onShuffleModeEnabledChanged(enabled: Boolean) = savePosition()
        override fun onRepeatModeChanged(repeatMode: Int) = savePosition()

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            val byId = app.library.state.value.byId
            app.settings.saveQueue(
                List(player.mediaItemCount) { byId[player.getMediaItemAt(it).mediaId.toLongOrNull()]?.key.orEmpty() },
            )
            savePosition()
        }

        override fun onPlayerError(error: PlaybackException) {
            // Smazaný nebo poškozený soubor přeskočíme. Limit brání nekonečnému kolečku při opakování.
            Log.w("PlaybackService", "Skladbu nelze přehrát", error)
            if (++errorsInRow <= 5 && player.hasNextMediaItem() && player.repeatMode != Player.REPEAT_MODE_ONE) {
                player.seekToNextMediaItem()
                player.prepare()
            }
        }
    }

    private val callback = object : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(resolveRequested(mediaItems))

        /** Tlačítko na sluchátkách nebo widgetu, když aplikace neběží. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean,
        ): ListenableFuture<MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaItemsWithStartPosition>()
            scope.launch {
                val saved = savedQueue()
                if (saved != null) result.set(saved) else result.setException(UnsupportedOperationException("Žádná uložená fronta"))
            }
            return result
        }
    }
}
