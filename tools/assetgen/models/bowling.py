"""
볼링 (bowling minigame): the 3D models. Core models (content/stsv/models/<id>.bbmodel) that the minigame shows with
ItemDisplays (item model "stsv:model/<id>"). The numbers the plugin needs: docs/admin/bowling_models.md.

Display convention (the 장기알까기 one, models/minigame_extra.py): an ItemDisplay with display context FIXED and no
transform of its own shows the model's pivot, model point (8, 8, 8), at the display's position, at its real size (the
size is baked into the model's "fixed" display scale: nothing needs a display scale). The item display renderer turns
models 180 degrees about y, so model north (-z, "front") faces the way the display's yaw faces.

Everything is drawn at its real size in TEXELS, 32 a block (two a model px, the donation vehicles' density), measured
from the pivot: P(x, y, z).

  bowling_pin        A ten-pin, 1.0 block tall, 0.42 block across the belly (flat to flat; 0.457 corner to corner):
                     sixteen eight-sided sections stacked up the y axis (a flat base, the rounded belly, the narrow neck,
                     the small head), warm white with two red stripes round the neck, a base ring with its hole
                     underneath. PIVOT = the middle of its base (on the floor): tip it over about the pivot.
  bowling_ball_<red|blue|green|purple>
                     A blocky sphere of 14 one-px cells, shown at 0.96 (its "fixed" display scale): 0.84 block across.
                     PIVOT = its centre. Two tones of its colour marbled in a soft swirl, a small glint, and three
                     finger holes on one side (centred 35 degrees from straight up towards model north) so its rolling
                     shows. No turned boxes.
  bowling_ball_return
                     The ball return beside the approach: 2.625 blocks long (z), 0.875 wide, 1.06 tall. A dark console
                     on a plinth, a red and cream stripe along it, a hood at its north end (-z) with a slatted
                     hand-dryer vent on top and the mouth the balls come out of, two chrome rails with an upturned stop
                     at the south end, three balls on them (green, half out of the mouth; red; blue; 0.75 block across,
                     a little smaller than the played ball so three fit; each five eight-sided sections).
                     PIVOT = the middle of its base.
  bowling_pinsetter  The masking unit over the pin deck: 5 blocks wide (x), 1.5 tall, 1 deep. A dark panel with a chrome
                     cap, a red and cream band, the pin triangle indicator (ten lamps, the head pin at the bottom) in its
                     middle, slatted grilles either side, and the parked sweep bar under its front edge. Its front is
                     model north (-z). PIVOT = the middle of its bottom (the sweep's underside). Drawn at real size
                     and shrunk by 2 (fixed display scale 2). Nothing glows.
  bowling_sweep      The sweep bar alone, 5 blocks wide (x), 0.375 tall (the bar; its two arms stand 0.75 tall), 0.25
                     deep: a dark bar with a rubber lip, red reflector blocks and a steel arm near each end.
                     PIVOT = the middle of its underside. Fixed display scale 2.

Turned boxes (45 degrees about y: the diagonal planks of eight-sided sections): bowling_pin and bowling_ball_return
(its rack balls). Nothing emits light.
Written by bowling_assets.py (only these models and the icons; preview sheets); the full build (build.py) includes them.
"""

import math

from stsv_assets.bake import Paint, _turn, FACES, vnoise
from stsv_assets.palette import MATERIALS, PALETTE, build_ramp
from models.minigame_extra import PModel, display, octagon_metric, raw, sh

K = 2                       # texels a model px (32 a block)
LIGHT = (0.6, -0.8)         # the light's horizontal direction (x, z): bake.LIGHT_H
T22 = math.tan(math.radians(22.5))


def _ramp(name, *spec):
    MATERIALS[name] = spec
    PALETTE[name] = build_ramp(*spec)


# the balls' colours: five steps each, deep in the shadow and bright in the swirl
_ramp("bowl_red", 27, 0.18, 0.50, 0.36, 5, True)
_ramp("bowl_blue", 258, 0.16, 0.50, 0.36, 5, True)
_ramp("bowl_green", 152, 0.14, 0.52, 0.36, 5, True)
_ramp("bowl_purple", 305, 0.15, 0.48, 0.36, 5, True)
BALLS = {"red": "bowl_red", "blue": "bowl_blue", "green": "bowl_green", "purple": "bowl_purple"}

PIN_WHITE, PIN_RED = "feather", "toadstool"


def P(ramp, base=2, **kw):
    kw.setdefault("noise", 0)
    return Paint(ramp, base, **kw)


def _norm(v):
    n = math.sqrt(sum(c * c for c in v))
    return tuple(c / n for c in v)


# ================================================================================================
# The pin
# ================================================================================================

PIN_H = 32
# (y0, y1, inradius) texels: the base, the belly (widest 6.75 = 0.42 block across), the neck, the head
PIN_SECTIONS = [(0, 1, 4.2), (1, 2, 5.0), (2, 4, 5.8), (4, 6, 6.4), (6, 11, 6.75), (11, 13, 6.4), (13, 15, 5.7),
                (15, 17, 4.8), (17, 19, 3.9), (19, 20, 3.2), (20, 25, 2.75), (25, 26, 3.2), (26, 27, 3.7),
                (27, 30, 4.0), (30, 31, 3.5), (31, 32, 2.5)]
PIN_STRIPES = ((20, 22), (23, 25))
PIN_BELLY = 6.75


def lathe(m, name, sections, decal, ramp=PIN_WHITE, c=(0, 0), bottom=True):
    """Eight-sided sections stacked up the y axis: each four planks through the middle, a side's length wide, turned 0,
    45, 90, 135 degrees (models/minigame_extra.polygon). Only the faces that can be seen are kept: a plank's two ends
    (the octagon's sides), and its top / bottom where the next section is narrower (the long sides lie inside the other
    planks). The kept tops and bottoms are a hair apart, so no two faces lie in one plane.
    decal(x, y, z, face, nx, nz): the colour of a texel (texels from the pivot; face "up" / "down" / "side").
    c: the axis (x, z), texels from the pivot. bottom=False: no underside (it stands on something for good)."""
    e = 0.01
    cx, cz = 8 + c[0], 8 + c[1]
    for k, (y0, y1, r) in enumerate(sections):
        below = sections[k - 1][2] if k else 0
        above = sections[k + 1][2] if k + 1 < len(sections) else 0
        s = 2 * r * T22
        for i in range(4):
            ang = i * 45
            base = round(ang / 90) * 90 % 180
            turn = ang - round(ang / 90) * 90
            if base == 0:
                a, b, drop = (cx - r, cz - s / 2), (cx + r, cz + s / 2), ["north", "south"]
            else:
                a, b, drop = (cx - s / 2, cz - r), (cx + s / 2, cz + r), ["east", "west"]
            lo, hi = 8 + y0, 8 + y1
            if above >= r:
                drop.append("up")
            else:
                hi -= i * e
            if below >= r or (k == 0 and not bottom):
                drop.append("down")
            else:
                lo += i * e

            def dec(ct, turn=turn):
                p, nrm = ct.p, FACES[ct.face][0]
                if turn:
                    p = _turn(p, "y", turn, (cx, p[1], cz))
                    nrm = _turn(nrm, "y", turn, (0, 0, 0))
                f = ct.face if ct.face in ("up", "down") else "side"
                return decal(p[0] - 8, p[1] - 8, p[2] - 8, f, nrm[0], nrm[2])
            paint = Paint(ramp, 1, noise=0, light=False, decal=dec)
            rot = ("y", turn, (cx, lo, cz)) if turn else None
            m.box(name, (a[0], lo, a[1]), (b[0], hi, b[1]), paint, rotation=rot, faces={f: None for f in drop})
            m.elements[-1].setdefault("open", set()).update(drop)


def _pin_radius(y):
    for (y0, y1, r) in PIN_SECTIONS:
        if y0 <= y < y1:
            return r
    return PIN_SECTIONS[-1][2]


def _pin_colour(x, y, z, face, nx, nz):
    r = _pin_radius(min(max(y, 0), PIN_H - 0.01) if face == "side" else (y - 0.5 if face == "up" else y + 0.5))
    if face == "down":
        if y < 0.5:
            # under the base: the nylon ring, a recessed middle, the hole
            d = octagon_metric(x, z)
            if d < 1.1:
                return raw("iron", 1)
            return raw(PIN_WHITE, 1.25 if d > r - 1.3 else 0.5)
        return raw(PIN_WHITE, 1.5)                 # the undersides of the belly's and the head's steps
    lit = nx * LIGHT[0] + nz * LIGHT[1] if face == "side" else 0.0
    stripe = any(a <= y < b for (a, b) in PIN_STRIPES)
    if face == "up":
        # a step's ledge, facing up: the brightest white (the head's crown too)
        d = math.hypot(x, z)
        k = (x * LIGHT[0] + z * LIGHT[1]) / max(d, 0.01)
        if any(a <= y - 0.5 < b for (a, b) in PIN_STRIPES):
            return raw(PIN_RED, 2.25)
        return raw(PIN_WHITE, (2.9 if y > PIN_H - 1.5 else 2.3) + 0.2 * k)
    if stripe:
        return raw(PIN_RED, 2.0 + 0.75 * lit)
    v = 2.2 + 0.6 * lit
    # the form: lit from above, so the shoulders (narrowing upwards) are brighter than the belly's underside and the
    # hollow of the neck under the head
    up_r, down_r = _pin_radius(min(y + 2.5, PIN_H - 0.01)), _pin_radius(max(y - 2.5, 0))
    slope = (down_r - up_r) / 5.0                   # > 0: facing up
    v += max(-0.45, min(0.3, slope * 0.6))
    if y < 1:
        v -= 0.4                                    # where it meets the floor
    if lit > 0.9 and 5 <= y < 13:
        v += 0.3                                    # the belly's gloss
    return raw(PIN_WHITE, min(v, 3.0))


def bowling_pin():
    m = PModel("bowling_pin", k=K)
    m.group("pin")
    lathe(m, "pin", PIN_SECTIONS, _pin_colour)
    return display(m, fill=0.8)


# ================================================================================================
# The balls
# ================================================================================================

BALL_CELLS, BALL_R, BALL_SHOWN = 14, 6.9, 0.96     # cells (px) across, the sphere's radius in cells, the fixed scale
HOLE_AXIS = _norm((0.0, math.cos(math.radians(35)), -math.sin(math.radians(35))))
GLINT = _norm((0.5, 0.72, -0.48))


def _ball_cells(n, rr):
    h = n / 2
    return {(i, j, k) for i in range(n) for j in range(n) for k in range(n)
            if (i + 0.5 - h) ** 2 + (j + 0.5 - h) ** 2 + (k + 0.5 - h) ** 2 < rr * rr}


def _merge(cells):
    """1-cell voxels merged into few boxes (greedy along x, z, then y; bake.voxels): [((x0, y0, z0), (x1, y1, z1))]."""
    todo, out = set(cells), []
    for p in sorted(todo, key=lambda q: (q[1], q[2], q[0])):
        if p not in todo:
            continue
        x, y, z = p
        x1 = x + 1
        while (x1, y, z) in todo:
            x1 += 1
        z1 = z + 1
        while all((i, y, z1) in todo for i in range(x, x1)):
            z1 += 1
        y1 = y + 1
        while all((i, y1, k) in todo for i in range(x, x1) for k in range(z, z1)):
            y1 += 1
        for i in range(x, x1):
            for j in range(y, y1):
                for k in range(z, z1):
                    todo.discard((i, j, k))
        out.append(((x, y, z), (x1, y1, z1)))
    return out


def ball_decal(ramp, centre, radius, seed=0, holes=True, hole_axis=HOLE_AXIS):
    """The ball's surface by direction from its centre (drawn point, texels): two tones marbled in a soft swirl, a
    little lighter towards the top, a small glint, three finger holes round hole_axis."""
    u = _norm((hole_axis[1], -hole_axis[0], 0.0)) if abs(hole_axis[2]) > 0.99 else _norm((1.0, 0.0, 0.0))
    w = (hole_axis[1] * u[2] - hole_axis[2] * u[1], hole_axis[2] * u[0] - hole_axis[0] * u[2],
         hole_axis[0] * u[1] - hole_axis[1] * u[0])
    sc = radius / 14.0
    spots = ((-3.2 * sc, 2.4 * sc), (3.2 * sc, 2.4 * sc), (0.0, -3.6 * sc))     # two fingers, the thumb
    hr = 2.05 * sc

    def decal(c):
        d = (c.p[0] - centre[0], c.p[1] - centre[1], c.p[2] - centre[2])
        n = _norm(d)
        if holes and sum(n[i] * hole_axis[i] for i in range(3)) > 0.5:
            a, b = sum(d[i] * u[i] for i in range(3)), sum(d[i] * w[i] for i in range(3))
            for (ha, hb) in spots:
                q = math.hypot(a - ha, b - hb)
                if q < hr:
                    return raw("rubber", 0)
                if q < hr + 1.0 * sc and (b - hb) < -0.3 * sc:
                    return raw(ramp, 3.25)          # the hole's lower lip catches the light
        # the swirl: broad bands round a tilted axis, bent by smooth noise (no speckle)
        g = 8.0 / radius
        t = (n[0] * 0.55 + n[1] * 0.35 + n[2] * 0.76) * 1.5
        t += 1.3 * vnoise(d[0] * g + 40, d[1] * g + 40, d[2] * g + 40, 7.0, seed + 3)
        band = 0.5 + 0.5 * math.sin(t * math.pi)
        v = 1.6 + 0.8 * (band * band * (3 - 2 * band))
        v += 0.3 * n[1]
        gl = sum(n[i] * GLINT[i] for i in range(3))
        if gl > 0.965:
            v = 4.4
        elif gl > 0.9:
            v += 0.8
        return raw(ramp, max(0.4, min(4.5, v)))
    return decal


def _ball(colour):
    def build():
        ramp = BALLS[colour]
        m = PModel(f"bowling_ball_{colour}", k=K)
        m.group("ball")
        n = BALL_CELLS
        paint = P(ramp, 2, light=False, decal=ball_decal(ramp, (8, 8, 8), n, seed=sum(map(ord, colour)) % 13))
        for (a, b) in _merge(_ball_cells(n, BALL_R)):
            m.box("ball", tuple(8 + (v - n / 2) * K for v in a), tuple(8 + (v - n / 2) * K for v in b), paint)
        display(m, fill=0.8)
        m.display["fixed"] = {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [BALL_SHOWN] * 3}
        m.shown = BALL_SHOWN
        return m
    return build


# ================================================================================================
# The ball return
# ================================================================================================

RACK_BALL = 12             # the rack balls' radius (texels): 0.75 block across
RACK = (("green", -20), ("red", 4), ("blue", 28))      # colour, the ball's middle (z)
RACK_Y = 20


class _At:
    """What ball_decal reads of a texel: its drawn point."""
    __slots__ = ("p",)

    def __init__(self, p):
        self.p = p


# a rack ball's eight-sided sections: (y0, y1, inradius) from its middle
RACK_SECTIONS = [(-12, -9, 7.4), (-9, -5, 10.2), (-5, 5, 12.0), (5, 9, 10.2), (9, 12, 7.4)]


def small_ball(m, name, c, ramp, seed, hole_axis):
    """A rack ball: five eight-sided sections (lathe), painted like the played ball. c: its middle (texels from the
    pivot), radius 12."""
    paint = ball_decal(ramp, (8 + c[0], 8 + c[1], 8 + c[2]), RACK_BALL, seed=seed, hole_axis=hole_axis)

    def decal(x, y, z, face, nx, nz):
        return paint(_At((x + 8, y + 8, z + 8)))
    lathe(m, name, [(c[1] + a, c[1] + b, r) for (a, b, r) in RACK_SECTIONS], decal, ramp=ramp, c=(c[0], c[2]), bottom=False)


def bowling_ball_return():
    m = PModel("bowling_ball_return", k=K)
    m.planes.append(("y<", 8))                    # it stands on the floor
    B = lambda a, b: (tuple(8 + v for v in a), tuple(8 + v for v in b))

    def body(c):
        y = c.p[1] - 8
        if c.face in ("up", "down"):
            return None
        if 7 <= y < 9:
            return ("toadstool", 2.0)
        if 6 <= y < 7:
            return ("cream", 2.0)
        return ("blacksteel", 0.9 + 0.9 * min(1.0, y / 30))
    shell = P("blacksteel", 1, rim=0.6, grad=0, decal=body)
    dark = P("iron", 1, rim=0.3)

    m.group("console")
    m.box("plinth", *B((-11, 0, -39), (11, 3, 39)), dark)
    m.box("body", *B((-14, 3, -40), (14, 8, 40)), shell)
    m.box("nose", *B((-12, 3, -42), (12, 8, -40)), shell)
    m.box("tail", *B((-12, 3, 40), (12, 8, 42)), shell)

    def floor(c):
        if c.face == "up":
            return ("rubber", 1.0)
        return body(c)
    m.box("channel", *B((-10, 8, -20), (10, 9, 40)), P("rubber", 1, rim=0.2, decal=floor))
    for s in (-1, 1):
        x0, x1 = (10, 14) if s > 0 else (-14, -10)
        m.box("wall", *B((x0, 8, -20), (x1, 12, 40)), shell)
        r0, r1 = (10, 12) if s > 0 else (-12, -10)
        m.box("rail", *B((r0, 12, -20), (r1, 13, 37)), P("blade", 2, rim=0.8, grad=0))
        m.box("rail_up", *B((r0, 12, 37), (r1, 15, 40)), P("blade", 2, rim=0.8, grad=0))
        m.box("stop_post", *B((r0, 12, 40), (r1, 21, 42)), P("blade", 2, rim=0.8))
    m.box("stop_bar", *B((-10, 18, 40), (10, 21, 42)), P("blade", 2, rim=0.8))
    m.box("stop_foot", *B((-10, 8, 40), (10, 12, 42)), shell)

    m.group("hood")

    def hood(c):
        x, y, z = (c.p[i] - 8 for i in range(3))
        if c.face == "south" and z > -21:
            # the mouth the balls come out of: a dark arch, a chrome lip round it
            d = math.hypot(x, max(0.0, y - 18) * 1.15)
            if d < 11.5 and y >= 9:
                return ("raw", sh("rubber", 0.5 if y > 12 else 1.5))
            if d < 12.6 and y >= 9:
                return ("blade", 2.0)
        if c.face == "north" and 14 <= y < 24 and abs(x) < 9 and (y % 3) < 1:
            return ("iron", 0.5)                    # louvres on the back
        return body(c)
    hp = P("blacksteel", 1, rim=0.6, grad=0, decal=hood)
    m.box("hood", *B((-14, 8, -42), (14, 28, -20)), hp)

    def cap(c):
        if c.face == "up":
            return ("blacksteel", 2.6)
        return ("blacksteel", 2.0)
    m.box("hood_cap", *B((-12, 28, -40), (12, 33, -22)), P("blacksteel", 2, rim=0.7, grad=0, decal=cap))

    def vent(c):
        x, z = c.p[0] - 8, c.p[2] - 8
        if c.face == "up":
            if abs(x) < 6 and -37 < z < -27 and math.floor(z) % 2 == 0:
                return ("raw", sh("rubber", 0))
            return ("blade", 2.5)
        return ("blade", 1.5)
    m.box("vent", *B((-8, 33, -38), (8, 34, -26)), P("blade", 2, rim=0.6, grad=0, decal=vent))
    m.box("button", *B((9, 33, -36), (11, 34, -34)), P("toadstool", 2, rim=0.8))

    m.group("balls")
    axes = (_norm((0.3, 0.75, 0.6)), _norm((-0.5, 0.8, -0.35)), _norm((0.6, 0.7, 0.4)))
    for k, (colour, z) in enumerate(RACK):
        small_ball(m, f"ball_{colour}", (0, RACK_Y, z), BALLS[colour], 5 + k, axes[k])
    return display(m, fill=0.85)


# ================================================================================================
# The pinsetter's masking unit and the sweep (drawn at real size, shrunk by 2)
# ================================================================================================

BIG = 2                    # the fixed display scale of the two wide props
MASK_W, MASK_H, MASK_D = 160, 48, 32
SWEEP_W = 156
# the ten lamps as the bowler sees them: the head pin at the bottom, the back row of four at the top
LAMPS = [(0, 0)] + [(-1 + 2 * i, 1) for i in range(2)] + [(-2 + 2 * i, 2) for i in range(3)] + [(-3 + 2 * i, 3) for i in range(4)]


def _sweep_paint():
    def decal(c):
        x, y = c.p[0] - 8, c.p[1] - 8
        if c.face in ("north", "south"):
            if y < 2:
                return ("rubber", 0.6)             # the rubber lip
            ax = abs(x)
            if 4 <= y < 9 and (ax < 6 or 34 <= ax < 46 or 62 <= ax < 68):
                return ("raw", sh("toadstool", 2.0 if y < 8 else 3.0))     # reflector blocks
            return ("iron", 1.6 + 0.2 * (y / 12))
        if c.face == "up":
            return ("iron", 3.0)
        return ("iron", 1.2)
    return P("iron", 2, rim=0.6, grad=0, decal=decal)


def _sweep_bar(m, y0=0.0, z0=-4.0):
    """The bar (156 x 12 x 8 texels) with its lip, its underside at y0 and its front face at z0."""
    B = lambda a, b: (tuple(8 + v for v in a), tuple(8 + v for v in b))
    h = SWEEP_W / 2
    m.box("sweep", *B((-h, y0, z0), (h, y0 + 12, z0 + 8)), _sweep_paint())


def bowling_sweep():
    m = PModel("bowling_sweep", k=K, s=BIG)
    B = lambda a, b: (tuple(8 + v for v in a), tuple(8 + v for v in b))
    m.group("sweep")
    _sweep_bar(m)
    arm = P("blade", 1, rim=0.7)
    for s in (-1, 1):
        x0, x1 = (66, 70) if s > 0 else (-70, -66)
        m.box("arm", *B((x0, 12, -2), (x1, 24, 2)), arm)
    return display(m, fill=0.9)


def bowling_pinsetter():
    m = PModel("bowling_pinsetter", k=K, s=BIG)
    B = lambda a, b: (tuple(8 + v for v in a), tuple(8 + v for v in b))
    W, H = MASK_W / 2, MASK_H

    def lamp_at(x, y):
        """The lamp under the texel (x, y) of the front face: (distance from its middle in texels) or None."""
        for (i, j) in LAMPS:
            cx, cy = i * 4.5, 19.0 + j * 6
            q = max(abs(x - cx), abs(y - cy))
            if q < 2:
                return (x - cx, y - cy)
        return None

    def front(c):
        x, y = c.p[0] - 8, c.p[1] - 8
        if c.face in ("up", "down"):
            return None
        if c.face != "north":
            if 37 <= y < 41:
                return ("toadstool", 1.6)
            if 35 <= y < 36:
                return ("cream", 1.6)
            return ("blacksteel", 0.8 + 0.6 * (y / H))
        ax = abs(x)
        # the indicator: a dark window in a chrome frame, ten lamps in the pins' triangle
        if ax < 22 and 13 <= y < 43:
            if ax >= 20 or y < 15 or y >= 41:
                return ("blade", 2.2 if (y >= 41 or x < 0) else 1.4)
            got = lamp_at(x, y)
            if got:
                dx, dy = got
                if dx < -0.9 and dy > 0.9:
                    return ("raw", sh("lamp", 3.0))
                return ("raw", sh("lamp", 2.25 if (dx > 0.9 or dy < -0.9) else 2.0))
            return ("raw", sh("iron", 0.25))
        # the band right across: red over a thin cream line
        if 37 <= y < 41:
            return ("toadstool", 2.0)
        if 35 <= y < 36:
            return ("cream", 2.0)
        # grilles either side of the indicator
        if 34 <= ax < 66 and 18 <= y < 30 and math.floor(y) % 3 == 0:
            return ("iron", 0.5)
        return ("blacksteel", 1.0 + 0.9 * (y / H))
    panel = P("blacksteel", 1, rim=0.5, grad=0, decal=front)

    m.group("mask")
    m.box("panel", *B((-W, 14, -12), (W, 44, 14)), panel)
    chrome = P("blade", 2, rim=0.7, grad=0, decal=lambda c: ("blade", 2.6) if c.face == "up" else None)
    m.box("cap", *B((-W, 44, -14), (W, 46, 16)), chrome)
    m.box("crown", *B((-W + 4, 46, -10), (W - 4, 48, 14)), P("blacksteel", 2, rim=0.6, grad=0))
    m.box("lip", *B((-W, 12, -14), (W, 14, 14)), chrome)
    m.group("sweep")
    _sweep_bar(m, 0.0, -16.0)
    arm = P("blade", 1, rim=0.5)
    for s in (-1, 1):
        x0, x1 = (66, 70) if s > 0 else (-70, -66)
        m.box("arm", *B((x0, 1, -8), (x1, 12, -4)), arm)
    return display(m, fill=0.9)


ALL = {"bowling_pin": bowling_pin,
       **{f"bowling_ball_{c}": _ball(c) for c in BALLS},
       "bowling_ball_return": bowling_ball_return,
       "bowling_pinsetter": bowling_pinsetter,
       "bowling_sweep": bowling_sweep}
