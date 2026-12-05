"""
The donation vehicle 할리데이비슨 (harley_cruiser): a big American V-twin cruiser, low and long, gloss black and chrome.
The name is the owner's choice; the drawing is generic: no badge, no logo, no lettering anywhere (the tank carries
pinstripes only).

Drawn like the other donation vehicles (models/vehicles_donation_sidecar_bike.py, whose angled-panel helpers it uses:
plank, arc, octa; docs/ART_STYLE.md): 16 px a block, the body drawn at its real size and shrunk by 2 (BModel scale 2),
shown at vehicle.body-scale 2; the wheel a model of its own at 1. No pixel-staircase curves: round or sloped things are
a few clean boxes and flat panels turned 22.5 or 45 degrees about one axis. Thin parts are half-pixel boxes; the detail
is painted (world-space decals): the gloss black's sky streaks, the chrome's bright band over a dark horizon, the
fins' polished edges, the pinstripes, the saddle's stitching, the bags' studs and fringe, the lamps' insides.

Drawn coordinates: 16 px a block, the bike's ground centre at (0, 0, 0), front = north (-z), +x = its RIGHT side.

Its look, front to back:
  * a long raked fork (chrome sliders and stanchions under black covers, black and chrome triple trees), a short
    gloss black front fender, a big round chrome headlamp between two smaller chrome passing lamps on a light bar;
  * tall ape-hanger bars: two chrome risers up from the top clamp, a cross brace, the bars swept out and back to
    ribbed grips with chrome levers, a round mirror on a stalk each side;
  * a gloss black teardrop tank with a pinstriped panel each side, a chrome console down its crown (a round speedo),
    two filler caps;
  * the V-twin: black crankcase and transmission, two cylinders in a 45-degree vee, black fins with polished edges,
    chrome rocker boxes and pushrod tubes, a big round chrome air cleaner on the right, a long chrome primary cover
    and a round derby cover on the left, a chrome cam cover;
  * twin straight "shotgun" pipes: both headers down the right side into two long parallel chrome pipes running past
    the rear axle, open (dark) ends;
  * a low scooped solo saddle in black leather (stitched edge), a small pillion pad, a chrome sissy bar with a pad;
  * a long valanced rear fender with a round tail lamp, the plate under it, two bullet turn signals;
  * black leather saddlebags with chrome studs, a round concho, two buckled straps and a fringe hanging under each;
  * black frame and swingarm, the belt on the left, chrome forward pegs, fat tyres on black cast wheels with machined
    chrome spoke edges (wheel_harley).

Riders: the rider low in the saddle (seat 0), the passenger on the pillion against the sissy bar (seat 1). Paint is an
argument: colour (the tank, the fenders, the bag lids' piping is the leather), pin (the pinstripes), leather.
"""

import math
from types import SimpleNamespace

from stsv_assets.bake import BModel, Paint, cyl
from stsv_assets.palette import MATERIALS, PALETTE, REMAP, build_ramp
from stsv_assets import presets
from models.vehicles_road import rod
from models.vehicles_donation_sidecar_bike import plank, arc, octa, world, smooth, _x, CLEAR


# ================================================================================================
# Its own ramps (hue, chroma, centre lightness, span, steps, accent)
# ================================================================================================

def _ramp(name, *spec):
    MATERIALS[name] = spec
    PALETTE[name] = build_ramp(*spec)


_ramp("hd_black", 262, 0.012, 0.50, 0.52, 9, False)     # gloss black paint: deep body, sky reflections up to light grey
_ramp("hd_chrome", 240, 0.014, 0.60, 0.88, 10, False)   # chrome: near black to white
_ramp("hd_engine", 255, 0.008, 0.36, 0.24, 6, False)    # the engine's satin black (crankcase, barrels)
_ramp("hd_frame", 258, 0.010, 0.34, 0.24, 6, False)     # the frame's black
_ramp("hd_leather", 45, 0.022, 0.37, 0.28, 7, False)    # black leather (a warm hint)
_ramp("hd_pin", 80, 0.010, 0.82, 0.20, 4, False)        # the silver pinstripe
_ramp("hd_rubber", 260, 0.008, 0.31, 0.22, 6, False)
_ramp("hd_lamp", 88, 0.070, 0.90, 0.14, 4, True)        # warm lamp glass
_ramp("hd_red", 25, 0.200, 0.48, 0.36, 5, True)         # tail lamp glass
_ramp("hd_amber", 62, 0.170, 0.72, 0.24, 4, True)       # turn signal glass
_ramp("hd_white", 90, 0.012, 0.90, 0.12, 4, False)      # the plate, the dial
_ramp("hd_glass", 215, 0.030, 0.80, 0.24, 3, False)     # mirror glass


def _n(ramp):
    spec = MATERIALS.get(REMAP.get(ramp, ramp))
    return spec[4] if spec else 5


def tone(ramp, t):
    """(ramp, step) at lightness t: 0 the ramp's darkest, 1 its lightest (whatever its length)."""
    return (ramp, max(0.0, min(1.0, t)) * (_n(ramp) - 1))


def flat(ramp, base=None):
    """A Paint shaded only by its decal (and the game's face light)."""
    return Paint(ramp, base if base is not None else 2, noise=0, grad=0, rim=0, ao=0)


# ================================================================================================
# Layout (drawn px, 16 a block)
# ================================================================================================

WY, WRAD = 6.5, 6.5           # wheel centre height, tyre radius (wheel-radius 0.40625 block)
HW = 1.9                      # the tyre's half width (fat: 3.8 px)
ZF, ZR = -17.0, 14.5          # the axles
RAKE = 22.5
FD = (math.cos(math.radians(RAKE)), math.sin(math.radians(RAKE)))     # up the fork: (dy, dz)
FF = (math.sin(math.radians(RAKE)), -math.cos(math.radians(RAKE)))    # across the fork, forward: (dy, dz)
FX = 2.85                     # the fork legs' middle (x, each side)


def fork(t, off=0.0):
    """A point (y, z) t px up the fork from the front axle, off px forward of its line."""
    return (WY + t * FD[0] + off * FF[0], ZF + t * FD[1] + off * FF[1])


HL = (19.6, -15.0)            # the headlamp's middle (y, z)
HR = 3.0                      # its half size
HL_FACE = -18.0               # its lens face (z): the lens box runs HL_FACE - 0.25 .. HL_FACE
PL = (4.9, 16.0, -16.25)      # the passing lamps: x (each side), middle y, lens face z
PLR = 1.35
SEAT = 13.5                   # the saddle's lowest top (where the rider sits)
PILLION = 15.0                # the pillion pad's top
TAIL_LAMP = (12.0, 21.0)      # the tail lamp's middle (y), its lens box's back (z): the lens is 21.0 .. 21.2
PLATE = (9.0, 22.9)           # the plate's middle (y) and its face (z): vehicles.yml plates
PIPE_X = 4.45                 # the shotgun pipes' middle (x)
PIPES = (4.35, 6.45)          # their middles (y): lower (front cylinder), upper (rear cylinder)
PIPE_END = 20.25
BAG = (3.35, 7.35, 8.2, 13.4, 9.6, 17.8)   # each saddlebag: x in, x out, y bottom, y top, z front, z back


# ================================================================================================
# Paints
# ================================================================================================

def chrome_decal(lit=0.9, side=0.68, low=0.4, ramp="hd_chrome"):
    """Chrome: bright on top, a sky band over a dark horizon down its sides (parts tall enough), dark below."""
    def d(c):
        if c.face == "up":
            return tone(ramp, lit)
        if c.face == "down":
            return tone(ramp, 0.16)
        lo, hi = c.lo[1], c.hi[1]
        y = getattr(c, "local", c.p)[1]
        if hi - lo >= 1.5:
            f = (y - lo) / (hi - lo)
            if f > 0.62:
                return tone(ramp, side + 0.14)
            if f > 0.44:
                return tone(ramp, 0.16)            # the dark horizon
            return tone(ramp, low)
        return tone(ramp, side if c.face in ("north", "west") else side - 0.18)
    return d


def chrome(**kw):
    return flat("hd_chrome", 5)(decal=chrome_decal(**kw))


def bar_decal(c):
    """A thin chrome tube: lit top and front, dark underneath."""
    return tone("hd_chrome", 0.92 if c.face == "up" else 0.7 if c.face in ("north", "west") else 0.36 if c.face != "down" else 0.14)


BAR = flat("hd_chrome", 5)(decal=bar_decal)
CHROME = chrome()


def solid(ramp, up=0.7, side=0.45, down=0.12, front=None):
    def d(c):
        if c.face == "up":
            return tone(ramp, up)
        if c.face == "down":
            return tone(ramp, down)
        if front is not None and c.face in ("north", "west"):
            return tone(ramp, front)
        return tone(ramp, side)
    return flat(ramp)(decal=d)


FRAME = solid("hd_frame", 0.62, 0.3, 0.05, 0.4)
ENGINE = solid("hd_engine", 0.6, 0.3, 0.05, 0.42)


def gloss(C, y0, y1, streak=None):
    """Gloss black over a part from y0 to y1: a deep body, one sharp sky streak along the upper flank (y streak), a soft
    lighter band over it, the top lit with a bright line where the sky catches it."""
    s = streak if streak is not None else y0 + 0.72 * (y1 - y0)

    def d(c):
        y = c.p[1]
        if c.face == "up":
            return tone(C, 0.62)
        if c.face == "down":
            return tone(C, 0.0)
        if abs(y - s) < 0.5:
            return tone(C, 0.86)
        if y > s:
            return tone(C, 0.42)
        f = smooth((y - y0) / max(0.5, s - y0))
        return tone(C, 0.04 + 0.2 * f)
    return d


# ================================================================================================
# The wheel: 13 px (0.81 block) across, 3.8 px wide
# ================================================================================================

def wheel_harley(name="wheel_harley"):
    """A fat round-shouldered tyre (sixteen panels) round a black cast wheel: nine spokes with machined chrome edges, a
    polished chrome lip, a chrome hub cap; a drilled chrome brake disc on its left."""
    m = BModel(name, shift=(8, 8, 8), floor=None)
    R, RI = WRAD, 4.6

    def tyre(c):
        x, y, z = c.p
        r = math.hypot(y, z)
        if c.face in ("east", "west"):
            if r > R - 0.6:
                return tone("hd_rubber", 0.05)
            if r < RI + 0.55:
                return tone("hd_rubber", 0.18)                    # the bead
            return tone("hd_rubber", 0.42 if y > 0 else 0.3)      # the wall, lit along its top
        # the crown: rounded shoulders (darker at the edges), a fine tread down its middle
        if abs(x) > HW - 0.5:
            return tone("hd_rubber", 0.2)
        return tone("hd_rubber", 0.0 if (c.u + (x > 0)) % 3 == 0 else 0.3)
    angles = [k * 22.5 for k in range(16)]
    arc(m, "tyre", (0.0, 0.0), angles, RI, R, -HW, HW, flat("hd_rubber", 2), tyre, ends=(False, False), inner=False)

    def face(c):
        y, z = c.p[1], c.p[2]
        r = math.hypot(y, z)
        if c.face not in ("east", "west"):
            return tone("hd_chrome", 0.5)
        if r > RI - 0.7:
            return tone("hd_chrome", 0.95 if y > 0.8 else 0.72 if y > -0.8 else 0.45)   # the polished lip
        if r < 0.9:
            return tone("hd_chrome", 0.95 if y > 0 else 0.6)        # the hub cap
        if r < 1.7:
            return tone("hd_chrome", 0.3)                            # the hub's ring
        a = math.atan2(z, y)
        t = (a * 9 / (2 * math.pi)) % 1.0
        dpx = abs(t - 0.5) * 2 * math.pi * r / 9                    # px from the spoke's middle line
        if dpx < 0.55:
            return tone("hd_black", 0.25)                           # the spoke's black face
        if dpx < 1.15:
            return tone("hd_chrome", 0.92 if y > 0.5 else 0.66)     # its machined edges
        return tone("hd_black", 0.0)                                 # the dark between
    p = Paint("hd_chrome", 4, noise=0, rim=0, ao=0, grad=0, decal=face)
    cyl(m, "disc", (0, 0), 2 * RI + 0.6, -HW + 0.35, HW - 0.35, p, axis="x")

    # the brake disc on the left: a thin drilled chrome ring just outside the wheel face
    def rotor(c):
        y, z = c.p[1], c.p[2]
        r = math.hypot(y, z)
        if c.face not in ("east", "west"):
            return tone("hd_chrome", 0.5)
        if r < 2.4:
            return tone("hd_black", 0.1)                            # the carrier
        a = math.atan2(z, y)
        if 2.9 < r < 3.5 and (a * 12 / (2 * math.pi)) % 1.0 < 0.4:
            return tone("hd_chrome", 0.15)                          # the drilled holes
        return tone("hd_chrome", 0.86 if y > 0.6 else 0.62)
    cyl(m, "rotor", (0, 0), 7.6, -HW - 0.25, -HW + 0.35, Paint("hd_chrome", 4, noise=0, rim=0, ao=0, grad=0, decal=rotor), axis="x")
    m.display = presets.furniture(gui_scale=0.6)
    return m


# ================================================================================================
# The bike
# ================================================================================================

def harley_cruiser(colour="hd_black", pin="hd_pin", leather="hd_leather", name="harley_cruiser"):
    m = BModel(name, shift=(8, 8, 8), scale=2.0)
    ctx = SimpleNamespace(C=colour, P=pin, L=leather)
    _front(m, ctx)
    _bars(m, ctx)
    _tank(m, ctx)
    _frame(m, ctx)
    _engine(m, ctx)
    _exhaust(m, ctx)
    _saddle(m, ctx)
    _rear(m, ctx)
    _bags(m, ctx)
    m.display = presets.furniture(gui_scale=0.4)
    return m


def _fender(m, name, ctx, cz, half, angles, r1, r2, valance=True):
    """A gloss fender round the wheel at (WY, cz): a crown of panels (a pinstripe each side of its middle) and a
    valance each side down past the tyre's shoulder."""
    C, P = ctx.C, ctx.P

    def crown(c):
        x, y, z = c.p
        ax = abs(x)
        if c.face in ("east", "west"):
            return tone(C, 0.12 + 0.16 * smooth((y - 2) / 14))
        if c.face in ("down", "north", "south") and math.hypot(y - WY, z - cz) < r1 + 0.2:
            return tone(C, 0.0)                                         # its underside
        if 1.0 < ax < 1.5:
            return tone(P, 0.7)                                         # the pinstripes
        if ax < 1.0:
            return tone(C, 0.9 if ax < 0.5 else 0.5)                    # the sky down its crown
        return tone(C, 0.3 if ax < half - 0.5 else 0.12)
    arc(m, name, (WY, cz), angles, r1, r2, -half, half, flat(C, 4), crown)
    if not valance:
        return

    def side(c):
        x, y, z = c.p
        r = math.hypot(y - WY, z - cz)
        outside = (c.face == "east" and x > 0) or (c.face == "west" and x < 0)
        if not outside:
            return tone(C, 0.0)
        if r < WRAD - 0.1:
            return tone(C, 0.05)                                        # its rolled lower edge
        if abs(r - (r1 - 0.6)) < 0.5:
            return tone(C, 0.78)                                        # a streak round the valance
        return tone(C, 0.08 + 0.14 * smooth((y - 2) / 14))
    for s in (-1, 1):
        lo, hi = _x(0, s * (half - 0.5), s * half)
        arc(m, name + "_valance", (WY, cz), angles, WRAD - 0.6, r1, lo, hi, flat(C, 4), side,
            drop=("outer",), upright=True, inner=False)


def _front(m, ctx):
    """The raked fork, the front fender, the headlamp and the passing lamps, the brake calliper."""
    C = ctx.C
    m.group("fork")
    for s in (-1, 1):
        x = _x(0, s * (FX - 0.6), s * (FX + 0.6))
        rod(m, "slider", fork(-0.9), fork(8.0), 1.2, CHROME, x=x, depth=1.3)
        rod(m, "stanchion", fork(8.0), fork(12.0), 0.8, BAR, x=_x(0, s * (FX - 0.4), s * (FX + 0.4)), depth=0.8)
        # the fork covers: gloss black tins over the upper legs
        rod(m, "fork_cover", fork(11.5), fork(16.25), 1.7, flat(C, 4)(decal=lambda c: tone(C, 0.85 if c.face in ("up", "north") else
                                                                                           0.3 if c.face in ("east", "west") else 0.1)),
            x=_x(0, s * (FX - 0.85), s * (FX + 0.85)), depth=1.7)
        # the axle's chrome cap
        lo, hi = _lohi(s, FX + 0.6, FX + 1.0)
        m.box("axle_cap", (lo, WY - 0.6, ZF - 0.6), (hi, WY + 0.6, ZF + 0.6), CHROME)
    # the triple trees: black below, chrome on top
    rod(m, "lower_tree", fork(11.75, -2.3), fork(11.75, 1.0), 1.0, FRAME, x=(-FX - 0.9, FX + 0.9), depth=1.0)
    rod(m, "upper_tree", fork(16.5, -2.3), fork(16.5, 0.9), 0.8, CHROME, x=(-FX - 0.9, FX + 0.9), depth=0.8)
    # the front brake calliper on the left leg, behind the axle (the disc is the wheel's)
    m.box("calliper", (-FX + 0.2, WY - 0.5, ZF + 1.3), (-FX + 0.65, WY + 2.2, ZF + 3.0), solid("hd_engine", 0.6, 0.35, 0.1))

    # the front fender: short, gloss, its valances down over the tyre's shoulders
    m.group("front_fender")
    _fender(m, "front_fender", ctx, ZF, 2.2, [-67.5, -45, -22.5, 0, 22.5, 45], WRAD + 0.6, WRAD + 1.3)

    # the headlamp: a big octagonal chrome bucket, its lens a round glass in a bright bezel
    m.group("headlamp")
    hy, hz = HL

    def bucket(c):
        y = c.p[1]
        if c.face == "north":
            return tone("hd_chrome", 0.95 if y > hy else 0.72)           # the bezel's face
        if c.face == "south":
            return tone("hd_chrome", 0.3)
        if c.face == "up":
            return tone("hd_chrome", 0.92)
        if c.face == "down":
            return tone("hd_chrome", 0.14)
        if y > hy + 0.6:
            return tone("hd_chrome", 0.84)
        if y > hy - 0.5:
            return tone("hd_chrome", 0.18)                              # the dark horizon round its waist
        return tone("hd_chrome", 0.5)
    octa(m, "headlamp", (0, hy), HR, HR, 1.0, HL_FACE, hz + 1.9, flat("hd_chrome", 5), bucket, t=0.8)
    # its mount: a black bracket back to the lower tree
    m.box("lamp_mount", (-0.6, hy - 1.3, hz + 1.9), (0.6, hy - 0.1, fork(12.5, -0.5)[1]), FRAME)

    def lens(cx, cy, rr):
        def d(c):
            x, y = c.p[0] - cx, c.p[1] - cy
            r = math.hypot(x, y)
            if c.face != "north":
                return ("raw", (120, 110, 80, 255)) if r < rr - 0.2 else CLEAR
            if r > rr:
                return CLEAR
            if r < rr * 0.32:
                return ("raw", (255, 250, 230, 255) if x < 0 and y > 0 else (255, 240, 196, 255))   # the bulb, a glint
            if r > rr - 0.5:
                return ("raw", (214, 198, 150, 255))                    # the rim of the glass
            return ("raw", (236, 222, 176, 255))                        # the fluted glass round it
        return d
    m.group("lights")
    m.box("headlamp_lens", (-HR + 0.35, hy - HR + 0.35, HL_FACE - 0.25), (HR - 0.35, hy + HR - 0.35, HL_FACE),
          Paint("hd_lamp", 2, noise=0, light=False, glow=True, decal=lens(0, hy, HR - 0.4)))
    m.group("headlamp")

    # the passing lamps on a chrome light bar across the fork
    px, py, pz = PL
    by, bz = py - 1.75, pz + 2.4
    m.box("light_bar", (-px, by - 0.35, bz - 0.35), (px, by + 0.35, bz + 0.35), BAR)
    for s in (-1, 1):
        cx = s * px
        octa(m, "passing_lamp", (cx, py), PLR, PLR, 0.45, pz, pz + 1.9, flat("hd_chrome", 5), bucket_small(py), t=0.35)
        m.box("passing_stalk", (cx - 0.25, by, bz - 0.25), (cx + 0.25, py - PLR + 0.1, bz + 0.25), BAR)
        m.group("lights")
        m.box("passing_lens", (cx - PLR + 0.2, py - PLR + 0.2, pz - 0.2), (cx + PLR - 0.2, py + PLR - 0.2, pz),
              Paint("hd_lamp", 2, noise=0, light=False, glow=True, decal=lens(cx, py, PLR - 0.25)))
        m.group("headlamp")


def bucket_small(cy):
    def d(c):
        if c.face in ("north", "up"):
            return tone("hd_chrome", 0.92)
        if c.face in ("south", "down"):
            return tone("hd_chrome", 0.22)
        return tone("hd_chrome", 0.82 if c.p[1] > cy + 0.3 else 0.2 if c.p[1] > cy - 0.3 else 0.5)
    return d


def _bars(m, ctx):
    """The ape hangers: chrome risers, a cross brace, the bars swept out and back, grips, levers, mirrors."""
    m.group("bars")
    ty, tz = fork(16.9, -0.6)
    top = 29.6
    for s in (-1, 1):
        lo, hi = _lohi(s, 1.8, 3.2)
        m.box("riser_clamp", (lo, ty, tz - 0.7), (hi, ty + 1.0, tz + 0.7), CHROME)
        x0, x1 = _lohi(s, 2.2, 2.85)
        m.box("ape", (x0, ty + 1.0, tz - 0.33), (x1, top + 0.6, tz + 0.33), BAR)
        # out and back at 45 degrees from the top of the riser
        xr = s * 2.52
        L = 4.2
        lo, hi = sorted((xr, xr + s * L))
        m.box("bar", (lo, top, tz - 0.3), (hi, top + 0.6, tz + 0.3), BAR, rotation=("y", -s * 45, (xr, top, tz)))
        gx = xr + s * (L * math.cos(math.radians(45)) - 0.2)
        gz = tz + L * math.sin(math.radians(45))
        lo, hi = sorted((gx, gx + s * 0.9))
        m.box("bar", (lo, top, gz - 0.3), (hi, top + 0.6, gz + 0.3), BAR)
        # the switch housing, the grip, a chrome end cap
        lo, hi = sorted((gx + s * 0.6, gx + s * 1.5))
        m.box("switch", (lo, top - 0.25, gz - 0.55), (hi, top + 0.85, gz + 0.55), CHROME)

        def grip(c):
            if c.face in ("east", "west"):
                return tone("hd_rubber", 0.3)
            return tone("hd_rubber", 0.5 if math.floor(c.p[0] * 2) % 2 else 0.1)
        lo, hi = sorted((gx + s * 1.5, gx + s * 3.9))
        m.box("grip", (lo, top - 0.15, gz - 0.45), (hi, top + 0.75, gz + 0.45), flat("hd_rubber", 2)(decal=grip))
        lo, hi = sorted((gx + s * 3.9, gx + s * 4.2))
        m.box("grip_end", (lo, top - 0.1, gz - 0.4), (hi, top + 0.7, gz + 0.4), CHROME)
        lo, hi = sorted((gx + s * 1.0, gx + s * 3.8))
        m.box("lever", (lo, top + 0.15, gz - 1.25), (hi, top + 0.45, gz - 0.55), BAR)
        # the mirror: a stalk up from the switch housing, a round mirror (an octagon) facing back
        mx, mz = gx + s * 1.05, gz - 0.2
        m.box("mirror_stalk", (mx - 0.2, top + 0.85, mz - 0.2), (mx + 0.2, top + 3.4, mz + 0.2), BAR)

        def mirror(c):
            if c.face == "south":
                return tone("hd_glass", 0.85 if c.p[1] > top + 4.6 else 0.35)
            return tone("hd_chrome", 0.9 if c.face in ("up", "north") else 0.45)
        octa(m, "mirror", (mx, top + 4.55), 1.15, 1.15, 0.35, mz - 0.25, mz + 0.25, flat("hd_chrome", 5), mirror, t=0.3)
    m.box("ape_brace", (-2.2, 25.2, tz - 0.25), (2.2, 25.7, tz + 0.25), BAR)


def _lohi(s, a, b):
    """The x span between s * a and s * b as (lo, hi)."""
    return tuple(sorted((s * a, s * b)))


TZ0, TZ1 = -11.5, -0.75       # the tank's nose and tail (z)
TY0, TY1 = 13.6, 18.4         # its belly and crown (y)
TK = -4.25                    # where its sides start to draw in (z)


def _tank(m, ctx):
    """The teardrop tank, gloss black with a pinstriped panel each side, the chrome console and filler caps."""
    C, P = ctx.C, ctx.P
    m.group("tank")
    W1, W2 = 3.9, 2.0

    def tank(c):
        x, y, z = c.p
        ax = abs(x)
        if c.face == "down":
            return tone(C, 0.0)
        if c.face == "up" or y > TY1 - 0.05:
            if 1.6 < ax < 2.3:
                return tone(C, 0.95)                                   # the sky along its crown
            return tone(C, 0.55 if ax < 3.0 else 0.35)
        if c.face == "north":
            return tone(C, 0.4 if y > TY1 - 1.6 else 0.12)
        if c.face == "south":
            return tone(C, 0.1)
        # the sides: the pinstriped panel (an oval, two fine lines round it), the sky streak along the upper flank
        e = ((z + 7.1) / 4.2) ** 2 + ((y - 15.85) / 1.45) ** 2
        if 0.80 < e <= 1.0 or 0.36 < e <= 0.5:
            return tone(P, 0.85 if y > 15.85 else 0.55)
        if abs(y - (TY1 - 1.0)) < 0.5:
            return tone(C, 0.88)
        if y > TY1 - 1.0:
            return tone(C, 0.4)
        return tone(C, 0.03 + 0.2 * smooth((y - TY0) / (TY1 - TY0 - 1.0)))
    tp = flat(C, 4)
    # the front: a core, its crown, 45-degree edges along the top, a brow at the nose, a chin under it
    m.box("tank", (-W1, TY0, TZ0), (W1, TY1 - 1, TK), tp(decal=tank))
    m.box("tank", (-(W1 - 1), TY1 - 1, TZ0 + 1), (W1 - 1, TY1, TK), tp(decal=tank))
    for s in (-1, 1):
        plank(m, "tank_edge", "z", (s * (W1 - 1), TY1), (s * W1, TY1 - 1), (TZ0 + 0.3, TK), 0.75, tp, decal=tank, buried=True)
        plank(m, "tank_belly", "z", (s * (W1 - 1), TY0), (s * W1, TY0 + 1), (TZ0 + 0.3, TK), 0.75, tp, decal=tank, below=False, buried=True)
    plank(m, "tank_brow", "x", (TZ0, TY1 - 1), (TZ0 + 1, TY1), (-(W1 - 1) + 0.02, W1 - 1 - 0.02), 0.75, tp, decal=tank)
    # the tail: narrower, the sides drawing in at 22.5 degrees, a lid over the triangles between, a 45-degree end
    m.box("tank", (-W2, TY0 + 0.25, TK), (W2, TY1, TZ1 - 1), tp(decal=tank))
    taper = (W1 - W2) / math.tan(math.radians(22.5))
    for s in (-1, 1):
        plank(m, "tank_side", "y", (TK, s * W1), (TK + taper, s * W2), (TY0 + 0.25, TY1 - 1), 0.75, tp, decal=tank, below=s > 0)
        plank(m, "tank_lid", "y", (TK, s * (W1 - 0.05)), (TK + taper, s * (W2 - 0.05)), (TY1 - 1, TY1 - 0.25), 1.6, tp, decal=tank,
              below=s > 0, faces={"down": None, "west" if s > 0 else "east": None, "north": None})
    plank(m, "tank_tail", "x", (TZ1 - 1, TY1), (TZ1, TY1 - 1), (-W2 + 0.02, W2 - 0.02), 0.75, tp, decal=tank)
    m.box("tank", (-W2, TY0 + 0.25, TZ1 - 1), (W2, TY1 - 1, TZ1), tp(decal=tank))

    # the chrome console down the crown, a round speedometer in it, two filler caps either side of its nose
    def console(c):
        x, z = c.p[0], c.p[2]
        if c.face == "up":
            r = math.hypot(x, z + 5.0)
            if r < 1.0:
                if abs(x + (z + 5.0) * 0.6) < 0.35 and x < 0.2:
                    return ("raw", (210, 50, 40, 255))                  # the needle
                return ("raw", (238, 232, 214, 255))                   # the dial
            if r < 1.35:
                return tone("hd_chrome", 0.3)                          # its bezel's shadow
            return tone("hd_chrome", 0.95 if abs(x) < 0.6 else 0.75)
        return chrome_decal()(c)
    m.box("console", (-1.4, TY1, TZ0 + 2.6), (1.4, TY1 + 0.45, TZ1 - 1.6), flat("hd_chrome", 5)(decal=console))
    for s in (-1, 1):
        m.box("filler_cap", (s * 2.3 - 0.55, TY1, TZ0 + 2.1), (s * 2.3 + 0.55, TY1 + 0.4, TZ0 + 3.2),
              flat("hd_chrome", 5)(decal=lambda c: tone("hd_chrome", 0.95 if c.face == "up" else 0.5)))


def _frame(m, ctx):
    """The black frame: the steering neck, the down tubes and the cradle under the engine, the backbone, the swingarm,
    the belt on the left, the forward pegs."""
    m.group("frame")
    rod(m, "neck", fork(10.25, -2.2), fork(17.0, -2.2), 1.6, FRAME, x=(-0.8, 0.8), depth=1.6)
    ny, nz = fork(10.5, -2.2)
    m.box("backbone", (-0.5, 13.0, nz + 0.4), (0.5, 14.0, 6.0), FRAME)
    for s in (-1, 1):
        lo, hi = _lohi(s, 0.9, 1.75)
        rod(m, "down_tube", (ny, nz - 0.2), (2.6, -9.6), 0.85, FRAME, x=(lo, hi))
        m.box("cradle", (lo, 1.9, -9.6), (hi, 2.75, 5.0), FRAME)
        # the swingarm: from its pivot behind the transmission to the axle
        lo, hi = _lohi(s, HW + 0.35, HW + 1.05)
        m.box("swingarm", (lo, WY - 0.75, 4.8), (hi, WY + 0.75, ZR + 0.7), FRAME)
        m.box("axle_cap", (min(s * (HW + 1.05), s * (HW + 1.4)), WY - 0.55, ZR - 0.55), (max(s * (HW + 1.05), s * (HW + 1.4)), WY + 0.55, ZR + 0.55), CHROME)
        # the forward pegs: a black mount on the down tube, a chrome peg with a rubber top
        lo, hi = _lohi(s, 1.75, 3.6)
        m.box("peg_mount", (lo, 5.3, -11.4), (hi, 6.1, -10.6), FRAME)
        lo, hi = _lohi(s, 3.6, 6.4)

        def peg(c):
            if c.face == "up":
                return tone("hd_rubber", 0.45 if math.floor(c.p[0] * 2) % 2 else 0.12)
            return bar_decal(c)
        m.box("peg", (lo, 5.2, -11.6), (hi, 6.2, -10.4), flat("hd_chrome", 5)(decal=peg))
    m.box("seat_post", (-0.6, 2.7, 4.8), (0.6, 13.0, 6.0), FRAME)
    m.box("pivot", (-HW - 1.05, WY - 0.9, 4.2), (HW + 1.05, WY + 0.9, 5.6), FRAME)
    # the rear calliper on the left, the brake and shift pedals
    m.box("calliper", (-HW - 0.35, WY + 0.6, ZR - 3.0), (-HW + 0.1, WY + 2.2, ZR - 1.2), solid("hd_engine", 0.6, 0.35, 0.1))
    rod(m, "brake_pedal", (5.7, -10.0), (5.7, -13.6), 0.5, BAR, x=(5.0, 5.5))
    m.box("brake_pad", (4.7, 5.4, -14.2), (6.0, 5.95, -13.3), BAR)
    rod(m, "shift_lever", (5.7, -10.0), (5.7, -13.6), 0.5, BAR, x=(-5.5, -5.0))
    m.box("shift_peg", (-6.0, 5.6, -14.0), (-4.6, 6.2, -13.4), BAR)
    # the belt on the left: a black band from the transmission's pulley to the rear wheel's, under a black guard
    m.box("belt", (-HW - 0.3, WY + 0.75, 3.0), (-HW + 0.05, WY + 1.35, ZR), solid("hd_rubber", 0.4, 0.25, 0.1))
    m.box("belt", (-HW - 0.3, WY - 1.35, 3.0), (-HW + 0.05, WY - 0.75, ZR), solid("hd_rubber", 0.4, 0.25, 0.1))
    m.box("pulley", (-HW - 0.35, WY - 2.6, ZR - 2.6), (-HW + 0.05, WY + 2.6, ZR + 2.6), solid("hd_engine", 0.6, 0.25, 0.1))


V_BASE = {"front": (8.4, -5.6), "rear": (8.4, -1.4)}       # each cylinder's foot (y, z)


def _engine(m, ctx):
    """The V-twin: black crankcase and transmission, the chrome primary and derby covers on the left, the cam cover on
    the right, two finned cylinders leaning 22.5 degrees fore and aft, chrome rocker boxes and pushrod tubes, the
    big round air cleaner on the right."""
    m.group("engine")

    def case(c):
        y = c.p[1]
        if c.face == "up":
            return tone("hd_engine", 0.7)
        if c.face == "down":
            return tone("hd_engine", 0.05)
        if math.floor(y) == 5:
            return tone("hd_engine", 0.1)                               # the joint round the case
        return tone("hd_engine", 0.5 if y > 6 else 0.32)
    ep = flat("hd_engine", 3)
    m.box("crankcase", (-2.3, 3.6, -8.3), (2.3, 8.6, 1.6), ep(decal=case))
    m.box("crankcase", (-2.3, 2.6, -7.3), (2.3, 3.6, 0.6), ep(decal=case))
    edge = lambda c: tone("hd_engine", 0.62 if c.face == "up" else 0.3)
    plank(m, "crankcase_edge", "x", (-8.3, 3.6), (-7.3, 2.6), (-2.25, 2.25), 0.75, ep, decal=edge, below=False)
    m.box("transmission", (-2.0, 3.6, 1.6), (2.0, 8.0, 5.0), ep(decal=case))

    # the primary cover on the left: a long chrome cover from the crank back past the transmission, its ends bevelled,
    # a round derby cover and an oval inspection cover painted on its face
    def prim(c):
        if c.face == "west":
            y, z = c.p[1], c.p[2]
            r = math.hypot(y - 5.9, z + 2.6)
            if r < 1.25:
                return tone("hd_chrome", 0.98 if y > 5.9 else 0.7)       # the derby cover
            if r < 1.65:
                return tone("hd_chrome", 0.2)                          # its ring of shadow
            if ((z - 2.4) / 1.4) ** 2 + ((y - 6.9) / 0.85) ** 2 < 1:
                return tone("hd_chrome", 0.95)                         # the inspection cover
            return tone("hd_chrome", 0.84 if y > 7.4 else 0.18 if y > 6.6 else 0.58 if y > 4.6 else 0.42)
        return chrome_decal()(c)
    pp = flat("hd_chrome", 5)
    m.box("primary", (-3.15, 3.4, -3.9), (-2.3, 8.0, 4.1), pp(decal=prim))
    plank(m, "primary_edge", "x", (-5.1, 6.8), (-3.9, 8.0), (-3.13, -2.32), 0.8, pp, decal=prim)
    plank(m, "primary_edge", "x", (4.1, 8.0), (5.3, 6.8), (-3.13, -2.32), 0.8, pp, decal=prim)
    m.box("primary", (-3.15, 3.4, -5.1), (-2.3, 6.8, -3.9), pp(decal=prim))
    m.box("primary", (-3.15, 3.4, 4.1), (-2.3, 6.8, 5.3), pp(decal=prim))

    # the cam cover on the right: a chrome cone (an octagon) low ahead of the vee
    def cam(c):
        if c.face == "east":
            r = math.hypot(c.p[1] - 6.1, c.p[2] + 5.4)
            return tone("hd_chrome", 0.98 if r < 0.5 else 0.85 if c.p[1] > 6.1 else 0.5)
        return chrome_decal()(c)
    octa(m, "cam_cover", (-5.4, 6.1), 1.9, 1.7, 0.6, 2.3, 2.85, flat("hd_chrome", 5), cam, axis="x", t=0.5)

    # the cylinders: a black barrel ringed by fins with polished edges, a finned head, a chrome rocker box
    def fins(hi_t, lo_t):
        def d(c):
            if c.face == "up":
                return tone("hd_engine", 0.35)
            if c.face == "down":
                return tone("hd_engine", 0.0)
            return tone("hd_chrome", hi_t if c.face in ("north", "west") else lo_t)   # the polished edge
        return flat("hd_engine", 2)(decal=d)
    barrel_fin, head_fin = fins(0.9, 0.62), fins(0.95, 0.7)
    core = solid("hd_engine", 0.3, 0.14, 0.02)
    for cname, sgn in (("front", -1), ("rear", 1)):
        y0, z0 = V_BASE[cname]
        rot = ("x", 22.5 * sgn, (0, y0, z0))
        m.box("barrel", (-1.3, y0, z0 - 1.3), (1.3, y0 + 5.2, z0 + 1.3), core, rotation=rot)
        for k in range(4):
            fy = y0 + 0.55 + k * 0.85
            m.box("fin", (-2.0, fy, z0 - 2.0), (2.0, fy + 0.42, z0 + 2.0), barrel_fin, rotation=rot)
        for k in range(2):
            fy = y0 + 4.0 + k * 0.75
            m.box("head_fin", (-2.3, fy, z0 - 2.3), (2.3, fy + 0.42, z0 + 2.3), head_fin, rotation=rot)
        m.box("rocker_box", (-1.8, y0 + 5.2, z0 - 1.9), (1.8, y0 + 6.1, z0 + 1.9), chrome(), rotation=rot)
        m.box("rocker_cap", (-1.2, y0 + 6.1, z0 - 1.2), (1.2, y0 + 6.45, z0 + 1.2), chrome(), rotation=rot)
    # the pushrod tubes: two chrome tubes up the right side of each cylinder, from the cam cover
    for (y0, z0), sgn in ((V_BASE["front"], -1), (V_BASE["rear"], 1)):
        rot = ("x", 22.5 * sgn, (0, y0, z0))
        x0 = 1.95
        m.box("pushrod", (x0, y0 - 1.0, z0 - 0.55 * sgn - 0.25), (x0 + 0.5, y0 + 4.1, z0 - 0.55 * sgn + 0.25), BAR, rotation=rot)

    # the air cleaner: a big round chrome cover on the right in the vee (an octagon), a pressed ring, a centre bolt
    cy, cz = 12.0, -3.5

    def cleaner(c):
        if c.face == "east":
            r = math.hypot(c.p[1] - cy, c.p[2] - cz)
            if r < 0.55:
                return tone("hd_chrome", 0.3)                         # the bolt
            if 1.55 < r < 1.95:
                return tone("hd_chrome", 0.35)                        # the pressed ring
            if r > 2.55:
                return tone("hd_chrome", 0.98 if c.p[1] > cy else 0.6)   # the rolled rim
            return tone("hd_chrome", 0.92 if c.p[1] > cy + 0.3 else 0.75)
        return chrome_decal()(c)
    octa(m, "air_cleaner", (cz, cy), 3.0, 3.0, 0.95, 2.0, 3.3, flat("hd_chrome", 5), cleaner, axis="x", t=0.8)
    m.box("cleaner_back", (1.3, cy - 1.5, cz - 1.5), (2.0, cy + 1.5, cz + 1.5), ENGINE)


def _exhaust(m, ctx):
    """The shotgun pipes on the right: each header down out of its head, two long parallel chrome pipes past the rear
    axle, open ends."""
    m.group("exhaust")
    px = PIPE_X
    w = 0.7                                    # half thickness
    lo_y, hi_y = PIPES
    pipe = flat("hd_chrome", 5)(decal=lambda c: tone("hd_chrome", 0.95 if c.face == "up" else 0.82 if c.face == "north" else
                                                      0.72 if c.p[1] > (c.lo[1] + c.hi[1]) / 2 + 0.2 else 0.3 if c.face != "down" else 0.12))
    # the front header: out of the front head's right side, then down in front of the engine to the lower pipe
    fz = -9.35
    m.box("header", (1.2, 11.2, fz - 0.6), (px + w, 12.4, fz + 0.6), pipe)
    m.box("header", (px - w, lo_y - w, fz - w), (px + w, 11.2, fz + w), pipe)
    # the rear header: out of the rear head's right side, down behind the air cleaner to the upper pipe
    rz = 1.05
    m.box("header", (1.4, 11.2, rz - 0.6), (px + w, 12.4, rz + 0.6), pipe)
    m.box("header", (px - w, hi_y - w, rz - w), (px + w, 11.2, rz + w), pipe)
    for y, z0 in ((lo_y, fz - w), (hi_y, rz - w)):
        m.box("pipe", (px - w, y - w, z0), (px + w, y + w, PIPE_END - 0.6), pipe)

        def tip(c, y=y):
            if c.face == "south":
                if abs(c.p[1] - y) < 0.45 and abs(c.p[0] - px) < 0.45:
                    return tone("hd_rubber", 0.0)                      # the open end
                return tone("hd_chrome", 0.55)
            return chrome_decal()(c)
        m.box("pipe_tip", (px - w - 0.15, y - w - 0.15, PIPE_END - 0.6), (px + w + 0.15, y + w + 0.15, PIPE_END), flat("hd_chrome", 5)(decal=tip))
    # two clamps holding them together, a hanger up to the frame
    for z in (6.0, 15.0):
        m.box("pipe_clamp", (px - w - 0.1, lo_y - 0.25, z), (px + w + 0.1, hi_y + 0.25, z + 0.6), FRAME)
    m.box("pipe_hanger", (HW + 1.05, 5.8, 15.0), (px - w, 6.4, 15.6), FRAME)


def _saddle(m, ctx):
    """The low scooped solo saddle (a nose on the tank's tail, a dished pan, a raised back), the pillion pad, the sissy
    bar with its pad."""
    L = ctx.L
    m.group("saddle")
    s0, s1, s2 = -1.2, 1.8, 6.6               # its nose, where the pan is full width, its back (z)
    yb = 11.9

    def leather(c):
        x, y, z = c.p
        ax = abs(x)
        if c.face == "down":
            return tone(L, 0.0)
        if c.face == "up":
            if abs(ax - 2.0) < 0.3 and z > s1:
                return tone(L, 0.2)                                       # the stitched seams
            return tone(L, 0.78 if z > s2 - 1.0 or z < s1 - 0.5 else 0.6)
        if y < yb + 0.55:
            return tone(L, 0.12)                                          # the welt, stitched
        if c.face in ("east", "west") and abs(y - (yb + 1.0)) < 0.3:
            return tone(L, 0.62)                                          # a stitched line round it
        return tone(L, 0.35)
    lp = flat(L, 3)
    m.box("saddle", (-1.6, yb + 0.4, s0), (1.6, SEAT + 1.2, s1), lp(decal=leather))
    m.box("saddle", (-2.9, yb, s1), (2.9, SEAT, s2), lp(decal=leather))
    for s in (-1, 1):
        plank(m, "saddle_flare", "y", (s1 - 1.3, s * 1.6), (s1, s * 2.9), (yb + 0.4, SEAT), 0.6, lp, decal=leather, below=s > 0)
        plank(m, "saddle_edge", "z", (s * 2.9, SEAT), (s * 3.5, SEAT - 0.6), (s1, s2), 0.5, lp, decal=leather, buried=True)
        lo, hi = _lohi(s, 2.9, 3.5)
        m.box("saddle", (lo, yb, s1), (hi, SEAT - 0.6, s2), lp(decal=leather))
    # the nose rises to the tank, the back to a low cantle
    plank(m, "saddle_nose", "x", (s1 - 0.6, SEAT + 1.2), (s1 + 0.6, SEAT), (-1.58, 1.58), 0.6, lp, decal=leather)
    plank(m, "saddle_cantle", "x", (s2 - 1.1, SEAT), (s2, SEAT + 1.1), (-2.88, 2.88), 0.6, lp, decal=leather)
    m.box("saddle", (-2.9, yb, s2), (2.9, SEAT + 1.1, s2 + 0.5), lp(decal=leather))

    # the pillion pad on the fender
    p0, p1 = 7.6, 11.6

    def pad(c):
        if c.face == "up":
            return tone(L, 0.2 if math.floor(c.p[2] * 1.2) % 3 == 0 else 0.7)   # pleats
        return leather(c)
    m.box("pillion", (-2.2, PILLION - 1.4, p0), (2.2, PILLION, p1), lp(decal=pad))
    m.box("pillion_base", (-1.6, 12.4, p0 + 0.5), (1.6, PILLION - 1.4, p1 - 0.5), FRAME)

    # the sissy bar: two chrome uprights from the fender struts, a loop over the top, the pad on them
    sz = 12.3
    for s in (-1, 1):
        lo, hi = _lohi(s, 2.35, 2.85)
        m.box("sissy_bar", (lo, 10.2, sz), (hi, 24.6, sz + 0.5), BAR)
    m.box("sissy_bar", (-2.85, 24.6, sz), (2.85, 25.1, sz + 0.5), BAR)

    def back_pad(c):
        if c.face == "north":
            return tone(L, 0.25 if math.floor(c.p[1] * 1.2) % 3 == 0 else 0.62)
        return leather(c)
    m.box("sissy_pad", (-2.2, 18.0, sz - 0.9), (2.2, 22.6, sz), lp(decal=back_pad))


def _rear(m, ctx):
    """The long rear fender, its struts, the tail lamp, the plate, two bullet turn signals, the side covers."""
    C, L = ctx.C, ctx.L
    m.group("rear")
    _fender(m, "rear_fender", ctx, ZR, 2.7, [-67.5, -45, -22.5, 0, 22.5, 45, 67.5, 90, 112.5], WRAD + 0.75, WRAD + 1.5)
    # the fender struts: chrome bars each side from the swingarm's end up over the fender
    for s in (-1, 1):
        lo, hi = _lohi(s, 2.7, 3.25)
        rod(m, "fender_strut", (WY + 0.4, ZR - 0.2), (WY + 5.9, ZR - 2.3), 0.9, CHROME, x=(lo, hi))
        m.box("fender_strut", (lo, WY + 5.0, ZR - 6.2), (hi, WY + 5.9, ZR - 1.8), CHROME)

    # the tail lamp: a chrome housing on the fender's back, a round red lens
    ty, tz = TAIL_LAMP
    m.box("tail_lamp", (-1.3, ty - 1.3, tz - 1.4), (1.3, ty + 1.3, tz),
          flat("hd_chrome", 5)(decal=lambda c: tone("hd_chrome", 0.9) if c.face == "south" else chrome_decal()(c)))

    def tail_lens(c):
        r = math.hypot(c.p[0], c.p[1] - ty)
        if r > 1.15:
            return CLEAR
        return ("raw", (255, 96, 84, 255)) if r < 0.5 else ("raw", (196, 26, 32, 255))
    m.group("lights")
    m.box("tail_lens", (-1.2, ty - 1.2, tz), (1.2, ty + 1.2, tz + 0.2), Paint("hd_red", 2, noise=0, light=False, glow=True, decal=tail_lens))
    m.group("rear")
    # the bullet turn signals either side of it
    for s in (-1, 1):
        lo, hi = _lohi(s, 2.9, 4.2)
        m.box("signal_stalk", (lo, ty - 0.2, tz - 2.2), (hi, ty + 0.2, tz - 1.8), BAR)
        lo, hi = _lohi(s, 4.0, 5.0)
        m.box("signal", (lo, ty - 0.5, tz - 2.6), (hi, ty + 0.5, tz - 0.9), CHROME)
        m.box("signal_lens", (lo + 0.1, ty - 0.4, tz - 0.9), (hi - 0.1, ty + 0.4, tz - 0.6),
              flat("hd_amber", 2)(decal=lambda c: tone("hd_amber", 0.8 if c.face == "south" else 0.5)))
    # the plate under it: a chrome frame, the blank plate (vehicles.yml plates draws the number on it)
    py, pz = PLATE

    def plate(c):
        if c.face == "south":
            if abs(c.p[0]) > 2.6 or abs(c.p[1] - py) > 1.3:
                return tone("hd_chrome", 0.8)
            return tone("hd_white", 0.85)
        return tone("hd_chrome", 0.55)
    m.box("plate", (-3.0, py - 1.7, pz - 0.3), (3.0, py + 1.7, pz), flat("hd_chrome", 5)(decal=plate))
    m.box("plate_bracket", (-0.5, py + 1.7, pz - 1.5), (0.5, py + 2.3, pz - 0.3), FRAME)

    # the side covers under the saddle: gloss black, a chrome oil tank cap on the right
    for s in (-1, 1):
        lo, hi = _lohi(s, 1.6, 2.9)
        m.box("side_cover", (lo, 8.0, 2.4), (hi, 11.9, 7.8), flat(C, 4)(decal=gloss(C, 8.0, 11.9)))
    m.box("oil_cap", (2.9, 10.6, 3.4), (3.3, 11.4, 4.2), CHROME)


def _bags(m, ctx):
    """The black leather saddlebags: a box with a rounded bottom edge, a lid, two buckled straps, chrome studs along the
    lid and a round concho, a fringe hanging under it."""
    L = ctx.L
    m.group("bags")
    xi, xo, yb, yt, z0, z1 = BAG

    def bag(c):
        x, y, z = c.p
        if c.face == "down":
            return tone(L, 0.0)
        straps = abs(z - (z0 + 2.3)) < 0.5 or abs(z - (z1 - 2.3)) < 0.5
        outer = (c.face == "east" and x > 0) or (c.face == "west" and x < 0)
        if outer:
            # the round chrome concho in the middle, studs in a row under the lid's edge
            r = math.hypot(z - (z0 + z1) / 2, y - (yb + 2.4))
            if r < 0.9:
                return tone("hd_chrome", 0.98 if y > yb + 2.4 else 0.7)
            if r < 1.3:
                return tone(L, 0.05)
            if abs(y - (yt - 1.6)) < 0.5 and math.floor(z) % 2 == 0 and not straps:
                return tone("hd_chrome", 0.9)
        if straps and c.face in ("east", "west", "up"):
            if abs(y - (yt - 2.6)) < 0.5 and outer:
                return tone("hd_chrome", 0.85)                          # the buckle
            return tone(L, 0.16)
        if c.face == "up":
            return tone(L, 0.7)
        if y > yt - 1.1:
            return tone(L, 0.55)                                        # the lid
        if abs(y - (yt - 1.1)) < 0.5:
            return tone(L, 0.05)
        return tone(L, 0.32 if y > yb + 1.0 else 0.22)
    bp = flat(L, 3)
    for s in (-1, 1):
        lo, hi = _lohi(s, xi, xo)
        m.box("saddlebag", (lo, yb + 0.9, z0), (hi, yt, z1), bp(decal=bag))
        lo2, hi2 = _lohi(s, xi, xo - 0.9)
        m.box("saddlebag", (lo2, yb, z0), (hi2, yb + 0.9, z1), bp(decal=bag))
        plank(m, "saddlebag_edge", "z", (s * (xo - 0.9), yb), (s * xo, yb + 0.9), (z0 + 0.02, z1 - 0.02), 0.6, bp, decal=bag,
              below=False, buried=True)
        # the lid overhangs a little
        lo, hi = _lohi(s, xi - 0.1, xo + 0.25)
        m.box("bag_lid", (lo, yt - 0.1, z0 - 0.25), (hi, yt + 0.4, z1 + 0.25), bp(decal=lambda c: tone(L, 0.78 if c.face == "up" else 0.4)))

        # the fringe: a thin cut-out sheet hanging from under the lid's edge on the outer face
        def fringe(c):
            z, y = c.p[2], c.p[1]
            k = math.floor((z - z0) * 2)
            if c.face not in ("east", "west"):
                return CLEAR
            length = 2.6 + 0.8 * ((k * 7) % 3) / 2
            if k % 2 or y < yb - length + 1.9:
                return CLEAR
            return tone(L, 0.6 if y > yb + 1.2 else 0.4)
        fx = s * (xo + 0.05)
        lo, hi = sorted((fx, fx + s * 0.2))
        m.box("fringe", (lo, yb - 1.6, z0 + 0.6), (hi, yb + 2.0, z1 - 0.6), Paint(L, 3, noise=0, rim=0, ao=0, grad=0, decal=fringe),
              faces={f: None for f in ("up", "down", "north", "south")})


ALL = {
    "harley_cruiser": harley_cruiser,
    "wheel_harley": wheel_harley,
}
