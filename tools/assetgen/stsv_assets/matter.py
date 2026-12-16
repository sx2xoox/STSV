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
    # straw (hat, basket): the plait line, straw, light straw
    "mx_straw": _ramp((0.62, 0.110, 70), (0.74, 0.128, 77), (0.83, 0.128, 84)),
    # wicker: the gap, rod, light rod
    "mx_wicker": _ramp((0.50, 0.075, 66), (0.62, 0.090, 74), (0.70, 0.090, 80)),
    # red ribbon / cloth: dark, red, white of a check
    "mx_red": _ramp((0.43, 0.150, 24), (0.53, 0.175, 27), (0.93, 0.020, 80)),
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


def gem(seed=0):
    """A violet gem: each side split on its diagonal (light / mid facet), the top lighter, one glint, the foot deep."""
    R = "mx_gem"

    def fn(c):
        if c.face == "up":
            return (R, 4 if (c.u, c.v) == (0, 0) else 3)
        if c.face == "down":
            return (R, 0)
        if c.nv >= 3 and c.v == c.nv - 1:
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
