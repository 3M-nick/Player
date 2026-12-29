package io.github.nick3m.player.playback

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.github.nick3m.player.data.Song

fun songUri(id: Long): Uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(songUri(id))
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title).setArtist(artist).setAlbumTitle(album)
            .setArtworkUri(ContentUris.withAppendedId("content://media/external/audio/albumart".toUri(), albumId))
            .setIsPlayable(true).setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build(),
    )
    .build()

/**
 * Služba je exportovaná, takže požadavek může poslat i cizí aplikace. Adresu souboru si proto
 * vždy sestavíme sami z číselného ID a cokoli jiného zahodíme.
 */
fun resolveRequested(items: List<MediaItem>): List<MediaItem> = items.mapNotNull { item ->
    val id = item.mediaId.toLongOrNull()?.takeIf { it >= 0 } ?: return@mapNotNull null
    MediaItem.Builder().setMediaId(item.mediaId).setUri(songUri(id)).setMediaMetadata(item.mediaMetadata).build()
}
