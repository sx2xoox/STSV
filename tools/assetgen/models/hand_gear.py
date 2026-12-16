"""
일꾼 2차 (economy hands.yml, items/hands.yml): the 일꾼 숙소, the things a worker wears and holds, the fisher's camp at the water,
the 범위 말뚝 and the three 계약서. Baked models (stsv_assets/bake.py) with the conventions of models/hands.py: 16 px a block,
front = north (z 0), y 0 the floor, model +x is the viewer's LEFT.

    hand_dorm            일꾼 숙소 6x6x5 (EM: three times the old 2x2 cabin, open so the resting workers show): an open-fronted
                         log bunkhouse, three bunks along the back wall, see hand_dorm() and DORM_BEDS (drawn at full size,
                         baked shrunk by 3; the item shows it at scale 3)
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
    hand_line            the fishing line: one thin strand a block long, its middle on the model's centre (HandShow
                         stretches and turns one per piece of the sagging line, rod tip to float)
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


# the 숙소 (6x6x5, drawn at its size, baked shrunk by 3: furniture scale 3, cells x / z -2..3, y 0..4): where each job's
# bed lies (drawn px, front = north): HandShow lays a resting worker on it, feet at the foot end, head at the pillow
DORM_SCALE = 3
DORM_BEDS = {"mine": (21, 51, 85), "fish": (48, 51, 85), "farm": (75, 51, 85)}   # job: (centre x, foot z, head z)
DORM_MATTRESS = 19                                                              # its top (y)
_DU, _DW = -32, -32                                                             # local (0..96) -> drawn x / z


def _logs_big(c):
    """The 숙소's log walls: logs 9 high from y 7 (a dark line under, the body, a light top where the round turns up),
    a darker log here and there, a knot now and then; the ends of a wall show end grain rings."""
    R = "mx_log"
    if c.face in ("up", "down"):
        return (R, 2)
    k, r = divmod(c.i[1] - 7, 9)
    col = c.i[0] if c.face in ("north", "south") else c.i[2]
    dark = h3(k, 0, "nsew".index(c.face[0]), 21) < 0.2
    if 3 <= r <= 5 and h3(col // 2, k, c.face == "north", 22) < 0.02:
        return (R, 0)
    return (R, (0, 1, 1, 1, 1, 1, 1, 2, 2)[r] if dark else (0, 1, 2, 2, 2, 2, 2, 3, 3)[r])


def _deck(c):
    """The floor: boards 6 wide running front to back, a dark joint, every other board a shade apart."""
    R = "mx_board"
    if c.face != "up":
        return ("mx_trim", 1)
    b, pos = divmod(c.i[0] + 64, 6)
    if pos == 0:
        return (R, 0)
    # board ends: a joint across every 30, staggered board to board, two nails beside it
    end = (c.i[2] + 64 + 11 * (b % 3)) % 30
    if end == 0:
        return (R, 0)
    if end == 1 and pos in (2, 4):
        return ("mx_iron", 1)
    return (R, 1 if h3(b, 0, 0, 81) < 0.55 else 2)


def _post(c):
    return ("mx_trim", 2 if c.face == "up" else 0 if c.face == "down" else 1)


def _gable_boards(c):
    """Gable boards standing upright, 5 wide, a dark joint, every other one a shade apart."""
    R = "mx_board"
    if c.face not in ("north", "south"):
        return (R, 1)
    b, pos = divmod(c.i[0] + 64, 5)
    if pos == 0:
        return (R, 0)
    return (R, 1 if h3(b, 1, 0, 82) < 0.5 else 2)


def _lining(c):
    """The board lining under a roof slope: from below boards running front to back (a joint every 6 along the slope),
    on the gable ends three boards along the slope (a dark joint between), its edges trim."""
    R = "mx_board"
    if c.face == "down":
        return (R, 0) if c.i[0] % 6 == 0 else (R, 1)
    if c.face in ("north", "south"):
        return (R, 0) if int(c.p[1] - c.lo[1]) % 3 == 0 else (R, 2 if h3(int(c.p[1] - c.lo[1]) // 3, 0, 0, 84) < 0.5 else 1)
    return ("mx_trim", 1)


def _blanket(ramp):
    """A blanket: the job's colour, two stripes across near its top edge."""
    def fn(c):
        if c.face == "down":
            return (ramp, 0)
        if c.face == "up" and c.i[2] % 34 in (14, 16):
            return ("mx_white", 1)
        return (ramp, 2 if c.face == "up" else 1)
    return fn


def _stones_big(c):
    """The chimney: big fieldstones in courses, joints staggered, a stone its own tone."""
    R = "mx_fstone"
    if c.face in ("up", "down"):
        return (R, 2)
    u = c.i[0] if c.face in ("north", "south") else c.i[2]
    row, pos = divmod(c.i[1], 6)
    if pos == 0:
        return (R, 0)
    k, kp = divmod(u + (4 if row % 2 else 0) + 64, 8)
    if kp == 0:
        return (R, 0)
    return (R, (1, 2, 2, 3)[math.floor(h3(k, row, 0, 83) * 4)])


def _chest(c):
    """A bunk's chest: boards with a dark joint every 4 texels, a lid line 2 from the top, two iron bands, a hasp."""
    R = "mx_board"
    if c.face == "up":
        return ("mx_iron", 1) if abs(c.p[0] - (c.lo[0] + c.hi[0]) / 2) > (c.hi[0] - c.lo[0]) / 2 - 3 and \
            abs(c.p[0] - (c.lo[0] + c.hi[0]) / 2) < (c.hi[0] - c.lo[0]) / 2 - 1.5 else (R, 2)
    if c.face == "down":
        return (R, 0)
    y = c.p[1] - c.lo[1]
    u = c.p[0] if c.face in ("north", "south") else c.p[2]
    lo, hi = (c.lo[0], c.hi[0]) if c.face in ("north", "south") else (c.lo[2], c.hi[2])
    if hi - lo > 10 and (lo + 1.5 <= u < lo + 3 or hi - 3 <= u < hi - 1.5):
        return ("mx_iron", 1)
    if c.face == "north" and abs(u - (lo + hi) / 2) < 1 and 3.5 <= y < 6:
        return ("mx_iron", 2)
    if 5.5 <= y < 6.5:
        return (R, 0)
    return (R, 0) if int(y) % 4 == 3 else (R, 1)


def _rug(c):
    """A woven rug: a red field, a cream border, three cream bands across."""
    if c.face != "up":
        return ("mx_red", 0)
    du, dw = min(c.p[0] - c.lo[0], c.hi[0] - c.p[0]), min(c.p[2] - c.lo[2], c.hi[2] - c.p[2])
    if min(du, dw) < 1.5:
        return ("mx_white", 1)
    if min(du, dw) < 2.5:
        return ("mx_red", 0)
    k = int(c.p[2] - c.lo[2])
    if k % 8 in (4, 5):
        return ("mx_white", 1)
    return ("mx_red", 1)


def _barrel_staves(c):
    """A rain barrel: staves 3 texels with a dark joint, two iron hoops, water on top."""
    if c.face == "up":
        return ("mx_water", 1)
    if c.face == "down":
        return ("mx_board", 0)
    y = c.p[1] - c.lo[1]
    if 2 <= y < 3 or c.hi[1] - c.p[1] < 3 and c.hi[1] - c.p[1] >= 2:
        return ("mx_iron", 1)
    u = c.i[0] if c.face in ("north", "south") else c.i[2]
    return ("mx_board", 0) if u % 3 == 0 else ("mx_board", 1)


def _crate(c):
    """A plank crate: a frame 1.5 wide round each face, boards inside with a dark joint every 3."""
    R = "mx_board"
    if c.face == "down":
        return (R, 0)
    if c.face == "up":
        a, b = (c.p[0] - c.lo[0], c.hi[0] - c.p[0]), (c.p[2] - c.lo[2], c.hi[2] - c.p[2])
    elif c.face in ("north", "south"):
        a, b = (c.p[0] - c.lo[0], c.hi[0] - c.p[0]), (c.p[1] - c.lo[1], c.hi[1] - c.p[1])
    else:
        a, b = (c.p[2] - c.lo[2], c.hi[2] - c.p[2]), (c.p[1] - c.lo[1], c.hi[1] - c.p[1])
    if min(a + b) < 1.5:
        return (R, 2)
    return (R, 0) if int(b[0]) % 3 == 0 else (R, 1)


def hand_dorm():
    """일꾼 숙소 6x6: an open-fronted log bunkhouse on a fieldstone footing. The front is open under a beam on two
    corner posts (a porch deep enough for a table), the side walls waist-high logs with the posts carrying the roof
    above them, so the three bunks along the back wall can be seen from outside; a shingle roof at 22.5 degrees with
    plank gables and a lit round window in the front one, an outside stone chimney on the right, a lantern under the
    ridge and one on the front post, firewood stacked on the left. Each bunk: a dark frame with a head- and footboard,
    a straw mattress, a white pillow, a blanket of its job's colour (farm green, fish blue, mine copper), its job's
    tool on a peg rail just over the headboard (pickaxe, rod and reel, hoe) and a banded chest at its
    foot. Knee braces under the front beam, a low rail either side of the step, a red rug on the boards (board ends
    nailed), a rain barrel and two crates on the porch, a flower box on each side wall (EM 3.203.0: more detail at
    the 6x6 size)."""
    m = BModel("hand_dorm", floor=0, scale=DORM_SCALE)
    A = lambda ramp, base, fn, **kw: Paint(ramp, base, albedo=fn, **kw)

    def B(name, lo, hi, paint, rotation=None):
        lo = (lo[0] + _DU, lo[1], lo[2] + _DW)
        hi = (hi[0] + _DU, hi[1], hi[2] + _DW)
        if rotation:
            ax, ang, o = rotation
            rotation = (ax, ang, (o[0] + _DU, o[1], o[2] + _DW))
        m.box(name, lo, hi, paint, rotation=rotation)

    stone, wood, post = A("mx_fstone", 2, _fieldstone), A("mx_log", 2, _logs_big), A("mx_trim", 1, _post)
    m.group("footing")
    B("footing", (1, 0, 2), (95, 5, 95), stone)
    B("step", (34, 0, -4), (62, 2.5, 2), A("mx_fstone", 2, _step))
    B("deck", (3, 5, 4), (93, 7, 93), A("mx_board", 1, _deck))

    m.group("walls")
    B("back_wall", (4, 7, 87), (92, 52, 93), wood)
    B("side_wall", (4, 7, 36), (10, 27, 87), wood)
    B("side_wall", (86, 7, 36), (92, 27, 87), wood)
    for u in (4, 86):
        for w in (6, 34, 60):
            B("post", (u, 7, w), (u + 6, 52, w + 6), post)
        B("plate", (u - 0.5, 52, 5), (u + 6.5, 57, 93.5), A("mx_trim", 1, _trim(2, 1, 0)))
    B("beam", (10, 46, 6), (86, 52, 12), A("mx_trim", 1, _trim(2, 1, 0)))

    m.group("roof")
    # two slabs a side from the ridge (u 48, y 76) to the eaves past the plates, 22.5 degrees, eaves over front and back
    t = math.tan(math.radians(22.5))
    run, ridge = 50.0, 76.0
    slope = run / math.cos(math.radians(22.5))
    for side in (1, -1):
        for (s0, s1) in ((0.0, 30.0), (30.0, slope)):
            sm = (s0 + s1) / 2
            cu = 48 + side * sm * math.cos(math.radians(22.5))
            cy = ridge - sm * math.sin(math.radians(22.5))
            half = (s1 - s0) / 2
            B("roof", (cu - half - 0.02, cy - 3, -5), (cu + half + 0.02, cy, 99),
              A("mx_shingle", 1, _shingles(s0 - 0.02, side)), rotation=("z", -22.5 * side, (cu, cy, 47)))
    B("ridge", (45, 74, -6), (51, 78, 100), A("mx_shingle", 1, _ridge))
    # the gables: a band of upright planks over the beam, front and back; above it, under each slope, a board lining
    # from the plates up to the ridge and from the front gable to the back one, its boards along the slope: from the
    # front and the back it closes the gable right up to the roof (planks in steps left a stair of gaps under it, EM
    # 3.203.0), from inside it is the ceiling. Two pieces a side: a thin one from the eaves, a deep one by the ridge
    # (a thin one there would leave a gap over the planks, a deep one at the eaves would hang below the beam); the deep
    # one sits a little further in, so where they meet the thin one is in front and nothing flickers; the deep ones stop
    # short of the ridge, where the king post covers their ends
    for (w0, w1) in ((6, 9), (87, 90)):
        B("gable", (8, 52, w0), (88, 57, w1), A("mx_board", 1, _gable_boards))
    cs, sn = math.cos(math.radians(22.5)), math.sin(math.radians(22.5))
    s_a, s_end = 15.0 / cs, 40.0 / cs                          # u 33 / 63, u 8 / 88
    for side in (1, -1):
        for (s0, s1, deep, w0, w1) in ((s_a, s_end, 9, 6.25, 89.75), (3.0, s_a + 3, 14.6, 6.5, 89.5)):
            sm = (s0 + s1) / 2
            cu, cy = 48 + side * sm * cs, ridge - sm * sn
            half = (s1 - s0) / 2
            B("lining", (cu - half, cy - 3 - deep, w0), (cu + half, cy - 3, w1), A("mx_board", 1, _lining),
              rotation=("z", -22.5 * side, (cu, cy, 48)))
    # a king post up the middle of each gable to the ridge: where the two deep pieces meet under the ridge it is in front
    for (w0, w1) in ((5.75, 9), (87, 90.25)):
        B("king_post", (44, 57, w0), (52, 74, w1), A("mx_trim", 1, _trim(2, 1, 0)))
    B("attic", (44, 59, 5.5), (52, 66, 6), A("mx_lamp", 1, lambda c: ("mx_lamp", 1 if c.face in ("north", "south") else 3), glow=True))

    m.group("chimney")
    B("chimney", (-6, 0, 62), (2, 77, 74), A("mx_fstone", 2, _stones_big))
    B("chimney_cap", (-7, 77, 61), (3, 79, 75), A("mx_fstone", 2, lambda c: ("mx_ember", 0) if c.face == "up" and -5 < c.p[0] - _DU < 1 and 63 < c.p[2] - _DW < 73 else ("mx_fstone", 3 if c.face == "up" else 2)))

    m.group("bunks")
    colours = {"farm": "mx_leaf", "fish": "mx_blue", "mine": "mx_copper"}
    for job, (cu, foot, head) in DORM_BEDS.items():
        u0, u1 = cu - 9, cu + 9
        frame = A("mx_trim", 1, _trim(2, 1, 0))
        B("bed", (u0, 7, foot), (u1, 15, head), frame)
        B("headboard", (u0, 7, head), (u1, 27, head + 2), frame)
        B("footboard", (u0, 7, foot - 2), (u1, 20, foot), frame)
        B("mattress", (u0 + 1, 15, foot + 1), (u1 - 1, DORM_MATTRESS, head), A("mx_straw", 1, lambda c: ("mx_straw", 2 if c.face == "up" else 1)))
        B("blanket", (u0 + 0.5, DORM_MATTRESS, foot + 0.5), (u1 - 0.5, DORM_MATTRESS + 1, head - 12), A(colours[job], 2, _blanket(colours[job])))
        B("pillow", (u0 + 3, DORM_MATTRESS, head - 9), (u1 - 3, DORM_MATTRESS + 3, head - 1), A("mx_white", 1, lambda c: ("mx_white", 2 if c.face == "up" else 1)))

    m.group("lights")
    B("chain", (47.5, 50, 46.5), (48.5, 74, 47.5), A("mx_iron", 1, lambda c: ("mx_iron", 2)))
    B("lantern_cap", (44.5, 49, 43.5), (51.5, 50.5, 50.5), A("mx_iron", 1, lambda c: ("mx_iron", 3 if c.face == "up" else 1)))
    B("lantern", (45, 42, 44), (51, 49, 50), A("mx_lamp", 1, lambda c: ("mx_lamp", 2 if c.face in ("north", "south", "east", "west") else 1), glow=True))
    B("porch_lamp_arm", (10, 40, 8), (15, 41, 10), A("mx_iron", 1, lambda c: ("mx_iron", 2)))
    B("porch_lamp", (12, 33, 7), (17, 40, 11), A("mx_lamp", 1, lambda c: ("mx_lamp", 2 if c.face in ("north", "south", "east", "west") else 1), glow=True))

    m.group("porch")
    B("table", (16, 17, 16), (32, 19, 28), A("mx_board", 1, lambda c: ("mx_board", 2 if c.face == "up" else 0)))
    B("table_leg", (22, 7, 20), (26, 17, 24), post)
    B("bench", (36, 7, 18), (40, 13, 27), A("mx_board", 1, lambda c: ("mx_board", 2 if c.face == "up" else 0)))

    m.group("braces")
    brace = A("mx_trim", 1, _trim(2, 1, 0))
    B("brace", (8.5, 40, 7.5), (19.5, 43, 10.5), brace, rotation=("z", 45, (14, 41.5, 9)))
    B("brace", (76.5, 40, 7.5), (87.5, 43, 10.5), brace, rotation=("z", -45, (82, 41.5, 9)))

    m.group("rail")
    for (u0, u1) in ((10, 34), (62, 86)):
        B("rail", (u0, 16, 6.5), (u1, 18.5, 9.5), A("mx_trim", 1, _trim(2, 1, 0)))
        B("baluster", ((u0 + u1) / 2 - 1.5, 7, 7), ((u0 + u1) / 2 + 1.5, 16, 9), post)

    m.group("tools")
    steel = A("mx_steel", 3, lambda c: ("mx_steel", 4 if c.face == "up" else 3))
    handle = A("mx_board", 1, lambda c: ("mx_board", 2 if c.face == "up" else 1))
    B("peg_rail", (8, 31, 86), (88, 33, 87), A("mx_trim", 1, _trim(2, 1, 0)))
    # the 채광's pickaxe, the 낚시's rod with its reel, the 농사's hoe, each over its own bunk
    cu = DORM_BEDS["mine"][0]
    B("pick_handle", (cu - 0.6, 27, 85.4), (cu + 0.6, 38, 86.4), handle)
    B("pick_head", (cu - 6.5, 36, 85.2), (cu + 6.5, 38.3, 86.6), steel)
    B("pick_tip", (cu - 7.5, 34, 85.3), (cu - 5.5, 36, 86.5), steel)
    B("pick_tip", (cu + 5.5, 34, 85.3), (cu + 7.5, 36, 86.5), steel)
    cu = DORM_BEDS["fish"][0]
    B("rod", (cu - 12, 33, 85.6), (cu + 12, 34, 86.4), handle, rotation=("z", -22.5, (cu, 33.5, 86)))
    B("reel", (cu - 7, 27.5, 85), (cu - 3.5, 31, 86.6), steel)
    cu = DORM_BEDS["farm"][0]
    B("hoe_handle", (cu - 0.6, 27, 85.4), (cu + 0.6, 38, 86.4), handle)
    B("hoe_blade", (cu - 0.6, 34.5, 85.2), (cu + 6, 38.3, 86.6), steel)

    m.group("chests")
    for job, (cu, foot, head) in DORM_BEDS.items():
        B("chest", (cu - 7, 7, 40), (cu + 7, 15, 48), A("mx_board", 1, _chest))

    m.group("rug")
    B("rug", (30, 7, 24), (66, 7.3, 38), A("mx_red", 1, _rug))

    m.group("porch_things")
    disc(m, "barrel", ((80 + _DU), (20 + _DW)), 9, 7, 20, A("mx_board", 1, _barrel_staves), steps=2)
    B("crate", (63, 7, 14), (73, 15, 24), A("mx_board", 1, _crate))
    B("crate", (64.5, 15, 15.5), (71.5, 21, 22.5), A("mx_board", 1, _crate))
    for (u0, u1) in ((-1.5, 4), (92, 97.5)):
        B("flower_box", (u0, 22, 42), (u1, 26, 58), A("mx_trim", 1, _trim(1, 1, 0)))
        B("flowers", (u0 + 0.5, 26, 42.5), (u1 - 0.5, 29, 57.5), A("mx_leaf", 1, _flower_box(((u0 + 1, 2), (u0 + 3, 4)))))

    m.group("firewood")
    B("log", (92.2, 5, 44), (98, 17, 76), A("mx_log", 2, _firewood))
    B("log", (92.2, 17, 48), (98, 22, 72), A("mx_log", 2, _firewood))

    # inventory look: the whole house turned like a block, filling the slot
    lo, hi = (-38, 0, -38), (66, 80, 68)
    lo_m, hi_m = m.to_model(lo), m.to_model(hi)
    return fit_gui_box(m, lo_m, hi_m)


def fit_gui_box(m, lo, hi, rot=(30, 225, 0), fill=0.95):
    """fit_gui for a model whose bounds are given (model units): the inventory look fills the slot; the item's ground
    / hand looks small."""
    big = max(hi[i] - lo[i] for i in range(3)) / 16
    sc = round(min(fill / big, 3.0), 3)
    off = [(lo[i] + hi[i]) / 2 - 8 for i in range(3)]
    r = presets._rot_xyz(list(rot))
    t = [round(-sum(r[i][j] * off[j] * sc for j in range(3)), 3) for i in range(3)]
    m.display = presets.furniture(gui_scale=sc, gui_translation=tuple(t))
    m.display["gui"] = {"rotation": list(rot), "translation": t, "scale": [sc] * 3}
    for ctx in ("thirdperson_righthand", "firstperson_righthand", "firstperson_lefthand", "ground"):
        m.display[ctx] = dict(m.display[ctx])
        m.display[ctx]["scale"] = [round(v / big, 3) for v in m.display[ctx]["scale"]]
    return m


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


# ---- colour-only helpers (stsv_assets/matter.py, EM 2026-12-16): no noise, no rims, few steps ----

def M(ramp, base, fn=None, **kw):
    """A colour-only paint: fn(c) -> (ramp, step), or None for (ramp, base)."""
    return Paint(ramp, base, albedo=fn or (lambda c: None), **kw)


def tones(ramp, up, side, down=None):
    """One colour per plane: the up faces, the sides, the under faces (a step darker by default)."""
    down = max(0, side - 1) if down is None else down
    return lambda c: (ramp, up if c.face == "up" else down if c.face == "down" else side)


def T(ramp, up, side, down=None, **kw):
    return M(ramp, side, tones(ramp, up, side, down), **kw)


def _canvas_crown(c):
    """The 벙거지's crown: one colour, a stitched seam round it, the top a step lighter."""
    if c.face == "up":
        return ("mx_canvas", 3)
    if c.face == "down":
        return ("mx_canvas", 1)
    return ("mx_canvas", 1 if c.i[1] == 16 else 2)


def _canvas_brim(c):
    """The brim: its top one colour with the rows of stitching that stiffen it (two rings), the underside darker."""
    if c.face == "down":
        return ("mx_canvas", 0)
    if c.face == "up":
        r = math.hypot(c.p[0] - 8, c.p[2] - 8)
        return ("mx_canvas", 1 if abs(r - 8.0) < 0.5 else 2)
    return ("mx_canvas", 1)


def hand_hat_bucket():
    """벙거지: a soft khaki crown with a seam round it and a rounded top, a green band, a drooping stitched brim,
    two vent eyelets, a fly pinned to the band."""
    m = BModel("hand_hat_bucket", floor=None)
    m.group("hat")
    cyl(m, "crown", (8, 8), 13, 13.75, 18, M("mx_canvas", 2, _canvas_crown))
    cyl(m, "top", (8, 8), 10, 18, 18.75, M("mx_canvas", 3, _canvas_crown))
    cyl(m, "band", (8, 8), 14, 12.5, 13.75, T("mx_camp", 2, 1))
    cyl(m, "brim", (8, 8), 20, 11.75, 12.5, M("mx_canvas", 2, _canvas_brim))
    cyl(m, "brim_edge", (8, 8), 22.5, 11, 11.75, T("mx_canvas", 1, 1, 0))
    # vent eyelets on both sides of the crown
    for x0 in (1.25, 14.5):
        m.box("eyelet", (x0, 16, 7.5), (x0 + 0.25, 17, 8.5), T("mx_tin", 3, 3))
    m.group("fly")
    m.box("fly", (14.6, 14, 6.5), (15.3, 15.5, 8), T("mx_carrot", 1, 1))
    m.box("fly_tail", (14.6, 13.25, 7.75), (15.1, 14.25, 9), T("mx_blue", 2, 2))
    return hat(m, gui_y=-1.0, gui_scale=0.5)


def _lens(c):
    if c.face != "north":
        return ("mx_lamp", 1)
    return ("mx_lamp", 2 if abs(c.p[0] - 8) < 1 and abs(c.p[1] - 15.4) < 0.75 else 1)


def hand_hat_hard():
    """안전모: a safety-yellow shell that rounds to the top, a ridge front to back, a peak, an elastic strap holding a
    lamp lit on its front, its cable clipped at the back."""
    m = BModel("hand_hat_hard", floor=None)
    m.group("shell")
    cyl(m, "rim", (8, 8), 16, 12.2, 12.8, T("mx_yellow", 1, 1, 0))
    cyl(m, "dome", (8, 8), 14, 12.8, 17, T("mx_yellow", 2, 1))
    cyl(m, "dome", (8, 8), 12, 17, 18.5, T("mx_yellow", 2, 1))
    cyl(m, "dome", (8, 8), 8, 18.5, 19.25, T("mx_yellow", 3, 2))
    m.box("ridge", (7.25, 17, 2.5), (8.75, 19.75, 13.5), T("mx_yellow", 3, 2))
    m.box("peak", (3, 12.2, -1.25), (13, 12.9, 1), T("mx_yellow", 2, 1, 0))
    m.group("lamp")
    cyl(m, "strap", (8, 8), 14.5, 13.6, 14.4, T("mx_rubber", 1, 1))
    m.box("housing", (5.75, 13.75, -0.25), (10.25, 17, 1.25), T("mx_rubber", 2, 1))
    m.box("bezel", (6, 14, -0.5), (10, 16.75, -0.25), T("mx_tin", 3, 2))
    m.box("lens", (6.5, 14.5, -0.75), (9.5, 16.25, -0.5), M("mx_lamp", 1, _lens, glow=True))
    m.box("cable", (7.5, 13, 14.4), (8.5, 15.25, 15.4), T("mx_rubber", 1, 1))
    return hat(m, gui_y=-1.5, gui_scale=0.5)


# ================================================================================================
# 도구 (main hand)
# ================================================================================================

def _blade(c):
    """Forged blade: the faces blued steel, the bottom row of each step (the cutting edge, bright where the soil
    wears it) polished."""
    if c.face in ("north", "south"):
        return ("mx_polish", 2) if c.v == c.nv - 1 else ("mx_steel", 3)
    if c.face == "down":
        return ("mx_polish", 2)
    return ("mx_steel", 2)


def hand_homi():
    m = BModel("hand_homi", floor=None)
    forged = M("mx_steel", 2, X.steel(seed=3))
    m.box("handle", (7, -3, 7), (9, 6, 9), M("mx_ash", 2, X.wood("mx_ash", seed=4)))
    m.box("ferrule", (6.75, 6, 6.75), (9.25, 7, 9.25), T("mx_iron", 4, 3))
    m.box("neck", (7.5, 7, 7.5), (8.5, 12, 8.5), forged)
    m.box("bend", (7.5, 11, 4.5), (8.5, 12, 8.5), forged)
    m.box("neck_down", (7.5, 9.5, 3.5), (8.5, 12, 4.5), forged)
    # the blade: a pointed spade hanging from the bend, its face to the front
    blade = M("mx_steel", 3, _blade)
    m.box("blade", (5, 8, 2.75), (11, 10, 3.75), blade)
    m.box("blade", (6, 6.25, 2.75), (10, 8, 3.75), blade)
    m.box("blade", (7, 4.75, 2.75), (9, 6.25, 3.75), blade)
    m.box("edge", (7.5, 4, 2.75), (8.5, 4.75, 3.75), T("mx_polish", 3, 2, 3))
    return tool(m)


def _rod(m, rot=None, y0=-4, top=31):
    """The rod (hand_rod and the one lying on the rod stand): rubber butt, cork grip, a tin reel seat, a reel with a
    gold spool, an indigo blank with gold thread wraps under its guides, a red tip."""
    k = dict(rotation=rot) if rot else {}
    d = y0 + 4
    m.box("butt", (7.25, -4 + d, 7.25), (8.75, -3 + d, 8.75), T("mx_rubber", 2, 1), **k)
    m.box("grip", (7.3, -3 + d, 7.3), (8.7, 4 + d, 8.7), T("mx_cork", 2, 1), **k)
    m.box("seat", (7.4, 4 + d, 7.4), (8.6, 6 + d, 8.6), T("mx_tin", 3, 2), **k)
    m.box("reel_foot", (8.6, 4.5 + d, 7.6), (9.5, 5.5 + d, 8.4), T("mx_tin", 3, 2), **k)
    m.box("reel", (9.5, 3.75 + d, 6.75), (11.5, 6.25 + d, 9.25), T("mx_rubber", 2, 1), **k)
    m.box("spool", (11.5, 4.25 + d, 7.25), (12.25, 5.75 + d, 8.75), M("mx_gold", 2, X.gold(seed=5, axis=1)), **k)
    m.box("crank", (9.75, 6.25 + d, 7.75), (10.5, 7.5 + d, 8.25), T("mx_tin", 3, 2), **k)
    m.box("knob", (9.6, 7.5 + d, 7.6), (10.65, 8.25 + d, 8.4), T("mx_rubber", 2, 1), **k)
    m.box("blank", (7.6, 6 + d, 7.6), (8.4, 22 + d, 8.4), T("mx_blank", 2, 1), **k)
    end = min(31 + d, top)
    m.box("blank", (7.7, 22 + d, 7.7), (8.3, end, 8.3), T("mx_blank", 3, 2), **k)
    m.box("tip", (7.75, end, 7.75), (8.25, end + 1, 8.25), T("mx_red", 1, 1), **k)
    for y in (12, 19, 25):
        m.box("wrap", (7.5, y - 0.25 + d, 7.5), (8.5, y + 0.85 + d, 8.5), T("mx_gold", 3, 2), **k)
        m.box("guide", (8.5, y + d, 7.7), (9.2, y + 0.6 + d, 8.3), T("mx_tin", 4, 3), **k)


def hand_rod():
    m = BModel("hand_rod", floor=None)
    _rod(m)
    return tool(m, base=presets.HANDHELD_ROD)


def _pick_point(c):
    """The pickaxe's points: blued sides, the tips (their under faces) worn bright."""
    if c.face == "down":
        return ("mx_polish", 3)
    if c.face == "up":
        return ("mx_steel", 4)
    return ("mx_steel", 3)


def hand_pick():
    m = BModel("hand_pick", floor=None)
    m.box("handle", (7.1, -3, 7.1), (8.9, 19, 8.9), M("mx_ash", 2, X.wood("mx_ash", seed=6)))
    m.box("wrap", (6.9, -1, 6.9), (9.1, 3, 9.1), M("mx_leather", 2, X.wrap(seed=2)))
    forged = M("mx_steel", 2, X.steel(seed=8))
    m.box("eye", (6.5, 17.5, 6.5), (9.5, 21.5, 9.5), forged)
    m.box("wedge", (7.25, 21.5, 7.5), (8.75, 21.75, 8.5), T("mx_iron", 4, 3))
    for side in (1, -1):
        def span(a, b):
            return (8 + side * a, 8 + side * b) if side > 0 else (8 + side * b, 8 + side * a)
        x0, x1 = span(1.5, 6)
        m.box("arm", (x0, 18.25, 7), (x1, 21, 9), forged)
        x0, x1 = span(6, 9)
        m.box("arm", (x0, 17, 7.1), (x1, 20, 8.9), forged)
        x0, x1 = span(9, 11.5)
        m.box("point", (x0, 15.25, 7.25), (x1, 18.5, 8.75), M("mx_steel", 3, _pick_point))
    return tool(m)


def _burlap(c):
    """Burlap: one colour, its top planes a step lighter, the bottom darker; a sewn patch on the front."""
    if c.face == "down":
        return ("mx_burlap", 0)
    if c.face == "up":
        return ("mx_burlap", 3)
    return ("mx_burlap", 2)


def _patch(c):
    """The patch: a lighter square of new cloth sewn over a tear."""
    if c.face != "north":
        return ("mx_burlap", 2)
    return ("mx_burlap", 3)


def _gathered(c):
    """The gathered neck: the folds of the cloth drawn in, a light and a shade column in turn."""
    if c.face in ("up", "down"):
        return ("mx_burlap", 2)
    return ("mx_burlap", 3 if c.u % 2 == 0 else 2)


def hand_ore_sack():
    """광석 자루: a full burlap sack, round and heavy, a sewn patch on the front, gathered and tied with a cord at
    the neck, its open mouth above the cord showing coal, copper and a diamond."""
    m = BModel("hand_ore_sack", floor=None)
    sack = M("mx_burlap", 2, _burlap)
    m.group("sack")
    cyl(m, "bottom", (8, 8), 10, 0, 0.75, sack)
    cyl(m, "body", (8, 8), 13, 0.75, 9.5, sack)
    cyl(m, "belly", (8, 8), 11.5, 9.5, 11.5, sack)
    cyl(m, "shoulder", (8, 8), 8.5, 11.5, 13.25, sack)
    m.box("patch", (8.5, 3, 1.25), (12, 6.5, 1.6), M("mx_burlap", 3, _patch))
    m.box("neck", (6, 13.25, 6.5), (10, 15.5, 9.5), M("mx_burlap", 2, _gathered))
    m.box("cord", (5.5, 14.5, 6), (10.5, 15.5, 10), T("mx_leather", 2, 1))
    m.box("cord_end", (9.5, 12.5, 5.6), (10.25, 14.5, 6.1), T("mx_leather", 2, 1))
    m.group("mouth")
    # the cloth flaring out over the cord, the ore inside
    mouth = M("mx_burlap", 2, _gathered)
    m.box("mouth", (5.25, 15.5, 5.75), (10.75, 17.75, 6.5), mouth)
    m.box("mouth", (5.25, 15.5, 9.5), (10.75, 17.75, 10.25), mouth)
    m.box("mouth", (5.25, 15.5, 6.5), (6, 17.75, 9.5), mouth)
    m.box("mouth", (10, 15.5, 6.5), (10.75, 17.75, 9.5), mouth)
    m.box("ore", (6, 15.5, 6.5), (10, 17, 9.5), T("mx_rubber", 1, 0))
    m.box("ore", (6.25, 17, 6.75), (8.25, 18.25, 8.5), T("mx_copper", 2, 1))
    m.box("ore", (8.5, 17, 7.5), (9.75, 18.5, 9), M("mx_teal", 2, X.gem(seed=4, ramp="mx_teal", foot=False, crystal=True)))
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


def _paint_can(c):
    """The pail: clean tinplate, a blue label round its middle with one white stripe."""
    if c.face == "up":
        return ("mx_tin", 3)
    if c.face == "down":
        return ("mx_tin", 1)
    y = c.p[1]
    if 4.5 <= y < 9.5:
        return ("mx_white", 1) if 6.5 <= y < 7.5 else ("mx_blue", 1)
    return ("mx_tin", 2)


def hand_pail():
    """어망 통: a round tin pail like a paint can (a rolled foot and rim), a blue label round it, water inside with a
    fish's tail out of it, a wire handle with a wooden grip."""
    m = BModel("hand_pail", floor=None)
    m.group("can")
    cyl(m, "foot", (8, 8), 12.5, 0, 0.75, T("mx_tin", 3, 1, 1))
    cyl(m, "can", (8, 8), 12, 0.75, 13.5, M("mx_tin", 2, _paint_can))
    cyl(m, "rim", (8, 8), 12.5, 13.5, 14.25, T("mx_tin", 4, 3))
    cyl(m, "water", (8, 8), 10, 14.25, 14.5, T("mx_water", 1, 1))
    m.box("tail", (7, 14.5, 7.5), (9, 16.5, 8.5), T("mx_fish", 1, 1))
    m.box("fin", (6, 16.5, 7.6), (10, 17.5, 8.4), T("mx_fish", 0, 0))
    m.group("handle")
    wire = T("mx_tin", 2, 1, 1)
    for x0 in (1.25, 14.25):
        m.box("lug", (x0, 11, 7.25), (x0 + 0.5, 13, 8.75), T("mx_tin", 3, 2))
        m.box("wire", (x0 + 0.1, 13, 7.75), (x0 + 0.4, 18, 8.25), wire)
    for k, (a, b) in enumerate(((1.35, 3.5), (12.5, 14.65))):
        m.box("wire", (a, 18, 7.75), (b, 18.3, 8.25), wire)
        m.box("wire", (3.5 if k == 0 else 11.5, 18.3, 7.75), (4.5 if k == 0 else 12.5, 19.6, 8.25), wire)
    m.box("wire", (4.5, 19.6, 7.75), (11.5, 19.9, 8.25), wire)
    m.box("grip", (6, 19.4, 7.5), (10, 20.4, 8.5), M("mx_ash", 2, X.wood("mx_ash", seed=9, lines=0, top=3)))
    return carried(m, grip=(8, 20, 8))


def _globe(c):
    """The lantern's glass, lit: the flame's glow in the middle, the guard wires across it."""
    if c.face in ("up", "down"):
        return ("mx_lamp", 1)
    a = 0 if c.face in ("north", "south") else 2
    if abs(c.p[a] - 8) < 0.5 or abs(c.p[1] - 6.25) < 0.5:
        return ("mx_red", 0)
    return ("mx_lamp", 2 if abs(c.p[a] - 8) < 1.6 and 3 <= c.p[1] < 6 else 1)


def hand_lantern():
    """랜턴: a red-painted hurricane lantern, lit, a guard cage over the glass, a tin bail."""
    m = BModel("hand_lantern", floor=None)
    red = T("mx_red", 1, 1, 0)
    m.box("base", (4, 0, 4), (12, 2, 12), red)
    m.box("glass", (5, 2, 5), (11, 9.5, 11), M("mx_lamp", 1, _globe, glow=True))
    for (x, z) in ((4.5, 4.5), (10.75, 4.5), (4.5, 10.75), (10.75, 10.75)):
        m.box("post", (x, 2, z), (x + 0.75, 9.5, z + 0.75), red)
    m.box("cap", (4.5, 9.5, 4.5), (11.5, 11, 11.5), red)
    m.box("top", (6, 11, 6), (10, 12.5, 10), red)
    bail = T("mx_tin", 3, 2)
    for x0 in (4.25, 11.25):
        m.box("bail", (x0, 11, 7.6), (x0 + 0.5, 16, 8.4), bail)
    m.box("bail", (4.25, 16, 7.6), (11.75, 16.5, 8.4), bail)
    return carried(m, grip=(8, 16.25, 8))


# ================================================================================================
# 낚시 자리 (props shown at the water)
# ================================================================================================

def _cup(c):
    if c.face == "up":
        return ("mx_camp", 0 if 13.5 <= c.p[0] < 14.75 and 4.75 <= c.p[2] < 5.75 else 2)
    return ("mx_camp", 1)


def hand_chair():
    m = BModel("hand_chair")
    tube = T("mx_tin", 3, 2)
    m.group("frame")
    for x in (2.6, 12.9):
        for ang in (45, -45):
            m.box("leg", (x, -1.25, 7.0), (x + 0.5, 7.75, 7.5), tube, rotation=("x", ang, (x + 0.25, 3.25, 7.25)))
        m.box("arm", (x - 0.25, 10, 3.5), (x + 0.75, 10.6, 11.5), T("mx_camp", 2, 1))
        m.box("arm_post", (x, 6.5, 3.75), (x + 0.5, 10, 4.25), tube)
    m.box("bar", (2.6, 6, 3.5), (13.4, 6.5, 4), tube)
    m.box("bar", (2.6, 6, 11.5), (13.4, 6.5, 12), tube)
    m.group("canvas")
    m.box("seat", (3, 6, 3.75), (13, 6.75, 11.75), T("mx_camp", 3, 2, 1))
    m.box("back", (3, 6.5, 11.5), (13, 16, 12.25), M("mx_camp", 2, lambda c: ("mx_camp", 1 if c.face == "south" else 2)),
          rotation=("x", 22.5, (8, 6.5, 11.75)))
    m.box("back_bar", (2.6, 15.5, 11.5), (13.4, 16.25, 12.25), tube, rotation=("x", 22.5, (8, 6.5, 11.75)))
    m.box("cup", (13.1, 10.6, 4.25), (15.1, 11.6, 6.25), M("mx_camp", 1, _cup))
    return fit_gui(m, fill=0.95)


def hand_icebox():
    m = BModel("hand_icebox")
    m.box("body", (2, 0, 4.5), (14, 7.5, 11.5), T("mx_blue", 2, 1, 0))
    m.box("lid", (1.75, 7.5, 4.25), (14.25, 9, 11.75), T("mx_white", 2, 1, 0))
    m.box("handle", (5, 9.5, 7.5), (11, 10.25, 8.5), T("mx_blue", 1, 0))
    for x0 in (5, 10.25):
        m.box("handle_post", (x0, 9, 7.6), (x0 + 0.75, 9.5, 8.4), T("mx_blue", 1, 0))
    m.box("grip", (1.25, 5, 6.5), (2, 6, 9.5), T("mx_blue", 1, 0))
    m.box("grip", (14, 5, 6.5), (14.75, 6, 9.5), T("mx_blue", 1, 0))
    m.box("latch", (7, 6.25, 4.1), (9, 8, 4.5), T("mx_white", 2, 1))
    m.box("plug", (12, 0.75, 4), (13, 1.75, 4.5), T("mx_white", 1, 0))
    return fit_gui(m, fill=0.9)


def hand_rod_stand():
    m = BModel("hand_rod_stand")
    m.group("rest")
    steel = M("mx_steel", 2, X.steel(seed=11))
    m.box("spike", (7.5, -0.5, 7.5), (8.5, 7, 8.5), steel)
    # the rubber-coated fork the rod lies in
    fork = T("mx_rubber", 2, 1)
    m.box("fork", (6.25, 7, 7.5), (9.75, 7.75, 8.5), fork)
    m.box("prong", (6.25, 7.75, 7.5), (7, 9.25, 8.5), fork)
    m.box("prong", (9, 7.75, 7.5), (9.75, 9.25, 8.5), fork)
    m.group("rod")
    _rod(m, rot=("x", -45, (8, 8.25, 8)), y0=-1.5, top=30.5)
    return fit_gui(m, fill=0.95)


def hand_bobber():
    m = BModel("hand_bobber")
    m.box("eye", (7.6, -0.5, 7.6), (8.4, 0, 8.4), T("mx_tin", 3, 2))
    m.box("under", (6.5, 0, 6.5), (9.5, 1.75, 9.5), T("mx_white", 2, 1, 0))
    m.box("over", (6.5, 1.75, 6.5), (9.5, 3.25, 9.5), T("mx_red", 1, 1))
    m.box("shoulder", (7, 3.25, 7), (9, 3.75, 9), T("mx_red", 1, 1))
    m.box("stem", (7.6, 3.75, 7.6), (8.4, 5, 8.4), T("mx_red", 1, 1))
    m.box("tip", (7.5, 5, 7.5), (8.5, 6, 8.5), T("mx_yellow", 3, 3))
    return fit_gui(m, fill=0.6)


LINE_W = 0.25    # px: thin, like the game's own line, still a pixel or two across at a few blocks


def hand_line(ramp="mx_blank", step=0):
    """A strand along z (0 .. 16), square across, the deep indigo of the rod's blank (EM: violet, not black): the
    entity's transformation scales z to a piece's length."""
    m = BModel("hand_line")
    lo, hi = 8 - LINE_W / 2, 8 + LINE_W / 2
    m.box("line", (lo, lo, 0), (hi, hi, 16), T(ramp, step, step, step))
    return fit_gui(m, rot=(30, 45, 0), fill=0.95)


# ================================================================================================
# 범위 말뚝 · 계약서 (items players hold)
# ================================================================================================

def _flag(c):
    if c.face in ("north", "south") and 16.25 <= c.p[1] < 17.5:
        return ("mx_red", 2)
    return ("mx_red", 1)


def hand_stake():
    m = BModel("hand_stake", floor=None)
    m.box("point", (7.5, -3, 7.5), (8.5, -1, 8.5), T("mx_ash", 4, 3))
    m.box("stake", (7, -1, 7), (9, 20, 9), M("mx_ash", 2, X.wood("mx_ash", seed=12, top=4)))
    m.box("cap", (6.75, 20, 6.75), (9.25, 21, 9.25), T("mx_red", 1, 1))
    m.box("band", (6.9, 12, 6.9), (9.1, 13, 9.1), T("mx_red", 1, 1))
    m.box("flag", (9, 15, 7.75), (15, 19, 8.25), M("mx_red", 1, _flag))
    return tool(m)


# the ribbon's colour tells the job: farm green, fish blue, mine copper
SEALS = {"farm": ("mx_leaf", 2), "fish": ("mx_blue", 2), "mine": ("mx_copper", 1)}


def _paper(c):
    return ("mx_paper", 2 if c.face == "up" else 0 if c.face == "down" else 1)


def hand_contract(job):
    """일꾼 계약서: a rolled paper on walnut ends, a ribbon of the job's colour round it, a red wax seal."""
    ramp, step = SEALS[job]
    m = BModel(f"hand_contract_{job}", floor=None)
    cyl(m, "roll", (6.5, 8), 5, 1.5, 14.5, M("mx_paper", 1, _paper), axis="x")
    m.box("edge", (1.5, 4, 9.25), (14.5, 4.5, 10.5), T("mx_paper", 1, 0))
    for x0 in (0.5, 14.5):
        cyl(m, "end", (6.5, 8), 6, x0, x0 + 1, T("mx_walnut", 3, 2), axis="x")
    m.box("ribbon", (7, 3.8, 5.3), (9, 9.2, 10.7), T(ramp, step + 1, step))
    # the wax seal: a round blob (a square with its corners cut), its rim a shade darker
    wax = M("mx_red", 1, lambda c: ("mx_red", 0 if c.face != "north" else 1))
    m.box("seal", (6.25, 5.75, 4.5), (9.75, 8.25, 5.3), wax)
    m.box("seal", (6.75, 5.25, 4.5), (9.25, 8.75, 5.3), wax)
    m.box("tail", (7.25, 2, 5.4), (8, 3.8, 5.9), T(ramp, step, step))
    m.box("tail", (8.25, 2.4, 5.4), (9, 3.8, 5.9), T(ramp, step, step))
    return fit_gui(m, rot=(20, -30, 0), fill=1.0, extra={
        "thirdperson_righthand": {"rotation": [0, 90, -20], "translation": [0, 1.5, 0.5], "scale": [0.55] * 3},
        "firstperson_righthand": {"rotation": [0, -70, 10], "translation": [1.5, 3, 0], "scale": [0.5] * 3},
        "firstperson_lefthand": {"rotation": [0, 70, -10], "translation": [1.5, 3, 0], "scale": [0.5] * 3}})


ALL = {
    "hand_dorm": hand_dorm,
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
    "hand_line": hand_line,
    "hand_stake": hand_stake,
}
ALL.update({f"hand_contract_{j}": (lambda j=j: hand_contract(j)) for j in SEALS})
