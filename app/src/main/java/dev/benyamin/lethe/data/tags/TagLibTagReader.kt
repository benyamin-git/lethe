package dev.benyamin.lethe.data.tags

import java.io.File
import javax.inject.Inject

class TagLibTagReader @Inject constructor() : TagReader {

    override fun read(file: File): TrackTags? {
        val tags = TagLibBridge.read(file.absolutePath) ?: return null
        return TrackTags(
            title = tags.title,
            artist = tags.artist,
            album = tags.album,
            albumArtist = tags.albumArtist,
            year = tags.year,
            track = tags.track,
            disc = tags.disc,
            genre = tags.genre,
            composer = tags.composer,
            comment = tags.comment,
            artwork = tags.artwork,
            durationMs = tags.durationMs,
            sampleRate = tags.sampleRate.takeIf { it > 0 },
            channels = tags.channels.takeIf { it > 0 },
            bitRate = tags.bitRate.takeIf { it > 0 },
        )
    }
}
