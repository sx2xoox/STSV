"""ramen (라면): a boiling pot of ramyeon. The plate is the dented yellow nickel-silver pot itself, cut open: dark
red broth behind the words, its rim along the top, curly noodles on its floor, a handle at each end, gas flames
under it. Over the rim lies the broth's surface, seen a little from above (noodles, green onion, chilli flakes,
bubbles that swell and burst), and steam curls up from it. At the left a pair of steel chopsticks lifts a hank
of noodles out of the pot; at the right half a boiled egg floats under the lid, which
rests half open on the rim and the right handle, steam escaping from under it.

chat_frame: its chat banner (banner_themes/chat.py), drawn for one chat line. Both are loops of 16 frames."""
import math, random
from .lib_a import *
from . import chat as C
TITLE, SLUG = "라면의 달인", "ramen"
GEO = dict(side=14, top=30, bot=8)
STATIC = 0

# the pot's yellow metal: glint, lit, body, shade, deep shade, outline
Y_W, Y_L, Y_M, Y_D, Y_DD, Y_O = (255, 250, 206), (255, 226, 104), (242, 188, 44), (198, 136, 24), (138, 86, 16), (70, 38, 10)
# the broth: gloss, lit, body, shade, deep
B_W, B_L, B_M, B_D, B_DD = (255, 186, 96), (244, 108, 34), (212, 62, 20), (154, 34, 14), (96, 20, 12)
# noodles
N_W, N_L, N_M, N_D, N_DD = (255, 248, 200), (255, 226, 128), (246, 192, 74), (204, 134, 40), (142, 82, 26)
# green onion, chilli
O_W, O_L, O_M, O_D = (226, 250, 170), (150, 220, 84), (84, 172, 54), (38, 104, 40)
R_L, R_M, R_D = (255, 110, 70), (232, 44, 28), (140, 18, 16)
# egg white, yolk
E_W, E_L, E_M, E_D = (255, 255, 246), (240, 234, 214), (204, 192, 166), (146, 130, 110)
K_W, K_L, K_M, K_D = (255, 240, 160), (255, 204, 56), (248, 156, 24), (206, 104, 14)
# steel chopsticks
S_W, S_L, S_M, S_D, S_O = (250, 252, 255), (204, 212, 226), (146, 156, 176), (88, 96, 118), (36, 40, 56)
# gas flame
F_W, F_L, F_M, F_D = (226, 246, 255), (120, 206, 255), (48, 128, 250), (30, 62, 190)
STEAM = (255, 246, 236)

P = 32                                    # the big banner's tile (THEMES: tile=32)


def _stamp(px, G, x0, y0, rows, pal, flip=False):
    for r, row in enumerate(rows):
        if flip: row = row[::-1]
        for c, v in enumerate(row):
            if v in pal: put(px, G, x0 + c, y0 + r, pal[v])


METAL = {"W": Y_W, "L": Y_L, "M": Y_M, "D": Y_D, "d": Y_DD, "o": Y_O}
HANDLE = ("..oooooo",
          ".oWWLLLL",
          "oWLLMMMM",
          "oLMooooo",
          "oLMo....",
          "oLMo....",
          "oMDooooo",
          "oMDDDDDD",
          ".oDddddd",
          "..oooooo")


def _steam_tile(i):
    """the steam over one tile of the pot: {(column in the tile, rows over the rim): alpha}. Ribbons that snake as
    they rise (the wave travels up once a loop), thinning and fading, each ending in a curl."""
    out = {}
    t = 2 * math.pi * i / N
    def dab(x, y, al):
        q = (int(math.floor(x)) % P, int(y))
        if al > out.get(q, 0): out[q] = al
    for xc, ph, hmax, hand, strong in ((5.5, 0.0, 17, 1, 1.0), (15.5, 2.6, 10, -1, 0.7), (23.5, 4.4, 14, -1, 0.9), (29.5, 1.2, 7, 1, 0.55)):
        for h2 in range(hmax * 2):
            h = h2 / 2
            f = h / hmax
            a = 0.4 + 2.3 * f
            x = xc + hand * a * math.sin(h * 0.55 - t + ph) + hand * 1.5 * f * f
            pulse = 0.66 + 0.34 * math.sin(h * 0.45 - t * 2 + ph * 2)
            al = 255 * strong * (1 - f) ** 0.6 * pulse
            dab(x, h, al)
            if f < 0.6: dab(x + 1, h, al * 0.8)
        # the curl at its head: it hooks back over itself
        hx = xc + hand * 2.7 * math.sin(hmax * 0.55 - t + ph) + hand * 1.5
        for a_, b_, k in ((-hand, 0, 0.30), (-hand * 2, -1, 0.24), (-hand * 2, -2, 0.16)):
            dab(hx + a_, hmax + b_, 255 * strong * k)
    return out


def frame(G, i):
    t = 2 * math.pi * i / N
    im, px = G.canvas()
    X0, X1, Y0, Y1 = G.PX0, G.PX1, G.PY0, G.PY1
    T0 = X0 + 10                                             # where the tile's rhythm starts
    tc = lambda x: (x - T0) % P

    # ---- the pot's body: walls, rounded floor, the broth inside
    def inset(y):
        return {0: 4, 1: 2, 2: 1}.get(Y1 - y, 0)
    body = {(x, y) for y in range(Y0, Y1 + 1) for x in range(X0 + inset(y), X1 - inset(y) + 1)}
    wall = {p for p in body if any((p[0] + a, p[1] + b) not in body for a, b in ((1, 0), (-1, 0), (0, 1), (2, 0), (-2, 0), (1, 1), (-1, 1)))}

    # the surface over the rim: how many rows of it a column shows (the mouth is an ellipse seen from the side)
    SH, SR = 7, 6
    def rise(x):
        d = min(x - (X0 - 2), (X1 + 2) - x)
        if d < 0: return -1
        return SH if d >= SR else int(round(SH * math.sqrt(1 - ((SR - d) / SR) ** 2)))
    mouth = {(x, y) for x in range(X0 - 2, X1 + 3) for y in range(Y0 - rise(x), Y0)}
    back = {p for p in mouth if (p[0], p[1] - 1) not in mouth or (p[0] - 1, p[1]) not in mouth or (p[0] + 1, p[1]) not in mouth}
    inner = {p for p in mouth - back if any((p[0] + a, p[1] + b) in back for a, b in ((0, -1), (-1, 0), (1, 0)))}
    surf = mouth - back - inner

    # ---- steam (behind everything)
    st = _steam_tile(i)
    for x in range(X0 + 2, X1 - 1):
        for (c, h), al in st.items():
            if c != tc(x): continue
            blend(px, G, x, Y0 - rise(x) - 1 - h, STEAM, int(al))

    # ---- gas flames under the pot: blue tongues licking its floor, a lighter cone inside each, flickering
    for x in range(X0 + 5, X1 - 4):
        c, k = tc(x) % 8, tc(x) // 8
        h = max(1, FLAMES[(i + 3 * k) % 4][c] - (k % 2))
        for r in range(h):                                                # r: 0 at the tongue's foot
            e = h - 1 - r
            col = F_D if e == 0 and h >= 4 else F_M if e <= 1 or r == 0 else F_W if e >= 3 and h >= 6 and r <= 3 else F_L
            put(px, G, x, Y1 + 7 - r, col)

    # ---- the pot
    for (x, y) in body:
        g = (y - Y0) / 16
        if (x, y) in wall:
            left = x - X0 < X1 - x
            d = min(x - X0, X1 - x) - inset(y)
            if y >= Y1 - 2 and (x, y + 1) not in body:                   # the floor
                c = Y_DD if y == Y1 else Y_D
                if left and d < 3: c = Y_D
                if y == Y1 and tc(x) % 8 in (1, 2): c = Y_M               # the flames' light on it
            elif left: c = Y_L if d == 0 else Y_M
            else: c = Y_D if d == 0 else Y_M
        else:
            c = lerp((112, 28, 10), (58, 12, 8), g)
            s = 0.5 + 0.5 * math.sin(2 * math.pi * tc(x) / 16 + y * 0.7 - t)   # a slow swirl in the broth
            c = lerp(c, (130, 40, 10), 0.22 * s * (1 - g))
        px[x, y] = tuple(c) + (255,)
    # noodles on the pot's floor: two curly strands that undulate, one behind the other
    for s_, (ph, dr, hi, lo) in enumerate(((2.2, -1, N_D, N_DD), (0.0, 1, N_L, N_M))):
        for x in range(X0 + 3, X1 - 2):
            v = math.sin(2 * math.pi * tc(x) / 8 + ph + dr * t)
            y = Y1 - 1 - (v > 0.1)
            if (x, y) not in body or (x, y) in wall: continue
            put(px, G, x, y, hi if v > 0.1 else lo)
            if s_ and v > 0.85: put(px, G, x, y, N_W)
    # bubbles rising through the broth between the words (small and dim)
    br = random.Random(5)
    for k in range(P // 4):
        col = k * 4 + br.randint(0, 2); off = br.randint(0, N - 1)
        for x in range(X0 + 3, X1 - 2):
            if tc(x) != col: continue
            q = (i + off) % N
            y = Y1 - 3 - q
            if y > Y0 + 2 and (x, y) in body and (x, y) not in wall:
                put(px, G, x, y, (176, 60, 22) if q % 2 else (150, 46, 16))
    # the rim: a lip two rows deep, dented (the light breaks on it)
    for x in range(X0 - 2, X1 + 3):
        d = min(x - (X0 - 2), (X1 + 2) - x)
        dent = tc(x) in (4, 5, 12, 21, 22, 27)
        glint = (tc(x) - i) % 16 in (0, 1) or tc(x) in (9, 30)
        top = Y_W if glint else Y_L if not dent else Y_M
        low = Y_M if not dent else Y_D
        if tc(x) in (13, 23): low = Y_L
        if d == 0: top, low = (Y_M, Y_D) if x < G.CX else (Y_D, Y_DD)
        if x > X1 - 2: low = Y_D
        put(px, G, x, Y0, top); put(px, G, x, Y0 + 1, low)
        if X0 + 2 <= x <= X1 - 2: put(px, G, x, Y0 + 2, (74, 22, 10))   # its shadow on the broth

    # ---- the handles
    _stamp(px, G, X0 - 10, Y0 + 2, HANDLE, METAL)
    _stamp(px, G, X1 + 3, Y0 + 2, HANDLE, {**METAL, "W": Y_L, "L": Y_M, "M": Y_D, "D": Y_DD}, flip=True)
    for x, c in ((X0 - 2, Y_M), (X0 - 1, Y_M), (X1 + 1, Y_D), (X1 + 2, Y_D)):        # their rivet plates
        for y in range(Y0 + 2, Y0 + 12): put(px, G, x, y, c if y not in (Y0 + 4, Y0 + 9) else Y_W if x < G.CX else Y_L)
        put(px, G, x, Y0 + 12, Y_O)

    # ---- the mouth of the pot: back rim, inner wall, the broth's surface
    for (x, y) in mouth:
        if (x, y) in back:
            c = Y_L if x < X1 - 8 else Y_M
            if (tc(x) + i) % 16 in (7, 8) and (x, y - 1) not in mouth: c = Y_W
            if (x, y - 1) in mouth: c = Y_M if x < X0 + 8 else Y_D
        elif (x, y) in inner:
            c = Y_D if tc(x) not in (2, 9, 10, 20, 27) else Y_DD
        else:
            c = B_M
        px[x, y] = tuple(c) + (255,)
    top_of = lambda x: Y0 - rise(x) + 2                                   # the surface's first row at a column
    for (x, y) in surf:
        r = y - top_of(x)                                                 # 0 .. 4
        c = B_D if r == 0 else B_M
        if math.sin(2 * math.pi * tc(x) / 16 + r * 1.3 + t) > 0.8 and r >= 1: c = B_L   # a gloss that slides along
        px[x, y] = tuple(c) + (255,)
    # the noodles: curly strands, lit on their crests, a shadow under each
    for row, lam, amp, ph, dr in ((1.1, 8, 1.0, 0.0, 1), (3.2, 16, 1.0, 1.7, -1)):
        for x in range(X0 - 2, X1 + 3):
            a = 2 * math.pi * tc(x) / lam + ph + dr * t
            y = top_of(x) + int(round(row + amp * math.sin(a)))
            if (x, y) not in surf: continue
            if (x, y + 1) in surf and px[x, y + 1][:3] in (B_M, B_L, B_D): put(px, G, x, y + 1, B_D)
            put(px, G, x, y, N_W if math.sin(a) < -0.5 else N_L if math.cos(a) * dr < 0.3 else N_M)
    # what floats on it, tile by tile: rings of green onion, chilli flakes, bubbles that swell and burst
    bob = (0, 0, 1, 1, 1, 1, 0, 0, 0, 0, -1, -1, -1, -1, 0, 0)[i]
    for x0 in range(T0 - P, X1, P):
        def at(a, b, c, x0=x0):
            q = (x0 + a, Y0 - SH + 2 + b)
            if q in surf: put(px, G, q[0], q[1], c)
        for ox, oy in ((18 - (bob < 0), 1),):
            for a, b, c in ((1, 0, O_W), (2, 0, O_L), (0, 1, O_L), (3, 1, O_M), (1, 2, O_M), (2, 2, O_D), (1, 1, B_D), (2, 1, B_DD)):
                at(ox + a, oy + b, c)
        for a, b, m in ((8, 0, bob < 0), (28, 2, bob > 0)):
            at(a + m, b, R_L); at(a + m + 1, b, R_M)
        for a, b, m in ((3, 3, bob > 0), (13, 4, bob < 0)):
            at(a - m, b, O_L); at(a - m + 1, b, O_D)
        for bx, by, off in ((10, 2, 0), (25, 3, 9)):
            q = (i + off) % N
            if q < 4: at(bx, by, B_W); at(bx + 1, by, B_L)
            elif q < 9:
                for a, b, c in ((0, -1, B_W), (1, -1, B_L), (-1, 0, B_W), (0, 0, (255, 224, 170)), (1, 0, B_L), (2, 0, B_D), (0, 1, B_L), (1, 1, B_D)):
                    at(bx + a, by + b, c)
            elif q < 11:
                for a, b in ((-2, -1), (3, -1), (-1, -2), (2, -2), (-2, 1), (3, 1)): at(bx + a, by + b, B_W)
            elif q == 11:
                for a, b in ((-3, -2), (4, -2)): at(bx + a, by + b, B_L)

    # ---- the right end: half a boiled egg afloat
    ex = X1 - 9 + (1 if 5 <= i <= 12 else 0)
    for r, row in enumerate(BIG_EGG):
        for c_, v in enumerate(row):
            q = (ex + c_, Y0 - 7 + r)
            if v != "." and (v != "o" or q in surf): put(px, G, q[0], q[1], EGG_PAL[v])

    # ---- the lid, half open: its low end rests on the rim and the right handle, its other end is tilted up over
    # the egg, and steam escapes from under it. Seen from the side: a rim, a shallow dome, a round black knob.
    ang = math.radians(40)
    ux, uy, nx, ny = -math.cos(ang), -math.sin(ang), math.sin(ang), -math.cos(ang)
    bx_, by_, LL = X1 + 7.5, Y0 + 1.6, 20.0
    dome = lambda u: 2.2 + 5.0 * math.sin(math.pi * max(0.0, min(1.0, u / LL))) ** 0.6
    for h in range(13):                                                    # the steam from under its raised end
        for xc, ph_, strong in ((X1 - 7.0, 0.0, 1.0), (X1 - 4.0, 2.2, 0.6)):
            f = h / 13
            x = xc + (0.5 + 1.4 * f) * math.sin(h * 0.6 - t + ph_)
            al = 250 * strong * (1 - f) ** 0.6 * (0.66 + 0.34 * math.sin(h * 0.45 - 2 * t + ph_))
            y = Y0 - 9 - h - (3 if ph_ else 0)
            if x >= X1 - 9: blend(px, G, x, y, STEAM, int(al))
            if f < 0.6 and x + 1 >= X1 - 9: blend(px, G, x + 1, y, STEAM, int(al * 0.8))
    lid, knob = {}, {}
    for y in range(Y0 - 24, Y0 + 6):
        for x in range(X1 - 9, X1 + 14):
            rx, ry = x + 0.5 - bx_, y + 0.5 - by_
            u, v = rx * ux + ry * uy, rx * nx + ry * ny
            if 0 <= u <= LL and -0.7 <= v <= dome(u): lid[(x, y)] = (u, v)
            elif math.hypot(u - LL / 2, v - dome(LL / 2) - 2.2) <= 2.7: knob[(x, y)] = (u, v)
    both = set(lid) | set(knob)
    gl = (i * LL / 16 + 6) % LL                                            # a glint that runs along the rim
    for (x, y), (u, v) in lid.items():
        top = dome(u) - v
        if any((x + a, y + b) not in both for a, b in DIRS4): c = Y_O
        elif v < 1.4: c = Y_W if abs(u - gl) < 1.3 else Y_L if u > 3 else Y_M           # the rim
        elif v < 2.3: c = Y_D if u > 0.3 * LL else Y_DD                   # the fold where the dome starts
        elif top < 2.4 and u > 0.42 * LL: c = Y_W if 0.56 * LL < u < 0.8 * LL and top > 1.0 else Y_L
        else: c = Y_M if u > 0.3 * LL else Y_D
        px[x, y] = tuple(c) + (255,)
    kc = (LL / 2, dome(LL / 2) + 2.2)
    for (x, y), (u, v) in knob.items():
        if any((x + a, y + b) not in both for a, b in DIRS4): c = (18, 12, 14)
        elif u - kc[0] > 0.6 and v - kc[1] > -0.4: c = (150, 136, 130) if u - kc[0] < 1.6 and v - kc[1] > 0.4 else (92, 76, 70)
        else: c = (54, 40, 40) if v > kc[1] - 1.2 else (34, 24, 26)
        px[x, y] = tuple(c) + (255,)

    # ---- the left end: steel chopsticks lifting a hank of noodles
    tipx, tipy = X0 + 6, Y0 - 18
    sway = math.sin(t)
    sticks = [line(tipx + a, tipy + b, tipx + c, tipy + d) for a, b, c, d in ((-19, -12, 4, 2), (-14, -18, 5, -2))]
    for pts in sticks:
        for (x, y) in pts:
            for a, b in ((0, -1), (-1, 0), (1, 0), (0, 2), (-1, 1), (1, 1)): put(px, G, x + a, y + b, S_O)
    for k, pts in enumerate(sticks):
        n = len(pts)
        for j, (x, y) in enumerate(pts):
            gl_ = (j - i * 2 + k * 9) % 32 < 3
            put(px, G, x, y, S_W if gl_ else S_L if j < n * 0.75 else S_M)
            put(px, G, x, y + 1, S_M if j < n * 0.75 else S_D)
        for j in (2, 4, 6):                                                # the grooves of the grip
            put(px, G, pts[j][0], pts[j][1], S_D)
    # the hank: strands side by side, curling as they hang, swaying at the foot
    _hank(px, G, put, tipx - 1, tipy, (Y0 - 3) - tipy, t)
    for a, b in ((-5, 0), (6, -1)):                                        # splashes where the hank leaves the broth
        if (i + a) % 4 < 2: put(px, G, tipx - 1 + a + round(sway), Y0 - 3 + b, B_W)

    # ---- the gem: half a boiled egg (recorded in the gem pass: it becomes a glyph of its own)
    cx, cy = G.DIV, G.MID
    for r, row in enumerate((".WWL.", "WWKWL", "WKHkL", "WKkkM", "LLkLM", ".LMM.")):
        for c_, v in enumerate(row):
            if v != ".": gem_put(px, G, cx - 2 + c_, cy - 2 + r, EGG_PAL[v])
    return im


FLAMES = ((1, 3, 5, 7, 5, 3, 1, 1), (1, 2, 5, 6, 6, 3, 2, 1), (2, 3, 6, 7, 4, 2, 1, 1), (1, 3, 4, 6, 5, 4, 2, 1))   # a tongue's columns, per flicker step


def _hank(px, G, put, cx, y0, L, t):
    """a hank of noodles hanging from (cx, y0) over L rows: three strands side by side (each two pixels, lit at
    its left, a dark line between them), curling together as they hang, swaying towards the foot"""
    sway = math.sin(t)
    for d in range(L + 1):
        f = d / L
        open_ = min(1.0, 0.35 + d / 4)                                    # the strands part under the sticks
        for k in range(3):
            w = math.sin(d * 0.8 + t + 0.3 * k)
            x = int(round(cx + (k - 1) * 3 * open_ - 0.5 + 1.2 * w * min(1, d / 3) + 1.6 * sway * f * f))
            c0, c1 = ((N_W, N_L), (N_L, N_M), (N_L, N_D))[k]
            if k == 0 and w > 0.6: c0 = N_L
            put(px, G, x - 1, y0 + 1 + d, N_DD)
            put(px, G, x, y0 + 1 + d, c0)
            put(px, G, x + 1, y0 + 1 + d, c1)
            put(px, G, x + 2, y0 + 1 + d, N_DD)
    for a, b, c in ((-3, 0, N_M), (-2, -1, N_L), (-1, -1, N_W), (0, -1, N_L), (1, -1, N_M), (2, 0, N_D), (-2, 0, N_L), (-1, 0, N_W), (0, 0, N_L), (1, 0, N_M),
                    (-3, -1, N_DD), (-2, -2, N_DD), (-1, -2, N_DD), (0, -2, N_DD), (1, -2, N_DD), (2, -1, N_DD), (3, 0, N_DD), (-4, 0, N_DD)):
        put(px, G, cx + a, y0 + b, c)


BIG_EGG = ("..oooo...",
           ".oWWWLoo.",
           "oWWKKLLLo",
           "WWKHKkLMo",
           "WLKKkkLMo",
           "oLLkkLMDo",
           ".oMMMDDo.")
EGG_PAL = {"W": E_W, "L": E_L, "M": E_M, "D": E_D, "K": K_L, "H": K_W, "k": K_M, "d": K_D, "o": (84, 20, 12)}


# ------------------------------------------------------------------------------------------------
# The chat banner: the same pot cut open along one chat line. The rim runs along the top (two rows of yellow
# metal, dented, glints on it), the pot's walls close the ends, and the bottom two rows are the noodles: curly
# strands that undulate, their crests rising dark into the letters' feet. Between them the broth, dark red behind
# the words: bubbles climb through it and burst under the rim (a spark on the metal), bits of green onion and
# chilli flakes turn slowly in it. Off the left end steel chopsticks hold up a hank of noodles that sways and
# steams; in the pot's right end, after the words, half a boiled egg bobs beside a ring of green onion; off the
# right end the pot's handle. Steam: white over both ends (off the hank, beside the egg and across the rim), very
# dim wisps (0.10 luminance at most) under the rim behind the words; a glint travels along the rim.
# ------------------------------------------------------------------------------------------------
CHAT_EGG = ("....oooo....",
            "..ooWWWWoo..",
            ".oWWWWWWWLo.",
            ".oWWWKKKLLo.",
            "oWWWKHHKkLLo",
            "oWWKHKKKkkLo",
            "oWWKKKKkkkLo",
            "oWLKKKkkkdLo",
            "oWLLKkkkdLMo",
            ".oLLLkddLMo.",
            ".oLLLLLLMMo.",
            "..ooLMMMoo..",
            "....oooo....")
CHAT_RING = (".WLLM.", "WLooMD", "Lo..oD", "LMooMD", ".MDDD.")
CHAT_GEM = ("..WWW..", ".WWWWL.", "WWKKLLL", "WKHKkLL", "WKKkkLM", ".LkkLM.", "..LMM..")
CHAT_BUBBLES = ((5, 0), (14, 9), (22, 4), (30, 13), (39, 2), (47, 11), (55, 6), (62, 15))   # column in the tile, frame offset
CHAT_BITS = ((10, 6, 0, 0.0), (27, 10, 1, 1.5), (43, 5, 1, 3.0), (52, 10, 0, 4.2), (34, 8, 0, 2.0))   # column in the tile, row, onion or chilli, where on its round


def chat_geo(Geo):
    return Geo(TITLE, tile=C.TILE, pointed=False, grow=16, end=20)


def _phase(G, x):
    """the column of the 16-column rhythm a plate column is on: the tile's own up to the right end, which starts a
    cell of its own (the plate grows by whole cells, so the rhythm runs on into it)"""
    return (x - G.TILE0 if x < G.R0 else x - G.R0) % 16


def chat_frame(G, i):
    im, px = G.canvas()
    t = 2 * math.pi * i / N
    X0, X1 = G.PX0, G.PX1
    BROTH0, BROTH1 = (112, 28, 10), (58, 12, 8)
    for (x, y) in G.inside:
        ph = _phase(G, x)
        d = min(x - X0, X1 - x)
        left = x - X0 < X1 - x
        if y < 2:                                                         # the rim
            dent = ph in (5, 6, 11)
            run = (ph - i) % 16                                           # a glint that travels along the hot metal
            if y == 0: c = Y_W if run < 3 else Y_M if dent else Y_L
            else: c = Y_W if run == 1 else Y_L if run in (0, 2) or ph == 12 else Y_D if dent else Y_M
            if d < 1: c = Y_M if left else Y_D
        elif d < 3:                                                       # the pot's wall
            if y == 17 and d == 0: continue
            c = ((Y_L, Y_M, Y_D) if left else (Y_DD, Y_D, Y_M))[d]
            if y == 17 or (y == 16 and d == 0): c = Y_DD
        elif y == 2:
            c = (62, 18, 10)                                              # the rim's shadow on the broth
        else:
            g = (y - 3) / 12
            c = C.lerp(BROTH0, BROTH1, g)
            s = 0.5 + 0.5 * math.sin(2 * math.pi * ph / 16 + y * 0.6 - t)  # a slow swirl
            c = C.hush(C.lerp(c, (136, 42, 10), 0.25 * s * (1 - g)), 0.05)
            # the noodles: two curly strands woven through the bottom two rows, out of phase and running against
            # each other (a lit one over a shaded one, dark broth in the gaps, a glint on every crest); a third,
            # longer one arches into the letters' feet, dark amber there
            sa = math.sin(2 * math.pi * ph / 16 + t)
            if y >= 16:
                c = (52, 10, 8)
                for phase, tones in ((2 * math.pi * ph / 8 - t + 2.0, (N_L, N_M, N_D)), (2 * math.pi * (ph + 0.5) / 8 + t, (N_W, N_L, N_M))):
                    v = math.sin(phase)
                    if abs(v) < 0.3: continue                             # where the strand turns it is hidden
                    if (y == 16) == (v > 0): c = tones[0] if v > 0.9 else tones[1] if v > 0 else tones[2]
                if y == 16 and sa < -0.2 and c == (52, 10, 8): c = C.hush((250, 170, 40), 0.2)
            elif y == 15 and 0.15 < sa <= 0.8: c = C.hush((250, 170, 40), 0.115)
            elif y == 14 and sa > 0.8: c = C.hush((250, 170, 40), 0.10)
        px[x, y] = tuple(c) + (255,)
    for x, c0, c1 in ((X0 - 2, Y_D, Y_DD), (X0 - 1, Y_L, Y_M), (X1 + 1, Y_M, Y_D), (X1 + 2, Y_D, Y_DD)):   # the lip
        C.put(px, G, x, 0, c0); C.put(px, G, x, 1, c1)

    def wisp(xc, y0, n, ph_, cap=None, strong=1.0, lo=-10 ** 6, hi=10 ** 6):
        """a ribbon of steam rising n rows from (xc, y0), snaking (the wave travels up once a loop), fading; with a
        cap it is hushed to that luminance (behind the words), else it is white over whatever is there"""
        for h in range(n):
            f = h / n
            x = int(math.floor(xc + (0.6 + 1.5 * f) * math.sin(h * 0.9 - t + ph_)))
            k = strong * (1 - f) ** 0.6 * (0.62 + 0.38 * math.sin(h * 0.6 - 2 * t + ph_))
            y = y0 - h
            if not (lo <= x < hi and 0 <= y < 18 and 0 <= x < G.W): continue
            if cap is None:
                C.blend(px, G, x, y, STEAM, int(255 * min(1, k * 1.25)))
                if f < 0.55 and x + 1 < hi: C.blend(px, G, x + 1, y, STEAM, int(200 * k))
            elif px[x, y][3]: px[x, y] = C.hush(C.lerp(px[x, y][:3], (255, 226, 210), 0.5 * k), cap) + (255,)

    for x0 in range(G.TILE0 - 64, G.R0, 64):
        # steam inside the pot, under the rim: very dim wisps drifting up
        for col, ph_ in ((11, 0.0), (31, 2.1), (40, 4.0), (57, 5.2)):
            wisp(x0 + col, 8, 6, ph_, cap=0.095, lo=X0 + 4, hi=G.R0 - 1)
        # bubbles: each climbs to the rim and bursts there (a spark on the metal)
        for col, off in CHAT_BUBBLES:
            x, k = x0 + col, (i + off) % N
            if not X0 + 4 <= x < G.R0 - 2: continue
            if k < 10:
                y = 13 - k
                C.put(px, G, x, y, C.hush((255, 120, 30), 0.11)); C.put(px, G, x + 1, y, C.hush((230, 70, 20), 0.075))
                C.put(px, G, x, y + 1, C.hush((230, 70, 20), 0.075)); C.put(px, G, x + 1, y + 1, C.hush((200, 50, 16), 0.055))
            elif k < 12:
                r = k - 9
                for a_ in (-r, r + 1): C.put(px, G, x + a_, 3, C.hush((255, 130, 40), 0.12 if r == 1 else 0.08))
                if r == 1:
                    C.put(px, G, x, 1, Y_W); C.put(px, G, x + 1, 1, Y_W); C.put(px, G, x, 2, C.hush((255, 130, 40), 0.12))
        # bits of green onion and chilli flakes, turning slowly in the broth
        for col, row, kind, ph in CHAT_BITS:
            x = x0 + col + int(round(2.4 * math.cos(t + ph))); y = row + int(round(1.3 * math.sin(t + ph)))
            if not X0 + 4 <= x < G.R0 - 3: continue
            if kind == 0:
                C.put(px, G, x, y, C.hush(O_L, 0.12)); C.put(px, G, x + 1, y, C.hush(O_M, 0.09))
                C.put(px, G, x, y + 1, C.hush(O_M, 0.08)); C.put(px, G, x + 1, y + 1, C.hush(O_D, 0.05))
            else:
                C.put(px, G, x, y, C.hush((255, 60, 30), 0.10)); C.put(px, G, x + 1, y, C.hush((230, 30, 20), 0.065))

    # ---- in the pot's right end, after the words: half a boiled egg, a ring of green onion, chilli flakes
    bob = 1 if 4 <= i <= 10 else 0
    for r, row in enumerate(CHAT_EGG):
        for c_, v in enumerate(row):
            if v != ".": C.put(px, G, X1 - 16 + c_, 2 + bob + r, EGG_PAL[v])
    rb = 1 if 8 <= i <= 14 else 0
    for r, row in enumerate(CHAT_RING):
        for c_, v in enumerate(row):
            if v != ".": C.put(px, G, X1 - 26 + c_ + (1 if 2 <= i <= 9 else 0), 9 + rb + r, {"W": O_W, "L": O_L, "M": O_M, "D": O_D, "o": (30, 60, 24)}[v])
    for a_, b_, m in ((-22, 4, i % 8 < 4), (-27, 6, i % 8 >= 4), (-19, 6, i % 16 < 8)):
        C.put(px, G, X1 + a_ + m, b_, R_L); C.put(px, G, X1 + a_ + m + 1, b_, R_M)

    # steam over the pot's right end: beside the egg and over it, across the rim
    wisp(X1 - 20, 8, 9, 0.6, lo=X1 - 30, hi=X1 - 2)
    wisp(X1 - 4.5, 11, 12, 3.0, strong=0.9, lo=X1 - 6, hi=X1 - 2)
    wisp(X1 - 27, 6, 7, 4.4, strong=0.7, lo=X1 - 31, hi=X1 - 2)

    # ---- off the right end: the handle
    for r, row in enumerate(HANDLE):
        for c_, v in enumerate(row[::-1]):
            if v in METAL: C.put(px, G, X1 + 1 + c_, 3 + r, {**METAL, "W": Y_L, "L": Y_M, "M": Y_D, "D": Y_DD}[v])

    # ---- off the left end: steel chopsticks holding up a hank of noodles
    tx, ty = X0 - 7, 7
    sticks = [C.line(ax, ay, bx, by) for ax, ay, bx, by in ((X0 - 22, 2, tx + 2, ty + 3), (X0 - 17, 0, tx + 3, ty))]
    for pts in sticks:
        for (x, y) in pts:
            for a_, b_ in ((0, -1), (-1, 0), (1, 0), (0, 2), (-1, 1), (1, 1)): C.put(px, G, x + a_, y + b_, S_O)
    for k, pts in enumerate(sticks):
        n = len(pts)
        for j, (x, y) in enumerate(pts):
            gl_ = (j - i * 2 + k * 7) % 32 < 3
            C.put(px, G, x, y, S_W if gl_ else S_L if j < n * 0.7 else S_M)
            C.put(px, G, x, y + 1, S_M if j < n * 0.7 else S_D)
    _hank(px, G, C.put, tx - 2, ty, 17 - ty - 1, t)
    # the steam off the hank and off the pot's left end
    for xc, y0, n, ph_ in ((X0 - 5.0, ty - 3, 5, 0.0), (X0 - 12.0, ty - 4, 4, 2.4), (X0 - 4.0, 15, 9, 4.0)):
        for h in range(n):
            f = h / n
            x = int(math.floor(xc + (0.6 + 1.2 * f) * math.sin(h * 1.0 - t + ph_)))
            if 0 <= y0 - h and px[x, y0 - h][3] == 0:
                C.blend(px, G, x, y0 - h, STEAM, int(235 * (1 - f) ** 0.6 * (0.62 + 0.38 * math.sin(h * 0.6 - 2 * t + ph_))))

    C.gem_pixels(px, {(G.DIV - 3 + c_, G.MID - 3 + r): EGG_PAL[v] for r, row in enumerate(CHAT_GEM) for c_, v in enumerate(row) if v != "."})
    return im
