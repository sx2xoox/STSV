"""
The donation vehicle 할리데이비슨 (harley_cruiser): a big American V-twin touring bagger, heavy, wide and low, gloss
black and chrome. The name is the owner's choice; the drawing is generic: no badge, no logo, no lettering anywhere (the
tank carries pinstripes only).

Drawn like the other donation vehicles (models/vehicles_donation_sidecar_bike.py, whose angled-panel helpers it uses:
plank, arc, octa; docs/ART_STYLE.md): 16 px a block, the body drawn at its real size and shrunk by 2 (BModel scale 2),
shown at vehicle.body-scale 2; the wheel a model of its own at 1. No pixel-staircase curves: round or sloped things are
a few clean boxes and flat panels turned 22.5 or 45 degrees about one axis. Thin parts are half-pixel boxes; the detail
is painted (world-space decals): the gloss black's sky streaks, the chrome's bright band over a dark horizon, the
fins' polished edges, the pinstripes, the seat's stitching, the latches, the lamps' insides.

Drawn coordinates: 16 px a block, the bike's ground centre at (0, 0, 0), front = north (-z), +x = its RIGHT side.

Its look, front to back:
  * a big fork-mounted batwing fairing (a wide octagonal shell, a chrome-ringed nose), the round chrome headlamp in its
    nose, a short smoked windshield over it, two round passing lamps under it on stalks from the fork;
  * a raked fork (chrome sliders, black covers), a deep valanced front fender hugging the fat front tyre;
  * wide, low pull-back bars: a chrome bar across the top clamp, swept out and back to the grips, a mirror each side;
  * a wide, fat, tall gloss black tank with a pinstriped panel each side and a chrome dash console down its crown;
  * the big V-twin: black crankcase and transmission, two cylinders in a 45-degree vee with black fins and polished
    edges, chrome rocker boxes and pushrod tubes, a big round chrome air cleaner on the right, a wide chrome primary
    cover on the left, a chrome cam cover; rider floorboards each side, the passenger's behind;
  * twin fat chrome pipes down the right, under the saddlebag to past the rear fender, open ends;
  * a low, wide, thick two-up seat (the rider's dished pan, a raised pillion) in black leather, stitched;
  * big hard saddlebags in gloss black with chrome latches and a chrome line under the lid, a tour-pack trunk behind
    the pillion with a backrest pad;
  * a deep valanced rear fender with a round tail lamp, the plate under it, two bullet turn signals;
  * black frame and swingarm, the belt on the left, fat tyres on solid gloss black disc wheels with polished chrome
    lips (wheel_harley).

Riders: the rider low in the seat (seat 0), the passenger on the pillion against the tour pack's pad (seat 1). Paint is
an argument: colour (the tank, the fenders, the fairing, the bags, the trunk), pin (the pinstripes), leather.
"""

import math
from types import SimpleNamespace

from stsv_assets.bake import BModel, Paint, cyl
from stsv_assets.palette import MATERIALS, PALETTE, REMAP, build_ramp
from stsv_assets import presets
from models.vehicles_road import rod
from models.vehicles_donation_sidecar_bike import plank, arc, octa, smooth, _x, CLEAR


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
_ramp("hd_leather", 60, 0.006, 0.38, 0.30, 7, False)    # black leather
_ramp("hd_pin", 80, 0.010, 0.82, 0.20, 4, False)        # the silver pinstripe
_ramp("hd_rubber", 260, 0.008, 0.31, 0.22, 6, False)
_ramp("hd_lamp", 88, 0.070, 0.90, 0.14, 4, True)        # warm lamp glass
_ramp("hd_red", 25, 0.200, 0.48, 0.36, 5, True)         # tail lamp glass
_ramp("hd_amber", 62, 0.170, 0.72, 0.24, 4, True)       # turn signal glass
_ramp("hd_white", 90, 0.012, 0.90, 0.12, 4, False)      # the plate, the dials
_ramp("hd_glass", 215, 0.030, 0.80, 0.24, 3, False)     # mirror glass
_ramp("hd_smoke", 230, 0.020, 0.36, 0.30, 5, False)     # the smoked windshield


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

WY, WRAD = 8.0, 8.0           # wheel centre height, tyre radius (wheel-radius 0.5 block)
HW = 2.7                      # the tyre's half width (fat: 5.4 px)
RI = 5.4                      # the disc wheel's radius (the tyre's bead)
ZF, ZR = -22.0, 19.0          # the axles
RAKE = 22.5
FD = (math.cos(math.radians(RAKE)), math.sin(math.radians(RAKE)))     # up the fork: (dy, dz)
FF = (math.sin(math.radians(RAKE)), -math.cos(math.radians(RAKE)))    # across the fork, forward: (dy, dz)
FX = 3.95                     # the fork legs' middle (x, each side)


def fork(t, off=0.0):
    """A point (y, z) t px up the fork from the front axle, off px forward of its line."""
    return (WY + t * FD[0] + off * FF[0], ZF + t * FD[1] + off * FF[1])


FAIR = (23.5, -19.5, -15.5)   # the batwing: its middle (y), its face and its back (z)
HL = 23.5                     # the headlamp's middle (y)
HR = 3.0                      # its half size
HL_FACE = -21.4               # its bezel's face (z): the lens box runs HL_FACE - 0.25 .. HL_FACE
PL = (5.9, 16.6, -20.6)       # the passing lamps: x (each side), middle y, lens box back z (the lens runs z - 0.2 .. z)
PLR = 1.5
SEAT = 16.5                   # the rider's pan (where the rider sits)
PILLION = 18.5                # the pillion's top
TAIL_LAMP = (15.0, 26.4)      # the tail lamp's middle (y), its lens box's front (z): the lens is 26.4 .. 26.6
PLATE = (10.0, 29.0)          # the plate's middle (y) and its face (z): vehicles.yml plates
PIPE_X = 4.85                 # the twin pipes' middle (x)
PIPES = (4.3, 6.55)           # their middles (y): lower (front cylinder), upper (rear cylinder)
PIPE_W = 1.0                  # their half thickness (fat)
PIPE_END = 28.5
BAG = (4.4, 9.6, 8.2, 16.2, 10.0, 25.0)    # each saddlebag: x in, x out, y bottom, y top, z front, z back
TRUNK = (5.4, 20.2, 27.0, 18.6, 25.6)      # the tour pack: half width, y bottom, y top, z front, z back


# ================================================================================================
# Paints
# ================================================================================================

def _outline(inside, a, b):
    """True on the texel at (a, b) (texel centres, 1 px apart) that is inside a shape with a neighbour outside it: a
    clean one-texel line round the shape."""
    if not inside(a, b):
        return False
    return not all(inside(a + da, b + db) for da, db in ((1, 0), (-1, 0), (0, 1), (0, -1)))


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
    """A chrome tube: lit top and front, dark underneath."""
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
    lighter band over it, the top lit."""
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


def _lohi(s, a, b):
    """The x span between s * a and s * b as (lo, hi)."""
    return tuple(sorted((s * a, s * b)))


# ================================================================================================
# The wheel: 16 px (1 block) across, 5.4 px wide
# ================================================================================================

def wheel_harley(name="wheel_harley"):
    """A fat round-shouldered tyre (sixteen panels) round a solid gloss black disc wheel with a polished
    chrome lip and a chrome hub cap; a chrome brake disc on its left."""
    m = BModel(name, shift=(8, 8, 8), floor=None)
    R = WRAD

    def tyre(c):
        x, y, z = c.p
        r = math.hypot(y, z)
        if c.face in ("east", "west"):
            if r > R - 0.7:
                return tone("hd_rubber", 0.05)
            if r < RI + 0.6:
                return tone("hd_rubber", 0.18)                    # the bead
            return tone("hd_rubber", 0.42 if y > 0 else 0.3)      # the wall, lit along its top
        # the crown: rounded shoulders (darker at the edges), a tread down its middle
        if abs(x) > HW - 0.7:
            return tone("hd_rubber", 0.2)
        return tone("hd_rubber", 0.0 if (c.u + (x > 0)) % 3 == 0 else 0.3)
    angles = [k * 22.5 for k in range(16)]
    arc(m, "tyre", (0.0, 0.0), angles, RI, R, -HW, HW, flat("hd_rubber", 2), tyre, ends=(False, False), inner=False)

    def face(c):
        y, z = c.p[1], c.p[2]
        r = math.hypot(y, z)
        if c.face not in ("east", "west"):
            return tone("hd_chrome", 0.5)
        if r > RI - 1.0:
            return tone("hd_chrome", 0.98 if y > 0.5 else 0.62)        # the polished lip
        if r < 1.2:
            return tone("hd_chrome", 0.95)                           # the hub cap
        if r < 2.1:
            return tone("hd_chrome", 0.35)                           # the hub's shadow
        return tone("hd_black", 0.3 if y > 1.8 else 0.0)           # the gloss black disc
    p = Paint("hd_chrome", 4, noise=0, rim=0, ao=0, grad=0, decal=face)
    cyl(m, "disc", (0, 0), 2 * RI + 0.6, -HW + 0.45, HW - 0.45, p, axis="x")

    # the brake disc on the left: a thin chrome disc just outside the wheel face
    def rotor(c):
        y, z = c.p[1], c.p[2]
        r = math.hypot(y, z)
        if c.face not in ("east", "west"):
            return tone("hd_chrome", 0.5)
        if r < 2.0:
            return tone("hd_black", 0.1)                            # the carrier
        return tone("hd_chrome", 0.7 if y > 0.6 else 0.5)
    cyl(m, "rotor", (0, 0), 7.0, -HW - 0.25, -HW + 0.45, Paint("hd_chrome", 4, noise=0, rim=0, ao=0, grad=0, decal=rotor), axis="x")
    m.display = presets.furniture(gui_scale=0.55)
    return m


# ================================================================================================
# The bike
# ================================================================================================

def harley_cruiser(colour="hd_black", pin="hd_pin", leather="hd_leather", name="harley_cruiser"):
    m = BModel(name, shift=(8, 8, 8), scale=2.0)
    ctx = SimpleNamespace(C=colour, P=pin, L=leather)
    _front(m, ctx)
    _fairing(m, ctx)
    _bars(m, ctx)
    _tank(m, ctx)
    _frame(m, ctx)
    _engine(m, ctx)
    _exhaust(m, ctx)
    _seat(m, ctx)
    _rear(m, ctx)
    _bags(m, ctx)
    _trunk(m, ctx)
    m.display = presets.furniture(gui_scale=0.35)
    return m


def _fender(m, name, ctx, cz, half, angles, r1, r2, deep):
    """A deep gloss fender round the wheel at (WY, cz): a crown of panels (a pinstripe each side of its middle) and a
    valance each side down over the tyre's wall to radius `deep`."""
    C, P = ctx.C, ctx.P

    def crown(c):
        x, y, z = c.p
        ax = abs(x)
        if c.face in ("east", "west"):
            return tone(C, 0.12 + 0.16 * smooth((y - 2) / 18))
        if c.face in ("down", "north", "south") and math.hypot(y - WY, z - cz) < r1 + 0.2:
            return tone(C, 0.0)                                         # its underside
        if 1.3 < ax < 1.8:
            return tone(P, 0.3)                                         # the pinstripes
        if ax < 1.3:
            return tone(C, 0.72 if ax < 0.6 else 0.42)                  # the sky down its crown
        return tone(C, 0.3 if ax < half - 0.6 else 0.12)
    arc(m, name, (WY, cz), angles, r1, r2, -half, half, flat(C, 4), crown)

    def side(c):
        x, y, z = c.p
        r = math.hypot(y - WY, z - cz)
        outside = (c.face == "east" and x > 0) or (c.face == "west" and x < 0)
        if not outside:
            return tone(C, 0.0)
        if r < deep + 0.7:
            return tone("hd_chrome", 0.8 if y > WY else 0.5)            # a chrome trim along its lower edge
        if abs(r - (r1 - 0.9)) < 0.5:
            return tone(C, 0.78)                                        # a streak round the valance
        return tone(C, 0.08 + 0.14 * smooth((y - 2) / 18))
    for s in (-1, 1):
        lo, hi = _x(0, s * (half - 0.45), s * half)
        arc(m, name + "_valance", (WY, cz), angles, deep, r1, lo, hi, flat(C, 4), side,
            drop=("outer",), upright=True, inner=False)


def _front(m, ctx):
    """The raked fork, the deep front fender, the passing lamps, the brake calliper."""
    C = ctx.C
    m.group("fork")
    for s in (-1, 1):
        x = _x(0, s * (FX - 0.75), s * (FX + 0.75))
        rod(m, "slider", fork(-1.0), fork(9.0), 1.5, CHROME, x=x, depth=1.6)
        # the fork covers: gloss black tins over the upper legs, up into the fairing
        rod(m, "fork_cover", fork(9.0), fork(17.0), 1.9, flat(C, 4)(decal=lambda c: tone(C, 0.85 if c.face in ("up", "north") else
                                                                                         0.3 if c.face in ("east", "west") else 0.1)),
            x=_x(0, s * (FX - 0.95), s * (FX + 0.95)), depth=1.9)
        lo, hi = _lohi(s, FX + 0.75, FX + 1.15)
        m.box("axle_cap", (lo, WY - 0.7, ZF - 0.7), (hi, WY + 0.7, ZF + 0.7), CHROME)
    # the triple trees: black, the top one chrome, behind the fairing
    rod(m, "upper_tree", fork(18.6, -2.6), fork(18.6, 1.0), 1.0, CHROME, x=(-FX - 1.0, FX + 1.0), depth=1.0)
    # the front brake calliper on the left leg, behind the axle (the disc is the wheel's)
    m.box("calliper", (-FX + 0.35, WY - 0.6, ZF + 1.6), (-FX + 0.75, WY + 2.6, ZF + 3.6), solid("hd_engine", 0.6, 0.35, 0.1))

    m.group("front_fender")
    _fender(m, "front_fender", ctx, ZF, 3.15, [-67.5, -45, -22.5, 0, 22.5, 45, 67.5], WRAD + 0.6, WRAD + 1.4, RI + 0.6)

    # the passing lamps: round chrome buckets on stalks out from the fork legs, under the fairing
    px, py, pz = PL
    m.group("lights")
    for s in (-1, 1):
        cx = s * px
        m.group("headlamp")
        octa(m, "passing_lamp", (cx, py), PLR, PLR, 0.5, pz, pz + 2.0, flat("hd_chrome", 5), bucket_small(py), t=0.4)
        lo, hi = _lohi(s, FX + 0.75, px - PLR + 0.2)
        m.box("passing_stalk", (lo, py - 0.35, pz + 0.6), (hi, py + 0.35, pz + 1.3), BAR)
        m.group("lights")
        m.box("passing_lens", (cx - PLR + 0.2, py - PLR + 0.2, pz - 0.2), (cx + PLR - 0.2, py + PLR - 0.2, pz),
              Paint("hd_lamp", 2, noise=0, light=False, glow=True, decal=lamp_lens(cx, py, PLR - 0.25)))


def lamp_lens(cx, cy, rr):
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


def bucket_small(cy):
    def d(c):
        if c.face in ("north", "up"):
            return tone("hd_chrome", 0.92)
        if c.face in ("south", "down"):
            return tone("hd_chrome", 0.22)
        return tone("hd_chrome", 0.82 if c.p[1] > cy + 0.3 else 0.2 if c.p[1] > cy - 0.3 else 0.5)
    return d


def _fairing(m, ctx):
    """The batwing: a wide octagonal gloss shell on the fork, a nose with a chrome ring round the headlamp, the round
    chrome headlamp, the short smoked windshield, the inner panel with two dials facing the rider."""
    C = ctx.C
    m.group("fairing")
    fy, f0, f1 = FAIR

    def shell(c):
        x, y, z = c.p
        ax = abs(x)
        if c.face == "south":                                           # the inner panel, satin black, two dials
            for gx in (-2.2, 2.2):
                r = math.hypot(x - gx, y - (fy + 0.8))
                if r < 1.3:
                    return ("raw", (232, 228, 214, 255)) if r < 1.0 else tone("hd_chrome", 0.85)
            return tone("hd_engine", 0.25 if y > fy - 2 else 0.12)
        if c.face == "down":
            return tone(C, 0.0)
        if c.face == "up":
            return tone(C, 0.62)
        if y > fy + 3.0 and ax < 8.0:
            return tone(C, 0.82 if abs(y - (fy + 3.4)) < 0.5 else 0.42)  # the sky along its brow
        if abs(y - (fy - 0.6)) < 0.5 and ax > 4.6:
            return tone(P_PIN, 0.6)                                     # a pinstripe out along each wing
        return tone(C, 0.06 + 0.18 * smooth((y - (fy - 5)) / 8))
    # the wings: a wide octagon (its corners cut at 45 degrees), stepped forward to the nose
    octa(m, "batwing", (0, fy), 9.6, 4.6, 2.4, f0, f1, flat(C, 4), shell, t=1.7)
    # the nose: a smaller octagon proud of the wings, the headlamp set in it
    octa(m, "fairing_nose", (0, fy), 4.4, 4.4, 1.5, -20.6, f0, flat(C, 4), shell, t=1.1, caps=(True, False))

    # the headlamp: a chrome bezel, the round glass
    def bezel(c):
        y = c.p[1]
        if c.face == "north":
            return tone("hd_chrome", 0.95 if y > HL else 0.72)
        if c.face == "up":
            return tone("hd_chrome", 0.92)
        if c.face == "down":
            return tone("hd_chrome", 0.14)
        return tone("hd_chrome", 0.72 if y > HL + 0.5 else 0.12 if y > HL - 0.5 else 0.38)
    octa(m, "headlamp", (0, HL), HR, HR, 1.1, HL_FACE, -20.6, flat("hd_chrome", 5), bezel, t=0.85, caps=(True, False))
    m.group("lights")
    m.box("headlamp_lens", (-HR + 0.35, HL - HR + 0.35, HL_FACE - 0.25), (HR - 0.35, HL + HR - 0.35, HL_FACE),
          Paint("hd_lamp", 2, noise=0, light=False, glow=True, decal=lamp_lens(0, HL, HR - 0.4)))
    m.group("fairing")

    # the short smoked windshield: two thin panes leaning back 22.5 degrees off the fairing's brow
    def smoke(c):
        y = c.local[1] if hasattr(c, "local") else c.p[1]
        if c.face in ("up", "east", "west"):
            return tone("hd_chrome", 0.8)                               # its chrome edge
        if abs(c.p[0] + 0.25 * (y - wy)) < 0.6 and 0.6 < y - wy < 4.0:
            return tone("hd_smoke", 0.85)                               # a glint
        return tone("hd_smoke", 0.32 if y - wy > 2.5 else 0.2)
    wy, wz = fy + 4.4, f0 + 0.9
    rot = ("x", 22.5, (0, wy, wz))
    from models.vehicles_donation_sidecar_bike import world
    m.box("windshield", (-6.6, wy - 0.4, wz - 0.4), (6.6, wy + 3.2, wz), flat("hd_smoke", 2)(decal=world(smoke, rot)), rotation=rot)
    m.box("windshield", (-4.6, wy + 3.2, wz - 0.4), (4.6, wy + 4.8, wz), flat("hd_smoke", 2)(decal=world(smoke, rot)), rotation=rot)


P_PIN = "hd_pin"


def _bars(m, ctx):
    """The pull-back bars: low risers on the top clamp, a wide chrome bar swept out and back, grips, levers, mirrors."""
    m.group("bars")
    ty, tz = fork(18.6, -0.8)
    top = ty + 2.4
    for s in (-1, 1):
        lo, hi = _lohi(s, 1.6, 2.9)
        m.box("riser", (lo, ty + 0.5, tz - 0.6), (hi, top, tz + 0.6), CHROME)
    m.box("bar", (-3.4, top, tz - 0.35), (3.4, top + 0.7, tz + 0.35), BAR)
    for s in (-1, 1):
        # out and back at 45 degrees
        xr = s * 3.4
        L = 6.0
        lo, hi = sorted((xr, xr + s * L))
        m.box("bar", (lo, top, tz - 0.35), (hi, top + 0.7, tz + 0.35), BAR, rotation=("y", -s * 45, (xr, top, tz)))
        gx = xr + s * (L * math.cos(math.radians(45)) - 0.25)
        gz = tz + L * math.sin(math.radians(45))
        lo, hi = sorted((gx, gx + s * 1.3))
        m.box("switch", (lo, top - 0.3, gz - 0.65), (hi, top + 1.0, gz + 0.65), CHROME)

        def grip(c):
            if c.face in ("east", "west"):
                return tone("hd_rubber", 0.3)
            return tone("hd_rubber", 0.5 if math.floor(c.p[0] * 2) % 2 else 0.1)
        lo, hi = sorted((gx + s * 1.3, gx + s * 3.9))
        m.box("grip", (lo, top - 0.2, gz - 0.55), (hi, top + 0.9, gz + 0.55), flat("hd_rubber", 2)(decal=grip))
        lo, hi = sorted((gx + s * 0.6, gx + s * 3.7))
        m.box("lever", (lo, top + 0.2, gz - 1.45), (hi, top + 0.55, gz - 0.65), BAR)
        # the mirror: a stalk up from the switch housing, a round mirror facing back
        mx, mz = gx + s * 0.65, gz - 0.2
        m.box("mirror_stalk", (mx - 0.22, top + 1.0, mz - 0.22), (mx + 0.22, top + 3.6, mz + 0.22), BAR)

        def mirror(c):
            if c.face == "south":
                return tone("hd_glass", 0.85 if c.p[1] > top + 4.8 else 0.35)
            return tone("hd_chrome", 0.9 if c.face in ("up", "north") else 0.45)
        octa(m, "mirror", (mx, top + 4.75), 1.3, 1.15, 0.4, mz - 0.25, mz + 0.25, flat("hd_chrome", 5), mirror, t=0.35)


TZ0, TZ1 = -13.6, 1.0         # the tank's nose and tail (z)
TY0, TY1 = 15.4, 22.6         # its belly and crown (y)
TK = -3.6                     # where its sides start to draw in (z)


def _tank(m, ctx):
    """The wide, fat tank, gloss black with a pinstriped panel each side, the chrome dash console down its crown."""
    C, P = ctx.C, ctx.P
    m.group("tank")
    W1, W2 = 5.6, 4.1

    def tank(c):
        x, y, z = c.p
        ax = abs(x)
        if c.face == "down":
            return tone(C, 0.0)
        if c.face == "up" or y > TY1 - 0.05:
            if 2.8 < ax < 4.0:
                return tone(C, 0.9)                                    # the sky along its crown
            return tone(C, 0.3)
        if c.face == "north":
            return tone(C, 0.3 if y > TY1 - 2.0 else 0.06)
        if c.face == "south":
            return tone(C, 0.1)
        # the sides: a fine pinstripe along the lower flank (no panel, nothing that reads as a badge), the sky streak
        if math.floor(y) == 17 and c.face in ("east", "west") and z < TK + 3.0:
            return tone(P, 0.35)
        if abs(y - (TY1 - 1.3)) < 0.5:
            return tone(C, 0.88)
        if y > TY1 - 1.3:
            return tone(C, 0.3)
        return tone(C, 0.0 if y < TY0 + 2.0 else 0.12)
    tp = flat(C, 4)
    ch = 1.4
    # the front: a core, its crown, 45-degree edges along the top and the belly, a brow at the nose
    m.box("tank", (-W1, TY0 + ch, TZ0), (W1, TY1 - ch, TK), tp(decal=tank))
    m.box("tank", (-(W1 - ch), TY0, TZ0 + 0.3), (W1 - ch, TY1, TK), tp(decal=tank))
    for s in (-1, 1):
        plank(m, "tank_edge", "z", (s * (W1 - ch), TY1), (s * W1, TY1 - ch), (TZ0 + 0.3, TK), 1.0, tp, decal=tank, buried=True)
        plank(m, "tank_belly", "z", (s * (W1 - ch), TY0), (s * W1, TY0 + ch), (TZ0 + 0.3, TK), 1.0, tp, decal=tank, below=False, buried=True)
    plank(m, "tank_brow", "x", (TZ0, TY1 - ch), (TZ0 + ch, TY1), (-(W1 - ch) + 0.02, W1 - ch - 0.02), 1.0, tp, decal=tank)
    # the tail: narrower, the sides drawing in at 22.5 degrees, a lid over the triangles between, a 45-degree end
    m.box("tank", (-W2, TY0 + 0.4, TK), (W2, TY1, TZ1 - ch), tp(decal=tank))
    taper = (W1 - W2) / math.tan(math.radians(22.5))
    for s in (-1, 1):
        plank(m, "tank_side", "y", (TK, s * W1), (TK + taper, s * W2), (TY0 + ch, TY1 - ch), 0.9, tp, decal=tank, below=s > 0)
        plank(m, "tank_lid", "y", (TK, s * (W1 - 0.05)), (TK + taper, s * (W2 - 0.05)), (TY1 - ch, TY1 - 0.3), 2.0, tp, decal=tank,
              below=s > 0, faces={"down": None, "west" if s > 0 else "east": None, "north": None})
    plank(m, "tank_tail", "x", (TZ1 - ch, TY1), (TZ1, TY1 - ch), (-W2 + 0.02, W2 - 0.02), 1.0, tp, decal=tank)
    m.box("tank", (-W2, TY0 + 0.4, TZ1 - ch), (W2, TY1 - ch, TZ1), tp(decal=tank))

    # the chrome dash console down the crown: a big round speedometer, a row of small lights, the filler cap behind
    def console(c):
        x, z = c.p[0], c.p[2]
        if c.face == "up":
            r = math.hypot(x, z + 7.0)
            if r < 1.4:
                if abs(x + (z + 7.0) * 0.6) < 0.35 and x < 0.2:
                    return ("raw", (210, 50, 40, 255))                  # the needle
                return ("raw", (238, 232, 214, 255))                   # the dial
            if r < 1.8:
                return tone("hd_chrome", 0.3)                          # its bezel's shadow
            if abs(z + 3.6) < 0.4 and abs(x) < 1.2 and math.floor(x + 1.2) % 1 == 0:
                return ("raw", (90, 200, 120, 255)) if x < 0 else ("raw", (240, 170, 60, 255))   # the indicator lights
            r2 = math.hypot(x, z + 1.0)
            if r2 < 0.9:
                return tone("hd_chrome", 0.98 if r2 > 0.5 else 0.5)    # the filler cap
            return tone("hd_chrome", 0.95 if abs(x) < 0.6 else 0.75)
        return chrome_decal()(c)
    m.box("console", (-2.1, TY1, TZ0 + 3.2), (2.1, TY1 + 0.55, TZ1 - 1.4), flat("hd_chrome", 5)(decal=console))


def _frame(m, ctx):
    """The black frame: the neck, the backbone under the tank, the down tubes, the cradle under the engine, the
    swingarm, the rider's and the passenger's floorboards, the pedals, the belt."""
    m.group("frame")
    ny, nz = fork(13.0, -2.2)
    m.box("backbone", (-0.6, 14.4, nz + 0.6), (0.6, 15.4, 4.0), FRAME)
    for s in (-1, 1):
        lo, hi = _lohi(s, 1.0, 2.0)
        rod(m, "down_tube", (ny, nz), (2.9, -11.6), 1.0, FRAME, x=(lo, hi))
        m.box("cradle", (lo, 1.9, -11.6), (hi, 2.9, 6.0), FRAME)
        # the swingarm: from its pivot behind the transmission to the axle
        lo, hi = _lohi(s, HW + 0.4, HW + 1.2)
        m.box("swingarm", (lo, WY - 0.85, 5.8), (hi, WY + 0.85, ZR + 0.8), FRAME)
        lo, hi = _lohi(s, HW + 1.2, HW + 1.6)
        m.box("axle_cap", (lo, WY - 0.65, ZR - 0.65), (hi, WY + 0.65, ZR + 0.65), CHROME)

        # the rider's floorboards: long chrome-rimmed rubber boards on black mounts
        def board(c):
            if c.face == "up":
                x, z = c.p[0], c.p[2]
                if abs(abs(x) - 6.6) > 2.1 or abs(z + 11.0) > 3.2:
                    return tone("hd_chrome", 0.9)                       # the chrome rim
                return tone("hd_rubber", 0.45 if math.floor(z * 1.5) % 2 else 0.12)   # the rubber ribs
            return chrome_decal()(c)
        lo, hi = _lohi(s, 4.0, 9.2)
        m.box("floorboard", (lo, 5.2, -14.8), (hi, 6.0, -7.2), flat("hd_chrome", 5)(decal=board))
        lo, hi = _lohi(s, 2.0, 4.0)
        m.box("board_mount", (lo, 5.0, -12.0), (hi, 5.8, -10.0), FRAME)

        # the passenger's boards, smaller, ahead of the saddlebags
        def pboard(c):
            if c.face == "up":
                return tone("hd_rubber", 0.45 if math.floor(c.p[2] * 1.5) % 2 else 0.12)
            return chrome_decal()(c)
        lo, hi = _lohi(s, 4.1, 7.6)
        m.box("passenger_board", (lo, 8.6, 5.6), (hi, 9.2, 9.4), flat("hd_chrome", 5)(decal=pboard))
        lo, hi = _lohi(s, 3.0, 4.1)
        m.box("board_mount", (lo, 8.4, 6.8), (hi, 9.0, 8.2), FRAME)
    m.box("seat_post", (-0.7, 2.9, 5.6), (0.7, 14.4, 7.0), FRAME)
    m.box("pivot", (-HW - 1.1, WY - 1.0, 5.0), (HW + 1.1, WY + 1.0, 6.6), FRAME)
    # the heel-toe shifter on the left, the brake pedal on the right (over the boards' fronts)
    m.box("brake_pedal", (4.6, 6.0, -17.2), (6.0, 6.7, -14.6), BAR)
    m.box("shift_lever", (-6.0, 6.0, -17.2), (-4.6, 6.7, -14.6), BAR)
    # the belt on the left: a black band from the transmission's pulley to the rear wheel's
    m.box("belt", (-HW - 0.4, WY + 0.85, 4.0), (-HW + 0.05, WY + 1.55, ZR), solid("hd_rubber", 0.4, 0.25, 0.1))
    m.box("belt", (-HW - 0.4, WY - 1.55, 4.0), (-HW + 0.05, WY - 0.85, ZR), solid("hd_rubber", 0.4, 0.25, 0.1))
    m.box("pulley", (-HW - 0.5, WY - 3.0, ZR - 3.0), (-HW + 0.0, WY + 3.0, ZR + 3.0), solid("hd_engine", 0.6, 0.25, 0.1))
    m.box("calliper", (-HW - 0.45, WY + 0.9, ZR - 3.6), (-HW + 0.1, WY + 2.8, ZR - 1.4), solid("hd_engine", 0.6, 0.35, 0.1))


V_BASE = {"front": (10.2, -6.8), "rear": (10.2, -1.6)}       # each cylinder's foot (y, z)


def _engine(m, ctx):
    """The big V-twin: black crankcase and transmission, the wide chrome primary cover on the left, the cam cover on
    the right, two finned cylinders leaning 22.5 degrees fore and aft, chrome rocker boxes and pushrod tubes, the
    big round air cleaner on the right."""
    m.group("engine")

    def case(c):
        y = c.p[1]
        if c.face == "up":
            return tone("hd_engine", 0.7)
        if c.face == "down":
            return tone("hd_engine", 0.05)
        if math.floor(y) == 6:
            return tone("hd_engine", 0.1)                               # the joint round the case
        return tone("hd_engine", 0.5 if y > 7 else 0.32)
    ep = flat("hd_engine", 3)
    m.box("crankcase", (-3.0, 4.0, -10.6), (3.0, 10.2, 2.0), ep(decal=case))
    m.box("crankcase", (-3.0, 2.9, -9.4), (3.0, 4.0, 0.8), ep(decal=case))
    edge = lambda c: tone("hd_engine", 0.62 if c.face == "up" else 0.3)
    plank(m, "crankcase_edge", "x", (-10.6, 4.0), (-9.4, 2.8), (-2.95, 2.95), 0.8, ep, decal=edge, below=False)
    m.box("transmission", (-2.6, 4.0, 2.0), (2.6, 9.6, 6.2), ep(decal=case))

    # the primary cover on the left: a wide chrome cover from the crank back past the transmission, its ends bevelled
    def prim(c):
        if c.face == "west":
            y = c.p[1]
            if abs(y - 7.9) < 0.45:
                return tone("hd_chrome", 0.98)                        # a polished rib along it
            return tone("hd_chrome", 0.85 if y > 8.4 else 0.55 if y > 5.6 else 0.38)
        return chrome_decal()(c)
    pp = flat("hd_chrome", 5)
    m.box("primary", (-4.4, 3.4, -5.2), (-3.0, 10.0, 5.2), pp(decal=prim))
    plank(m, "primary_edge", "x", (-6.8, 8.4), (-5.2, 10.0), (-4.38, -3.02), 1.0, pp, decal=prim)
    plank(m, "primary_edge", "x", (5.2, 10.0), (6.8, 8.4), (-4.38, -3.02), 1.0, pp, decal=prim)
    m.box("primary", (-4.4, 3.4, -6.8), (-3.0, 8.4, -5.2), pp(decal=prim))
    m.box("primary", (-4.4, 3.4, 5.2), (-3.0, 8.4, 6.8), pp(decal=prim))

    # the cam cover on the right: a chrome cone (an octagon) low ahead of the vee
    def cam(c):
        if c.face == "east":
            r = math.hypot(c.p[1] - 6.8, c.p[2] + 6.8)
            return tone("hd_chrome", 0.98 if r < 0.6 else 0.85 if c.p[1] > 6.8 else 0.5)
        return chrome_decal()(c)
    octa(m, "cam_cover", (-6.8, 6.8), 2.3, 2.1, 0.7, 3.0, 3.7, flat("hd_chrome", 5), cam, axis="x", t=0.55)

    # the cylinders: a black barrel ringed by fins with polished edges, a finned head, a chrome rocker box
    def fins(hi_t, lo_t):
        def d(c):
            if c.face == "up":
                return tone("hd_engine", 0.35)
            if c.face == "down":
                return tone("hd_engine", 0.0)
            return tone("hd_chrome", hi_t if c.face in ("north", "west") else lo_t)   # the polished edge
        return flat("hd_engine", 2)(decal=d)
    barrel_fin, head_fin = fins(0.62, 0.42), fins(0.78, 0.5)
    core = solid("hd_engine", 0.3, 0.14, 0.02)
    for cname, sgn in (("front", -1), ("rear", 1)):
        y0, z0 = V_BASE[cname]
        rot = ("x", 22.5 * sgn, (0, y0, z0))
        m.box("barrel", (-1.6, y0, z0 - 1.6), (1.6, y0 + 5.0, z0 + 1.6), core, rotation=rot)
        for k in range(3):
            fy = y0 + 0.6 + k * 1.0
            m.box("fin", (-2.6, fy, z0 - 2.6), (2.6, fy + 0.5, z0 + 2.6), barrel_fin, rotation=rot)
        for k in range(2):
            fy = y0 + 3.6 + k * 0.85
            m.box("head_fin", (-2.9, fy, z0 - 2.9), (2.9, fy + 0.5, z0 + 2.9), head_fin, rotation=rot)
        m.box("rocker_box", (-2.2, y0 + 5.0, z0 - 2.3), (2.2, y0 + 5.7, z0 + 2.3), chrome(), rotation=rot)
    # the pushrod tubes: chrome tubes up the right side of each cylinder, from the cam cover
    for (y0, z0), sgn in ((V_BASE["front"], -1), (V_BASE["rear"], 1)):
        rot = ("x", 22.5 * sgn, (0, y0, z0))
        x0 = 2.65
        m.box("pushrod", (x0, y0 - 1.2, z0 - 0.7 * sgn - 0.3), (x0 + 0.6, y0 + 3.5, z0 - 0.7 * sgn + 0.3), BAR, rotation=rot)

    # the air cleaner: a big round chrome cover on the right in the vee (an octagon), a domed ring, a centre bolt
    cy, cz = 13.0, -4.2

    def cleaner(c):
        if c.face == "east":
            r = math.hypot(c.p[1] - cy, c.p[2] - cz)
            if r < 0.9:
                return tone("hd_chrome", 0.3)                         # the bolt
            if 1.8 < r < 2.9:
                return tone("hd_chrome", 0.95 if c.p[1] > cy else 0.7)   # the domed ring
            return tone("hd_chrome", 0.55 if c.p[1] > cy else 0.32)
        return chrome_decal()(c)
    octa(m, "air_cleaner", (cz, cy), 3.4, 2.4, 1.0, 2.6, 4.2, flat("hd_chrome", 5), cleaner, axis="x", t=0.8)


def _exhaust(m, ctx):
    """The twin fat pipes on the right: each header down out of its head, two parallel chrome pipes under the
    saddlebag past the rear fender, open ends."""
    m.group("exhaust")
    px, w = PIPE_X, PIPE_W
    lo_y, hi_y = PIPES
    pipe = flat("hd_chrome", 5)(decal=lambda c: tone("hd_chrome", 0.95 if c.face == "up" else 0.82 if c.face == "north" else
                                                      0.72 if c.p[1] > (c.lo[1] + c.hi[1]) / 2 + 0.2 else 0.3 if c.face != "down" else 0.12))
    # the front header: out of the front head's right side, then down ahead of the engine to the lower pipe
    fz = -12.0
    m.box("header", (2.6, 12.6, fz - 0.8), (px + w, 14.0, fz + 0.8), pipe)
    m.box("header", (px - w + 0.05, lo_y, fz - w + 0.05), (px + w - 0.05, 12.6, fz + w - 0.05), pipe)
    # the rear header: out of the rear head's right side, down behind the air cleaner to the upper pipe
    rz = 2.2
    m.box("header", (2.8, 12.0, rz - 0.8), (px + w, 13.4, rz + 0.8), pipe)
    m.box("header", (px - w + 0.05, hi_y, rz - w + 0.05), (px + w - 0.05, 12.0, rz + w - 0.05), pipe)
    for y, z0 in ((lo_y, fz - w), (hi_y, rz - w)):
        m.box("pipe", (px - w, y - w, z0), (px + w, y + w, PIPE_END - 0.8), pipe)

        def tip(c, y=y):
            if c.face == "south":
                if abs(c.p[1] - y) < 0.6 and abs(c.p[0] - px) < 0.6:
                    return tone("hd_rubber", 0.0)                      # the open end
                return tone("hd_chrome", 0.55)
            return chrome_decal()(c)
        m.box("pipe_tip", (px - w - 0.2, y - w - 0.2, PIPE_END - 0.8), (px + w + 0.2, y + w + 0.2, PIPE_END), flat("hd_chrome", 5)(decal=tip))
    # a heat shield over the lower pipe's front run, a clamp holding the pair under the bag
    m.box("heat_shield", (px - w - 0.15, lo_y - 0.2, -5.0), (px + w + 0.15, lo_y + w + 0.15, 4.0), CHROME)
    m.box("pipe_clamp", (px - w - 0.1, lo_y - 0.3, 22.0), (px + w + 0.1, hi_y + 0.3, 22.8), FRAME)


def _seat(m, ctx):
    """The low, wide, thick two-up seat: the rider's dished pan (a nose up onto the tank's tail, a low back), the
    raised pillion, black leather with stitched seams; the black side covers under it."""
    C, L = ctx.C, ctx.L
    m.group("seat")
    s0, s1, s2, s3 = 1.05, 3.4, 10.4, 16.6     # its nose, where the pan is full width, the step to the pillion, its back
    yb = 13.0
    W = 5.0

    def leather(c):
        x, y, z = c.p
        ax = abs(x)
        if c.face == "down":
            return tone(L, 0.0)
        if c.face == "up":
            if abs(ax - 2.6) < 0.3 and s1 < z < s3 - 0.5:
                return tone(L, 0.2)                                       # the stitched seams
            return tone(L, 0.78 if s2 - 1.0 < z < s2 + 0.5 else 0.6)
        if y < yb + 0.6:
            return tone(L, 0.12)                                          # the welt
        if c.face in ("east", "west") and abs(y - (yb + 1.3)) < 0.3:
            return tone(L, 0.62)                                          # a stitched line round it
        return tone(L, 0.35)
    lp = flat(L, 3)
    m.box("seat", (-2.4, yb + 0.6, s0), (2.4, SEAT + 0.9, s1), lp(decal=leather))
    m.box("seat", (-(W - 0.7), yb, s1), (W - 0.7, SEAT, s2), lp(decal=leather))
    for s in (-1, 1):
        plank(m, "seat_flare", "y", (s1 - 1.9, s * 2.4), (s1, s * (W - 0.7)), (yb + 0.6, SEAT), 0.8, lp, decal=leather, below=s > 0)
        plank(m, "seat_edge", "z", (s * (W - 0.7), SEAT), (s * W, SEAT - 0.7), (s1, s2), 0.6, lp, decal=leather, buried=True)
        lo, hi = _lohi(s, W - 0.7, W)
        m.box("seat", (lo, yb, s1), (hi, SEAT - 0.7, s2), lp(decal=leather))
    plank(m, "seat_nose", "x", (s1 - 0.9, SEAT + 0.9), (s1, SEAT), (-2.38, 2.38), 0.8, lp, decal=leather)
    # the rider's back rises to the pillion: a 45-degree step, then the pillion's thick pad
    plank(m, "seat_step", "x", (s2 - 1.6, SEAT), (s2, PILLION - 0.4), (-(W - 0.72), W - 0.72), 0.8, lp, decal=leather)
    m.box("pillion", (-(W - 0.5), yb + 1.0, s2), (W - 0.5, PILLION, s3), lp(decal=leather))
    for s in (-1, 1):
        plank(m, "pillion_edge", "z", (s * (W - 1.1), PILLION), (s * (W - 0.5), PILLION - 0.6), (s2 + 0.02, s3 - 0.02), 0.5, lp,
              decal=leather, buried=True)

    # the side covers under the seat: gloss black, a chrome cap on the right
    for s in (-1, 1):
        lo, hi = _lohi(s, 2.2, 4.2)
        m.box("side_cover", (lo, 9.0, 3.4), (hi, 13.0, 9.6), flat(C, 4)(decal=gloss(C, 9.0, 13.0)))
    m.box("oil_cap", (4.2, 11.2, 5.2), (4.6, 12.2, 6.2), CHROME)


def _rear(m, ctx):
    """The deep rear fender, the tail lamp, the plate, two bullet turn signals."""
    m.group("rear")
    _fender(m, "rear_fender", ctx, ZR, 3.55, [-67.5, -45, -22.5, 0, 22.5, 45, 67.5, 90, 112.5], WRAD + 0.7, WRAD + 1.5, RI + 0.9)

    # the tail lamp: a chrome housing on the fender's back, a round red lens
    ty, tz = TAIL_LAMP
    m.box("tail_lamp", (-1.4, ty - 1.4, tz - 1.6), (1.4, ty + 1.4, tz),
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
        lo, hi = _lohi(s, 1.4, 2.8)
        m.box("signal_stalk", (lo, ty - 0.25, tz - 1.2), (hi, ty + 0.25, tz - 0.7), BAR)
        lo, hi = _lohi(s, 2.8, 3.9)
        m.box("signal", (lo, ty - 0.55, tz - 1.9), (hi, ty + 0.55, tz - 0.2), CHROME)
        m.box("signal_lens", (lo + 0.1, ty - 0.45, tz - 0.2), (hi - 0.1, ty + 0.45, tz + 0.1),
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


def _bags(m, ctx):
    """The big hard saddlebags: gloss black shells (a rounded bottom edge and back), a lid with a chrome line under it,
    two chrome latches."""
    C = ctx.C
    m.group("bags")
    xi, xo, yb, yt, z0, z1 = BAG
    lid = yt - 2.2

    def bag(c):
        x, y, z = c.p
        outer = (c.face == "east" and x > 0) or (c.face == "west" and x < 0)
        if c.face == "down":
            return tone(C, 0.0)
        if c.face == "up":
            return tone(C, 0.9 if abs(abs(x) - (xi + xo) / 2 - 0.6) < 0.5 else 0.4)    # the sky along the lid
        if abs(y - lid) < 0.4:
            return tone("hd_chrome", 0.85)                              # the chrome line under the lid
        if outer and lid - 1.6 < y < lid - 0.4 and any(abs(z - lz) < 0.8 for lz in (z0 + 3.4, z1 - 4.4)):
            return tone("hd_chrome", 0.95 if y > lid - 0.9 else 0.6)    # the latches
        if y > lid:
            return tone(C, 0.82 if abs(y - (yt - 0.8)) < 0.4 else 0.3)  # the lid, a streak along it
        if abs(y - (lid - 2.6)) < 0.45:
            return tone(C, 0.7)                                         # a sky streak along the flank
        return tone(C, 0.04 + 0.16 * smooth((y - yb) / (lid - yb)))
    bp = flat(C, 4)
    ch = 1.4
    for s in (-1, 1):
        lo, hi = _lohi(s, xi, xo)
        m.box("saddlebag", (lo, yb + ch, z0), (hi, yt, z1 - ch), bp(decal=bag))
        lo2, hi2 = _lohi(s, xi, xo - ch)
        m.box("saddlebag", (lo2, yb, z0 + 0.02), (hi2, yb + ch, z1 - ch), bp(decal=bag))
        plank(m, "saddlebag_edge", "z", (s * (xo - ch), yb), (s * xo, yb + ch), (z0 + 0.02, z1 - ch - 0.02), 1.0, bp, decal=bag,
              below=False, buried=True)
        # the rounded back: the outer back corner cut at 45 degrees (seen from above), the bottom back corner too
        lo3, hi3 = _lohi(s, xi, xo - ch)
        m.box("saddlebag", (lo3, yb + ch, z1 - ch), (hi3, yt, z1), bp(decal=bag))
        plank(m, "saddlebag_back", "y", (z1 - ch, s * xo), (z1, s * (xo - ch)), (yb + ch + 0.02, yt - 0.02), 1.0, bp, decal=bag,
              below=s > 0, buried=True)
        plank(m, "saddlebag_foot", "x", (z1 - ch, yb), (z1, yb + ch), (lo3 + 0.02, hi3 - 0.02), 1.0, bp, decal=bag, below=False,
              buried=True)
        # the bag's mount: a black bracket in to the fender strut
        lo, hi = _lohi(s, HW + 1.0, xi)
        m.box("bag_mount", (lo, 13.0, 15.0), (hi, 14.0, 17.0), FRAME)


def _trunk(m, ctx):
    """The tour pack behind the pillion: a gloss black trunk on a black rack, a chrome line round its lid, a chrome
    latch, the backrest pad on its front; a rack down to the fender."""
    C, L = ctx.C, ctx.L
    m.group("trunk")
    W, y0, y1, z0, z1 = TRUNK
    lid = y1 - 2.0

    def trunk(c):
        x, y, z = c.p
        if c.face == "down":
            return tone(C, 0.0)
        if c.face == "up":
            return tone(C, 0.88 if abs(x - 2.0) < 0.6 else 0.4)
        if abs(y - lid) < 0.4:
            return tone("hd_chrome", 0.85)
        if c.face == "south" and abs(x) < 0.9 and lid - 1.4 < y < lid - 0.4:
            return tone("hd_chrome", 0.95)                              # the latch
        if y > lid:
            return tone(C, 0.3)
        if abs(y - (lid - 1.8)) < 0.45:
            return tone(C, 0.7)
        return tone(C, 0.04 + 0.16 * smooth((y - y0) / (lid - y0)))
    tp = flat(C, 4)
    ch = 1.6
    m.box("trunk", (-W, y0, z0), (W, y1 - ch, z1), tp(decal=trunk))
    m.box("trunk", (-(W - ch), y1 - ch, z0), (W - ch, y1, z1), tp(decal=trunk))
    for s in (-1, 1):
        plank(m, "trunk_edge", "z", (s * (W - ch), y1), (s * W, y1 - ch), (z0 + 0.02, z1 - 0.02), 1.1, tp, decal=trunk, buried=True)

    # the backrest pad on its front, pleated
    def pad(c):
        if c.face == "north":
            return tone(L, 0.25 if math.floor(c.p[1] * 1.2) % 3 == 0 else 0.62)
        return tone(L, 0.35 if c.face != "up" else 0.6)
    m.box("backrest", (-3.6, y0 + 0.4, z0 - 1.0), (3.6, y1 - 1.0, z0), flat(L, 3)(decal=pad))
    # the rack under it, on struts down to the fender's sides
    m.box("trunk_rack", (-W + 0.6, y0 - 0.8, z0 + 0.4), (W - 0.6, y0, z1 - 0.4), FRAME)
    for s in (-1, 1):
        lo, hi = _lohi(s, 3.6, 4.3)
        m.box("fender_strut", (lo, 10.5, z0 + 1.0), (hi, y0 - 0.8, z0 + 2.0), CHROME)


ALL = {
    "harley_cruiser": harley_cruiser,
    "wheel_harley": wheel_harley,
}
