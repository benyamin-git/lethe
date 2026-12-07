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
