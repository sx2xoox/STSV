"""돈벼락 (money): a rain of banknotes over a vault. A plate of dark green vault steel with a faint row of rivets, its
top and bottom edges banknote paper (currency straps); at its left end an open money bag spilling notes, at its
right end a neat stack of banded bills; banknotes flutter down over it, flipping as they fall (front: pale green
with a border, a portrait oval and numerals; back: darker green with a printed panel), and a few gold coins.

The full banner (frame): its ornaments belong to the left end (the bag, columns under PX0 + 10), the centre part
(the rain: CENTRE columns each side of CX; THEMES centre=28) and the right end (the stack, columns over PX1 - 10);
between them the plate is the same every 16 columns (tile=16).

chat_frame: its chat banner (banner_themes/chat.py), drawn for one chat line; a loop of 16 frames."""
import math, random
from .lib_a import *
from . import chat as C

TITLE, SLUG = "돈벼락 부자", "money"
GEO = dict(side=22, top=22, bot=3)
STATIC = 0
CENTRE = 28                                   # half the centre part of the full banner (THEMES centre)

# ---- colours
STEEL_T, STEEL_B, STEEL_K = (27, 60, 45), (8, 24, 19), (3, 10, 8)
STEEL_HI, STEEL_MID = (128, 170, 144), (52, 92, 72)
PAPER_W, PAPER, PAPER_S, PAPER_D = (248, 248, 222), (226, 234, 192), (176, 192, 146), (120, 140, 104)
INK_L, INK, INK_D, INK_K = (118, 188, 122), (58, 132, 78), (30, 86, 54), (14, 44, 30)
GOLD_W, GOLD_L, GOLD, GOLD_D, GOLD_K = (255, 248, 190), (255, 220, 98), (232, 168, 42), (164, 102, 24), (88, 50, 14)
SACK_W, SACK_L, SACK, SACK_D, SACK_DD, SACK_K = (246, 220, 160), (226, 186, 118), (190, 142, 80), (140, 96, 54), (96, 60, 36), (46, 26, 18)
ROPE_L, ROPE_D = (255, 226, 130), (190, 130, 50)
STRAP_W, STRAP, STRAP_D = (255, 244, 186), (240, 206, 112), (176, 132, 56)
# a banknote's inks: its front (B border, L paper, H paper where the light falls, M the oval's ring, P the portrait,
# N numerals, E its edge seen side on) and its back (b border, l ground, m the printed panel, h the panel's middle)
NOTE = {"B": (40, 112, 64), "L": (172, 226, 150), "H": (216, 248, 190), "M": (78, 156, 90), "P": (236, 252, 212),
        "N": (40, 112, 64), "E": (226, 246, 200),
        "b": (22, 74, 48), "l": (78, 150, 94), "m": (132, 196, 130), "h": (60, 124, 80)}
# the notes that stand in the bag's mouth, like cards in a hand: one upright before two lower ones, every one a
# rectangle with square corners, a border line, an oval and a numeral (8 rows, and 6 for the chat line)
FAN8 = (".....BBBBBBB.....",
        ".....BNHHHLB.....",
        "BBBBBBHHMLLBBBBBB",
        "BnnnnBHMPMLBddddB",
        "BnMMnBHMPMLBdMMdB",
        "BnMMnBHHMLLBdMMdB",
        ".BnnnBHHLLNBdddB.",
        "..BnnBHHLLLBddB..")
FAN6 = ("....BBBBBBB....",
        "BBBBBHHMLLBBBBB",
        "BnnnBHMPMLBdddB",
        "BnMnBHMPMLBdMdB",
        "BnnnBHHMLNBdddB",
        ".BnnBHHLLLBddB.")
FAN_INK = dict(NOTE, n=(140, 204, 130), d=(104, 172, 108))
DOLLAR = ("..#..", ".####", "#.#..", ".###.", "..#.#", "####.", "..#..")


def _tex(c, r, w, h, back):
    """the ink of a banknote w x h at column c, row r (h shrinks as it turns: 1 and 2 are the note seen edge on)"""
    if h == 1:
        return ("b" if back else "B") if c in (0, w - 1) else ("m" if back else "E")
    if h == 2:
        if back: return "b" if r or c in (0, w - 1) else "l"
        return "B" if r or c in (0, w - 1) else "H"
    if r in (0, h - 1) or c in (0, w - 1):
        return "b" if back else "B"
    ir, ih = r - 1, h - 2
    cc, rr = c - (w - 1) / 2, ir - (ih - 1) / 2
    big = w >= 13
    if back:
        if abs(cc) <= w // 2 - 3 and (ih < 3 or 0 < ir < ih - 1):
            return "h" if big and ih >= 5 and abs(cc) <= 1 and abs(rr) <= 1 else "m"
        return "l"
    ow = 2 if big else 1
    if ih >= 3:
        if (cc / (ow + 0.5)) ** 2 + (rr / (ih / 2 - (0 if big else 0.3))) ** 2 <= 1.0:
            if big and ih >= 5: return "P" if abs(cc) <= 1 and abs(rr) <= 1 else "M"
            return "P" if cc == 0 and rr == 0 else "M"
        if h < (7 if big else 5): return "H" if ir == 0 else "L"
        if (c, ir) in ((2, 0), (w - 3, ih - 1)): return "N"
        if big and (c, ir) in ((w - 3, 0), (2, ih - 1)): return "N"
    elif abs(cc) <= ow:
        return "M"
    return "H" if ir == 0 else "L"


# the poses of a note turning over as it flies: (rows: 0 full height, 1 half turned, 2 edge on; slant; back?; bend)
#   bend (only edge on): 1 its ends hang, 2 its ends lift
POSES = ((0, 0.0, 0, 0), (1, 0.5, 0, 0), (2, 0.0, 0, 2), (1, -0.5, 1, 0),
         (0, 0.0, 1, 0), (1, 0.5, 1, 0), (2, 0.0, 1, 1), (1, -0.5, 0, 0))
HEIGHTS = {3: (3, 2, 1), 5: (5, 4, 2), 7: (7, 5, 2)}
TURN16 = (0, 0, 0, 1, 2, 3, 4, 4, 4, 4, 5, 6, 7, 0, 0, 0)       # a whole turn in 16 frames, lingering on its faces
SHADOW = (8, 44, 28)


def _bend(kind, c, w):
    e = 2 if w < 13 else 3
    if kind == 1: return 1 if c < e or c >= w - e else 0
    if kind == 2: return -1 if c < e or c >= w - e else 0
    return 0


def note(plot, cx, cy, w, hmax, pose, shade=None):
    """a banknote about (cx, cy) in one of the eight POSES; plot(x, y, colour); shade(ink, colour) -> colour.
    Seen flat it has a crease (its right third in shade) and two dog-eared corners; half turned it is a slanted
    strip, darker when it leans away from the light; edge on it is a bent line"""
    hk, slant, back, bend = POSES[pose % 8]
    h = HEIGHTS[hmax][hk]
    x0, y0 = int(round(cx)) - w // 2, int(round(cy)) - h // 2
    crease = w - 1 - w // 3
    for r in range(h):
        sh = int(math.floor(slant * (r - (h - 1) / 2) + 0.5))
        for c in range(w):
            if hk == 0 and (c, r) in ((w - 1, 0), (0, h - 1)): continue
            k = _tex(c, r, w, h, back)
            col = NOTE[k]
            if hk == 0 and c > crease: col = lerp(col, SHADOW, 0.20)
            elif hk == 0 and c == crease and k in "LH": col = NOTE["P"]
            elif hk == 0 and c == crease and k in "lm": col = NOTE["m"] if k == "l" else lerp(NOTE["m"], NOTE["P"], 0.4)
            if hk == 1 and slant < 0: col = lerp(col, SHADOW, 0.16)
            fold = 0
            if hk == 1 and w >= 11:                          # half turned it is folded: its far third stands up
                far = c > crease if slant > 0 else c < w - 1 - crease
                if far: fold, col = -1, lerp(col, NOTE["P"] if not back else NOTE["m"], 0.30)
            if shade: col = shade(k, col)
            plot(x0 + c + sh, y0 + r + _bend(bend, c, w) + fold, col)


def coin(plot, cx, cy, turn=0, r=1):
    """a gold coin about (cx, cy): r=1 three pixels across, r=2 five; turn 0 face on, 1 half turned, 2 edge on"""
    cx, cy = int(round(cx)), int(round(cy))
    if r == 1:
        for a in ((-1, 0, 1) if turn == 0 else (0,)):
            for b in (-1, 0, 1):
                c = GOLD_L if a + b < 0 else GOLD if a + b == 0 else GOLD_D
                if (a, b) == (0, 0) and turn == 0: c = GOLD_W
                if (a, b) == (-1, -1): c = GOLD
                if (a, b) == (1, 1): c = GOLD_K
                plot(cx + a, cy + b, c)
        return
    half = (2, 1, 0)[turn]
    for b in range(-2, 3):
        for a in range(-half, half + 1):
            if turn == 0 and abs(a) == 2 and abs(b) == 2: continue
            if turn == 1 and abs(b) == 2 and a: continue
            rim = abs(b) == 2 or abs(a) == half
            c = (GOLD_L if a + b < 0 else GOLD_D) if rim else GOLD
            if not rim and a + b < 0: c = GOLD_W if (a, b) == (-1, -1) or turn else GOLD_L
            if turn == 0 and (a, b) == (0, 0): c = GOLD_D
            if turn == 0 and (a, b) == (1, 1): c = GOLD
            if turn == 2: c = GOLD_W if b < -1 else GOLD_L if b < 1 else GOLD_D
            plot(cx + a, cy + b, c)


# ------------------------------------------------------------------------------------------------
# The two end ornaments, shared by both banners
# ------------------------------------------------------------------------------------------------

def bag(plot, cx, bot, rows=13, wide=7.0, puff=0, fan=1.0):
    """an open money bag: its foot on row bot, cx its middle column; rows from its rim to its foot. Burlap lit from
    the upper left, a rope round its neck, a $ on its belly, and banknotes standing out of its mouth.
    puff: 1 while it throws notes (its mouth wider, its belly a little fuller)"""
    top = bot - rows + 1
    neck = 2
    prof = []
    for r in range(rows):
        if r < neck: hw = wide * 0.52 + (0.6 if r == 0 else 0) + (0.6 if puff else 0)
        elif r == neck: hw = wide * 0.40
        else:
            v = (r - neck) / (rows - 1 - neck)
            hw = wide * (1 - abs((v - 0.6) / 0.6) ** 2.6) ** 0.5 if v < 0.6 else wide * (1 - 0.34 * ((v - 0.6) / 0.4) ** 2.5)
            hw = max(hw, wide * 0.5) + (0.4 if puff and 0.3 < v < 0.8 else 0)
        prof.append(hw)
    body = {}
    for r, hw in enumerate(prof):
        for x in range(int(math.floor(cx - hw + 0.5)), int(math.floor(cx + hw + 0.5)) + 1):
            body[(x, top + r)] = r
    if fan:                                                  # the notes standing in its mouth
        art = FAN8 if fan >= 1 else FAN6
        for r, line_ in enumerate(art):
            for k, v in enumerate(line_):
                if v != ".": plot(int(cx) - len(line_) // 2 + k, top + 1 - len(art) + r, FAN_INK[v])
    for (x, y), r in body.items():
        rim = any((x + a, y + b) not in body for a, b in DIRS4)
        dx, v = (x - cx) / wide, (r - neck) / (rows - 1 - neck)
        lit = -dx * 0.9 - (v - 0.35) * 0.8                   # light from the upper left
        if r == 0:
            c = SACK_DD if abs(x - cx) < prof[0] - 1 else SACK_L          # the dark of its open mouth
            if rim and abs(x - cx) >= prof[0] - 1: c = SACK_L
        elif r < neck: c = SACK_W if lit > 0.5 else SACK_L if lit > -0.1 else SACK
        elif r == neck: c = ROPE_L if dx < 0.05 else ROPE_D
        else:
            c = SACK_W if lit > 0.72 else SACK_L if lit > 0.30 else SACK if lit > -0.30 else SACK_D
            if rim: c = SACK_K if (dx > 0.2 or v > 0.8) else SACK_DD
            elif r == neck + 1: c = SACK_D if int(x - cx) % 3 else SACK                # the gathers under the rope
            elif r == neck + 2 and int(x - cx) % 4 == 2: c = SACK_D
        plot(x, y, c)
    plot(int(cx + prof[neck] + 1.5), top + neck, ROPE_D)      # the rope's knot and its ends
    plot(int(cx + prof[neck] + 2.5), top + neck + 1, ROPE_L)
    plot(int(cx + prof[neck] + 1.5), top + neck + 2, ROPE_D)
    sy = top + neck + 3 + max(0, (rows - neck - 4 - 7) // 2)
    for r, line_ in enumerate(DOLLAR):                         # the $
        for k, v in enumerate(line_):
            if v == "#": plot(int(cx) - 2 + k, sy + r, INK_D if r else INK)


def bundle(plot, x0, y0, w=15, face=False, lift=0):
    """a banded bundle of bills, w columns from x0: three rows of paper edges from row y0 (lit from the upper left),
    a strap round it a third along; face: the top note shows (4 more rows over it, in perspective, with its oval
    and numerals); lift: 1 = lit (a note has just landed on it)"""
    sx = x0 + 3                                              # the strap's first column (3 wide)
    for r in range(3):
        for c in range(w):
            x = x0 + c
            if c in (0, w - 1): col = INK_K
            elif sx <= x < sx + 3: col = ((STRAP_W, STRAP, STRAP_D), (STRAP, STRAP, STRAP_D), (STRAP_D, STRAP_D, GOLD_K))[r][x - sx]
            elif x == sx + 3: col = (PAPER_S, PAPER_D, PAPER_D)[r]                   # the strap's shadow
            else:
                col = (PAPER_W, PAPER, PAPER_S)[r]
                if c >= w - 4: col = (PAPER, PAPER_S, PAPER_D)[r]
                if r == 1 and c % 3 == 1 and c < w - 4: col = PAPER_S                # sheets
            plot(x, y0 + r, col)
    if face:
        for r in range(4):                                   # the top note, lying on it: rows y0 - 4 .. y0 - 1
            for c in range(w):
                k = _tex(c, r, w, 5, False)
                col = NOTE[k]
                if sx <= x0 + c < sx + 3: col = (STRAP_W, STRAP, STRAP_D)[x0 + c - sx] if r else STRAP_D
                elif x0 + c == sx + 3 and r: col = lerp(col, SHADOW, 0.3)
                elif lift and k in "LH": col = NOTE["P"]
                plot(x0 + c + (1 if r == 0 else 0), y0 - 4 + r, col) if not (r == 0 and c == w - 1) else None


def stack(plot, x0, bot, n=3, w=15, lift=0):
    """a neat stack of n banded bundles standing on row bot, its first column x0 (each a touch off the one under it)"""
    offs = (0, 1, 0, 1, 0)
    for k in range(n):
        y0 = bot - 2 - 4 * k
        top = k == n - 1
        for c in range(w): plot(x0 + offs[k] + c, y0 + 3, INK_K) if k else None         # the dark between two bundles
        bundle(plot, x0 + offs[k], y0 - (lift if top else 0), w, face=top, lift=lift)
        if top and lift:
            for c in range(w): plot(x0 + offs[k] + c, y0 + 2, INK_K)


# ------------------------------------------------------------------------------------------------
# The full banner
# ------------------------------------------------------------------------------------------------
# the rain: (zone, column from the zone's anchor, frames it is ahead, sway, where in its turn it starts, the row
#   under the plate's top where it is out of sight: behind the plate, the bag or a stack)
#   zones: 0 the left end (anchor PX0), 1 the centre part (anchor CX), 2 the right end (anchor PX1)
RAIN = ((1, -19, 0, 1.6, 0, 2), (1, -6, 9, 1.2, 3, 2), (1, 7, 4, 1.8, 5, 2), (1, 19, 12, 1.4, 2, 2),
        (1, -12, 6, 1.0, 6, 2), (1, 13, 15, 1.2, 1, 2),
        (0, -9, 5, 0.5, 4, 10), (0, -9, 13, 0.5, 7, 10), (2, 4, 2, 1.2, 2, 2), (2, 13, 10, 0.5, 5, 10))
COINS = ((1, -1, 2), (1, 23, 11), (0, -9, 8), (2, 11, 6))        # falling coins: zone, column, frames ahead


def frame(G, i):
    im, px = G.canvas()
    plot = lambda x, y, c: put(px, G, x, y, c)
    anchor = (G.PX0, G.CX, G.PX1)
    # ---- the rain, behind the plate: every note falls from the sky to behind the plate in the 16 frames
    for zone, dx, ahead, sway, pose0, drop in RAIN:
        p = (i + ahead) % N
        y = G.PY0 - 24 + p * (24 + drop) / 15
        x = anchor[zone] + dx + sway * math.sin(2 * math.pi * (p / N) * 1.5 + dx)
        pose = TURN16[(p + 2 * pose0) % 16]
        if p == 0: pose = 2 if POSES[pose][2] == 0 else 6                 # it comes in edge on
        note(plot, x, y, 11, 5, pose)
    for zone, dx, ahead in COINS:
        p = (i + ahead) % N
        y = G.PY0 - 22 + p * 1.75 + 0.03 * p * p
        coin(plot, anchor[zone] + dx, y, (0, 1, 2, 1)[(p + dx) % 4], r=2)
    # ---- the plate: vault steel, a faint row of rivets, banknote paper along its edges
    def fill(x, y, g):
        c = lerp(STEEL_T, STEEL_B, g)
        k = (x - G.PX0) % 16
        c = lerp(c, (44, 84, 64), 0.15 * C.noise(x - G.PX0, y, 8, 1, 16, 17, 31))      # brushed
        for y0, k0 in ((G.PY0 + 2, 3), (G.PY1 - 3, 11)):                                 # rivets
            if (k, y) == (k0, y0): c = (104, 156, 126) if (i + k0) % 16 < 2 else (58, 104, 80)
            elif (k, y) in ((k0 + 1, y0), (k0, y0 + 1)): c = (34, 70, 54)
            elif (k, y) == (k0 + 1, y0 + 1): c = STEEL_K
        return c
    def trim(x, y):
        k = (x - G.PX0) % 8
        if y == G.PY0: return INK if k == 7 else PAPER_W if k % 2 else PAPER
        if y == G.PY1: return INK_D if k == 7 else PAPER_S if k % 2 else PAPER_D
        return PAPER if y < G.MID else PAPER_S if y == G.MID else PAPER_D
    def bevel(x, y):
        k = (x - G.PX0) % 8
        if y == G.PY0 + 1: return INK_D if k == 7 else INK_L if k in (2, 3, 4) else INK
        if y == G.PY1 - 1: return INK_K if k == 7 else INK if k in (2, 3, 4) else INK_D
        return INK if y < G.MID else INK_D
    plate(px, G, fill, None, bevel=bevel, trim=trim)
    # ---- the gem: a small gold coin
    for a, b, c in ((-1, -2, GOLD_L), (0, -2, GOLD_W), (1, -2, GOLD_L), (-2, -1, GOLD_L), (-1, -1, GOLD_W), (0, -1, GOLD_L), (1, -1, GOLD), (2, -1, GOLD),
                    (-2, 0, GOLD_L), (-1, 0, GOLD_L), (0, 0, GOLD_D), (1, 0, GOLD), (2, 0, GOLD_D),
                    (-2, 1, GOLD), (-1, 1, GOLD), (0, 1, GOLD), (1, 1, GOLD_L), (2, 1, GOLD_D), (-1, 2, GOLD_D), (0, 2, GOLD_D), (1, 2, GOLD_K)):
        gem_put(px, G, G.DIV + a, G.MID + b, c)
    # ---- the ends: the bag before the left point, the stack before the right one, coins at their feet
    bag(plot, G.PX0 - 9, G.PY1 + 2, rows=16, wide=8.4)
    coin(plot, G.PX0 + 3, G.PY1 + 1, 0, r=2)
    coin(plot, G.PX0 - 20, G.PY1 + 1, 0, r=1)
    land = (i + 2) % N in (15, 0)                                      # the note over the stack has just come down
    stack(plot, G.PX1 + 6, G.PY1 + 1, n=2, w=13)                         # a lower stack behind it
    stack(plot, G.PX1 - 3, G.PY1 + 1, n=4, w=15, lift=1 if land else 0)
    # glints, in turn: the coin by the bag, the stack's strap, the coin by the stack
    for k, (x, y) in enumerate(((G.PX0 + 2, G.PY1), (G.PX1 + 1, G.PY1 - 14), (G.PX1 - 6, G.PY1))):
        ph = (i + 5 * k) % N
        if ph < 4:
            r = (1, 2, 2, 1)[ph]
            put(px, G, x, y, (255, 255, 255))
            for q in range(1, r + 1):
                for a, b in DIRS4: put(px, G, x + a * q, y + b * q, GOLD_W if q < r or r == 1 else GOLD_L)
    coin(plot, G.PX1 - 6, G.PY1 + 1, 0, r=2)
    coin(plot, G.PX1 + 15, G.PY1 + 1, 0, r=1)
    return im


# ------------------------------------------------------------------------------------------------
# The chat banner: money tossed in the air on a windy day, before the vault's door. A bar of dark green steel
# (brushed, a faint row of rivets under its upper edge and over its lower one, a seam every 64 columns) between two
# currency straps: each edge is a row of banknotes laid end to end, 15 columns each with a gap of one (so the
# outline is notched), their oval in the middle. A steel jamb closes each end. Before the left one stands an open
# money bag, notes in its mouth; after the right one a neat stack of banded bundles.
# A loop of 16 frames, the whole banner in step. Banknotes drift all over the bar all the time, each like a falling
# leaf: it slides to one side, stalls and turns over (edge on), slides back showing its other face, sinking all the
# while (one rises in an updraft); near ones are large and bright, far ones small and dim, and a breeze pushes the
# whole lot a little to and fro. They come in over the top edge and leave under the bottom one, so the loop has no
# seam. Gold coins fall straight through them, fast. The bag puffs and a note leaves its mouth and is carried up
# and away; the top note of the stack lifts and flaps.
# The words: the theme's letters have a dark outline (CHAT_TINT), so a note behind them may be mid-bright: in the
# text rows a near note is capped at luminance 0.30, a middle one at 0.22, a far one at 0.15; on the straps and at
# the two ends they are fully bright. The steel itself stays under 0.05.
# Tiling: the tile is 64 columns of two lanes of 32; no note ever crosses a lane's side, and the plate grows by 32
# columns a step (grow), so the fill always ends on a lane's side and nothing is cut where it meets the right end.
# ------------------------------------------------------------------------------------------------
CHAT_TINT = dict(title=((244, 255, 226), (150, 226, 130)), nick=((255, 250, 210), (255, 206, 90)), outline=(8, 28, 16))
LANE = 32
# a note's size: (columns, rows, luminance cap in the text rows, how much of its colour is kept there)
CHAT_SIZE = {"near": (13, 7, 0.30, 0.62), "mid": (11, 5, 0.22, 0.54), "far": (7, 3, 0.15, 0.46)}
# the notes of a tile: (size, column of its middle in the tile, sway, swings in a fall, where in its swing it comes in,
#   notes on this way at a time (a fall takes 16 frames for each), frames it is ahead, rising?)
CHAT_NOTES = (("far", 8, 2.5, 1.5, 0.3, 2, 3, 0), ("far", 24, 2.5, 2.0, 2.0, 2, 11, 0),
              ("far", 44, 3.0, 1.5, 4.1, 2, 6, 1), ("far", 56, 1.5, 1.0, 1.2, 1, 9, 0),
              ("mid", 20, 3.8, 2.0, 1.0, 2, 0, 0), ("mid", 52, 3.8, 1.5, 3.3, 2, 13, 0),
              ("near", 15, 5.0, 1.5, 5.0, 2, 8, 0), ("near", 48, 6.0, 2.0, 0.0, 2, 4, 0))
CHAT_COINS = ((3, 5), (29, 1), (36, 6), (61, 2))                  # falling coins: column in the tile, frames ahead


def chat_geo(Geo):
    return Geo(TITLE, tile=C.TILE, pointed=False, grow=LANE)


def _phase(G, x):
    """the column of the 16-column rhythm a plate column is on: the tile's own up to the right end, which starts a
    cell of its own"""
    return x - G.TILE0 if x < G.R0 else x - G.R0


def _leaf(size, t, sway, swings, phase, rising=0, drift=1.0):
    """where a falling note is t of the way through its fall (0 .. 1): (column off its middle, row, pose). It
    swings like a leaf: fastest and flat in the middle of a swing, stalling and edge on at its ends, where it
    turns over; it sinks most while it slides and hangs a moment as it turns"""
    w, h = CHAT_SIZE[size][:2]
    th = 2 * math.pi * swings * t + phase
    v = math.cos(th)                                         # how fast it slides, and which way
    y = -(h / 2 + 1.5) + t * (C.ROWS + h + 3) - 0.9 * math.sin(2 * th) / max(1.0, swings)
    if rising: y = C.ROWS - 1 - y
    face = v > 0
    if abs(v) > 0.72: pose = 0 if face else 4
    elif abs(v) > 0.30: pose = (1 if face else 5) if (math.sin(th) < 0) == face else (7 if face else 3)
    else: pose = 2 if face else 6
    return sway * math.sin(th), y, pose


def chat_frame(G, i):
    im, px = G.canvas()
    bright0, bright1 = G.PX0 + 9, G.PX1 - 10                 # notes are fully bright up to / from these columns
    # the canonical picture's last tile is not a whole one; its last strap cell is drawn as a shorter note
    tail = (G.R0 - G.TILE0) % 16
    if tail < 6: tail = 0
    for (x, y) in G.inside:
        p = _phase(G, x)
        k, k64 = p % 16, p % 64
        ry = y - G.PY0
        d = min(x - G.PX0, G.PX1 - x)
        n = 16                                                   # this strap note's length (15 and a gap)
        if tail and G.R0 - tail <= x < G.R0: k, n = x - (G.R0 - tail), tail
        mid = (n - 2) // 2
        if d < 3:                                                # the jamb
            if d == 0 and ry in (0, 17): continue
            g = ry / 17
            c = (STEEL_K, C.lerp(STEEL_HI, STEEL_MID, g), C.lerp(STEEL_MID, (20, 46, 36), g))[d]
            if d > 0 and ry in (0, 17): c = STEEL_K
            if d > 0 and ry in (4, 13): c = (190, 220, 200) if d == 1 else STEEL_K     # a bolt
        elif ry in (0, 17):                                      # a strap's outer row: the notes' paper
            if k == n - 1: continue                              # the gap between two notes
            top = ry == 0
            c = (INK if top else INK_D) if k in (0, n - 2) else (PAPER_W if top else PAPER_S)
            if k in (mid - 1, mid + 1): c = INK_L if top else INK
            if k == mid: c = INK if top else INK_D
            if k in (2, n - 4): c = PAPER if top else PAPER_D
        elif ry in (1, 16):                                      # its inner row: the print
            top = ry == 1
            if k == n - 1: c = INK_K
            elif k in (0, n - 2): c = INK_D if top else INK_K
            elif k in (mid - 1, mid + 1): c = INK if top else INK_D
            elif k == mid: c = PAPER_W if top else PAPER_S
            else: c = (INK_L if top else INK) if k % 2 else (PAPER if top else PAPER_D)
        else:
            g = (ry - 2) / 13
            c = C.lerp(STEEL_T, STEEL_B, g)
            c = C.lerp(c, (52, 96, 74), 0.30 * C.noise(p, ry, 16, 1, 64, 18, 77))       # brushed
            if ry in (2, 15): c = C.lerp(c, (0, 0, 0), 0.55)                           # the strap's shadow
            if k64 == 0 and d > 3: c = C.lerp(c, (0, 0, 0), 0.6)                       # a seam
            if k64 == 1 and d > 3: c = C.lerp(c, (70, 120, 92), 0.35)
            c = C.hush(c, 0.045)
            for r0 in (3, 13):                                   # the rivets: a faint row under each strap
                if k in (7, 8) and ry in (r0, r0 + 1):
                    lit = k == 7 and ry == r0
                    if lit and (p // 16 + i // 4) % 4 == 0: c = (62, 108, 84)          # one glints in turn
                    else: c = (56, 100, 78) if lit else (30, 62, 48) if (k == 8) != (ry == r0 + 1) else (2, 8, 6)
        px[x, y] = tuple(c) + (255,)

    def plotter(size, x0=None, x1=None):
        """plot(x, y, colour) for a note of this size: fully bright on the straps and at the two ends, capped over
        the words; only on the plate between the jambs (x0 .. x1: the columns it may be drawn on)"""
        cap, keep = CHAT_SIZE[size][2:]
        lo = G.PX0 + 3 if x0 is None else x0
        hi = G.PX1 - 3 if x1 is None else x1
        def plot(x, y, c):
            if not (G.PY0 <= y <= G.PY1 and lo <= x <= hi): return
            ry = y - G.PY0
            if bright0 < x < bright1:
                if 3 <= ry <= 14: c = C.hush(tuple(int(v * keep) for v in c), cap)
                elif ry in (2, 15): c = C.hush(tuple(int(v * (keep + 1) / 2) for v in c), min(0.45, cap * 1.5))
                elif size == "far": c = C.lerp(c, STEEL_B, 0.35)
            elif size == "far": c = C.lerp(c, STEEL_B, 0.35)
            C.put(px, G, x, y, c)
        return plot

    # the notes in the air over the tiles: far ones first. A lane is drawn where it is whole (in the canonical
    # picture the last one is not: there only what fits before the right end)
    breeze = 1.2 * math.sin(2 * math.pi * i / N)
    for size, col, sway, swings, phase, many, ahead, rising in CHAT_NOTES:
        w, h = CHAT_SIZE[size][:2]
        for x0 in range(G.TILE0, G.R0, C.TILE):
            if x0 + col + sway + w // 2 + 3 >= G.R0: continue
            for j in range(many):
                t = ((i + ahead) % N + N * j) / (N * many)
                dx, y, pose = _leaf(size, t, sway, swings, phase, rising)
                note(plotter(size, G.TILE0, G.R0 - 1), x0 + col + dx + breeze * (0.5 if size == "far" else 1), G.PY0 + y, w, h, pose)

    def plot_coin(x, y, c):
        if not (G.PY0 <= y <= G.PY1 and G.PX0 + 3 <= x <= G.PX1 - 3): return
        if bright0 < x < bright1 and 2 <= y - G.PY0 <= 15: c = C.hush(c, 0.30)
        C.put(px, G, x, y, c)
    for col, ahead in CHAT_COINS:                                # coins: straight down, twice a loop
        for x0 in range(G.TILE0, G.R0, C.TILE):
            if x0 + col + 2 >= G.R0: continue
            q = (i + ahead) % 8
            coin(plot_coin, x0 + col, G.PY0 - 2 + q * 3.0, (0, 1, 2, 1)[q % 4])

    # the left end: the bag puffs twice a loop, and each time a note leaves its mouth, slides out from behind the
    # notes standing in it, and is carried up and away over the top edge; a coin at its foot
    mouth = G.PX0 - 12
    for size, ahead, sway in (("near", 0, 2.0), ("mid", 8, -1.6)):
        q = (i + ahead) % N
        w, h = CHAT_SIZE[size][:2]
        x = mouth + 3 + 1.25 * q + sway * math.sin(q * 0.8)
        y = 5.5 + 0.35 * q - 0.062 * q * q
        v = math.cos(q * 0.8)
        pose = (0 if abs(v) > 0.7 else 1 if v > 0 else 7) if q % 8 < 5 else (2, 3, 4)[q % 8 - 5]
        if q < 2: pose = 2
        note(plotter(size, G.PX0 - 22, G.TILE0 - 1), x, G.PY0 + y, w, h, pose)
    # a far note that turns in the air over the jamb
    dx, y, pose = _leaf("far", ((i + 5) % N) / N, 2.0, 1.0, 2.2)
    note(plotter("far", G.PX0 + 3, G.TILE0 - 1), G.PX0 + 10 + dx, G.PY0 + y, 7, 3, pose)
    plot = lambda x, y, c: C.put(px, G, x, y, c) if G.PY0 <= y <= G.PY1 else None
    puff = i % 8 < 2
    bag(plot, G.PX0 - 12, G.PY1, rows=12 if i % 8 == 0 else 13, wide=7.6 if puff else 7.0, puff=1 if puff else 0, fan=0.72)
    coin(plot, G.PX0 - 2, G.PY1 - 1, 0, r=1)
    coin(plot, G.PX0 - 21, G.PY1 - 1, 0, r=1)
    # the right end: a far note and a middle one in the air before the jamb, then the stack; its top note lifts in
    # the wind and flaps
    dx, y, pose = _leaf("far", ((i + 12) % N) / N, 2.0, 1.5, 0.6)
    note(plotter("far", G.R0, G.PX1 - 3), G.PX1 - 9 + dx, G.PY0 + y, 7, 3, pose)
    dx, y, pose = _leaf("mid", ((i + 2) % N) / N, 0.6, 1.0, 4.0)
    note(plotter("mid", G.R0 + 1, G.PX1 - 3), G.PX1 - 9 + dx, G.PY0 + y, 11, 5, pose)
    stack(plot, G.PX1 + 4, G.PY1, n=3, w=15)
    coin(plot, G.PX1 + 21, G.PY1 - 1, 0, r=1)
    pose, a, b = ((0, 0, 0), (0, 0, 0), (1, 0, -1), (1, 1, -2), (2, 1, -3), (2, 1, -3), (7, 0, -2), (0, 0, -1),
                  (0, 0, 0), (1, 0, -1), (2, 1, -2), (7, 0, -2), (7, 0, -1), (0, 0, 0), (0, 0, 0), (0, 0, 0))[i]
    note(plot, G.PX1 + 4 + 7 + a, G.PY0 + 4 + b, 13, 5, pose)
    # the gem: a small gold coin
    GEM = ("..LWL..", ".LWLLG.", "LWLDLGG", "LLDLDGD", "LLLDGGD", ".GGGGD.", "..DDK..")
    pal = {"W": GOLD_W, "L": GOLD_L, "G": GOLD, "D": GOLD_D, "K": GOLD_K}
    C.gem_pixels(px, {(G.DIV - 3 + c, G.MID - 3 + r): pal[v] for r, line_ in enumerate(GEM) for c, v in enumerate(line_) if v != "."})
    return im
