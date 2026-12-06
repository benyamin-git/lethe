package dev.benyamin.lethe.data.tags

/** Fields exposed by the bulk editor, matching the approved sheet mockup. */
enum class BulkField {
    Title,
    Artist,
    Album,
    AlbumArtist,
    Genre,
    Year,
}

/**
 * Builds a sparse patch from the fields the user switched on. A blank value
 * clears the field; omitted fields stay untouched on every selected track.
 */
fun buildBulkPatch(values: Map<BulkField, String>): Result<TagPatch> {
    if (values.isEmpty()) {
        return Result.failure(IllegalArgumentException("No fields selected"))
    }

    var patch = TagPatch()
    for ((field, raw) in values) {
        val text = raw.trim()
        patch = when (field) {
            BulkField.Title -> patch.copy(title = textChange(text))
            BulkField.Artist -> patch.copy(artist = textChange(text))
            BulkField.Album -> patch.copy(album = textChange(text))
            BulkField.AlbumArtist -> patch.copy(albumArtist = textChange(text))
            BulkField.Genre -> patch.copy(genre = textChange(text))
            BulkField.Year -> {
                if (text.isEmpty()) {
                    patch.copy(year = FieldChange.Clear)
                } else {
                    val year = text.toIntOrNull()
                    if (year == null || year !in 1..9999) {
                        return Result.failure(IllegalArgumentException("Invalid year"))
                    }
                    patch.copy(year = FieldChange.Set(year))
                }
            }
        }
    }
    return Result.success(patch)
}

private fun textChange(text: String): FieldChange<String> =
    if (text.isEmpty()) FieldChange.Clear else FieldChange.Set(text)
