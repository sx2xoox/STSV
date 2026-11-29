"""
능력자 대전 weapons, worker B's share (see models/ability_weapons.py for the frame, the scale rule and the helpers):

    ability_weapon_angler   작살 낚싯대   medium: a long bamboo rod (dark nodes, a cork grip, a brass reel by the hand, line
                                         guides) whose tip is a barbed steel harpoon head, the line running up it to the
                                         barb, a sea-blue glint at the point
    ability_weapon_courier  택배 상자 망치 heavy: a big kraft parcel for a hammer head (packing tape round it, a shipping
                                         label on both faces, a "this way up" mark), on a steel pole with a rubber grip
    ability_weapon_wind     회오리 부채   medium: a great open fan of mint feathers on silver ribs, a white edge on every
                                         feather and glowing tips, a silver rivet and a short tasselled handle
    ability_weapon_shadow   그림자 낫     heavy: a scythe taller than its holder, a black-violet shaft wrapped in dusk
                                         cloth, a long hooked blade of shadow with a glowing violet edge (no skulls)
    ability_weapon_builder  건축 망치     medium: a carpenter's mallet: a pale oak head with two iron bands and steel caps,
                                         an ash handle, a folding yellow rule clipped along it

    python3 tools/assetgen/ability_art.py --weapons
    python3 tools/assetgen/toys_preview.py /tmp/b.png --module ability_weapons_b
"""

# defined before the import below, so that models.ability_weapons (which imports this module at its end) finds them
# whichever of the two is imported first; filled at the bottom
ALL = {}
ROWS = []

from models.ability_weapons import (C, P_IRON, P_IRON_DARK, P_SILVER, P_SILVER_DARK, P_STEEL, P_STEEL_DARK, P_LEATHER,  # noqa: E402
                                    Shrunk, _bevel, _clamp, _crystal, _glow, _grain, _hex, _sized, _wrap, paint, round_y, round_z, SIDE)

TITLE = "능력자 대전 무기 (B: 낚시꾼 · 택배 기사 · 바람술사 · 그림자 · 건축가)"

BAMBOO = _hex("#3f4a1c", "#5d6b28", "#7f8f37", "#a3b04c", "#c8d06e", "#e6e9a4")
CORK = _hex("#5a3a1e", "#7a522d", "#9a6c3e", "#b98a52", "#d3a76c")
BRASS = _hex("#3d250a", "#6a4714", "#9c6d1f", "#cf9a30", "#f2c453", "#ffe7a0")
SEA = _hex("#0d3a52", "#1b5f80", "#3fa7d6", "#8fd6f2", "#e3f7ff", "#ffffff")
LINE = _hex("#9aa6ad", "#c3ccd1", "#e4eaee", "#ffffff")
KRAFT = _hex("#5c3a1c", "#7d5229", "#9c6b38", "#b88748", "#cfa25e", "#e2bf80")
TAPE = _hex("#8a6414", "#b58a22", "#e0b84c", "#f2d27a", "#fff0bd")
LABEL = _hex("#9c9a92", "#cfcabd", "#ece7da", "#fbf8f0", "#ffffff")
RUBBER = _hex("#121212", "#1d1d1f", "#29292c", "#38383c", "#4a4a50")
RED = _hex("#7a1010", "#b71c1c", "#e53935", "#ff8a80")
MINT = _hex("#1f5c47", "#2f8a69", "#57c49a", "#9be7c4", "#d2f8e6", "#ffffff")
MINT_GLOW = _hex("#57c49a", "#9be7c4", "#d2f8e6", "#ffffff")
SHADE = _hex("#07050c", "#100b1a", "#1b1329", "#2a1f3d", "#3b2d55", "#4f3f70")
DUSK = _hex("#2a1f4a", "#3d2f6a", "#5b4b8a", "#8c7bc4", "#c7bcf0", "#f1ecff")
CLOTH = _hex("#140f22", "#211933", "#2e2447", "#3e325c", "#504274")
OAK = _hex("#5e4325", "#7c5a33", "#9b7443", "#b38b5d", "#ccab7c", "#e3cc9f")
ASH = _hex("#6b5a40", "#8c7756", "#ab966f", "#c7b38a", "#ddcda6")
RULE = _hex("#8f6a00", "#c79400", "#f2c200", "#ffd84a", "#ffeb99")


def _nodes(w, h, face, rnd, ramp, base):
    """Bamboo: long streaks, lighter on one side, a dark seam every few texels up the stalk."""
    s = SIDE[face]
    out = []
    for y in range(h):
        row = []
        for x in range(w):
            i = base + (1 if x < w / 3 else 0) - (1 if x == w - 1 and w > 2 else 0)
            if rnd.random() < 0.05:
                i -= 1
            row.append(_clamp(ramp, i + s))
        out.append(row)
    return out


def _corrugated(w, h, face, rnd, ramp, base):
    """Kraft cardboard: faint fluting lines, scuffed corners, a darker rim."""
    s = SIDE[face]
    out = []
    for y in range(h):
        row = []
        for x in range(w):
            i = base + (0 if (x // 2) % 2 else -1 if face in ("north", "south") and rnd.random() < 0.35 else 0)
            if x == 0 or y == 0 or x == w - 1 or y == h - 1:
                i -= 1
            r = rnd.random()
            if r < 0.06:
                i += 1
            elif r > 0.97:
                i -= 1
            row.append(_clamp(ramp, i + s))
        out.append(row)
    return out


def _label(w, h, face, rnd, ramp, base):
    """A shipping label: white paper, a black bar code, lines of print, a red stripe across the top."""
    out = []
    for y in range(h):
        row = []
        for x in range(w):
            c = _clamp(ramp, base + (1 if (x + y) % 7 else 0))
            if y <= max(0, h // 6):
                c = RED[2]
            elif y >= h - max(2, h // 3) and 1 <= x < w - 1 and y < h - 1:
                c = RUBBER[0] if (x * 7 + 3) % 5 < 3 else _clamp(ramp, base + 1)
            elif 1 <= x < w - 1 and y % 2 == 1 and (x < w - 3 or y % 4 == 1) and y < h - max(2, h // 3) - 1:
                c = RUBBER[3] if rnd.random() < 0.85 else _clamp(ramp, base)
            row.append(c)
        out.append(row)
    return out


def _feather(w, h, face, rnd, ramp, base):
    """A feather: a pale shaft up the middle, barbs slanting out from it, darker towards the edges."""
    out = []
    mid = (w - 1) / 2
    for y in range(h):
        row = []
        for x in range(w):
            d = abs(x - mid) / max(1, mid)
            i = base + (2 if abs(x - mid) < 0.6 else 0) - (1 if d > 0.75 else 0)
            if (y + int(abs(x - mid))) % 3 == 0 and abs(x - mid) >= 0.6:
                i += 1
            row.append(_clamp(ramp, i))
        out.append(row)
    return out


def _ticks(w, h, face, rnd, ramp, base):
    """A yellow rule: black graduation marks along it, a long one every fourth."""
    out = []
    for y in range(h):
        row = []
        for x in range(w):
            c = _clamp(ramp, base + (1 if x == 0 else 0))
            if face in ("north", "south", "east", "west") and y % 2 == 0 and x < (w if y % 8 == 0 else max(1, w // 2)):
                c = RUBBER[1]
            row.append(c)
        out.append(row)
    return out


def _smoke(w, h, face, rnd, ramp, base):
    """Living shadow: dark, with slow lighter swirls drifting through it."""
    s = SIDE[face]
    out = []
    for y in range(h):
        row = []
        for x in range(w):
            i = base + (1 if (x * 3 + y * 2 + (y // 3)) % 9 == 0 else 0) - (1 if rnd.random() < 0.15 else 0)
            row.append(_clamp(ramp, i + s))
        out.append(row)
    return out


# the materials
P_BAMBOO = paint("awb_bamboo", _nodes, BAMBOO, 3)
P_BAMBOO_NODE = paint("awb_bamboo_node", _bevel, BAMBOO, 1)
P_CORK = paint("awb_cork", _bevel, CORK, 3, noise=0.3)
P_BRASS = paint("awb_brass", _bevel, BRASS, 3)
P_BRASS_DARK = paint("awb_brass_dark", _bevel, BRASS, 2)
P_SEA = paint("awb_sea", _glow, SEA, 2, glow=True)
P_LINE = paint("awb_line", _bevel, LINE, 2, noise=0, glint=False)
P_HARPOON = paint("awb_harpoon", _bevel, _hex("#2a3440", "#3e4c5c", "#5a6d80", "#7f95aa", "#a9bccc", "#dfe9f1"), 3, noise=0.05)
P_KRAFT = paint("awb_kraft", _corrugated, KRAFT, 3)
P_KRAFT_DARK = paint("awb_kraft_dark", _corrugated, KRAFT, 2)
P_TAPE = paint("awb_tape", _bevel, TAPE, 2, noise=0.04)
P_LABEL = paint("awb_label", _label, LABEL, 2)
P_RED = paint("awb_red", _bevel, RED, 1, noise=0)
P_RUBBER = paint("awb_rubber", _wrap, RUBBER, 2)
P_FEATHER = paint("awb_feather", _feather, MINT, 2)
P_FEATHER_LIGHT = paint("awb_feather_light", _feather, MINT, 3)
P_MINT_TIP = paint("awb_mint_tip", _glow, MINT_GLOW, 1, glow=True)
P_SHADE = paint("awb_shade", _smoke, SHADE, 3)
P_SHADE_DEEP = paint("awb_shade_deep", _smoke, SHADE, 2)
P_CLOTH = paint("awb_cloth", _wrap, CLOTH, 2)
P_DUSK = paint("awb_dusk", _crystal, DUSK, 2)
P_DUSK_BODY = paint("awb_dusk_body", _smoke, DUSK, 1)
P_DUSK_EDGE = paint("awb_dusk_edge", _glow, DUSK, 3, glow=True)
P_OAK = paint("awb_oak", _grain, OAK, 3)
P_OAK_END = paint("awb_oak_end", _bevel, OAK, 2)
P_ASH = paint("awb_ash", _grain, ASH, 3)
P_RULE = paint("awb_rule", _ticks, RULE, 2)


# ================================================================================================
# 작살 낚싯대: medium, a bamboo rod with a harpoon head
# ================================================================================================

ROD_K = 0.5


def ability_weapon_angler():
    m = Shrunk("ability_weapon_angler", ROD_K)
    m.group("butt")
    round_y(m, "butt_cap", 6.25, 9.75, 6.25, 9.75, -9, -7, P_BRASS, 0.75)
    round_y(m, "grip", 6.4, 9.6, 6.4, 9.6, -7, 7, P_CORK, 0.75)
    round_y(m, "ferrule", 6.5, 9.5, 6.5, 9.5, 7, 8, P_BRASS, 0.75)
    m.group("reel")
    # the reel on the hand's front (+x side), a drum facing north / south with a crank
    m.box("reel_foot", (9.5, 2.5, 7.25), (10.75, 5, 8.75), P_BRASS_DARK)
    round_z(m, "reel", 10.75, 15.25, 1.5, 6, 6.5, 9.5, P_BRASS, 1.25)
    round_z(m, "reel_line", 11.5, 14.5, 2.25, 5.25, 6.25, 9.75, P_LINE, 0.75)
    m.box("crank", (12.6, 3.4, 9.75), (13.4, 7.5, 10.5), P_BRASS_DARK)
    m.box("crank_knob", (12.4, 7.5, 9.6), (13.6, 8.7, 11), P_CORK)
    m.group("rod")
    # the bamboo stalk, segment by segment, a node ring between each, thinning a little towards the tip
    segs = ((8, 17, 1.75), (17, 26, 1.6), (26, 35, 1.5), (35, 43, 1.4))
    for (y0, y1, half) in segs:
        round_y(m, "stalk", C - half, C + half, C - half, C + half, y0 + 0.75, y1, P_BAMBOO, 0.5)
        m.box("node", (C - half - 0.3, y0, C - half - 0.3), (C + half + 0.3, y0 + 0.75, C + half + 0.3), P_BAMBOO_NODE)
    # line guides on the +x side and the line itself running from the reel to the barb
    for y in (14, 24, 34):
        m.box("guide", (C + 1.75, y, 7.6), (C + 3.0, y + 0.75, 8.4), P_BRASS)
    m.box("line", (C + 3.0, 6, 7.875), (C + 3.25, 45, 8.125), P_LINE)
    m.group("harpoon")
    # the head: a lashed socket, a long four-sided steel point, two swept-back barbs, a sea-blue glint at the tip
    round_y(m, "lashing", 6.25, 9.75, 6.25, 9.75, 43, 46, P_LINE, 0.75)
    round_y(m, "socket", 6.6, 9.4, 6.6, 9.4, 46, 48, P_HARPOON, 0.6)
    for (y0, y1, half) in ((48, 51, 2.0), (51, 54, 1.6), (54, 56.5, 1.15), (56.5, 58.5, 0.7)):
        m.box("point", (C - half, y0, C - half * 0.6), (C + half, y1, C + half * 0.6), P_HARPOON)
    m.box("tip", (C - 0.35, 58.5, C - 0.3), (C + 0.35, 60, C + 0.3), P_SEA)
    m.box("edge", (C - 2.25, 48.5, 7.75), (C - 2.0, 53, 8.25), P_SEA)
    for side in (-1, 1):
        x0, x1 = (C + 2.0, C + 4.5) if side > 0 else (C - 4.5, C - 2.0)
        m.box("barb", (x0, 48, 7.5), (x1, 49.25, 8.5), P_HARPOON)
        bx = (x1 - 0.9, x1) if side > 0 else (x0, x0 + 0.9)
        m.box("barb_hook", (bx[0], 45, 7.6), (bx[1], 48, 8.4), P_HARPOON)
        m.box("barb_tip", (bx[0] + 0.2, 44, 7.7), (bx[1] - 0.2, 45, 8.3), P_SEA)
    return _sized(m, 1.15, 1.0)


# ================================================================================================
# 택배 상자 망치: heavy, a parcel for a hammer head
# ================================================================================================

BOX_K = 0.5


def ability_weapon_courier():
    m = Shrunk("ability_weapon_courier", BOX_K)
    m.group("handle")
    round_y(m, "pommel", 5.5, 10.5, 5.5, 10.5, -11, -8.5, P_STEEL_DARK, 1)
    round_y(m, "grip", 5.9, 10.1, 5.9, 10.1, -8.5, 8, P_RUBBER, 0.75)
    round_y(m, "pole", 6.4, 9.6, 6.4, 9.6, 8, 30, P_STEEL, 0.75)
    round_y(m, "collar", 5.75, 10.25, 5.75, 10.25, 28, 30, P_STEEL_DARK, 1)
    m.group("parcel")
    # the box: long across x (the striking faces are its ends), a corner bevel, a band of tape round it lengthwise
    x0, x1, y0, y1, z0, z1 = -5.0, 21.0, 30.0, 46.0, -1.0, 17.0
    m.box("box", (x0, y0 + 1, z0), (x1, y1 - 1, z1), P_KRAFT)
    m.box("box_lid", (x0 + 1, y1 - 1, z0), (x1 - 1, y1, z1), P_KRAFT_DARK)
    m.box("box_base", (x0 + 1, y0, z0), (x1 - 1, y0 + 1, z1), P_KRAFT_DARK)
    # tape: one strip over the top and down both ends, one round the middle, each a touch proud of the box
    m.box("tape_top", (x0 + 1, y1, 6), (x1 - 1, y1 + 0.25, 10), P_TAPE)
    m.box("tape_base", (x0 + 1, y0 - 0.25, 6), (x1 - 1, y0, 10), P_TAPE)
    for (a, b) in ((x0 - 0.25, x0), (x1, x1 + 0.25)):
        m.box("tape_end", (a, y0 + 1, 6), (b, y1 - 1, 10), P_TAPE)
    # the shipping label on both big faces, a red "this way up" pair of arrows beside it
    for (za, zb) in ((z0 - 0.25, z0), (z1, z1 + 0.25)):
        m.box("label", (8.5, 35, za), (18.5, 42, zb), P_LABEL)
        m.box("arrow", (-1.5, 39, za), (-0.5, 42, zb), P_RED)
        m.box("arrow", (1.5, 39, za), (2.5, 42, zb), P_RED)
        m.box("arrow_head", (-2.25, 42, za), (0.25, 43.5, zb), P_RED)
        m.box("arrow_head", (0.75, 42, za), (3.25, 43.5, zb), P_RED)
    return _sized(m, 1.35, 0.95)


# ================================================================================================
# 회오리 부채: medium, a great open feather fan
# ================================================================================================

FAN_K = 0.66


def ability_weapon_wind():
    m = Shrunk("ability_weapon_wind", FAN_K)
    m.group("handle")
    m.box("tassel_cord", (7.6, -9, 7.6), (8.4, -5, 8.4), P_SILVER_DARK)
    m.box("tassel", (7, -13, 7), (9, -9, 9), P_MINT_TIP)
    round_y(m, "pommel", 6.25, 9.75, 6.25, 9.75, -5, -3.5, P_SILVER, 0.75)
    round_y(m, "grip", 6.5, 9.5, 6.5, 9.5, -3.5, 5.5, P_LEATHER, 0.5)
    m.group("fan")
    pivot = (C, 7.5, C)
    round_z(m, "rivet", 6, 10, 5.5, 9.5, 6.25, 9.75, P_SILVER, 1)
    m.box("rivet_gem", (7.2, 6.7, 6), (8.8, 8.3, 10), P_MINT_TIP)
    # seven vanes (rotations of 22.5 degrees about the rivet): a silver rib, the feather widening out from it, a lit tip;
    # alternate vanes a hair in front / behind so their overlaps never share a plane
    for k, ang in enumerate((-45, -22.5, 0, 22.5, 45)):
        dz = 0.15 if k % 2 else 0
        rot = ("z", ang, pivot)
        m.box("rib", (C - 0.5, 8, 7.55 - dz), (C + 0.5, 30, 8.45 + dz), P_SILVER, rotation=rot)
        for (ya, yb, half, mat) in ((10, 15, 2.0, P_FEATHER), (15, 21, 3.25, P_FEATHER_LIGHT), (21, 27, 4.25, P_FEATHER), (27, 31, 4.75, P_FEATHER_LIGHT), (31, 33, 3.5, P_FEATHER)):
            m.box("feather", (C - half, ya, 7.7 - dz), (C + half, yb, 8.3 + dz), mat, rotation=rot)
        m.box("tip", (C - 2, 33, 7.75 - dz), (C + 2, 34.5, 8.25 + dz), P_MINT_TIP, rotation=rot)
    # the outermost feathers' white edges (the fan's rim on both sides)
    for ang, sx in ((-45, 1), (45, -1)):
        x = C + 4.75 * sx
        lo, hi = (x, x + 0.5) if sx > 0 else (x - 0.5, x)
        m.box("rim", (lo, 21, 7.65), (hi, 31, 8.35), P_MINT_TIP, rotation=("z", ang, pivot))
    return _sized(m, 1.15, 1.0)


# ================================================================================================
# 그림자 낫: heavy, a scythe taller than its holder
# ================================================================================================

SCYTHE_K = 0.48


def ability_weapon_shadow():
    m = Shrunk("ability_weapon_shadow", SCYTHE_K)
    m.group("shaft")
    m.box("butt_point", (7.25, -21, 7.25), (8.75, -18, 8.75), P_DUSK_EDGE)
    round_y(m, "butt", 6, 10, 6, 10, -18, -15, P_SHADE_DEEP, 1)
    round_y(m, "shaft", 6.5, 9.5, 6.5, 9.5, -15, 46, P_SHADE, 0.75)
    round_y(m, "wrap", 6.2, 9.8, 6.2, 9.8, -5, 8, P_CLOTH, 0.75)
    round_y(m, "wrap_high", 6.2, 9.8, 6.2, 9.8, 20, 25, P_CLOTH, 0.75)
    # a strip of dusk cloth trailing from the upper wrap
    m.box("ribbon", (9.8, 16, 7.6), (10.6, 23, 8.4), P_CLOTH)
    m.box("ribbon", (10.6, 12.5, 7.65), (11.4, 17, 8.35), P_CLOTH)
    m.group("head")
    round_y(m, "collar", 5.75, 10.25, 5.75, 10.25, 42, 46, P_SHADE_DEEP, 1)
    m.box("crown", (6.5, 46, 6.5), (9.5, 49, 9.5), P_SHADE_DEEP)
    m.box("crown_spike", (7.25, 49, 7.25), (8.75, 52, 8.75), P_DUSK_EDGE)
    # the blade: out from the collar towards -x and curling down to a point, the shadow body above, the lit edge under
    steps = ((9.0, 3.0, 46.5, 8.0), (3.0, -3.5, 46.0, 8.5), (-3.5, -10.0, 45.0, 8.0), (-10.0, -16.0, 43.5, 7.25),
             (-16.0, -21.0, 41.5, 6.5), (-21.0, -25.5, 39.0, 5.5), (-25.5, -29.0, 36.0, 4.5), (-29.0, -31.5, 32.75, 3.25),
             (-31.5, -33.0, 29.75, 2.0))
    for i, (xa, xb, top, h) in enumerate(steps):
        lo, hi = min(xa, xb), max(xa, xb)
        if h <= 2.5:
            m.box("edge", (lo, top - h, 7.5), (hi, top, 8.5), P_DUSK_EDGE)
            continue
        m.box("spine", (lo, top - 1.25, 7.2), (hi, top, 8.8), P_SHADE_DEEP)
        m.box("blade", (lo, top - h + 1.25, 7.35), (hi, top - 1.25, 8.65), P_DUSK if i % 2 else P_DUSK_BODY)
        m.box("edge", (lo, top - h, 7.5), (hi, top - h + 1.25, 8.5), P_DUSK_EDGE)
        if h > 4:
            m.box("vein", (lo - 0.25, top - h + 2.5, 7.15), (min(hi + 0.25, 6.5), top - h + 3.25, 8.85), P_SHADE)
    m.box("point", (-34.5, 27.25, 7.6), (-33.0, 28.75, 8.4), P_DUSK_EDGE)
    # the spine behind the blade, over the shaft
    m.box("heel", (10.25, 43.5, 7.2), (13.5, 46, 8.8), P_SHADE_DEEP)
    m.box("heel_tip", (13.5, 44, 7.4), (15, 45.5, 8.6), P_DUSK_EDGE)
    return _sized(m, 1.4, 1.03)


# ================================================================================================
# 건축 망치: medium, a carpenter's mallet
# ================================================================================================

MALLET_K = 0.72


def ability_weapon_builder():
    m = Shrunk("ability_weapon_builder", MALLET_K)
    m.group("handle")
    round_y(m, "knob", 6.25, 9.75, 6.25, 9.75, -7, -5, P_OAK_END, 0.75)
    round_y(m, "handle", 6.6, 9.4, 6.6, 9.4, -5, 22, P_ASH, 0.6)
    round_y(m, "grip_ring", 6.4, 9.6, 6.4, 9.6, 6, 7, P_IRON, 0.6)
    # a folding rule clipped along the handle's back (+x)
    m.box("rule", (9.4, -2, 7.4), (10.4, 15, 8.6), P_RULE)
    m.box("rule_hinge", (9.25, 15, 7.25), (10.55, 16, 8.75), P_BRASS)
    m.box("rule_clip", (9.4, 4, 7.15), (10.6, 5, 8.85), P_IRON_DARK)
    m.group("head")
    # the head across x: pale oak, iron bands near each end, steel striking caps
    x0, x1, y0, y1, z0, z1 = -1.0, 17.0, 21.0, 29.0, 4.5, 11.5
    m.box("head", (x0 + 2, y0, z0), (x1 - 2, y1, z1), P_OAK)
    for (a, b) in ((x0 + 2.75, x0 + 4), (x1 - 4, x1 - 2.75)):
        m.box("band", (a, y0 - 0.25, z0 - 0.25), (b, y1 + 0.25, z1 + 0.25), P_IRON)
    m.box("cap", (x0, y0 + 0.5, z0 + 0.5), (x0 + 2, y1 - 0.5, z1 - 0.5), P_STEEL)
    m.box("cap", (x1 - 2, y0 + 0.5, z0 + 0.5), (x1, y1 - 0.5, z1 - 0.5), P_STEEL)
    m.box("wedge", (7.25, y1, 7.25), (8.75, y1 + 0.5, 8.75), P_IRON_DARK)
    return _sized(m, 1.15, 1.0)


# ================================================================================================
# Effect models (ability_fx_*, shown by item displays through stsv:model/<name>; kit/Models.java): the pivot, model point
# (8, 8, 8), is the display's position; drawn about it at 1 / k (BigB), so with k = 0.5 one block at display scale 1 is
# 32 drawn units. Flat ground pieces lie in x / z (no turn needed), upright ones face north / south, a flying one points
# north (-z: the renderer turns it to the display's yaw and pitch).
#
#   ability_fx_angler_harpoon   the flying harpoon head: a barbed steel point ahead (-z), a lashed socket, a glinting tip
#   ability_fx_angler_net       the great net lying flat: a rope grid in a round rim, lead sinkers and cork floats on it
#                               (drawn radius 30: radius R blocks at scale R * 32 / 30)
#   ability_fx_angler_ripple    a ring of white water (outer radius 15 drawn: radius R at scale R * 32 / 15)
#   ability_fx_courier_ring     a ring of kicked-up kraft dust with tape-gold flecks (outer radius 15 drawn)
#   ability_fx_courier_pow      the parcel's impact: a jagged gold and white burst facing north / south (radius 14)
#   ability_fx_wind_ring        a ring of mint wind with white streaks (outer radius 15 drawn)
#   ability_fx_wind_gust        the fan's gust: three stacked arcs of wind bulging ahead (-z), 24 drawn across
#   ability_fx_wind_tornado     the funnel: six broken rings of wind widening up from the pivot (44 drawn high)
#   ability_fx_shadow_ring      a ring of ink with a dusk glow inside (outer radius 15 drawn)
#   ability_fx_shadow_crescent  the scythe's cut: a crescent of shadow in x / y bulging up, a glowing dusk edge on its
#                               outside, 52 drawn from tip to tip
#   ability_fx_builder_ring     a ring of sawdust and oak chips (outer radius 15 drawn)
#   ability_fx_blink_ring       a ring of rift violet with a cyan edge (outer radius 15 drawn)
#   ability_fx_blink_rift       a tear in the air: a black zigzag slit edged violet and cyan, upright (north / south),
#                               32 drawn high
# ================================================================================================

import math  # noqa: E402

from models.ability_weapons import P_BLACK, P_CYAN, P_RIFT, P_RIFT_DEEP  # noqa: E402

P_FOAM = paint("awb_foam", _glow, SEA, 4, glow=True)
P_ROPE = paint("awb_rope", _wrap, _hex("#6e5a3a", "#8f7650", "#b0966b", "#cdb78c", "#e6d6b0"), 2)
P_LEAD = paint("awb_lead", _bevel, _hex("#22262b", "#343a41", "#4a525b", "#646e79", "#8590a0"), 2)
P_FLOAT = paint("awb_float", _bevel, RED, 2, noise=0)
P_SAWDUST = paint("awb_sawdust", _grain, OAK, 4)
P_TAPE_BRIGHT = paint("awb_tape_bright", _bevel, TAPE, 3, noise=0.04)
P_WHITE = paint("awb_white", _bevel, LABEL, 3, noise=0.02)


class BigB(Shrunk):
    """An effect model: every box placed k times as far from the pivot (8, 8, 8) as drawn (bx: relative to the pivot)."""

    def _p(self, p):
        return tuple(8 + self.k * (p[i] - 8) for i in range(3))

    def bx(self, name, a, b, mat, **kw):
        return self.box(name, tuple(8 + v for v in a), tuple(8 + v for v in b), mat, **kw)


def _fxb(m, gui=0.4):
    """An effect model's views: "fixed" identity (the item display), a turned look for the inventory."""
    m.display = {
        "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
        "gui": {"rotation": [25, 145, 0], "translation": [0, 0, 0], "scale": [gui, gui, gui]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [gui * 0.6] * 3},
        "head": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [gui] * 3},
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [gui * 0.6] * 3},
        "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [gui * 0.6] * 3},
    }
    return m


def _axis_turn(d):
    """A direction d (degrees, mod 180) as (long axis index, the vanilla turn that brings that axis onto it)."""
    d = ((d + 90) % 180) - 90          # (-90, 90]
    if abs(d) <= 45:
        return 0, d
    return 1, d - 90 if d > 0 else d + 90


def _flat_seg(m, name, cx, cz, d, length, w, y0, y1, mat, faces=None):
    """A bar in x / z centred (cx, cz) lying along the direction d (degrees from +x towards +z)."""
    ax, turn = _axis_turn(d)
    hx, hz = (length / 2, w / 2) if ax == 0 else (w / 2, length / 2)
    rot = None if abs(turn) < 1e-6 else ("y", -turn, (8 + cx, 8 + (y0 + y1) / 2, 8 + cz))
    m.bx(name, (cx - hx, y0, cz - hz), (cx + hx, y1, cz + hz), mat, rotation=rot, faces=faces)


def _up_seg(m, name, cx, cy, d, length, w, z0, z1, mat, faces=None):
    """A bar in x / y centred (cx, cy) lying along the direction d (degrees from +x towards +y)."""
    ax, turn = _axis_turn(d)
    hx, hy = (length / 2, w / 2) if ax == 0 else (w / 2, length / 2)
    rot = None if abs(turn) < 1e-6 else ("z", turn, (8 + cx, 8 + cy, 8 + (z0 + z1) / 2))
    m.bx(name, (cx - hx, cy - hy, z0), (cx + hx, cy + hy, z1), mat, rotation=rot, faces=faces)


def _ring(m, name, r, w, y0, y1, mat, segs=16, fill=1.08, phase=0.0, faces=None):
    for i in range(segs):
        a = 360.0 * i / segs + phase
        cx, cz = r * math.cos(math.radians(a)), r * math.sin(math.radians(a))
        _flat_seg(m, name, cx, cz, a + 90, 2 * math.pi * r / segs * fill, w, y0, y1, mat, faces=faces)


def _ground_ring(name, outer, inner, fleck=None):
    """A flat ring for the ground: an outer band, an inner one a little higher, flecks between."""
    m = BigB(name, 0.5)
    m.group("ring")
    _ring(m, "outer", 13.5, 3, 0, 0.75, outer)
    _ring(m, "inner", 10, 2, 0.25, 1, inner, segs=8, fill=0.7, phase=22.5)
    if fleck is not None:
        for i in range(8):
            a = math.radians(45 * i + 22.5)
            x, z = 11.75 * math.cos(a), 11.75 * math.sin(a)
            m.bx("fleck", (x - 0.75, 0.5, z - 0.75), (x + 0.75, 1.25, z + 0.75), fleck)
    return _fxb(m, 0.5)


def ability_fx_angler_ripple():
    return _ground_ring("ability_fx_angler_ripple", P_FOAM, P_SEA)


def ability_fx_courier_ring():
    return _ground_ring("ability_fx_courier_ring", P_KRAFT, P_KRAFT_DARK, P_TAPE_BRIGHT)


def ability_fx_wind_ring():
    return _ground_ring("ability_fx_wind_ring", P_MINT_TIP, P_FEATHER_LIGHT, P_MINT_TIP)


def ability_fx_shadow_ring():
    return _ground_ring("ability_fx_shadow_ring", P_SHADE_DEEP, P_DUSK_EDGE)


def ability_fx_builder_ring():
    return _ground_ring("ability_fx_builder_ring", P_SAWDUST, P_OAK, P_OAK_END)


def ability_fx_blink_ring():
    return _ground_ring("ability_fx_blink_ring", P_RIFT, P_CYAN)


def ability_fx_angler_harpoon():
    m = BigB("ability_fx_angler_harpoon", 0.5)
    m.group("harpoon")
    # the socket and its lashing behind the pivot (+z), the point ahead (-z) in steps, two barbs swept back
    m.bx("lashing", (-2, -2, 6), (2, 2, 12), P_LINE)
    m.bx("rope", (-0.5, -0.5, 12), (0.5, 0.5, 18), P_LINE)
    m.bx("socket", (-1.5, -1.5, 0), (1.5, 1.5, 6), P_HARPOON)
    for (z0, z1, h) in ((-6, 0, 2.5), (-11, -6, 1.9), (-15, -11, 1.25), (-18, -15, 0.7)):
        m.bx("point", (-h, -h * 0.6, z0), (h, h * 0.6, z1), P_HARPOON)
    m.bx("tip", (-0.4, -0.35, -20), (0.4, 0.35, -18), P_SEA)
    m.bx("edge", (-2.75, -0.3, -6), (-2.5, 0.3, -1), P_SEA)
    m.bx("edge", (2.5, -0.3, -6), (2.75, 0.3, -1), P_SEA)
    for side in (-1, 1):
        x0, x1 = (2.5, 5.5) if side > 0 else (-5.5, -2.5)
        m.bx("barb", (x0, -0.6, -5), (x1, 0.6, -3.5), P_HARPOON)
        bx0, bx1 = (x1 - 1.1, x1) if side > 0 else (x0, x0 + 1.1)
        m.bx("barb_hook", (bx0, -0.5, -3.5), (bx1, 0.5, 0.5), P_HARPOON)
        m.bx("barb_tip", (bx0 + 0.25, -0.4, 0.5), (bx1 - 0.25, 0.4, 1.75), P_SEA)
    return _fxb(m, 0.6)


def ability_fx_angler_net():
    m = BigB("ability_fx_angler_net", 0.5)
    m.group("net")
    # the rope grid (drawn radius 30): bars across x a hair under the bars across z, cut to the round rim
    for i in range(-3, 4):
        c = i * 8.0
        half = math.sqrt(max(0.0, 29.0 ** 2 - c * c))
        m.bx("rope_x", (-half, 0, c - 0.5), (half, 0.8, c + 0.5), P_ROPE)
        m.bx("rope_z", (c - 0.5, 0.2, -half), (c + 0.5, 1.0, half), P_ROPE)
    m.group("rim")
    _ring(m, "rim", 29.5, 1.5, 0, 1.4, P_ROPE, segs=16)
    for i in range(8):
        a = math.radians(45 * i)
        x, z = 29.5 * math.cos(a), 29.5 * math.sin(a)
        m.bx("sinker", (x - 1.6, -0.4, z - 1.6), (x + 1.6, 2.6, z + 1.6), P_LEAD)
        a2 = math.radians(45 * i + 22.5)
        x, z = 29.5 * math.cos(a2), 29.5 * math.sin(a2)
        m.bx("float", (x - 1.2, 0.6, z - 1.2), (x + 1.2, 2.8, z + 1.2), P_FLOAT if i % 2 else P_WHITE)
    return _fxb(m, 0.3)


def ability_fx_courier_pow():
    m = BigB("ability_fx_courier_pow", 0.5)
    m.group("pow")
    # a jagged burst in x / y: long spikes square on, short ones on the diagonals, a white heart, tape-gold all round
    m.bx("core", (-5, -5, -0.75), (5, 5, 0.75), P_WHITE)
    for d, length, w in ((0, 28, 4), (90, 26, 4), (45, 20, 3.5), (-45, 22, 3.5), (22.5, 15, 2.5), (-22.5, 14, 2.5),
                         (67.5, 16, 2.5), (-67.5, 15, 2.5)):
        _up_seg(m, "spike", 0, 0, d, length, w, -0.5, 0.5, P_TAPE_BRIGHT)
    for d, z in ((0, 0.9), (90, 1.1)):
        _up_seg(m, "spike_core", 0, 0, d, 16, 1.6, -z, z, P_WHITE)
    m.bx("kraft", (-7, -7, -0.3), (7, 7, 0.3), P_KRAFT, rotation=("z", 45, (8, 8, 8)))
    return _fxb(m, 0.5)


def ability_fx_wind_gust():
    m = BigB("ability_fx_wind_gust", 0.5)
    m.group("gust")
    # arcs about a centre 16 behind (+z), bulging ahead (-z): a big white one low, mint ones above and smaller
    for (r, y0, y1, mat, w) in ((18, -1.5, 0, P_MINT_TIP, 2.2), (16, 1.0, 2.2, P_FEATHER_LIGHT, 1.8), (13.5, 3.2, 4.2, P_MINT_TIP, 1.4)):
        for a in (-45, -22.5, 0, 22.5, 45):
            ang = math.radians(a)
            cx, cz = r * math.sin(ang), 16 - r * math.cos(ang)
            _flat_seg(m, "arc", cx, cz, a, 2 * math.pi * r / 16 * 1.1, w, y0, y1, mat)
    return _fxb(m, 0.5)


def ability_fx_wind_tornado():
    m = BigB("ability_fx_wind_tornado", 0.5)
    m.group("funnel")
    for i in range(6):
        y0 = i * 7.5
        r = 4 + i * 3.3
        mat = P_MINT_TIP if i % 2 == 0 else P_FEATHER_LIGHT
        _ring(m, "band", r, 1.2 + i * 0.15, y0, y0 + 5.5, mat, segs=8, fill=0.72, phase=22.5 * (i % 2))
    return _fxb(m, 0.3)


def ability_fx_shadow_crescent():
    m = BigB("ability_fx_shadow_crescent", 0.5)
    m.group("crescent")
    # segments round a centre 20 below the pivot: the ink body thickest in the middle, the lit edge on the outside
    R = 20.0
    for a in (-67.5, -45, -22.5, 0, 22.5, 45, 67.5):
        ang = math.radians(a)
        thick = 2.5 + 5.0 * math.cos(ang) ** 2
        cx, cy = R * math.sin(ang), R * math.cos(ang) - R
        length = 2 * math.pi * R / 16 * 1.12
        d = -a
        # body: centred a little inside the edge
        rb = R - thick / 2
        _up_seg(m, "body", rb * math.sin(ang), rb * math.cos(ang) - R, d, length * 0.94, thick, -0.8, 0.8, P_SHADE if a % 45 else P_SHADE_DEEP)
        _up_seg(m, "edge", cx, cy, d, length, 1.4, -1.0, 1.0, P_DUSK_EDGE)
    for side in (-1, 1):
        ang = math.radians(78.75 * side)
        cx, cy = R * math.sin(ang), R * math.cos(ang) - R
        _up_seg(m, "tip", cx, cy, 90, 6, 1.2, -0.6, 0.6, P_DUSK_EDGE)
    return _fxb(m, 0.35)


def ability_fx_blink_rift():
    m = BigB("ability_fx_blink_rift", 0.5)
    m.group("rift")
    # a zigzag up from y -16 to 16: each step a short bar leaning one way then the other
    pts = [(0, -16), (1.5, -11), (-1.2, -6), (1.8, -1), (-1.5, 4), (1.2, 9), (-0.6, 13), (0, 16)]
    for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        length = math.hypot(x1 - x0, y1 - y0) + 1.2
        lean = math.degrees(math.atan2(y1 - y0, x1 - x0))
        d = round(lean / 22.5) * 22.5
        half = 1.0 - 0.6 * abs(cy) / 16
        _up_seg(m, "glow", cx, cy, d, length, 3.2 * half + 1.6, -0.4, 0.4, P_RIFT)
        _up_seg(m, "edge", cx, cy, d, length, 2.2 * half + 0.9, -0.6, 0.6, P_CYAN)
        _up_seg(m, "void", cx, cy, d, length - 0.4, 1.2 * half + 0.4, -0.8, 0.8, P_BLACK)
    m.bx("shard", (2.5, 5, -0.5), (3.5, 6.5, 0.5), P_RIFT_DEEP)
    m.bx("shard", (-3.5, -4, -0.5), (-2.5, -2.5, 0.5), P_RIFT_DEEP)
    return _fxb(m, 0.5)


FX_B = (ability_fx_angler_harpoon, ability_fx_angler_net, ability_fx_angler_ripple, ability_fx_courier_ring, ability_fx_courier_pow,
        ability_fx_wind_ring, ability_fx_wind_gust, ability_fx_wind_tornado, ability_fx_shadow_ring, ability_fx_shadow_crescent,
        ability_fx_builder_ring, ability_fx_blink_ring, ability_fx_blink_rift)


ALL.update({f.__name__: f for f in (ability_weapon_angler, ability_weapon_courier, ability_weapon_wind, ability_weapon_shadow, ability_weapon_builder) + FX_B})

ROWS += [("ability_weapon_angler", "작살 낚싯대 (중간: 작살촉 낚싯대)"), ("ability_weapon_courier", "택배 상자 망치 (무거움: 상자 머리)"),
         ("ability_weapon_wind", "회오리 부채 (중간: 펼친 큰 부채)"), ("ability_weapon_shadow", "그림자 낫 (무거움: 몸보다 큰 낫)"),
         ("ability_weapon_builder", "건축 망치 (중간)")]
