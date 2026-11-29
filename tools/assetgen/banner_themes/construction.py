"""construction (공사중): a slab of black asphalt between two runs of yellow and black hazard tape that slide
opposite ways (half a column a frame, 8 columns a loop); a barricade board and a traffic cone at the left end, a
worker waving a red light baton on the plate, an amber beacon turning on its pole at the right end (one turn a
loop; its light falls on the tape under it) and a small excavator digging beside it. A steel clip sits on each tape
ten columns from either end: the fill meets the right end under it, so the stripes never show a break.

chat_frame: its chat banner (banner_themes/chat.py), drawn for one chat line."""
import math
from .lib_a import *
from . import chat as C

TITLE, SLUG = "공사중", "construction"
STATIC = 0
GEO = dict(side=23, top=20, bot=4)
HC = 12                        # half the width of the centre part (THEMES centre=12): the arrow board, columns CX - 12 .. CX + 11

# hazard tape: (lit top row, body, shaded bottom row) for the yellow and the black stripes
TAPE_Y = ((255, 238, 122), (250, 200, 22), (200, 140, 6))
TAPE_K = ((78, 76, 88), (34, 32, 40), (14, 13, 18))
OUT = (16, 14, 20)                                                     # the outline of everything
ORANGE = ((255, 170, 78), (242, 108, 20), (178, 60, 10))               # a cone: lit, body, shaded
WHITE = ((255, 255, 255), (218, 224, 236), (146, 156, 180))            # its reflective bands
STEEL = ((206, 212, 224), (142, 150, 166), (86, 92, 110), (46, 50, 64))
MACH = ((255, 232, 120), (252, 190, 28), (196, 126, 10), (120, 70, 6))  # machine yellow
AMBER_OFF, AMBER, AMBER_HOT = (148, 62, 4), (244, 136, 12), (255, 244, 170)
SKIN, SKIN_D = (246, 196, 150), (196, 136, 100)
BATON = ((255, 236, 220), (255, 70, 50), (170, 20, 24))


def _hash(x, y, seed):
    return C.lattice(x, y, seed)


def tape_colour(u, row, rows, period, gleam=0.0, klit=None):
    """a pixel of hazard tape. u: where along the stripe pattern (in columns, any float: the edges of the stripes
    are covered by halves, so the tape slides smoothly at half a column a frame); row: 0 .. rows - 1 across the
    tape (its top row is lit, its bottom row in shade); gleam: 0 .. 1, the gloss of a crease"""
    half = period / 2
    cover = sum(1 for k in range(4) if ((u + (k + 0.5) / 4) % period) < half) / 4
    tone = 0 if row == 0 else 2 if row == rows - 1 else 1
    y, k = TAPE_Y[tone], TAPE_K[tone]
    if klit and tone == 0: k = klit
    if gleam:
        y, k = lerp(y, (255, 255, 236), gleam), lerp(k, (150, 150, 168), gleam)
    return lerp(k, y, cover)


def asphalt(x, y, period, seed, g):
    """black asphalt with a fine grain (the same every period columns); g: 0 at the top row .. 1 at the bottom"""
    c = lerp((40, 40, 48), (22, 22, 28), g)
    h = _hash(x % period, y, seed)
    if h > 0.90: c = lerp(c, (96, 96, 108), 0.55)                       # a pale grain of stone
    elif h > 0.74: c = lerp(c, (70, 70, 82), 0.40)
    elif h < 0.16: c = lerp(c, (6, 6, 10), 0.55)                        # a pore
    return c


def stamp(px, G, x0, y0, rows, pal, flip=False, outline=OUT):
    """a sprite from rows of letters ('.' nothing), with a dark outline round it where nothing is drawn yet"""
    cells = {}
    for r, row in enumerate(rows):
        for k, v in enumerate(row[::-1] if flip else row):
            if v != ".": cells[(x0 + k, y0 + r)] = pal[v]
    if outline:
        for (x, y) in cells:
            for a, b in DIRS4:
                q = (x + a, y + b)
                if q not in cells and 0 <= q[0] < G.W and 0 <= q[1] < G.H and px[q][3] == 0: px[q] = outline + (255,)
    for (x, y), c in cells.items():
        if 0 <= x < G.W and 0 <= y < G.H: px[x, y] = tuple(c) + (255,)


def cone(px, G, cx, base, widths, bands, foot):
    """a traffic cone standing on row base, its axis on column cx. widths: the body's width row by row from the tip
    down; bands: the rows (from the tip) that are reflective tape; foot: (width, rows) of the rubber base"""
    cells = {}
    top = base - foot[1] - len(widths) + 1
    for r, w in enumerate(widths):
        tones = WHITE if r in bands else ORANGE
        for k in range(w):
            x = cx - w // 2 + k
            c = tones[0] if k == 0 or (w >= 7 and k == 1 and r % 2 == 0) else tones[2] if k >= w - max(1, w // 4) else tones[1]
            if r - 1 in bands and r not in bands: c = lerp(c, (120, 36, 6), 0.35)      # the band's shadow on the body
            cells[(x, top + r)] = c
    fw, fh = foot
    for r in range(fh):
        for k in range(fw):
            x = cx - fw // 2 + k
            c = ORANGE[0] if (r == 0 and k < fw // 2) else ORANGE[2] if (r == fh - 1 or k >= fw - 2) else ORANGE[1]
            cells[(x, base - fh + 1 + r)] = c
    for (x, y) in cells:
        for a, b in DIRS4:
            q = (x + a, y + b)
            if q not in cells and 0 <= q[0] < G.W and 0 <= q[1] < G.H and px[q][3] == 0: px[q] = OUT + (255,)
    for (x, y), c in cells.items():
        if 0 <= x < G.W and 0 <= y < G.H: px[x, y] = c + (255,)


def beacon_dome(px, G, cx, top, half, high, ang):
    """the amber dome of a rotating beacon: columns cx - half .. cx + half, rows top .. top + high - 1 (a round cap,
    straight sides). ang: where its reflector points (0 = to the right, pi / 2 = at the viewer). Returns its cells."""
    cells = {}
    cap = half + 0.5
    front = math.sin(ang)                                  # 1: the lamp faces us, -1: it faces away
    spot = cx + (half + 0.4) * math.cos(ang)
    for r in range(high):
        if r < cap:
            hw = math.sqrt(max(0.0, cap * cap - (cap - r - 0.5) ** 2)) - 0.25
        else:
            hw = half + 0.5
        for x in range(cx - half, cx + half + 1):
            if abs(x - cx) > hw: continue
            side = (x - cx) / (half + 0.5)                 # -1 .. 1 across the dome
            c = lerp((255, 142, 18), (176, 62, 4), 0.12 + 0.6 * max(0.0, side) + 0.22 * r / high)     # the glass
            if r % 3 == 2 and r < high - 1: c = lerp(c, (120, 40, 2), 0.22)                  # the ribs of its lens
            if front > -0.35:                                                               # the lamp, seen through it
                rx = 1.1 + 0.55 * half * max(0.0, front)
                d = math.hypot((x - spot) / rx, (top + r - (top + high * 0.55)) / (high * 0.55))
                lit = max(0.0, 1 - d) * (0.65 + 0.35 * max(0.0, front))
                c = lerp(c, (255, 208, 66), min(1.0, 1.9 * lit))
                c = lerp(c, AMBER_HOT, max(0.0, 2.4 * lit - 0.9))
            else:
                c = lerp(c, (255, 170, 40), 0.3 * -front * max(0.0, 1 - abs(side)))          # its light through the back
            if -0.75 < side < -0.3 and r in (1, 2): c = lerp(c, (255, 255, 240), 0.55)       # a shine on the glass
            cells[(x, top + r)] = c
    for (x, y) in cells:
        for a, b in DIRS4:
            q = (x + a, y + b)
            if q not in cells and 0 <= q[0] < G.W and 0 <= q[1] < G.H and px[q][3] == 0: px[q] = (84, 30, 6, 255)
    for (x, y), c in cells.items():
        if 0 <= x < G.W and 0 <= y < G.H: px[x, y] = c + (255,)
    return cells


BAYER = ((0, 8, 2, 10), (12, 4, 14, 6), (3, 11, 1, 9), (15, 7, 13, 5))


def beacon_light(px, G, cx, cy, ang, start, reach, y_lo, y_hi, keep=None):
    """the beam of the beacon on the air round it: a wedge to the side the reflector points at, a round glare when
    it faces the viewer. Drawn as light, not as a veil: a core of pale amber, then amber pixels that thin out
    (an ordered dither) to nothing; every pixel is one of three bright tones. Only where nothing is drawn."""
    front, side = math.sin(ang), math.cos(ang)
    for y in range(max(0, y_lo), min(G.H, y_hi + 1)):
        for x in range(max(0, int(cx - reach - 1)), min(G.W, int(cx + reach + 2))):
            if px[x, y][3]: continue
            if keep and not keep(x, y): continue
            dx, dy = x - cx, y - cy
            d = math.hypot(dx, dy)
            if d < 0.5: continue
            a = 0.0
            if front > 0.1:
                a = max(a, front * max(0.0, 1 - d / (3.0 + 3.0 * front)) * 1.1)
            along = dx * (1 if side > 0 else -1) - start          # columns out of the glass
            if abs(side) > 0.3 and along >= 0:
                spread = 1.2 + along * 0.45
                if abs(dy) < spread:
                    a = max(a, abs(side) ** 0.7 * max(0.0, 1 - along / reach) * (1 - abs(dy) / spread) * 1.25)
            if a <= 0: continue
            if a >= 1.0: px[x, y] = (255, 246, 184, 255)
            elif a >= 0.62: px[x, y] = (255, 214, 92, 255)
            elif a * 16 / 0.62 > BAYER[y % 4][x % 4] + 0.5: px[x, y] = (255, 176, 40, 255)


def thick(px, G, x0, y0, x1, y1, half, tones):
    """a girder from (x0, y0) to (x1, y1), half thick to either side of its axis: lit along its upper side, shaded
    along its lower, a dark outline round it"""
    dx, dy = x1 - x0, y1 - y0
    L = math.hypot(dx, dy)
    ux, uy = dx / L, dy / L
    nx, ny = -uy, ux
    if ny > 0: nx, ny = -nx, -ny                           # the normal that points up
    cells = {}
    R = int(half + 3)
    for y in range(int(min(y0, y1)) - R, int(max(y0, y1)) + R + 1):
        for x in range(int(min(x0, x1)) - R, int(max(x0, x1)) + R + 1):
            rx, ry = x - x0, y - y0
            u = rx * ux + ry * uy
            v = rx * nx + ry * ny
            if u < -half or u > L + half: continue
            cu = min(max(u, 0.0), L)
            d = math.hypot(rx - cu * ux, ry - cu * uy)
            if d > half + 0.2: continue
            c = tones[0] if v > half - 0.9 else tones[2] if v < -(half - 0.9) else tones[1]
            cells[(x, y)] = c
    for (x, y) in cells:
        for a, b in DIRS4:
            q = (x + a, y + b)
            if q not in cells and 0 <= q[0] < G.W and 0 <= q[1] < G.H and px[q][3] == 0: px[q] = OUT + (255,)
    for (x, y), c in cells.items():
        if 0 <= x < G.W and 0 <= y < G.H: px[x, y] = c + (255,)


EXCAVATOR = (
    ".HHHHHHh.....",
    ".HkkkkkY.....",
    ".YkccgkY.....",
    ".YkcggkYYHHh.",
    ".YkgggkYYYYy.",
    ".YkkkkkYYYYy.",
    "HYYYYYYYYYyyd",
    "Yyykyykyyyddd",
    "..KKKKKKKKK..",
    ".TTTTTTTTTTT.",
    "TtStStStStStT",
    "TtttttttttttT",
    ".TTTTTTTTTTT.",
)
EXC_PAL = {"H": MACH[0], "h": MACH[1], "Y": MACH[1], "y": MACH[2], "d": MACH[3], "k": (36, 32, 40), "c": (170, 226, 250), "g": (86, 150, 196),
           "K": (30, 28, 36), "T": (78, 80, 96), "t": (34, 34, 44), "S": (170, 176, 192)}
BUCKET = (
    "...ddd..",
    "..dSSmd.",
    ".dSmmssd",
    "dSmmsssd",
    "dSmsssd.",
    "dSmsdd..",
    "tdsd....",
    "t.t.....",
)

# the worker of the full banner: he stands on the plate, a red light baton in his hand ('.' nothing)
WORKER = (
    "..hHHy...",
    ".hHHHYy..",
    ".HHYYYyd.",
    "hYYYYYydd",
    ".ssskse..",
    ".ssssse..",
    "..smms...",
    ".OOwOOo..",
    "OOOwOOoo.",
    "sLLLLLls.",
    ".OOwOOo..",
    ".bbbbbb..",
    ".bb..bB..",
    ".bb..bB..",
    "kkk..kkk.",
)
WORKER_PAL = {"h": (255, 250, 190), "H": (255, 226, 80), "Y": (250, 196, 24), "y": (206, 142, 8), "d": (150, 96, 6),
              "s": SKIN, "e": SKIN_D, "k": (30, 26, 34), "m": (150, 70, 60), "O": (255, 122, 26), "o": (190, 70, 10),
              "w": (255, 240, 120), "L": (236, 242, 250), "l": (160, 170, 190), "b": (54, 78, 132), "B": (34, 50, 92)}


GEM_CONE = ("...L...", "...O...", "..WWw..", "..LOD..", ".WWWWw.", ".LOOOD.", "LOOOODD")
GEM_PAL = {"L": ORANGE[0], "O": ORANGE[1], "D": ORANGE[2], "W": (255, 255, 255), "w": (206, 214, 230)}


def frame(G, i):
    t = 2 * math.pi * i / N
    im, px = G.canvas()
    X0, X1, Y0, Y1 = G.PX0, G.PX1, G.PY0 - 1, G.PY1 + 1          # the plate: three rows of tape, asphalt, three of tape
    ground = Y1 + 1
    ang = t + math.pi / 2                                         # the beacon: frame 0 faces the viewer
    beam = max(0.0, -math.cos(ang))                               # how much it shines along the plate (to the left)
    face = max(0.0, math.sin(ang))

    # ---- the plate ----
    for y in range(Y0, Y1 + 1):
        for x in range(X0, X1 + 1):
            ry = y - Y0
            d = min(x - X0, X1 - x)
            if d == 0 and ry in (0, Y1 - Y0): continue                # corners off
            if ry < 3 or ry > Y1 - Y0 - 3:
                top = ry < 3
                row = ry if top else ry - (Y1 - Y0 - 2)
                u = (x - 0.5 * i + row) if top else (x + 0.5 * i + row)      # the two tapes slide opposite ways
                xt = (x - X0) % 16
                gleam = (0.75 if row == 0 else 0.3) if xt == 5 else (0.4 if row == 0 else 0.0) if xt == 6 else 0.0
                c = tape_colour(u, row, 3, 8, gleam)
                if xt == 13: c = lerp(c, (0, 0, 0), 0.16)                   # a crease
                if top and X1 - x < 10:                                     # the beacon's light on the tape under it
                    c = lerp(c, (255, 214, 120), (0.20 + 0.45 * (1 - (X1 - x) / 10)) * max(beam, 0.6 * face))
            else:
                g = (ry - 3) / (Y1 - Y0 - 6)
                c = asphalt(x - X0, ry, 16, 71, g)
                if ry == 3: c = lerp(c, (0, 0, 0), 0.6)                     # the tape's shadow
                if ry == Y1 - Y0 - 3: c = lerp(c, (0, 0, 0), 0.35)
            px[x, y] = tuple(c) + (255,)
    # the steel end caps (bolted), and a clip on each tape where the fill meets the ends
    for side in (-1, 1):
        e = X0 if side < 0 else X1
        for y in range(Y0, Y1 + 1):
            ry = y - Y0
            for k in range(3):
                x = e - side * k
                if k == 0 and ry in (0, Y1 - Y0): continue
                c = STEEL[0] if (k == (0 if side < 0 else 2)) else STEEL[2] if (k == (2 if side < 0 else 0)) else STEEL[1]
                if ry == 0: c = lerp(c, (255, 255, 255), 0.35)
                if ry >= Y1 - Y0 - 1: c = lerp(c, STEEL[3], 0.55)
                if k == 1 and ry in (4, 14): c = STEEL[0]                  # bolts
                if k == 1 and ry in (5, 15): c = STEEL[3]
                px[x, y] = c + (255,)
    clips = [X0 + 8, X1 - 9, G.CX - HC, G.CX + HC - 2]             # each two columns: at the ends, at the centre part's edges
    for x0 in clips:
        for k in (0, 1):
            for band in (range(Y0, Y0 + 3), range(Y1 - 2, Y1 + 1)):
                for n_, y in enumerate(band):
                    px[x0 + k, y] = ((STEEL[0], STEEL[1], STEEL[2]) if k == 0 else (STEEL[1], STEEL[2], STEEL[3]))[n_] + (255,)
    # its outline
    for y in range(Y0 - 1, Y1 + 2):
        for x in range(X0 - 1, X1 + 2):
            if px[x, y][3] == 0 and any(px[x + a, y + b][3] == 255 and px[x + a, y + b][:3] != OUT and X0 <= x + a <= X1 and Y0 <= y + b <= Y1
                                         for a, b in DIRS4):
                px[x, y] = OUT + (255,)

    # ---- the left end: a barricade board, a cone before it, the worker on the plate ----
    bx = X0 - 24                                                    # the board: two rails of red and white on two legs
    for leg in (bx + 2, bx + 14):
        for y in range(ground - 15, ground + 1):
            put(px, G, leg, y, STEEL[1] if y < ground - 1 else STEEL[3]); put(px, G, leg + 1, y, STEEL[2] if y < ground - 1 else STEEL[3])
        put(px, G, leg - 1, ground, STEEL[2]); put(px, G, leg + 2, ground, STEEL[3])
    for top in (ground - 15, ground - 8):
        for r in range(4):
            for k in range(19):
                x, y = bx - 1 + k, top + r
                red = ((k + r) // 3) % 2 == 0
                c = ((255, 120, 110), (226, 44, 44), (226, 44, 44), (150, 18, 30))[r] if red else ((255, 255, 255), (232, 236, 244), (232, 236, 244), (160, 168, 190))[r]
                put(px, G, x, y, c)
    for y in range(ground - 16, ground + 2):                        # the board's outline
        for x in range(bx - 3, bx + 20):
            if 0 <= x < G.W and px[x, y][3] == 0 and any(0 <= x + a < G.W and px[x + a, y + b][3] == 255 and px[x + a, y + b][:3] != OUT and x + a < X0 - 1 for a, b in DIRS4):
                px[x, y] = OUT + (255,)
    cone(px, G, X0 - 9, ground, (1, 1, 3, 3, 3, 5, 5, 5, 7, 7, 7, 9, 9), {3, 4, 8, 9}, (13, 2))
    # the worker: his baton swings
    wx, wy = X0, Y0 - 16                                            # (he keeps to the left end: columns up to X0 + 9)
    stamp(px, G, wx, wy, WORKER, WORKER_PAL)
    sw = (0, 1, 2, 3, 3, 2, 1, 0, 0, 1, 2, 3, 3, 2, 1, 0)[i]
    hx, hy = wx - 1, wy + 9
    tip = ((-1, -7), (-3, -6), (-5, -4), (-6, -2))[sw]
    pts = line(hx, hy, hx + tip[0], hy + tip[1])
    for q in pts[1:]:
        for a, b in DIRS4:
            if empty(px, G, q[0] + a, q[1] + b): put(px, G, q[0] + a, q[1] + b, BATON[1], 90)
    for n_, q in enumerate(pts[1:]):
        put(px, G, q[0], q[1], (40, 36, 46) if n_ == 0 else BATON[0] if n_ in (2, 3) else BATON[1])

    # ---- the centre: a detour board on two legs, three chevrons of lamps that light one after the other, a blinker
    # on each top corner ----
    cx = G.CX
    for leg in (cx - 8, cx + 7):
        for y in range(Y0 - 3, Y0):
            put(px, G, leg - 1, y, OUT); put(px, G, leg, y, STEEL[0] if y < Y0 - 1 else STEEL[1]); put(px, G, leg + 1, y, STEEL[2]); put(px, G, leg + 2, y, OUT)
    bt = Y0 - 14                                                    # the board: rows bt .. bt + 10, columns cx - 10 .. cx + 10
    for y in range(bt - 1, bt + 12):
        for x in range(cx - 11, cx + 12):
            a, b = x - (cx - 10), y - bt
            if not (0 <= a <= 20 and 0 <= b <= 10): c = OUT
            elif b == 0 or a == 0: c = STEEL[0] if b == 0 and a < 20 else STEEL[1]
            elif b == 10 or a == 20: c = STEEL[3] if b == 10 else STEEL[2]
            else: c = lerp((44, 44, 54), (24, 24, 30), (b - 1) / 8)
            if (a in (-1, 21)) and (b in (-1, 11)): continue
            px[x, y] = c + (255,)
    lit = (3, 0, 1, 2)[(i // 2) % 4]                                # frames 0-1 all three, then dark, one, two (twice a loop)
    for n_ in range(3):
        on = n_ < lit
        for r in range(7):
            off = 3 - abs(3 - r)
            for w in (0, 1):
                x, y = cx - 8 + 6 * n_ + off + w, bt + 2 + r
                c = ((255, 246, 184) if (w == 1 and r in (2, 3, 4)) else (255, 200, 50) if r < 5 else (236, 140, 16)) if on else ((104, 58, 12) if w == 1 else (70, 40, 12))
                px[x, y] = c + (255,)
    for n_, x in enumerate((cx - 9, cx + 8)):                       # the blinkers take turns
        on = ((i // 4) % 2 == n_)
        for a in (0, 1):
            for b in (0, 1):
                put(px, G, x + a, bt - 3 + b, ((255, 246, 184) if (a, b) == (0, 0) else (255, 170, 30)) if on else ((150, 70, 8) if (a, b) == (0, 0) else (104, 44, 6)))
        for a, b in ((-1, 0), (-1, 1), (2, 0), (2, 1), (0, -1), (1, -1)): put(px, G, x + a, bt - 3 + b, OUT)
        put(px, G, x, bt - 1, STEEL[1]); put(px, G, x + 1, bt - 1, STEEL[2])
        if on:
            for a, b in ((-2, 0), (3, 0), (0, -2), (1, -2), (-1, -1), (2, -1)): put(px, G, x + a, bt - 3 + b, (255, 180, 44))

    # ---- the right end: the beacon on its pole, a small excavator digging beside the plate ----
    nod = (0, 0, 0, 1, 1, 2, 2, 2, 2, 2, 1, 1, 0, 0, 0, 0)[i]       # its arm dips and lifts
    mx = X1 + 17                                                    # the machine's first column
    stamp(px, G, mx, ground - len(EXCAVATOR) + 1, EXCAVATOR, EXC_PAL)
    sx, sy = mx + 2, ground - 9                                     # the boom's foot
    ex, ey = X1 + 10, Y0 - 9 + nod // 2                             # its elbow
    kx, ky = X1 + 5, Y0 + 5 + nod                                   # the bucket's pin
    thick(px, G, sx + 2, sy - 6, ex + 2, ey + 7, 0.6, (STEEL[0], STEEL[1], STEEL[2]))    # the ram behind the boom
    thick(px, G, sx, sy, ex, ey, 2.0, MACH[:3])                     # the boom
    thick(px, G, ex, ey, kx, ky, 1.5, MACH[:3])                     # the stick
    for a, b in ((1, 0), (0, 1), (-1, 0), (0, -1), (0, 0)): put(px, G, ex + a, ey + b, STEEL[3] if (a, b) != (0, 0) else STEEL[0])
    stamp(px, G, kx - 4, ky + 1, BUCKET, {"d": STEEL[3], "S": STEEL[0], "s": STEEL[2], "m": STEEL[1], "t": (236, 240, 248)})
    put(px, G, kx, ky, STEEL[0])
    # the pole and the beacon
    bcx = X1 - 1
    for y in range(Y0 - 6, Y0):
        put(px, G, bcx - 1, y, OUT); put(px, G, bcx, y, STEEL[0] if y % 3 else STEEL[1]); put(px, G, bcx + 1, y, STEEL[2]); put(px, G, bcx + 2, y, OUT)
    for x in range(bcx - 3, bcx + 5):
        put(px, G, x, Y0 - 7, STEEL[1] if x < bcx + 2 else STEEL[2]); put(px, G, x, Y0 - 8, STEEL[0] if x < bcx + 3 else STEEL[1])
    put(px, G, bcx - 4, Y0 - 7, OUT); put(px, G, bcx + 5, Y0 - 7, OUT); put(px, G, bcx - 4, Y0 - 8, OUT); put(px, G, bcx + 5, Y0 - 8, OUT)
    beacon_dome(px, G, bcx, Y0 - 15, 3, 7, ang)
    put(px, G, bcx + 4, Y0 - 9, (70, 26, 4)); put(px, G, bcx + 4, Y0 - 10, (70, 26, 4))
    beacon_light(px, G, bcx, Y0 - 12, ang, 5, 5.5, Y0 - 19, Y0 - 6, keep=lambda x, y: x >= X1 - 9)

    for r, row in enumerate(GEM_CONE):                              # the gem: a little traffic cone
        for k, v in enumerate(row):
            if v != ".": gem_put(px, G, G.DIV - 3 + k, G.MID - 3 + r, GEM_PAL[v])
    return im


# ------------------------------------------------------------------------------------------------
# The chat banner (a loop): the same slab for one chat line. Glossy tape on the two rows of each rail (the words'
# rows keep clear of it); a cone before the left end, the beacon after the right one, its
# amber on the tape and the road beside it; and once a loop the worker looks over the bottom edge in the left end's
# padding, before the words, blinks and ducks. Tape and grain repeat every 8 and 64 columns (the plate grows by 16).
# ------------------------------------------------------------------------------------------------
CHAT_HEAD = (                      # the worker who looks over the bottom edge: helmet, eyes; rows from his crown down
    "..hHHHy..",
    ".hHHYYYy.",
    ".HHYYYYy.",
    "hYYYYYYyd",
    ".ssssse..",
    ".skssks..",
    ".ssssse..",
)


def chat_geo(Geo):
    return Geo(TITLE, tile=C.TILE, pointed=False, grow=16)


def chat_frame(G, i):
    im, px = G.canvas()
    t = 2 * math.pi * i / N
    ang = t + math.pi / 2
    beam = max(0.0, -math.cos(ang))
    face = max(0.0, math.sin(ang))
    X0, X1 = G.PX0, G.PX1
    for (x, y) in G.inside:
        ry = y - G.PY0
        d = min(x - X0, X1 - x)
        xt = (x - G.TILE0) % 64
        if d == 0 and ry in (0, 17): continue
        if d < 3:                                                    # the steel end caps
            left = x - X0 < 3
            k = d if left else 2 - d
            c = STEEL[0] if k == 0 else STEEL[1] if k == 1 else STEEL[2]
            if ry < 2: c = lerp(c, (255, 255, 255), 0.4 if ry == 0 else 0.15)
            if ry > 14: c = lerp(c, STEEL[3], 0.3 + 0.2 * (ry - 14))
            if d == 1 and ry in (4, 12): c = STEEL[0]
            if d == 1 and ry in (5, 13): c = STEEL[3]
        elif ry < 2 or ry > 15:                                      # the tape, on the two rows of each rail: a lit
            top = ry < 2                                             # row and a full one, glossy (the words' rows
            row = ry if top else ry - 16                             # keep clear of it)
            u = (xt - 0.5 * i + 2 * row) if top else (xt + 0.5 * i + 2 * row)
            x16 = xt % 16
            gleam = ((0.85, 0.5, 0.0)[min(2, abs(x16 - 5))] if row == 0 else (0.35, 0.0, 0.0)[min(2, abs(x16 - 6))])
            c = tape_colour(u, row, 3, 8, gleam, klit=(52, 50, 60))
            if x16 == 13: c = lerp(c, (0, 0, 0), 0.2)                # a crease
            if top and X1 - x < 16: c = lerp(c, (255, 214, 120), (0.2 + 0.4 * (1 - (X1 - x) / 16)) * max(beam, 0.6 * face))
        else:
            g = (ry - 2) / 13
            c = asphalt(xt, ry, 64, 73, g)
            if ry in (2, 15): c = lerp(c, (0, 0, 0), 0.6)            # the tape's shadow
            c = C.hush(c, 0.05)
            if X1 - x < 13:                                          # a breath of the beacon's amber on the road by it
                c = lerp(c, (120, 60, 8), 0.5 * (1 - (X1 - x) / 13) * max(beam, 0.5 * face))
                c = C.hush(c, 0.06)
        px[x, y] = tuple(c) + (255,)

    # the left end: a traffic cone as high as the line
    cone(px, G, X0 - 11, G.PY1, (1, 1, 3, 3, 3, 5, 5, 5, 7, 7, 7, 9, 9, 9, 11, 11), {3, 4, 5, 9, 10, 11}, (17, 2))
    # the right end: the beacon
    bcx = X1 + 10
    for y in range(G.PY1 - 3, G.PY1 + 1):
        for x in range(bcx - 6, bcx + 7):
            k = x - (bcx - 6)
            if y == G.PY1 - 3 and k in (0, 12): continue
            c = STEEL[0] if (y == G.PY1 - 3 or k == 0) else STEEL[3] if (y == G.PY1 or k == 12) else STEEL[1] if k < 8 else STEEL[2]
            px[x, y] = c + (255,)
    for x in range(bcx - 7, bcx + 8):
        for y in range(G.PY1 - 4, G.PY1 + 1):
            if 0 <= x < G.W and px[x, y][3] == 0 and any(0 <= x + a < G.W and 0 <= y + b < G.H and px[x + a, y + b][3] == 255 and px[x + a, y + b][:3] != OUT and x + a > X1 for a, b in DIRS4):
                px[x, y] = OUT + (255,)
    beacon_dome(px, G, bcx, G.PY0 + 2, 5, 12, ang)
    beacon_light(px, G, bcx, G.PY0 + 8, ang, 7, 5.5, G.PY0, G.PY1 - 5)

    # the worker looks over the bottom edge at the left end, before the words
    up = (0, 0, 0, 0, 0, 0, 2, 5, 7, 7, 7, 7, 7, 5, 2, 0)[i]
    if up:
        hx = X0 + 3
        rows = CHAT_HEAD[:up]
        pal = dict(WORKER_PAL)
        if i == 11: pal["k"] = SKIN_D                                # he blinks
        stamp(px, G, hx, G.PY1 + 1 - up, rows, pal, outline=None)
        for r, row in enumerate(rows):                                # a dark rim, so the helmet stands off the tape
            for k, v in enumerate(row):
                if v == ".": continue
                for a, b in ((-1, 0), (1, 0), (0, -1)):
                    q = (hx + k + a, G.PY1 + 1 - up + r + b)
                    inrow = 0 <= q[1] - (G.PY1 + 1 - up) < len(rows) and 0 <= q[0] - hx < 9 and rows[q[1] - (G.PY1 + 1 - up)][q[0] - hx] != "."
                    if not inrow and q[1] <= G.PY1 and q[0] > X0 + 2: px[q] = OUT + (255,)

    gem = {(G.DIV - 3 + k, G.MID - 3 + r): GEM_PAL[v] for r, row in enumerate(GEM_CONE) for k, v in enumerate(row) if v != "."}
    C.gem_pixels(px, gem)
    return im
