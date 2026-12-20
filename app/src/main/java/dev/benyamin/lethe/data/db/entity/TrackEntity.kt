package dev.benyamin.lethe.data.db.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["artist"]),
        Index(value = ["album"]),
        Index(value = ["albumArtist"]),
        Index(value = ["genre"]),
        Index(value = ["blobHash"]),
        Index(value = ["dirty"]),
        Index(value = ["deletedAt"]),
        Index(value = ["addedAt"]),
        Index(value = ["youtubeId"]),
    ],
)
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val year: Int?,
    val trackNo: Int?,
    val discNo: Int?,
    val genre: String?,
    val composer: String?,
    val comment: String?,
    val durationMs: Long,
    val format: String,
    val sampleRate: Int?,
    val channels: Int?,
    val bitRate: Int?,
    val relativePath: String,
    val filePath: String,
    val fileSize: Long,
    val blobHash: String?,
    val artworkHash: String?,
    val importedAt: Long,
    val addedAt: Long,
    val updatedAt: Long,
    val lastPlayedAt: Long?,
    val baseRevision: Long?,
    val dirty: Boolean,
    val deletedAt: Long?,
    /**
     * Server blob that should replace the local file once it is downloaded and
     * verified. The current [blobHash] and [filePath] stay valid until then, so
     * playback keeps working while a conflict or tag rewrite is resolved.
     */
    val downloadHash: String? = null,
    val favourite: Boolean = false,
    val youtubeId: String? = null,
)
