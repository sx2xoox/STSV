"""
능력자 대전 icons, roster A (frost thunder smith archer venom bomber): 32 x 32 pixel art, outlined, each in its
ability's colour plus white and one accent (ability_art.py collects ICONS from here).
"""

import math

from PIL import Image, ImageDraw

# filled at the bottom; defined first so that ability_art importing this module back half-way finds it
ICONS = {}

from ability_art import _hex, _mix, outline  # noqa: E402


def _new():
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    return im, ImageDraw.Draw(im)


def icon_frost(c):
    """A six-armed ice crystal: deep blue shadow side, pale sky arms, a white heart, twigs on every arm."""
    im, d = _new()
    deep, sky, pale, white = _hex("#1f5d93"), _hex("#7fd4ff"), _hex("#bfeaff"), _hex("#ffffff")
    cx, cy = 15.5, 15.5
    for k in range(6):
        a = k * math.pi / 3 + math.pi / 2
        ex, ey = cx + 13 * math.cos(a), cy - 13 * math.sin(a)
        d.line([(cx, cy), (ex, ey)], fill=deep, width=4)
        d.line([(cx, cy), (ex, ey)], fill=sky, width=2)
        for t, ln in ((0.45, 4.5), (0.72, 3.2)):
            bx, by = cx + 13 * t * math.cos(a), cy - 13 * t * math.sin(a)
            for s in (-1, 1):
                b = a + s * math.pi / 3.2
                d.line([(bx, by), (bx + ln * math.cos(b), by - ln * math.sin(b))], fill=pale, width=2)
        d.rectangle([ex - 1, ey - 1, ex + 1, ey + 1], fill=white)
    d.regular_polygon((cx, cy, 5), 6, fill=pale)
    d.regular_polygon((cx, cy, 2.6), 6, fill=white)
    return outline(im)


def icon_thunder(c):
    """A fat jagged bolt: yellow, a white-hot core down it, a dark amber edge, sparks."""
    im, d = _new()
    edge, volt, core = _hex("#b39a12"), _hex("#f4f06b"), _hex("#ffffff")
    bolt = [(19, 1), (8, 16), (15, 16), (10, 31), (25, 12), (17, 12), (23, 1)]
    d.polygon(bolt, fill=edge)
    inner = [(19.5, 3), (11, 15), (17.5, 15), (13.5, 27), (22.5, 13.5), (15, 13.5), (21.5, 3)]
    d.polygon(inner, fill=volt)
    d.line([(19.5, 5), (14, 13)], fill=core, width=2)
    d.line([(17, 17), (14.5, 24)], fill=core, width=1)
    for (x, y) in ((4, 6), (27, 20), (5, 24), (28, 5)):
        d.line([(x - 1, y), (x + 1, y)], fill=volt)
        d.line([(x, y - 1), (x, y + 1)], fill=volt)
    return outline(im)


def icon_smith(c):
    """An anvil under a falling hammer, the anvil's face glowing, sparks flying."""
    im, d = _new()
    dark, iron, light = _hex("#2c2f39"), _hex("#5c6170"), _hex("#9aa2b4")
    hot, ember, copper = _hex("#ff5a1f"), _hex("#ffd27a"), _hex("#c8743a")
    # the anvil: top plate with a horn, a waist, a wide foot
    d.polygon([(3, 18), (8, 18), (9, 16), (27, 16), (27, 21), (21, 21), (19, 24), (13, 24), (11, 21), (8, 21)], fill=iron)
    d.line([(9, 16), (27, 16)], fill=light)
    d.rectangle([12, 24, 20, 26], fill=dark)
    d.rectangle([8, 27, 24, 30], fill=iron)
    d.line([(8, 27), (24, 27)], fill=light)
    d.rectangle([14, 16, 22, 17], fill=hot)
    d.rectangle([16, 16, 20, 16], fill=ember)
    # the hammer over it, tilted, its head about to land, a copper band round it
    def quad(cx, cy, along, w, h):
        ux, uy = math.cos(along), math.sin(along)
        vx, vy = -uy, ux
        return [(cx + ux * w + vx * h, cy + uy * w + vy * h), (cx - ux * w + vx * h, cy - uy * w + vy * h),
                (cx - ux * w - vx * h, cy - uy * w - vy * h), (cx + ux * w - vx * h, cy + uy * w - vy * h)]
    tilt = math.radians(-35)
    d.line([(18, 8), (29, 1)], fill=copper, width=3)
    d.line([(19, 7), (29, 1)], fill=_hex("#e8a066"), width=1)
    d.polygon(quad(16, 9, tilt + math.pi / 2, 6.5, 3.6), fill=dark)
    d.polygon(quad(16, 9, tilt + math.pi / 2, 5.5, 2.6), fill=light)
    d.polygon(quad(16, 9, tilt + math.pi / 2, 1.2, 3.7), fill=copper)
    for (x, y) in ((8, 12), (25, 12), (11, 9), (28, 14), (6, 15)):
        d.rectangle([x, y, x, y], fill=ember)
    return outline(im)


def icon_archer(c):
    """A recurved bow drawn, an arrow on the string pointing up-right, green fletching."""
    im, d = _new()
    wood, light, string = _hex("#30231a"), _hex("#6b4d34"), _hex("#f1f8e0")
    green, leaf, steel = _hex("#4c7d22"), _hex("#8bc34a"), _hex("#c4cfd9")
    # the bow: an arc from top-left to bottom-right, bulging up-right
    pts = []
    for i in range(41):
        t = i / 40
        x = 3 + 26 * t
        y = 3 + 26 * t
        bulge = math.sin(t * math.pi) * 9
        pts.append((x + bulge * 0.7, y - bulge * 0.7))
    d.line(pts, fill=wood, width=4, joint="curve")
    d.line(pts, fill=light, width=1)
    d.line([pts[0], (9, 23), pts[-1]], fill=string, width=1)
    d.rectangle([pts[0][0] - 1, pts[0][1] - 1, pts[0][0] + 1, pts[0][1] + 1], fill=_hex("#ffd54a"))
    d.rectangle([pts[-1][0] - 1, pts[-1][1] - 1, pts[-1][0] + 1, pts[-1][1] + 1], fill=_hex("#ffd54a"))
    # the arrow from the string's middle out past the bow
    d.line([(9, 23), (27, 5)], fill=string, width=1)
    d.polygon([(29, 3), (24, 5), (27, 8)], fill=steel)
    d.polygon([(10, 22), (6, 22), (9, 19)], fill=leaf)
    d.polygon([(10, 22), (10, 26), (13, 23)], fill=green)
    return outline(im)


def icon_venom(c):
    """A fat drop of venom with a bright highlight, bubbles rising, a drip falling."""
    im, d = _new()
    dark, venom, bile, white = _hex("#1f5a1a"), _hex("#6fd34b"), _hex("#c8f55a"), _hex("#ecffd6")
    # the drop: round below, drawn up into a point
    pts = []
    for i in range(72):
        t = i / 72 * math.pi * 2
        up = max(0.0, -math.cos(t))
        x = 16 + 10 * math.sin(t) * (1 - 0.75 * up ** 1.5)
        y = 20 + 9 * math.cos(t) - up ** 1.6 * 9
        pts.append((x, y))
    d.polygon(pts, fill=dark)
    d.polygon([(x * 0.84 + 16 * 0.16, y * 0.84 + 19 * 0.16) for (x, y) in pts], fill=venom)
    d.ellipse([9, 17, 14, 24], fill=bile)
    d.rectangle([10, 18, 11, 19], fill=white)
    d.line([(20, 13), (22, 18)], fill=bile, width=1)
    for (x, y, r) in ((26, 9, 2), (28, 15, 1.2), (5, 11, 1.5), (4, 6, 1)):
        d.ellipse([x - r, y - r, x + r, y + r], outline=bile)
    d.ellipse([15, 29, 17, 31], fill=venom)
    return outline(im)


def icon_bomber(c):
    """A round black bomb with an orange band, a fuse curling up to a fizzing spark."""
    im, d = _new()
    soot, black, shine = _hex("#16131a"), _hex("#2a2420"), _hex("#5a5058")
    powder, flame, white = _hex("#ff9f1c"), _hex("#ffe066"), _hex("#ffffff")
    d.ellipse([3, 9, 26, 31], fill=soot)
    d.ellipse([4, 10, 25, 30], fill=black)
    d.chord([4, 10, 25, 30], 200, 340, fill=_mix(black, soot, 0.5))
    d.arc([4, 10, 25, 30], 195, 345, fill=powder, width=2)
    d.ellipse([8, 13, 13, 18], fill=shine)
    d.rectangle([9, 14, 10, 15], fill=white)
    d.rectangle([12, 6, 17, 10], fill=shine)
    d.line([(15, 6), (17, 3), (21, 4), (23, 2)], fill=_hex("#93805c"), width=1)
    d.ellipse([21, 0, 26, 5], fill=powder)
    d.ellipse([22, 1, 25, 4], fill=flame)
    d.rectangle([23, 2, 23, 2], fill=white)
    for (x, y) in ((28, 1), (28, 6), (19, 0), (29, 3)):
        d.rectangle([x, y, x, y], fill=flame)
    return outline(im)


ICONS.update({"frost": icon_frost, "thunder": icon_thunder, "smith": icon_smith, "archer": icon_archer, "venom": icon_venom, "bomber": icon_bomber})
