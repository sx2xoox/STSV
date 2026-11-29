"""ramen (라면): a boiling pot of ramyeon. The plate is the dented yellow nickel-silver pot itself, cut open: dark
red broth behind the words, its rim along the top, curly noodles on its floor, a handle at each end, gas flames
under it. Over the rim lies the broth's surface, seen a little from above (noodles, green onion, chilli flakes,
bubbles that swell and burst), and steam curls up from it. At the left a pair of steel chopsticks lifts a hank
of noodles out of the pot; at the right half a boiled egg floats and the lid leans against the pot.

chat_frame: its chat banner (banner_themes/chat.py), drawn for one chat line. Both are loops of 16 frames."""
import math, random
from .lib_a import *
from . import chat as C
TITLE, SLUG = "라면의 달인", "ramen"
GEO = dict(side=19, top=27, bot=5)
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
            al = 205 * strong * (1 - f) ** 0.7 * pulse
            dab(x, h, al)
            if f < 0.5: dab(x + 1, h, al * 0.75)
        # the curl at its head: it hooks back over itself
        hx = xc + hand * 2.7 * math.sin(hmax * 0.55 - t + ph) + hand * 1.5
        for a_, b_, k in ((-hand, 0, 0.30), (-hand * 2, -1, 0.24), (-hand * 2, -2, 0.16)):
            dab(hx + a_, hmax + b_, 205 * strong * k)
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

    # ---- gas flames under the pot: a row of small blue tongues
    for x in range(X0 + 5, X1 - 4):
        c, k = tc(x) % 4, tc(x) // 4
        fl = (i + k * 3) % 4
        h = (3, 4, 3, 2)[(fl + c) % 4] if c in (1, 2) else (1, 2, 1, 2)[(fl + c) % 4]
        for r in range(h):
            col = F_W if r == 0 and c in (1, 2) else F_L if r < 2 else F_M
            if r == h - 1 and h > 1: col = F_D if c in (1, 2) else F_M
            put(px, G, x, Y1 + 1 + r, col)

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
    # noodles on the pot's floor: curly strands that undulate
    for x in range(X0 + 3, X1 - 2):
        for s, (row, ph, dr) in enumerate(((Y1 - 2, 0.0, 1), (Y1 - 1, 2.2, -1))):
            v = math.sin(2 * math.pi * tc(x) / 8 + ph + dr * t)
            y = row + (0 if v > 0 else -1) if s == 0 else row + (0 if v > -0.2 else -1)
            if (x, y) not in body or (x, y) in wall or (x, y) in G.text_near: continue
            c = (N_L if v < -0.5 else N_M) if s == 0 else (N_M if v < -0.6 else N_D)
            if y <= Y1 - 3: c = lerp(c, N_D, 0.35)
            put(px, G, x, y, c)
    # bubbles rising through the broth between the words (small and dim)
    br = random.Random(5)
    for k in range(P // 4):
        col = k * 4 + br.randint(0, 2); off = br.randint(0, N - 1)
        for x in range(X0 + 3, X1 - 2):
            if tc(x) != col: continue
            q = (i + off) % N
            y = Y1 - 3 - q
            if y > Y0 + 2 and (x, y) not in G.text_near and (x, y) in body and (x, y) not in wall:
                put(px, G, x, y, (176, 60, 22) if q % 2 else (150, 46, 16))
    # the rim: a lip two rows deep, dented (the light breaks on it)
    for x in range(X0 - 2, X1 + 3):
        d = min(x - (X0 - 2), (X1 + 2) - x)
        dent = tc(x) in (4, 5, 12, 21, 22, 27)
        glint = (tc(x) - i) % P in (0, 1) or tc(x) in (9, 17, 30)
        top = Y_W if glint else Y_L if not dent else Y_M
        low = Y_M if not dent else Y_D
        if tc(x) in (13, 23): low = Y_L
        if d == 0: top, low = (Y_M, Y_D) if x < G.CX else (Y_D, Y_DD)
        if x > X1 - 2: low = Y_D
        put(px, G, x, Y0, top); put(px, G, x, Y0 + 1, low)
        if X0 + 2 <= x <= X1 - 2 and (x, Y0 + 2) not in G.text_near: put(px, G, x, Y0 + 2, (74, 22, 10))   # its shadow on the broth

    # ---- the handles
    _stamp(px, G, X0 - 10, Y0 + 2, HANDLE, METAL)
    _stamp(px, G, X1 + 3, Y0 + 2, HANDLE, {**METAL, "W": Y_L, "L": Y_M, "M": Y_D, "D": Y_DD}, flip=True)
    for x, c in ((X0 - 2, Y_M), (X0 - 1, Y_M), (X1 + 1, Y_D), (X1 + 2, Y_D)):        # their rivet plates
        for y in range(Y0 + 2, Y0 + 12): put(px, G, x, y, c if y not in (Y0 + 4, Y0 + 9) else Y_W if x < G.CX else Y_L)
        put(px, G, x, Y0 + 12, Y_O)

    # ---- the mouth of the pot: back rim, inner wall, the broth's surface
    for (x, y) in mouth:
        if (x, y) in back:
            c = Y_L if x < G.CX + 20 else Y_M
            if (tc(x) + i) % P in (7, 8) and (x, y - 1) not in mouth: c = Y_W
            if (x, y - 1) in mouth: c = Y_M if x < G.CX else Y_D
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
    for row, lam, amp, ph, dr in ((1.0, 8, 1.0, 0.0, 1), (2.6, 16, 1.2, 1.7, -1), (3.6, 8, 0.8, 3.4, 1)):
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
        for ox, oy in ((2 + (bob > 0), 1), (19 - (bob < 0), 2)):
            for a, b, c in ((1, 0, O_W), (2, 0, O_L), (0, 1, O_L), (3, 1, O_M), (1, 2, O_M), (2, 2, O_D), (1, 1, B_D), (2, 1, B_DD)):
                at(ox + a, oy + b, c)
        for a, b, m in ((8, 0, bob < 0), (14, 4, bob > 0), (27, 1, bob > 0), (30, 4, bob < 0)):
            at(a + m, b, R_L); at(a + m + 1, b, R_M)
        for a, b, m in ((7, 4, bob > 0), (24, 4, bob < 0), (15, 0, bob > 0)):
            at(a - m, b, O_L); at(a - m + 1, b, O_D)
        for bx, by, off in ((11, 2, 0), (25, 2, 9), (5, 3, 5)):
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
    ex, ey = X1 - 5, Y0 - 4 + (1 if 5 <= i <= 10 else 0)
    _stamp(px, G, ex - 4, ey - 4, BIG_EGG, EGG_PAL)

    # ---- the lid, leaning against the pot's right handle
    lx, ly = X1 + 19, Y0 + 8
    RX, RY, CO, SI = 6.4, 12.6, 0.94, 0.34
    uv = {}
    for y in range(Y0 - 8, Y1 + 8):
        for x in range(X1 + 6, X1 + 32):
            dx, dy = x - lx, y - ly + 0.5
            u_, v_ = dx * CO - dy * SI, dx * SI + dy * CO
            if (u_ / RX) ** 2 + (v_ / RY) ** 2 <= 1: uv[(x, y)] = (u_ / RX, v_ / RY)
    gl = ((i * 3) % 48) / 10 - 1.6                                         # a glint that slides down the lid
    for (x, y), (u_, v_) in uv.items():
        r = math.hypot(u_, v_)
        edge = any((x + a, y + b) not in uv for a, b in DIRS4)
        lit = -(u_ * 0.8 + v_ * 0.6)                                       # light from the upper left
        if edge: c = Y_O
        elif r > 0.84: c = Y_W if lit > 0.62 else Y_L if lit > 0.1 else Y_D if lit > -0.5 else Y_DD
        elif r > 0.68: c = Y_D if lit > -0.2 else Y_DD
        else:
            c = Y_L if lit > 0.28 else Y_M if lit > -0.12 else Y_D
            if 0.36 < lit and r > 0.3: c = Y_W
            if abs(v_ - gl) < 0.09 and c in (Y_L, Y_M): c = Y_W
        px[x, y] = tuple(c) + (255,)
    _stamp(px, G, lx - 1, ly - 3, (".oo.", "oHko", "okKo", "oKKo", ".oo."), {"o": (22, 14, 16), "H": (170, 150, 140), "k": (84, 64, 58), "K": (48, 34, 34)})

    # ---- the left end: steel chopsticks lifting a hank of noodles
    tipx, tipy = X0 + 6, Y0 - 16
    sway = math.sin(t)
    L = (Y0 - 3) - tipy
    for s, (x_off, ph, tone) in enumerate(((-4, 0.0, 0), (-2, 1.6, 1), (0, 3.1, 0), (2, 4.4, 1), (4, 5.6, 2))):
        for d in range(L + 1 + (s % 2)):
            f = d / L
            w = math.sin(d * 1.3 + ph + t)
            x = tipx - 1 + x_off * (0.45 + 0.55 * min(1, f * 2.5)) + sway * 1.4 * f * f + 0.9 * w * min(1, d / 2)
            y = tipy + 1 + d
            xi = int(round(x))
            c = (N_L, N_M, N_D)[tone]
            if tone == 0 and w < -0.3: c = N_W
            put(px, G, xi + 1, y, N_DD)
            put(px, G, xi, y, c)
    for a, b, c in ((-3, 0, N_M), (-2, -1, N_L), (-1, -1, N_W), (0, -1, N_L), (1, -1, N_M), (2, 0, N_D), (-2, 0, N_L), (-1, 0, N_L), (0, 0, N_M), (1, 0, N_D),
                    (-3, -1, N_DD), (-2, -2, N_DD), (-1, -2, N_DD), (0, -2, N_DD), (1, -2, N_DD), (2, -1, N_DD)):
        put(px, G, tipx - 1 + a, tipy + b, c)
    for a, b in ((-5, 0), (5, -1)):                                        # splashes where the hank leaves the broth
        if (i + a) % 4 < 2: put(px, G, tipx - 1 + a + round(sway), Y0 - 3 + b, B_W)
    # the sticks: two flat steel bars from the upper left
    for k, (dx0, dy0, dx1, dy1) in enumerate(((-18, -15, 3, 1), (-14, -17, 4, -1))):
        pts = line(tipx + dx0, tipy + dy0, tipx + dx1, tipy + dy1)
        S = set(pts) | {(x, y + 1) for x, y in pts}
        for (x, y) in S:
            for a, b in DIRS4:
                q = (x + a, y + b)
                if q not in S and 0 <= q[0] < G.W and 0 <= q[1] < G.H and px[q][:3] not in (S_W, S_L, S_M, S_D):
                    put(px, G, q[0], q[1], S_O)
        n = len(pts)
        for j, (x, y) in enumerate(pts):
            gl_ = (j - i * 2 + k * 9) % 32 < 3
            put(px, G, x, y, S_W if gl_ else S_L if j < n * 0.75 else S_M)
            put(px, G, x, y + 1, S_M if j < n * 0.75 else S_D)
        for j in (2, 4, 6):                                                # the grooves of the grip
            x, y = pts[j]; put(px, G, x, y, S_D)

    # ---- the gem: half a boiled egg (recorded in the gem pass: it becomes a glyph of its own)
    cx, cy = G.DIV, G.MID
    for r, row in enumerate((".WWL.", "WWKWL", "WKHkL", "WKkkM", "LLkLM", ".LMM.")):
        for c_, v in enumerate(row):
            if v != ".": gem_put(px, G, cx - 2 + c_, cy - 2 + r, EGG_PAL[v])
    return im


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
# right end the pot's handle, and the lid leaning on it.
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
CHAT_BITS = ((10, 6, 0, 0.0), (27, 9, 1, 1.5), (43, 5, 1, 3.0), (52, 10, 0, 4.2), (35, 12, 0, 2.0), (18, 11, 1, 5.0), (59, 7, 1, 0.7), (3, 9, 0, 3.6))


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
            if y == 0: c = Y_W if ph in (2, 3) or (ph == 13 and (i + x // 16) % 8 < 3) else Y_M if dent else Y_L
            else: c = Y_D if dent else Y_L if ph == 12 else Y_M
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
            # the noodles: two curly strands over a tangle, bright on the bottom rows, dark where they rise
            a, b = 2 * math.pi * ph / 16 + t, 2 * math.pi * ph / 8 - t + 1.0
            s1, s2 = int(round(15.3 - 1.5 * math.sin(a))), int(round(16.4 - 0.9 * math.sin(b)))
            n = None
            if y == s1: n = N_W if math.sin(a) > 0.55 else N_L
            elif y == s2: n = N_L if math.sin(b) > 0.6 else N_M
            elif y >= 16 and y > min(s1, s2): n = (N_D, N_DD, N_D, B_D)[(ph + 2 * y) % 4]
            elif y >= 16: n = B_D
            if n: c = n if y >= 16 else C.hush(n, {15: 0.13, 14: 0.09}.get(y, 0.06))
        px[x, y] = tuple(c) + (255,)
    for x, c0, c1 in ((X0 - 2, Y_D, Y_DD), (X0 - 1, Y_L, Y_M), (X1 + 1, Y_M, Y_D), (X1 + 2, Y_D, Y_DD)):   # the lip
        C.put(px, G, x, 0, c0); C.put(px, G, x, 1, c1)

    for x0 in range(G.TILE0 - 64, G.R0, 64):
        # bubbles: each climbs to the rim and bursts there (a spark on the metal)
        for col, off in CHAT_BUBBLES:
            x, k = x0 + col, (i + off) % N
            if not X0 + 4 <= x < G.R0 - 2: continue
            if k < 10:
                y = 13 - k
                C.put(px, G, x, y, C.hush((236, 104, 40), 0.10)); C.put(px, G, x + 1, y, C.hush((190, 60, 24), 0.07))
                C.put(px, G, x, y - 1, C.hush((255, 180, 100), 0.13))
            elif k < 12:
                r = k - 9
                for a_ in (-r, r + 1): C.put(px, G, x + a_, 3, C.hush((255, 170, 90), 0.13 if r == 1 else 0.08))
                if r == 1:
                    C.put(px, G, x, 1, Y_W); C.put(px, G, x + 1, 1, Y_W); C.put(px, G, x, 2, C.hush((255, 170, 90), 0.12))
        # bits of green onion and chilli flakes, turning slowly in the broth
        for col, row, kind, ph in CHAT_BITS:
            x = x0 + col + int(round(2.4 * math.cos(t + ph))); y = row + int(round(1.3 * math.sin(t + ph)))
            if not X0 + 4 <= x < G.R0 - 3: continue
            if kind == 0:
                C.put(px, G, x, y, C.hush(O_L, 0.12)); C.put(px, G, x + 1, y, C.hush(O_M, 0.09))
                C.put(px, G, x, y + 1, C.hush(O_M, 0.08)); C.put(px, G, x + 1, y + 1, C.hush(O_D, 0.05))
            else:
                C.put(px, G, x, y, C.hush(R_L, 0.10)); C.put(px, G, x + 1, y, C.hush(R_M, 0.07))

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

    # ---- off the right end: the handle, and the lid leaning on it
    for r, row in enumerate(HANDLE):
        for c_, v in enumerate(row[::-1]):
            if v in METAL: C.put(px, G, X1 + 1 + c_, 3 + r, {**METAL, "W": Y_L, "L": Y_M, "M": Y_D, "D": Y_DD}[v])
    lx, ly = X1 + 16.5, 8.5
    uv = {}
    for y in range(18):
        for x in range(X1 + 9, X1 + 23):
            dx, dy = x + 0.5 - lx, y + 0.5 - ly
            u_, v_ = dx * 0.96 - dy * 0.26, dx * 0.26 + dy * 0.96
            if (u_ / 4.6) ** 2 + (v_ / 9.0) ** 2 <= 1 and x < G.W: uv[(x, y)] = (u_ / 4.6, v_ / 9.0)
    gl = ((i * 3) % 48) / 10 - 1.6
    for (x, y), (u_, v_) in uv.items():
        r = math.hypot(u_, v_)
        edge = any((x + a_, y + b_) not in uv for a_, b_ in DIRS4)
        lit = -(u_ * 0.8 + v_ * 0.6)
        if edge: c = Y_O if lit < 0.2 else Y_DD
        elif r > 0.8: c = Y_W if lit > 0.6 else Y_L if lit > 0.1 else Y_D if lit > -0.5 else Y_DD
        elif r > 0.6: c = Y_D if lit > -0.2 else Y_DD
        else:
            c = Y_L if lit > 0.22 else Y_M if lit > -0.12 else Y_D
            if abs(v_ - gl) < 0.1 and c in (Y_L, Y_M): c = Y_W
        px[x, y] = tuple(c) + (255,)
    for r, row in enumerate((".oo.", "oHko", "okKo", ".oo.")):
        for c_, v in enumerate(row):
            if v != ".": C.put(px, G, int(lx) - 1 + c_, int(ly) - 2 + r, {"o": (22, 14, 16), "H": (170, 150, 140), "k": (84, 64, 58), "K": (48, 34, 34)}[v])

    # ---- off the left end: steel chopsticks holding up a hank of noodles
    tx, ty = X0 - 7, 7
    for k, (ax, ay, bx, by) in enumerate(((X0 - 22, 1, tx + 1, ty + 2), (X0 - 19, 0, tx + 2, ty))):
        pts = C.line(ax, ay, bx, by)
        n = len(pts)
        for j, (x, y) in enumerate(pts):
            gl_ = (j - i * 2 + k * 7) % 32 < 3
            C.put(px, G, x, y + 2, S_O)
            C.put(px, G, x, y, S_W if gl_ else S_L if j < n * 0.7 else S_M)
            C.put(px, G, x, y + 1, S_M if j < n * 0.7 else S_D)
    sway = math.sin(t)
    for s, (x_off, ph, tone) in enumerate(((-4, 0.0, 0), (-2, 1.6, 1), (0, 3.1, 0), (2, 4.4, 1), (4, 5.6, 2))):
        for d_ in range(0, 18 - ty - 1):
            f = d_ / 9
            w = math.sin(d_ * 1.3 + ph + t)
            x = tx - 2 + x_off * (0.5 + 0.5 * min(1, f * 2.5)) + sway * 1.4 * f * f + 0.9 * w * min(1, d_ / 2)
            xi, y = int(round(x)), ty + 1 + d_
            if y > 17 - (s % 2): continue
            c = (N_L, N_M, N_D)[tone]
            if tone == 0 and w < -0.3: c = N_W
            C.put(px, G, xi + 1, y, N_DD); C.put(px, G, xi, y, c)
    for a_, b_, c in ((-3, 0, N_M), (-2, -1, N_L), (-1, -1, N_W), (0, -1, N_L), (1, -1, N_M), (2, 0, N_D), (-2, 0, N_L), (-1, 0, N_L), (0, 0, N_M), (1, 0, N_D),
                      (-3, -1, N_DD), (-2, -2, N_DD), (-1, -2, N_DD), (0, -2, N_DD), (1, -2, N_DD), (2, -1, N_DD)):
        C.put(px, G, tx - 2 + a_, ty + b_, c)
    # the steam off the hank
    for xc, ph, hmax in ((X0 - 6.0, 0.0, 6), (X0 - 11.0, 2.4, 4)):
        for h in range(hmax):
            f = h / hmax
            x = xc + (0.5 + 1.4 * f) * math.sin(h * 0.9 - t + ph)
            al = int(210 * (1 - f) ** 0.7 * (0.66 + 0.34 * math.sin(h * 0.6 - 2 * t + ph)))
            xi, y = int(math.floor(x)), ty - 3 - h
            if 0 <= y and px[xi, y][3] == 0: C.blend(px, G, xi, y, STEAM, al)

    C.gem_pixels(px, {(G.DIV - 3 + c_, G.MID - 3 + r): EGG_PAL[v] for r, row in enumerate(CHAT_GEM) for c_, v in enumerate(row) if v != "."})
    return im
