package dev.benyamin.lethe.playback

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import dev.benyamin.lethe.data.library.Track
import java.io.File

object MediaItemMapper {

    const val EXTRA_ARTWORK_HASH = "dev.benyamin.lethe.playback.artworkHash"
    const val EXTRA_QUEUE_ITEM_ID = "dev.benyamin.lethe.playback.queueItemId"

    fun toMediaItem(
        track: Track,
        artworkDir: File? = null,
        queueItemId: String? = null,
    ): MediaItem {
        val artwork = track.artworkHash
            ?.let { hash -> artworkDir?.let { directory -> File(directory, hash) } }
            ?.takeIf { it.isFile }

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setDurationMs(track.durationMs)
            .setIsPlayable(true)
            .setExtras(
                Bundle().apply {
                    putString(EXTRA_ARTWORK_HASH, track.artworkHash)
                    putString(EXTRA_QUEUE_ITEM_ID, queueItemId)
                },
            )
            .apply {
                if (artwork != null) {
                    setArtworkUri(artwork.absolutePath.toUri())
                }
            }
            .build()

        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(track.filePath.toUri())
            .setMediaMetadata(metadata)
            .build()
    }
}
