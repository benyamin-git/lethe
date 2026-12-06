package dev.benyamin.lethe.data.library

data class ExportResult(
    val exported: Int,
    val failed: List<ImportFailure>,
)
