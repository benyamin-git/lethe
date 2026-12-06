package dev.benyamin.lethe.data.tags

/**
 * A single tag field change. [Unchanged] leaves the stored value alone, [Set]
 * replaces it, and [Clear] explicitly removes it (or empties required text).
 */
sealed interface FieldChange<out T> {
    data object Unchanged : FieldChange<Nothing>
    data class Set<T>(val value: T) : FieldChange<T>
    data object Clear : FieldChange<Nothing>
}

/** Editable tag fields, shared by the single-track editor and bulk edit. */
enum class TagField {
    Title,
    Artist,
    Album,
    AlbumArtist,
    Year,
    TrackNo,
    DiscNo,
    Genre,
    Composer,
    Comment,
}

/**
 * A sparse edit for one track. Only [FieldChange.Set] entries are applied;
 * everything else keeps the stored value. Artwork carries encoded JPEG/PNG
 * bytes; setting null or [FieldChange.Clear] removes the current artwork.
 */
data class TagPatch(
    val title: FieldChange<String> = FieldChange.Unchanged,
    val artist: FieldChange<String> = FieldChange.Unchanged,
    val album: FieldChange<String> = FieldChange.Unchanged,
    val albumArtist: FieldChange<String> = FieldChange.Unchanged,
    val year: FieldChange<Int> = FieldChange.Unchanged,
    val trackNo: FieldChange<Int> = FieldChange.Unchanged,
    val discNo: FieldChange<Int> = FieldChange.Unchanged,
    val genre: FieldChange<String> = FieldChange.Unchanged,
    val composer: FieldChange<String> = FieldChange.Unchanged,
    val comment: FieldChange<String> = FieldChange.Unchanged,
    val artwork: FieldChange<ByteArray?> = FieldChange.Unchanged,
)
