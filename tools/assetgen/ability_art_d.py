"""
능력자 대전 icons, worker D's share (the mind-game abilities): 32 x 32, outlined, like ability_art.py's. The curse's
icon is also the mark that floats over a cursed foe's head in the game (an item display of stsv:ability_icon_curse),
and the disguise's is the mask its wand throws, so both must read at a glance and small.
"""

import math

from PIL import Image, ImageDraw

from ability_art import _hex, _mix, outline


def icon_gambler(c):
    """A rose-backed card behind a white die showing six, a gold glint."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    # the card, tilted behind
    card = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    cd = ImageDraw.Draw(card)
    cd.rounded_rectangle([9, 3, 25, 25], 2, fill=_hex("#e94e77"))
    cd.rounded_rectangle([11, 5, 23, 23], 1, fill=_hex("#fff3f6"))
    cd.polygon([(17, 9), (20, 14), (17, 19), (14, 14)], fill=_hex("#e94e77"))
    card = card.rotate(-18, resample=Image.NEAREST, center=(17, 14))
    im.alpha_composite(card)
    # the die, in front, a little turned: its top lit, its side shaded
    d.polygon([(3, 16), (14, 12), (21, 17), (10, 21)], fill=_hex("#ffffff"))
    d.polygon([(3, 16), (10, 21), (10, 30), (3, 25)], fill=_hex("#d9cfd2"))
    d.polygon([(10, 21), (21, 17), (21, 26), (10, 30)], fill=_hex("#f2ecee"))
    for (x, y) in ((12, 22), (15, 21), (18, 20), (12, 26), (15, 25), (18, 24)):
        d.rectangle([x, y, x + 1, y + 1], fill=_hex("#c2185b"))
    for (x, y) in ((5, 19), (7, 23), (5, 25)):
        d.rectangle([x, y, x, y + 1], fill=_hex("#7a1030"))
    d.rectangle([11, 16, 12, 17], fill=_hex("#c2185b"))
    d.rectangle([27, 4, 28, 5], fill=_hex("#ffd54a"))
    d.rectangle([28, 8, 28, 8], fill=_hex("#fff0a8"))
    return outline(im)


def icon_disguise(c):
    """A grinning white mask: happy closed eyes, a wide grin, rosy cheeks, a grey ribbon behind."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.polygon([(2, 10), (7, 13), (3, 18)], fill=_hex("#8a8a8a"))
    d.polygon([(30, 10), (25, 13), (29, 18)], fill=_hex("#8a8a8a"))
    d.ellipse([5, 3, 27, 29], fill=_hex("#bdbdbd"))
    d.ellipse([6, 3, 26, 27], fill=_hex("#fbf8f2"))
    d.ellipse([9, 5, 18, 11], fill=_hex("#ffffff"))
    ink = _hex("#1a1a1e")
    d.arc([8, 11, 14, 17], 200, 340, fill=ink, width=2)
    d.arc([18, 11, 24, 17], 200, 340, fill=ink, width=2)
    d.chord([9, 15, 23, 26], 10, 170, fill=ink)
    d.rectangle([14, 20, 17, 21], fill=_hex("#fbf8f2"))
    d.ellipse([7, 17, 10, 19], fill=_hex("#f78aa6"))
    d.ellipse([22, 17, 25, 19], fill=_hex("#f78aa6"))
    return outline(im)


def icon_curse(c):
    """A violet almond eye, wide open, a silver needle through it on the slant: the curse's mark."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    pts_top = [(3 + i, 16 - 9 * math.sin(math.pi * i / 26)) for i in range(27)]
    pts_bot = [(29 - i, 16 + 8 * math.sin(math.pi * i / 26)) for i in range(27)]
    d.polygon(pts_top + pts_bot, fill=_hex("#8e24aa"))
    inner_t = [(6 + i, 16 - 6.2 * math.sin(math.pi * i / 20)) for i in range(21)]
    inner_b = [(26 - i, 16 + 5.2 * math.sin(math.pi * i / 20)) for i in range(21)]
    d.polygon(inner_t + inner_b, fill=_hex("#f3e6f7"))
    d.ellipse([11, 10, 21, 21], fill=_hex("#c160d6"))
    d.ellipse([13, 12, 19, 19], fill=_hex("#2a0636"))
    d.rectangle([14, 12, 15, 13], fill=_hex("#ffffff"))
    # the needle, top right to bottom left, its eye at the top
    d.line([(27, 3), (5, 29)], fill=_hex("#c4cfd9"), width=2)
    d.line([(28, 3), (6, 29)], fill=_hex("#eef3f7"), width=1)
    d.ellipse([25, 1, 30, 6], outline=_hex("#c4cfd9"), width=1)
    d.line([(29, 6), (31, 12)], fill=_hex("#c160d6"), width=1)
    for (x, y) in ((4, 6), (27, 25)):
        d.rectangle([x, y, x + 1, y + 1], fill=_hex("#ecc2f5"))
    return outline(im)


def icon_mirror(c):
    """A round hand mirror: a silver rim, cool glass with two bright streaks, a short handle."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rectangle([14, 22, 17, 30], fill=_hex("#6f7c89"))
    d.rectangle([15, 22, 16, 29], fill=_hex("#98a6b3"))
    d.ellipse([4, 1, 27, 24], fill=_hex("#98a6b3"))
    d.ellipse([5, 2, 26, 23], fill=_hex("#eef3f7"))
    d.ellipse([7, 4, 24, 21], fill=_hex("#8fb2c8"))
    for y in range(4, 22):
        for x in range(7, 25):
            if (x - 15.5) ** 2 + (y - 12.5) ** 2 <= 8.3 ** 2:
                t = (x - 7 + y - 4) / 34
                im.putpixel((x, y), _mix(_hex("#f6fbff"), _hex("#8fb2c8"), t))
    for k in range(8):
        a = math.pi * 2 * k / 8
        x, y = 15.5 + 10.6 * math.cos(a), 12.5 + 10.6 * math.sin(a)
        d.rectangle([round(x) - 1, round(y) - 1, round(x), round(y)], fill=_hex("#4b5662"))
    d.polygon([(15, 21), (17, 21), (18, 24), (14, 24)], fill=_hex("#cfd8dc"))
    d.rectangle([15, 25, 16, 26], fill=_hex("#8ec9ff"))
    d.line([(9, 15), (17, 7)], fill=_hex("#ffffff"), width=2)
    d.line([(13, 18), (20, 11)], fill=_hex("#f6fbff"), width=1)
    d.rectangle([27, 3, 28, 4], fill=_hex("#ffffff"))
    d.rectangle([2, 19, 2, 20], fill=_hex("#cfd8dc"))
    return outline(im)


def icon_vampire(c):
    """A crimson bat spread across a pale blood moon."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.ellipse([7, 2, 25, 20], fill=_hex("#f3e9e9"))
    d.ellipse([9, 3, 25, 19], fill=_hex("#e9c9c9"))
    wing = _hex("#b71c1c")
    dark = _hex("#4a070c")
    d.polygon([(16, 13), (11, 9), (6, 9), (1, 13), (3, 15), (5, 14), (7, 17), (9, 15), (11, 19), (14, 17), (16, 21)], fill=wing)
    d.polygon([(16, 13), (21, 9), (26, 9), (31, 13), (29, 15), (27, 14), (25, 17), (23, 15), (21, 19), (18, 17), (16, 21)], fill=wing)
    d.ellipse([13, 11, 19, 21], fill=dark)
    d.polygon([(13, 12), (14, 8), (15, 11)], fill=dark)
    d.polygon([(19, 12), (18, 8), (17, 11)], fill=dark)
    d.rectangle([14, 14, 14, 14], fill=_hex("#ff5252"))
    d.rectangle([17, 14, 17, 14], fill=_hex("#ff5252"))
    d.rectangle([15, 18, 15, 19], fill=_hex("#ffffff"))
    d.rectangle([17, 18, 17, 19], fill=_hex("#ffffff"))
    for (x, y) in ((6, 24), (24, 26), (16, 27)):
        d.rectangle([x, y, x + 1, y + 1], fill=_hex("#e04848"))
    return outline(im)


ICONS = {"gambler": icon_gambler, "disguise": icon_disguise, "curse": icon_curse, "mirror": icon_mirror, "vampire": icon_vampire}
