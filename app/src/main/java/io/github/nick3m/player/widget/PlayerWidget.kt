package io.github.nick3m.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.util.Size
import android.view.KeyEvent
import android.widget.RemoteViews
import androidx.annotation.OptIn
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import io.github.nick3m.player.MainActivity
import io.github.nick3m.player.R
import java.io.IOException

class PlayerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        manager.updateAppWidget(ids, views(context, last, lastPlaying))

    companion object {
        private var last: MediaMetadata? = null
        private var lastPlaying = false

        fun update(context: Context, metadata: MediaMetadata?, playing: Boolean) {
            last = metadata
            lastPlaying = playing
            val manager = AppWidgetManager.getInstance(context) ?: return
            val component = ComponentName(context, PlayerWidget::class.java)
            if (manager.getAppWidgetIds(component).isEmpty()) return
            manager.updateAppWidget(component, views(context, metadata, playing))
        }

        private fun views(context: Context, metadata: MediaMetadata?, playing: Boolean) =
            RemoteViews(context.packageName, R.layout.player_widget).apply {
                setTextViewText(R.id.w_title, metadata?.title ?: context.getString(R.string.nothing_playing))
                setTextViewText(R.id.w_artist, metadata?.artist ?: "")
                setImageViewResource(R.id.w_play, if (playing) R.drawable.w_pause else R.drawable.w_play)
                val art = metadata?.artworkUri?.lastPathSegment?.toLongOrNull()?.let { albumId ->
                    val album = ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, albumId)
                    try { context.contentResolver.loadThumbnail(album, Size(160, 160), null) } catch (_: IOException) { null }
                }
                if (art != null) setImageViewBitmap(R.id.w_art, art) else setImageViewResource(R.id.w_art, R.drawable.w_note)
                setOnClickPendingIntent(R.id.w_prev, button(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS))
                setOnClickPendingIntent(R.id.w_play, button(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                setOnClickPendingIntent(R.id.w_next, button(context, KeyEvent.KEYCODE_MEDIA_NEXT))
                setOnClickPendingIntent(
                    R.id.w_root,
                    PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
                )
            }

        /** Widget posílá stejný signál jako tlačítko na sluchátkách. */
        @OptIn(UnstableApi::class)
        private fun button(context: Context, key: Int) = PendingIntent.getBroadcast(
            context, key,
            Intent(Intent.ACTION_MEDIA_BUTTON).setClass(context, MediaButtonReceiver::class.java)
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, key)),
            PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
