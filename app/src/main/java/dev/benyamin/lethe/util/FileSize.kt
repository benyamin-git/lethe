package dev.benyamin.lethe.util

import java.util.Locale

object FileSize {

    private val UNITS = arrayOf("B", "KB", "MB", "GB", "TB")

    fun format(bytes: Long): String = format(bytes, Locale.getDefault())

    fun format(bytes: Long, locale: Locale): String {
        if (bytes < 1024) {
            return "$bytes ${UNITS.first()}"
        }

        var value = bytes.toDouble()
        var unitIndex = 0
        while (value >= 1024 && unitIndex < UNITS.lastIndex) {
            value /= 1024
            unitIndex++
        }

        val pattern = if (value >= 100) "%.0f %s" else "%.1f %s"
        return String.format(locale, pattern, value, UNITS[unitIndex])
    }
}
