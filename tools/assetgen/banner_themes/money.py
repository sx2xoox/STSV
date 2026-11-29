"""돈벼락 (money): a rain of banknotes over a vault. A plate of dark green vault steel with a faint row of rivets, its
top and bottom edges banknote paper (currency straps); at its left end an open money bag spilling notes, at its
right end a neat stack of banded bills; banknotes flutter down over it, flipping as they fall (front: pale green
with a border, a portrait oval and numerals; back: darker green with a printed panel), and a few gold coins.

The full banner (frame): its ornaments belong to the left end (the bag, columns under PX0 + 10), the centre part
(the rain: CENTRE columns each side of CX; THEMES centre=28) and the right end (the stack, columns over PX1 - 10);
between them the plate is the same every 16 columns (tile=16).

chat_frame: its chat banner (banner_themes/chat.py), drawn for one chat line; timeline "gust"."""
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
        "b": (22, 74, 48), "l": (70, 140, 88), "m": (112, 176, 114), "h": (56, 118, 76)}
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
        if (cc / (ow + 0.5)) ** 2 + (rr / (ih / 2)) ** 2 <= 1.0:
            if big and ih >= 5: return "P" if abs(cc) <= 1 and abs(rr) <= 1 else "M"
            return "P" if cc == 0 and rr == 0 else "M"
        if (c, ir) in ((2, 0), (w - 3, ih - 1)): return "N"
        if big and (c, ir) in ((w - 3, 0), (2, ih - 1)): return "N"
    elif abs(cc) <= ow:
        return "M"
    return "H" if ir == 0 else "L"


# the poses of a note turning over as it flies: (rows at full height 5 / 7, slant, back?, bend)
#   bend: 0 flat, 1 its ends hang, 2 its ends lift, 3 left end up and right end down, 4 the other way
POSES = ((0, 0.0, 0, 3), (1, 0.6, 0, 2), (2, 0.0, 0, 1), (1, -0.6, 1, 2),
         (0, 0.0, 1, 4), (1, 0.6, 1, 1), (2, 0.0, 1, 2), (1, -0.6, 0, 1))
HEIGHTS = {5: (5, 4, 2), 7: (7, 5, 2)}


def _bend(kind, c, w):
    e = 2 if w < 13 else 3
    if kind == 1: return 1 if c < e or c >= w - e else 0
    if kind == 2: return -1 if c < e or c >= w - e else 0
    if kind == 3: return -1 if c < e else 1 if c >= w - e else 0
    if kind == 4: return 1 if c < e else -1 if c >= w - e else 0
    return 0


def note(plot, cx, cy, w, hmax, pose, shade=None):
    """a banknote about (cx, cy) in one of the eight POSES; plot(x, y, colour); shade(ink, colour) -> colour"""
    hk, slant, back, bend = POSES[pose % 8]
    h = HEIGHTS[hmax][hk]
    x0, y0 = int(round(cx)) - w // 2, int(round(cy)) - h // 2
    for r in range(h):
        sh = int(round(slant * (r - (h - 1) / 2)))
        for c in range(w):
            k = _tex(c, r, w, h, back)
            col = NOTE[k]
            if shade: col = shade(k, col)
            plot(x0 + c + sh, y0 + r + _bend(bend, c, w), col)


def coin(plot, cx, cy, turn=0, r=1):
    """a gold coin about (cx, cy): r=1 three pixels across, r=2 five; turn 0 face on, 1 half turned, 2 edge on"""
    cx, cy = int(round(cx)), int(round(cy))
    if r == 1:
        cols = ((-1, 0, 1), (0,), (0,))[turn] if turn else (-1, 0, 1)
        for a in ((-1, 0, 1) if turn == 0 else (0,)):
            for b in (-1, 0, 1):
                c = GOLD_L if a + b < 0 else GOLD if a + b == 0 else GOLD_D
                if a == 0 and b == 0 and turn == 0: c = GOLD_W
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

def bag(plot, cx, bot, rows=13, wide=7.0, puff=0, fan=True):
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
    if fan:                                                  # the notes in its mouth, fanned
        for ang, dx, ln, back in ((-0.42, -2.6, 6.4, 1), (0.50, 2.8, 6.0, 1), (0.04, 0.2, 7.6, 0)):
            ux, uy = math.sin(ang), -math.cos(ang)           # along the note, out of the bag
            pix = {}
            for y in range(top - 9, top + 2):
                for x in range(int(cx) - 10, int(cx) + 11):
                    px_, py_ = x - (cx + dx), y - (top + 1.5)
                    along, across = px_ * ux + py_ * uy, px_ * uy - py_ * ux
                    if -1 <= along <= ln and abs(across) <= 2.3:
                        pix[(x, y)] = (along, across)
            for (x, y), (along, across) in pix.items():
                rim = any((x + a, y + b) not in pix for a, b in DIRS4) and along > -0.5
                if back: c = NOTE["b"] if rim else NOTE["m"] if abs(across) < 1.0 and along < ln - 2 else NOTE["l"]
                else:
                    c = NOTE["B"] if rim else NOTE["H"] if across < -0.8 else NOTE["L"]
                    if not rim and abs(across) < 1.1 and abs(along - ln * 0.52) < 1.6: c = NOTE["M"]
                    if not rim and abs(across) < 0.6 and abs(along - ln * 0.52) < 0.6: c = NOTE["P"]
                plot(x, y, c)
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
    """a banded bundle of bills, w columns from x0, its paper edges 3 rows from row y0; face: the top note shows
    (3 more rows over it, drawn in perspective); lift: 1 = lit (a note has just landed on it)"""
    mid = x0 + w // 2
    for r in range(3):
        for c in range(w):
            x = x0 + c
            if c in (0, w - 1): col = INK_K
            elif abs(x - mid) <= 1: col = (STRAP_W, STRAP, STRAP_D)[r] if x <= mid else (STRAP, STRAP_D, GOLD_K)[r]
            elif abs(x - mid) == 2: col = (PAPER_S, PAPER_D, INK_D)[r]                # the strap's shadow
            else:
                col = (PAPER_W, PAPER if c % 2 else PAPER_S, PAPER_D)[r]
                if c == 1: col = (PAPER_W, PAPER_W, PAPER_S)[r]
                if c == w - 2: col = (PAPER_S, PAPER_D, INK_D)[r]
            plot(x, y0 + r, col)
    if face:
        for r in range(3):                                   # the top note, seen from above: rows y0 - 3 .. y0 - 1
            sh = 2 - r
            for c in range(w - 1):
                x = x0 + c + sh
                rim = r == 0 or c in (0, w - 2)
                if rim: col = NOTE["B"]
                elif abs(x - sh - mid + 1) <= 1: col = STRAP_W if lift else STRAP
                elif r == 1 and c in (2, w - 4): col = NOTE["N"]
                else: col = NOTE["P"] if lift else NOTE["H"] if r == 1 else NOTE["L"]
                plot(x, y0 - 3 + r, col)


def stack(plot, x0, bot, n=3, w=15, lift=0):
    """a neat stack of n banded bundles standing on row bot, its first column x0 (each a touch off the one under it)"""
    offs = (0, 1, 0, 1, 0)
    for k in range(n):
        y0 = bot - 2 - 4 * k
        top = k == n - 1
        if not top:
            for c in range(w): plot(x0 + offs[k] + c, y0 - 1, INK_K)                  # the shadow line between two bundles
        bundle(plot, x0 + offs[k], y0 - (lift if top else 0), w, face=top, lift=lift)
        if top and lift:
            for c in range(w): plot(x0 + offs[k] + c, y0 + 2, INK_K)
    for c in range(w + 1): plot(x0 + c, bot + 1, INK_K) if False else None


# ------------------------------------------------------------------------------------------------
# The full banner
# ------------------------------------------------------------------------------------------------
# the rain: (zone, column from the zone's anchor, frames it is ahead, sway, pose it starts in, front layer?)
#   zones: 0 the left end (anchor PX0), 1 the centre part (anchor CX), 2 the right end (anchor PX1)
RAIN = ((1, -19, 0, 1.6, 0, 0), (1, -6, 9, 1.2, 3, 0), (1, 7, 4, 1.8, 5, 0), (1, 19, 12, 1.4, 2, 0),
        (1, -12, 6, 1.0, 6, 0), (1, 13, 15, 1.2, 1, 0),
        (0, -2, 5, 1.2, 4, 0), (0, -17, 13, 1.0, 7, 0), (2, 4, 2, 1.2, 2, 0), (2, 17, 10, 1.0, 5, 0))
COINS = ((1, -1, 2), (1, 23, 11), (0, -9, 8), (2, 11, 6))        # falling coins: zone, column, frames ahead


def frame(G, i):
    im, px = G.canvas()
    plot = lambda x, y, c: put(px, G, x, y, c)
    anchor = (G.PX0, G.CX, G.PX1)
    # ---- the rain, behind the plate: every note falls from the sky to behind the plate in the 16 frames
    for zone, dx, ahead, sway, pose0, _ in RAIN:
        p = (i + ahead) % N
        y = G.PY0 - 24 + p * 1.75
        x = anchor[zone] + dx + sway * math.sin(2 * math.pi * (p / N) * 1.5 + dx)
        pose = (pose0 + (p + 1) // 2) % 8
        if p == 0: pose = 2 if POSES[pose][2] == 0 else 6                 # it comes in edge on
        dark = POSES[pose][1] > 0                                          # tilted away from the light
        note(plot, x, y, 11, 5, pose, (lambda k, c: lerp(c, (10, 50, 30), 0.14)) if dark else None)
    for zone, dx, ahead in COINS:
        p = (i + ahead) % N
        y = G.PY0 - 22 + p * 1.75 + 0.03 * p * p
        coin(plot, anchor[zone] + dx, y, (0, 1, 2, 1)[(p + dx) % 4], r=2)
    # ---- the plate: vault steel, a faint row of rivets, banknote paper along its edges
    def fill(x, y, g):
        c = lerp(STEEL_T, STEEL_B, g)
        k = (x - G.PX0) % 16
        c = lerp(c, (44, 84, 64), 0.22 * C.noise(x - G.PX0, y, 8, 1, 16, 17, 31))      # brushed
        if y in (G.PY0 + 2, G.PY1 - 2) and k % 8 == 3:                               # rivets
            glint = (i // 2 + (k // 8) * 4) % 8 == 0
            c = (96, 150, 120) if glint else (52, 98, 76)
        elif y in (G.PY0 + 3, G.PY1 - 1) and k % 8 == 3: c = STEEL_K
        elif y in (G.PY0 + 2, G.PY1 - 2) and k % 8 == 4: c = STEEL_K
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
    plate(px, G, fill, None, None, bevel=bevel, trim=trim)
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
    stack(plot, G.PX1 - 3, G.PY1 + 1, n=4, w=15, lift=1 if land else 0)
    coin(plot, G.PX1 - 7, G.PY1 + 1, 0, r=2)
    coin(plot, G.PX1 + 15, G.PY1 + 1, 0, r=1)
    return im


# ------------------------------------------------------------------------------------------------
# The chat banner: the vault's door. A bar of dark green steel (brushed, a faint row of rivets under its upper edge
# and over its lower one, a seam every 64 columns) between two currency straps: each edge is a row of banknotes laid
# end to end, 15 columns each with a gap of one (so the outline is notched), their oval in the middle. A steel jamb
# closes each end. Before the left one stands an open money bag, notes in its mouth, a coin at its foot; after the
# right one a neat stack of banded bundles.
# While it idles one banknote rocks in the air beside the bag and one beside the stack. Every two seconds the bag
# bursts: a flock of banknotes leaves its mouth and flies along the whole banner to the stack, each turning over as
# it flies; gold coins bounce along the lower edge with them, and the straps catch the light as they pass. Notes
# are bright at the two ends and dim green over the words (C.hush), so the words stay plain to read.
# ------------------------------------------------------------------------------------------------
# the flock: (columns behind the front, the row its middle flies on, the pose it starts in)
CHAT_FLOCK = ((8, 7, 1), (25, 11, 4), (39, 5, 6), (55, 9, 2), (70, 12, 7), (84, 6, 3), (100, 9, 5))
CHAT_COINS = ((17, 0.0), (47, 1.3), (63, 2.2), (92, 0.7))        # columns behind the front, where in its bounce
CHAT_ROCK = ((0, 0, 0), (7, 1, 0), (0, 0, 1), (1, -1, 0))       # an idling note's four frames: pose, column, row


def chat_geo(Geo):
    return C.bar(Geo, TITLE, "gust")


def _phase(G, x):
    """the column of the 16-column rhythm a plate column is on: the tile's own up to the right end, which starts a
    cell of its own"""
    return x - G.TILE0 if x < G.R0 else x - G.R0


def chat_frame(G, i):
    im, px = G.canvas()
    step = i - C.CALM
    idle = i % C.CALM
    behind = (lambda x: G.flow_at(x, step)) if step >= 0 else (lambda x: -1)
    bright0, bright1 = G.PX0 + 9, G.PX1 - 10                 # notes are bright up to / from these columns

    def glow(x):
        """1 where a note may be bright (the two ends), 0 over the words"""
        return max(1 - (x - bright0) / 3, (x - bright1 + 3) / 3, 0.0) if bright0 < x < bright1 else 1.0

    for (x, y) in G.inside:
        p = _phase(G, x)
        k, k64 = p % 16, p % 64
        ry = y - G.PY0
        dl, dr = x - G.PX0, G.PX1 - x
        d = min(dl, dr)
        e = C.strength(behind(x), rise=6, body=14, total=44)       # the light that runs with the flock
        if d < 3:                                                # the jamb
            if d == 0 and ry in (0, 17): continue
            g = ry / 17
            c = (STEEL_K, C.lerp(STEEL_HI, STEEL_MID, g), C.lerp(STEEL_MID, (20, 46, 36), g))[d]
            if d == 1 and ry in (0, 17): c = STEEL_K
            if d == 2 and ry in (0, 17): c = STEEL_K
            if d > 0 and ry in (4, 13): c = (190, 220, 200) if d == 1 else STEEL_K     # a bolt
        elif ry in (0, 17):                                      # a strap's outer row: the notes' paper
            if k == 15: continue                                 # the gap between two notes
            top = ry == 0
            c = (INK if top else INK_D) if k in (0, 14) else (PAPER_W if top else PAPER_S)
            if k in (6, 8): c = INK_L if top else INK
            if k == 7: c = INK if top else INK_D
            if k in (2, 12): c = PAPER if top else PAPER_D
            c = C.lerp(c, (255, 255, 255), 0.7 * e)
        elif ry in (1, 16):                                      # its inner row: the print
            top = ry == 1
            if k == 15: c = INK_K
            elif k in (0, 14): c = INK_D if top else INK_K
            elif k in (6, 8): c = INK if top else INK_D
            elif k == 7: c = PAPER_W if top else PAPER_S
            else: c = (INK_L if top else INK) if k % 2 else (PAPER if top else PAPER_D)
            c = C.lerp(c, (255, 255, 255), 0.55 * e)
        else:
            g = (ry - 2) / 13
            c = C.lerp(STEEL_T, STEEL_B, g)
            c = C.lerp(c, (52, 96, 74), 0.30 * C.noise(p, ry, 16, 1, 64, 18, 77))       # brushed
            if ry in (2, 15): c = C.lerp(c, (0, 0, 0), 0.55)                           # the strap's shadow
            if k64 == 0 and d > 3: c = C.lerp(c, (0, 0, 0), 0.6)                       # a seam
            if k64 == 1 and d > 3: c = C.lerp(c, (70, 120, 92), 0.35)
            c = C.lerp(c, (60, 130, 84), 0.22 * e)
            c = C.hush(c, 0.045 + 0.02 * e)
            for r0 in (3, 13):                                   # the rivets: a faint row under each strap
                if k in (7, 8) and ry in (r0, r0 + 1):
                    lit = k == 7 and ry == r0
                    if lit and step < 0 and (p // 16) % 4 == idle: c = (86, 140, 110)  # one glints in turn
                    else: c = (50, 94, 72) if lit else (36, 72, 56) if (k == 8) != (ry == r0 + 1) else STEEL_K
        px[x, y] = tuple(c) + (255,)

    def plot_note(x, y, c):
        """a note's pixel: only on the steel (never over a strap), bright at the ends, dim over the words"""
        if not G.PY0 + 2 <= y <= G.PY1 - 2 and G.PX0 <= x <= G.PX1: return
        if not G.PY0 <= y <= G.PY1: return
        b = glow(x)
        if b < 1: c = C.lerp(C.hush(tuple(int(v * 0.42) for v in c), 0.115), c, b)
        C.put(px, G, x, y, c)

    def plot_coin(x, y, c):
        if not G.PY0 <= y <= G.PY1: return
        if glow(x) < 1 and y < G.PY0 + 16: c = C.hush(c, 0.30)
        C.put(px, G, x, y, c)

    lx, rx = G.PX0 + 3, G.PX1 - 4                            # where the two idling notes rock
    mouth = G.PX0 - 12
    lift = 0
    if step < 0:
        for x0, k in ((lx, idle), (rx, (idle + 2) % 4)):
            pose, a, b = CHAT_ROCK[k]
            note(plot_note, x0 + a, G.PY0 + 8 + b, 13, 7, pose)
    else:
        # the flock, part by part: a note is u = its place behind the front; the time since the gust began is the
        # part's step and the steps the part starts late, so a note turns over the same way in every part
        parts = [G.FLOW0] + list(range(G.TILE0, G.R0, G.TILE)) + [G.R0]
        for n, p0 in enumerate(parts):
            p1 = G.W if p0 == G.R0 else G.TILE0 if p0 == G.FLOW0 else min(p0 + G.TILE, G.R0)
            pa = 0 if p0 == G.FLOW0 else p0
            T = step + (p0 - G.FLOW0) // 16
            clip = lambda f: (lambda x, y, c: f(x, y, c) if pa <= x < p1 else None)
            for at, row, pose0 in CHAT_FLOCK:
                x = p0 + G.FLOW * step - at
                if not pa - 8 <= x < p1 + 8: continue
                y = G.PY0 + row + (0, 1, 0, -1)[(T + at) % 4] * (1 if row < 11 else -1)
                if p0 == G.FLOW0:
                    if x < mouth + 2 or (at == 8 and step < 2): continue      # still in the bag
                    y = G.PY0 + 3 + (y - G.PY0 - 3) * C.smooth((x - mouth) / 24)
                if p0 == G.R0:
                    if x > G.PX1 + 12: continue                               # on the stack
                    y = y + (G.PY0 + 4 - y) * C.smooth((x - (G.PX1 - 12)) / 22)
                    if x > G.PX1 + 2: lift = 1
                note(clip(plot_note), x, y, 13, 7, pose0 + T)
            for at, ph in CHAT_COINS:
                x = p0 + G.FLOW * step - at
                if not max(pa, G.PX0 + 5) <= x < min(p1, G.PX1 - 4): continue
                y = G.PY0 + 14.6 - 3.6 * abs(math.sin(ph + T * 1.9))
                coin(clip(plot_coin), x, y, (T + at) % 3 if y < G.PY0 + 13.5 else 0)
        # the two idling notes: the left one is carried off as the gust begins and a new one settles at its end;
        # the right one is swept onto the stack when the flock comes, and a last note stays behind
        if step < 2: note(plot_note, lx + 2 * step, G.PY0 + 8 - step, 13, 7, (0, 1)[step])
        elif step >= 9:
            a, b, pose = ((-9, -4, 2), (-5, -2, 1), (-2, -1, 7))[step - 9]
            note(plot_note, lx + a, G.PY0 + 8 + b, 13, 7, pose)
        if step < 2: note(plot_note, rx, G.PY0 + 8 + (1, 0)[step], 13, 7, (0, 1)[step])
        elif step == 2: note(plot_note, rx + 5, G.PY0 + 5, 13, 7, 2); lift = 1
        elif step >= 10:
            a, b, pose = ((-5, -3, 6), (-2, -1, 7))[step - 10]
            note(plot_note, rx + a, G.PY0 + 8 + b, 13, 7, pose)

    # the left end: the bag (it swells and shakes while it throws), a coin at its foot
    plot = lambda x, y, c: C.put(px, G, x, y, c) if G.PY0 <= y <= G.PY1 else None
    throwing = 0 <= step < 8
    bag(plot, G.PX0 - 12 + ((0, 1, 0, -1)[step % 4] if throwing else 0), G.PY1, rows=13, wide=7.0, puff=1 if throwing and step % 2 == 0 else 0)
    coin(plot, G.PX0 - 2, G.PY1 - 1, 0, r=1)
    coin(plot, G.PX0 - 21, G.PY1 - 1, 0, r=1)
    # the right end: the stack; its top bundle jumps when a note lands on it
    stack(plot, G.PX1 + 4, G.PY1, n=3, w=15, lift=lift)
    coin(plot, G.PX1 + 21, G.PY1 - 1, 0, r=1)
    # the gem: a small gold coin
    GEM = ("..LWL..", ".LWLLG.", "LWLDLGG", "LLDLDGD", "LLLDGGD", ".GGGGD.", "..DDK..")
    pal = {"W": GOLD_W, "L": GOLD_L, "G": GOLD, "D": GOLD_D, "K": GOLD_K}
    C.gem_pixels(px, {(G.DIV - 3 + c, G.MID - 3 + r): pal[v] for r, line_ in enumerate(GEM) for c, v in enumerate(line_) if v != "."})
    return im
