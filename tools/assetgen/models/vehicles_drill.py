"""
굴착 차량 (content/stsv/items/vehicles_drill.yml): a compact tracked tunnel-boring rig for one driver, a small roadheader
crossed with a crawler tractor, sized to drive through a 3 x 3 tunnel. An original design: no real make, no badge, no
lettering.

  drill_rig        the body. Two crawler tracks (part of the body: the belts with their tread, a track frame set in,
                   a drive sprocket behind, an idler in front and four road wheels standing out of it), a low graphite
                   hull between them, a yellow deck over the tracks (fender noses in hazard stripes); in front the
                   drill mount: a steel gearbox between two yellow lift arms and the hazard-striped backing plate the
                   cone turns on; the operator's cab open on every side under a black roll cage (one low seat between
                   two joystick consoles, a cowl with gauges, a mesh guard behind the head, work lamps under the roof's
                   front edge, an amber beacon on it, a mirror each side, grab bars, a step on the left); behind it
                   the ore hopper (ribbed, a wider rim, ore heaped in it) fed by a cleated conveyor that climbs the
                   right side from the mount to a discharge hood over the rim; at the back the engine (a bevelled
                   hood, louvres, a radiator grille, tail lamps, a muffler and its stack, an air cleaner) over a
                   striped counterweight with a tow hook. Hand rails along the deck.
  drill_rig_cone   the turning part: a stepped conical drill head, a bolted base flange and five steps down to the
                   point, every step eight-sided (so it reads round and its turning shows), spiral flutes painted round
                   it and rows of cutting picks with bright carbide tips set along the same spiral. Drawn about its
                   axis (z) through the model's (8, 8, 8), the middle of its length there; unscaled.

Drawn coordinates as every vehicle (models/vehicles.py): 16 px a block, front = north (-z), +x = the vehicle's RIGHT.
The body is drawn at real size and shrunk by 2 (vehicle body-scale 2, like the farm vehicles); its origin is the middle
of the body's footprint on the ground (the cone stands out in front of it). The numbers the plugin needs:
docs/admin/drill_models.md. Style as the 5세대 trucks (models/vehicles_truck5.py: its Fine boxes and helpers): a few big
clean boxes, plain lit paint, bevels where they read, real 3D only for what should stand out.

Written by drill_assets.py (only these models and their icons; preview sheets); the full build (build.py) includes them.
"""

import math

from stsv_assets.bake import BModel, Paint, h3
from stsv_assets.palette import MATERIALS, PALETTE, build_ramp
from stsv_assets import presets
from models.vehicles import CLEAR, lerp, upholstery, _held_display
from models.vehicles_truck5 import Fine, P, lamp_box, lens, one_face, only, raw, sx


def _ramp(name, *spec):
    MATERIALS[name] = spec
    PALETTE[name] = build_ramp(*spec)


_ramp("drill_yellow", 90, 0.18, 0.79, 0.27, 5, True)      # industrial safety yellow (warmer than the truck's)
_ramp("drill_graphite", 262, 0.014, 0.30, 0.20, 4, False)  # the tracks, hull and roll cage
_ramp("drill_ore", 60, 0.030, 0.46, 0.22, 4, False)        # broken rock in the hopper

SCALE = 2.0
YEL, GRA = "drill_yellow", "drill_graphite"

# ================================================================================================
# Measures (drawn px, the body's origin on the ground under its middle)
# ================================================================================================

TRACK_X = (14.5, 21.5)      # each track from its inner to its outer edge
TRACK_Z = (-33, 33)         # the loop's ends
TRACK_H = 12                # the loop's height
DECK = 15                   # the deck's top (over the tracks, the cab's floor)
FRONT, BACK = -36, 37       # the mount plate's face (where the cone's flange lies), the counterweight's back
AXIS_Y = 18                 # the cone's axis
CAB = (-23, -3)             # the cab (z)
HOP = (-1.5, 20.5)          # the hopper
ENG = (21.5, 35)            # the engine
ROOF = 40                   # the roof's underside
SEAT = (0, 19, -9)          # the driver's seat point (drawn): vehicle.seats[0].at = [0, 19 / 16, 9 / 16]
CONE_D, CONE_L = 32, 26     # the cone: its flange across the flats (34.6 across the corners, 35.6 over the picks), its length
CONE_AT = (0, AXIS_Y, FRONT - CONE_L / 2)   # where the cone model's (8, 8, 8) goes (drawn, body origin)


def stripes(c, a, b, w=3, lit=3.0, dark=0.8):
    """Hazard stripes (yellow / black) running diagonally over the plane of the coordinates a, b."""
    return (YEL, lit) if math.floor((a + b) / w) % 2 == 0 else ("rubber", dark)


def yellow(a=1.25, b=2.75, y0=13, y1=42, extra=None, rim=0.6):
    """The body's paint: lit up its height, flat tops; extra(c) may paint over it."""
    def decal(c):
        if extra:
            got = extra(c)
            if got is not None:
                return got
        if c.face == "up":
            return (YEL, 2.8)
        if c.face == "down":
            return (YEL, 0.6)
        return (YEL, lerp(c.p[1], y0, y1, a + 0.75, min(b + 0.6, 3.25)))
    return P(YEL, 2, grad=0, rim=rim, decal=decal)


def graphite(a=1.1, b=2.2, y0=0, y1=40, extra=None, rim=0.5):
    def decal(c):
        if extra:
            got = extra(c)
            if got is not None:
                return got
        if c.face == "up":
            return (GRA, b + 0.2)
        if c.face == "down":
            return (GRA, 0.2)
        return (GRA, lerp(c.p[1], y0, y1, a, b))
    return P(GRA, 2, grad=0, rim=rim, decal=decal)


def chamfer(m, name, s, x, y, z0, z1, paint, cut=2):
    """A top edge bevelled along z: a plate turned 45 degrees from (s * x, y - cut) up and in to (s * (x - cut), y),
    only its outer face (the boxes under it are cut back to make room)."""
    L = cut * math.sqrt(2)
    if s > 0:
        m.box(name, (x - 0.25, y - cut, z0), (x, y - cut + L, z1), paint, faces=only(paint, "east"),
              rotation=("z", 45, (x, y - cut, 0)))
    else:
        m.box(name, (-x, y - cut, z0), (-x + 0.25, y - cut + L, z1), paint, faces=only(paint, "west"),
              rotation=("z", -45, (-x, y - cut, 0)))


# ================================================================================================
# The body
# ================================================================================================

def drill_rig():
    m = Fine("drill_rig", shift=(8, 8, 8), scale=SCALE)
    m.cabin = None
    _tracks(m)
    _hull(m)
    _mount(m)
    _cab(m)
    _hopper(m)
    _conveyor(m)
    _engine(m)
    _lockers(m)
    _rails(m)
    m.display = _held_display(m)
    return m


def _tracks(m):
    m.group("tracks")
    z0, z1 = TRACK_Z
    H = TRACK_H

    def belt(c):
        # the steel track: grouser bars across it (a lit bar, its shadow), the links' ends along its edges
        x, y, z = c.p
        if c.face in ("up", "down"):
            k = math.floor(z) % 3
            if c.face == "down":
                return (GRA, 0.4)
            return (GRA, 2.9 if k == 0 else 1.9 if k == 1 else 0.5)
        if c.face in ("east", "west"):
            return (GRA, 2.3 if math.floor(z) % 3 == 0 else 1.2)
        k = math.floor(y) % 3                                  # the ends: the bars come round
        return (GRA, 2.6 if k == 0 else 1.7 if k == 1 else 0.5)
    bp = P(GRA, 1, rim=0.3, ao=0.4, decal=belt)

    def end(c):
        x, y, z = c.p
        if c.face in ("east", "west"):
            return (GRA, 2.3 if math.floor(y + z) % 3 == 0 else 1.2)
        if c.face in ("up", "down"):
            return (GRA, 2.6 if math.floor(z * 2) % 2 == 0 else 1.0) if c.face == "up" else (GRA, 0.4)
        k = math.floor(y) % 3
        return (GRA, 2.6 if k == 0 else 1.7 if k == 1 else 0.5)
    ep = P(GRA, 1, rim=0.3, ao=0.4, decal=end)

    def frame(c):
        # the track frame set into the loop: a dark beam, bolts along it, dust low down
        x, y, z = c.p
        if c.face not in ("east", "west"):
            return (GRA, 0.6)
        if 5.5 <= y < 7 and abs(z) < 19:
            return (GRA, 1.9 if math.floor(z) % 5 else 2.8)   # the beam and its bolts
        return ("rubber", 0.6 if y > 3 else 1.2)
    fp = P("rubber", 1, rim=0, ao=0.5, decal=frame)

    def disc(kind, R):
        def decal(c):
            cy, cz = (c.lo[1] + c.hi[1]) / 2, (c.lo[2] + c.hi[2]) / 2
            dy, dz = c.p[1] - cy, c.p[2] - cz
            r = math.hypot(dy, dz)
            up = dy > 0.2 * dz
            if r > R:
                return ("raw", CLEAR)
            if kind == "road":
                if r < 0.8:
                    return raw("blade", 2)
                return raw("steel", 3 if up else 2) if r > R - 1.1 else raw(GRA, 1)
            if r < 1.1:
                return raw("blade", 3 if up else 2)
            if kind == "sprocket":
                a = (math.atan2(dz, dy) / (2 * math.pi) * 8) % 1.0
                if r > R - 1.4:
                    return raw("steel", 4 if up else 3) if a < 0.55 else raw(GRA, 0)          # the teeth
                if r > 2.4:
                    return raw(YEL, 2.7 if up else 1.7)                                            # its yellow disc
                return raw("steel", 2)
            if r > R - 1.2:
                return raw("steel", 3 if up else 2)                                            # the idler's rim
            a = (math.atan2(dz, dy) / (2 * math.pi) * 4) % 1.0
            return raw(GRA, 0) if (a > 0.55 and r > 1.8) else raw(YEL, 2.7 if up else 1.7)        # spokes, openings
        return Paint("steel", 2, noise=0, light=False, decal=decal)

    for s in (1, -1):
        xa, xb = sx(s, *TRACK_X)
        side = "east" if s > 0 else "west"
        m.box("belt_top", (xa, H - 1.5, z0 + 3.5), (xb, H, z1 - 3.5), bp)
        m.box("belt_bottom", (xa, 0, z0 + 3.5), (xb, 1.5, z1 - 3.5), bp)
        for e, (za, zb) in ((-1, (z0, z0 + 3.5)), (1, (z1 - 3.5, z1))):
            tip, mid = (za, za + 1.5) if e < 0 else (zb - 1.5, zb)
            inner = (za + 1.5, zb) if e < 0 else (za, zb - 1.5)
            m.box("belt_end", (xa, 0.75, inner[0]), (xb, H - 0.75, inner[1]), ep)
            m.box("belt_end", (xa, 2.75, tip), (xb, H - 2.75, mid), ep)
        fa, fb = sx(s, TRACK_X[0] + 1, TRACK_X[1] - 1)
        m.box("track_frame", (fa, 1.5, z0 + 3.5), (fb, H - 1.5, z1 - 3.5), fp)
        px = s * (TRACK_X[1] - 0.5)

        def wheel(name, zc, yc, R, kind):
            one_face(m, name, (px - 0.125, yc - R, zc - R), (px + 0.125, yc + R, zc + R), disc(kind, R), side)
        wheel("idler", z0 + 7.5, 6, 4.5, "idler")
        wheel("sprocket", z1 - 7.5, 6, 4.5, "sprocket")
        for zc in (-15, -5, 5, 15):
            wheel("road_wheel", zc, 4, 2.5, "road")


def _hull(m):
    m.group("hull")

    def hull(c):
        x, y, z = c.p
        if c.face in ("north", "south") and 9 <= y < 10:
            return (GRA, 2.6)                                   # a weld seam across the armour
        if c.face in ("north", "south") and math.floor(y) == 6 and math.floor(abs(x)) in (5, 11):
            return ("steel", 3.2)                               # bolts
        return None
    m.box("hull", (-TRACK_X[0], 3.5, -34), (TRACK_X[0], 13, 35), graphite(1.0, 2.0, 3, 13, extra=hull))

    def deck(c):
        x, y, z = c.p
        ax = abs(x)
        if c.face == "up" and ax > TRACK_X[0]:
            # tread plate over the tracks: a soft checker, a dark line where the fender joins the deck
            if ax < TRACK_X[0] + 0.5:
                return (YEL, 1.9)
            return (YEL, 2.9 if (math.floor(x) + math.floor(z)) % 4 else 2.4)
        if c.face in ("east", "west"):
            return (YEL, 3.2 if y > 14 else 2.4)                # the fender's lit edge
        return None
    m.box("deck", (-TRACK_X[1], 13, -33), (TRACK_X[1], DECK, 35), yellow(1.6, 2.2, 13, 15, extra=deck))

    # the fenders' noses over the tracks' front ends (hazard stripes), mud flaps behind
    def nose(c):
        x, y, z = c.p
        if c.face == "north":
            return stripes(c, abs(x), y, 2)
        if c.face == "up":
            return (YEL, 3.0)
        return None
    for s in (1, -1):
        xa, xb = sx(s, TRACK_X[0] + 3, TRACK_X[1])
        m.box("fender_nose", (xa, 11.5, -34.5), (xb, DECK, -33), yellow(1.6, 2.2, 11, 15, extra=nose))
        fl = P("rubber", 1, rim=0.3, decal=lambda c: ("rubber", 1.6 if math.floor(c.p[1]) % 2 else 1.1))
        xa, xb = sx(s, TRACK_X[0] + 0.5, TRACK_X[1] - 0.5)
        m.box("mud_flap", (xa, 7, 35), (xb, 13, 35.5), fl, faces=only(fl, "south", "north", "east", "west", "down"))

    # the counterweight behind: a thick graphite block, a hazard band across it, the tow hook
    def weight(c):
        x, y, z = c.p
        if c.face == "south" and 7 <= y < 11:
            return stripes(c, x, y, 3)
        if c.face in ("east", "west") and 7 <= y < 11:
            return ("hazard", 1.5)
        return None
    m.box("counterweight", (-TRACK_X[0], 5, 35), (TRACK_X[0], 13, BACK), graphite(1.0, 2.0, 5, 13, extra=weight))
    hk = P("steel", 3, rim=0.6)
    m.box("tow_hook", (-1.25, 6.5, BACK), (1.25, 8.5, BACK + 1.5), hk, faces=only(hk, "south", "up", "down", "east", "west"))


def _mount(m):
    m.group("mount")

    # the backing plate the cone's flange turns on: hazard stripes round its face and edges
    def plate(c):
        x, y, z = c.p
        if c.face == "north":
            r = math.hypot(x, y - AXIS_Y)
            if r < 9:
                return ("steel", 1.6)
            return stripes(c, x, y, 3)
        if c.face in ("east", "west"):
            return stripes(c, y, 0, 3)
        if c.face == "up":
            return stripes(c, x, 0, 3)
        if c.face == "south" and y > 27:
            return stripes(c, x, y, 3)                           # the ears' backs, towards the driver
        return (GRA, 1.0)
    pp = P(YEL, 3, rim=0.2, ao=0.5, grad=0, decal=plate)
    m.box("mount_plate", (-17, 3, FRONT), (17, 27, FRONT + 2), pp)
    # its upper corners stand as two ears: between them the driver sees the flange turn
    for s in (1, -1):
        xa, xb = sx(s, 11, 17)
        m.box("mount_ear", (xa, 27, FRONT), (xb, 33, FRONT + 2), pp)

    # the gearbox behind it: a steel casting, a bolted cover each side (hazard chevrons), ribs on top
    def gear(c):
        x, y, z = c.p
        if c.face == "up":
            return ("steel", 3.4 if math.floor(z) % 3 == 0 else 2.6)
        if c.face in ("east", "west") and math.floor(y) == 25:
            return ("steel", 3.4 if math.floor(z) % 2 else 2.4)   # the bolted joint under its lid
        return ("steel", lerp(y, 9, 27, 1.4, 2.6))
    gp = P("steel", 2, rim=0.5, grad=0, decal=gear)
    m.box("gearbox", (-8.5, 9, FRONT + 2), (8.5, 27, CAB[0]), gp)
    mp = P("blacksteel", 2, rim=0.6, decal=lambda c: ("blacksteel", 3.0 if c.face == "up" else 1.6 if math.floor(c.p[2]) % 2 else 2.2))
    m.box("drive_motor", (-4, 27, -33), (4, 30, -26.5), mp)
    hp = P("fox", 2, rim=0.4, decal=lambda c: ("fox", 3.2 if c.face == "up" else 2.2))
    m.box("motor_cap", (-2, 30, -31.5), (2, 31, -28), hp, faces=only(hp, "up", "north", "south", "east", "west"))

    # the lift arms: a yellow box beam each side from the cab's foot to the plate, a steel pin at each end
    def arm(c):
        x, y, z = c.p
        if c.face in ("east", "west"):
            for pz in (-31.5, -25.5):
                if abs(z - pz) < 1 and abs(y - 19.5) < 1:
                    return ("steel", 3.6 if y > 19.5 else 2.6)       # the pins
            if math.floor(y) == 15:
                return (YEL, 1.7)
        return None
    for s in (1, -1):
        xa, xb = sx(s, 8.5, 11.5)
        m.box("lift_arm", (xa, DECK, FRONT + 2), (xb, 23, CAB[0]), yellow(1.5, 2.4, 15, 23, extra=arm))
        # the lift ram under it: a bright rod out of a dark barrel
        rp = P("blade", 2, rim=0.3, decal=lambda c: ("blade", 3.0 if c.p[2] < -29 else 0.0) if c.p[2] < -29 else ("blacksteel", 1.8))
        xa, xb = sx(s, 11.5, 13.5)
        m.box("lift_ram", (xa, 15, -34), (xb, 17, -24), rp)

    # the lamp pod on each fender: a headlamp in a dark housing, an amber repeater on its outer side
    for s in (1, -1):
        xa, xb = sx(s, 16, 20.5)
        hpod = P("rubber", 1, rim=0.6, decal=lambda c: ("rubber", 2.4 if c.face == "up" else 1.3))
        m.box("lamp_pod", (xa, DECK, -33), (xb, 19, -30), hpod)
        lens(m, "headlamp", xa + 0.5, xb - 0.5, DECK + 0.5, 18.5, -33, "head")
        lens(m, "repeater", s * 20.5, s * 20.5, 16, 18, (-32.5, -30.5), "amber", face="east" if s > 0 else "west")


def _cab(m):
    m.group("cab")
    z0, z1 = CAB
    sy, sz = SEAT[1], SEAT[2]

    # the tub: a cowl in front (gauges towards the driver, a vent grille towards the drill), low sills, a wall behind
    def cowl(c):
        x, y, z = c.p
        fy = math.floor(y)
        if c.face == "south":
            if 20 <= fy <= 22 and abs(x) < 7:
                if abs(abs(x) - 3.5) < 1.5 and fy == 21:
                    return ("t5_led", 1.6)                       # two lit gauges
                return ("rubber", 1.2)
            return (YEL, 2.2)
        if c.face == "up":
            return ("rubber", 1.8) if abs(x) < 7 and z > z0 + 1.5 else (YEL, 3.0)
        if c.face in ("east", "west") and fy == 22:
            return ("rubber", 0.8)                               # the black band round the cab
        if c.face == "north" and fy == 22:
            return ("rubber", 0.8)
        return None
    m.box("cowl", (-12, DECK, z0), (12, 24, z0 + 3), yellow(1.5, 2.5, 15, 28, extra=cowl))

    def sill(c):
        x, y, z = c.p
        if c.face in ("east", "west"):
            fy, fz = math.floor(y), math.floor(z)
            if fy == 22:
                return ("rubber", 0.8)
            if fy == 16:
                return (YEL, 1.7)
        if c.face == "north" and y >= 24:
            # the wall behind the seat towards the driver: a dark pad
            return ("rubber", 1.5)
        return None
    for s in (1, -1):
        xa, xb = sx(s, 10.5, 12)
        m.box("sill", (xa, DECK, z0 + 3), (xb, 24, z1 - 1.5), yellow(1.5, 2.5, 15, 28, extra=sill))
    m.box("rear_wall", (-12, DECK, z1 - 1.5), (12, 28, z1), yellow(1.5, 2.5, 15, 28, extra=sill))

    def floor(c):
        return ("rubber", 1.6 if (math.floor(c.p[0]) + math.floor(c.p[2])) % 2 else 1.2)
    fp = P("rubber", 1, rim=0, decal=floor)
    one_face(m, "floor_mat", (-10.5, DECK, z0 + 3), (10.5, DECK + 0.25, z1 - 1.5), fp, "up")

    # the roll cage: four black posts, the roof on them (a dark rim, the yellow lid a step in)
    cage = graphite(1.2, 2.3, 24, 41, rim=0.7)
    for s in (1, -1):
        xa, xb = sx(s, 10.5, 12)
        m.box("post_front", (xa, 24, z0), (xb, ROOF, z0 + 1.5), cage)
        m.box("post_rear", (xa, 28, z1 - 1.5), (xb, ROOF, z1), cage)
    rim = graphite(2.0, 2.0, 0, 1, rim=0.7, extra=lambda c: (GRA, 0.6) if c.face == "down" else None)
    m.box("roof_rim", (-12.5, ROOF, z0 - 1), (12.5, ROOF + 0.75, z1 + 0.5), rim)

    def lid(c):
        if c.face == "up":
            return (YEL, 3.0 if math.floor(c.p[2] - z0) % 7 else 2.0)     # pressed ribs across the lid
        return (YEL, 3.2)
    m.box("roof", (-11.5, ROOF + 0.75, z0), (11.5, ROOF + 1.5, z1 - 0.5), P(YEL, 2, rim=0.6, grad=0, decal=lid))

    # the mesh guard behind the driver's head (between the rear posts)
    def mesh(c):
        u, v = c.u, c.v
        if u in (0, c.nu - 1) or v in (0, c.nv - 1):
            return raw(GRA, 2)
        if u % 4 == 0 or v % 4 == 0:
            return raw(GRA, 1)
        return ("raw", CLEAR)
    mp = Paint(GRA, 2, noise=0, light=False, decal=mesh)
    m.box("mesh_guard", (-10.5, 28, z1 - 0.875), (10.5, ROOF, z1 - 0.625), mp, faces=only(mp, "north", "south"))

    # two work lamps under the roof's front edge
    for s in (1, -1):
        xa, xb = sx(s, 5.5, 10)
        lamp_box(m, "work_lamp", xa, xb, ROOF - 3, ROOF, z0 + 0.5, depth=1.75)
        lens(m, "work_lamp_lens", xa + 0.5, xb - 0.5, ROOF - 2.5, ROOF - 0.5, z0 - 1.25, "head")

    wl = P("rubber", 1, rim=0.6, decal=lambda c: ("rubber", 2.2 if c.face == "up" else 1.2))
    m.box("work_lamp_rear", (-3, ROOF - 2.5, z1), (3, ROOF, z1 + 1.5), wl)
    lens(m, "work_lamp_rear_lens", -2.5, 2.5, ROOF - 2, ROOF - 0.5, z1 + 1.5, "head", face="south")

    # the amber beacon on the roof (it glows)
    m.box("beacon_base", (-2, ROOF + 1.5, -9.5), (2, ROOF + 2.25, -5.5), P("rubber", 2, rim=0.5))

    def dome(c):
        if c.face == "up":
            return ("t5_beacon", 2.2)
        return ("t5_beacon", 2.8 if abs(c.p[0]) < 0.75 or abs(c.p[2] + 7.5) < 0.75 else 1.8)
    m.box("beacon", (-1.5, ROOF + 2.25, -9), (1.5, ROOF + 4, -6), P("t5_beacon", 2, light=False, glow=True, decal=dome))

    # the seat: a low cushion and a tall back, black with orange inserts; a joystick console each side
    seatp = dict(bolster=("rubber", 2), insert=("fox", 1.6), stitch=("fox", 3))
    lo, hi = (-4.5, DECK, sz - 5), (4.5, sy - 2.25, sz + 2.5)
    m.box("seat", lo, hi, P("rubber", 2, decal=upholstery(lo=lo, hi=hi, **seatp)))
    lo, hi = (-4.5, DECK, sz + 2.5), (4.5, 33, z1 - 1.5)
    m.box("seat_back", lo, hi, P("rubber", 2, decal=upholstery(lo=lo, hi=hi, **seatp)))
    for s in (1, -1):
        xa, xb = sx(s, 6.25, 9.75)
        cp = P("rubber", 2, rim=0.5, decal=lambda c: ("rubber", 2.6 if c.face == "up" else 1.5))
        m.box("console", (xa, DECK, sz - 5), (xb, 20.5, sz + 2.5), cp)
        xa, xb = sx(s, 7.5, 8.5)
        jp = P("steel", 3, rim=0.3, decal=lambda c: ("fox", 2.6) if c.p[1] > 23 else ("steel", 3.0))
        m.box("joystick", (xa, 20.5, sz - 3.5), (xb, 24.5, sz - 2.5), jp)

    # a mirror on each front post, a grab bar beside the left entry and on the rear posts
    def glass(c):
        if c.face == "south":
            if c.u in (0, c.nu - 1) or c.v in (0, c.nv - 1):
                return ("rubber", 1)
            return ("glass", 3 if c.v == 1 else 2)
        return ("rubber", 2.4 if c.face == "up" else 1.5)
    gp = P("rubber", 1, rim=0.5, decal=glass)
    for s in (1, -1):
        xa, xb = sx(s, 12, 14)
        ap = P("rubber", 2, rim=0.4)
        m.box("mirror_arm", (xa, 33, z0 + 0.25), (xb, 34, z0 + 1.25), ap, faces=only(ap, "up", "down", "north", "south"))
        xa, xb = sx(s, 13.5, 16.5)
        m.box("mirror", (xa, 31, z0 - 0.5), (xb, 36, z0 + 1), gp)
        bar = P("blade", 2, grad=0, rim=0.6)
        xa, xb = sx(s, 12, 12.75)
        side = "east" if s > 0 else "west"
        m.box("grab", (xa, 25.5, z0 + 0.25), (xb, 31.5, z0 + 1), bar, faces=only(bar, side, "north", "south", "up", "down"))
        m.box("grab", (xa, 31, z1 - 1.25), (xb, 37, z1 - 0.5), bar, faces=only(bar, side, "north", "south", "up", "down"))

    # the step on the left, under the entry: a bright tread on two hangers
    def tread(c):
        if c.face == "up":
            return ("blade", 3.2) if math.floor(c.p[2]) % 2 else ("steel", 2.4)
        return ("rubber", 1.6)
    tp = P("rubber", 1, rim=0.4, decal=tread)
    m.box("step", (-TRACK_X[1] - 1.5, 7, -17), (-TRACK_X[1], 8, -9), tp)
    hg = P("rubber", 1, rim=0.3)
    for za in (-17, -10):
        m.box("step_hanger", (-TRACK_X[1] - 0.75, 8, za), (-TRACK_X[1], 13, za + 1), hg, faces=only(hg, "west", "north", "south"))


def _hopper(m):
    m.group("hopper")
    z0, z1 = HOP

    def side(c):
        x, y, z = c.p
        fy = math.floor(y)
        if c.face in ("east", "west"):
            k = math.floor(z - z0) % 5
            if fy == 15:
                return (GRA, 1.4)                                # the dark foot
            if k == 1:
                return (YEL, 3.2)                                # a pressed rib: its lit edge
            if k == 2:
                return (YEL, 1.7)                                #   and its shadow
        if c.face in ("north", "south"):
            k = math.floor(x + 13) % 6
            if fy == 15:
                return (GRA, 1.4)
            if k == 2:
                return (YEL, 3.2)
            if k == 3:
                return (YEL, 1.7)
        if c.face == "up":
            return (GRA, 0.8)                                    # the bin's floor between the rim's walls
        return None
    m.box("hopper", (-13, DECK, z0), (13, 25, z1), yellow(1.4, 2.3, 15, 31, extra=side))

    def rim(c):
        x, y, z = c.p
        if c.face == "up":
            return (GRA, 2.6)                                    # the worn steel lip
        if math.floor(y) == 29:
            return (GRA, 1.6)
        if c.face == "down":
            return (YEL, 1.3)
        return None
    rp = yellow(2.0, 2.6, 25, 30, extra=rim)
    m.box("hopper_rim", (-14, 25, z0 - 0.5), (-12.5, 30, z1 + 0.5), rp)
    m.box("hopper_rim", (12.5, 25, z0 - 0.5), (14, 30, z1 + 0.5), rp)
    m.box("hopper_rim", (-12.5, 25, z0 - 0.5), (12.5, 30, z0 + 1), rp)
    m.box("hopper_rim", (-12.5, 25, z1 - 1), (12.5, 30, z1 + 0.5), rp)

    # the ore in it: broken rock in two heaps, a few bright nuggets
    def ore(c):
        x, y, z = c.p
        gx, gy, gz = math.floor(x / 2), math.floor(y / 2), math.floor(z / 2)
        r = h3(gx, gy, gz, 17)
        if r < 0.07:
            return ("gold", 2.2)
        if r < 0.13:
            return ("copper", 2.6)
        v = 1.2 + 1.6 * h3(gx, gy, gz, 18)
        return ("drill_ore", v + (0.7 if c.face == "up" else 0))
    op = P("drill_ore", 2, rim=0.4, ao=0.6, decal=ore)
    m.box("ore", (-12.5, 25, z0 + 1), (12.5, 26.5, z1 - 1), op)
    m.box("ore", (-9, 26.5, z0 + 4), (8, 28.5, z1 - 3), op)
    m.box("ore", (-5, 28.5, z0 + 7), (4, 30.5, z1 - 7), op)


def _conveyor(m):
    m.group("conveyor")
    z0, z1 = -29, 3
    y0 = 17
    L = (z1 - z0) / math.cos(math.radians(22.5))

    def belt(c):
        x, y, z = c.p
        if c.face == "up":
            if x < 16 or x >= 20:
                return (YEL, 3.2)                               # the trough's side rails
            k = math.floor(z - z0) % 4
            if k == 0:
                return ("steel", 3.0)                           # a cleat
            if h3(math.floor(x), 3, math.floor(z), 23) < 0.16:
                return ("drill_ore", 2.4)                       # a little ore riding up
            return ("rubber", 1.0)
        if c.face in ("east", "west"):
            if y > y0 + 1.25:
                return (YEL, 2.9)
            return (YEL, 2.2) if math.floor(z - z0) % 8 else (GRA, 1.2)
        if c.face == "down":
            return (GRA, 0.6)
        return (GRA, 1.4)
    bp = P(YEL, 2, rim=0, grad=0, ao=0.4, decal=belt)
    m.box("conveyor", (15.5, y0, z0), (20.5, y0 + 2, z0 + L), bp, rotation=("x", -22.5, (0, y0, z0)))

    t = math.tan(math.radians(22.5))
    leg = graphite(1.4, 2.0, 15, 30, rim=0.4)
    for za in (-15, -2):
        top = y0 + (za + 0.75 - z0) * t - 0.2
        m.box("conveyor_leg", (17, DECK, za), (19, top, za + 1.5), leg)
    # its foot by the mount (the pick-up end) and the discharge hood over the hopper's rim
    foot = graphite(1.4, 2.2, 15, 19, rim=0.5)
    m.box("conveyor_foot", (15, DECK, z0 - 1), (21, 18, z0 + 3), foot)

    def hood(c):
        if c.face == "west" or c.face == "down":
            return (GRA, 0.6)                                   # its dark mouth over the bin
        return None
    m.box("discharge_hood", (12, 29.5, 0.5), (21, 33.5, 5.5), yellow(2.0, 2.6, 29, 34, extra=hood))


def _engine(m):
    m.group("engine")
    z0, z1 = ENG

    def hood(c):
        x, y, z = c.p
        fy, fz = math.floor(y), math.floor(z)
        if c.face in ("east", "west"):
            if 17 <= fy <= 21 and z0 + 3 <= fz < z1 - 3:
                if fy in (17, 19, 21):
                    return ("rubber", 0.4)                       # the louvres' slots
                return (YEL, 3.2)
            if fz == math.floor(z0 + 1) or fy == 15:
                return (YEL, 1.7)                                # shut lines
        if c.face == "south":
            if abs(x) < 8 and 16.5 <= y < 23.5:
                if abs(x) >= 7 or fy in (16, 23):
                    return ("steel", 2.8)                        # the radiator grille's frame
                return ("rubber", 0.4) if math.floor(x) % 2 else ("steel", 1.8)
        return None
    hp = yellow(1.4, 2.5, 15, 27, extra=hood)
    m.box("hood", (-12.5, DECK, z0), (12.5, 24, z1), hp)

    def top(c):
        x, y, z = c.p
        if c.face == "up":
            if abs(x) < 0.5:
                return (YEL, 2.2)                                # the hood's centre hinge
            return (YEL, 3.1)
        return (YEL, 3.2)
    tp = P(YEL, 2, rim=0.5, grad=0, decal=top)
    m.box("hood_top", (-10.5, 24, z0), (10.5, 26, z1), tp)
    bev = P(YEL, 2, rim=0, grad=0, light=False, decal=lambda c: (YEL, 2.7))
    for s in (1, -1):
        chamfer(m, "hood_bevel", s, 12.5, 26, z0, z1, bev)

    # tail lamps and reflectors on the back
    for s in (1, -1):
        xa, xb = sx(s, 9, 11.5)
        lens(m, "tail_lamp", xa, xb, 19, 22.5, z1, "red", face="south")
        lens(m, "reflector", xa, xb, 17, 18, z1, "amber", face="south")

    # the muffler and its stack on the left, the air cleaner on the right
    mp = P("blacksteel", 2, rim=0.6, decal=lambda c: ("blacksteel", 2.8 if c.face == "up" else 1.3 if math.floor(c.p[2]) % 3 == 0 else 1.9))
    m.box("muffler", (-9.5, 26, z0 + 3), (-5.5, 29, z1 - 3), mp)

    def stack(c):
        x, y, z = c.p
        if c.face == "up":
            return ("rubber", 0.2)                               # soot in its mouth
        if y > 37:
            return ("blade", 3.0)
        return ("steel", 3.4 if c.face in ("north", "west") else 2.4) if y > 31 else ("blacksteel", 1.6)
    sp = P("steel", 3, rim=0.3, grad=0, decal=stack)
    m.box("exhaust_stack", (-8.5, 29, z0 + 6), (-6.5, 38, z0 + 8), sp)
    cap = P("blade", 2, rim=0.4, grad=0)
    m.box("exhaust_cap", (-9, 38, z0 + 5.5), (-6, 38.5, z0 + 8.5), cap, rotation=("x", 22.5, (0, 38, z0 + 8.5)))

    def cleaner(c):
        x, y, z = c.p
        if c.face == "up":
            return ("rubber", 2.6)
        return ("steel", 3.0) if math.floor(y) == 28 else ("rubber", 1.6)
    cp = P("rubber", 2, rim=0.5, decal=cleaner)
    m.box("air_cleaner", (5.5, 26, z0 + 3), (9.5, 30, z0 + 8), cp)
    pc = P("fox", 2, rim=0.5, decal=lambda c: ("fox", 3.0 if c.face == "up" else 2.0))
    m.box("air_intake", (6.5, 30, z0 + 4.5), (8.5, 31.5, z0 + 6.5), pc)


def _lockers(m):
    """What stands on the fenders beside the hopper: the fuel tank on the left (an orange cap, a level stripe), a tool
    locker on the right behind the conveyor; a red fire extinguisher on the cab's left rear post."""
    m.group("lockers")

    def tank(c):
        x, y, z = c.p
        if c.face == "up":
            return ("blacksteel", 3.0)
        if c.face == "west" and math.floor(z) == 4:
            return ("blade", 2.6 if y < 19 else 1.2)             # the sight glass
        if math.floor(y) in (16, 19):
            return ("blacksteel", 1.2)                           # the straps
        return ("blacksteel", 2.2 if y > 18 else 1.8)
    tk = P("blacksteel", 2, rim=0.6, grad=0, decal=tank)
    m.box("fuel_tank", (-20.5, DECK, 1), (-14.5, 21, 12), tk)
    cap = P("fox", 2, rim=0.5, decal=lambda c: ("fox", 3.0 if c.face == "up" else 2.0))
    m.box("fuel_cap", (-18.5, 21, 3), (-16.5, 22, 5), cap, faces=only(cap, "up", "north", "south", "east", "west"))

    def locker(c):
        x, y, z = c.p
        if c.face == "up":
            return (GRA, 3.0)
        if c.face == "east":
            fy, fz = math.floor(y), math.floor(z)
            if fy == 19:
                return (GRA, 1.0)                                # the lid's shut line
            if fy == 18 and fz in (11, 15):
                return ("blade", 2.4)                            # latches
        return (GRA, 2.4 if y > 19 else 1.9)
    lk = P(GRA, 2, rim=0.6, grad=0, decal=locker)
    m.box("tool_locker", (14.5, DECK, 8), (20.5, 21, 19), lk)

    def ext(c):
        y = c.p[1]
        if y > 29:
            return ("rubber", 1.6)
        return ("signal_red", 1.4 if c.face == "west" else 0.8) if not 26 <= y < 27 else ("car_white", 2.6)
    ex = P("signal_red", 1, rim=0.3, grad=0, decal=ext)
    m.box("extinguisher", (-14, 24.5, CAB[1] - 1.75), (-12, 30, CAB[1] + 0.25), ex)


def _rails(m):
    """Hand rails along the deck's edges beside the hopper and the engine: a see-through plane each (a top rail, a
    knee rail, posts)."""
    m.group("rails")

    def rail(z0, z1):
        posts = [z0, z1 - 1] + [round(z0 + (z1 - 1 - z0) * k / 3) for k in (1, 2)]

        def decal(c):
            y, z = c.p[1], c.p[2]
            fy, fz = math.floor(y), math.floor(z)
            if fy == 21:
                return raw("blade", 2)
            if fz in posts:
                return raw("blade", 1)
            if fy == 18:
                return raw("steel", 3)
            return ("raw", CLEAR)
        return Paint("blade", 2, noise=0, light=False, decal=decal)
    rp = rail(13, ENG[1])
    m.box("hand_rail", (-TRACK_X[1] + 0.375, DECK, 13), (-TRACK_X[1] + 0.625, 22, ENG[1]), rp, faces=only(rp, "east", "west"))
    rp = rail(20, ENG[1])
    m.box("hand_rail", (TRACK_X[1] - 0.625, DECK, 20), (TRACK_X[1] - 0.375, 22, ENG[1]), rp, faces=only(rp, "east", "west"))


# ================================================================================================
# The cone (the turning part): unscaled, its axis the z axis through the model's (8, 8, 8)
# ================================================================================================

T8 = math.tan(math.radians(22.5))
# the steps from the flange to the point: (apothem, back z, front z); the tip is at -CONE_L / 2
CONE_STEPS = ((16.0, 13, 9.5), (13.5, 9.5, 5), (10.75, 5, 0), (8.0, 0, -4.5), (5.25, -4.5, -8.5), (2.75, -8.5, -11.5))


def _turned(x, y, deg):
    a = math.radians(deg)
    return x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a)


def _part(m, name, frm, to, paint, keep, rotation=None):
    """A box of the cone that shows only the faces `keep`: the others lie inside the cone (under the slabs turned
    45 degrees beside it, which the model check cannot see: marked open, like a pane's inner face)."""
    m.box(name, frm, to, paint, faces={f: (paint if f in keep else None) for f in ALL_FACES}, rotation=rotation)
    m.elements[-1].setdefault("open", set()).update(f for f in ALL_FACES if f not in keep)


ALL_FACES = ("north", "south", "east", "west", "up", "down")


def drill_rig_cone():
    m = BModel("drill_rig_cone", shift=(8, 8, 8), floor=None)
    m.group("cone")

    def skin(k, phi, flange):
        """The paint of one slab of step k, the slab turned phi degrees about z: spiral flutes round the cone."""
        a, zb, zf = CONE_STEPS[k]

        def decal(c):
            x, y = _turned(c.p[0], c.p[1], phi)
            z = c.p[2]
            th = math.atan2(y, x) / (2 * math.pi)
            lit = (y - 0.4 * x) / max(1.0, math.hypot(x, y))          # baked: where the light falls when it stands still
            if c.face == "south":
                # the flange's back, seen from the cab: dark spokes on steel, so its turning shows
                r = math.hypot(x, y)
                if r < 6 or r > a - 1.5:
                    return ("blacksteel", 2.0)
                return ("blacksteel", 1.0) if (th * 6) % 1.0 < 0.5 else ("steel", 3.0 if lit > 0 else 2.4)
            if c.face == "north":
                # the step's shoulder: a bright ring, the flutes cut through it
                if flange:
                    return ("blacksteel", 2.6 if lit > 0 else 2.0)
                return ("steel", 4.0 if lit > 0 else 3.2)
            if flange:
                # the base flange: dark steel, a bolt on every flat
                u = (x * math.sin(math.radians(round(th * 8) * 45)) - y * math.cos(math.radians(round(th * 8) * 45)))
                if abs(u) < 1.0 and abs(z - (zb + zf) / 2) < 1.0:
                    return ("blade", 2.2)
                return ("blacksteel", 2.4 if lit > 0.2 else 1.8 if lit > -0.4 else 1.3)
            h = (th * 4 + z / 9.0) % 1.0
            if h < 0.26:
                return ("steel", 0.6)                                  # a flute
            if h < 0.4:
                return ("blade", 2.2)                                  # its cutting edge
            return ("steel", 3.2 if lit > 0.2 else 2.6 if lit > -0.4 else 2.0)
        return Paint("steel", 3, noise=0, light=False, decal=decal)

    for k, (a, zb, zf) in enumerate(CONE_STEPS):
        b = a * T8
        back = zb + (0.75 if k else 0)                  # each step's root stands inside the step behind it
        # four slabs make the eight flats; no two shoulders in one plane (each a little further back)
        for j, (phi, wide) in enumerate(((0, True), (0, False), (45, True), (-45, True))):
            p = skin(k, phi, k == 0)
            zz = zf + 0.15 * j
            if wide:
                frm, to = (-a, -b, zz), (a, b, back - (0.15 * j if k == 0 else 0))
                keep = ("east", "west", "north") + (("south",) if k == 0 else ())
            else:
                frm, to = (-b, -a, zz), (b, a, back - (0.15 * j if k == 0 else 0))
                keep = ("up", "down", "north") + (("south",) if k == 0 else ())
            _part(m, f"step{k}", frm, to, p, keep, ("z", phi, (0, 0, 0)) if phi else None)
    # the point
    tip = Paint("blade", 2, noise=0, light=False, decal=lambda c: ("blade", 3.0 if c.face in ("north", "up") else 2.0))
    _part(m, "point", (-1.25, -1.25, -CONE_L / 2), (1.25, 1.25, -11), tip, ("north", "east", "west", "up", "down"))

    # the picks: four on each step, set along the flutes' spiral (a step on, a sixteenth of a turn round): a dark
    # steel holder, the carbide tip bright
    for k, (a, zb, zf) in enumerate(CONE_STEPS[:5]):
        zc = (zb + zf) / 2 - (0.5 if k else 0)
        size = 1.25 if k < 4 else 1.0
        for q in range(4):
            deg = q * 90 + k * 22.5
            card = round(deg / 90) * 90
            d = deg - card                                  # -45 .. 45 from a main direction
            r0 = a / math.cos(math.radians(d % 45 if d % 45 <= 22.5 else 45 - d % 45)) - 0.6
            r1 = r0 + 2.4
            zz = (zc - size, zc + size)
            c4 = (card // 90) % 4
            if c4 == 0:
                frm, to, keep = (r0, -size, zz[0]), (r1, size, zz[1]), ("east", "north", "south", "up", "down")
            elif c4 == 1:
                frm, to, keep = (-size, r0, zz[0]), (size, r1, zz[1]), ("up", "north", "south", "east", "west")
            elif c4 == 2:
                frm, to, keep = (-r1, -size, zz[0]), (-r0, size, zz[1]), ("west", "north", "south", "up", "down")
            else:
                frm, to, keep = (-size, -r1, zz[0]), (size, -r0, zz[1]), ("down", "north", "south", "east", "west")
            p = _pick_paint(c4)
            _part(m, "pick", frm, to, p, keep, ("z", d, (0, 0, 0)) if d else None)
    m.display = presets.furniture(gui_scale=0.4)
    return m


def _pick_paint(c4):
    """A pick pointing along main direction c4 (0 +x, 1 +y, 2 -x, 3 -y): a dark holder, the outer end bright carbide."""
    axis, sign = ((0, 1), (1, 1), (0, -1), (1, -1))[c4]
    out = ("east", "up", "west", "down")[c4]

    def decal(c):
        r = c.p[axis] * sign
        hi = max(c.lo[axis] * sign, c.hi[axis] * sign)
        if c.face == out:
            return ("blade", 3.4)
        if r > hi - 0.9:
            return ("blade", 3.0 if c.face == "north" else 2.4)
        return ("blacksteel", 2.0 if c.face == "north" else 1.5)
    return Paint("blacksteel", 2, noise=0, light=False, decal=decal)


ALL = {"drill_rig": drill_rig, "drill_rig_cone": drill_rig_cone}
