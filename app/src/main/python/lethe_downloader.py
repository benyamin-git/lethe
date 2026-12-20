import importlib.metadata
import json
import platform

import yt_dlp


def runtime_versions() -> str:
    return json.dumps({
        "yt_dlp": yt_dlp.version.__version__,
        "yt_dlp_ejs": importlib.metadata.version("yt-dlp-ejs"),
        "python": platform.python_version(),
    })
