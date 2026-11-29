"""potato (감자): a potato field, and nothing much happens in it.

The plate is a slice of dark soil (stones, furrows): along its top the field's surface with a row of potato sprouts,
along its bottom a row of furrow ridges. A potato lies at each end, drawn with all the care the other banners spend
on crowns and flames: the left one has a face made of its own eyes and no opinion about anything, the right one
has begun to sprout. The joke is how little moves: once a loop the left potato blinks, the right one's sprout
unfurls a leaf, a worm looks out of the soil and goes back, a brimstone on a sprout closes its wings once,
one crumb falls. Most frames are still.

chat_frame: its chat banner (banner_themes/chat.py), timeline "scatter": every part does its one small thing at a
time of its own (the left end blinks, a tile's worm looks out from behind the words, the right end's leaf unfurls)
and is perfectly still for the rest of the two seconds."""
import math, random
from .lib_a import *
from . import chat as C

TITLE, SLUG = "감자밭 주인", "potato"
GEO = dict(side=17, top=13, bot=2)
STATIC = 0

# the potato's skin, from the light on its shoulder down to its outline; soil; leaves; the worm; the butterfly
SKIN = ((116, 74, 44), (160, 112, 62), (200, 154, 88), (228, 190, 120), (250, 226, 164))
SKIN_OUT, EYE, EYE_RIM = (66, 40, 26), (52, 30, 22), (244, 214, 150)
SOIL_HI, SOIL_L, SOIL, SOIL_D, SOIL_DD = (176, 126, 78), (136, 92, 56), (96, 62, 40), (60, 38, 27), (32, 20, 16)
STONE_L, STONE, STONE_D = (118, 108, 100), (84, 76, 72), (52, 46, 46)
LEAF = {"h": (188, 232, 104), "g": (112, 184, 66), "d": (60, 128, 52), "k": (34, 82, 42), "s": (150, 196, 84)}
WORM_L, WORM, WORM_D = (255, 196, 186), (238, 146, 150), (186, 96, 112)
WING = {"w": (255, 238, 150), "v": (236, 190, 84), "o": (240, 140, 60), "k": (48, 40, 44)}

# sprouts on the field (h light, g leaf, d shade, k deep, s stem); the last row stands on the soil
SPROUT_A = ("..h....", ".hgd.hg", "..dghgd", "...gd..", "...s...")
SPROUT_B = (".h.g", "hgsd", ".s..")[0:0] or ("h.g", "gsd", ".s.")
SPROUT_D = ("hg", "s.")                                 # one only just breaking the soil
SPROUT_C = ("h.g", "gsd", ".s.", "hs.", ".sg", ".s.")
# the sprout on the right potato: its right leaf in four states, from a bud at the stem to open
UNFURL = (
    (".hg....", "hggd...", ".dgg...", "...sh..", "...s..."),
    (".hg....", "hggd...", ".dggh..", "...sd..", "...s..."),
    (".hg....", "hggd.h.", ".dgghg.", "...sd..", "...s..."),
    (".hg....", "hggd.hg", ".dgghgd", "...sd..", "...s..."),
)
# a brimstone sitting on a sprout: pale yellow wings, an orange spot on each, a dark body with feelers
FLY_OPEN = ("..k.k..", "ww.k.ww", "wowkwow", ".vvkvv.", ".v.k.v.")
FLY_HALF = ("..k.k..", ".w.k.w.", ".wokow.", "..vkv..", "...k...")
FLY_SHUT = ("..k.k..", "...k...", "..wkw..", "..vkv..", "...k...")


def stamp(P, x, y, rows, pal, base=True):
    """a sprite; x: its middle column, y: its last row (base) or its first"""
    w, h = len(rows[0]), len(rows)
    for r, row in enumerate(rows):
        for k, v in enumerate(row):
            if v != ".":
                P(x - w // 2 + k, (y - h + 1 if base else y) + r, pal[v])


def potato(blobs, seed, specks=5):
    """A potato: {(x, y): colour} about (0, 0). blobs: the lumps it is made of, ellipses (cx, cy, rx, ry); it is
    shaded as the round thing they make, lit from the upper left: a light shoulder, a shadow under its belly, a dark
    rim where it turns away from the light, lenticels."""
    def h(x, y):
        return max(max(0.0, 1 - ((x - a) / rx) ** 2 - ((y - b) / ry) ** 2) ** 0.5 * min(rx, ry) for a, b, rx, ry in blobs)
    x0 = int(min(a - rx for a, b, rx, ry in blobs)) - 1; x1 = int(max(a + rx for a, b, rx, ry in blobs)) + 1
    y0 = int(min(b - ry for a, b, rx, ry in blobs)) - 1; y1 = int(max(b + ry for a, b, rx, ry in blobs)) + 1
    body = {(x, y) for y in range(y0, y1 + 1) for x in range(x0, x1 + 1) if h(x, y) > 0}
    out = {}
    for (x, y) in body:
        nx, ny = h(x - 0.5, y) - h(x + 0.5, y), h(x, y - 0.5) - h(x, y + 0.5)
        s = (-0.52 * nx - 0.64 * ny + 0.56) / math.sqrt(nx * nx + ny * ny + 1)
        tone = 4 if s > 0.86 else 3 if s > 0.66 else 2 if s > 0.36 else 1 if s > 0.08 else 0
        rim = [(a, b) for a, b in DIRS4 if (x + a, y + b) not in body]
        if rim:
            lit = any(a < 0 or b < 0 for a, b in rim) and not any(a > 0 or b > 0 for a, b in rim)
            out[(x, y)] = SKIN[2] if lit else SKIN_OUT
            continue
        out[(x, y)] = SKIN[tone]
    r = random.Random(seed)
    inner = sorted(p for p in body if all((p[0] + a, p[1] + b) in body and (p[0] + 2 * a, p[1] + 2 * b) in body for a, b in DIRS4))
    for _ in range(specks):                                              # lenticels: a tone darker than the skin there
        p = r.choice(inner)
        if out[p] in SKIN[1:]: out[p] = SKIN[SKIN.index(out[p]) - 1]
    return out


def dimple(pix, x, y, wide=1):
    """one of a potato's eyes: a dark dint with the light caught on its lower lip"""
    for k in range(wide):
        if (x + k, y) in pix: pix[(x + k, y)] = EYE
        if (x + k, y + 1) in pix and pix[(x + k, y + 1)] != EYE: pix[(x + k, y + 1)] = EYE_RIM


def crumbs(pix, seed, n):
    """soil still sticking to its underside"""
    r = random.Random(seed)
    low = sorted(p for p in pix if p[1] >= 2 and pix[p] != SKIN_OUT)
    for _ in range(n):
        x, y = r.choice(low)
        pix[(x, y)] = SOIL
        if (x + 1, y) in pix and pix[(x + 1, y)] != SKIN_OUT and r.random() < 0.6: pix[(x + 1, y)] = SOIL_D


def face(pix, big, lid):
    """the left potato's face: two of its eyes and a third, long one under them. lid: 0 open, 1 half shut, 2 shut"""
    if big:                                                              # the chat banner's: eyes of 2 x 2
        for ex in (-6, 1):
            for a in (0, 1):
                top = EYE if lid == 0 else SKIN[1] if lid == 1 else SKIN[2]
                pix[(ex + a, -2)] = top
                pix[(ex + a, -1)] = EYE if lid < 2 else SKIN[1]
                pix[(ex + a, 0)] = EYE_RIM if lid < 2 else EYE
        for a in range(-3, 1): pix[(a, 3)] = EYE; pix[(a, 4)] = EYE_RIM
    else:
        for ex in (-4, 1):
            pix[(ex, -2)] = EYE if lid == 0 else SKIN[3]
            pix[(ex, -1)] = EYE if lid < 2 else SKIN[2]
            pix[(ex, 0)] = EYE_RIM if lid < 2 else EYE
            if lid == 2: pix[(ex + 1, 0)] = EYE
        for a in (-3, -2, -1, 0): pix[(a, 3)] = EYE; pix[(a, 4)] = EYE_RIM


# a potato still in the ground: the same shading in the soil's dark
BURIED = {SKIN_OUT: (22, 13, 11), SKIN[0]: (48, 31, 20), SKIN[1]: (62, 42, 26), SKIN[2]: (80, 57, 34), SKIN[3]: (90, 66, 39), SKIN[4]: (100, 74, 44)}
BIG_L = ((-3.4, -1.3, 6.3, 5.9), (3.9, 1.2, 5.7, 5.3), (0.4, 0.1, 7.6, 5.2), (-6.6, 1.6, 3.2, 3.6))
BIG_R = ((3.2, -1.2, 5.9, 5.3), (-3.8, 1.1, 5.2, 4.5), (0.0, 0.3, 7.0, 4.4), (6.8, 1.4, 2.8, 3.2))
CHAT_L = ((0, 0, 10.2, 7.2), (-4.4, -1.8, 6.2, 5.6), (5.0, 1.8, 5.6, 5.2))
CHAT_R = ((0, 0, 9.2, 5.8), (4.2, -1.2, 5.6, 4.9), (-5.0, 1.2, 4.8, 4.4))


def stone(P, x, y, kind, cap=None):
    """a small stone in the soil: lit on top, dark under"""
    f = (lambda c: C.hush(c, cap)) if cap else (lambda c: c)
    shape = (((0, 0, STONE_L), (1, 0, STONE), (0, 1, STONE), (1, 1, STONE_D)),
             ((0, 0, STONE_L), (1, 0, STONE_L), (2, 0, STONE), (0, 1, STONE), (1, 1, STONE_D), (2, 1, STONE_D)),
             ((0, 0, STONE), (1, 0, STONE_D)))[kind]
    for a, b, c in shape: P(x + a, y + b, f(c))


def worm(P, x, base, h, look, dim=None):
    """a worm standing h pixels out of the soil at row base (two wide: a lit and a shaded side, a ring every third
    pixel); look: its head turned to the right. dim(y): a cap on its brightness in row y, or None"""
    for k in range(h):
        y = base - k
        f = (lambda c, y=y: C.hush(c, dim(y)) if dim and dim(y) else c)
        ring = (h - 1 - k) % 3 == 2
        P(x, y, f(WORM_L if ring or k == h - 1 else WORM)); P(x + 1, y, f(WORM if ring else WORM_D))
    if look and h >= 3:
        y = base - h + 1
        f = (lambda c: C.hush(c, dim(y)) if dim and dim(y) else c)
        P(x + 2, y, f(WORM)); P(x + 1, y, f(WORM_L))


# ------------------------------------------------------------------------------------------------
# The big banner
# ------------------------------------------------------------------------------------------------
BLINK = {5: 1, 6: 2, 7: 2, 8: 1}                                        # frame -> the left potato's lids
LEAF_AT = (3, 3, 3, 3, 3, 3, 3, 3, 3, 2, 1, 0, 0, 1, 2, 2)             # frame -> how far the leaf is open
WORM_AT = {8: (1, 0), 9: (2, 0), 10: (3, 0), 11: (4, 1), 12: (4, 1), 13: (3, 0), 14: (1, 0)}
FLY_AT = (FLY_OPEN,) * 3 + (FLY_HALF,) * 2 + (FLY_SHUT,) * 5 + (FLY_HALF,) * 2 + (FLY_OPEN,) * 4      # resting: its wings close and open, slowly


def frame(G, i):
    im, px = G.canvas()
    P = lambda x, y, c: put(px, G, x, y, c)
    X0, X1, Y0, Y1, MID = G.PX0, G.PX1, G.PY0, G.PY1, G.MID

    def fill(x, y, g):
        xt = (x - X0 - 20) % 32
        ry = y - Y0
        c = lerp((64, 40, 28), (30, 18, 15), g)
        wave = round(1.2 * math.sin(2 * math.pi * (xt + 3) / 16))
        if (ry + wave) % 5 == 4: c = lerp(c, (0, 0, 0), 0.28)            # a furrow's shadow, a darker seam in the soil
        elif (ry + wave) % 5 == 0: c = lerp(c, SOIL, 0.22)
        if C.lattice(xt, ry, 31) > 0.9: c = lerp(c, SOIL_L, 0.3)        # grains
        elif C.lattice(xt, ry, 37) > 0.9: c = lerp(c, (0, 0, 0), 0.3)
        if ry >= 14:                                                     # the ridges along the bottom: a mound every 8
            m = (x - X0) % 8
            top = 14 if 2 <= m <= 5 else 15 if m in (1, 6) else 16
            if ry == top: c = SOIL_L if m < 5 else SOIL
            elif ry > top: c = SOIL if m < 4 else SOIL_D
        return c

    def trim(x, y):
        xt = (x - X0) % 16
        if y == Y0: return SOIL_HI if C.lattice(xt, 0, 5) > 0.35 else SOIL_L
        if y < MID: return SOIL_L if y < MID - 4 else SOIL
        if y == Y1:
            m = (x - X0) % 8
            return SOIL_D if m in (0, 7) else SOIL
        return SOIL if y < MID + 5 else SOIL_D

    def bev(x, y):
        if y == Y0 + 1: return SOIL if C.lattice((x - X0) % 16, 1, 9) > 0.3 else SOIL_D
        if y >= Y1 - 2: return fill(x, y, 1.0)
        return SOIL_D if y < MID else SOIL_DD

    plate(px, G, fill, None, None, bevel=bev, trim=trim)
    # stones in the soil: four to every 32 columns, no two alike in place (the tile is 32 wide), and one in each end
    first = X0 + 20
    for x0 in range(first, X1 - 9, 32):
        for a, b, kind in ((5, 2, 1), (13, 12, 2), (21, 7, 2), (27, 11, 0)):
            if x0 + a + 3 < X1 - 9: stone(P, x0 + a, Y0 + b, kind, cap=0.06)
    stone(P, X0 + 12, Y0 + 3, 2, cap=0.06); stone(P, X1 - 7, Y0 + 11, 2, cap=0.06)

    # the field's surface: what grows in every 32 columns, from the left end's own piece on
    for x0 in range(first, X1 - 9, 32):
        for a, rows in ((3, SPROUT_A), (11, SPROUT_B), (19, SPROUT_D), (27, [r[::-1] for r in SPROUT_A])):
            if x0 + a + 4 < X1 - 9: stamp(P, x0 + a, Y0 - 1, rows, LEAF)
        for a, c in ((7, SOIL_L), (14, SOIL), (15, SOIL_L), (23, SOIL)):  # clods
            if x0 + a < X1 - 9: P(x0 + a, Y0 - 1, c)
    # the left end's own: a clod, a small sprout, and the worm's place
    stamp(P, X0 + 9, Y0 - 1, SPROUT_B, LEAF)
    P(X0 + 12, Y0 - 1, SOIL); P(X0 + 13, Y0 - 1, SOIL_L); P(X0 + 17, Y0 - 1, SOIL_L)
    if i in WORM_AT:
        hgt, look = WORM_AT[i]
        worm(P, X0 + 14, Y0 - 1, hgt, look)
        P(X0 + 16, Y0 - 1, SOIL_L)
    # the right end's own: the tall sprout the butterfly sits on
    sx = X1 - 6                                                          # (all of it within the right end's 10 columns)
    stamp(P, sx, Y0 - 1, SPROUT_C, LEAF)
    P(sx - 2, Y0 - 1, SOIL_L)
    stamp(P, sx, Y0 - 7, FLY_AT[i], WING)

    # the potatoes
    lp = potato(BIG_L, 7)
    for q in ((7, 3), (-7, 2)): dimple(lp, *q)
    crumbs(lp, 3, 5)
    face(lp, False, BLINK.get(i, 0))
    ox, oy = X0 - 5, MID
    for (x, y), c in lp.items(): P(ox + x, oy + y, c)
    for a, b, c in ((-10, 8, SOIL), (-9, 8, SOIL_D), (-12, 7, SOIL_L)): P(ox + a, oy + b, c)

    rp = potato(BIG_R, 12)
    for q in ((-4, -1), (1, 1), (5, -3), (-2, 3), (4, 2)): dimple(rp, *q)
    crumbs(rp, 5, 5)
    ox, oy = X1 + 5, MID + 2
    stamp(P, ox + 4, oy - 6, UNFURL[LEAF_AT[i]], LEAF)
    for (x, y), c in rp.items(): P(ox + x, oy + y, c)
    for a, b, c in ((9, 6, SOIL), (10, 6, SOIL_D)): P(ox + a, oy + b, c)
    if i >= 13:                                                          # one crumb comes off it
        k = i - 13
        P(ox + 11, oy + 1 + 2 * k, SOIL_L if k < 2 else SOIL)
    else:
        P(ox + 10, oy, SOIL_L)

    # the gem: a very small potato
    for r, row in enumerate((".34.", "3432", "2e21", ".11.")):
        for k, v in enumerate(row):
            if v != ".": gem_put(px, G, G.DIV - 2 + k, MID - 2 + r, EYE if v == "e" else SKIN[int(v)])
    texts(px, G, i)
    return im


# ------------------------------------------------------------------------------------------------
# The chat banner: the same field, one chat line high. Row 1 is the field's surface (a lit crust), row 0 the air
# over it with what grows there; rows 2 .. 15 are soil, dark for the words (strata, stones, a root under every
# sprout, one potato still in the ground in every tile); rows 16 and 17 are the furrow ridges, a mound to every
# 8 columns. A potato as high as the line lies at each end.
# Scattered: a part is still for most of two seconds, then has its 0.6 s: the left potato shuts its eyes and opens
# them again; in a tile a worm comes up between two ridges, behind the words, looks right and goes back down; the
# right potato's sprout opens its leaf and folds it away again.
# ------------------------------------------------------------------------------------------------
# what grows on the surface, per cell of 16 columns (four cells to a tile): (column, sprite)
# (a sprite's last row is row 2, the words' first: the stem going down, dark; one sprout to a cell, every other
# one only just breaking the soil)
C_SPROUT = ("hg.hg", ".dsd.", "..k.."), (".hg", ".s.", ".k."), ("h...g", ".gsd.", "..k.."), ("gh.", ".s.", ".k.")
C_GROW = (((6, 0),), ((10, 1),), ((4, 2),), ((12, 3),))
C_CLOD = ((12, 13), (3, 4), (10, 11, 12), (5, 6))                       # where the crust is a row higher
C_STONE = ((6, 5, 1), (20, 11, 0), (30, 4, 2), (43, 8, 1), (52, 13, 0), (58, 5, 2), (13, 12, 2))
C_LIDS = (0, 1, 2, 2, 2, 2, 2, 2, 1, 0, 0, 0)                           # the blink, by step
C_LEAF = (3, 3, 2, 1, 0, 0, 0, 0, 1, 2, 3, 3)                           # the leaf, by step: away and out again
C_WORM = ((1, 0), (2, 0), (4, 0), (5, 0), (5, 1), (5, 1), (5, 1), (5, 0), (4, 0), (3, 0), (2, 0), (1, 0))
WORM_COL = 36                                                           # the worm's column in the tile (a valley between two ridges)


def chat_geo(Geo):
    return Geo(TITLE, tile=C.TILE, flow=C.FLOW, pointed=False, scatter=True, grow=16)


def chat_frame(G, i):
    im, px = G.canvas()
    P = lambda x, y, c: C.put(px, G, x, y, c)
    step = i - C.CALM                                                    # < 0: the idle plate (its four frames are one picture)
    Y0 = G.PY0

    def cell(x):
        """(column in its tile, cell of 16, column in the cell); the right end starts a cell of its own, the left
        end is one"""
        p = x - G.TILE0 if G.TILE0 <= x < G.R0 else x - G.R0 + 128 if x >= G.R0 else x - G.PX0 + 192
        return p % 64 if p < 64 or x < G.R0 and x >= G.TILE0 else p, (p // 16) % 4, p % 16

    for (x, y) in G.inside:
        xt, kind, col = cell(x)
        xt %= 64
        ry = y - Y0
        clod = col in C_CLOD[kind]
        if ry == 0:
            if not clod: continue                                        # air over the field
            c = SOIL_HI
        elif ry == 1:
            n = C.lattice(xt, 1, 3)
            c = SOIL_L if clod else SOIL_HI if n > 0.3 else SOIL_L
        elif ry >= 16:
            m = col % 8
            if ry == 16:
                c = SOIL_D if m in (0, 7) else SOIL_L if m < 4 else SOIL
                if m in (0, 7): c = C.hush(SOIL_DD, 0.03)
            else:
                c = SOIL_DD if m in (0, 7) else SOIL if m < 5 else SOIL_D
        else:
            g = (ry - 2) / 13
            c = C.lerp((62, 38, 26), (28, 17, 14), g ** 0.8)
            if ry == 2: c = C.lerp(c, SOIL, 0.45)                        # the topsoil under the crust
            wave = round(1.3 * math.sin(2 * math.pi * (xt + 5) / 32) + 0.7 * math.sin(2 * math.pi * xt / 16))
            band = (ry + wave) % 5
            if band == 4: c = C.lerp(c, (0, 0, 0), 0.16)                 # the seams between strata
            elif band == 0: c = C.lerp(c, SOIL, 0.1)
            n = C.lattice(xt, ry, 11)
            if n > 0.95: c = C.lerp(c, SOIL_L, 0.25)
            elif n < 0.06: c = C.lerp(c, (0, 0, 0), 0.3)
            c = C.hush(c, 0.045)
        px[x, y] = tuple(c) + (255,)

    hushed = lambda cap: (lambda x, y, c: P(x, y, C.hush(c, cap) if C.words_row(G, y) else c))
    # per cell: what grows, and a root under it
    cells = [(x0, ((x0 - G.TILE0) // 16) % 4) for x0 in range(G.TILE0, G.R0 - 15, 16)] + [(G.R0, 0), (G.PX0, 3)]
    for x0, kind in cells:
        for col, s in C_GROW[kind]:
            if x0 == G.PX0 and col < 5: continue                         # the left potato lies there
            if x0 == G.R0 and col > 11: continue
            rows = C_SPROUT[s]
            stamp(hushed(0.07), x0 + col, Y0 + 2, rows, LEAF)
            for a in (-1, 1):                                            # the crust parts round the stem
                if len(rows[0]) == 5 and rows[1][2 + a] == "d": continue
                P(x0 + col + a, Y0 + 1, SOIL)
            r = random.Random(kind * 16 + col)
            x = x0 + col
            for d in range(3, 3 + r.randint(2, 4)):                      # the root: a pale thread, dark enough for the words
                P(x, Y0 + d, C.hush((150, 120, 84), 0.07 if d < 4 else 0.055))
                if r.random() < 0.4: x += r.choice((-1, 1))
    # stones, and a potato still in the ground, in every tile
    tiles = list(range(G.TILE0, G.R0 - 15, 64))
    for t0 in tiles:
        for a, b, kind in C_STONE:
            if t0 + a + 3 < G.R0: stone(P, t0 + a, Y0 + b, kind, cap=0.075)
        if t0 + 56 < G.R0:
            for r, row in enumerate(("..2332..", ".234432.", "12e33e21", "01222110", ".001100.")):
                for k, v in enumerate(row):
                    if v != ".": P(t0 + 44 + k, Y0 + 7 + r, (26, 15, 12) if v == "e" else BURIED[SKIN[int(v)]])
    # the worm: every tile's own, in the valley between two ridges
    if step >= 0:
        hgt, look = C_WORM[step]
        for t0 in tiles:
            if t0 + WORM_COL + 12 > G.R0: continue
            worm(P, t0 + WORM_COL + 3, Y0 + 16, hgt, look, dim=lambda y: 0.13 if y < Y0 + 16 else None)
            if 2 <= step <= 9: P(t0 + WORM_COL + 2, Y0 + 16, SOIL_HI)    # the crumb it pushed up

    # the left end: the potato with the face
    lp = potato(CHAT_L, 7, specks=7)
    for q in ((-8, 2), (7, 0), (6, 5), (-2, -6), (3, -4)): dimple(lp, *q)
    crumbs(lp, 3, 7)
    face(lp, True, C_LIDS[step] if step >= 0 else 0)
    ox, oy = G.PX0 - 9, Y0 + 9
    for (x, y), c in lp.items():
        if 0 <= oy + y <= 17: P(ox + x, oy + y, c)
    for a, b, c in ((-11, 8, SOIL), (-10, 8, SOIL_L), (-12, 7, SOIL_D), (-13, 8, SOIL_D), (9, 8, SOIL_L)):
        P(ox + a, oy + b, c)

    # the right end: the potato that sprouts
    rp = potato(CHAT_R, 12, specks=6)
    for q in ((-5, 0), (1, 1), (6, -3), (-2, 3), (5, 2), (-1, -3)): dimple(rp, *q)
    crumbs(rp, 5, 6)
    ox, oy = G.PX1 + 9, Y0 + 11
    stamp(P, ox + 5, oy - 6, UNFURL[C_LEAF[step] if step >= 0 else 3], LEAF)
    for (x, y), c in rp.items():
        if 0 <= oy + y <= 17: P(ox + x, oy + y, c)
    for a, b, c in ((10, 6, SOIL), (11, 6, SOIL_L), (12, 6, SOIL_D), (-9, 6, SOIL_D)):
        P(ox + a, oy + b, c)

    # the gem: a tiny potato
    gp = {}
    for r, row in enumerate(("..333..", ".34432.", "344e321", "33e3221", ".22211.", "..110..")):
        for k, v in enumerate(row):
            if v != ".": gp[(G.DIV - 3 + k, G.MID - 3 + r)] = EYE if v == "e" else SKIN[int(v)]
    C.gem_pixels(px, gp)
    return im
