package dev.benyamin.lethe.data.download

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

sealed interface ValidYouTubeLink {
    val url: String

    data class Video(val videoId: String, override val url: String) : ValidYouTubeLink

    data class Playlist(val playlistId: String, override val url: String) : ValidYouTubeLink
}

object YouTubeLinks {

    private val videoIdPattern = Regex("[A-Za-z0-9_-]{11}")
    private val playlistIdPattern = Regex("[A-Za-z0-9_-]{1,64}")
    private val youTubeHosts = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
    )
    private const val SHORT_HOST = "youtu.be"

    fun parse(raw: String): ValidYouTubeLink? {
        val text = raw.trim()
        if (text.isEmpty()) {
            return null
        }
        val uri = try {
            URI(text)
        } catch (_: Exception) {
            return null
        }
        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return null
        }
        if (uri.rawUserInfo != null || (uri.port != -1 && uri.port != 443)) {
            return null
        }
        val host = uri.host?.lowercase() ?: return null
        val segments = uri.path
            ?.split('/')
            ?.filter { it.isNotEmpty() }
            ?: return null

        if (host == SHORT_HOST) {
            if (segments.size != 1) {
                return null
            }
            val videoId = segments[0].takeIf(videoIdPattern::matches) ?: return null
            return ValidYouTubeLink.Video(videoId, watchUrl(videoId))
        }
        if (host !in youTubeHosts) {
            return null
        }

        return when (segments.firstOrNull()) {
            "watch" -> {
                if (segments.size != 1) {
                    return null
                }
                val videoId = queryParameter(uri.rawQuery, "v")
                    ?.takeIf(videoIdPattern::matches)
                    ?: return null
                ValidYouTubeLink.Video(videoId, watchUrl(videoId))
            }
            "shorts", "live" -> {
                if (segments.size != 2) {
                    return null
                }
                val videoId = segments[1].takeIf(videoIdPattern::matches) ?: return null
                ValidYouTubeLink.Video(videoId, watchUrl(videoId))
            }
            "playlist" -> {
                if (segments.size != 1) {
                    return null
                }
                val playlistId = queryParameter(uri.rawQuery, "list")
                    ?.takeIf(playlistIdPattern::matches)
                    ?: return null
                ValidYouTubeLink.Playlist(playlistId, playlistUrl(playlistId))
            }
            else -> null
        }
    }

    private fun watchUrl(videoId: String): String =
        "https://www.youtube.com/watch?v=$videoId"

    private fun playlistUrl(playlistId: String): String =
        "https://www.youtube.com/playlist?list=$playlistId"

    private fun queryParameter(rawQuery: String?, name: String): String? {
        if (rawQuery.isNullOrEmpty()) {
            return null
        }
        for (pair in rawQuery.split('&')) {
            val separator = pair.indexOf('=')
            val rawKey = if (separator >= 0) pair.substring(0, separator) else pair
            val rawValue = if (separator >= 0) pair.substring(separator + 1) else ""
            val key = decode(rawKey) ?: continue
            if (key != name) {
                continue
            }
            return decode(rawValue)
        }
        return null
    }

    private fun decode(value: String): String? = try {
        URLDecoder.decode(value, StandardCharsets.UTF_8.name())
    } catch (_: Exception) {
        null
    }
}
