"""
일꾼 2차 (economy hands.yml, items/hands.yml): the 일꾼 숙소, the things a worker wears and holds, the fisher's camp at the water,
the 범위 말뚝 and the three 계약서. Baked models (stsv_assets/bake.py) with the conventions of models/hands.py: 16 px a block,
front = north (z 0), y 0 the floor, model +x is the viewer's LEFT.

    hand_dorm            일꾼 숙소 2x2x2: a little log cabin on a stone footing, a steep shingle roof (strips at 45 degrees) over a
                         plank gable, a brick chimney, a door with a lantern and a name board, two front windows with flower
                         boxes, a window on each side, a stack of firewood at the left
    hand_dorm_lit        the same while a worker rests inside: the windows and the lantern lit
    hand_hat_straw       농사: 밀짚모자, a wide woven brim, a red band, chin strings             (head slot)
    hand_hat_bucket      낚시: 벙거지, a soft khaki crown and a drooping stitched brim, a fly pinned to it
    hand_hat_hard        채광: a yellow hard hat with a ridge and a peak, a black strap and a lamp lit on its front
    hand_homi            농사: 호미, a wooden handle, an iron neck bent forward, a pointed blade  (main hand)
    hand_rod             낚시: a rod with a cork grip and a spinning reel
    hand_pick            채광: a pickaxe, iron head with two curved points
    hand_ore_sack        채광: a full burlap sack of ore tied at the neck, carried out of the shaft
    hand_basket          농사: a woven basket of the harvest with a handle                     (off hand)
    hand_pail            낚시: a round tin pail like a paint can with a wire handle, a fish's tail out of it
    hand_lantern         채광: a hurricane lantern, lit, in a wire cage
    hand_chair           the fisher's folding camp chair: green canvas on crossed steel legs, armrests, a cup holder
    hand_icebox          the cooler by the chair: a blue box with a white lid and a handle
    hand_rod_stand       a rod rest stuck in the bank with a rod lying in it, its tip out over the water
    hand_bobber          the float: white under, red over, a yellow tip
    hand_stake           범위 말뚝 (the player holds it to mark a farm's corners): a pointed stake with a red and white flag
    hand_contract_<job>  일꾼 계약서 (farm · fish · mine): a rolled paper with wooden ends, a ribbon and a wax seal of the job

The held things in the hands are drawn at twice their size and placed by models/bus_hold.py's solver (a standing worker),
the hats in the head slot's frame (the head is the cube 1.6 .. 14.4 on every axis, its face to the north).

    python3 tools/assetgen/hand_assets.py hand_dorm --render
"""

import math

from economy_machines import display
from stsv_assets import presets
from stsv_assets import matter as X
from stsv_assets.bake import Paint, cyl, h3, ring
from models.unflicker import FlickerFree as BModel
from models.bus_hold import hold_transform, fist, turn, HALF, STANDING

# ================================================================================================
# Paints
# ================================================================================================


def flat(ramp, step, **kw):
    return Paint(ramp, step, noise=0, **kw)


FOOT = Paint("stone", 1, "stone", noise=0.07)
FOOT_TOP = Paint("stone", 2, "stone", noise=0.05)
LOGS = Paint("wood", 2, "planks", axis="x", width=3, noise=0.04)
LOGS_Z = Paint("wood", 2, "planks", axis="z", width=3, noise=0.04)
CORNER = Paint("wood_dark", 2, "grain", axis="y", noise=0.04)
GABLE = Paint("wood", 3, "plain", noise=0.04)
PLANK = Paint("wood", 1, "planks", axis="x", width=4)
DOOR = Paint("wood_dark", 1, "planks", axis="y", width=3)
TRIM = Paint("wood_dark", 2, "grain", axis="x")
TRIM_V = Paint("wood_dark", 2, "grain", axis="y")
SHINGLE = Paint("terracotta", 1, "planks", axis="x", width=2, noise=0.05)
RIDGE = Paint("terracotta", 0, "grain", axis="z")
BRICK = Paint("brick", 2, "stone", noise=0.06)
BRICK_D = Paint("brick", 1, "stone", noise=0.05)
BRASS = Paint("brass", 2, "metal")
IRON = Paint("iron", 1, "metal")
IRON_L = Paint("iron", 3, "metal")
STEEL = Paint("steel", 2, "metal")
STEEL_D = Paint("steel", 1, "metal")
STRAW = Paint("straw", 3, "weave", noise=0.03)
STRAW_D = Paint("straw", 2, "weave", noise=0.03)
CREAM = flat("cream", 3)
GLOW = Paint("lamp", 2, noise=0, light=False, glow=True)
GLOW_HI = Paint("lamp", 3, noise=0, light=False, glow=True)
LEAF = flat("leaf", 2)
SOIL = Paint("soil", 1, "speckle", noise=0.06)


def _hex(r, g, b, a=255):
    return ("raw", (r, g, b, a))


# ================================================================================================
# helpers
# ================================================================================================

def _bounds(m):
    boxes = [(e["from"], e["to"]) for e in m.elements] + [(q[1], q[2]) for q in getattr(m, "_queue", []) if q[0] != "__group__"]
    return [min(b[0][i] for b in boxes) for i in range(3)], [max(b[1][i] for b in boxes) for i in range(3)]


def disc(m, name, c, d, lo, hi, paint, axis="y", steps=3):
    """A round thing on few boxes: `steps` crossed boxes whose corners lie on the circle (a stepped 4 x steps-gon)."""
    r = d / 2
    for k in range(steps):
        t = math.radians(90 * (k + 0.5) / steps)
        a, b = r * math.cos(t), r * math.sin(t)
        if axis == "y":
            m.box(name, (c[0] - a, lo, c[1] - b), (c[0] + a, hi, c[1] + b), paint(vrim=0))
        elif axis == "x":
            m.box(name, (lo, c[0] - a, c[1] - b), (hi, c[0] + a, c[1] + b), paint(vrim=0))
        else:
            m.box(name, (c[0] - a, c[1] - b, lo), (c[0] + a, c[1] + b, hi), paint(vrim=0))


def fit_gui(m, rot=(30, 225, 0), fill=0.9, extra=None):
    """Display transforms: an inventory look fitted to the bounds; plain fixed / ground."""
    lo, hi = _bounds(m)
    big = max(hi[i] - lo[i] for i in range(3)) / 16
    s = round(min(fill / big, 3.0), 3)
    off = [(lo[i] + hi[i]) / 2 - 8 for i in range(3)]
    r = presets._rot_xyz(list(rot))
    t = [round(-sum(r[i][j] * off[j] * s for j in range(3)), 3) for i in range(3)]
    m.display = {
        "gui": {"rotation": list(rot), "translation": t, "scale": [s] * 3},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.4, 0.4, 0.4]},
        "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
    }
    m.display.update(extra or {})
    return m


def _upright(base):
    """A held view for a tool drawn standing up (handle along +y) instead of along the sprite's diagonal."""
    out = {k: {kk: list(vv) for kk, vv in v.items()} for k, v in base.items()}
    for ctx, d in (("thirdperson_righthand", -45), ("firstperson_righthand", -45), ("thirdperson_lefthand", 45),
                   ("firstperson_lefthand", 45)):
        if ctx in out:
            out[ctx]["rotation"][2] += d
    return out


def tool(m, base=presets.HANDHELD, rot=(0, 0, -45)):
    """A tool held like a vanilla one (drawn upright, the grip about y 2.5)."""
    held = _upright(base)
    fit_gui(m, rot=rot, fill=0.95)
    for ctx in ("thirdperson_righthand", "thirdperson_lefthand", "firstperson_righthand", "firstperson_lefthand"):
        m.display[ctx] = held[ctx]
    return m


def carried(m, grip, at=None, turned=None):
    """A thing hanging from the fist (drawn at twice its size): the hand transform, mirrored for the off hand by the game."""
    held = hold_transform(grip=grip, at=at or fist(), turn=turned if turned is not None else turn(), scale=HALF, frame="arm",
                          pose=STANDING)
    fit_gui(m, fill=0.9, extra={"thirdperson_righthand": held,
                                 "firstperson_righthand": {"rotation": [0, -20, 0], "translation": [1, 3, 0], "scale": [0.5] * 3},
                                 "firstperson_lefthand": {"rotation": [0, 20, 0], "translation": [1, 3, 0], "scale": [0.5] * 3}})
    return m


def hat(m, gui_y=0.0, gui_scale=0.55):
    """The head slot (identity: the head is 1.6 .. 14.4) and an inventory look of the front three-quarters."""
    m.display = {
        "head": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
        "gui": {"rotation": [30, 225, 0], "translation": [0, gui_y, 0], "scale": [gui_scale] * 3},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [gui_scale] * 3},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [gui_scale * 0.5] * 3},
    }
    return m


# ================================================================================================
# 일꾼 숙소
# ================================================================================================

# Painted as colour only (stsv_assets/matter.py, EM 2026-12-16): each material its own value structure, the light is
# bake.LIGHT's soft contact shadow plus the game's face shading. Round logs show as three rows (dark under, log, light
# top), shingles as rows with a dark butt line, stones as courses; no noise anywhere.

def _logs(c):
    """A log wall: three big logs from y 2, five rows each (a dark line under, the body, a light top where the round
    turns up), a darker log here and there, a knot or two."""
    R = "mx_log"
    if c.face in ("up", "down"):
        return (R, 2)
    k, r = divmod(c.i[1] - 2, 5)
    col = c.i[0] if c.face in ("north", "south") else c.i[2]
    dark = h3(k, 0, "nsew".index(c.face[0]), 21) < 0.2
    if r == 2 and h3(col, k, c.face == "north", 22) < 0.025:
        return (R, 0)
    return (R, (1, 1, 1, 1, 2)[r] if dark else (1, 2, 2, 2, 3)[r])


def _log_stub(axis):
    """A log end out past the corner: end grain on its end (a bark ring, the light wood, the heart), log rows elsewhere."""
    def fn(c):
        end = (axis == 0 and c.face in ("east", "west")) or (axis == 2 and c.face in ("north", "south"))
        if not end:
            return _logs(c)
        u = c.p[2] if axis == 0 else c.p[0]
        lo_u, hi_u = (c.lo[2], c.hi[2]) if axis == 0 else (c.lo[0], c.hi[0])
        cu, cv = (lo_u + hi_u) / 2, (c.lo[1] + c.hi[1]) / 2
        r = min(hi_u - lo_u, c.hi[1] - c.lo[1]) / 2
        d = math.hypot(u - cu, c.p[1] - cv)
        return ("mx_log", 3 if d < 0.35 * r else 4 if d < 0.8 * r else 1)
    return fn


def _fieldstone(c):
    """Footing: stones in courses on the sides (a joint every few texels, each stone its own tone), paving on top."""
    R = "mx_fstone"
    if c.face == "up":
        slab, d = X.seams(c.p[0], c.p[2], (6.0, 5.0), 31)
        return (R, 0) if d < 0.5 else (R, (1, 2, 2, 3)[math.floor(h3(*slab, 0, 32) * 4)])
    u = c.i[0] if c.face in ("north", "south") else c.i[2]
    row = c.i[1]
    k = math.floor((u + 3 * row + 7 * h3(row, 0, 0, 33)) / 5)
    start = math.floor(k * 5 - 3 * row - 7 * h3(row, 0, 0, 33))
    if u == start:
        return (R, 0)
    return (R, (1, 2, 2, 3)[math.floor(h3(k, row, 0, 34) * 4)])


def _step(c):
    return ("mx_fstone", 3 if c.face == "up" else 2)


def _boards(c):
    """Gable: boards laid in a chevron rising to the peak (the gable is a box turned 45 degrees about z around
    (16, 17), so each half's boards run along one of its own axes and stay crisp), a dark joint every 3, every other
    board a shade apart."""
    R = "mx_board"
    if c.face not in ("north", "south"):
        return (R, 1)
    dx, dy = c.p[0] - 16, c.p[1] - 17
    t = dx if dx < dy else dy
    b, pos = divmod(math.floor(t), 3)
    if pos == 2:
        return (R, 0)
    return (R, 1 if h3(b, dx >= dy, 0, 41) < 0.55 else 2)


def _trim(up=2, side=1, down=0):
    return lambda c: ("mx_trim", up if c.face == "up" else down if c.face == "down" else side)


def _shingles(start, side, axis=0):
    """A roof slab's top: rows down the slope (3 texels: two of shingle, a dark butt line), joints staggered per row
    every 4, now and then a lighter shingle. start: distance from the ridge of the slab's origin along `axis` (the
    slope's axis in the slab's own frame); side: +1 when that axis runs down the slope."""
    R = "mx_shingle"
    across = 2 if axis == 0 else 0

    def fn(c):
        if c.face != "up":
            return ("mx_trim", 0 if c.face == "down" else 1)
        t = start + (c.p[axis] - c.lo[axis] if side > 0 else c.hi[axis] - c.p[axis])
        row, pos = divmod(math.floor(t), 3)
        if pos == 2:
            return (R, 0)
        col, zp = divmod(c.i[across] + (2 if row % 2 else 0), 4)
        if zp == 0:
            return (R, 0)
        return (R, 2 if h3(row, col, 0, 51) < 0.1 else 1)
    return fn


def _ridge(c):
    return ("mx_shingle", 3 if c.face != "up" else 1)


def _bricks(c):
    """Chimney: courses of bricks two texels high over a mortar line, joints staggered every 4, a few darker bricks."""
    R = "mx_brick"
    if c.face in ("up", "down"):
        return (R, 3)
    row, pos = divmod(c.i[1], 3)
    if pos == 0:
        return (R, 0)
    u = (c.i[0] if c.face in ("north", "south") else c.i[2]) + (2 if row % 2 else 0)
    b, bp = divmod(u, 4)
    if bp == 0:
        return (R, 0)
    return (R, 3 if h3(b, row, 0, 61) < 0.2 else 1 if h3(b, row, 1, 61) < 0.7 else 2)


def _cap(c):
    if c.face == "up" and 21 <= c.p[0] <= 24.5 and 20 <= c.p[2] <= 23.5:
        return ("mx_ember", 0)
    return ("mx_fstone", 3 if c.face == "up" else 2)


def _door(c):
    """Three upright planks with two iron straps."""
    if c.face != "north":
        return ("mx_trim", 1)
    if c.i[1] in (4, 10) and 13 <= c.i[0] <= 18:
        return ("mx_iron", 1)
    if c.i[0] in (14, 16):
        return ("mx_trim", 0)
    return ("mx_trim", 2 if (c.i[0] in (15,)) else 1)


def _glass(lit):
    """Four panes in a cross of dark wood; lit: warm with a brighter middle, else deep blue with one glint."""
    def fn(c):
        if c.face in ("up", "down"):
            return ("mx_trim", 1)
        a = 0 if c.face in ("north", "south") else 2
        u, v = c.p[a], c.p[1]
        mu, mv = (c.lo[a] + c.hi[a]) / 2, (c.lo[1] + c.hi[1]) / 2
        if abs(u - mu) < 0.5 or abs(v - mv) < 0.5:
            return ("mx_trim", 1)
        if lit:
            return ("mx_lamp", 1 if abs(u - mu) < 2 and abs(v - mv) < 2 else 0)
        # one glint: the upper pane on the viewer's left, two texels on a diagonal
        if u > mu and v > mv and (round(u - mu - 1.5) == round(v - mv - 1.5)):
            return ("mx_glass", 2)
        return ("mx_glass", 0 if v < mv else 1)
    return fn


def _planter(c):
    return ("mx_board", 2 if c.face == "up" else 0 if c.face == "down" else 1)


def _leaves(c):
    return ("mx_leaf", 2 if c.face == "up" and h3(*c.i, 71) < 0.3 else 1)


def _lantern(lit):
    def fn(c):
        if lit:
            return ("mx_lamp", 2 if c.face in ("north", "south") and c.v in (1, 2) else 1)
        return ("mx_lamp", 3)
    return fn


def _firewood(c):
    """Split logs 1.75 a side: end grain on the ends (north / south), one ring per log, bark-dark wood along."""
    if c.face in ("north", "south"):
        cu = (c.lo[0] + c.hi[0]) / 2
        cv = c.lo[1] + 0.875 + 1.75 * math.floor((c.p[1] - c.lo[1]) / 1.75)
        d = math.hypot(c.p[0] - cu, c.p[1] - cv)
        return ("mx_log", 4 if d < 0.7 else 1)
    return ("mx_trim", 2 if c.face == "up" else 1)


def _flower_box(blooms):
    """The flower box's greens, and its flowers on the top row: blooms = ((model x of the texel, mx_bloom step), ...)."""
    def fn(c):
        if c.face != "down" and c.i[1] == 10:
            for (x, k) in blooms:
                if c.i[0] == int(x):
                    return ("mx_bloom", k)
        return _leaves(c)
    return fn


def hand_dorm(lit=False):
    m = BModel("hand_dorm_lit" if lit else "hand_dorm")
    A = lambda ramp, base, fn, **kw: Paint(ramp, base, albedo=fn, **kw)

    m.group("footing")
    m.box("footing", (0.5, 0, 0.5), (31.5, 2, 31.5), A("mx_fstone", 2, _fieldstone))
    m.box("step", (10, 0, -3), (22, 1.25, 0.5), A("mx_fstone", 2, _step))

    m.group("walls")
    m.box("walls", (2, 2, 2), (30, 17, 30), A("mx_log", 2, _logs), faces={"down": None})
    # log ends past the corners, the two walls' logs crossing in turn (a notched log cabin): the front and back logs'
    # ends at the lowest and the top log, the sides' at the middle one, so the front windows (the middle log) stay clear
    for k in range(3):
        y0 = 2 + 5 * k
        for (cx, cz, sx, sz) in ((2, 2, -1, -1), (30, 2, 1, -1), (2, 30, -1, 1), (30, 30, 1, 1)):
            if k % 2 == 1:
                xs = (cx - 2, cx) if sx < 0 else (cx, cx + 2)
                zs = (cz, cz + 4) if sz < 0 else (cz - 4, cz)
                axis = 0
            else:
                xs = (cx, cx + 4) if sx < 0 else (cx - 4, cx)
                zs = (cz - 2, cz) if sz < 0 else (cz, cz + 2)
                axis = 2
            m.box("log_end", (xs[0], y0, zs[0]), (xs[1], y0 + 5, zs[1]), A("mx_log", 2, _log_stub(axis)))

    m.group("door")
    m.box("door", (12.5, 2, 1.25), (19.5, 13, 2), A("mx_trim", 1, _door))
    m.box("knob", (13.25, 7, 0.75), (14.25, 8, 1.25), A("mx_gold", 2, lambda c: ("mx_gold", 3 if c.face == "north" else 1)))
    m.box("jamb", (11.5, 2, 1), (12.5, 13.5, 2), A("mx_trim", 1, _trim()))
    m.box("jamb", (19.5, 2, 1), (20.5, 13.5, 2), A("mx_trim", 1, _trim()))
    m.box("lintel", (11, 13.5, 0.75), (21, 14.5, 2), A("mx_trim", 1, _trim()))
    # the porch: a little shingled roof over the door on two posts standing on the step
    m.box("porch_roof", (10, 15, -3.25), (22, 16.25, 2), A("mx_shingle", 1, _shingles(0, -1, axis=2)),
          rotation=("x", -22.5, (16, 16.25, 2)))
    for x0 in (10.75, 20.25):
        m.box("porch_post", (x0, 1.25, -2.5), (x0 + 1, 13.75, -1.5), A("mx_trim", 1, _trim(2, 1, 0)))
    # a little attic window in the gable (it lights up with the others)
    m.box("attic", (14, 19.5, 1.75), (18, 23.5, 2.25), A("mx_glass", 0, _glass(lit), glow=lit))
    m.box("attic_sill", (13.5, 19, 1.25), (18.5, 19.5, 2.25), A("mx_trim", 1, _trim()))
    m.box("lamp_cap", (20.75, 11.5, 0), (23, 12, 2), A("mx_iron", 2, lambda c: ("mx_iron", 3 if c.face == "up" else 1)))
    m.box("lamp", (21, 9, 0.25), (22.75, 11.5, 1.75), A("mx_lamp", 1, _lantern(lit), glow=lit))
    m.box("lamp_base", (20.85, 8.6, 0.1), (22.9, 9, 1.9), A("mx_iron", 2, lambda c: ("mx_iron", 1)))

    m.group("windows")
    # the front windows in the middle log (y 7 .. 12): a sill on the lowest log's top, a flower box on it, its flowers
    # not in the same places on the two windows
    glass = A("mx_glass", 0, _glass(lit), glow=lit)
    for n, x0 in enumerate((4, 23)):
        m.box("glass", (x0, 7.75, 1.5), (x0 + 5, 12, 2), glass)
        m.box("sill", (x0 - 0.5, 7, -0.25), (x0 + 5.5, 7.75, 2), A("mx_trim", 1, _trim()))
        m.box("planter", (x0 + 0.25, 7.75, 0), (x0 + 4.75, 9, 1.25), A("mx_board", 1, _planter))
        m.box("leaves", (x0 + 0.5, 9, 0.25), (x0 + 4.5, 10.25, 1), A("mx_leaf", 1, _flower_box(((x0 + 1, 0), (x0 + 3, 1)) if n == 0 else ((x0 + 1, 1), (x0 + 2, 0)))))
    for x0, x1 in ((1.5, 2), (30, 30.5)):
        m.box("glass", (x0, 7, 13), (x1, 12, 19), glass)
        xs = (1, 2) if x0 < 16 else (30, 31)
        m.box("sill", (xs[0], 6.25, 12.5), (xs[1], 7, 19.5), A("mx_trim", 1, _trim()))

    m.group("roof")
    # the gable: a board diamond turned 45 degrees, its lower half hidden in the walls
    m.box("gable", (7.25, 8.25, 2.25), (24.75, 25.75, 29.75), A("mx_board", 1, _boards), rotation=("z", 45, (16, 17, 16)))
    # the two slopes from the ridge (16, 31.5) to the eaves (x 1 / 31), two slabs a side (the outer one short enough
    # that its unturned box stays inside 32), deep eaves over the front (z -1.5) for the porch side
    rise = 15.0
    slope = rise * math.sqrt(2)
    for side in (1, -1):
        for (s0, s1) in ((0.0, slope - 6.6), (slope - 6.6, slope)):
            sm = (s0 + s1) / 2
            cx, cy, half = 16 + side * sm / math.sqrt(2), 31.5 - sm / math.sqrt(2), (s1 - s0) / 2
            m.box("roof", (cx - half - 0.02, cy - 1.5, -1.5), (cx + half + 0.02, cy, 31.75),
                  A("mx_shingle", 1, _shingles(s0 - 0.02, side)), rotation=("z", -45 * side, (cx, cy, 16)))
    m.box("ridge", (15, 30.25, -1.75), (17, 32, 32), A("mx_shingle", 1, _ridge))
    m.box("chimney", (20.5, 22, 19.5), (25, 30.5, 24), A("mx_brick", 1, _bricks))
    m.box("chimney_cap", (20, 30.5, 19), (25.5, 31.5, 24.5), A("mx_fstone", 2, _cap))

    m.group("firewood")
    # two logs stacked as one box (two ends on each face) under one more on top
    m.box("log", (30.15, 2, 5), (31.9, 5.5, 12), A("mx_log", 2, _firewood))
    m.box("log", (30.15, 5.5, 6), (31.9, 7.25, 11.25), A("mx_log", 2, _firewood))
    return display(m, (2, 2, 2), 0)


# ================================================================================================
# 모자 (head slot)
# ================================================================================================

def _straw(c):
    """Straw: every face that looks up one light colour (the brim and the crown's top) with one braid seam across each
    of the brim's two rings, the sides the base with one seam round the crown, the undersides a shade darker. The
    brim's turn and the crown's round come from form."""
    R = "mx_straw"
    if c.face == "down":
        return (R, 0)
    if c.face == "up":
        # one braid seam across the inner brim and one across the turned edge (where the plait is sewn round)
        r = math.hypot(c.p[0] - 8, c.p[2] - 8)
        return (R, 1 if c.p[1] < 13.5 and (abs(r - 8.6) < 0.5 or abs(r - 11.1) < 0.5) else 2)
    if 13 <= c.p[1] < 17.5:
        return (R, 1 if c.i[1] == 16 else 2)
    return (R, 1)


def _ribbon(step):
    return lambda c: ("mx_red", 0 if c.face == "down" else step)


def hand_hat_straw():
    """밀짚모자: a wide brim that turns down at its edge (a lower outer ring under the inner brim), a crown that
    rounds off to the top, a red ribbon tied in a bow on the left, its two tails lying on the brim (51 boxes)."""
    m = BModel("hand_hat_straw", floor=None)
    A = lambda ramp, base, fn: Paint(ramp, base, albedo=fn)
    straw = A("mx_straw", 1, _straw)
    m.group("hat")
    cyl(m, "brim_edge", (8, 8), 25, 11.75, 12.5, straw)
    cyl(m, "brim", (8, 8), 19, 12.25, 13, straw)
    cyl(m, "crown", (8, 8), 13, 13, 17.5, straw)
    cyl(m, "top", (8, 8), 10, 17.5, 18.5, straw)
    cyl(m, "band", (8, 8), 14.5, 13, 14.5, A("mx_red", 1, _ribbon(1)))
    m.group("bow")
    # a bow on the band's left side: two loops round a knot standing out from the band, two short tails on the brim
    red, red_d = A("mx_red", 1, _ribbon(1)), A("mx_red", 0, _ribbon(0))
    m.box("loop", (15.25, 13.25, 6.25), (16, 14.75, 8.25), red)
    m.box("loop", (15.25, 13.25, 9.75), (16, 14.75, 11.75), red)
    m.box("knot", (15.25, 13.5, 8.25), (16.25, 14.5, 9.75), red_d)
    m.box("tail", (15.5, 13, 7.75), (17.5, 13.4, 8.75), red, rotation=("y", 22.5, (15.5, 13, 8.75)))
    m.box("tail", (15.5, 13, 9.25), (17.5, 13.4, 10.25), red, rotation=("y", -22.5, (15.5, 13, 9.25)))
    return hat(m, gui_y=-1.5, gui_scale=0.42)


def _stitch(c):
    if c.face != "up":
        return None
    r = math.hypot(c.p[0] - 8, c.p[2] - 8)
    return ("bean", 0) if abs(r - 8.75) < 0.3 else None


def hand_hat_bucket():
    m = BModel("hand_hat_bucket", floor=None)
    khaki, khaki_d = Paint("tatami", 2, "weave", noise=0.03), Paint("tatami", 1, "weave", noise=0.03)
    m.group("hat")
    cyl(m, "crown", (8, 8), 13, 13.75, 18.25, khaki)
    cyl(m, "band", (8, 8), 14, 12.5, 13.75, flat("bottle_green", 1))
    cyl(m, "brim", (8, 8), 20, 11.75, 12.5, khaki_d(decal=_stitch))
    cyl(m, "brim_edge", (8, 8), 22, 11, 11.75, khaki_d)
    m.group("fly")
    m.box("fly", (14.6, 14, 6.5), (15.3, 15.5, 8), flat("fox", 2))
    m.box("fly_tail", (14.6, 13.25, 7.75), (15.1, 14.25, 9), flat("sapphire", 2))
    return hat(m, gui_y=-1.0, gui_scale=0.5)


def hand_hat_hard():
    m = BModel("hand_hat_hard", floor=None)
    yellow, yellow_l = Paint("corn", 2, "metal", noise=0.02), Paint("corn", 3, "metal", noise=0.02)
    m.group("shell")
    cyl(m, "rim", (8, 8), 16, 12.2, 12.8, yellow)
    cyl(m, "dome", (8, 8), 14, 12.8, 17, yellow)
    cyl(m, "dome", (8, 8), 12, 17, 18.5, yellow_l)
    cyl(m, "dome", (8, 8), 8, 18.5, 19.25, yellow_l)
    m.box("ridge", (7.25, 17, 2.5), (8.75, 19.75, 13.5), yellow_l)
    m.box("peak", (3, 12.2, -1.25), (13, 12.9, 1), yellow)
    m.group("lamp")
    cyl(m, "strap", (8, 8), 14, 13.6, 14.4, flat("rubber", 1))
    m.box("housing", (5.75, 13.75, -0.25), (10.25, 17, 1.25), flat("blacksteel", 2))
    m.box("lens", (6.25, 14.25, -0.6), (9.75, 16.5, -0.25), GLOW_HI)
    m.box("cable", (7.5, 14.5, 14.4), (8.5, 15.25, 15.25), flat("rubber", 1))
    return hat(m, gui_y=-1.5, gui_scale=0.5)


# ================================================================================================
# 도구 (main hand)
# ================================================================================================

def hand_homi():
    m = BModel("hand_homi", floor=None)
    m.box("handle", (7, -3, 7), (9, 6, 9), Paint("wood", 2, "grain", axis="y"))
    m.box("ferrule", (6.75, 6, 6.75), (9.25, 7, 9.25), STEEL_D)
    m.box("neck", (7.5, 7, 7.5), (8.5, 12, 8.5), IRON)
    m.box("bend", (7.5, 11, 4.5), (8.5, 12, 8.5), IRON)
    m.box("neck_down", (7.5, 9.5, 3.5), (8.5, 12, 4.5), IRON)
    # the blade: a pointed spade hanging from the bend, its face to the front
    m.box("blade", (5, 8, 2.75), (11, 10, 3.75), IRON_L)
    m.box("blade", (6, 6.25, 2.75), (10, 8, 3.75), IRON_L)
    m.box("blade", (7, 4.75, 2.75), (9, 6.25, 3.75), IRON_L)
    m.box("edge", (7.5, 4, 2.75), (8.5, 4.75, 3.75), Paint("steel", 4, "metal"))
    return tool(m)


def hand_rod():
    m = BModel("hand_rod", floor=None)
    m.box("butt", (7.25, -4, 7.25), (8.75, -3, 8.75), flat("rubber", 1))
    m.box("grip", (7.3, -3, 7.3), (8.7, 4, 8.7), Paint("bean", 2, "speckle", noise=0.06))
    m.box("seat", (7.4, 4, 7.4), (8.6, 6, 8.6), STEEL)
    m.box("reel_foot", (8.6, 4.5, 7.6), (9.5, 5.5, 8.4), STEEL_D)
    m.box("reel", (9.5, 3.75, 6.75), (11.5, 6.25, 9.25), flat("blacksteel", 2))
    m.box("spool", (11.5, 4.25, 7.25), (12.25, 5.75, 8.75), flat("gold", 2))
    m.box("handle", (9.75, 6.25, 7.75), (10.5, 7.5, 8.25), STEEL_D)
    m.box("blank", (7.6, 6, 7.6), (8.4, 22, 8.4), flat("indigo", 1))
    m.box("blank", (7.7, 22, 7.7), (8.3, 31, 8.3), flat("indigo", 2))
    m.box("tip", (7.75, 31, 7.75), (8.25, 32, 8.25), flat("fabric_red", 2))
    for y in (12, 19, 25):
        m.box("guide", (8.4, y, 7.7), (9.1, y + 0.6, 8.3), STEEL)
    return tool(m, base=presets.HANDHELD_ROD)


def hand_pick():
    m = BModel("hand_pick", floor=None)
    m.box("handle", (7.1, -3, 7.1), (8.9, 19, 8.9), Paint("wood", 2, "grain", axis="y"))
    m.box("wrap", (6.9, -1, 6.9), (9.1, 3, 9.1), Paint("leather", 1, "weave"))
    m.box("eye", (6.5, 17.5, 6.5), (9.5, 21.5, 9.5), STEEL)
    for side in (1, -1):
        def X(a, b):
            return (8 + side * a, 8 + side * b) if side > 0 else (8 + side * b, 8 + side * a)
        x0, x1 = X(1.5, 6)
        m.box("arm", (x0, 18.25, 7), (x1, 21, 9), STEEL)
        x0, x1 = X(6, 9)
        m.box("arm", (x0, 17, 7.1), (x1, 20, 8.9), STEEL)
        x0, x1 = X(9, 11.5)
        m.box("point", (x0, 15.25, 7.25), (x1, 18.5, 8.75), Paint("steel", 4, "metal"))
    return tool(m)


def _ore_specks(c):
    k = (c.i[0] * 5 + c.i[1] * 11 + c.i[2] * 7) % 23
    return ("soot", 0) if k == 0 else ("copper", 2) if k == 7 else None


def hand_ore_sack():
    m = BModel("hand_ore_sack", floor=None)
    sack = Paint("burlap", 2, "weave", noise=0.04, decal=_ore_specks)
    m.box("body", (2, 0, 2.5), (14, 11, 13.5), sack)
    m.box("shoulder", (3.5, 11, 4), (12.5, 14, 12), sack)
    m.box("neck", (6, 14, 6.5), (10, 17.5, 9.5), Paint("burlap", 3, "weave"))
    m.box("tie", (5.5, 15.5, 6), (10.5, 16.5, 10), flat("bean", 1))
    m.box("tuft", (5.5, 17.5, 6), (10.5, 19, 10), Paint("burlap", 3, "weave"))
    m.box("patch", (4, 4, 2.25), (8, 8, 2.5), Paint("burlap", 1, "weave"))
    return carried(m, grip=(8, 16, 8), at=fist(0, 0.5, 0))


# ================================================================================================
# 다른 손 (off hand)
# ================================================================================================

def _wicker(c):
    """Wicker: weavers one texel high, light and dark in turn, the stakes showing between every other row."""
    R = "mx_wicker"
    if c.face in ("up", "down"):
        return (R, 1)
    u = c.i[0] if c.face in ("north", "south") else c.i[2]
    y = c.i[1]
    if y % 2 == 1 and u % 4 == (0 if (y // 2) % 2 else 2):
        return (R, 0)
    return (R, 2 if y % 2 == 0 else 1)


def _braid(c):
    """The rolled rim: a braid of diagonal strands."""
    u = c.i[0] if c.face in ("north", "south", "up", "down") else c.i[2]
    return ("mx_wicker", 1 if (u + c.i[1] + (c.i[2] if c.face in ("up", "down") else 0)) % 3 == 0 else 2)


def _gingham(c):
    """A red and white check cloth (two texels a square)."""
    a = c.i[0] // 2
    b = (c.i[1] if c.face in ("north", "south") else c.i[2]) // 2
    return ("mx_red", 2 if (a + b) % 2 else 1)


def _cabbage(c):
    """Cabbage: green leaves with a light middle rib on each side, a pale heart on top."""
    if c.face == "up":
        return ("mx_leaf", 3 if math.hypot(c.p[0] - 10, c.p[2] - 8.5) < 1.5 else 2)
    u = c.p[0] if c.face in ("north", "south") else c.p[2]
    mid = (c.lo[0] + c.hi[0]) / 2 if c.face in ("north", "south") else (c.lo[2] + c.hi[2]) / 2
    return ("mx_leaf", 3 if abs(u - mid) < 0.5 and c.i[1] >= 10 else 2 if c.i[1] >= 11 else 1)


def _carrot(c):
    """Carrot: orange with a ridge every other row."""
    if c.face in ("up", "down"):
        return ("mx_carrot", 1)
    return ("mx_carrot", 0 if c.i[1] % 2 == 0 and (c.i[0] + c.i[2]) % 3 != 0 else 1)


def _handle(c):
    """A wrapped handle: the wrap's strands on a slant."""
    return ("mx_wicker", 1 if (c.i[0] + c.i[1] + c.i[2]) % 3 == 0 else 2)


def hand_basket():
    """바구니: a wicker basket that widens to a rolled rim, an arched wrapped handle, a check cloth over one side,
    a cabbage and two carrots."""
    m = BModel("hand_basket", floor=None)
    A = lambda ramp, base, fn, **kw: Paint(ramp, base, albedo=fn, **kw)
    w = A("mx_wicker", 1, _wicker)
    m.box("foot", (3.5, 0, 4.5), (12.5, 1, 11.5), w)
    m.box("body", (2.75, 1, 3.75), (13.25, 4.5, 12.25), w)
    m.box("body", (2.25, 4.5, 3.25), (13.75, 8, 12.75), w)
    m.box("rim", (1.75, 8, 2.75), (14.25, 9.25, 13.25), A("mx_wicker", 2, _braid))
    m.box("fill", (2.75, 9, 3.75), (13.25, 9.5, 12.25), A("mx_leaf", 1, lambda c: ("mx_leaf", 1)))
    # the cloth hangs over the front on the right
    m.box("cloth", (3.25, 6, 2.4), (8, 9.5, 2.75), A("mx_red", 1, _gingham))
    m.box("cloth", (3.25, 9.25, 2.4), (8, 9.6, 5.5), A("mx_red", 1, _gingham))
    m.box("cabbage", (7.5, 9.5, 6), (12.5, 13, 11), A("mx_leaf", 2, _cabbage))
    m.box("cabbage", (8.25, 9.5, 5.25), (11.75, 13.5, 11.75), A("mx_leaf", 2, _cabbage))
    m.box("carrot", (4, 9.5, 7), (5.75, 13.5, 8.75), A("mx_carrot", 1, _carrot), rotation=("z", 22.5, (4.9, 9.5, 7.9)))
    m.box("carrot_top", (4.4, 13.5, 7.4), (5.4, 15.5, 8.4), A("mx_leaf", 1, lambda c: ("mx_leaf", 1)), rotation=("z", 22.5, (4.9, 9.5, 7.9)))
    m.box("carrot", (5.25, 9.5, 9.25), (6.75, 12.5, 10.75), A("mx_carrot", 1, _carrot), rotation=("x", -22.5, (6, 9.5, 10)))
    m.box("carrot_top", (5.5, 12.5, 9.5), (6.5, 14.25, 10.5), A("mx_leaf", 1, lambda c: ("mx_leaf", 2)), rotation=("x", -22.5, (6, 9.5, 10)))
    # the handle: two uprights, two slanted shoulders, the grip on top (where the hand holds it: 8, 16.5, 8)
    h = A("mx_wicker", 2, _handle)
    m.box("handle", (1.75, 9.25, 7.25), (2.75, 13.75, 8.75), h)
    m.box("handle", (13.25, 9.25, 7.25), (14.25, 13.75, 8.75), h)
    m.box("handle", (1.65, 14.4, 7.25), (5.85, 15.4, 8.75), h, rotation=("z", 45, (3.75, 14.9, 8)))
    m.box("handle", (10.15, 14.4, 7.25), (14.35, 15.4, 8.75), h, rotation=("z", -45, (12.25, 14.9, 8)))
    m.box("handle", (4.75, 16, 7.25), (11.25, 17, 8.75), h)
    return carried(m, grip=(8, 16.5, 8))


def _tin(c):
    """Decal: the pail's blue label band and its hoops."""
    if c.face in ("up", "down"):
        return None
    y = c.p[1]
    if 5 <= y < 9:
        return ("truck_blue", 2) if not (6.5 <= y < 7.5) else ("car_white", 3)
    if y < 0.75 or 12.75 <= y < 13.5:
        return ("steel", 1)
    return None


def hand_pail():
    m = BModel("hand_pail", floor=None)
    tin = Paint("steel", 3, "metal", decal=_tin)
    m.group("can")
    cyl(m, "can", (8, 8), 12, 0, 13.5, tin)
    cyl(m, "rim", (8, 8), 12.5, 13.5, 14.25, STEEL)
    cyl(m, "water", (8, 8), 10, 14.25, 14.5, Paint("water", 2, noise=0.05))
    m.box("tail", (7, 14.5, 7.5), (9, 16.5, 8.5), flat("fish_silver", 3))
    m.box("fin", (6, 16.5, 7.6), (10, 17.5, 8.4), flat("fish_blue", 2))
    m.group("handle")
    for x0 in (1.25, 14.25):
        m.box("lug", (x0, 11, 7.25), (x0 + 0.5, 13, 8.75), STEEL_D)
        m.box("wire", (x0 + 0.1, 13, 7.75), (x0 + 0.4, 18, 8.25), STEEL_D)
    for k, (a, b) in enumerate(((1.35, 3.5), (12.5, 14.65))):
        m.box("wire", (a, 18, 7.75), (b, 18.3, 8.25), STEEL_D)
        m.box("wire", (3.5 if k == 0 else 11.5, 18.3, 7.75), (4.5 if k == 0 else 12.5, 19.6, 8.25), STEEL_D)
    m.box("wire", (4.5, 19.6, 7.75), (11.5, 19.9, 8.25), STEEL_D)
    m.box("grip", (6, 19.4, 7.5), (10, 20.4, 8.5), flat("wood", 2))
    return carried(m, grip=(8, 20, 8))


def _cage(c):
    if c.face in ("up", "down"):
        return None
    a = 0 if c.face in ("north", "south") else 2
    return ("blacksteel", 1) if abs(c.p[a] - 8) < 0.4 or abs(c.p[1] - 6) < 0.3 else None


def hand_lantern():
    m = BModel("hand_lantern", floor=None)
    m.box("base", (4, 0, 4), (12, 2, 12), flat("blacksteel", 2))
    m.box("glass", (5, 2, 5), (11, 9.5, 11), Paint("lamp", 2, noise=0, light=False, glow=True, decal=_cage))
    m.box("flame", (7.25, 3.5, 7.25), (8.75, 6.5, 8.75), GLOW_HI)
    for (x, z) in ((4.5, 4.5), (10.75, 4.5), (4.5, 10.75), (10.75, 10.75)):
        m.box("post", (x, 2, z), (x + 0.75, 9.5, z + 0.75), flat("blacksteel", 1))
    m.box("cap", (4.5, 9.5, 4.5), (11.5, 11, 11.5), flat("blacksteel", 2))
    m.box("top", (6, 11, 6), (10, 12.5, 10), flat("blacksteel", 1))
    for x0 in (4.25, 11.25):
        m.box("bail", (x0, 11, 7.6), (x0 + 0.5, 16, 8.4), STEEL_D)
    m.box("bail", (4.25, 16, 7.6), (11.75, 16.5, 8.4), STEEL_D)
    return carried(m, grip=(8, 16.25, 8))


# ================================================================================================
# 낚시 자리 (props shown at the water)
# ================================================================================================

def hand_chair():
    m = BModel("hand_chair")
    canvas, canvas_d = Paint("bottle_green", 2, noise=0.02), Paint("bottle_green", 1, noise=0.02)
    tube = flat("steel", 2)
    m.group("frame")
    for x in (2.6, 12.9):
        for ang in (45, -45):
            m.box("leg", (x, -1.25, 7.0), (x + 0.5, 7.75, 7.5), tube, rotation=("x", ang, (x + 0.25, 3.25, 7.25)))
        m.box("arm", (x - 0.25, 10, 3.5), (x + 0.75, 10.6, 11.5), tube)
        m.box("arm_post", (x, 6.5, 3.75), (x + 0.5, 10, 4.25), tube)
    m.box("bar", (2.6, 6, 3.5), (13.4, 6.5, 4), tube)
    m.box("bar", (2.6, 6, 11.5), (13.4, 6.5, 12), tube)
    m.group("canvas")
    m.box("seat", (3, 6, 3.75), (13, 6.75, 11.75), canvas)
    m.box("back", (3, 6.5, 11.5), (13, 16, 12.25), canvas_d, rotation=("x", 22.5, (8, 6.5, 11.75)))
    m.box("back_bar", (2.6, 15.5, 11.5), (13.4, 16.25, 12.25), tube, rotation=("x", 22.5, (8, 6.5, 11.75)))
    m.box("cup", (13.1, 10.6, 4.25), (15.1, 11.6, 6.25), flat("bottle_green", 0))
    return fit_gui(m, fill=0.95)


def _cooler(c):
    if c.face == "north" and 4 <= c.p[1] <= 5:
        return ("car_white", 3)
    return None


def hand_icebox():
    m = BModel("hand_icebox")
    m.box("body", (2, 0, 4.5), (14, 7.5, 11.5), Paint("truck_blue", 2, "plain", noise=0.02, decal=_cooler))
    m.box("lid", (1.75, 7.5, 4.25), (14.25, 9, 11.75), flat("car_white", 3))
    m.box("handle", (5, 9.5, 7.5), (11, 10.25, 8.5), flat("test_grey", 2))
    for x0 in (5, 10.25):
        m.box("handle_post", (x0, 9, 7.6), (x0 + 0.75, 9.5, 8.4), flat("test_grey", 2))
    m.box("grip", (1.25, 5, 6.5), (2, 6, 9.5), flat("test_grey", 1))
    m.box("grip", (14, 5, 6.5), (14.75, 6, 9.5), flat("test_grey", 1))
    m.box("plug", (12, 0.75, 4), (13, 1.75, 4.5), flat("rubber", 1))
    return fit_gui(m, fill=0.9)


def hand_rod_stand():
    m = BModel("hand_rod_stand")
    m.group("rest")
    m.box("spike", (7.5, -0.5, 7.5), (8.5, 7, 8.5), STEEL_D)
    m.box("fork", (6.25, 7, 7.5), (9.75, 7.75, 8.5), STEEL_D)
    m.box("prong", (6.25, 7.75, 7.5), (7, 9.25, 8.5), STEEL_D)
    m.box("prong", (9, 7.75, 7.5), (9.75, 9.25, 8.5), STEEL_D)
    m.group("rod")
    o = (8, 8.25, 8)
    rot = ("x", -45, o)
    m.box("grip", (7.3, -0.5, 7.3), (8.7, 5.5, 8.7), Paint("bean", 2, "speckle", noise=0.06), rotation=rot)
    m.box("reel", (8.7, 1, 7), (10.5, 3.25, 9), flat("blacksteel", 2), rotation=rot)
    m.box("spool", (10.5, 1.5, 7.4), (11.25, 2.75, 8.6), flat("gold", 2), rotation=rot)
    m.box("blank", (7.6, 5.5, 7.6), (8.4, 22, 8.4), flat("indigo", 1), rotation=rot)
    m.box("blank", (7.7, 22, 7.7), (8.3, 30, 8.3), flat("indigo", 2), rotation=rot)
    m.box("tip", (7.75, 30, 7.75), (8.25, 31, 8.25), flat("fabric_red", 2), rotation=rot)
    return fit_gui(m, fill=0.95)


def hand_bobber():
    m = BModel("hand_bobber")
    m.box("under", (6.5, 0, 6.5), (9.5, 1.75, 9.5), flat("car_white", 3))
    m.box("over", (6.5, 1.75, 6.5), (9.5, 3.25, 9.5), flat("fabric_red", 2))
    m.box("stem", (7.6, 3.25, 7.6), (8.4, 5, 8.4), flat("fabric_red", 2))
    m.box("glow", (7.5, 5, 7.5), (8.5, 6, 8.5), Paint("petal_yellow", 2, noise=0, light=False, glow=True))
    return fit_gui(m, fill=0.6)


# ================================================================================================
# 범위 말뚝 · 계약서 (items players hold)
# ================================================================================================

def _flag(c):
    if c.face not in ("north", "south"):
        return None
    return ("car_white", 3) if 16.25 <= c.p[1] < 17.5 else None


def hand_stake():
    m = BModel("hand_stake", floor=None)
    m.box("point", (7.5, -3, 7.5), (8.5, -1, 8.5), Paint("wood", 1, "grain", axis="y"))
    m.box("stake", (7, -1, 7), (9, 20, 9), Paint("wood", 2, "grain", axis="y"))
    m.box("cap", (6.75, 20, 6.75), (9.25, 21, 9.25), flat("fabric_red", 2))
    m.box("band", (6.9, 12, 6.9), (9.1, 13, 9.1), flat("fabric_red", 2))
    m.box("flag", (9, 15, 7.75), (15, 19, 8.25), flat("fabric_red", 2, decal=_flag))
    return tool(m)


SEALS = {"farm": ("leaf", 2, ("corn", 3)), "fish": ("sapphire", 2, ("car_white", 3)), "mine": ("copper", 2, ("steel", 4))}


def _seal_mark(job, mark):
    """Decal: the seal's emblem: a sprout (farm), a fish (fish), a pickaxe (mine), on its north face."""
    def decal(c):
        if c.face != "north":
            return None
        x, y = c.p[0] - 8, c.p[1] - 7
        if job == "farm" and ((abs(x) < 0.4 and -1.6 < y < 1.2) or (0.3 < x < 1.4 and 0.2 < y < 1.0) or (-1.4 < x < -0.3 and -0.4 < y < 0.4)):
            return mark
        if job == "fish" and ((abs(y) < 0.5 and -1.4 < x < 0.9) or (0.9 <= x < 1.6 and abs(y) < 1.0 - (x - 0.9))):
            return mark
        if job == "mine" and ((abs(x + y) < 0.45 and -1.4 < x < 1.4) or (abs(x - y - 1.3) < 0.45 and 0 < x < 1.6)):
            return mark
        return None
    return decal


def hand_contract(job):
    ramp, step, mark = SEALS[job]
    m = BModel(f"hand_contract_{job}", floor=None)
    paper, paper_d = Paint("paper", 2, noise=0.02), Paint("paper", 1, noise=0.02)
    disc(m, "roll", (6.5, 8), 5, 1.5, 14.5, paper, axis="x", steps=2)
    m.box("edge", (1.5, 4, 9.25), (14.5, 4.5, 10.5), paper_d)
    for x0 in (0.5, 14.5):
        disc(m, "end", (6.5, 8), 6, x0, x0 + 1, Paint("wood_dark", 2, "grain", axis="x"), axis="x", steps=2)
    m.box("ribbon", (7, 3.8, 5.3), (9, 9.2, 10.7), flat(ramp, step))
    m.box("seal", (6.25, 5.25, 4.5), (9.75, 8.75, 5.3), Paint("vermilion", 1, noise=0, decal=_seal_mark(job, mark)))
    m.box("tail", (7.25, 2, 5.4), (8, 3.8, 5.9), flat(ramp, step))
    m.box("tail", (8.25, 2.4, 5.4), (9, 3.8, 5.9), flat(ramp, step))
    return fit_gui(m, rot=(20, -30, 0), fill=1.0, extra={
        "thirdperson_righthand": {"rotation": [0, 90, -20], "translation": [0, 1.5, 0.5], "scale": [0.55] * 3},
        "firstperson_righthand": {"rotation": [0, -70, 10], "translation": [1.5, 3, 0], "scale": [0.5] * 3},
        "firstperson_lefthand": {"rotation": [0, 70, -10], "translation": [1.5, 3, 0], "scale": [0.5] * 3}})


ALL = {
    "hand_dorm": hand_dorm,
    "hand_dorm_lit": lambda: hand_dorm(True),
    "hand_hat_straw": hand_hat_straw,
    "hand_hat_bucket": hand_hat_bucket,
    "hand_hat_hard": hand_hat_hard,
    "hand_homi": hand_homi,
    "hand_rod": hand_rod,
    "hand_pick": hand_pick,
    "hand_ore_sack": hand_ore_sack,
    "hand_basket": hand_basket,
    "hand_pail": hand_pail,
    "hand_lantern": hand_lantern,
    "hand_chair": hand_chair,
    "hand_icebox": hand_icebox,
    "hand_rod_stand": hand_rod_stand,
    "hand_bobber": hand_bobber,
    "hand_stake": hand_stake,
}
ALL.update({f"hand_contract_{j}": (lambda j=j: hand_contract(j)) for j in SEALS})
