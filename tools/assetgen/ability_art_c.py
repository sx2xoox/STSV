"""
능력자 대전 icons, worker C's share (농부 대지술사 중력술사 수호자 광부): 32 x 32 pixel art like ability_art.py's
ICONS (drawn here, outlined by its helper), picked up by ability_art.py.
"""

import math

from PIL import Image, ImageDraw



def _hex(h, a=255):
    return (int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16), a)


def _mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3)) + (255,)


def outline(im):
    # ability_art imports this module while it loads: take its helper when drawing, not at import
    import ability_art
    return ability_art.outline(im)


def _new():
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    return im, ImageDraw.Draw(im)


def icon_farmer(c):
    """A great scythe: a rust-brown crescent blade with a bright edge off a long snath, a green vine and a wheat ear."""
    im, d = _new()
    # the snath, leaning up from the bottom right
    d.line([(23, 31), (18, 3)], fill=_hex("#5c3a22"), width=3)
    d.line([(22, 31), (17, 4)], fill=_hex("#8a5a32"), width=1)
    d.line([(22, 15), (26, 14)], fill=_hex("#5c3a22"), width=2)
    for y in (24, 26):
        d.line([(20, y), (24, y - 1)], fill=_hex("#d9bb62"), width=1)
    # the blade: a broad crescent out to the left, its point curling down
    back, edge = [], []
    for i in range(25):
        t = i / 24
        x, y = 18 - 16.5 * t, 6 + 12 * t ** 2 - 4 * math.sin(math.pi * t)
        w = 6.5 * (1 - t) + 0.6
        back.append((x, y - w / 2))
        edge.append((x, y + w / 2))
    d.polygon(back + edge[::-1], fill=_hex("#9a5a2c"))
    d.line(back[:16], fill=_hex("#5a2e17"), width=1)
    d.line(edge, fill=_hex("#c4cfd9"), width=1)
    d.line(edge[3:13], fill=_hex("#ffffff"), width=1)
    d.rectangle([15, 3, 19, 6], fill=_hex("#40444f"))
    for (x, y) in ((8, 5), (12, 6)):
        d.rectangle([x, y, x + 1, y], fill=_hex("#bd7a40"))
    # the vine curling up the snath's foot, two leaves; a wheat ear beside it
    pts = [(21 + 3 * math.sin(k / 2.2), 31 - k * 0.8) for k in range(14)]
    d.line(pts, fill=_hex("#447a26"), width=2)
    for (x, y, sx) in ((19, 26, -1), (24, 21, 1)):
        d.polygon([(x, y), (x + 4 * sx, y - 3), (x + 6 * sx, y + 1), (x + 2 * sx, y + 2)], fill=_hex("#7cb342"))
        d.line([(x, y), (x + 5 * sx, y)], fill=_hex("#a8d86a"), width=1)
    d.line([(7, 31), (9, 20)], fill=_hex("#a8822a"), width=1)
    for k in range(4):
        d.ellipse([7.5 + k * 0.4, 16 + k * 2.3, 10.5 + k * 0.4, 18.5 + k * 2.3], fill=_hex("#e8c66a"))
    return outline(im)


def icon_earth(c):
    """Three stone spikes bursting out of cracked ground, amber light in the cracks, pebbles thrown up."""
    im, d = _new()
    d.rectangle([1, 24, 30, 30], fill=_hex("#5a4b3e"))
    d.rectangle([1, 24, 30, 25], fill=_hex("#7e6b59"))
    for (pts, base) in (([(3, 25), (7, 11), (12, 25)], "#776453"), ([(18, 25), (25, 8), (29, 25)], "#776453"),
                        ([(9, 25), (15, 3), (21, 25)], "#94806b")):
        d.polygon(pts, fill=_hex(base))
        (x0, y0), (x1, y1), (x2, y2) = pts
        d.polygon([(x1, y1), (x2, y2), ((x0 + x2) / 2 + 1, y2)], fill=_mix(_hex(base), (20, 14, 10), 0.35))
        d.line([(x1, y1 + 1), ((x0 + x1) / 2 + 1, (y0 + y1) / 2)], fill=_hex("#b5a189"), width=1)
    d.line([(15, 8), (14, 14), (16, 18), (15, 24)], fill=_hex("#ff9b2e"), width=1)
    d.line([(4, 28), (9, 27), (13, 29), (19, 27), (24, 29), (28, 27)], fill=_hex("#ffc46b"), width=1)
    for (x, y) in ((5, 6), (27, 4), (22, 2), (2, 15)):
        d.rectangle([x, y, x + 1, y + 1], fill=_hex("#9a8670"))
    d.rectangle([12, 20, 14, 21], fill=_hex("#6aa236"))
    return outline(im)


def icon_gravity(c):
    """A violet sphere with a black ring round it, lilac motes falling in from all sides."""
    im, d = _new()
    for k in range(8):
        a = k / 8 * math.pi * 2 + 0.3
        for j, r in enumerate((14, 11.5)):
            x, y = 16 + r * math.cos(a), 16 + r * math.sin(a)
            d.rectangle([x - 0.6, y - 0.6, x + 0.6, y + 0.6], fill=_hex("#d7c4ff") if j else _hex("#7e57c2"))
    # the back half of the ring, the sphere, then the front half over it
    ring = []
    for k in range(49):
        t = k / 48 * math.pi * 2
        x, y = 14.5 * math.cos(t), 4.5 * math.sin(t)
        ring.append((16 + x * 0.94 - y * 0.34, 16 + x * 0.34 + y * 0.94))
    d.line(ring[24:], fill=_hex("#30214a"), width=2)
    for i, col in enumerate(("#2a1450", "#4a2785", "#7e57c2", "#a684e8")):
        r = 8.5 - i * 1.6
        d.ellipse([16 - r - i * 0.6, 16 - r - i * 0.6, 16 + r - i * 0.6, 16 + r - i * 0.6], fill=_hex(col))
    d.ellipse([11, 10, 14, 13], fill=_hex("#f4eeff"))
    d.line(ring[:25], fill=_hex("#0f0a18"), width=3)
    d.line(ring[3:22], fill=_hex("#d7c4ff"), width=1)
    return outline(im)


def icon_guardian(c):
    """A blue tower shield with a steel rim, a white cross and a gold boss."""
    im, d = _new()
    rim = [(6, 3), (26, 3), (26, 19), (16, 30), (6, 19)]
    d.polygon(rim, fill=_hex("#8e9aab"))
    d.polygon([(8, 5), (24, 5), (24, 18), (16, 27), (8, 18)], fill=_hex("#2f69b5"))
    d.polygon([(8, 5), (16, 5), (16, 27), (8, 18)], fill=_hex("#5c9ded"))
    d.rectangle([14, 6, 17, 25], fill=_hex("#f2f6ff"))
    d.rectangle([9, 11, 23, 14], fill=_hex("#f2f6ff"))
    d.ellipse([13, 10, 18, 15], fill=_hex("#cf9a30"))
    d.rectangle([14, 11, 15, 12], fill=_hex("#ffe7a0"))
    d.line([(7, 4), (25, 4)], fill=_hex("#e8f3ff"), width=1)
    return outline(im)


def icon_miner(c):
    """A double-headed pick over a rock, a yellow lamp glowing on its head."""
    im, d = _new()
    d.polygon([(2, 30), (6, 22), (14, 20), (20, 24), (19, 30)], fill=_hex("#6e6a66"))
    d.polygon([(6, 22), (14, 20), (12, 24)], fill=_hex("#9a958f"))
    d.rectangle([9, 25, 10, 26], fill=_hex("#ffd23f"))
    d.line([(9, 29), (24, 9)], fill=_hex("#5a3d24"), width=3)
    d.line([(10, 29), (24, 10)], fill=_hex("#946c3e"), width=1)
    # the head: a long arc across the haft's top, both ends pointing down and honed bright
    pts = []
    for i in range(25):
        t = i / 24
        pts.append((9 + 22 * t - 3 * t * t, 15 - 12 * math.sin(math.pi * (0.08 + 0.84 * t)) + 7 * t))
    d.line(pts, fill=_hex("#2c2f39"), width=5)
    d.line(pts, fill=_hex("#848b9e"), width=3)
    d.line(pts[2:-2], fill=_hex("#b8c0cf"), width=1)
    d.line(pts[:4], fill=_hex("#ffffff"), width=2)
    d.line(pts[-4:], fill=_hex("#ffffff"), width=2)
    d.ellipse([15, 0, 27, 12], fill=_hex("#ffd23f", 90))
    d.rectangle([18, 3, 23, 8], fill=_hex("#cf9a30"))
    d.rectangle([19, 4, 22, 7], fill=_hex("#ffeb8f"))
    d.rectangle([20, 5, 21, 6], fill=_hex("#ffffff"))
    return outline(im)


ICONS = {"farmer": icon_farmer, "earth": icon_earth, "gravity": icon_gravity, "guardian": icon_guardian, "miner": icon_miner}
