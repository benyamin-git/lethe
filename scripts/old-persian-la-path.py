#!/usr/bin/env python3
"""Print the U+103BE (Old Persian la) glyph as path data for a 108x108 viewport.

The app icon, monochrome layer, splash and in-app mark all use this path. The
glyph is scaled to 60 units high inside the 66 unit adaptive-icon safe zone and
centred at (54, 54).

Requires fonttools: pip install fonttools
Run from the repository root: python3 scripts/old-persian-la-path.py
"""

from pathlib import Path

from fontTools.misc.transform import Transform
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parent.parent
FONT = ROOT / "third_party/noto-sans-old-persian/NotoSansOldPersian-Regular.ttf"
CODEPOINT = 0x103BE
VIEWPORT = 108.0
CENTER = VIEWPORT / 2
GLYPH_HEIGHT = 60.0


def main() -> None:
    font = TTFont(FONT)
    glyph_set = font.getGlyphSet()
    glyph_name = font.getBestCmap()[CODEPOINT]

    bounds_pen = BoundsPen(glyph_set)
    glyph_set[glyph_name].draw(bounds_pen)
    x_min, y_min, x_max, y_max = bounds_pen.bounds

    scale = GLYPH_HEIGHT / (y_max - y_min)
    center_x = (x_min + x_max) / 2
    center_y = (y_min + y_max) / 2
    transform = Transform(
        scale,
        0,
        0,
        -scale,
        CENTER - center_x * scale,
        CENTER + center_y * scale,
    )

    pen = SVGPathPen(glyph_set, ntos=lambda value: f"{value:.1f}")
    glyph_set[glyph_name].draw(TransformPen(pen, transform))
    print(pen.getCommands())


if __name__ == "__main__":
    main()
