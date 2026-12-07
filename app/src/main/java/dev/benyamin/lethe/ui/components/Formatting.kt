package dev.benyamin.lethe.ui.components

import java.util.Locale

/** Compact total for album and playlist rows, e.g. `1h 42m` or `24 min`. */
fun formatTotalDuration(durationMs: Long): String {
    val totalMinutes = durationMs.coerceAtLeast(0L) / 60_000L
    return when {
        totalMinutes >= 60L -> String.format(
            Locale.ROOT,
            "%dh %02dm",
            totalMinutes / 60L,
            totalMinutes % 60L,
        )
        totalMinutes >= 1L -> "$totalMinutes min"
        else -> "${durationMs.coerceAtLeast(0L) / 1_000L}s"
    }
}

/** Grouped count for library summaries, e.g. `1,284`. */
fun formatCount(count: Int): String = String.format(Locale.ENGLISH, "%,d", count)

/** Compact stats total, e.g. `12,480 min` or `42s`. */
fun formatListeningMinutes(durationMs: Long): String {
    val safe = durationMs.coerceAtLeast(0L)
    val minutes = safe / 60_000L
    return if (minutes >= 1L) {
        String.format(Locale.ENGLISH, "%,d min", minutes)
    } else {
        "${safe / 1_000L}s"
    }
}

/** Joins non-blank metadata parts with the Quiet Current separator. */
fun metaLine(vararg parts: String?): String = parts
    .filterNotNull()
    .filter { it.isNotBlank() }
    .joinToString(" · ")
