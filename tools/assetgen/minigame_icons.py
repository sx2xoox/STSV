"""
The /미니게임 picker's game icons (16x16): textures/<id>.png in the core pack, shown as `icon: stsv:<id>` in a menu socket
next to 볼링's (bowling_icons.py: bowling_icon). The same pixel-art set: shared Canvas (stsv_assets.pixelart), palette
materials, the outline added round the outside. Written by this file only (and build.py).

  circuit_icon     서킷: a red go-kart with its helmeted driver racing left, under a waving checkered flag
  alkkagi_icon     장기알까기: an octagonal wooden 장기알 with a red 王 flicked (motion streaks) at a green one
  abilities_icon   능력자 대전: two crossed glowing blades (violet in front, cyan behind) on gold hilts, a white spark
                   where they cross
                   (not `ability_icon`: the 30 abilities' own icons are ability_icon_<id>)

    python3 minigame_icons.py                  # writes only these three textures
    python3 minigame_icons.py --preview <png>  # + the sheet: the four game icons at 8x, and at 1x / 2x on a socket
"""

import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from stsv_assets.pixelart import Canvas          # noqa: E402
import models.bowling  # noqa: E402,F401          (registers the bowl_ ramps: the kart's red is the red ball's)

REPO = HERE.parent.parent
TEXTURES = REPO / "content" / "stsv" / "textures"
ICONS = {}


def icon(vid):
    def deco(fn):
        ICONS[vid] = fn
        return fn
    return deco


def _paint(c, rows, colours, z):
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), [len(r) for r in rows]
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in colours:
                c.put(x, y, *colours[ch], z=z)


# ── 서킷 ──────────────────────────────────────────────────────────────────────────────────────────────
# the flag (behind): pole | and a 2 px checker of white W / black B, its fly end ragged
FLAG = ["......|WWBBWW...",
        "......|WWBBWWBB.",
        "......|BBWWBBWW.",
        "......|BBWWBBWW.",
        "......|..WWBBWW.",
        "......|.........",
        "......|........."] + ["................"] * 9
# the kart (front), nose to the left: body R (L lit, r shade, d deep), the driver's gold helmet Y / y with its dark visor V,
# tyres K / k with steel hubs H
KART = ["................"] * 5 + [
        "................",
        "........YYY.....",
        ".......YYyyy....",
        "......VVYyyy....",
        "...s..VVyyy.....",
        "..LLLRRRRRRRrr..",
        ".LRRRRRRRRRRrrd.",
        "rRRrrrrrrrrrrdd.",
        ".KKKK.dddd.KKKK.",
        "KkHHkK....KkHHkK",
        ".KKKK......KKKK."]


@icon("circuit_icon")
def circuit():
    c = Canvas()
    c.ink["feather"] = ("iron", 0)
    _paint(c, FLAG, {"|": ("steel", 3), "W": ("feather", 5), "B": ("iron", 1)}, 1)
    _paint(c, KART, {"R": ("bowl_red", 3), "L": ("bowl_red", 4), "r": ("bowl_red", 2), "d": ("bowl_red", 1),
                     "Y": ("gold", 5), "y": ("gold", 3), "V": ("tint", 1), "s": ("steel", 4),
                     "K": ("rubber", 1), "k": ("rubber", 2), "H": ("steel", 4)}, 2)
    return c.render()


# ── 장기알까기 ─────────────────────────────────────────────────────────────────────────────────────────
# an octagonal piece seen a little from above: its face (T lit, W plain, w shaded) on a wooden side band (s, d deep);
# the mark in the piece's colour (M, m shaded)
PIECE_COLOURS = {"o": ("wood", 1), "T": ("hinoki", 5), "W": ("hinoki", 4), "w": ("hinoki", 3), "s": ("wood", 2), "d": ("wood", 1)}
HIT = ["...........TTT..",
       "..........TWWWW.",
       "..........WWMWw.",
       "..........WMMMw.",
       "..........WWMWw.",
       "...........www..",
       "..........sssss.",
       "...........ddd.."] + ["................"] * 8
FLICKED = ["................"] * 6 + [
           "......TTTT......",
           ".....TWWWWW.....",
           "....TWMMMMMW....",
           "....TWWWMWWw....",
           "....WWWMMMWw....",
           "....WWWWMWWw....",
           "....WWMMMMMw....",
           ".....wwwwww.....",
           ".....ssssss.....",
           "......dddd......"]


@icon("alkkagi_icon")
def alkkagi():
    c = Canvas()
    _paint(c, HIT, {**PIECE_COLOURS, "M": ("leaf_dark", 2)}, 1)
    _paint(c, FLICKED, {**PIECE_COLOURS, "M": ("toadstool", 2)}, 2)
    # motion streaks behind the flicked piece
    for x0, x1, y in ((0, 2, 9), (1, 2, 13)):
        c.line(x0, y, x1, y, "feather", 4, z=3)
    return c.render()


# ── 능력자 대전 ────────────────────────────────────────────────────────────────────────────────────────
def _sword(c, flip, z, mat):
    """A sword from its tip at the top to its hilt at the bottom, its blade (`mat`, glowing) along the diagonal;
    flip = mirrored."""
    f = (lambda x: 15 - x) if flip else (lambda x: x)
    for k in range(1, 10):
        c.put(f(k), k, mat, 5 if k < 5 else 4, z=z)              # the lit edge
        c.put(f(k + 1), k, mat, 3, z=z)                          # the shaded edge
    for (x, y) in ((9, 11), (11, 9)):                            # the guard, across the blade
        c.put(f(x), y, "gold", 4, z=z)
    c.put(f(11), 10, "gold", 3, z=z)
    c.put(f(10), 10, "gold", 5, z=z)
    for k in (11, 12):                                           # the grip
        c.put(f(k), k, "leather", 3, z=z)
        c.put(f(k + 1), k, "leather", 2, z=z)
    c.put(f(13), 13, "gold", 5, z=z)                             # the pommel
    c.put(f(14), 14, "gold", 3, z=z)


@icon("abilities_icon")
def abilities():
    c = Canvas()
    _sword(c, True, 1, "spectral")        # the cold cyan blade behind
    _sword(c, False, 2, "magic")          # the violet blade in front
    # the spark where they cross
    c.dots([(7, 7), (8, 7), (7, 6), (7, 8)], "lamp", 5, z=3)
    return c.render()


def write():
    for name, fn in ICONS.items():
        fn().save(TEXTURES / f"{name}.png")
    print(f"icons   {len(ICONS)} (minigame picker): {', '.join(ICONS)}")


def preview(out):
    from PIL import Image
    import bowling_icons
    pics = [("bowling_icon", bowling_icons.ICONS["bowling"]())] + [(n, fn()) for n, fn in ICONS.items()]
    order = ["circuit_icon", "alkkagi_icon", "bowling_icon", "abilities_icon"]
    pics = sorted(pics, key=lambda p: order.index(p[0]))
    S, PAD = 8, 8
    sheet = Image.new("RGBA", (PAD + len(pics) * (16 * S + PAD), 16 * S + 2 * PAD + 60), (34, 30, 36, 255))
    for i, (_n, im) in enumerate(pics):
        sheet.alpha_composite(im.resize((16 * S, 16 * S), Image.NEAREST), (PAD + i * (16 * S + PAD), PAD))

    def socket():
        s = Image.new("RGBA", (20, 20), (14, 12, 18, 255))
        from PIL import ImageDraw
        d = ImageDraw.Draw(s)
        d.rectangle([1, 1, 18, 18], fill=(226, 180, 82))
        d.rectangle([2, 2, 17, 17], fill=(92, 58, 38))
        d.rectangle([3, 3, 16, 16], fill=(226, 210, 176))
        d.rectangle([3, 3, 16, 3], fill=(196, 176, 138))
        d.rectangle([3, 3, 3, 16], fill=(196, 176, 138))
        d.rectangle([4, 16, 16, 16], fill=(240, 228, 200))
        return s
    y = 16 * S + 2 * PAD
    x = PAD
    for scale in (1, 2):
        for _n, im in pics:
            s = socket()
            s.alpha_composite(im, (2, 2))
            s = s.resize((20 * scale, 20 * scale), Image.NEAREST)
            sheet.alpha_composite(s, (x, y))
            x += 20 * scale + 6
        x += 20
    sheet.save(out)
    print(f"preview {out}")


if __name__ == "__main__":
    if "--preview" in sys.argv:
        preview(sys.argv[sys.argv.index("--preview") + 1])
    else:
        write()
