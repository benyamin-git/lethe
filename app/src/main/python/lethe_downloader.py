import errno
import importlib.metadata
import json
import os
import platform
import socket
import urllib.error
from urllib.parse import parse_qs, urlparse

import yt_dlp
from yt_dlp.utils import DownloadError, ExtractorError

try:
    from yt_dlp.networking.exceptions import TransportError
except Exception:  # pragma: no cover - defensive for future yt-dlp layout changes
    TransportError = ()

YOUTUBE_HOSTS = {
    "youtube.com",
    "www.youtube.com",
    "m.youtube.com",
    "music.youtube.com",
    "youtu.be",
}
UNAVAILABLE_LIVE_STATUSES = {"is_live", "is_live_starting", "is_upcoming"}
UNAVAILABLE_TITLES = {
    "[private video]",
    "[deleted video]",
    "[unavailable video]",
    "private video",
    "deleted video",
}
UNAVAILABLE_AVAILABILITY = {
    "private",
    "needs_auth",
    "subscriber_only",
    "premium_only",
}
NETWORK_ERRNO = {
    getattr(socket, "EAI_AGAIN", None),
    getattr(socket, "EAI_FAIL", None),
    getattr(socket, "EAI_NONAME", None),
    getattr(socket, "ENETUNREACH", None),
    getattr(socket, "EHOSTUNREACH", None),
    getattr(socket, "ECONNREFUSED", None),
    getattr(socket, "ECONNRESET", None),
    getattr(socket, "ETIMEDOUT", None),
}
STORAGE_ERRNO = {
    value
    for value in (
        getattr(errno, "ENOSPC", None),
        getattr(errno, "EDQUOT", None),
        getattr(errno, "EFBIG", None),
    )
    if value is not None
}
STORAGE_MESSAGES = (
    "no space left on device",
    "disk full",
    "disk quota exceeded",
    "file too large",
)
OFFLINE_MESSAGES = (
    "timed out",
    "temporary failure in name resolution",
    "name or service not known",
    "no address associated with hostname",
    "network is unreachable",
    "connection refused",
    "connection reset",
    "failed to resolve",
    "getaddrinfo failed",
    "unable to connect",
)
UNAVAILABLE_MESSAGES = (
    "private video",
    "sign in to confirm your age",
    "age-restricted",
    "age restricted",
    "members-only",
    "members only",
    "join this channel",
    "video unavailable",
    "video is unavailable",
    "this video is not available",
    "this video has been removed",
    "removed by the uploader",
    "content isn't available",
    "account associated with this video has been terminated",
    "live event will begin",
    "premieres in",
    "upcoming",
    "not available in your country",
    "blocked it in your country",
)


class _DownloadCancelled(Exception):
    pass


class _SilentLogger:
    def debug(self, message):
        pass

    def info(self, message):
        pass

    def warning(self, message):
        pass

    def error(self, message):
        pass


def runtime_versions() -> str:
    return json.dumps({
        "yt_dlp": yt_dlp.version.__version__,
        "yt_dlp_ejs": importlib.metadata.version("yt-dlp-ejs"),
        "python": platform.python_version(),
    })


def fetch_preview(url: str, js_runtime: str) -> str:
    try:
        if not _is_youtube_url(url):
            return _error("invalid")
        playlist = _is_playlist_url(url)
        options = _base_options(js_runtime)
        options.update({
            "skip_download": True,
            "extract_flat": "in_playlist" if playlist else False,
            "noplaylist": not playlist,
        })
        with yt_dlp.YoutubeDL(options) as ydl:
            info = ydl.extract_info(url, download=False)
        if not isinstance(info, dict):
            return _error("extraction")
        if playlist:
            payload = _playlist_preview(info, url)
            if payload is None:
                return _error("empty_playlist")
        else:
            if _is_live_unavailable(info):
                return _error("unavailable")
            payload = _video_preview(info)
            if payload is None:
                return _error("extraction")
        result = {"ok": True}
        result.update(payload)
        return json.dumps(result, ensure_ascii=False)
    except Exception as exc:
        return _error(_map_error(exc))


def download_audio(
    url: str,
    youtube_id: str,
    working_dir: str,
    js_runtime: str,
    callbacks,
) -> str:
    try:
        if _callbacks_cancelled(callbacks):
            return _error("cancelled")
        os.makedirs(working_dir, exist_ok=True)

        def progress_hook(status):
            if _callbacks_cancelled(callbacks):
                raise _DownloadCancelled()
            status_name = status.get("status")
            if status_name == "downloading":
                total = status.get("total_bytes") or status.get("total_bytes_estimate")
                downloaded = status.get("downloaded_bytes") or 0
                if total:
                    percent = max(0, min(100, int(downloaded * 100 / total)))
                    eta = status.get("eta")
                    callbacks.onProgress(
                        percent,
                        int(eta) if eta is not None else None,
                    )
            elif status_name == "finished":
                callbacks.onProgress(100, None)

        options = _base_options(js_runtime)
        options.update({
            "skip_download": False,
            "noplaylist": True,
            "format": "bestaudio/best",
            "outtmpl": os.path.join(working_dir, "source.%(ext)s"),
            "overwrites": True,
            "continuedl": False,
            "ignoreerrors": False,
            "progress_hooks": [progress_hook],
        })
        with yt_dlp.YoutubeDL(options) as ydl:
            info = ydl.extract_info(url, download=True)
        if _callbacks_cancelled(callbacks):
            return _error("cancelled")
        if not isinstance(info, dict):
            return _error("extraction")
        file_path = _downloaded_file(info, working_dir)
        if not file_path:
            return _error("extraction")
        payload = {
            "ok": True,
            "file": os.path.abspath(file_path),
            "title": _text(info.get("title")) or _text(info.get("id")) or youtube_id,
            "artist": _artist(info, ""),
            "duration_ms": _duration_ms(info),
            "thumbnail_url": _best_thumbnail(info),
            "upload_year": _upload_year(info),
        }
        return json.dumps(payload, ensure_ascii=False)
    except _DownloadCancelled:
        return _error("cancelled")
    except Exception as exc:
        if _callbacks_cancelled(callbacks):
            return _error("cancelled")
        return _error(_map_error(exc))


def _base_options(js_runtime: str) -> dict:
    return {
        "quiet": True,
        "no_warnings": True,
        "noprogress": True,
        "ignoreconfig": True,
        "logger": _SilentLogger(),
        "js_runtimes": {"quickjs": {"path": js_runtime}},
        "remote_components": set(),
        "cachedir": False,
    }


def _error(code: str) -> str:
    return json.dumps({"ok": False, "error": code})


def _is_youtube_url(url: str) -> bool:
    try:
        parsed = urlparse(url)
    except ValueError:
        return False
    host = (parsed.hostname or "").lower()
    return parsed.scheme == "https" and host in YOUTUBE_HOSTS


def _is_playlist_url(url: str) -> bool:
    try:
        parsed = urlparse(url)
    except ValueError:
        return False
    return (
        (parsed.hostname or "").lower() in YOUTUBE_HOSTS
        and parsed.path.rstrip("/") == "/playlist"
        and bool(parse_qs(parsed.query).get("list"))
    )


def _video_preview(info: dict):
    if _is_live_unavailable(info):
        return None
    video_id = _text(info.get("id"))
    if not video_id:
        return None
    title = _text(info.get("title")) or video_id
    artist = _artist(info, "")
    duration_ms = _duration_ms(info)
    thumbnail_url = _best_thumbnail(info)
    return {
        "kind": "video",
        "id": video_id,
        "title": title,
        "channel": artist,
        "duration_ms": duration_ms,
        "thumbnail_url": thumbnail_url,
        "entries": [{
            "youtube_id": video_id,
            "title": title,
            "artist": artist,
            "duration_ms": duration_ms,
            "playlist_index": None,
        }],
        "skipped_unavailable": 0,
    }


def _playlist_preview(info: dict, url: str):
    playlist_id = _text(info.get("id"))
    if not playlist_id:
        query = parse_qs(urlparse(url).query)
        playlist_id = _text((query.get("list") or [""])[0])
    playlist_title = _text(info.get("title")) or playlist_id
    playlist_channel = _channel(info, "")
    entries = []
    skipped = 0
    first_thumbnail = _best_thumbnail(info)
    raw_entries = info.get("entries")
    if raw_entries is None:
        raw_entries = []
    for position, entry in enumerate(raw_entries, start=1):
        if _entry_unavailable(entry):
            skipped += 1
            continue
        video_id = _text(entry.get("id"))
        if not video_id:
            skipped += 1
            continue
        if first_thumbnail is None:
            first_thumbnail = _best_thumbnail(entry)
        title = _text(entry.get("title")) or video_id
        artist = _artist(entry, playlist_channel)
        duration_ms = _duration_ms(entry)
        playlist_index = _positive_int(entry.get("playlist_index")) or position
        entries.append({
            "youtube_id": video_id,
            "title": title,
            "artist": artist,
            "duration_ms": duration_ms,
            "playlist_index": playlist_index,
        })
    if not entries:
        return None
    return {
        "kind": "playlist",
        "id": playlist_id,
        "title": playlist_title,
        "channel": playlist_channel,
        "duration_ms": sum(entry["duration_ms"] for entry in entries),
        "thumbnail_url": first_thumbnail,
        "entries": entries,
        "skipped_unavailable": skipped,
    }


def _entry_unavailable(entry) -> bool:
    if not isinstance(entry, dict):
        return True
    title = _text(entry.get("title")).lower()
    if title in UNAVAILABLE_TITLES:
        return True
    if not _text(entry.get("id")):
        return True
    if _is_live_unavailable(entry):
        return True
    availability = _text(entry.get("availability")).lower()
    if availability in UNAVAILABLE_AVAILABILITY:
        return True
    return False


def _is_live_unavailable(info: dict) -> bool:
    if not isinstance(info, dict):
        return False
    live_status = _text(info.get("live_status")).lower()
    if live_status in UNAVAILABLE_LIVE_STATUSES:
        return True
    return info.get("is_live") is True


def _text(value) -> str:
    if value is None:
        return ""
    return str(value).strip()


def _positive_int(value):
    try:
        result = int(value)
    except (TypeError, ValueError):
        return None
    return result if result > 0 else None


def _duration_ms(info: dict) -> int:
    duration_ms = info.get("duration_ms")
    if duration_ms is not None:
        try:
            return max(0, int(duration_ms))
        except (TypeError, ValueError):
            pass
    duration = info.get("duration")
    if duration is None:
        return 0
    try:
        return max(0, int(round(float(duration) * 1000)))
    except (TypeError, ValueError):
        return 0


def _artist(info: dict, fallback: str) -> str:
    for key in ("channel", "uploader", "creator"):
        value = _text(info.get(key))
        if value:
            return value
    return fallback


def _channel(info: dict, fallback: str) -> str:
    for key in ("channel", "uploader", "playlist_uploader", "creator"):
        value = _text(info.get(key))
        if value:
            return value
    return fallback


def _best_thumbnail(info: dict):
    if not isinstance(info, dict):
        return None
    thumbnail = info.get("thumbnail")
    if isinstance(thumbnail, str) and thumbnail.strip():
        return thumbnail.strip()
    thumbnails = info.get("thumbnails")
    if not isinstance(thumbnails, list):
        return None
    best_url = None
    best_score = None
    for thumbnail in thumbnails:
        if not isinstance(thumbnail, dict):
            continue
        url = thumbnail.get("url")
        if not isinstance(url, str) or not url.strip():
            continue
        try:
            preference = float(thumbnail.get("preference") or 0)
        except (TypeError, ValueError):
            preference = 0.0
        width = thumbnail.get("width") or 0
        height = thumbnail.get("height") or 0
        try:
            area = float(width) * float(height)
        except (TypeError, ValueError):
            area = 0.0
        score = (preference, area)
        if best_score is None or score > best_score:
            best_score = score
            best_url = url.strip()
    return best_url


def _downloaded_file(info: dict, working_dir: str):
    requested = info.get("requested_downloads")
    if isinstance(requested, list):
        for item in requested:
            if not isinstance(item, dict):
                continue
            path = item.get("filepath") or item.get("filename")
            resolved = _existing_path(path, working_dir)
            if resolved:
                return resolved
    for key in ("filepath", "_filename", "filename"):
        resolved = _existing_path(info.get(key), working_dir)
        if resolved:
            return resolved
    try:
        candidates = []
        for name in os.listdir(working_dir):
            path = os.path.join(working_dir, name)
            if os.path.isfile(path) and not name.endswith(
                (".part", ".ytdl", ".temp", ".tmp")
            ):
                candidates.append(path)
        if len(candidates) == 1:
            return candidates[0]
    except OSError:
        return None
    return None


def _existing_path(path, working_dir: str):
    if not isinstance(path, str) or not path.strip():
        return None
    candidate = path if os.path.isabs(path) else os.path.join(working_dir, path)
    return candidate if os.path.isfile(candidate) else None


def _upload_year(info: dict):
    for key in ("upload_date", "release_date"):
        value = _text(info.get(key))
        if len(value) >= 4 and value[:4].isdigit():
            year = int(value[:4])
            if 1 <= year <= 9999:
                return year
    return None


def _map_error(exc: Exception) -> str:
    if _is_network_error(exc):
        return "offline"
    text = _exception_text(exc)
    if any(message in text for message in UNAVAILABLE_MESSAGES):
        return "unavailable"
    if _is_storage_error(exc):
        return "storage"
    if any(message in text for message in OFFLINE_MESSAGES):
        return "offline"
    return "extraction"


def _is_storage_error(exc: Exception) -> bool:
    for current in _iter_causes(exc):
        errno_value = getattr(current, "errno", None)
        if errno_value in STORAGE_ERRNO and errno_value is not None:
            return True
    text = _exception_text(exc)
    return any(message in text for message in STORAGE_MESSAGES)


def _iter_causes(exc):
    seen = set()
    stack = [exc]
    while stack:
        current = stack.pop()
        if current is None or id(current) in seen:
            continue
        seen.add(id(current))
        yield current
        if isinstance(current, DownloadError):
            stack.extend(_exc_info_values(current))
        elif isinstance(current, ExtractorError):
            stack.extend(_exc_info_values(current))
        unexpected = getattr(current, "unexpected_errors", None)
        if isinstance(unexpected, (list, tuple)):
            stack.extend(unexpected)
        for attr in ("cause", "__cause__", "__context__"):
            cause = getattr(current, attr, None)
            if cause is not None:
                stack.append(cause)


def _exc_info_values(error):
    info = getattr(error, "exc_info", None)
    if isinstance(info, tuple) and len(info) >= 2 and isinstance(info[1], BaseException):
        return [info[1]]
    return []


def _exception_text(exc: Exception) -> str:
    parts = []
    for current in _iter_causes(exc):
        try:
            value = str(current).lower()
        except Exception:
            value = ""
        if value:
            parts.append(value)
        if isinstance(current, urllib.error.URLError):
            reason = getattr(current, "reason", None)
            if reason is not None:
                parts.append(str(reason).lower())
    return " ".join(parts)


def _is_network_error(exc: Exception) -> bool:
    for current in _iter_causes(exc):
        if TransportError and isinstance(current, TransportError):
            return True
        if isinstance(current, (socket.gaierror, TimeoutError, ConnectionError)):
            return True
        if isinstance(current, urllib.error.URLError) and not isinstance(
            current, urllib.error.HTTPError
        ):
            return True
        if isinstance(current, OSError):
            errno = getattr(current, "errno", None)
            if errno in NETWORK_ERRNO and errno is not None:
                return True
    return False


def _callbacks_cancelled(callbacks) -> bool:
    if callbacks is None:
        return False
    try:
        return bool(callbacks.isCancelled())
    except Exception:
        return False
