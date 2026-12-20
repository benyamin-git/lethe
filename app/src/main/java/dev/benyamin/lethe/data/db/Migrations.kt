package dev.benyamin.lethe.data.db

import androidx.room3.migration.Migration
import androidx.sqlite.execSQL

private const val CREATE_TRACKS_FTS =
    "CREATE VIRTUAL TABLE IF NOT EXISTS `tracks_fts` USING FTS4(" +
        "`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, " +
        "`albumArtist` TEXT NOT NULL, `genre` TEXT, content=`tracks`)"

val MIGRATION_1_2 = Migration(1, 2) { connection ->
    connection.execSQL(CREATE_TRACKS_FTS)
    connection.execSQL("CREATE INDEX IF NOT EXISTS `index_playlists_name` ON `playlists` (`name`)")
    connection.execSQL("INSERT INTO `tracks_fts`(`tracks_fts`) VALUES('rebuild')")
}

val MIGRATION_2_3 = Migration(2, 3) { connection ->
    connection.execSQL(
        "CREATE INDEX IF NOT EXISTS `index_play_events_playedAtUtc_trackId` " +
            "ON `play_events` (`playedAtUtc`, `trackId`)",
    )
    connection.execSQL(
        "CREATE INDEX IF NOT EXISTS `index_play_events_trackId_playedAtUtc` " +
            "ON `play_events` (`trackId`, `playedAtUtc`)",
    )
}

/**
 * A pending replacement blob lives beside the active hash so a conflict
 * resolution or a remote tag rewrite never breaks playback before the new
 * file has been verified.
 */
val MIGRATION_3_4 = Migration(3, 4) { connection ->
    connection.execSQL("ALTER TABLE `tracks` ADD COLUMN `downloadHash` TEXT")
}

val MIGRATION_4_5 = Migration(4, 5) { connection ->
    connection.execSQL("ALTER TABLE `tracks` ADD COLUMN `favourite` INTEGER NOT NULL DEFAULT 0")
}

val MIGRATION_5_6 = Migration(5, 6) { connection ->
    connection.execSQL("ALTER TABLE `tracks` ADD COLUMN `youtubeId` TEXT")
    connection.execSQL(
        "CREATE INDEX IF NOT EXISTS `index_tracks_youtubeId` ON `tracks` (`youtubeId`)",
    )
    connection.execSQL(
        """
        CREATE TABLE IF NOT EXISTS `download_items` (
            `id` TEXT NOT NULL,
            `batchId` TEXT NOT NULL,
            `batchTotal` INTEGER NOT NULL,
            `youtubeId` TEXT NOT NULL,
            `sourceUrl` TEXT NOT NULL,
            `kind` TEXT NOT NULL,
            `title` TEXT NOT NULL,
            `artist` TEXT NOT NULL,
            `channel` TEXT NOT NULL,
            `playlistTitle` TEXT,
            `playlistIndex` INTEGER,
            `durationMs` INTEGER NOT NULL,
            `thumbnailUrl` TEXT,
            `format` TEXT NOT NULL,
            `embedTags` INTEGER NOT NULL,
            `status` TEXT NOT NULL,
            `progress` INTEGER NOT NULL,
            `etaSeconds` INTEGER,
            `errorKind` TEXT,
            `trackId` TEXT,
            `blobHash` TEXT,
            `artworkHash` TEXT,
            `createdAt` INTEGER NOT NULL,
            `startedAt` INTEGER,
            `completedAt` INTEGER,
            `updatedAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
        )
        """.trimIndent(),
    )
    connection.execSQL(
        "CREATE INDEX IF NOT EXISTS `index_download_items_status` " +
            "ON `download_items` (`status`)",
    )
    connection.execSQL(
        "CREATE INDEX IF NOT EXISTS `index_download_items_completedAt` " +
            "ON `download_items` (`completedAt`)",
    )
    connection.execSQL(
        "CREATE INDEX IF NOT EXISTS `index_download_items_youtubeId` " +
            "ON `download_items` (`youtubeId`)",
    )
    connection.execSQL(
        "CREATE INDEX IF NOT EXISTS `index_download_items_batchId` " +
            "ON `download_items` (`batchId`)",
    )
}
