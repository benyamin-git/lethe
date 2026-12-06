package dev.benyamin.lethe.data.library

data class ImportProgress(
    val copied: Int,
    val total: Int,
    val currentName: String,
)

data class ImportFailure(
    val documentUri: String,
    val reason: String,
)

data class ImportResult(
    val imported: Int,
    val skipped: Int,
    val failed: List<ImportFailure>,
)
