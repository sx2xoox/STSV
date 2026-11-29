"""duck: a duck family on a night pond. The plate is the pond (deep navy, darker low down) and its top edge the
water's surface: a white mother duck and four yellow ducklings swim along it in a line, bobbing, each with a wake.
The last duckling stops to stare at a firefly, drifts back with the water, notices, and paddles frantically to
catch up. Cattails stand at both ends; a lily pad with a lotus and a frog lies at the left, a reed nest with eggs
at the right; the moon's reflection glitters under the family.

Cut it with centre=30 (the family is the centre ornament) and tile=16.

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
F_PAL = {"G": (116, 206, 70), "g": (176, 236, 104), "d": (50, 132, 58), "L": (226, 240, 160), "W": (255, 255, 240),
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


def lotus(px, G, cx, by, big=False):
    """a lotus seen from the side, standing on (cx, by): pointed petals, pale at the tips, a gold heart"""
    rows = (("...W...", "..WLW..", "L.LLL.L", "MLLMLLM", "DMLMLMD", ".DMDMD.") if not big else ())
    for r, row in enumerate(rows):
        for c, v in enumerate(row):
            if v != ".": put(px, G, cx - 3 + c, by - 5 + r, {"W": LOT_W, "L": LOT_L, "M": LOT, "D": LOT_D}[v])
    put(px, G, cx, by - 2, LOT_Y)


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
        blade(px, G, e + side * 1, Y0 + 5, e + side * 8 + sway(k0 + 2), Y0 - 5, -1.5 * side, R_K, R_D)
        blade(px, G, e + side * 2, Y1 + 1, e + side * 5, Y0 + 2, -1 * side, R_K, R_D)

    # ---- the family (behind the plate's top edge, so a duck that bobs down sinks a row into the water)
    lag = (0, 1, 2, 3, 4, 5, 6, 7, 8, 8, 8, 6, 5, 3, 2, 1)[i]
    ducks = []                                                      # (sprite, x of its left column, height, bob)
    mx = CX + 13
    bob = lambda k: 1 if ((i + 3 * k) // 4) % 2 else 0
    ducks.append((MOTHER, mx, 0))
    for k in range(3):
        ducks.append((DUCKLING, CX + 5 - 8 * k, k + 1))
    lx = CX - 19 - lag
    run = i >= 10
    wakes = [(mx + 1, 4), (CX + 5, 2), (CX - 3, 2), (CX - 11, 2)]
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
    if i < 8:
        fx, fy = lx + 6 + (0, 0, 1, 1, 1, 0, 0, 0)[i], Y0 - 9 - (0, 1, 1, 0, 0, 0, 1, 1)[i]
    else:
        fx, fy = lx + 6 - 2 * (i - 7), Y0 - 10 - (i - 7)
    if i < 12:
        put(px, G, fx, fy, FLY)
        if i % 4 < 3:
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
        """the moon's reflection low in the pond: a path of pale glints, widening down, that shimmer"""
        r = y - Y0
        w = (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1.2, 2.2, 3.2, 4.5, 6, 7.5)[r]
        d = abs(x - moon - (1.2 * math.sin(t + r * 2.1) if r < 16 else 0))
        if not w or d > w or abs(x - CX) > 28: return 0.0
        if r < 15 and (int(x - moon + 40) + r + i // 2) % 3 == 0: return 0.0
        return (1 - 0.6 * d / w) * (0.5 + 0.5 * math.sin(t * 2 + x * 1.7 + r) ** 2 if r < 16 else 1)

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

    plate(px, G, lambda x, y, g: C.hush(lerp(fill(x, y, g), (236, 226, 176), 0.7 * moonlight(x, y)), 0.07 if y - Y0 < 13 else 0.3),
          None, None, bevel=bev, trim=trim)
    for a in range(-5, 6):                                              # and its last glints on the rings under the plate
        if (a + i // 2) % 3: put(px, G, moon + a, Y1 + 1, (226, 216, 170), 230)
    for a in range(-3, 4):
        if (a + i // 2) % 3 == 1: put(px, G, moon + a + (i // 4) % 2, Y1 + 2, (190, 184, 150), 170)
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
        if (x + i + 6) % 16 in (0, 1) and (x // 16) % 2 == 0: pass

    # ---- the left end: a lily pad on the water with a lotus, and the frog on it
    for x in range(X0 - 3, X0 + 13):
        d = (x - (X0 + 4.5)) / 8
        if abs(d) > 1: continue
        put(px, G, x, Y0, PAD_D)
        if abs(d) < 0.92: put(px, G, x, Y0 - 1, PAD_L if x % 5 == 1 else PAD)
    put(px, G, X0 + 7, Y0 - 1, PAD_D)                                   # the pad's notch
    lotus(px, G, X0 + 9, Y0 - 2)
    for a, b in ((-4, -4), (-3, -6), (-2, -7), (4, -4), (3, -6), (2, -7), (0, -8), (-1, -7), (1, -7), (-4, -3), (4, -3), (-3, -5), (3, -5)):
        if px[X0 + 9 + a, Y0 + b][:3] not in (LOT_W, LOT_L, LOT, LOT_D, LOT_Y): put(px, G, X0 + 9 + a, Y0 + b, INK)
    blink = i in (5, 6)
    frog = (".gG.gG.", "GWKGWKG" if not blink else "GkkGkkG", "GGGGGGG", "dLLLLLd", "GdLLLdG") if False else \
           (("..gGg.", ".GGWKG", "gGGGGL", "GGdGLL", "dG.dG."), ("..gGg.", ".GGkkG", "gGGGGL", "GGdGLL", "dG.dG."))[blink]
    sprite(px, G, frog, F_PAL, X0 - 3, Y0 - 6, INK, over=True)
    if i in (12, 13): put(px, G, X0 + 3, Y0 - 3, (255, 150, 150))       # its throat swells

    # ---- the right end: a nest of reeds on the water, three eggs in it
    nx = X1 - 2
    for a, c in ((-4, EGG), (-1, EGG_L), (2, EGG)):
        for b in (-5, -4, -3):
            put(px, G, nx + a, Y0 + b, EGG_L if b == -5 else c)
            put(px, G, nx + a + 1, Y0 + b, c if b == -5 else EGG_D if a != -1 else EGG)
        put(px, G, nx + a, Y0 - 6, INK) if empty(px, G, nx + a, Y0 - 6) else None
    for r, (w, cols) in enumerate(((8, (STRAW_L, STRAW)), (8, (STRAW, STRAW_D)), (7, (STRAW, STRAW_D)), (5, (STRAW_D, STRAW_K)))):
        for x in range(nx - w, nx + w + 1):
            c = cols[(x + r * 2) % 3 == 0]
            if r == 0 and (x + 1) % 4 == 0: c = (255, 236, 170)
            put(px, G, x, Y0 - 3 + r, c)
    for a, b, c in ((-9, -4, STRAW), (-10, -5, STRAW_L), (9, -4, STRAW), (10, -4, STRAW_D), (5, -4, STRAW_L), (-7, -4, STRAW_D)):
        put(px, G, nx + a, Y0 + b, c)                                   # loose straws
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
# The chat banner: the pond at night, in one chat line. A bar of deep navy water, darker low down. Reeds stand in
# it far off: dark stems that rise to the bar's top, where their tips and the heads of the cattails are lit (the
# top edge). The bottom edge is the water's near surface: a moonlit line with ripples drifting along it over a
# scalloped row. Off the left end a lotus opens on a lily pad, and a frog sits on a small pad at the bar's start;
# the right end is a nest woven of reeds with eggs and a sleeping duckling in it, cattails behind.
# While it idles the ripples drift. Every two seconds the family swims by along the waterline, from behind the
# frog's pad into the nest: the white mother, three ducklings in line behind her, each with a V of wake, and a gap
# after them the last one, wings up, kicking up water. The frog blinks as they set off; when they are home two
# more heads look out of the nest.
# ------------------------------------------------------------------------------------------------
CHAT_MOTHER = ("........HWW....",
               ".......HWWWW...",
               ".......WWWKWOOO",
               ".......WWWWWOo.",
               ".......HWWW....",
               "T......HWWW....",
               "TT...HHWWWWs...",
               "TWWWWWGGGWWWs..",
               ".WWWWGGGGGWWs..",
               ".sWWWWGGGWWss..",
               "..sssssssss....")
CHAT_DUCKLING = (("....hYY..",
                  "...hYYYY.",
                  "...YYYKOO",
                  "y..YYYYo.",
                  "yYYYYYY..",
                  "yYYwwYa..",
                  ".aaaaaa.."),
                 ("....hYY..",
                  "...hYYYY.",
                  "...YYYKOO",
                  "...YYYYo.",
                  "yyYYYYY..",
                  "yYYwwYa..",
                  ".aaaaaa.."))
CHAT_RUNNER = (("ww.....hYY..",
                ".ww...hYYYY.",
                "..ww..YYYKOO",
                "...yYYYYYYo.",
                "...YYYYYY...",
                "...YYYYa....",
                "....aaaa...."),
               ("d......hYY..",
                "......hYYYY.",
                "......YYYKOO",
                "...yYYYYYYo.",
                ".wwYYYYYY...",
                "ww.YYYYa....",
                "....aaaa...."))
CHAT_FAMILY = (4, 26, 39, 52)                       # how far behind the front the bills are: the mother, three ducklings
CHAT_LAST = 68                                      # and the fourth, when it has caught up
CHAT_LAG = (0, 4, 8, 12, 16, 18, 12, 6)             # how far it falls back and catches up, step by step
CHAT_DIM = 0.50                                     # how bright a duck may be on the words' rows
# the reeds of a tile: (column, kind, row of its tip, row its stem is lost in the water); kind 0 a blade leaning
# left, 1 a blade leaning right, 2 a cattail
CHAT_REEDS = ((3, 0, 0, 9), (5, 2, 0, 12), (8, 1, 1, 8), (17, 1, 0, 7), (20, 0, 1, 10), (29, 2, 0, 11), (31, 0, 0, 8),
              (34, 1, 1, 9), (43, 0, 1, 7), (46, 1, 0, 10), (53, 2, 0, 12), (56, 1, 0, 8), (59, 0, 1, 9))
CHAT_FROG = (("....gGGg..", "...gGWWKG.", "..gGGWKKG.", ".gGGGGGGGL", "gGGGGGLLL.", "GGdGGGLL..", "GddG.dGG..", "dGGGddGGG."),
             ("....gGGg..", "...gGGGGG.", "..gGGkkkG.", ".gGGGGGGGL", "gGGGGGLLL.", "GGdGGGLL..", "GddG.dGG..", "dGGGddGGG."))
CHAT_HEAD = (".hYY..", "hYYYY.", "YYYKOO", "YYYYo.")
CHAT_SLEEP = (".hYY..", "hYYYY.", "YYkkOO", "YYYYo.")
CHAT_GEM = (".......", "..hYY..", ".hYYYY.", ".YYYKOO", ".YYYYOo", ".yYYYa.", "..aaa..")


def chat_geo(Geo):
    return C.bar(Geo, TITLE, "gust")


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
    step = i - C.CALM
    idle = i % C.CALM
    behind = (lambda x: G.flow_at(x, step)) if step >= 0 else (lambda x: -1)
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
        u = behind(x)
        wash = C.strength(u, rise=10, body=84, total=108)
        ph = (p + 2 * idle if step < 0 else p + 2 * (step % 4)) % 8      # ripples drift back, two columns a frame
        if y == 0 or y == 1:
            c = None                                                     # the reeds' tips are drawn below; else air / the far bank
            if y == 1:
                c = lerp((26, 66, 74), (40, 96, 84), C.noise(p % 64, 0, 4, 4, 64, 16, 31))
        elif y == 16:
            c = (150, 206, 240) if ph in (0, 1, 2) else (70, 126, 190) if ph in (3, 7) else (44, 88, 156)
            c = lerp(c, (236, 250, 255), 0.5 * wash if ph < 4 else 0.15 * wash)
        elif y == 17:
            if ph in (0, 1): continue                                    # the scallops of the bottom edge
            c = (30, 62, 124) if ph in (2, 7) else (20, 42, 96)
        else:
            c = C.hush(water(x, y), 0.045)
            if y == 15: c = lerp(c, (40, 84, 150), 0.25 + 0.3 * wash if ph in (4, 5, 6) else 0.0)
        if c is not None:
            px[x, y] = tuple(c) + (255,)

    # the reeds far off: stems lost in the dark water, tips and cattail heads lit at the bar's top
    def reed(x0, kind, top, foot):
        for y in range(top, foot + 1):
            f = (y - top) / max(1, foot - top)
            lean = (-1 if kind == 0 else 1 if kind == 1 else 0) * (2 if y == top else 1 if y <= top + 2 else 0)
            x = x0 + lean
            if not G.PX0 <= x <= G.PX1: continue
            if kind == 2:
                if y == top: c = CAT_TIP
                elif y <= top + 5:
                    c = CAT_L if y < top + 5 else CAT
                    cc = CAT if y > top + 1 else CAT_D
                    if y >= 2: c, cc = C.hush(c, 0.11), C.hush(cc, 0.08)
                    if x + 1 <= G.PX1: C.put(px, G, x + 1, y, cc)
                else:
                    c = lerp((34, 78, 62), water(x, y), f ** 1.5)
            else:
                c = (R_L, R_M)[y - top] if y <= top + 1 and y < 2 else lerp((44, 96, 66), water(x, y), f ** 1.2)
            if y >= 2 and not (kind == 2 and y <= top + 5): c = C.hush(c, 0.06)
            C.put(px, G, x, y, c)

    for x0 in range(G.TILE0 - 64, G.R0, 64):
        for col, kind, top, foot in CHAT_REEDS:
            x = x0 + col
            if G.PX0 + 12 <= x < G.R0 - 2: reed(x, kind, top, foot)

    # ---- the family
    if step >= 0:
        def duck(rows, at, base, dim=True, lo=G.PX0 + 11, hi=G.PX1 - 9):
            """a sprite whose bill is `at` columns behind the front, standing on row base"""
            w, h = len(rows[0]), len(rows)
            for x in range(lo, hi + 1):
                col = w - 1 - (behind(x) - at)
                if not 0 <= col < w: continue
                for r in range(h):
                    v = rows[r][col]
                    y = base - h + 1 + r
                    if v == "." or not 0 <= y <= 17: continue
                    c = D_PAL[v]
                    if dim and C.words_row(G, y) and v not in "K": c = C.hush(c, CHAT_DIM)
                    C.put(px, G, x, y, c)

        def wake(at, w, n):
            """the V behind a duck whose stern is at + w behind the front: foam on the waterline, opening"""
            for x in range(G.PX0 + 11, G.PX1 - 8):
                k = behind(x) - at - w
                if 0 <= k < 3: C.put(px, G, x, 16, FOAM)
                elif 3 <= k < n: C.put(px, G, x, 16 if k % 4 < 2 else 15, FOAM_M if k < n - 3 else (84, 140, 200))
                if 2 <= k < n and k % 3 == 0: C.put(px, G, x, 17, FOAM_M)

        for x in range(G.PX0 + 11, G.PX1 - 8):                           # the mother's and the ducklings' wakes
            pass
        # every part plays its steps late by where it starts, so the time since the gust began is the same
        # all along the banner: the family's poses go by it
        wake(CHAT_FAMILY[0], 15, 12)
        for k, at in enumerate(CHAT_FAMILY[1:]):
            wake(at, 9, 5)
        for x0 in sorted({G.part(x) for x in range(G.PX0, G.PX1 + 1)}):
            T = step + (x0 - G.FLOW0) // 16
            lo, hi = max(G.PX0 + 11, x0), min(G.PX1 - 9, (G.TILE0 if x0 < G.TILE0 else x0 + 64 if x0 < G.R0 else G.W) - 1)
            if x0 >= G.TILE0 and x0 < G.R0: hi = min(hi, G.R0 - 1)
            duck(CHAT_MOTHER, CHAT_FAMILY[0], 16 + (T % 2 == 0), lo=lo, hi=hi)
            for k, at in enumerate(CHAT_FAMILY[1:]):
                duck(CHAT_DUCKLING[(T + k) % 2], at, 16 + ((T + k) % 2), lo=lo, hi=hi)
            lag = CHAT_LAG[T % 8]
            at = CHAT_LAST + lag
            duck(CHAT_RUNNER[T % 2], at, 16, lo=lo, hi=hi)
            for x in range(lo, hi + 1):                                  # the water it kicks up, and its sweat
                k = behind(x) - at
                for a, row in (((13, 12), (15, 14), (17, 11), (20, 13)) if T % 2 else ((14, 13), (16, 10), (19, 12), (22, 14))):
                    if k == a: C.put(px, G, x, row, C.hush(D_PAL["d"], 0.5))
                if 12 <= k < 26: C.put(px, G, x, 16, FOAM if k % 3 else FOAM_M)
                if k == 4: C.put(px, G, x, 7 - T % 2, C.hush(D_PAL["d"], 0.5))

    # ---- the left end: a lily pad off the bar with a lotus on it, a small pad at the bar's start with the frog
    lx = G.PX0 - 11.0
    for y in range(13, 18):                                              # the big pad: a flat disc seen from the side
        for x in range(G.PX0 - 22, G.PX0 + 1):
            d = math.hypot((x + 0.5 - lx) / 11.0, (y + 0.5 - 15.6) / 2.6)
            if d > 1: continue
            c = PAD_L if y == 13 or (y == 14 and d > 0.8 and x < lx) else PAD if y < 16 else PAD_D
            if y == 14 and (x - int(lx)) % 5 == 0: c = PAD_L             # its veins
            if d > 0.86 and y >= 15: c = (16, 62, 58)
            C.put(px, G, x, y, c)
    C.put(px, G, G.PX0 - 19, 14, (0, 0, 0), 0); C.put(px, G, G.PX0 - 20, 14, (0, 0, 0), 0)   # the pad's notch
    by = 13.6
    for ang, L, W, cols in ((-78, 8.5, 4.2, (LOT, LOT_D, LOT_K)), (78, 8.5, 4.2, (LOT_D, LOT_D, LOT_K)),
                            (-50, 10.5, 4.6, (LOT_L, LOT, LOT_D)), (50, 10.5, 4.6, (LOT, LOT_D, LOT_K)),
                            (-24, 12.0, 4.6, (LOT_L, LOT, LOT_D)), (24, 12.0, 4.6, (LOT_L, LOT, LOT_D)),
                            (0, 12.6, 5.0, (LOT_W, LOT_L, LOT))):
        _petal(px, G, lx, by, ang, L, W, *cols, rim=LOT_D if abs(ang) < 60 else None)
    for a, b in ((-1, 0), (0, 0)):
        C.put(px, G, lx + a, 12, LOT_Y)
    # the frog's pad, in the water at the bar's start, and the frog
    for x in range(G.PX0, G.PX0 + 12):
        d = abs(x - (G.PX0 + 5.5)) / 6
        C.put(px, G, x, 16, PAD if d < 0.8 else PAD_D)
        if d < 0.85: C.put(px, G, x, 15, PAD_L if x % 4 == 1 else PAD)
        C.put(px, G, x, 17, PAD_D) if 0.1 < d < 0.8 else None
    blink = step in (0, 1) or step == 9
    for r, row in enumerate(CHAT_FROG[blink]):
        for c_, v in enumerate(row):
            if v != ".": C.put(px, G, G.PX0 + 1 + c_, 7 + r, F_PAL[v])
    if step < 0 and idle in (2, 3):                                      # its throat, in and out
        C.put(px, G, G.PX0 + 10, 11, F_PAL["L"]); C.put(px, G, G.PX0 + 10, 12, F_PAL["L"])

    # ---- the right end: cattails, and before them the nest: a bowl woven of reeds, eggs and a duckling in it
    ex = G.PX1 + 5                                                       # the nest's middle column
    for x0, top in ((ex - 9, 1), (ex + 4, 0), (ex + 10, 3)):
        C.put(px, G, x0, top, CAT_TIP); C.put(px, G, x0, top + 1, CAT_TIP)
        for y in range(top + 2, 12):
            if y < top + 8:
                C.put(px, G, x0 - 1, y, CAT_D if y in (top + 2, top + 7) else CAT_L)
                C.put(px, G, x0, y, CAT if y not in (top + 2,) else CAT_L); C.put(px, G, x0 + 1, y, CAT_D)
            else:
                C.put(px, G, x0, y, R_M)
    for x0, top, lean in ((ex - 13, 2, -1), (ex - 5, 0, 1), (ex + 14, 5, 1), (ex + 7, 1, -1)):
        for y in range(top, 12):
            x = x0 + lean * (2 if y < top + 2 else 1 if y < top + 5 else 0)
            C.put(px, G, x, y, R_L if y < top + 3 else R_M if y < top + 7 else R_D)
    home = step >= 0 and behind(G.PX1 - 8) > CHAT_LAST + 14              # the family is in
    heads = [(ex - 1, CHAT_HEAD if home else CHAT_SLEEP, 0)]
    if home: heads += [(ex - 9, CHAT_HEAD, step % 2), (ex + 6, CHAT_HEAD, (step + 1) % 2)]
    for hx, rows, up in heads:
        for r, row in enumerate(rows):
            for c_, v in enumerate(row):
                if v != ".": C.put(px, G, hx + c_, 6 - up + r, D_PAL[v] if v != "k" else D_PAL["a"])
    if not home:
        for hx in (ex - 8, ex + 7):                                      # the eggs
            for r, row in enumerate((".LL.", "LLEE", "LEED", "LEED")):
                for c_, v in enumerate(row):
                    if v != ".": C.put(px, G, hx + c_, 6 + r, {"L": EGG_L, "E": EGG, "D": EGG_D}[v])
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
    for a, b, c in ((-17, 8, STRAW_L), (-18, 7, STRAW), (17, 8, STRAW), (18, 7, STRAW_L), (-12, 8, STRAW), (13, 8, STRAW_D), (-4, 8, STRAW_L), (3, 8, STRAW)):
        C.put(px, G, ex + a, b, c)                                       # straws that stick out

    # ---- the gem: a duckling's head
    pal = dict(D_PAL)
    C.gem_pixels(px, {(G.DIV - 3 + c_, G.MID - 3 + r): pal[v] for r, row in enumerate(CHAT_GEM) for c_, v in enumerate(row) if v != "."})
    return im
