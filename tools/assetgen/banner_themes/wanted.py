"""수배 (wanted): an old wanted poster nailed to a wall. Weathered paper, torn along its edges (the tear shows the
paper's pale core), two rusty nails in its top corners, a printed panel of dark sepia for the words, a strip of
rust-red print under it (the reward, in marks that are no letters), a portrait box with a stranger's silhouette and
a question mark at the left end and a red round seal, a little askew, at the right end.

frame: the full banner. Once a loop a wooden stamp comes down on the seal (one squashed frame, specks of ink) and
the seal is fresh again; the poster's loose corner flutters and dust drifts over its top edge.

chat_frame: its chat banner (banner_themes/chat.py), one chat line, timeline "scatter": the poster gets shot at.
While it idles the paper barely moves, a nail glints and dust drifts. Every part has its own event: in a tile two
bullets go through the paper (a muzzle flash for one frame, a black hole with a torn pale rim and cracks, shreds
and dust flying off, a wisp of smoke, and the hole closes into the stained paper again); at the left end the
loose corner whips up in a gust and settles; at the right end the seal is stamped again and dries."""
import math
from .lib_a import *
from . import chat as C

TITLE, SLUG = "현상금 사냥꾼", "wanted"
STATIC = 0
GEO = dict(side=15, top=14, bot=2)

PAPER_HI, PAPER_L, PAPER, PAPER_D, PAPER_DD = (247, 234, 200), (228, 200, 148), (204, 170, 116), (166, 130, 84), (118, 88, 54)
STAIN = (150, 108, 62)
INK, INK_L = (52, 32, 20), (92, 62, 38)
PANEL_T, PANEL_B, PANEL_K = (66, 44, 26), (38, 24, 15), (24, 15, 10)
RULE = (128, 92, 54)
BAND, BAND_D, BAND_L = (142, 48, 30), (98, 30, 22), (176, 70, 42)
RUST, RUST_L, RUST_D = (156, 86, 46), (226, 160, 100), (72, 36, 22)
SEAL, SEAL_L, SEAL_D, SEAL_W = (184, 34, 32), (236, 56, 44), (150, 26, 28), (255, 150, 120)
BEAM = (255, 244, 204)


class Geo(Geo):
    """the full banner's geometry: the plate is the poster's printed panel, a plain rectangle"""

    def __init__(self, title, **kw):
        super().__init__(title, **kw)
        self.inside = {(x, y) for y in range(self.PY0, self.PY1 + 1) for x in range(self.PX0, self.PX1 + 1)}
        self.edge = {p for p in self.inside if p[0] in (self.PX0, self.PX1) or p[1] in (self.PY0, self.PY1)}
        self.bevel = {p for p in self.inside - self.edge
                      if p[0] in (self.PX0 + 1, self.PX1 - 1) or p[1] in (self.PY0 + 1, self.PY1 - 1)}
        self.core = self.inside - self.edge - self.bevel


def rnd(a, b, seed):
    return C.lattice(int(a), int(b), seed)


def paper(xt, y, wrap, seed, shade=0.0):
    """lit paper: a pale and a tan tone in soft clouds, fibres (short level flecks, dark and pale), foxing.
    xt: the column counted so that the texture repeats every wrap columns"""
    n = C.noise(xt, y, 4, 3, wrap, 24, seed)
    c = C.lerp(PAPER_L, PAPER, C.smooth((n - 0.25) / 0.5))
    f = rnd((xt % wrap) // 2, y, seed + 1)
    if f > 0.90: c = C.lerp(c, PAPER_D, 0.55)                    # a dark fibre, two columns long
    elif f < 0.10: c = C.lerp(c, PAPER_HI, 0.55)                 # a pale one
    if rnd(xt % wrap, y, seed + 2) > 0.965: c = C.lerp(c, STAIN, 0.8)   # a speck of foxing
    return C.lerp(c, PAPER_DD, shade)


def seal_ink(dx, dy, R, rot, seed, squash=0.0, wear=0.84):
    """the round seal about its centre: None, or 0 .. 1 (how strong the ink is there). A thick ring and in it a
    five-pointed star, turned by rot; worn: patches of it did not take"""
    dx, dy = dx / (1 + 0.16 * squash), dy / (1 - 0.14 * squash)
    r = math.hypot(dx, dy)
    if r > R: return None
    ink = None
    if r > R - (1.75 if R < 8 else 2.1): ink = 1.0
    else:
        ro = R - 3.0 if R < 8 else R - 3.3
        ri = ro * (0.44 if R < 8 else 0.48)
        a = (math.atan2(dy, dx) - rot + math.pi / 2) % (2 * math.pi / 5)
        a = min(a, 2 * math.pi / 5 - a)
        qx, qy = ri * math.cos(math.pi / 5) - ro, ri * math.sin(math.pi / 5)
        if r <= ro * qy / (math.cos(a) * qy - math.sin(a) * qx) + 0.15: ink = 0.95
    if ink is None: return None
    worn = C.noise(dx + 40, dy + 40, 2, 2, 64, 64, seed)
    if worn > wear and squash < 0.5: return None                 # where the stamp did not take
    return ink * (0.8 + 0.2 * rnd(dx + 41, dy + 43, seed + 5))


def seal_col(ink, under, fresh, lit):
    """the seal's ink over what is under it: dried it is a dull red that lets the paper through, fresh it is
    bright and wet"""
    dry = C.lerp(under, SEAL if lit else (206, 40, 36), (0.9 if lit else 0.96) * ink)
    return C.lerp(dry, SEAL_L, fresh * 0.9)


# ------------------------------------------------------------------------------------------------
# The full banner
# ------------------------------------------------------------------------------------------------
BOX = ("KKKKKKKKKKKKKKK",
       "Kbbbbbbbbbbbbbk",
       "Kbbbbb###bbbbbk",
       "Kbbbb#####bbbbk",
       "Kbbbb#####bbbbk",
       "Kb###########bk",
       "Kbbbb#qqq#bbbbk",
       "Kbbbb#q#q#bbbbk",
       "Kbbbb###q#bbbbk",
       "Kbbbb##q##bbbbk",
       "Kbbbb#####bbbbk",
       "Kbbbbb#q#bbbbbk",
       "Kbbbbb###bbbbbk",
       "Kbbb#######bbbk",
       "Kbb#########bbk",
       "Kb###########bk",
       "Kkkkkkkkkkkkkkk")
STAMPER = (".....ooooo.....",
           "....ohhhhmo....",
           "...ohwwhhmmo...",
           "...ohwhhhmmo...",
           "...ohhhhmmdo...",
           "....ohhmmdo....",
           ".....ommdo.....",
           ".....ohmdo.....",
           ".....ohmdo.....",
           "....ohhmmdo....",
           "...ohhhmmmdo...",
           ".obbbbbbbbbBBo.",
           "obybbbbbbbbbBBo",
           "oBBBBBBBBBBBBBo",
           ".orrrrrrrrrrro.")
STAMPER_PAL = {"o": (30, 18, 12), "h": (196, 126, 64), "w": (240, 188, 120), "m": (154, 92, 46), "d": (104, 58, 30),
               "b": (220, 176, 74), "y": (255, 232, 150), "B": (156, 112, 40), "r": SEAL_D}
# the torn top edge: rows missing, by column of the tile of 32 (two long rips in it), and the torn bottom edge
HEAD = (0, 0, 0, 0, 1, 0, 0, 2, 4, 3, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, 0, 0, 2, 0, 0)
FOOT = (0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 3, 3, 2, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0)
CORE = (255, 249, 228)                                           # a tear's fibre core
MARKS = "###.##.####.###."
HEADLINE = ("............#...", "#########..###..", "............#...")     # the head's ornament: a bar and a lozenge                                       # the print: marks that are no letters
FLUTTER = (0, 0, 0, 1, 2, 1, 0, 0, 0, 0, 1, 2, 2, 1, 0, 0)
STAMP_AT = 12                                                    # the frame the stamp hits
STAMP_Y = {9: -22, 10: -14, 11: -6, 12: 1, 13: -6, 14: -14, 15: -22}     # how high it is over the seal
STAMP_ROOM = 9                                                   # rows over the poster the stamp is seen in


def box_col(v, x, y, seed):
    if v == "K": return INK
    if v == "k": return INK_L
    if v == "q": return PAPER_HI
    if v == "#": return INK
    c = C.lerp(PAPER_D, PAPER, 0.25 + 0.5 * rnd(x, y, seed))
    return C.lerp(c, PAPER_DD, 0.35) if (x + y) % 2 == 0 else c  # a coarse print screen


def nail(P, x, y):
    """a rusty nail's head (3 x 3, its light from the upper left), the rust it has bled down the paper"""
    for a, b, c in ((0, 0, RUST_L), (1, 0, RUST), (2, 0, RUST_D), (0, 1, RUST), (1, 1, RUST), (2, 1, RUST_D),
                    (0, 2, RUST_D), (1, 2, RUST_D), (2, 2, (40, 22, 14))):
        P(x + a, y + b, c)
    P(x + 3, y + 1, PAPER_DD); P(x + 3, y + 2, PAPER_DD); P(x + 1, y + 3, PAPER_DD); P(x + 2, y + 3, PAPER_DD)
    P(x + 1, y + 4, C.lerp(PAPER, RUST, 0.6)); P(x + 1, y + 5, C.lerp(PAPER, RUST, 0.35))


def frame(G, i):
    im, px = G.canvas()
    P = lambda x, y, c, a=255: put(px, G, x, y, c, a)
    XL, XR = G.PX0 - 20, G.PX1 + 16                               # the poster's sides
    YT, YB = G.PY0 - 9, G.PY1 + 7                                 # its top and bottom rows
    T0 = G.PX0 + 10                                               # where the tile's pattern is counted from
    fresh = max(0.0, 1 - ((i - STAMP_AT) % N) / 10)
    hit = i == STAMP_AT
    curl = 4 + FLUTTER[i]
    breath = 0.5 + 0.5 * math.sin(2 * math.pi * (i - 2) / N)      # the lantern's flame, once a loop

    # the left side's tear: how many columns are missing in each row (the right side is cut straight, a little worn)
    def tear_l(y): return (1, 1, 0, 0, 0, 1, 2, 2, 1, 0, 0, 0, 0, 1, 1, 0, 0, 0, 1, 1, 2, 1, 0, 0, 0, 1, 0, 0, 0, 1, 1, 2)[(y - YT) % 32]
    def tear_r(y): return (1, 0, 0, 0, 1, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1, 1)[(y - YT) % 32]

    def on_paper(x, y):
        if not (XL <= x <= XR and YT <= y <= YB): return False
        k = (x - T0) % 32
        if y - YT < HEAD[k] or YB - y < FOOT[k]: return False
        if x - XL < tear_l(y) or XR - x < tear_r(y): return False
        if (x - XL) + (YB - y) < curl: return False               # the loose corner, folded over
        return True

    for y in range(YT, YB + 1):
        for x in range(XL, XR + 1):
            if not on_paper(x, y): continue
            k = (x - T0) % 16
            ry = y - G.PY0
            rim = not (on_paper(x, y - 1) and on_paper(x - 1, y) and on_paper(x + 1, y) and on_paper(x, y + 1))
            shade = 0.0 if y < G.PY0 else 0.22
            c = paper(x - T0, y, 16, 911, shade)
            if (x, y) in G.inside:                                # the printed panel
                g = ry / 16
                c = C.lerp(PANEL_T, PANEL_B, g)
                n = rnd(k // 2, y, 921)
                if n > 0.9: c = C.lerp(c, RULE, 0.16)             # fibres through the ink
                elif n < 0.12: c = C.lerp(c, PANEL_K, 0.22)
                if (x, y) in G.edge: c = PANEL_K if y == G.PY1 or x == G.PX1 else C.lerp(PANEL_K, PANEL_T, 0.4)
                elif (x, y) in G.bevel:
                    c = RULE if (y == G.PY0 + 1 or x == G.PX0 + 1) else C.lerp(RULE, PANEL_B, 0.45)
                    if k == 5 and y in (G.PY0 + 1, G.PY1 - 1): c = C.lerp(c, PANEL_B, 0.7)   # the rule is worn through
            elif ry < 0:                                          # the head of the poster
                if ry in (-5, -4, -3) and G.PX0 - 1 <= x <= G.PX1 + 1 and HEADLINE[ry + 5][k] == "#":
                    c = C.lerp(INK, INK_L, 0.6 if ry == -5 else 0.0)
                    if rnd(k, ry, 931) > 0.86: c = C.lerp(c, PAPER, 0.45)
            elif ry > 16:                                         # the reward strip
                b = ry - 16
                if 2 <= b <= 5 and XL + 3 <= x <= XR - 3:
                    c = BAND_L if b == 2 else BAND_D if b == 5 else BAND
                    if rnd(k, b, 941) > 0.88: c = C.lerp(c, PAPER_D, 0.5)
                    if b in (3, 4) and MARKS[(k + 5) % 16] == "#" and G.PX0 <= x <= G.PX1:
                        c = PAPER_HI if b == 3 else PAPER_L
            if ry < 0:                                            # the lantern's glow on the head, at the two ends
                d = min(math.hypot(x - XL - 6, (y - YT - 2) * 1.6) / 21, math.hypot(x - XR + 5, (y - YT - 2) * 1.6) / 17)
                c = C.lerp(c, BEAM, 0.55 * breath * C.smooth(1 - d))
            if rim and (x, y) not in G.inside:                    # a torn edge: the paper's pale fibre core
                if y <= G.PY0 or x <= XL + 2:
                    c = C.lerp(PAPER_L, CORE, 0.55 + 0.45 * breath) if not on_paper(x, y - 1) else CORE
                else: c = C.lerp(CORE, PAPER_D, 0.3)
            P(x, y, c)

    # stains and a crease in the margins
    for a, b, r in ((XL + 6, YT + 3, 2.6), (XR - 4, YB - 3, 2.2)):
        for y in range(int(b - 4), int(b + 5)):
            for x in range(int(a - 4), int(a + 5)):
                d = math.hypot(x - a, (y - b) * 1.3)
                if d <= r and on_paper(x, y) and (x, y) not in G.inside and px[x, y][0] > 150:
                    P(x, y, C.lerp(px[x, y][:3], STAIN, 0.55 if d > r - 1 else 0.3))
    for y in range(YT + 1, YB):
        x = XR - 9 + (1 if y > G.MID else 0)
        if on_paper(x, y) and (x, y) not in G.inside and px[x, y][0] > 190:
            P(x, y, C.lerp(px[x, y][:3], PAPER_DD, 0.4)); P(x - 1, y, C.lerp(px[x - 1, y][:3], PAPER_HI, 0.5)) if (x - 1, y) not in G.inside and on_paper(x - 1, y) else None

    # the portrait: a stranger
    bx, by = XL + 3, G.PY0
    for r, row in enumerate(BOX):
        for k, v in enumerate(row):
            c = box_col(v, k, r, 951)
            if v == "#" and row[k - 1] != "#" and r not in (5,): c = INK_L
            P(bx + k, by + r, c)
    for k in range(15): P(bx + k + 1, by + 17, PAPER_D) if on_paper(bx + k + 1, by + 17) else None

    # the nails
    nail(P, XL + 3, YT + 2)
    nail(P, XR - 6, YT + 2)

    # the loose corner: its underside, folded over the poster
    cx0, cy0 = XL, YB
    for a in range(curl + 1):
        for b in range(curl + 1):
            if a + b < curl: continue
            x, y = cx0 + a, cy0 - b
            d = a + b - curl
            c = PAPER_DD if d == 0 else PAPER_HI if d <= 1 else PAPER_L if d < curl - 1 else PAPER
            P(x, y, c)
    for a in range(curl + 2):                                     # its shadow on the paper
        for x, y in ((cx0 + curl + 1, cy0 - a), (cx0 + a, cy0 - curl - 1)):
            if on_paper(x, y) and (x, y) not in G.inside: P(x, y, PAPER_DD if px[x, y][0] > 150 else px[x, y][:3])

    # the seal
    sx, sy, R, rot = G.PX1 + 7.0, G.MID + 0.5, 8.5, -0.22
    for y in range(int(sy - R - 2), int(sy + R + 3)):
        for x in range(int(sx - R - 3), int(sx + R + 4)):
            if not on_paper(x, y): continue
            ink = seal_ink(x + 0.5 - sx, y + 0.5 - sy, R, rot, 861, 1.0 if hit else 0.0, wear=0.90)
            if ink is None: continue
            P(x, y, seal_col(ink, px[x, y][:3], fresh, (x, y) not in G.inside))
    # specks of ink thrown out by the stamp
    k = (i - STAMP_AT) % N
    if 1 <= k <= 3:
        for n, ang in enumerate((-2.5, -1.9, -0.9, -0.2, 0.5, 1.2, 2.3, 2.9)):
            d = R + 1.5 + 2.2 * k + (n % 3)
            x, y = int(sx + d * math.cos(ang)), int(sy + d * math.sin(ang) * 0.85 + 0.25 * k * k)
            if (k == 3 and n % 2) or (x, y) in G.inside: continue
            P(x, y, SEAL_L if k == 1 else SEAL)
            if k == 1: P(x - (1 if math.cos(ang) > 0 else -1), y, SEAL)
    # the wooden stamp
    if i in STAMP_Y:
        oy = STAMP_Y[i]
        for r, row in enumerate(STAMPER[:-1] if hit else STAMPER):
            for kx, v in enumerate(row):
                yy = int(sy) - len(STAMPER) + 4 + oy + r
                if v == "." or yy < YT - STAMP_ROOM: continue      # it comes in over the top of the picture
                P(int(sx) - 7 + kx, yy, STAMPER_PAL[v])
        if hit:                                                   # pressed down: wet ink squeezed out under it
            for a in range(-8, 9):
                P(int(sx) + a, int(sy) + 4, SEAL_W if abs(a) < 6 else SEAL_L)

    # dust in the lantern's light, round the nails (the ends: nothing of it is tiled)
    for n, (x0, y0, ph) in enumerate(((XL + 1, YT - 3, 0), (XL + 8, YT - 6, 6), (G.PX0 + 3, YT - 2, 11),
                                      (XR - 2, YT - 4, 9), (XL - 3, G.MID + 2, 3))):
        t = (i + ph) % N
        x = x0 + (0, 0, 1, 1, 1, 2, 2, 2, 2, 2, 1, 1, 1, 0, 0, 0)[t]
        y = y0 + (0, 0, 0, 1, 1, 1, 1, 0, 0, 0, -1, -1, -1, -1, 0, 0)[t]
        if px[x, y][3]: continue
        P(x, y, PAPER_HI if t in (3, 4, 5) else PAPER_L, (120, 150, 190, 255, 255, 230, 190, 150, 120, 100, 90, 80, 80, 90, 100, 110)[t])
        if t in (3, 4, 5): P(x + 1, y, PAPER, 130)

    # the gem: a seal's red dot
    for a, b, c in ((-1, -2, SEAL_L), (0, -2, SEAL_L), (1, -2, SEAL),
                    (-2, -1, SEAL_L), (-1, -1, SEAL), (0, -1, SEAL_W), (1, -1, SEAL), (2, -1, SEAL_D),
                    (-2, 0, SEAL_L), (-1, 0, SEAL_W), (0, 0, SEAL_W), (1, 0, SEAL_W), (2, 0, SEAL_D),
                    (-2, 1, SEAL), (-1, 1, SEAL), (0, 1, SEAL_W), (1, 1, SEAL), (2, 1, SEAL_D),
                    (-1, 2, SEAL_D), (0, 2, SEAL_D), (1, 2, (92, 12, 20))):
        gem_put(px, G, G.DIV + a, G.MID + b, c)
    return im


# ------------------------------------------------------------------------------------------------
# The chat banner: the poster again in one chat line. Its two top rows are the torn head of lit paper, its two
# bottom rows the reward strip (rust-red print with pale marks) over the torn foot. The 14 rows between, where the
# words are written, are the paper deep in shadow: dark sepia with fibres and stains, kept dark (C.hush). Both ends
# come out into the light: the left one is the torn side with the portrait and the loose corner, the right one
# carries the seal. A nail in each top corner.
# ------------------------------------------------------------------------------------------------
CHAT_BOX = ("KKKKKKKKKKK",
            "Kbbbbbbbbbk",
            "Kbbb###bbbk",
            "Kbb#####bbk",
            "K#########k",
            "Kbb#qqq#bbk",
            "Kbb###q#bbk",
            "Kbb##q##bbk",
            "Kbbb###bbbk",
            "Kbbb#q#bbbk",
            "Kb#######bk",
            "K#########k",
            "Kkkkkkkkkkk")
CHAT_TEAR = (2, 1, 0, 0, 1, 0, 1, 2, 1, 0, 0, 1, 0, 0, 1, 2, 1, 1)     # the left side: columns missing, row by row
CHAT_WORN = (1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1)     # the right side
CHAT_SEAL = {"#": SEAL_L, "a": SEAL_L, "w": SEAL_W, "b": SEAL, "c": SEAL_D}
CHAT_DOT = ("..##b..", ".#bbbc.", "#bbwbbc", "#bwwwbc", "bbbwbbc", ".cbbbc.", "..ccc..")
CHAT_MARKS = "##.#....###..#.."
CHAT_MOTES = ((9, 5, 0), (27, 11, 2), (44, 7, 1), (58, 13, 3))        # dust: column of the tile, row, where in its drift


CHAT_SHOTS = ((14, 3, 0), (46, 14, 3))      # a tile's bullets: column of the tile, the hole's middle row, the step it hits
CHAT_HOLE = ((-1, -2), (0, -2), (1, -2), (-2, -1), (-1, -1), (0, -1), (1, -1), (2, -1), (-2, 0), (-1, 0), (0, 0), (1, 0), (2, 0),
             (-2, 1), (-1, 1), (0, 1), (1, 1), (2, 1), (-1, 2), (0, 2), (1, 2))
CHAT_RIM = ((-2, -2, 1), (-1, -3, 1), (0, -3, 1), (1, -3, 1), (-3, -1, 1), (-3, 0, 1), (2, -2, 1), (-3, 1, 0), (-2, 2, 0),
            (3, -1, 0), (3, 0, 0), (3, 1, 0), (2, 2, 0), (-1, 3, 0), (0, 3, 0), (1, 3, 0))        # 1: its lit side
CHAT_CRACKS = (((-4, 0), (-5, 1), (-6, 1)), ((4, 1), (5, 2), (6, 2), (7, 3)), ((-2, 3), (-3, 4), (-3, 5)), ((2, 3), (2, 4), (3, 5)),
               ((3, -2), (4, -3)))
CHAT_SHREDS = ((-1.6, -0.5), (1.9, -0.3), (-0.8, 0.5), (1.0, 0.7), (-2.2, 0.2), (0.4, -0.2))   # what flies off: columns and rows a step
CHAT_LIFE = (1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 0.75, 0.45, 0.2)          # how much of a hole is there, by its age in steps
CHAT_WHIP = (5, 7, 8, 8, 7, 5, 4, 6, 5, 4, 5, 4)                      # the loose corner in the gust, by step
HOLE_K = (8, 5, 4)


SOOT = (20, 14, 10)
WALL = (46, 30, 20)                                     # the hole's far inner side, where the light reaches
SPARK = ((255, 250, 214), (255, 196, 84), (246, 120, 40), (184, 54, 26), (96, 30, 18))   # a spark by its age: cooling
FLASH = ((255, 226, 130), (255, 170, 64), (246, 110, 36), (200, 56, 26))                 # the impact: centre outward


def shot(px, G, P, dim, on_paper, x0, cx, hy, age, n):
    """one bullet through the paper at (cx, hy), age steps after it hit. age 0: the impact (a hot flash, sparks
    leaving it). Then a ragged hole (black, its far inner side lit), a ring of soot, petals
    of paper bent outward by the bullet, an ember smouldering on the rim, sparks falling and cooling, shreds of
    paper tumbling down (they flip: pale face, dark face), a puff of dust, then smoke rising and curling off; the
    hole closes again from its rim (CHAT_LIFE). Everything behind the words is kept dark (dim)."""
    sd = 907 + 31 * n + 7 * ((x0 - G.TILE0) // 64)
    side = 1 if n == 0 else -1
    inside = lambda x, y: x0 <= x < min(x0 + 64, G.R0) and 0 <= y <= 17
    ok = lambda x, y: inside(x, y) and on_paper(x, y)
    life = CHAT_LIFE[age]

    def put(x, y, c, cap=0.14):
        if inside(x, y): P(x, y, dim(x, y, c, cap))

    def over(x, y, c, t, cap=0.14):
        if ok(x, y): P(x, y, dim(x, y, C.lerp(px[x, y][:3], c, t), cap))

    sparks = [(side * (0.6 + 1.9 * rnd(k, 0, sd)) * (1 if k % 3 else -1), -1.6 + 2.2 * rnd(k, 1, sd)) for k in range(7)]
    if age == 0:                                                       # the impact: a hot flash, sparks leaving
        for a in range(-4, 5):
            for b in range(-3, 4):
                d = math.hypot(a, b)
                ray = (a == 0 or b == 0 or abs(a) == abs(b)) and d < 4.3 - 1.2 * (abs(a) == abs(b))
                if d < 1.5 or ray: put(cx + a, hy + b, FLASH[min(3, int(d * 0.9))], 0.2)
        for k, (vx, vy) in enumerate(sparks):
            for t in (1.2, 2.0):
                put(round(cx + vx * t * 1.3), round(hy + vy * t * 1.3), SPARK[0 if t > 1.5 else 1], 0.16)
        return

    # the soot: a scorched ring, ragged, darkest at the hole
    for a in range(-5, 6):
        for b in range(-5, 6):
            d = math.hypot(a, b) - 0.9 * rnd(a + 9, b + 9, sd + 2)
            if 1.8 < d < 4.6:
                if ok(cx + a, hy + b):                                 # it shows on the pale paper, hardly on the print
                    u = min(1.0, C.lum(px[cx + a, hy + b][:3]) / 0.2)
                    over(cx + a, hy + b, SOOT, 0.75 * life * u * (1 - (d - 1.8) / 2.8) ** 1.3)
    # the cracks: tears running out of the hole, growing for a step
    for line in CHAT_CRACKS[:4 if n == 0 else 5][n:]:
        for k, (a, b) in enumerate(line[:len(line) if age > 1 else 2]):
            x, y = cx + a * side, hy + b * (1 if hy < 9 else -1)
            if ok(x, y):
                u = px[x, y][:3]
                over(x, y, C.hush(PAPER_D, 0.09 if k < 2 else 0.07) if C.lum(u) < 0.12 else INK, life)
    # the hole: ragged, black, the far inner side lit (the light comes from the upper left)
    r = 2.5 if life == 1.0 else 2.5 * life + 0.3
    hole = {(a, b) for a in range(-3, 4) for b in range(-3, 4)
            if math.hypot(a, b * 1.05) <= r + 0.75 * (rnd(a + 5, b + 5, sd + 3) - 0.4)}
    for a, b in hole:
        x, y = cx + a, hy + b
        if not inside(x, y) or (not on_paper(x, y) and life < 1.0): continue
        lit = (a + 1, b + 1) not in hole                               # the inner side the light reaches
        dark = (a - 1, b - 1) not in hole                              # the paper's shadow inside the hole
        c = WALL if lit and not dark else HOLE_K
        u = px[x, y][:3] if px[x, y][3] else HOLE_K
        P(x, y, C.lerp(u, c, min(1.0, life * 1.25)))
    # the petals: paper the bullet bent outward, pale where they catch the light
    if life >= 0.75:
        for k in range(5):
            ang = 2 * math.pi * (k + 0.6 * rnd(k, 3, sd)) / 5
            ln = 1 + int(rnd(k, 4, sd) * 2.2)
            for j in range(ln):
                d = r + 0.9 + j
                x, y = round(cx + d * math.cos(ang)), round(hy + d * math.sin(ang))
                if (x - cx, y - hy) in hole or not ok(x, y): continue
                pale = math.cos(ang + 2.36) > -0.2                     # the side towards the light
                put(x, y, (CORE if pale else PAPER_L) if j == 0 else PAPER_D, 0.13 if pale else 0.10)
    # an ember on the rim, smouldering: bright, then red, then out
    if 1 <= age <= 4:
        for k in range(3):
            ang = 2 * math.pi * rnd(k, 5, sd) + (0.3 if age > 2 else 0)
            x, y = round(cx + (r + 0.6) * math.cos(ang)), round(hy + (r + 0.6) * math.sin(ang))
            if k > 4 - age: continue
            put(x, y, ((255, 170, 60), (236, 84, 32), (176, 44, 24), (100, 30, 20))[age - 1], 0.16)
    # sparks: flying on, falling, cooling, with a streak behind while they are fast
    if age <= 4:
        for k, (vx, vy) in enumerate(sparks):
            if age >= 3 and k % 2: continue
            t = age + 1.2
            x, y = cx + vx * t * 1.3, hy + vy * t * 1.3 + 0.30 * t * t
            put(round(x), round(y), SPARK[age], 0.16)
            if age <= 2:
                put(round(x - vx * 0.65), round(y - vy * 0.65 - 0.3 * t), SPARK[min(4, age + 2)], 0.12)
    # shreds of paper: thrown out, then tumbling down, a pale face and a dark one in turn
    if age <= 6:
        for k, (vx, vy) in enumerate(CHAT_SHREDS):
            if age >= 5 and k % 2: continue
            t = age + 0.5
            drift = math.sin(t * 1.7 + k) * 0.8 if age > 2 else 0.0
            x = round(cx + side * vx * min(t, 2.5) * 1.6 + drift)
            y = round(hy + vy * min(t, 2.0) * 1.6 + 0.28 * t * t)
            if not inside(x, y) or (x - cx) ** 2 + (y - hy) ** 2 < 7: continue
            flip = (age + k) % 2
            put(x, y, (CORE if flip else PAPER_D) if k % 3 else (PAPER_L if flip else PAPER_DD), 0.13)
            if k % 3 == 0 and flip and inside(x + 1, y): put(x + 1, y, PAPER_D, 0.10)
    # a puff of dust, spreading and thinning
    if 1 <= age <= 3:
        for k in range(9):
            ang = 2 * math.pi * k / 9 + 0.4 * age
            d = r + 0.8 + 1.1 * age + rnd(k, 6, sd)
            x, y = round(cx + d * math.cos(ang)), round(hy + d * math.sin(ang) * 0.8 - 0.4 * age)
            if inside(x, y) and px[x, y][3]:
                C.blend(px, G, x, y, dim(x, y, PAPER_L, 0.12), (150, 100, 55)[age - 1])
    # smoke: rising off the hole, widening, curling, thinning
    if 2 <= age <= 7:
        for k in range(5):
            t = age - 2 + k * 0.7
            if t > 5.2: continue
            x = round(cx + side * (0.8 * t + 1.2 * math.sin(t * 1.25 + n)))
            y = round(hy - 1.0 - 1.15 * t)
            a = int(200 * (1 - t / 5.4) * (1 - max(0, age - 4) / 4))
            for dx in ((0,) if t < 2 else (0, side)):
                if inside(x + dx, y) and px[x + dx, y][3]:
                    C.blend(px, G, x + dx, y, dim(x + dx, y, (128, 122, 116), 0.10), a)


def chat_geo(Geo):
    return C.bar(Geo, TITLE, "scatter")


def chat_frame(G, i):
    im, px = G.canvas()
    step = i - C.CALM
    idle = i % C.CALM
    XL, XR = G.PX0 - 17, G.PX1 + 16
    curl = CHAT_WHIP[step] if step >= 0 else 4
    sx, sy, R, rot = G.PX1 + 5.0, 9.0, 7.5, -0.30
    hit = step == 2                                                # the right end's event: the stamp falls
    fresh = max(0.0, 1 - (step - 2) / 9) if step >= 2 else 0.0
    words = lambda x: G.PX0 + C.PAD - 3 <= x <= G.PX1 - C.PAD + 3

    def notch(x, y):
        xt = (x - G.TILE0) % 64
        if y == 0: return C.noise(xt, 0, 2, 2, 64, 8, 811) > 0.60
        if y == 1: return C.noise(xt, 0, 2, 2, 64, 8, 811) > 0.86
        if y == 17: return C.noise(xt, 4, 2, 2, 64, 8, 813) > 0.62
        return False

    def on_paper(x, y):
        if not (XL <= x <= XR and 0 <= y <= 17): return False
        if x - XL < CHAT_TEAR[y] or XR - x < CHAT_WORN[y]: return False
        if (x - XL) + (17 - y) < curl: return False
        return not notch(x, y)

    for y in range(18):
        for x in range(XL, XR + 1):
            if not on_paper(x, y): continue
            xt = x - G.TILE0
            lit = paper(xt, y, 64, 821, 0.0 if y < 9 else 0.12)
            # how far the paper is in the light: all of it at the two ends, only its edges along the words
            el = (G.PX0 + 2.5 + 6 * C.noise(y, 0, 3, 3, 1 << 10, 16, 871) - x) / 2.5 + 0.5
            er = (x - (G.PX1 - 9.5 + 5 * C.noise(y, 0, 3, 3, 1 << 10, 16, 873))) / 2.5 + 0.5
            e = max(0.0, min(1.0, max(el, er)))
            if y in (0, 1):
                c = lit if y == 0 else C.lerp(lit, PAPER_D, 0.35 * (1 - e))
            elif y == 16:
                c = lit
                if XL + 4 <= x <= XR - 3:
                    c = C.lerp(BAND, BAND_D, 0.6 * rnd(xt % 64 // 2, 0, 831))
                    m = (xt % 64) % 16
                    if CHAT_MARKS[m] == "#" and G.PX0 + 4 <= x <= G.PX1 - 12: c = C.lerp(PAPER_L, PAPER_HI, 0.5)
            elif y == 17:
                c = C.lerp(lit, PAPER_D, 0.45)
            else:
                g = (y - 2) / 13
                dark = C.lerp(PANEL_T, PANEL_B, g)
                n = C.noise(xt, y, 8, 5, 64, 20, 841)
                dark = C.lerp(dark, (84, 50, 26), 0.55 * C.smooth((n - 0.55) / 0.3))          # a stain, warmer
                dark = C.lerp(dark, PANEL_K, 0.5 * C.smooth((0.36 - n) / 0.25))               # a damp patch, darker
                f = rnd((xt % 64) // 3, y, 843)
                if f > 0.93: dark = C.lerp(dark, RULE, 0.32)                                   # fibres
                elif f < 0.07: dark = C.lerp(dark, PANEL_K, 0.55)
                if y == 2: dark = C.lerp(dark, PAPER_DD, 0.45)                                 # the light dies away under the head
                if y == 15: dark = C.lerp(BAND_D, PANEL_K, 0.25) if XL + 4 <= x <= XR - 3 else dark     # the strip's upper row
                dark = C.hush(dark, 0.045)
                c = C.lerp(dark, lit, e)
                if 0.25 < e < 1: c = C.lerp(c, STAIN, 0.55)                                    # the stain's tide line
                if words(x): c = C.hush(c, 0.05)
            rim = not (on_paper(x, y - 1) and on_paper(x - 1, y) and on_paper(x + 1, y) and on_paper(x, y + 1))
            if rim and (y in (0, 1) or x - XL <= 3): c = CORE                                  # the tear's pale core
            elif rim and y == 17: c = PAPER_L
            px[x, y] = tuple(c) + (255,)

    P = lambda x, y, c: C.put(px, G, x, y, c) if 0 <= y <= 17 else None
    # a crease down the left end
    for y in range(1, 17):
        x = XL + 4 + (y > 9)
        if on_paper(x, y) and px[x, y][0] > 180: P(x, y, C.lerp(px[x, y][:3], PAPER_DD, 0.35))

    # the portrait
    bx, by = G.PX0 - 11, 2
    for r, row in enumerate(CHAT_BOX):
        for k, v in enumerate(row):
            c = box_col(v, k, r, 851)
            if v == "#" and row[k - 1] != "#" and r != 4: c = INK_L
            if on_paper(bx + k, by + r): P(bx + k, by + r, c)
    for k in range(1, 12): P(bx + k, by + 13, C.lerp(px[bx + k, by + 13][:3], PAPER_DD, 0.5)) if on_paper(bx + k, by + 13) else None

    # the nails; while the banner idles one of them glints
    for n, nx in enumerate((XL + 3, XR - 5)):
        nail(lambda x, y, c: P(x, y, c) if y < 4 else None, nx, 0)
        if step < 0 and idle == 1 + 2 * n:
            P(nx, 0, (255, 248, 226)); P(nx + 1, 0, RUST_L); P(nx, 1, RUST_L)
            if on_paper(nx - 1, 0): P(nx - 1, 0, (255, 248, 226))
        elif step < 0 and idle == (2 + 2 * n) % 4:
            P(nx, 0, (255, 226, 180))

    # the loose corner, folded over
    for a in range(curl + 1):
        for b in range(curl + 1):
            if a + b < curl: continue
            d = a + b - curl
            P(XL + a, 17 - b, PAPER_DD if d == 0 else PAPER_HI if d <= 1 else PAPER_L if d < curl - 1 else PAPER)
    for a in range(curl + 2):
        for x, y in ((XL + curl + 1, 17 - a), (XL + a, 17 - curl - 1)):
            if on_paper(x, y) and x < bx: P(x, y, PAPER_DD)
    if step in (1, 2, 3):                                           # the gust: dust blown off the corner
        for k, (a, b) in enumerate(((2, 13), (5, 15), (0, 10))):
            x, y = XL + a - step - k % 2, 17 - b - step + 1 + k
            if 0 <= y <= 17 and px[x, y][3] == 0: P(x, y, PAPER_L if step < 3 else PAPER_D)

    # the seal
    for y in range(18):
        for x in range(int(sx - R - 3), int(sx + R + 4)):
            if not on_paper(x, y): continue
            ink = seal_ink(x + 0.5 - sx, y + 0.5 - sy, R, rot, 861, 1.0 if hit else 0.0)
            if ink is None: continue
            c = seal_col(ink, px[x, y][:3], fresh, x > G.PX1 - 6)
            if words(x): c = C.hush(c, 0.10)
            px[x, y] = tuple(c) + (255,)
    if 3 <= step <= 5:                                              # specks of ink
        since = step - 2
        for n, ang in enumerate((-2.6, -2.0, -1.0, -0.3, 0.4, 1.1, 2.1, 2.8)):
            d = R + 0.5 + 2.0 * since + (n % 3)
            x, y = int(sx + d * math.cos(ang)), int(sy + d * math.sin(ang) * 0.8)
            if since == 3 and n % 2: continue
            if x > G.PX1 - C.PAD + 3: P(x, y, SEAL_L if since == 1 else SEAL)

    def dim(x, y, c, cap):
        """a colour as it may be at this place: anything on the words' rows is kept dark"""
        return C.hush(c, cap) if 2 <= y <= 15 and words(x) else c

    # dust: drifting while the banner idles
    for x0 in range(G.TILE0, G.R0, 64):
        for a, b, ph in CHAT_MOTES:
            t = (idle + ph) % 4 if step < 0 else ph % 4
            x, y = x0 + a + (0, 1, 1, 0)[t], b + (0, 0, 1, 1)[t]
            if not (G.TILE0 <= x < G.R0): continue
            C.blend(px, G, x, y, C.hush(PAPER_L, 0.13), 170 if t % 2 else 120)

    # a tile's event: two bullets through the paper
    if step >= 0:
        for x0 in range(G.TILE0, G.R0, 64):
            for n, (hx, hy, at) in enumerate(CHAT_SHOTS):
                age = step - at
                if 0 <= age < len(CHAT_LIFE):
                    shot(px, G, P, dim, on_paper, x0, x0 + hx, hy, age, n)

    C.gem_pixels(px, {(G.DIV - 3 + k, G.MID - 3 + r): CHAT_SEAL[v] for r, row in enumerate(CHAT_DOT) for k, v in enumerate(row) if v != "."})
    return im
