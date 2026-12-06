package dev.benyamin.lethe.data.tags

/** Applies a text change, trimming whitespace and emptying on [FieldChange.Clear]. */
internal fun FieldChange<String>.resolveRequiredText(current: String): String = when (this) {
    FieldChange.Unchanged -> current
    is FieldChange.Set -> value.trim()
    FieldChange.Clear -> ""
}

/** Applies a nullable text change; clearing or blanking removes the value. */
internal fun FieldChange<String>.resolveNullableText(current: String?): String? = when (this) {
    FieldChange.Unchanged -> current
    is FieldChange.Set -> value.trim().ifEmpty { null }
    FieldChange.Clear -> null
}

/** Applies a nullable number change; clearing removes the value. */
internal fun FieldChange<Int>.resolveNullableNumber(current: Int?): Int? = when (this) {
    FieldChange.Unchanged -> current
    is FieldChange.Set -> value
    FieldChange.Clear -> null
}

/** Builds a diff for a required text field such as the title. */
internal fun requiredTextChange(value: String, original: String): FieldChange<String> {
    val trimmed = value.trim()
    return if (trimmed == original.trim()) FieldChange.Unchanged else FieldChange.Set(trimmed)
}

/** Builds a diff for an optional text field such as the genre. */
internal fun optionalTextChange(value: String, original: String?): FieldChange<String> {
    val trimmed = value.trim()
    return when {
        trimmed == original.orEmpty().trim() -> FieldChange.Unchanged
        trimmed.isEmpty() -> FieldChange.Clear
        else -> FieldChange.Set(trimmed)
    }
}

/** Builds a diff for an optional number field such as the year. */
internal fun numberChange(value: Int?, original: Int?): FieldChange<Int> = when {
    value == original -> FieldChange.Unchanged
    value == null -> FieldChange.Clear
    else -> FieldChange.Set(value)
}
