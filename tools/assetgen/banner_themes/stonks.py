"""떡상 (stonks): a black LED ticker board, a candlestick chart climbing in steps over it (Korean market colours: up
is red, down is blue), a bronze bull at the left end, a red arrow bent upward at the right end."""
import math
from .lib_a import *

TITLE, SLUG = "떡상의 승부사", "stonks"
GEO = dict(side=22, top=27, bot=2)
STATIC = 0
CENTRE = 12                   # half the width of the centre part (THEMES centre): the step the chart climbs

# ---- the colours
UP_H, UP_L, UP, UP_D, UP_K = (255, 168, 140), (255, 92, 78), (228, 34, 46), (150, 12, 30), (64, 4, 14)
DN_H, DN_L, DN, DN_D = (170, 210, 255), (104, 164, 255), (52, 108, 232), (28, 56, 150)
HOT = (255, 238, 222)
GOLD_L, GOLD, GOLD_D = (255, 240, 170), (255, 200, 72), (190, 120, 30)
STEEL_L, STEEL, STEEL_D, STEEL_K = (150, 156, 178), (86, 90, 112), (44, 46, 62), (20, 20, 30)
LED_BG, LED_DOT = (7, 7, 10), (25, 24, 33)
TICK = "RRR..A.RR...BB.."        # the ticker strip: one period of its blocks (amber, red, blue)
TICK_COL = {"A": ((255, 206, 84), (206, 132, 30)), "R": ((255, 92, 78), (198, 26, 38)), "B": ((104, 164, 255), (44, 92, 214)),
            ".": ((18, 16, 23), (11, 10, 15))}

# ---- the bull: a bronze head, lit from the upper left; its eyes sit in dark sockets under a scowl
BULL = ("hK.....................Kg",
        "hHK...................KHg",
        "KhHK.................KHgK",
        ".KhHHK....KKKKK....KHHgK.",
        "..KhHHHKKKLLLLMKKKHHHgK..",
        "...KgHHHLLLLLMMMMHHggK...",
        "....KKgLLLMLMMMMMMgKK....",
        ".KKKKKLLMMMMMMMMMMDKKKKK.",
        "KLLMMKKKKKMMMMMKKKKKDMMDK",
        "KMMDDKLKEEKMMMKEEKDKDDDDK",
        ".KKKKKLMKEeKMKeEKMDKKKKK.",
        ".....KLMMMMMMMMMMMDK.....",
        "....KLLMMMMMMMMMMMDDK....",
        "....KSSSSSSSSSSSSSssK....",
        "....KSNNSSSSSSSSSNNsK....",
        "....KSNNSSRSSSRSSNNsK....",
        ".....KsssSRsssRssssK.....",
        "......KKKKrRRRrKKKK......")
BULL_COL = {"K": (40, 18, 14), "h": (255, 250, 226), "H": (236, 214, 164), "g": (168, 136, 96),
            "l": (255, 218, 140), "L": (240, 174, 88), "M": (198, 120, 52), "D": (138, 74, 36), "d": (88, 42, 24),
            "W": (255, 240, 216), "S": (246, 208, 172), "s": (204, 154, 120), "t": (150, 100, 82), "N": (70, 28, 22), "R": (255, 230, 120), "r": (204, 144, 40),
            "E": (255, 44, 40), "e": (150, 10, 18)}
BULL_W, BULL_H = len(BULL[0]), len(BULL)
assert all(len(r) == BULL_W for r in BULL)


# the same head for the full banner, a third larger: its left half and middle column; the right half is the mirror,
# its horn and its far cheek a tone darker
BULL_HALF = ("hhK..............",
             "hHHK.............",
             "KhHHK............",
             ".KhHHK...........",
             ".KhHHHK.....KKKKK",
             "..KhHHHKK.KKlllLL",
             "...KhHHHHKlllLLLL",
             "....KgHHHHlLLLLlL",
             ".....KKggLLLLLMMM",
             ".KKKK..KLLLMMMMMM",
             "KlLLMKKKLLMMMMMMM",
             "KLMMDDKKKKKKKKMML",
             ".KMDDdKLMKEEEKMLL",
             "..KKKKKLMMKEEeKML",
             "......KLMMMKKKMML",
             "......KLLMMMMMMLL",
             ".....KLLMMMMMMMML",
             ".....KWWWWWWSSSSS",
             ".....KWSNNNsSSSSs",
             ".....KSNNNNtSSSSs",
             ".....KSsNNtsSRSSs",
             "......KssSSssRsst",
             ".......KtssssRrtt",
             "........KKKKKKRRR")
BULL_FAR = {"h": "H", "H": "g", "l": "L", "L": "M", "M": "D", "D": "d", "W": "S", "S": "s", "s": "t"}
BULL_BIG = tuple(row + "".join((BULL_FAR.get(v, v) if c < 11 or v in "hH" else "M" if v == "l" else v) for c, v in enumerate(row[:16]))[::-1]
                 for row in BULL_HALF)


def bull_pixels(x0, y0, glow, rows=BULL):
    """{pixel: colour} of the bull's head, its top left corner at (x0, y0); glow 0 .. 1: its eyes burning (they go
    from red to white hot and light their sockets)"""
    out, eyes = {}, []
    for r, row in enumerate(rows):
        for c, v in enumerate(row):
            if v == ".": continue
            col = BULL_COL[v]
            if v == "E": col = lerp(col, (255, 232, 170), glow); eyes.append((c, r))
            elif v == "e": col = lerp(col, (255, 96, 48), glow); eyes.append((c, r))
            out[(x0 + c, y0 + r)] = col
    for (c, r) in eyes:
        for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if rows[r + b][c + a] == "K": out[(x0 + c + a, y0 + r + b)] = lerp(BULL_COL["K"], (214, 24, 22), 0.85 * glow)
    return out


PUFF = ((0, 0), (1, 0), (2, 0), (1, -1), (2, -1), (3, 0), (0, 1), (1, 1))     # a snort: a little cloud


def snort(blend_at, x, y, side, age):
    """a puff of breath blown out of a nostril to one side, age 0 .. 5: it drifts out and thins"""
    if not 0 <= age < 6: return
    n = (8, 8, 7, 6, 4, 3)[age]
    for (a, b) in PUFF[:n]:
        blend_at(x + side * (a + age), y + b - age // 3, (236, 232, 244), (235, 220, 190, 150, 110, 70)[age])


def shaded(mask, light=UP_L, mid=UP, dark=UP_D, rim=UP_H):
    """{pixel: colour} for a flat shape: its upper left edges lit, its lower right edges in shade"""
    out = {}
    for (x, y) in mask:
        up, lf = (x, y - 1) in mask, (x - 1, y) in mask
        dn, rt = (x, y + 1) in mask, (x + 1, y) in mask
        if not up and not lf: c = rim
        elif not up or not lf: c = light
        elif not dn or not rt: c = dark
        elif (x - 1, y - 1) not in mask: c = light
        else: c = mid
        out[(x, y)] = c
    return out


def ring(mask):
    return {(x + a, y + b) for x, y in mask for a in (-1, 0, 1) for b in (-1, 0, 1)} - set(mask)


def poly_mask(pts):
    xs, ys = [p[0] for p in pts], [p[1] for p in pts]
    x0, y0 = min(xs), min(ys)
    m = Image.new("L", (max(xs) - x0 + 1, max(ys) - y0 + 1), 0)
    ImageDraw.Draw(m).polygon([(x - x0, y - y0) for x, y in pts], fill=255)
    mk = m.load()
    return {(x0 + x, y0 + y) for y in range(m.height) for x in range(m.width) if mk[x, y]}


# ---- the big banner's chart: candles four columns apart, (low, high, colour, wick low, wick high) over the plate
PLATEAU = ((3, 8, "r", 2, 9), (6, 11, "r", 4, 13), (7, 10, "b", 6, 12), (5, 9, "r", 3, 10))
CLIMB = ((4, 10, "r", 3, 11), (8, 14, "r", 6, 15), (12, 14, "b", 11, 16), (11, 17, "r", 10, 18), (14, 20, "r", 13, 22), (16, 18, "b", 14, 20))
FINAL = ((6, 12, "r", 5, 13), (10, 15, "r", 9, 17), (13, 19, "r", 12, 20))
STEP = 8                         # how much higher the chart stands after the climb
ZIG = (0, 0, 0, 1, 1, 1, 1, 0, 0, 0, -1, -1, -1, 0, 0, 0)


def frame(G, i):
    im, px = G.canvas()
    c0, c1 = G.CX - CENTRE, G.CX + CENTRE
    RS = G.PX1 - 9                                               # the right end's first column
    AL = G.PX0 + 10
    top = G.PY0

    def candle_at(x):
        """the candle a column belongs to: (its first column, its figures) or None in a gap"""
        if x < c0: a, n = AL, (x - AL) // 4; spec, off = PLATEAU[n % 4], 0
        elif x < c1: a, n = c0 + 1, (x - c0 - 1) // 4; spec, off = CLIMB[max(0, n)], 0
        else:
            a, n = c1 + 1, (x - c1 - 1) // 4
            m = (a + 4 * n - (RS - 2)) // 4                      # the last candles: the right end's own
            if a + 4 * n >= RS - 2: spec, off = FINAL[min(m, len(FINAL) - 1)], STEP
            else: spec, off = PLATEAU[n % 4], STEP
        xs = a + 4 * n
        if x - xs == 3: return None
        return xs, spec, off

    # ---- the candles
    x_first, x_last = G.PX0 + 6, G.PX1 - 1
    for x in range(x_first, x_last + 1):
        cd = candle_at(x)
        if cd is None: continue
        xs, (lo, hi, kind, wl, wh), off = cd
        if xs < x_first or xs + 2 > x_last: continue
        ph = (xs - i) % 16
        hot = ph < 4 and kind == "r"
        warm = 4 <= ph < 8 and kind == "r"
        lo, hi, wl, wh = lo + off, hi + off + (2 if hot else 1 if warm else 0), wl + off, wh + off + (2 if hot else 1 if warm else 0)
        k = x - xs
        H, L, M, D = (UP_H, UP_L, UP, UP_D) if kind == "r" else (DN_H, DN_L, DN, DN_D)
        if k == 1:
            for h in list(range(wl, lo)) + list(range(hi + 1, wh + 1)):
                put(px, G, x, top - h, lerp(D, M, 0.5) if not hot else L)
        for h in range(lo, hi + 1):
            c = (L, M, D)[k]
            if h == hi: c = (H, L, M)[k]
            elif h == lo: c = (M, D, D)[k]
            if hot: c = lerp(c, HOT, 0.55 if h >= hi - 1 else 0.2)
            put(px, G, x, top - h, c)

    # ---- the line: a moving average under the candles, climbing with them into the arrow
    def line_y(x):
        if x < c0: lv = 4.5
        elif x < c1: lv = 4.5 + STEP * ((x - c0) / (c1 - c0))
        elif x < RS: lv = 4.5 + STEP
        else: lv = 4.5 + STEP + 8.0 * min(1.0, (x - RS) / 13.0) ** 1.2
        return top - int(round(lv + ZIG[x % 16]))
    for x in range(G.PX0 + 5, G.PX1 + 5):
        y0, y1 = line_y(x), line_y(x + 1)
        bead = (x - 2 * i) % 32 < 2
        for y in range(min(y0, y1), max(y0, y1) + 1):
            put(px, G, x, y, GOLD_L if bead else GOLD if y1 <= y0 else GOLD_D)

    # ---- the plate: a black LED board in a steel frame; the ticker runs under its top edge
    glow(px, G, (200, 26, 38), 60)
    def fill(x, y, g):
        c = lerp((12, 12, 17), (5, 5, 8), g)
        if (x - G.PX0) % 2 == 0 and (y - top) % 2 == 1: c = lerp(c, LED_DOT, 0.9)
        return c
    def bev(x, y):
        if y == top + 1:
            return TICK_COL[TICK[(x + i) % 16]][0]
        if y == G.PY1 - 1:
            return lerp((96, 10, 20), (255, 70, 60), max(0.0, math.cos(2 * math.pi * ((x - i) % 16) / 16)) ** 6)
        return STEEL_K
    def trim(x, y):
        g = (y - top) / 16
        c = lerp(STEEL_L, STEEL, g * 2) if g < 0.5 else lerp(STEEL, STEEL_D, g * 2 - 1)
        if y == top: c = lerp(c, (255, 255, 255), 0.25)
        return c
    plate(px, G, fill, None, None, bevel=bev, trim=trim)

    # ---- the arrow: off the plate's right tip, bent upward
    ax, ay = G.PX1, G.MID
    arrow = poly_mask([(ax + 1, ay - 2), (ax + 6, ay - 2), (ax + 6, top - 15), (ax + 2, top - 15), (ax + 8, top - 24),
                       (ax + 14, top - 15), (ax + 10, top - 15), (ax + 10, ay), (ax + 8, ay + 2), (ax + 1, ay + 2)])
    flash = (0.0, 1.0, 0.6, 0.25)[i % 16] if i % 16 < 4 else 0.0
    for q in ring(arrow):
        if empty(px, G, *q): put(px, G, q[0], q[1], lerp(UP_K, (255, 90, 70), flash))
    for q, c in shaded(arrow).items():
        put(px, G, q[0], q[1], lerp(c, HOT, 0.3 * flash))

    # ---- the bull
    pulse = (0.5 - 0.5 * math.cos(2 * math.pi * i / N)) ** 2
    for q, c in bull_pixels(G.PX0 - 28, G.MID - 14, 0.1 + 0.8 * pulse, BULL_BIG).items():
        put(px, G, q[0], q[1], c)
    for side in (-1, 1):                                         # it snorts once a loop
        snort(lambda x, y, c, a: blend(px, G, x, y, c, a) if (x, y) not in G.inside or side > 0 else None,
              G.PX0 - 12 + side * 13, G.MID + 6, side, i - 9)

    # ---- the gem: a red up-triangle
    for r, row in enumerate(("..h..", ".hLm.", ".LMm.", "hLMMd", "mdddd")):
        for c, v in enumerate(row):
            if v != ".": gem_put(px, G, G.DIV - 2 + c, G.MID - 2 + r, {"h": UP_H, "L": UP_L, "M": UP, "m": UP, "d": UP_D}[v])
    return im


# ------------------------------------------------------------------------------------------------
# The chat banner (banner_themes/chat.py: one chat line, 18 rows of half pixels).
#
# A black LED board: unlit diodes as a faint grid of dots. Its top edge is a ticker strip (blocks of amber, red and
# blue light scrolling to the left), its bottom edge a row of low candles, red and a few blue, that bob; what a
# candle has over the edge is a dim shape on the diodes behind the words. The bull looks out of the left end, off
# the right end a red arrow bends upward. Every two seconds the market takes off: from the left, candle after candle
# shoots up to the ticker (the one at the front the tallest, those behind it settling: a chart climbing to the
# right), a red line climbs with them, the bull's eyes burn and it snorts, and the arrow flashes when the rally
# arrives. Behind the words everything stays dim (C.hush); the front itself passes in one step.
# ------------------------------------------------------------------------------------------------

from . import chat as C

CHAT_BASE = (3, 4, 2, 5, 3, 6, 4, 2, 3, 5, 4, 6, 3, 2, 4, 5)       # a tile's candles at rest: their heights
CHAT_BLUE = (2, 7, 13)                                             # the ones that closed lower
CHAT_ARROW = (".......#.....",
              "......###....",
              ".....#####...",
              "....#######..",
              "...#########.",
              "..###########",
              "......###....",
              "......###....",
              "......###....",
              "......###....",
              ".....####....",
              "#########....",
              "########.....",
              "#######......")


def chat_geo(Geo):
    return C.bar(Geo, TITLE, "gust")


def chat_env(u):
    """how far a candle has shot up, u columns behind the front: all the way at the front, settling behind it"""
    if u < 0: return 0.0
    return max(0.0, 1 - u / 62) ** 1.6 if u > 2 else 1.0


def chat_line(u):
    """the row the line is in, u columns behind the front"""
    z = 3.0 * (C.noise(u, 0, 4, 1, 1 << 10, 1, 77) - 0.5)
    return int(round(2.6 + 12.4 * (1 - max(0.0, 1 - u / 72) ** 1.25) + z * min(1.0, u / 6)))


def chat_frame(G, i):
    im, px = G.canvas()
    step = i - C.CALM
    idle = i % C.CALM
    behind = (lambda x: G.flow_at(x, step)) if step >= 0 else (lambda x: -1)

    for (x, y) in G.inside:
        dl, dr = x - G.PX0, G.PX1 - x
        if y in (G.PY0, G.PY1) and (dl == 0 or dr == 0): continue
        xa = x - (G.R0 if x >= G.R0 else G.TILE0)
        n, k = divmod(xa, 4)
        ux = behind(x)
        u = ux + k - 1 if step >= 0 else -1                      # the candle's own place behind the front: its middle column's
        e = chat_env(u)
        if e > 0 and u >= 16: e *= 0.8 + 0.2 * C.lattice(n, 3, 91)
        blue = e == 0 and n % 16 in CHAT_BLUE
        h = CHAT_BASE[n % 16] + ((n * 3 + idle) % 4 in (1, 2))
        h = h + (18.0 - h) * e
        ytop = 18 - int(round(h))
        body = k < 3 and y >= ytop
        wick = k == 1 and ytop - (2 if e == 0 else 1) <= y < ytop
        heat = C.strength(ux, rise=2, body=14, total=44)
        spark = step >= 0 and 0 <= ux < 4                         # the spark that runs along both edges with the front
        halo = abs(x - G.DIV) <= 5 and abs(y - G.MID) <= 5        # the gem's cell: kept dark, so the gem always shows
        if y <= 1:                                                # the ticker strip
            v = TICK[(xa + 4 * idle) % 16]
            c = TICK_COL[v][0]
            if y == 1: c = lerp((10, 9, 14), c, 0.0 if v == "." else 0.3)       # its light on the board under it
            c = lerp(c, HOT if y == 0 else (190, 40, 40), 0.85 * heat)
            if spark and y == 0: c = (255, 255, 255)
        elif y >= 16:                                             # the candles' feet: the bottom edge
            if k == 3: c = lerp((14, 6, 10), (120, 14, 22), heat)
            else:
                L, M, D = (DN_L, DN, DN_D) if blue else (UP_L, UP, UP_D)
                c = ((L, M, M), (M, D, D))[y - 16][k] if body else (30, 8, 12)
                if y == 16 and ytop == 16: c = lerp(c, (255, 255, 255), 0.25)
                c = lerp(c, HOT, 0.8 * heat)
            if spark: c = (255, 255, 255) if y == 17 or k < 3 else HOT
        else:                                                     # the board behind the words
            dot = xa % 2 == 0 and y % 2 == 1
            c = LED_DOT if dot else LED_BG
            if y == 15: c = lerp(c, (70, 8, 14), 0.5)
            elif y == 14: c = lerp(c, (70, 8, 14), 0.2)
            elif y == 2: c = lerp(c, (60, 40, 24), 0.35)
            front = 0 <= u < 16
            if halo:
                c = C.hush(c, 0.03)
            elif body or wick:                                    # a candle behind the words: a dark red shape, never bright
                lit = DN if blue else UP
                cap = (0.062 if front else 0.026 + 0.022 * e) * ((1.3, 1.0, 0.62)[k] if body else 0.8)
                if body and y == ytop and e == 0: cap *= 1.5
                c = C.hush(lit, cap if dot else cap * 0.5)
            else:
                c = C.hush(lerp(c, (84, 8, 16), 0.22 * C.strength(ux, rise=6, body=30, total=100)), 0.03)
            if step >= 0 and 0 <= ux < 72 and not halo:           # the line: dim too
                ya, yb = chat_line(ux), chat_line(max(0, ux - 1))
                if min(ya, yb) <= y <= max(ya, yb):
                    c = C.hush((255, 64, 56), 0.13 if ux < 16 else 0.035 + 0.06 * (1 - (ux - 16) / 56))
        if dr < 3:                                                # the right end's steel cap
            g = y / 17
            c = (lerp(STEEL_L, STEEL_D, g), lerp((224, 228, 240), STEEL, g), STEEL_K)[dr]
        px[x, y] = tuple(c) + (255,)

    # the arrow off the right end
    flash = C.strength(behind(G.PX1), rise=4, body=22, total=60) if step >= 0 else 0.0
    arrow = {(G.PX1 + 1 + c, r + 1) for r, row in enumerate(CHAT_ARROW) for c, v in enumerate(row) if v == "#"}
    for q in ring(arrow):
        if q[0] > G.PX1 and 0 <= q[1] < C.ROWS: C.put(px, G, q[0], q[1], lerp(UP_K, (255, 96, 76), flash))
    for q, c in shaded(arrow).items():
        C.put(px, G, q[0], q[1], lerp(c, HOT, 0.5 * flash))

    # the bull
    flare = C.strength(behind(G.PX0) + 16, rise=4, body=44, total=110) if step >= 0 else 0.0
    rest = 0.12 + 0.12 * (idle in (1, 2))
    for q, c in bull_pixels(G.PX0 - 19, 0, max(rest, flare)).items():
        C.put(px, G, q[0], q[1], c)
    for side in (-1, 1):                                         # and it snorts
        snort(lambda x, y, c, a: C.blend(px, G, x, y, c, a) if 0 <= y < C.ROWS else None, G.PX0 - 7 + side * 10, 14, side, step - 1)

    # the gem: a red up-triangle
    gem = {}
    for r, row in enumerate(("...h...", "..hLm..", "..LMm..", ".hLMMd.", ".LMMMd.", "hLMMMMd", "mdddddd")):
        for c, v in enumerate(row):
            if v != ".": gem[(G.DIV - 3 + c, G.MID - 3 + r)] = {"h": UP_H, "L": UP_L, "M": UP, "m": UP, "d": UP_D}[v]
    C.gem_pixels(px, gem)
    return im
