"""duck: a duck family on a night pond. The plate is the pond (deep navy, darker low down) and its top edge the
water's surface: a white mother duck and four yellow ducklings swim along it in a line, bobbing, each with a wake.
The last duckling stops to stare at a firefly, drifts back with the water, notices, and paddles frantically to
catch up. Cattails stand at both ends; a lily pad with a lotus and a frog lies at the left, a reed nest with eggs
at the right; the moon's reflection glitters under the family.

Cut it with centre=36 (the family is the centre ornament) and tile=16.

chat_frame: its chat banner (banner_themes/chat.py), drawn for one chat line, a gust."""
import math, random
from .lib_a import *
from . import chat as C

TITLE, SLUG = "연못의 오리 가족", "duck"
GEO = dict(side=14, top=20, bot=3)
STATIC = 0

INK = (8, 12, 30)                                   # the outline of what stands over the water
# the mother: a white duck                           # the ducklings: yellow down
D_PAL = {"W": (252, 252, 246), "H": (255, 255, 255), "G": (214, 222, 236), "s": (168, 184, 214), "T": (236, 240, 248),
         "K": (30, 20, 16), "O": (255, 150, 30), "o": (222, 100, 20),
         "Y": (255, 220, 70), "h": (255, 244, 156), "y": (240, 180, 44), "a": (204, 132, 30), "w": (255, 236, 120),
         "d": (170, 220, 250), "!": (255, 250, 200)}
MOTHER = ("......HW...",
          ".....HWWW..",
          ".....WWKWOO",
          ".....WWWWo.",
          "T....HWW...",
          "TW..HWWWs..",
          ".WWWGGGWWs.",
          ".sWWWGGWss.",
          "..sssssss..")
DUCKLING = ("..hYY.",
            "..YYKO",
            "y.YYY.",
            "yYYYa.",
            ".aaaa.")
DUCKLING_LOOK = ("..hYYO",                         # its bill up: it watches the firefly
                 "..YKY.",
                 "y.YYY.",
                 "yYYYa.",
                 ".aaaa.")
DUCKLING_RUN = (("w...hYY.",                       # wings up, neck out
                 ".w..YYKO",
                 "..yYYYY.",
                 "..YYYa..",
                 "...aaa.."),
                ("....hYY.",                       # wings down
                 "....YYKO",
                 ".wyYYYY.",
                 "w.YYYa..",
                 "...aaa.."))
# the reeds
R_L, R_M, R_D, R_K = (150, 200, 96), (84, 142, 70), (40, 86, 56), (20, 46, 44)
CAT_L, CAT, CAT_D, CAT_TIP = (190, 128, 72), (132, 80, 46), (76, 42, 30), (214, 204, 140)
# the lily pad, the lotus, the frog
PAD_L, PAD, PAD_D = (120, 196, 110), (62, 150, 84), (28, 92, 66)
LOT_W, LOT_L, LOT, LOT_D, LOT_K, LOT_Y = (255, 240, 246), (255, 196, 220), (246, 140, 184), (206, 84, 140), (132, 40, 96), (255, 226, 120)
F_PAL = {"G": (168, 220, 56), "g": (224, 248, 116), "d": (84, 150, 44), "L": (252, 246, 176), "W": (255, 255, 240),
         "K": (16, 20, 12), "k": (30, 86, 44)}
STRAW_L, STRAW, STRAW_D, STRAW_K = (236, 206, 130), (190, 148, 80), (126, 88, 50), (70, 44, 30)
EGG_L, EGG, EGG_D = (255, 252, 240), (232, 224, 204), (176, 168, 160)
FLY, FLY_GLOW = (240, 255, 150), (170, 230, 60)
WATER_T, WATER_B = (22, 44, 94), (6, 12, 34)
FOAM, FOAM_M = (232, 248, 255), (130, 190, 236)


def sprite(px, G, rows, pal, x0, y0, outline=INK, over=False):
    """a sprite from rows of letters, with a dark outline round it (over: also over what is drawn already)"""
    pts = {(x0 + c, y0 + r): pal[v] for r, row in enumerate(rows) for c, v in enumerate(row) if v != "."}
    if outline:
        for (x, y) in pts:
            for a, b in DIRS4:
                if (x + a, y + b) not in pts and (over or empty(px, G, x + a, y + b)):
                    put(px, G, x + a, y + b, outline)
    for (x, y), c in pts.items():
        put(px, G, x, y, c)


def cattail(px, G, bx, by, tx, ty, head=5, front=False):
    """a cattail from its foot (bx, by) to its top (tx, ty): a stem, a brown head with a lit side, a pale spike"""
    pts = line(bx, by, tx, ty + head)
    for (x, y) in pts:
        put(px, G, x, y, R_D if front else R_K)
    hx = pts[-1][0]
    put(px, G, hx, ty - 1, CAT_TIP); put(px, G, hx, ty - 2, CAT_TIP)
    for k in range(head):
        put(px, G, hx, ty + k, CAT_L if 0 < k < head - 1 else CAT)
        put(px, G, hx + 1, ty + k, CAT if k < head - 1 else CAT_D)
        if 0 < k < head - 1 and empty(px, G, hx - 1, ty + k): put(px, G, hx - 1, ty + k, CAT_D)
    put(px, G, hx + 1, ty, CAT_D)


def blade(px, G, bx, by, tx, ty, bend, col=R_M, tip=R_L):
    """a reed's leaf: a curve from its foot to its tip, bent sideways by bend, lighter towards the tip"""
    last = None
    n = int(abs(by - ty) + abs(bx - tx)) + 2
    for k in range(n + 1):
        u = k / n
        x = bx + (tx - bx) * u + bend * math.sin(math.pi * u) * (1 - 0.3 * u)
        y = by + (ty - by) * u
        q = (int(round(x)), int(round(y)))
        if q != last:
            put(px, G, q[0], q[1], lerp(col, tip, (u - 0.55) / 0.4) if u > 0.55 else lerp(R_D, col, u / 0.4))
            last = q


LOTUS = ("...W...",
         "..WLW..",
         "L.WLL.L",
         "MLLMLLM",
         "DMLYLMD",
         ".DMDMD.")
LOTUS_PAL = {"W": LOT_W, "L": LOT_L, "M": LOT, "D": LOT_D, "Y": LOT_Y}
FROG = (("..gGg.", ".GGWKG", "gGGLLL", "GGdLLL", "dG.dG."), ("..gGg.", ".GGkkG", "gGGLLL", "GGdLLL", "dG.dG."))
NEST = ("....EE...EE...EE..",
        "...EeeE.EeeE.EeeE.",
        "l..EeeD.EeeD.EeeD.",
        ".lSEedSlEedlSEedSl",
        "lSlSLSlSLSlSLSlSlS",
        ".SsSsSSsSsSSsSsSs.",
        ".sSskSsSksSsSksSs.",
        "..ssksskssksskss..")
NEST_PAL = {"E": EGG_L, "e": EGG, "D": EGG_D, "d": EGG_D, "l": (255, 236, 170), "L": STRAW_L, "S": STRAW, "s": STRAW_D, "k": STRAW_K}


def frame(G, i):
    t = 2 * math.pi * i / N
    im, px = G.canvas()
    X0, X1, Y0, Y1, CX = G.PX0, G.PX1, G.PY0, G.PY1, G.CX
    sway = lambda k: int(round(0.9 * math.sin(t + k)))

    # ---- the reeds behind the plate's ends
    for side, k0 in ((-1, 0), (1, 3)):
        e = X0 if side < 0 else X1
        blade(px, G, e + side * -3, Y0 + 2, e + side * 5 + sway(k0), Y0 - 10, -2 * side, R_D, R_M)
        blade(px, G, e + side * -6, Y0 + 2, e + side * -10 + sway(k0 + 1), Y0 - 13, 1.5 * side, R_K, R_D)
        cattail(px, G, e + side * -1, Y0 + 3, e + side * 0 + sway(k0 + 2), Y0 - 17, 5)
        cattail(px, G, e + side * -4, Y0 + 3, e + side * -6 + sway(k0 + 1), Y0 - 12, 4)
        blade(px, G, e + side * 1, Y0 + 3, e + side * 8 + sway(k0 + 2), Y0 - 5, -1.5 * side, R_K, R_D)

    # ---- the family (behind the plate's top edge, so a duck that bobs down sinks a row into the water)
    lag = (0, 1, 2, 3, 4, 5, 6, 7, 8, 8, 8, 6, 5, 3, 2, 1)[i]
    ducks = []                                                      # (sprite, x of its left column, height, bob)
    mx = CX + 17
    bob = lambda k: 1 if ((i + 3 * k) // 4) % 2 else 0
    ducks.append((MOTHER, mx, 0))
    for k in range(3):
        ducks.append((DUCKLING, CX + 9 - 8 * k, k + 1))
    lx = CX - 15 - lag
    run = i >= 10
    wakes = [(mx + 1, 4), (CX + 9, 2), (CX + 1, 2), (CX - 7, 2)]
    for rows, x, k in ducks:
        sprite(px, G, rows, D_PAL, x, Y0 - len(rows) + bob(k), INK)
    if run:
        rows = DUCKLING_RUN[i % 2]
        sprite(px, G, rows, D_PAL, lx - 2, Y0 - 5 + (i % 2), INK)
        for a, b in (((-4, -2), (-6, -4)) if i % 2 else ((-5, -3), (-3, -1), (-7, -1))):   # the water it kicks up
            put(px, G, lx + a, Y0 + b, D_PAL["d"])
        put(px, G, lx + 5, Y0 - 7 - (i % 2), D_PAL["d"])                                   # a drop of sweat
    else:
        sprite(px, G, DUCKLING_LOOK if i < 8 else DUCKLING, D_PAL, lx, Y0 - 5 + (bob(4) if i < 8 else 0), INK)
        if i in (8, 9):                                                                    # it notices
            for b in (-10, -9, -8, -6): put(px, G, lx + 3, Y0 + b, D_PAL["!"])
            for b in (-11, -7, -5): put(px, G, lx + 3, Y0 + b, INK)
            for b in (-10, -9, -8, -6):
                put(px, G, lx + 2, Y0 + b, INK); put(px, G, lx + 4, Y0 + b, INK)
    wakes.append((lx + (-1 if run else 0), 4 if run else 1))
    # the firefly it watches: it hovers over the duckling, then is off
    hx, hy = CX - 9, Y0 - 9
    if i < 8: fx, fy = lx + 6 + (0, 0, 1, 1, 1, 0, 0, 0)[i], Y0 - 9 - (0, 1, 1, 0, 0, 0, 1, 1)[i]
    elif i < 12: fx, fy = lx + 6 - 2 * (i - 7), Y0 - 10 - (i - 7)
    else: fx, fy = hx + 2 * (16 - i), hy - (16 - i)                      # and comes back for more
    put(px, G, fx, fy, FLY)
    if i % 4 < 3 and i not in (11, 12):
        for a, b in DIRS4:
            if empty(px, G, fx + a, fy + b): put(px, G, fx + a, fy + b, FLY_GLOW, 120)

    # ---- the plate: the pond
    moon = CX - 1

    def fill(x, y, g):
        c = lerp(WATER_T, WATER_B, g ** 0.8)
        r = y - Y0
        k = (x + i * (1 if r % 2 else 2) // 1 + r * 5) % 16
        if r in (3, 6, 9, 12, 14) and k < (5, 3, 4, 3, 5)[(r // 3) % 5]:
            c = lerp(c, (64, 116, 180), 0.30)                           # long ripples, drifting back
        # the moon's reflection: a path of glints, wider low down, shimmering
        return C.hush(c, 0.05 if 2 < r < 14 else 0.4)

    def moonlight(x, y):
        """the moon's reflection low in the pond: bars of pale light, wider towards the near edge, that shimmer"""
        r = y - Y0
        if r not in (12, 14, 16): return 0.0
        w = {12: 1.0, 14: 2.5, 16: 4.5}[r]
        d = abs(x - moon - (1, 0, -1, 0, 1, 1, 0, -1)[(i // 2 + r * 3) % 8])
        return 0.0 if d > w else (1.0 if d < w - 1 else 0.6) * {12: 0.45, 14: 0.8, 16: 1.0}[r]

    def trim(x, y):
        if y == Y0:
            k = (x + i) % 16
            return FOAM if k in (0, 1) else FOAM_M if k in (2, 8, 9) else (92, 150, 210)
        if y == Y1:
            return lerp((58, 104, 170) if (x + i) % 16 in (4, 5, 6, 12) else (30, 58, 116), (255, 244, 190), moonlight(x, y))
        return (70, 122, 186) if y < G.MID else (36, 66, 126)

    def bev(x, y):
        if y == Y0 + 1:
            return (64, 118, 184) if (x + i + 5) % 16 < 6 else (34, 70, 136)
        if y == Y1 - 1:
            return lerp((16, 32, 76), (236, 226, 176), 0.8 * moonlight(x, y))
        return (30, 60, 122) if y < G.MID else (14, 28, 68)

    plate(px, G, lambda x, y, g: C.hush(lerp(fill(x, y, g), (236, 226, 176), 0.7 * moonlight(x, y)), 0.09 if y - Y0 < 13 else 0.6),
          None, None, bevel=bev, trim=trim)
    for a in range(-2, 3):                                              # and its last glint on the rings under the plate
        put(px, G, moon + a + (i // 4) % 2, Y1 + 2, (226, 216, 170), 230 if abs(a) < 2 else 150)
    # the wakes: foam at each stern on the surface, and a V opening behind it under the surface
    for x, n in wakes:
        put(px, G, x, Y0, FOAM); put(px, G, x - 1, Y0, FOAM)
        for k in range(1, n + 1):
            put(px, G, x - 1 - 2 * k + (i % 2), Y0 + 1, FOAM_M if k < n else (84, 140, 200))
        if n >= 4: put(px, G, x - 4 - (i % 2), Y0 + 2, (84, 140, 200))
    # rings on the water under the plate: ripples drifting back
    for x in range(X0 + 7, X1 - 6):
        k = (x + i) % 16
        if k in (2, 3, 4): put(px, G, x, Y1 + 1, (60, 110, 180), 200)
        if k in (10, 11): put(px, G, x, Y1 + 1, (40, 80, 150), 150)

    # ---- the left end: a lily pad on the water with a lotus, and the frog on it
    for x in range(X0 - 7, X0 + 10):
        d = (x - (X0 + 1)) / 8.5
        if abs(d) > 1: continue
        put(px, G, x, Y0, PAD_D)
        if abs(d) < 0.92: put(px, G, x, Y0 - 1, PAD_L if x % 5 == 1 else PAD)
        elif empty(px, G, x, Y0 - 1): put(px, G, x, Y0 - 1, INK)
        if x < X0 + 6: put(px, G, x, Y0 + 1, INK)
    put(px, G, X0 + 1, Y0 - 1, PAD_D)                                   # the pad's notch
    sprite(px, G, LOTUS, LOTUS_PAL, X0 + 3, Y0 - 7, INK, over=True)
    blink = i in (5, 6)
    sprite(px, G, FROG[blink], F_PAL, X0 - 6, Y0 - 6, INK, over=True)
    if i in (12, 13): put(px, G, X0 - 1, Y0 - 3, F_PAL["W"])            # its throat swells

    # ---- the right end: a nest of reeds on the water, three eggs in it
    sprite(px, G, NEST, NEST_PAL, X1 - 9, Y0 - 7, INK, over=True)
    # a firefly over each end, glowing now and then
    for fx, fy, off in ((X0 + 2, Y0 - 14, 3), (X1 + 5, Y0 - 9, 11)):
        ph = (i + off) % N
        if ph < 7:
            put(px, G, fx + (ph // 3), fy - (ph // 4), FLY if 1 <= ph <= 5 else FLY_GLOW)

    # ---- the gem: a duckling's head (recorded in the gem pass: it becomes a glyph of its own)
    cx, cy = G.DIV, G.MID
    for r, row in enumerate((".hYY.", "hYYKO", "YYYYo", ".aaa.")):
        for c, v in enumerate(row):
            if v != ".": gem_put(px, G, cx - 2 + c, cy - 2 + r, D_PAL[v])
    texts(px, G, i, None, None, None)
    return im


# ------------------------------------------------------------------------------------------------
# The chat banner: the pond at night, in one chat line, and the ducks live in it. A bar of deep navy water, darker
# low down. Reeds stand in it far off: dark stems that rise to the bar's top, where their tips and the heads of
# the cattails are lit (the top edge). The bottom edge is the water's near surface: a moonlit line with ripples
# drifting along it over a scalloped row. Off the left end the mother duck sits on a lily pad before a lotus, and
# a frog faces her from a small pad at the bar's start; the right end is a nest woven of reeds with three eggs.
# In every tile a duckling floats beside a lily leaf (its belly bright on the waterline, the rest of it a dim
# shape behind the words).
# Scattered: while a part idles only its ripples drift and a cattail sways. Then, each part at a time of its own:
#   * the left end: a fly comes down, the frog's tongue takes it from under the mother's bill, the frog gulps, she
#     quacks;
#   * a tile: a duckling comes up out of the water in a ring of foam, shakes its head (drops fly), looks left and
#     right and dives, tail up, rings spreading; the floating duckling paddles off, bumps into the lily leaf,
#     turns round and paddles home; a ring spreads where a fish rose;
#   * the right end: the middle egg wobbles, a duckling looks out of it with the shell on its head, and is gone.
# What of a duck stands on the words' rows is dim (CHAT_DIM); bright are the two rows of the waterline and the ends.
# ------------------------------------------------------------------------------------------------
CHAT_DIM = 0.13                                     # how bright a duck may be on the words' rows: a dim shape there
C_MOTHER = (("........HWW....",
             ".......HWWWW...",
             ".......WWWKWOOO",
             ".......WWWWWOo.",
             ".......HWWW....",
             "T......HWWW....",
             "TT...HHWWWWs...",
             "TWWWWWGGGWWWs..",
             ".WWWWGGGGGWWs..",
             ".sWWWWGGGWWss..",
             "..sssssssss...."),
            ("........HWW....",                    # her bill open: she quacks
             ".......HWWWWOOO",
             ".......WWWKWO..",
             ".......WWWWWr..",
             ".......HWWW.oo.",
             "T......HWWW....",
             "TT...HHWWWWs...",
             "TWWWWWGGGWWWs..",
             ".WWWWGGGGGWWs..",
             ".sWWWWGGGWWss..",
             "..sssssssss...."))
C_DUCK = ("....hYYY...",                           # a duckling on the water: its last two rows are the waterline's
          "...hYYYYY..",
          "...YYYYKYOO",
          "...YYYYYYo.",
          "y...YYYY...",
          "yyYYYYYY...",
          "hhYwwYYYa..",
          ".YYYYYYa...")
C_DIVE = ("...y...",                                # its tail up, its feet kicking
          "..yYy..",
          ".OyYyO.",
          ".YYYYY.",
          "YhYYYYa",
          "YYYYYYa")
C_POP = ((5, 0), (2, 0), (0, 0), (0, -1), (0, 1), (0, 0), (0, 0), (0, 0))   # the diver, steps 1 .. 8: how deep it still is, its head's shake
C_POP_FLIP = (6, 7)                                 # the steps it looks left
C_SWIM = ((2, 0), (4, 0), (6, 0), (8, 0), (7, 0), (7, 1), (5, 1), (3, 1), (1, 1), (0, 1), (0, 1), (0, 0))   # the paddler: columns from home, turned round
# the reeds of a tile: (column, kind, row of its tip, row its stem is lost in the water); kind 0 and 1 a blade,
# 2 a cattail
CHAT_REEDS = ((5, 2, 0, 12), (9, 1, 2, 8), (18, 1, 2, 7), (21, 0, 2, 10), (29, 2, 0, 11), (33, 0, 2, 8),
              (44, 0, 2, 7), (47, 1, 2, 10), (53, 2, 0, 12), (58, 1, 2, 9))
C_FROG = (("..gGGg....", ".GKWWGg...", ".GKKWGGg..", "LGGGGGGGg.", ".LLLGGGGGg", "..LLGGGdGG", "..GGd.GddG", ".GGGddGGGd"),
          ("..gGGg....", ".GGGGGg...", ".GkkkGGg..", "LGGGGGGGg.", ".LLLGGGGGg", "..LLGGGdGG", "..GGd.GddG", ".GGGddGGGd"),
          ("..gGGg....", ".GGGGGg...", ".GkkkGGg..", "LLGGGGGGg.", "LLLLGGGGGg", ".LLLGGGdGG", "..GGd.GddG", ".GGGddGGGd"))   # open, shut, gulping
CHAT_HEAD = (".hYY..", "hYYYY.", "YYYKOO", "YYYYo.")
CHAT_GEM = (".......", "..hYY..", ".hYYYY.", ".YYYKOO", ".YYYYOo", ".yYYYa.", "..aaa..")
C_EGG = (".LL.", "LLEE", "LEED", "LEED")
TONGUE = (255, 120, 150)


def chat_geo(Geo):
    # scattered: every part has its own event at a time of its own; the plate grows by cells of 16 columns, so a
    # slice of the tile ends between what floats in it (the diver's cell, the fish's, the paddler's, the leaf's)
    return Geo(TITLE, tile=C.TILE, flow=C.FLOW, pointed=False, scatter=True, grow=16)


def _petal(px, G, bx, by, ang, L, W, light, mid, dark, rim=None):
    """a lotus petal from its foot (bx, by), pointing at ang (degrees, 0 = up, positive to the right): a pointed
    lens, pale on its left, deeper on its right and at its foot"""
    a = math.radians(ang)
    dx, dy = math.sin(a), -math.cos(a)
    pts = {}
    for y in range(int(by - L - 2), int(by + 3)):
        for x in range(int(bx - L - 2), int(bx + L + 3)):
            u = (x + 0.5 - bx) * dx + (y + 0.5 - by) * dy
            v = (x + 0.5 - bx) * dy * -1 + (y + 0.5 - by) * dx
            if not 0 <= u <= L: continue
            half = W / 2 * math.sin(math.pi * (u / L) ** 0.8) ** 0.8
            if abs(v) <= half: pts[(x, y)] = (u / L, v / max(0.5, half))
    for (x, y), (u, v) in pts.items():
        edge = any((x + p, y + q) not in pts for p, q in DIRS4)
        c = light if v < -0.1 else mid
        if u > 0.72: c = lerp(c, LOT_W, 0.7)
        if u < 0.3: c = lerp(c, dark, 0.6)
        if edge and v > 0.2: c = dark
        if edge and rim and v <= 0.2 and u < 0.7: c = rim
        C.put(px, G, x, y, c)


def chat_frame(G, i):
    im, px = G.canvas()
    step = i - C.CALM                                                    # < 0: an idle frame; else the step of the part's event
    idle = i % C.CALM                                                    # the ripples and the reeds go round every four frames
    Y0 = G.PY0

    def phase(x):
        return (x - G.TILE0) % 64 if x < G.R0 else 100 + x - G.R0

    reeds = {}
    for col, kind, top, foot in CHAT_REEDS:
        reeds[col] = (kind, top, foot)

    def water(x, y):
        g = (y - 2) / 13
        c = lerp((17, 36, 84), (5, 10, 32), max(0.0, min(1.0, g)) ** 0.8)
        n = C.noise((x - G.TILE0) % 64, y, 8, 2, 64, 18, 77)
        if y in (5, 8, 11, 13, 15) and n > 0.6:
            c = lerp(c, (50, 96, 160), 0.5 * (n - 0.6) / 0.4)
        return c

    for (x, y) in G.inside:
        p = phase(x)
        ph = (p + 2 * idle) % 8                                          # ripples drift, two columns a frame
        if y == 0 or y == 1:
            # the reed bed's top: a fringe of leaves, their tips lit by the moon, ragged against the sky
            n = C.noise(p % 64 if p < 100 else p + 7, 0, 2, 4, 64, 16, 31)
            n2 = C.noise(p % 64 if p < 100 else p + 7, 0, 5, 4, 60, 16, 37)
            if y == 0:
                if n < 0.42: continue
                c = R_L if n > 0.7 else R_M
            else:
                c = lerp(R_D, R_M, 0.9 * n2) if n < 0.42 else R_D if n < 0.6 else lerp(R_D, R_K, 0.5)
        elif y == 2:
            c = C.hush(lerp((16, 44, 52), water(x, y), 0.4 * C.noise(p % 64 if p < 100 else p + 7, 0, 2, 4, 64, 16, 41)), 0.045)
        elif y == 16:
            c = (150, 206, 240) if ph in (0, 1, 2) else (70, 126, 190) if ph in (3, 7) else (44, 88, 156)
        elif y == 17:
            if ph in (0, 1): continue                                    # the scallops of the bottom edge
            c = (30, 62, 124) if ph in (2, 7) else (20, 42, 96)
        else:
            c = C.hush(water(x, y), 0.045)
            if y == 15: c = lerp(c, (40, 84, 150), 0.25 if ph in (4, 5, 6) else 0.0)
        if c is not None:
            px[x, y] = tuple(c) + (255,)

    # the reeds far off: stems lost in the dark water, tips and cattail heads lit at the bar's top
    def reed(x0, kind, top, foot):
        for y in range(top, foot + 1):
            f = (y - top) / max(1, foot - top)
            x = x0 + (1 if y == top and kind == 2 and idle >= 2 and (x0 // 8) % 2 else 0)   # a cattail's tip sways
            if not G.PX0 <= x <= G.PX1: continue
            if kind == 2:
                if y == top: c = CAT_TIP
                elif y <= top + 4:
                    c = CAT_L if y < top + 4 else CAT
                    cc = CAT if y > top + 1 else CAT_D
                    if y >= 2: c, cc = C.hush(c, 0.085), C.hush(cc, 0.06)
                    if x + 1 <= G.PX1: C.put(px, G, x + 1, y, cc)
                else:
                    c = lerp((34, 78, 62), water(x, y), f ** 1.5)
            else:
                c = (R_L, R_M)[y - top] if y <= top + 1 and y < 2 else lerp((44, 96, 66), water(x, y), f ** 1.2)
            if y >= 2 and not (kind == 2 and y <= top + 4): c = C.hush(c, 0.055)
            C.put(px, G, x, y, c)

    for x0 in range(G.TILE0 - 64, G.R0, 64):
        for col, kind, top, foot in CHAT_REEDS:
            x = x0 + col
            if G.PX0 + 12 <= x < G.R0 - 2: reed(x, kind, top, foot)

    D = dict(D_PAL, r=(200, 50, 60))

    def stamp(rows, x0, base, flip=False, dim=True, lo=0, hi=G.W - 1, sink=0, shake=0, pal=D):
        """a sprite standing on row base (sink: so many rows under it, cut off by the water; shake: its head's four
        rows moved sideways); dim: what is on the words' rows is a dim shape. Only columns lo .. hi."""
        w, h = len(rows[0]), len(rows)
        for r in range(h):
            y = base - h + 1 + r + sink
            if y > base or y < 0: continue
            for c_ in range(w):
                v = rows[r][w - 1 - c_ if flip else c_]
                x = x0 + c_ + (shake if r < 4 else 0)
                if v == "." or not lo <= x <= hi: continue
                c = pal[v]
                if dim and C.words_row(G, y) and v != "K": c = C.hush(c, CHAT_DIM)
                C.put(px, G, x, y, c)

    def ring(cx, r, lo, hi, faint=False):
        """a ring on the water, seen from the side: two flecks of foam r columns from its middle"""
        for sg in (-1, 1):
            for x, y, c in ((cx + sg * r, 16, FOAM_M if faint else FOAM), (cx + sg * (r + 1), 16, FOAM_M), (cx + sg * (r - 1), 17, FOAM_M)):
                if lo <= x <= hi and not (faint and y == 17): C.put(px, G, x, y, c)

    def speck(x, y, lo, hi, c=None):
        if lo <= x <= hi: C.put(px, G, x, y, C.hush(c or D["d"], CHAT_DIM) if C.words_row(G, y) else (c or D["d"]))

    # ---- the tiles: what floats in each, and its event
    for x0 in range(G.TILE0, G.R0, 64):
        lo, hi = x0, min(x0 + 63, G.R0 - 1)
        # the lily leaf, flat on the water, and the paddler beside it
        bump = step == 3
        for k in range(9):
            x = x0 + 51 + k + bump
            if not lo <= x <= hi: continue
            C.put(px, G, x, 16, PAD_L if k in (1, 2, 5) else PAD)
            if 0 < k < 8: C.put(px, G, x, 17, PAD_D)
            if k == 8: C.put(px, G, x, 15, C.hush(PAD, CHAT_DIM))         # its rim, turned up
        dx, turned = C_SWIM[step] if step >= 0 else (0, 0)
        bx = x0 + 33 + dx
        stamp(C_DUCK, bx, 17, flip=bool(turned), lo=lo, hi=hi, shake=-1 if step == 4 else 0)
        if step >= 0 and step not in (4, 9, 10, 11):                      # its wake
            for k in (1, 2, 4):
                x = bx + 11 + k if turned else bx - k
                if lo <= x <= hi: C.put(px, G, x, 16, FOAM if k < 4 else FOAM_M)
        if step == 3:
            for a, b in ((12, 13), (13, 11), (11, 10)): speck(bx + a, b, lo, hi, (255, 240, 150))   # bump
        if step == 4:
            for a, b in ((4, 8), (8, 7), (10, 9)): speck(bx + a, b, lo, hi, (255, 240, 150))        # it sees stars
        # the diver
        cx = x0 + 8
        if step == 0: ring(cx, 1, lo, hi)
        elif 1 <= step <= 8:
            sink, shake = C_POP[step - 1]
            stamp(C_DUCK, cx - 5, 17, flip=step in C_POP_FLIP, lo=lo, hi=hi, sink=sink, shake=shake)
            if step <= 3: ring(cx, (4, 6, 8)[step - 1], lo, hi, faint=step == 3)
            for a, b in {2: ((-5, 13), (5, 12)), 3: ((-6, 10), (7, 10), (-2, 8)), 4: ((-7, 9), (-4, 7), (6, 12)),
                         5: ((8, 9), (4, 7), (-6, 12)), 6: ((-8, 13), (9, 13))}.get(step, ()):
                speck(cx + a, b, lo, hi)                                  # the drops it shakes off
        elif step == 9:
            stamp(C_DIVE, cx - 3, 17, lo=lo, hi=hi)
            ring(cx, 5, lo, hi)
            speck(cx - 4, 12, lo, hi); speck(cx + 4, 11, lo, hi)
        elif step == 10:
            ring(cx, 3, lo, hi); ring(cx, 7, lo, hi, faint=True)
            speck(cx, 14, lo, hi); speck(cx + 1, 12, lo, hi)             # bubbles
        elif step == 11:
            ring(cx, 6, lo, hi, faint=True)
        # a fish rises between them: a ring that spreads and fades
        if 5 <= step <= 9:
            ring(x0 + 24, (1, 2, 4, 6, 7)[step - 5], lo, hi, faint=step >= 8)
            if step == 5: speck(x0 + 24, 14, lo, hi)

    # ---- the left end: a lily pad off the bar, a lotus on it, and before the lotus the mother duck
    lx = G.PX0 - 15.0
    for y in range(13, 18):                                              # the pad: a flat disc seen from the side
        for x in range(G.PX0 - 22, G.PX0 + 2):
            d = math.hypot((x + 0.5 - (G.PX0 - 10.5)) / 12.0, (y + 0.5 - 15.6) / 2.6)
            if d > 1: continue
            c = PAD_L if y == 13 or (y == 14 and d > 0.8 and x < lx) else PAD if y < 16 else PAD_D
            if y == 14 and (x - int(lx)) % 5 == 0: c = PAD_L             # its veins
            if d > 0.86 and y >= 15: c = (16, 62, 58)
            C.put(px, G, x, y, c)
    by = 13.6
    for ang, L, W, cols in ((-78, 7.0, 3.8, (LOT, LOT_D, LOT_K)), (78, 7.0, 3.8, (LOT_D, LOT_D, LOT_K)),
                            (-50, 9.0, 4.2, (LOT_L, LOT, LOT_D)), (50, 9.0, 4.2, (LOT, LOT_D, LOT_K)),
                            (-24, 10.6, 4.4, (LOT_L, LOT, LOT_D)), (24, 10.6, 4.4, (LOT_L, LOT, LOT_D)),
                            (0, 11.4, 4.8, (LOT_W, LOT_L, LOT))):
        _petal(px, G, lx, by, ang, L, W, *cols, rim=LOT_D if abs(ang) < 60 else None)
    for a in (-1, 0):
        C.put(px, G, lx + a, 12, LOT_Y)
    quack = step in (6, 7, 8)
    mx0 = G.PX0 - 14
    for r, row in enumerate(C_MOTHER[quack]):                             # a dark line round her, so she stands before the lotus
        for c_, v in enumerate(row):
            if v == ".": continue
            for a, b in DIRS4:
                q = (c_ + a, r + b)
                if not (0 <= q[1] < 11 and 0 <= q[0] < 15 and C_MOTHER[quack][q[1]][q[0]] != ".") and mx0 + q[0] < G.PX0:
                    C.put(px, G, mx0 + q[0], 4 + q[1], INK)
    stamp(C_MOTHER[quack], mx0, 14, dim=False)
    if quack:                                                            # her quack
        for a, b in (((4, 3), (5, 2)), ((4, 3), (5, 2), (5, 5), (6, 5)), ((5, 2), (6, 5)))[step - 6]:
            C.put(px, G, G.PX0 + a - 2, b + 1, D["!"])
    # the frog's pad, in the water at the bar's start, and the frog
    for x in range(G.PX0 + 2, G.PX0 + 13):
        d = abs(x - (G.PX0 + 7.5)) / 5.5
        C.put(px, G, x, 16, PAD if d < 0.8 else PAD_D)
        if d < 0.85: C.put(px, G, x, 15, PAD_L if x % 4 == 1 else PAD)
        if 0.1 < d < 0.8: C.put(px, G, x, 17, PAD_D)
    fx0 = G.PX0 + 3
    pose = 2 if step in (5, 6) else 1 if step in (4, 7) else 0
    for r, row in enumerate(C_FROG[pose]):
        for c_, v in enumerate(row):
            if v != ".": C.put(px, G, fx0 + c_, 7 + r, F_PAL[v])
    # the fly: down from the reeds to under the mother's bill, where the frog's tongue finds it
    if 0 <= step <= 3:
        fx, fy = ((9, 3), (7, 5), (4, 4), (1, 5))[step]
        C.put(px, G, G.PX0 + fx, fy, FLY)
        C.put(px, G, G.PX0 + fx + (1 if step % 2 else -1), fy - 1, FLY_GLOW)
    elif step == 4:
        for (x, y) in line(fx0, 10, G.PX0 + 1, 5): C.put(px, G, x, y, TONGUE)
        C.put(px, G, G.PX0 + 1, 5, FLY); C.put(px, G, G.PX0 + 1, 6, (255, 170, 190))
    elif step == 5:
        for (x, y) in line(fx0, 10, G.PX0 + 2, 8): C.put(px, G, x, y, TONGUE)

    # ---- the right end: cattails, and before them the nest: a bowl woven of reeds, three eggs in it
    ex = G.PX1 + 5                                                       # the nest's middle column
    for x0, top in ((ex - 14, 1), (ex + 13, 0)):
        C.put(px, G, x0, top, CAT_TIP); C.put(px, G, x0, top + 1, CAT_TIP)
        for y in range(top + 2, 12):
            if y < top + 8:
                C.put(px, G, x0 - 1, y, CAT_D if y in (top + 2, top + 7) else CAT_L)
                C.put(px, G, x0, y, CAT if y not in (top + 2,) else CAT_L); C.put(px, G, x0 + 1, y, CAT_D)
            else:
                C.put(px, G, x0, y, R_M)
    for x0, top, lean in ((ex - 14, 3, 1), (ex - 10, 0, 1), (ex + 16, 4, 1), (ex + 9, 1, -1)):
        for y in range(top, 12):
            x = x0 + lean * (2 if y < top + 2 else 1 if y < top + 5 else 0)
            C.put(px, G, x, y, R_L if y < top + 3 else R_M if y < top + 7 else R_D)
    egg = {"L": EGG_L, "E": EGG, "D": EGG_D}
    for hx in (ex - 9, ex + 6):
        for r, row in enumerate(C_EGG):
            for c_, v in enumerate(row):
                if v != ".": C.put(px, G, hx + c_, 5 + r, egg[v])
    # the middle egg: it wobbles, its top comes off on a duckling's head, and goes back on
    lift = (0, 0, 0, 0, 2, 4, 4, 4, 4, 2, 0, 0)[step] if step >= 0 else 0
    wob = (-1, 1, -1, 1, 0, 0, 0, 0, 0, 0, 1, 0)[step] if step >= 0 else 0
    hx = ex - 2 + wob
    for r, row in enumerate(C_EGG):
        for c_, v in enumerate(row):
            if v != ".": C.put(px, G, hx + c_, 5 + r - (lift if r < 2 else 0), egg[v])
    if lift:
        C.put(px, G, hx, 6 - lift, EGG_D); C.put(px, G, hx + 2, 6 - lift, EGG_L)     # the shell's broken edge
        flip = step == 6
        for r in range(lift):
            row = CHAT_HEAD[r][::-1] if flip else CHAT_HEAD[r]
            for c_, v in enumerate(row):
                if v != ".": C.put(px, G, hx - 1 + c_, 7 - lift + r, D[v])
    rnd = random.Random(7)
    for y in range(9, 18):                                               # the bowl
        half = (15.5, 16.5, 16.5, 16, 15.5, 14.5, 13, 11, 8)[y - 9]
        for x in range(int(ex - half), int(ex + half) + 1):
            weave = (x + 2 * y) % 6
            c = STRAW_L if weave < 2 else STRAW if weave < 4 else STRAW_D
            if y == 9: c = (255, 236, 170) if (x % 3) else STRAW_L       # its lit rim
            elif y == 10: c = STRAW_D if x % 5 == 0 else STRAW
            if abs(x - ex) > half - 1.5 and y > 10: c = STRAW_K
            if y >= 15: c = lerp(c, STRAW_K, 0.35 + 0.15 * (y - 15))
            if rnd.random() < 0.08 and 10 < y < 16: c = STRAW_K
            C.put(px, G, x, y, c)
    for a, b, c in ((-17, 8, STRAW_L), (-16, 7, STRAW), (17, 8, STRAW), (18, 7, STRAW_L), (-12, 8, STRAW), (13, 8, STRAW_D), (-4, 8, STRAW_L), (3, 8, STRAW)):
        C.put(px, G, ex + a, b, c)                                       # straws that stick out


    # ---- the gem: a duckling's head
    pal = dict(D_PAL)
    C.gem_pixels(px, {(G.DIV - 3 + c_, G.MID - 3 + r): pal[v] for r, row in enumerate(CHAT_GEM) for c_, v in enumerate(row) if v != "."})
    return im
