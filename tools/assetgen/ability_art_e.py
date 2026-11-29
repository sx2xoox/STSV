"""
능력자 대전 icons, worker E's share (32 x 32, outlined like ability_art.py's): 유성술사 meteor, 천검 skyblade, 불사조 phoenix,
용소환사 dragon, 환영술사 illusion. Picked up by ability_art.py (ICONS).
"""

import math

from PIL import Image, ImageDraw

# filled at the bottom; defined first so that ability_art importing this module back half-way finds it
ICONS = {}

from ability_art import _hex, _mix, outline  # noqa: E402


def _star(d, cx, cy, r, col, core=None):
    """A four-point sparkle with short diagonals."""
    pts = []
    for k in range(16):
        a = k / 16 * math.pi * 2 - math.pi / 2
        rr = r if k % 4 == 0 else r * 0.45 if k % 2 == 0 else r * 0.28
        pts.append((cx + rr * math.cos(a), cy + rr * math.sin(a)))
    d.polygon(pts, fill=col)
    if core:
        d.rectangle([cx - r * 0.18, cy - r * 0.18, cx + r * 0.18, cy + r * 0.18], fill=core)


def icon_meteor(c):
    """A pink star streaking down to the lower left, its tail fanning out behind it, two small stars in the night."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for i in range(26):
        t = i / 25
        x, y = 28 - t * 17, 4 + t * 17
        w = 1 + t * 4.5
        d.ellipse([x - w, y - w, x + w, y + w], fill=_mix(_hex("#7a1534"), _hex("#ff9fb6"), t))
    _star(d, 11, 21, 9, _hex("#ff6f91"), _hex("#ffffff"))
    _star(d, 11, 21, 5, _hex("#ffd3de"), _hex("#ffffff"))
    for (x, y, r) in ((6, 6, 3), (25, 25, 2.5)):
        _star(d, x, y, r, _hex("#ffffff"))
    return outline(im)


def icon_skyblade(c):
    """A long sword of light point down, a feather guard, two small swords floating beside it."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for (x, top, h) in ((6, 8, 15), (26, 8, 15)):
        d.polygon([(x - 1.5, top), (x + 1.5, top), (x + 1.5, top + h - 3), (x, top + h), (x - 1.5, top + h - 3)], fill=_hex("#c8e6ff"))
        d.rectangle([x - 2.5, top - 1, x + 2.5, top], fill=_hex("#90caf9"))
    d.polygon([(13, 7), (19, 7), (19, 25), (16, 31), (13, 25)], fill=_hex("#eef6fd"))
    d.line([(16, 8), (16, 27)], fill=_hex("#90caf9"), width=2)
    d.polygon([(16, 6), (8, 2), (9, 5), (13, 7)], fill=_hex("#dbe4ec"))
    d.polygon([(16, 6), (24, 2), (23, 5), (19, 7)], fill=_hex("#dbe4ec"))
    d.rectangle([11, 5, 21, 7], fill=_hex("#ffffff"))
    d.rectangle([15, 1, 17, 5], fill=_hex("#3d7cc9"))
    return outline(im)


def icon_phoenix(c):
    """A phoenix rising: wings of flame spread wide, a burning tail."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for side in (-1, 1):
        for k, col in enumerate(("#b8301a", "#ff6a2b", "#ffb347")):
            s = 1 - k * 0.22
            pts = [(16, 15), (16 + side * 15 * s, 3 + k * 2), (16 + side * 12 * s, 10 + k), (16 + side * 14 * s, 13 + k), (16 + side * 6, 19)]
            d.polygon(pts, fill=_hex(col))
    d.polygon([(13, 18), (19, 18), (21, 30), (16, 26), (11, 30)], fill=_hex("#ff8a65"))
    d.polygon([(15, 20), (17, 20), (17, 28), (16, 26), (15, 28)], fill=_hex("#ffe7a1"))
    d.ellipse([13, 10, 19, 20], fill=_hex("#d84a26"))
    d.ellipse([14, 6, 18, 11], fill=_hex("#ff8a65"))
    d.polygon([(16, 2), (17, 6), (15, 6)], fill=_hex("#ffe7a1"))
    d.rectangle([16, 8, 16, 8], fill=_hex("#ffffff"))
    return outline(im)


def icon_dragon(c):
    """A green dragon's head in profile breathing fire to the left: horns back, a glowing eye."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for i in range(12):
        t = i / 11
        x, y = 11 - t * 9, 21 + t * 3
        w = 1.5 + t * 3
        d.ellipse([x - w, y - w, x + w, y + w], fill=_mix(_hex("#ffe7a1"), _hex("#ff6a2b"), t))
    green, dark = _hex("#43a047"), _hex("#1e5424")
    d.polygon([(10, 16), (20, 11), (28, 13), (30, 22), (26, 30), (18, 30), (19, 24), (11, 23)], fill=green)
    d.polygon([(11, 21), (19, 22), (19, 25), (12, 24)], fill=dark)
    d.polygon([(20, 11), (25, 3), (24, 10)], fill=_hex("#ddd6b9"))
    d.polygon([(25, 12), (31, 6), (28, 14)], fill=_hex("#beb595"))
    d.rectangle([19, 14, 21, 15], fill=_hex("#d4ffd0"))
    d.line([(22, 19), (28, 26)], fill=_hex("#6cc070"), width=1)
    d.rectangle([11, 17, 12, 18], fill=_hex("#0c2410"))
    return outline(im)


def icon_illusion(c):
    """Three figures in lilac, one solid in front, two fading copies behind it, a sparkle."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)

    def figure(ox, oy, col):
        d.ellipse([ox + 3, oy, ox + 10, oy + 7], fill=col)
        d.rounded_rectangle([ox + 1, oy + 8, ox + 12, oy + 20], 3, fill=col)
    figure(0, 6, _hex("#8a5cb0", 150))
    figure(18, 6, _hex("#8a5cb0", 150))
    figure(9, 9, _hex("#ce93d8"))
    d.line([(13, 20), (13, 27)], fill=_hex("#ecd2f2"), width=1)
    _star(d, 26, 4, 3.5, _hex("#ffffff"))
    return outline(im)


ICONS.update({"meteor": icon_meteor, "skyblade": icon_skyblade, "phoenix": icon_phoenix, "dragon": icon_dragon, "illusion": icon_illusion})
