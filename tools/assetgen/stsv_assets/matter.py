"""
Materials painted as colour only (the art-direction rework of the 신화 models, 2026-12-16).

A texture here says what a surface IS: its colour, its pattern, and for metals their own value structure (a polished
up plane, the base sides, a dark under plane, a chamfer where the form turns; EM 2차, 2026-12-16), never noise, never
a rim on every edge, never a gradient. The light comes later and on its own: bake.LIGHT (a soft contact shadow where
parts meet, a slight key from the front-left) and the game's face shading. So a texture must already read well flat
(render.mjs "lighting": "flat"), and a colour problem is fixed here, a light problem in bake.LIGHT, never one with
the other.

Each material has its own hand-tuned ramp (OKLCH steps, so lightness steps are even and hues are deliberate) and its
own way of varying, so no two materials look made by the same filter:

    steel   blued forged steel: flat planes, short filing strokes along the part, a polished working face, bright
            wear only where a tool really rubs (worn(...))
    gold    warm, clean: polish runs along a trim, mitre joints at the corners, tarnish rare
    oak     grain lines that break and wander, a knot or two, end grain rings with a crack
    iron    plain dark iron with rivet heads
    stone   violet stone in natural slabs (Voronoi seams that run on from the top to the sides), a few mineral specks
    gem     clean facets: each face split on its diagonal, the top lighter, one glint
    rune    emissive: a dark groove with lit glyphs (only these, embers and gems glow)
    coal    lumps with glowing cracks; ember: the hot heart

albedo functions take a bake.Ctx and return (ramp, step) or ("raw", rgba); use them as
Paint(<ramp>, <base>, albedo=fn) (glow=True for the emissive ones).
"""

import math

from .bake import h3, vnoise
from .color import oklch_to_rgb
from .palette import PALETTE


def _ramp(*steps):
    return [oklch_to_rgb(L, C, h) for (L, C, h) in steps]


RAMPS = {
    # blued forged steel (anvil, hammer head): blue-black, never grey; 4 = polished face, 5 = worn edge, 6 = glint
    "mx_steel": _ramp((0.27, 0.030, 264), (0.32, 0.036, 262), (0.38, 0.040, 260), (0.44, 0.040, 258),
                      (0.54, 0.036, 255), (0.70, 0.028, 250), (0.87, 0.016, 245)),
    # polished steel (an anvil's working face, a hammer's striking face): near-neutral, it mirrors the sky while the
    # blued body keeps its colour (the chroma apart is what keeps a metal from reading as plastic): dull, face,
    # the sky's reflection band, glint
    "mx_polish": _ramp((0.50, 0.026, 254), (0.60, 0.024, 252), (0.71, 0.018, 248), (0.88, 0.010, 242)),
    # warm gold: deep amber line, rich base, light, bright polish, glint
    "mx_gold": _ramp((0.47, 0.105, 58), (0.62, 0.140, 66), (0.74, 0.158, 74), (0.83, 0.156, 83),
                     (0.91, 0.122, 92), (0.97, 0.060, 98)),
    # oak (sawn stump): crack/knot core, dark grain, base, light grain, end grain rings, fresh cut
    "mx_oak": _ramp((0.31, 0.052, 48), (0.39, 0.070, 54), (0.46, 0.080, 60), (0.52, 0.084, 64),
                    (0.59, 0.086, 68), (0.66, 0.084, 72)),
    # oak's in-between tones: a growth band a hair lighter than the base (0 = between oak 2 and 3), a soft end-grain ring (1)
    "mx_oak2": _ramp((0.485, 0.082, 62), (0.555, 0.085, 66)),
    # wrought iron (bands, the brazier): cool dark iron, its own hue apart from the blued steel; 5 = rivet heads
    "mx_iron": _ramp((0.26, 0.016, 236), (0.32, 0.019, 238), (0.38, 0.021, 240), (0.45, 0.021, 240),
                     (0.57, 0.020, 240), (0.72, 0.016, 238)),
    # violet stone (the plinth): seam, dark slab, base slab, light slab, chipped / mineral
    "mx_vstone": _ramp((0.22, 0.066, 294), (0.28, 0.084, 293), (0.34, 0.096, 293), (0.40, 0.102, 295),
                       (0.47, 0.104, 298)),
    # magic glow (runes): the groove floor, glyph edge, glyph, core
    "mx_rune": _ramp((0.25, 0.075, 294), (0.58, 0.215, 304), (0.68, 0.200, 307), (0.80, 0.150, 311)),
    # violet gem: deep base, mid facet, light facet, top, glint
    "mx_gem": _ramp((0.42, 0.170, 298), (0.55, 0.205, 302), (0.66, 0.190, 306), (0.80, 0.130, 310),
                    (0.94, 0.050, 314)),
    # coal and fire: 0..2 coal lumps, 3..6 red ember to yellow heat
    "mx_ember": _ramp((0.22, 0.022, 40), (0.27, 0.028, 42), (0.33, 0.030, 45), (0.55, 0.190, 34),
                      (0.68, 0.195, 46), (0.80, 0.165, 66), (0.92, 0.110, 92)),
    # --- 일꾼 숙소 · 밀짚모자 · 바구니 ------------------------------------------------------------
    # pine logs: the gap between logs, dark log, log, light log, end grain light
    "mx_log": _ramp((0.37, 0.062, 52), (0.49, 0.082, 60), (0.56, 0.090, 66), (0.62, 0.090, 70), (0.70, 0.084, 76)),
    # gable boards: lighter, cleaner wood than the logs
    "mx_board": _ramp((0.47, 0.070, 62), (0.60, 0.080, 70), (0.66, 0.080, 74)),
    # dark trim (door frame, sills, bargeboards, brackets)
    "mx_trim": _ramp((0.29, 0.048, 48), (0.35, 0.056, 52), (0.41, 0.060, 56)),
    # red-brown shingles: the line under a row, shingle, a lighter shingle, ridge cap
    "mx_shingle": _ramp((0.31, 0.080, 26), (0.41, 0.118, 29), (0.46, 0.124, 32), (0.36, 0.095, 27)),
    # cool fieldstone (footing, step): joint, stone, lighter stone, pale stone
    "mx_fstone": _ramp((0.40, 0.020, 250), (0.53, 0.022, 248), (0.59, 0.022, 246), (0.66, 0.020, 244)),
    # brick (chimney): mortar, brick, light brick, dark brick
    "mx_brick": _ramp((0.52, 0.030, 60), (0.45, 0.125, 33), (0.51, 0.128, 36), (0.39, 0.105, 30)),
    # window glass: deep blue, blue, glint; lamp light (lit windows, lantern): warm, bright, core
    "mx_glass": _ramp((0.26, 0.050, 258), (0.33, 0.060, 254), (0.58, 0.050, 240)),
    "mx_lamp": _ramp((0.70, 0.140, 68), (0.81, 0.135, 78), (0.92, 0.090, 92), (0.42, 0.080, 62)),
    # flowers and leaves (flower boxes, the basket's greens), carrot
    "mx_leaf": _ramp((0.42, 0.105, 142), (0.52, 0.125, 138), (0.62, 0.130, 132), (0.74, 0.110, 125)),
    "mx_bloom": _ramp((0.56, 0.190, 26), (0.86, 0.160, 96), (0.95, 0.040, 100)),
    "mx_carrot": _ramp((0.60, 0.160, 48), (0.68, 0.165, 56), (0.75, 0.150, 62)),
    # straw (hat, basket, thatch): the plait line, straw, light straw, the shade between thatch bundles
    "mx_straw": _ramp((0.62, 0.110, 70), (0.74, 0.128, 77), (0.83, 0.128, 84), (0.53, 0.095, 66)),
    # wicker: the gap, rod, light rod
    "mx_wicker": _ramp((0.50, 0.075, 66), (0.62, 0.090, 74), (0.70, 0.090, 80)),
    # red ribbon / cloth: dark, red, white of a check
    "mx_red": _ramp((0.43, 0.150, 24), (0.53, 0.175, 27), (0.93, 0.020, 80)),
    # --- 신화 세트 (망치 · 원석 · 결계석 · 각인대) ---------------------------------------------------
    # walnut (the hammer's shaft, the 각인대's frame): darker and redder than the oak; line, dark, base, light, top
    "mx_walnut": _ramp((0.28, 0.046, 40), (0.34, 0.056, 44), (0.40, 0.064, 50), (0.46, 0.068, 56), (0.53, 0.068, 62)),
    # leather wrap (the grip): the gap between turns, the strap, its rubbed top
    "mx_leather": _ramp((0.30, 0.060, 36), (0.40, 0.084, 40), (0.47, 0.090, 46)),
    # crystals of the 원석's six looks, each a gem ramp like mx_gem: deep foot, mid facet, light facet, top, glint
    "mx_cry_white": _ramp((0.82, 0.048, 292), (0.89, 0.044, 288), (0.94, 0.034, 284), (0.97, 0.022, 280), (1.00, 0.006, 270)),
    "mx_cry_green": _ramp((0.50, 0.135, 152), (0.62, 0.165, 150), (0.72, 0.165, 147), (0.84, 0.120, 143), (0.95, 0.050, 138)),
    "mx_cry_blue": _ramp((0.44, 0.150, 262), (0.56, 0.170, 258), (0.67, 0.150, 252), (0.80, 0.100, 246), (0.94, 0.040, 240)),
    "mx_cry_gold": _ramp((0.62, 0.130, 68), (0.74, 0.150, 76), (0.83, 0.150, 84), (0.90, 0.118, 92), (0.97, 0.056, 98)),
    "mx_cry_red": _ramp((0.44, 0.165, 18), (0.55, 0.200, 20), (0.65, 0.195, 24), (0.78, 0.135, 30), (0.93, 0.050, 40)),
    "mx_cry_orange": _ramp((0.56, 0.160, 44), (0.67, 0.170, 50), (0.76, 0.160, 58), (0.86, 0.110, 66), (0.96, 0.050, 80)),
    # the 결계석's teal (shards, veins): deep, mid facet, light facet, top, glint
    "mx_teal": _ramp((0.56, 0.100, 205), (0.70, 0.125, 200), (0.80, 0.125, 196), (0.89, 0.095, 192), (0.97, 0.040, 188)),
    # sculk stone (the 결계석's disk): deep teal-black, never grey: seam, dark, base, light
    "mx_sculk": _ramp((0.19, 0.032, 222), (0.24, 0.038, 220), (0.29, 0.042, 216), (0.35, 0.044, 212)),
    # candle wax, warm: shadowed, base, top
    "mx_wax": _ramp((0.80, 0.045, 84), (0.88, 0.040, 88), (0.94, 0.030, 94)),
    # ink glass, deep blue: dark, base, highlight
    "mx_ink": _ramp((0.25, 0.075, 264), (0.33, 0.095, 262), (0.50, 0.090, 256)),
    # a quill's feather: warm white with a grey-brown tip
    "mx_feather": _ramp((0.52, 0.030, 60), (0.86, 0.016, 88), (0.94, 0.010, 94)),

    # --- 일꾼 소품 (hand_gear.py) ---
    # khaki cotton canvas (the 벙거지): seam, shade, base, top
    "mx_canvas": _ramp((0.56, 0.062, 88), (0.65, 0.070, 90), (0.72, 0.074, 92), (0.80, 0.070, 94)),
    # safety-yellow plastic (the hard hat): under, base, light, gloss
    "mx_yellow": _ramp((0.68, 0.145, 80), (0.79, 0.165, 88), (0.86, 0.165, 94), (0.93, 0.125, 100)),
    # rubber and black plastic, deep blue-violet, never black: dark, base, light
    "mx_rubber": _ramp((0.24, 0.026, 270), (0.30, 0.032, 268), (0.37, 0.036, 266)),
    # light ash wood (a homi's, a pickaxe's, a stake's handle): dark grain, base, light, end grain
    "mx_ash": _ramp((0.50, 0.070, 62), (0.59, 0.078, 67), (0.66, 0.080, 71), (0.73, 0.076, 76), (0.79, 0.068, 80)),
    # cork (the rod's grip): dark pore, base, light
    "mx_cork": _ramp((0.52, 0.072, 60), (0.62, 0.084, 66), (0.70, 0.084, 72)),
    # the rod's blank, deep indigo lacquer: shade, base, light, gloss
    "mx_blank": _ramp((0.30, 0.085, 276), (0.38, 0.105, 273), (0.46, 0.112, 270), (0.60, 0.090, 266)),
    # tinplate (the pail), cool and clean, not grey: dark seam, shade, base, light, glint
    "mx_tin": _ramp((0.52, 0.030, 236), (0.64, 0.032, 234), (0.73, 0.030, 232), (0.82, 0.024, 230), (0.92, 0.012, 228)),
    # a strong label blue (pail label, cooler body): shade, base, light, gloss
    "mx_blue": _ramp((0.44, 0.135, 254), (0.53, 0.155, 252), (0.61, 0.150, 250), (0.71, 0.115, 246)),
    # plastic white (cooler lid, bobber): shade, base, top
    "mx_white": _ramp((0.86, 0.016, 250), (0.92, 0.012, 245), (0.97, 0.008, 240)),
    # burlap (the ore sack): seam, shade, base, light
    "mx_burlap": _ramp((0.55, 0.066, 72), (0.64, 0.076, 76), (0.71, 0.080, 80), (0.78, 0.076, 84)),
    # green camp canvas (the chair): seam, shade, base, light
    "mx_camp": _ramp((0.38, 0.080, 152), (0.46, 0.098, 151), (0.53, 0.106, 150), (0.61, 0.100, 148)),
    # paper (the contracts): shade, base, top
    "mx_paper": _ramp((0.83, 0.040, 84), (0.90, 0.038, 88), (0.95, 0.030, 92)),
    # copper (the miner's ribbon and ore): shade, base, light
    "mx_copper": _ramp((0.50, 0.110, 44), (0.60, 0.130, 50), (0.70, 0.125, 56)),
    # fish scales (the fish in the pail): back, flank, belly
    "mx_fish": _ramp((0.48, 0.080, 236), (0.68, 0.050, 226), (0.88, 0.020, 210)),
    # water in a pail: deep, base, light
    "mx_water": _ramp((0.42, 0.090, 236), (0.50, 0.105, 232), (0.62, 0.095, 226)),

    # --- 창고 · 갱도 입구 (hands.py) ---
    # 기와, slate blue-violet, never grey: under, base, ridge, light
    "mx_giwa": _ramp((0.30, 0.032, 268), (0.37, 0.040, 266), (0.44, 0.044, 264), (0.52, 0.044, 262)),
    # 옹기, glazed dark earthenware: shade, base, light, glaze glint
    "mx_onggi": _ramp((0.30, 0.050, 40), (0.36, 0.058, 42), (0.43, 0.064, 46), (0.55, 0.060, 52)),
    # mountain rock round the shaft, a cool slate (hue, not grey): crack, dark, base, light, top
    "mx_rock": _ramp((0.33, 0.030, 286), (0.42, 0.034, 283), (0.50, 0.036, 280), (0.57, 0.034, 277), (0.64, 0.030, 274)),
    # raw iron ore, rusty pink-tan: shade, base, light
    "mx_ironore": _ramp((0.55, 0.070, 42), (0.64, 0.078, 48), (0.72, 0.072, 54)),
    # coal, deep blue-violet (never black): crack, dark lump, lump, a lump's lit facet
    "mx_coal": _ramp((0.18, 0.020, 278), (0.25, 0.028, 275), (0.31, 0.032, 272), (0.42, 0.034, 266)),
    # beetroot: shade, base, light
    "mx_beet": _ramp((0.36, 0.130, 2), (0.44, 0.150, 4), (0.52, 0.150, 8)),
}
PALETTE.update(RAMPS)


# ================================================================================================
# helpers
# ================================================================================================

def along(c, axis):
    """The texel's cell coordinate along a model axis (0 x, 1 y, 2 z)."""
    return c.i[axis]


def across(c):
    """The face's in-plane horizontal axis (sides) or x (up / down)."""
    if c.face in ("north", "south"):
        return 0
    if c.face in ("east", "west"):
        return 2
    return 0


def seams(x, z, cell, seed, jitter=0.8):
    """Voronoi slabs on the (x, z) plane: (slab id, distance to the nearest seam)."""
    gx, gz = math.floor(x / cell[0]), math.floor(z / cell[1])
    best = []
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            a, b = gx + dx, gz + dz
            sx = (a + 0.5 + (h3(a, b, 0, seed) - 0.5) * jitter) * cell[0]
            sz = (b + 0.5 + (h3(a, b, 1, seed) - 0.5) * jitter) * cell[1]
            best.append((math.hypot(x - sx, z - sz), (a, b)))
    best.sort()
    return best[0][1], (best[1][0] - best[0][0]) / 2


def on_path(x, z, paths, width):
    """True within width of one of the polylines (each a tuple of (x, z) points)."""
    for pts in paths:
        for (a, b) in zip(pts, pts[1:]):
            dx, dz = b[0] - a[0], b[1] - a[1]
            t = max(0.0, min(1.0, ((x - a[0]) * dx + (z - a[1]) * dz) / (dx * dx + dz * dz)))
            if math.hypot(x - a[0] - t * dx, z - a[1] - t * dz) < width:
                return True
    return False


# ================================================================================================
# materials
# ================================================================================================

def steel(seed=0, top=None, wear=None, plate=None, holes=None):
    """Blued steel, its value structure part of the material (EM 2차: a metal needs a bright, a base and a dark face):
    up planes polished (4, or top(c)), sides the base (2), under planes dark (1). plate: model y of the hardened face
    plate welded on an anvil's body - the sides above it one step lighter (3), and a side's bottom half-row (a partial
    texel row where the part turns under) dark (1): only on the parts that carry the form (face, heel, horn).
    wear(c) -> True where a tool rubs the edge bright (5); holes(c) -> True on a punched hole (1)."""
    R = "mx_steel"

    def fn(c):
        if holes and holes(c):
            return (R, 1)
        if wear and wear(c):
            return ("mx_polish", 3)
        if c.face == "up":
            got = top(c) if top else 4
            return got if isinstance(got, tuple) else (R, got)
        if c.face == "down":
            return (R, 1)
        if plate is not None:
            if c.p[1] >= plate:
                return (R, 3)
            if c.v == c.nv - 1 and c.p[1] - c.lo[1] < 0.5:
                return (R, 1)
        return (R, 2)
    return fn


def polished(seed=0, band=(0.55, 0.8)):
    """The working face of steel (mx_polish): the face and the sky's reflection as one clean band along the part
    (band: its span across the face, 0 = front edge .. 1 = back edge)."""
    def fn(c):
        t = (c.p[2] - c.lo[2]) / max(0.01, c.hi[2] - c.lo[2])
        return ("mx_polish", 2 if band[0] <= t < band[1] else 1)
    return fn


def gold(seed=0, axis=0, joints=()):
    """Gold trim: base, polish runs along the trim, tarnish rare; texels at a joint (model points within half a texel
    of one of `joints`, given as (x, z)) are the mitre line."""
    R = "mx_gold"

    def fn(c):
        if c.face == "down":
            return (R, 1)
        if c.face != "up":
            return (R, 2)
        for (jx, jz) in joints:
            if abs(c.p[0] - jx) < 0.45 and abs(c.p[2] - jz) < 0.45:
                return (R, 1)
        run = math.floor((c.i[axis] + 7 * h3(c.i[1], c.i[(axis + 2) % 3 if axis != 2 else 0], 0, seed)) / 3)
        r = h3(run, c.i[1], 0, seed + 1)
        if r < 0.14:
            return (R, 4)
        return (R, 3)
    return fn


def _band(col, seed):
    """Which growth band a grain column is in: bands 2, 3 or 4 columns wide, their widths from the seed."""
    k = x = 0
    while True:
        x += 2 + int(h3(k, 0, 0, seed + 3) * 3)
        if col < x:
            return k
        k += 1


def oak(seed=0, knots=(), rings=None):
    """Oak: grain on the sides (lines that break), knots ((x, y, z, rx, ry) ellipses on a side), end grain on the top
    (rings around rings=(x, z), with a radial crack)."""
    R = "mx_oak"

    def side(c):
        col = c.i[across(c)] + (31 if c.face in ("east", "west") else 0)
        y = c.i[1]
        for (kx, ky, kz, rx, ry) in knots:
            on = (c.face in ("north", "south") and abs(c.p[2] - kz) < 0.2) or (c.face in ("east", "west") and abs(c.p[0] - kx) < 0.2)
            if on:
                u = (c.p[0] - kx) if c.face in ("north", "south") else (c.p[2] - kz)
                d = math.hypot(u / rx, (c.p[1] - ky) / ry)
                if d < 0.5:
                    return (R, 0)
                if d < 1.0:
                    return (R, 1)
                if d < 1.5:
                    return (R, 3)
        # grain lines are few and broken into runs (a run is 3 rows), so no stripe runs the whole height of a face
        t, run = h3(col, 0, 0, seed), h3(col, c.i[1] // 3, 1, seed)
        if t < 0.16 and run > 0.35:
            return (R, 1)          # a dark grain line
        if t > 0.9 and run > 0.5:
            return (R, 3)          # a light one
        # growth bands along the grain: 2 to 4 texels wide, every other one a hair lighter (no texel on its own)
        return ("mx_oak2", 0) if _band(col, seed) % 2 else (R, 2)

    def top(c):
        if rings is None:
            return (R, 3)
        dx, dz = c.p[0] - rings[0], c.p[2] - rings[1]
        r = math.hypot(dx, dz) + 0.45 * (vnoise(c.p[0], 0, c.p[2], 2.2, seed + 9) - 0.5)
        ang = math.atan2(dz, dx)
        if abs(ang - 0.6) < 0.18 and r > 1.2:
            return (R, 0)          # a dry crack from the heart out
        if r < 0.8:
            return (R, 1)
        return ("mx_oak2", 1) if math.floor(r / 1.3) % 2 == 0 else (R, 3)

    return lambda c: top(c) if c.face == "up" else (R, 2) if c.face == "down" else side(c)


def iron(seed=0, rivets=None, rim=None, stud=5, lip=False):
    """Wrought iron: plain, a few duller texels. rivets(c) -> True on a rivet head, rim(c) -> True on a rubbed rim."""
    R = "mx_iron"

    def fn(c):
        if rivets and rivets(c):
            return (R, stud)
        if rim and rim(c):
            return (R, 4)
        if c.face == "up":
            return (R, 3)
        if c.face == "down":
            return (R, 1)
        if lip and c.v == 0:
            return (R, 3)
        return (R, 2)
    return fn


def stone(seed=0, cell=(9.0, 7.0), tones=(2, 2, 3), specks=0.0, base=0, seam=1):
    """Violet stone in natural slabs: seams (step 0) that carry over from the top to the sides, each slab its own
    tone, a few mineral specks. base shifts every tone (−1 for a darker course)."""
    R = "mx_vstone"

    def fn(c):
        slab, d = seams(c.p[0], c.p[2], cell, seed)
        if d < 0.5:
            return (R, seam)
        t = tones[math.floor(h3(slab[0], slab[1], 0, seed + 1) * len(tones))]
        if h3(*c.i, seed + 2) < specks:
            return (R, min(4, t + 2))
        return (R, max(0, min(4, t + base)))
    return fn


def gem(seed=0, ramp="mx_gem", foot=True, crystal=False):
    """A gem (violet unless ramp names another gem ramp): each side split on its diagonal (light / mid facet), the top
    lighter, one glint, the foot deep (foot=False: a crystal's sides run clean to its root). crystal=True: a long
    crystal's sides are whole facets instead (north and east light, south and west mid) with one bright line up the
    edge that catches the light; no diagonal, which steps across a tall face."""
    R = ramp

    def fn(c):
        if crystal:
            if c.face == "up":
                return (R, 4 if (c.u, c.v) == (0, 0) else 3)
            if c.face == "down":
                return (R, 0)
            if c.u == 0 and c.face in ("north", "east") and c.nu >= 2:
                return (R, 3)
            return (R, 2 if c.face in ("north", "east") else 1)
        if c.face == "up":
            return (R, 4 if (c.u, c.v) == (0, 0) else 3)
        if c.face == "down":
            return (R, 0)
        if foot and c.nv >= 3 and c.v == c.nv - 1:
            return (R, 0)
        light = (c.u + 0.5) / max(1, c.nu) + (c.v + 0.5) / max(1, c.nv) < 1.0
        return (R, 2 if light else 1)
    return fn


GLYPHS = {
    "v": ("X.X", ".X."), "r": ("XXX", "X.."), "a": (".X.", "X.X"), "l": ("X..", "XXX"),
    "z": ("XX.", ".XX"), "u": ("X.X", "XXX"), "t": ("XXX", ".X."),
}


def runes(row_top, row_x, glyphs, face="north"):
    """Emissive rune band: a dark groove with glyphs. row_top: model y of the glyphs' top row (2 rows below it);
    glyphs: [(x_left, key)] in model x (x grows to the viewer's left on a north face)."""
    R = "mx_rune"
    cells = {}
    for (x0, key) in glyphs:
        rows = GLYPHS[key]
        for j, row in enumerate(rows):
            for i, ch in enumerate(row):
                if ch == "X":
                    cells[(x0 + i, row_top - 1 - j)] = 2

    def fn(c):
        if c.face != face:
            return (R, 0)
        return (R, cells.get((c.i[0], c.i[1]), 0))
    return fn


def coals(seed=0, hot=0.22):
    """Coal lumps with glowing cracks (an emissive element: the dark lumps stay dark, the cracks glow)."""
    R = "mx_ember"

    def fn(c):
        r = h3(*c.i, seed)
        if r < hot:
            return (R, 4 if h3(*c.i, seed + 1) < 0.6 else 3)
        return (R, 0 if r > 0.8 else 1 if r > 0.5 else 2)
    return fn


def ember(seed=0):
    """The hot heart of the fire: yellow at the top, orange round the sides, a red foot."""
    R = "mx_ember"

    def fn(c):
        if c.face == "up":
            return (R, 6 if h3(*c.i, seed) < 0.45 else 5)
        if c.face == "down":
            return (R, 3)
        return (R, 5 if c.v == 0 and h3(*c.i, seed + 1) < 0.5 else 4)
    return fn


def wood(ramp="mx_walnut", seed=0, lines=0.14, top=3):
    """Small turned or sawn wood (a shaft, a frame): the base with a few broken grain lines along the part, its end
    grain one step lighter. Fewer lines than the oak: a small part shows its grain as two or three strokes."""
    def fn(c):
        if c.face == "up":
            return (ramp, top)
        if c.face == "down":
            return (ramp, 1)
        col = c.i[across(c)] + (31 if c.face in ("east", "west") else 0)
        t, run = h3(col, 0, 0, seed), h3(col, c.i[1] // 3, 1, seed)
        if t < lines and run > 0.4:
            return (ramp, 1)
        return (ramp, 2)
    return fn


def wrap(seed=0, every=2, axis=1):
    """Leather wound round a grip: one turn every `every` texels along the axis, the gap between turns dark."""
    R = "mx_leather"

    def fn(c):
        if c.face in ("up", "down"):
            return (R, 1)
        k = c.i[axis] + (c.i[across(c)] // 3 if axis == 1 else 0)
        return (R, 0) if k % every == 0 else (R, 2 if c.face in ("north", "west") else 1)
    return fn


def veins(ramp="mx_teal", base=("mx_sculk", 2), top=("mx_sculk", 3), step=2, seed=0):
    """Dark stone with one glowing vein down each side: it starts at the top edge a third of the way along and steps
    one texel sideways every other row as it runs down (a crack, not a stripe), the top and the rest plain."""
    def fn(c):
        if c.face == "up":
            return top
        if c.face == "down":
            return base
        start = c.nu // 3 if c.face in ("north", "south") else (2 * c.nu) // 3
        if c.face in ("south", "west"):
            start = c.nu - 1 - start
        shift = (c.v // 2) * (1 if h3(len(c.face), 0, 0, seed) < 0.5 else -1)
        return (ramp, step) if c.u == start + shift and 0 <= start + shift < c.nu else base
    return fn
