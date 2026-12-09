"""
5세대 공장 라인 (economy: FactoryLayout props, README "회사 · 공장"): the stations and the office drawn as display models
over barrier blocks (the barriers take the clicks and the bumps, the models give the look):

    factory_stock_rack     입고장: blue pallet racking, two levels, full of goods (sacks, crates, drums, cartons)
    factory_hopper         ① 투입구: a steel feed hopper on legs over the belt, a control box with lamps
    factory_processor      ② 가공기: a steel process cabinet over the belt, a glowing kiln window, a pressure dial,
                           an exhaust stack, the operator's panel with a big lever on its right
    factory_processor_run  the same working: its kiln window glows, its amber lamp on
    factory_pack_table     ③ 포장대: a stainless packing table across the belt, flat cartons, a tape gun, a label
                           printer, a roll of stretch film
    factory_conveyor       the belt from ① to ④: rubber band on a steel frame with rollers and legs
    factory_conveyor_run   the same, running (its cleats slide along: an animated texture), shown while the line works
    factory_pallet_bay     ④ 적재 칸: a floor scale with a hazard edge and a weight readout on a post
    factory_office         사무실: a desk with a monitor (glowing), a chair, a filing cabinet, a whiteboard, a safe,
                           a water cooler and a plant
    factory_ship_rack      출하 랙: a short orange rack outside the shutter, wrapped pallets on it
    factory_robot_arm      자동화동: a yellow six-axis robot arm on a base (two of them)
    factory_packer         자동화동: a boxed packing robot with a window and a stack light
    factory_sofa[_old|_smart], factory_coffee_table[_old|_smart], factory_bookcase, factory_coffee_bar,
    factory_floor_lamp[_old|_smart], factory_plant[_old]: 사무실 가구 (FactoryLayout.officeRoom)
    factory_extinguisher   소화기: a red ABC extinguisher (gauge, black valve and lever, hose to a nozzle) in a steel
                           floor stand, a red "소화기" board on a post over it

Drawn in the lot's own frame so the layout can place them as they are: px (16 a block) round the prop's point, floor
y = 0, x = the lot's x (its right when facing the yard's back), z = the lot's z (towards the back wall). The item
display stands at yaw 0 of the lot (FactoryLayout.Prop), which shows a model's north face to the lot's +z: so the
drawing's z is flipped once here (Lz) and nothing else has to think about it.

    BModel(scale=4, shift=(8, -8, 8)): big pieces fit -16..32, the display scale 4 brings them back to real size.
"""

from stsv_assets import presets
from stsv_assets.bake import Paint, cyl
from models.unflicker import FlickerFree
from models.marks import Rule, marks

S = 4
# the machines' colours a little more vivid (factory_assets.saturate: every texture's saturation x this)
SATURATION = 1.35


class Lz:
    """A BModel drawn in the lot's frame (z flipped); boxes that would flicker are moved apart (models/unflicker.py)."""

    def __init__(self, name, gui=0.25):
        self.m = FlickerFree(name, floor=0, shift=(8, -8, 8), scale=S)
        self.m.display = presets.furniture(gui_scale=gui)

    def group(self, g):
        self.m.group(g)

    def box(self, name, a, b, paint):
        self.m.box(name, (a[0], a[1], -b[2]), (b[0], b[1], -a[2]), paint)

    def cyl(self, name, c, d, lo, hi, paint, axis="y"):
        if axis == "y":
            cyl(self.m, name, (c[0], -c[1]), d, lo, hi, paint, axis="y")
        elif axis == "x":
            cyl(self.m, name, (c[0], -c[1]), d, lo, hi, paint, axis="x")
        else:
            cyl(self.m, name, c, d, -hi, -lo, paint, axis="z")


STEEL = Paint("steel", 2, "metal")
STEEL_L = Paint("steel", 3, "metal")
STEEL_D = Paint("iron", 1, "metal")
STAINLESS = Paint("steel", 3, "grain", axis="x", noise=0.02)
DARK = Paint("iron", 0, "metal")
RUBBER = Paint("rubber", 1, noise=0.03)
BELT = Paint("rubber", 1, "grain", axis="x", noise=0.04)
RACK_BLUE = Paint("police_blue", 2, "metal")
BEAM_ORANGE = Paint("vermilion", 2, "metal")
YELLOW = Paint("hazard", 2, "metal")
YELLOW_D = Paint("hazard", 1, "metal")
GREEN_CAB = Paint("sign_green", 1, "metal")
WOOD = Paint("wood", 2, "planks", axis="x", width=3)
WOOD_D = Paint("wood_dark", 1, "grain", axis="x")
CARTON = Paint("clay", 3, "plain", noise=0.05)
CARTON_D = Paint("clay", 2, noise=0.04)
TAPE = Paint("clay", 4, noise=0)
BURLAP = Paint("burlap", 2, "weave")
DRUM_BLUE = Paint("truck_blue", 2, "metal")
DRUM_RED = Paint("signal_red", 2, "metal")
FILM = Paint("glass", 3, noise=0.02)
PAPER = Paint("paper", 3, noise=0.02)
LAMP_G = Paint("signal_green", 3, noise=0, light=False, glow=True)
LAMP_R = Paint("signal_red", 3, noise=0, light=False, glow=True)
LAMP_Y = Paint("glow_amber", 2, noise=0, light=False, glow=True)
GLOW_FIRE = Paint("fire", 3, noise=0.1, light=False, glow=True)
SCREEN = Paint("glow_cyan", 2, noise=0.03, light=False, glow=True)
DIAL = Paint("dial", 2, noise=0, light=False)
GLASS = Paint("glass", 2, noise=0.01)
BLACK = Paint("soot", 1, noise=0.02)
WHITE = Paint("car_white", 3, noise=0.01)
CHAIR = Paint("tint", 1, noise=0.02)
LEAF = Paint("leaf", 2, "speckle")
POT = Paint("terracotta", 2)


def _goods_crate(L, x, y, z, w, d, h, paint, strap=True):
    L.box("crate", (x, y, z), (x + w, y + h, z + d), paint)
    if strap:
        L.box("strap", (x + w / 2 - 1, y, z - 0.25), (x + w / 2 + 1, y + h + 0.25, z + d + 0.25), Paint("fabric_red", 2, noise=0))


def _pallet(L, x, y, z, w=14, d=14):
    for zz in (z, z + d / 2 - 1, z + d - 2):
        L.box("stringer", (x, y, zz), (x + w, y + 1.5, zz + 2), WOOD_D)
    L.box("deck", (x, y + 1.5, z), (x + w, y + 2.5, z + d), WOOD)
    return y + 2.5


# ================================================================================================
# 입고장: 7 wide (x -56..56), 1 deep (z -8..8), two levels and a top beam
# ================================================================================================

def _pal(L, x, y, z, w, d=12):
    """A pallet in one box: the deck boards and the gaps under them painted on its sides."""
    L.box("pallet", (x, y, z), (x + w, y + 2.5, z + d),
          Paint("wood", 2, "planks", axis="x", width=3, decal=marks(Rule("side", ("wood_dark", 0), y=(0.0, 0.55), x=(0.12, 0.45)),
                                                                    Rule("side", ("wood_dark", 0), y=(0.0, 0.55), x=(0.55, 0.88)),
                                                                    Rule("side", ("wood_dark", 0), y=(0.0, 0.55), z=(0.12, 0.45)),
                                                                    Rule("side", ("wood_dark", 0), y=(0.0, 0.55), z=(0.55, 0.88)))))
    return y + 2.5


def _round(L, name, cx, cz, d, lo, hi, paint):
    """A drum standing up in two crossed boxes."""
    a, b = d / 2, d / 2 * 0.62
    L.box(name, (cx - a, lo, cz - b), (cx + a, hi, cz + b), paint)
    L.box(name, (cx - b, lo, cz - a), (cx + b, hi, cz + a), paint)


def stock_rack():
    L = Lz("factory_stock_rack", gui=0.12)
    L.group("frame")
    for x in (-56, -19, 18, 54):
        for z in (-7, 5):
            L.box("upright", (x, 0, z), (x + 2, 40, z + 2), RACK_BLUE(decal=marks(Rule("side", ("police_blue", 0), y=(0.4, 0.6, 10)))))
        L.box("brace", (x, 12, -5), (x + 2, 13, 5), RACK_BLUE)
    signs = marks(Rule("side", ("police_blue", 3), x=(0.13, 0.19), y=(0.1, 0.9)), Rule("side", ("sign_green", 2), x=(0.48, 0.54), y=(0.1, 0.9)),
                  Rule("side", ("signal_red", 2), x=(0.83, 0.89), y=(0.1, 0.9)))
    for y in (19, 37):
        for z in (-8, 6):
            L.box("beam", (-54.5, y, z), (54.5, y + 2.5, z + 2), BEAM_ORANGE(decal=signs) if y == 37 and z == -8 else BEAM_ORANGE)
    L.box("deck", (-55, 21.5, -6), (55, 22, 6), STEEL)
    L.group("goods")
    # bay 1 (left): rice sacks and a crate below, a crate and two blue drums above
    top = _pal(L, -52, 0.5, -6, 14)
    L.box("sacks", (-51.5, top, -5.5), (-38.5, top + 5, 5.5), BURLAP(decal=marks(Rule("side", ("burlap", 1), x=(0.0, 0.06, 2)), Rule("up", ("burlap", 1), x=(0.0, 0.06, 2)))))
    L.box("sack", (-49, top + 5, -4), (-41, top + 8.5, 4), Paint("burlap", 3, "weave", decal=marks(Rule("up", ("signal_red", 1), x=(0.3, 0.7), z=(0.3, 0.7)))))
    top = _pal(L, -36, 0.5, -6, 14)
    _goods_crate(L, -35, top, -5, 12, 10, 12, CARTON)
    _goods_crate(L, -52, 22, -5, 12, 10, 12, Paint("wood", 1, "planks", axis="y", width=4), strap=False)
    for x in (-34, -27):
        _round(L, "drum", x, 0, 6, 22, 32, DRUM_BLUE(decal=marks(Rule("side", ("iron", 1), y=(0.28, 0.36)), Rule("side", ("iron", 1), y=(0.66, 0.74)),
                                                                Rule("up", ("steel", 3), x=(0.6, 0.8), z=(0.6, 0.8)))))
    # bay 2 (middle): cartons wrapped in film and loose cartons below, a pallet of steel coils above
    top = _pal(L, -16, 0.5, -6, 15)
    L.box("cartons", (-15, top, -5), (-2, top + 12, 5),
          CARTON(decal=marks(Rule("side", ("glass", 3), y=(0.08, 0.92), x=(0.0, 0.18, 3)), Rule("side", ("clay", 1), y=(0.0, 0.04, 3)))))
    top = _pal(L, 1, 0.5, -6, 15)
    for (x, h) in ((2, 8), (9, 12)):
        _goods_crate(L, x, top, -5, 6, 10, h, CARTON_D, strap=False)
    top = _pal(L, -14, 22, -6, 26)
    for x in (-12, -2, 8):
        L.box("coil", (x, top, -4), (x + 7, top + 8, 4), Paint("steel", 2, "grain", axis="x", decal=marks(Rule(("east", "west"), ("iron", 0), y=(0.35, 0.65), z=(0.35, 0.65)))))
        L.box("coil", (x, top + 1.5, -5.5), (x + 7, top + 6.5, 5.5), Paint("steel", 2, "grain", axis="x"))
    # bay 3 (right): red drums below, a crate of bottles; cartons above
    for x in (24, 31):
        _round(L, "drum", x, -1, 6, 0.5, 13, DRUM_RED(decal=marks(Rule("side", ("iron", 1), y=(0.42, 0.5)))))
    top = _pal(L, 40, 0.5, -6, 13)
    _goods_crate(L, 41, top, -5, 11, 10, 9, Paint("wood", 2, "planks", axis="y", width=3))
    L.box("necks", (42, top + 9, -3), (51, top + 11.5, 2),
          Paint("bottle_green", 2, noise=0, decal=marks(Rule("up", ("signal_red", 1), x=(0.3, 0.7, 3), z=(0.3, 0.7, 2)), Rule("all", ("bottle_green", 0), x=(0.0, 0.15, 3)))))
    top = _pal(L, 22, 22, -6, 30)
    for (x, w, h, p) in ((23, 9, 9, CARTON), (33, 9, 11, CARTON_D), (43, 8, 7, CARTON)):
        _goods_crate(L, x, top, -5, w, 10, h, p, strap=x == 33)
    return L.m



# ================================================================================================
# 3.169.0 redraw: clean paints, angled panels (22.5 / 45 degree boxes like the 후원 탈것), octagon rounds
# ================================================================================================

C_STEEL = Paint("steel", 3, "grain", axis="y", noise=0.01)
C_STEEL_X = Paint("steel", 3, "grain", axis="x", noise=0.01)
C_STEEL_D = Paint("iron", 1, "metal", noise=0.015)
C_DARK = Paint("iron", 0, "metal", noise=0.015)
C_YEL = Paint("hazard", 1, "metal", noise=0.015)
C_YEL_D = Paint("hazard", 0, "metal", noise=0.015)
C_GREEN = Paint("sign_green", 1, "metal", noise=0.015)
C_GREEN_L = Paint("sign_green", 2, "metal", noise=0.015)
C_RED = Paint("signal_red", 2, "metal", noise=0.01)
C_WHITE = Paint("car_white", 3, noise=0.005)


def _stripes(c):
    """Black chevrons on a yellow edge (any side face)."""
    if c.face in ("up", "down"):
        return None
    return ("soot", 1) if int((c.p[0] + c.p[1] + c.p[2]) // 2) % 2 else None


HAZARD = Paint("hazard", 2, "metal", noise=0.01, decal=_stripes)


def _rbox(L, name, a, b, paint, axis, deg, o):
    """A box turned deg (a multiple of 22.5, at most 45) round axis through o, drawn in the lot's frame."""
    L.m.box(name, (a[0], a[1], -b[2]), (b[0], b[1], -a[2]), paint,
            rotation=(axis, deg if axis == "z" else -deg, (o[0], o[1], -o[2])))


def _bar(L, name, p0, p1, t, paint, axis):
    """A straight bar t thick from p0 to p1 in the plane across axis (axis "x": points are (y, z) at L._bar_x; "z": (x, y)
    at L._bar_z), turned to lie along them: its slope snapped to 22.5 degrees (a steep one is a box standing up, turned)."""
    import math
    if axis == "x":
        (y0, z0), (y1, z1) = p0, p1
        ca, cy, da, dy = (z0 + z1) / 2, (y0 + y1) / 2, z1 - z0, y1 - y0
    else:
        (x0, y0), (x1, y1) = p0, p1
        ca, cy, da, dy = (x0 + x1) / 2, (y0 + y1) / 2, x1 - x0, y1 - y0
    ln = math.hypot(da, dy)
    ang = math.degrees(math.atan2(dy, da))
    ang = (ang + 90) % 180 - 90          # -90 .. 90 from the flat axis
    steep = abs(ang) > 45 + 1e-6
    if steep:
        rot = ang - 90 if ang > 0 else ang + 90   # from standing up
    else:
        rot = ang
    rot = round(rot / 22.5) * 22.5
    if axis == "x":
        x = L._bar_x
        if steep:
            a, b = (x - t / 2, cy - ln / 2, ca - t / 2), (x + t / 2, cy + ln / 2, ca + t / 2)
            deg = rot          # turning +y towards +z
        else:
            a, b = (x - t / 2, cy - t / 2, ca - ln / 2), (x + t / 2, cy + t / 2, ca + ln / 2)
            deg = -rot
        _rbox(L, name, a, b, paint, "x", -deg if steep else deg, (x, cy, ca))
    else:
        z = L._bar_z
        if steep:
            a, b = (ca - t / 2, cy - ln / 2, z - t / 2), (ca + t / 2, cy + ln / 2, z + t / 2)
        else:
            a, b = (ca - ln / 2, cy - t / 2, z - t / 2), (ca + ln / 2, cy + t / 2, z + t / 2)
        _rbox(L, name, a, b, paint, "z", rot, (ca, cy, z))


def _oct(L, name, c, d, lo, hi, paint, axis="y", fine=False):
    """A round thing. fine: a true octagon (4 boxes: two crossed bars and the same turned 45 degrees); else two crossed
    bars (2 boxes, rounded enough for small knobs and lamps)."""
    r, a = d / 2, d / 2 * (0.4142 if fine else 0.62)

    def put(u0, v0, u1, v1, turn):
        if axis == "y":
            frm, to, o = (c[0] + u0, lo, c[1] + v0), (c[0] + u1, hi, c[1] + v1), (c[0], lo, c[1])
        elif axis == "x":   # c = (y, z)
            frm, to, o = (lo, c[0] + u0, c[1] + v0), (hi, c[0] + u1, c[1] + v1), (lo, c[0], c[1])
        else:               # axis z: c = (x, y)
            frm, to, o = (c[0] + u0, c[1] + v0, lo), (c[0] + u1, c[1] + v1, hi), (c[0], c[1], lo)
        if turn:
            _rbox(L, name, frm, to, paint, axis, 45, o)
        else:
            L.box(name, frm, to, paint)
    put(-r, -a, r, a, False)
    put(-a, -r, a, r, False)
    if fine:
        put(-r, -a, r, a, True)
        put(-a, -r, a, r, True)


# ================================================================================================
# ① 투입구: a stainless feed hopper (a real sloped funnel) on a braced yellow frame, a control box with a mushroom button
# ================================================================================================

def hopper():
    L = Lz("factory_hopper", gui=0.3)
    L.group("frame")
    for (x, z) in ((-12, -8), (10, -8), (-12, 6), (10, 6)):
        L.box("leg", (x, 1, z), (x + 2, 27, z + 2), C_YEL)
    for x in (-12, 10):
        L.box("skid", (x - 1, 0, -10), (x + 3, 1.5, 10), C_DARK)
        L._bar_x = x + 1
        _bar(L, "brace", (4, -6), (16, 6), 1.2, C_YEL_D, "x")
        _bar(L, "brace", (4, 6), (16, -6), 1.2, C_YEL_D, "x")
    L.box("ring", (-12.5, 22, -8.5), (12.5, 24, 8.5), C_YEL_D)
    L.group("funnel")
    L.box("collar", (-13, 27, -13), (13, 33, 13), Paint("steel", 3, "grain", axis="y", noise=0.01,
          decal=marks(Rule("side", ("soot", 1), y=(0.0, 0.2)), Rule(("east",), ("glass", 1), y=(0.35, 0.85), z=(0.42, 0.58)),
                      Rule(("east",), ("glow_amber", 2), y=(0.35, 0.55), z=(0.44, 0.56)))))
    L.box("lip", (-14, 33, -14), (14, 35, 14), HAZARD)
    L.box("mouth", (-12, 34.6, -12), (12, 35.1, 12), Paint("iron", 0, "metal", noise=0.01,
          decal=lambda c: ("steel", 2) if c.face == "up" and (int(c.p[0]) % 4 == 0 or int(c.p[2]) % 4 == 0) else None))
    _oct(L, "core", (0, 0), 12, 12, 27, C_STEEL_D, fine=True)
    for sgn in (-1, 1):
        # a V trough: two sloped sides, 45 degrees from the collar (13 out) down to 4 out at y 18
        # a plank 12.7 long down the slope, turned 45 degrees: its top edge under the collar, its foot at the core
        _rbox(L, "slope", (-12, 22, sgn * 8.5 - 6.4), (12, 23.5, sgn * 8.5 + 6.4), C_STEEL, "x", -45 * sgn, (0, 22.75, sgn * 8.5))
    _oct(L, "chute", (0, 0), 6, 9.5, 14, C_STEEL_D)
    L.group("controls")
    L.box("conduit", (12.5, 18, -1), (14, 30, 1), C_DARK)
    L.box("box", (14, 13, -5), (20, 25, 5), C_YEL)
    _rbox(L, "cap", (14, 25, -5.5), (20.5, 26.5, 5.5), C_YEL_D, "z", -22.5, (17, 25.75, 0))
    L.box("face", (20, 14, -4), (20.5, 24, 4), Paint("iron", 1, "metal", noise=0.01,
          decal=marks(Rule(("east",), ("glow_cyan", 2), y=(0.62, 0.9), z=(0.15, 0.85)))))
    L.box("lamp_g", (20.5, 19, -3), (21, 20.5, -1.5), LAMP_G)
    L.box("lamp_r", (20.5, 19, 1.5), (21, 20.5, 3), LAMP_R)
    _oct(L, "estop", (16, 0), 3.5, 20.5, 22, C_RED, axis="x")
    return L.m


# ================================================================================================
# ② 가공기: a chamfered green process cabinet over the belt (octagon in plan), a pitched hood, the kiln window, a round
#    stack and a 45 degree exhaust, the operator's tilted console with a round dial and the lever
# ================================================================================================

def processor(run=False):
    """The 가공기 (factory_processor: its kiln window dark) and the same working (factory_processor_run: the window glows,
    the amber lamp on), shown while a batch is in it."""
    L = Lz("factory_processor_run" if run else "factory_processor", gui=0.22)
    L.group("body")
    L.box("plinth", (-9.5, 0, -8.5), (9.5, 3, 8.5), HAZARD)
    L.box("left", (-9, 3, -7), (-6, 12, 7), C_STEEL_D)
    L.box("right", (6, 3, -7), (9, 12, 7), C_STEEL_D)
    L.box("cabinet", (-9, 12, -6), (9, 33, 6), C_GREEN)
    L.box("cabinet", (-7, 12, -8), (7, 33, 8), C_GREEN)
    for sx in (-1, 1):
        for sz in (-1, 1):
            _rbox(L, "corner", (sx * 8 - 1.42, 12, sz * 7 - 1.42), (sx * 8 + 1.42, 33, sz * 7 + 1.42), C_GREEN_L, "y", 45,
                  (sx * 8, 12, sz * 7))
    L.box("band", (-9.25, 30, -6.25), (9.25, 31, 6.25), C_STEEL)
    L.box("hood", (-10, 33, -9), (10, 35, 9), C_STEEL_D)
    for sgn in (-1, 1):
        _rbox(L, "roof", (-9.5, 35, sgn * 4.5 - 5), (9.5, 36.5, sgn * 4.5 + 5), C_STEEL, "x", -22.5 * sgn, (0, 35, sgn * 4.5))
    L.box("ridge", (-9.5, 36.5, -1), (9.5, 38.5, 1), C_DARK)
    L.group("kiln")
    L.box("window_frame", (-6, 17, -8.5), (6, 28, -8), C_DARK)
    glow = Paint("fire", 3, noise=0.1, light=False, glow=True,
                 decal=lambda c: ("soot", 1) if int(c.p[0] + 100) % 3 == 0 else None) if run else \
        Paint("soot", 2, noise=0.02, decal=lambda c: ("iron", 1) if int(c.p[0] + 100) % 3 == 0 else None)
    L.box("window", (-5, 18, -8.75), (5, 27, -8.5), glow)
    L.group("stack")
    _oct(L, "pipe", (-4, 3), 6, 38, 50, C_STEEL_D, fine=True)
    _oct(L, "cap", (-4, 3), 8, 50, 52, C_DARK)
    L.box("pipe2", (3, 38, -3), (6, 42, 0), C_STEEL)
    L._bar_z = -1.5
    _bar(L, "pipe2", (4.5, 41), (10, 46.5), 3, C_STEEL, "z")
    L.group("tunnel")
    for sgn in (-1, 1):
        _rbox(L, "hood", (-7, 12, sgn * 8 - 0.75), (7, 15, sgn * 8 + 0.75), C_STEEL_D, "x", 22.5 * sgn, (0, 12, sgn * 8))
        L.box("curtain", (-5.5, 8.75, sgn * 8 - 0.25), (5.5, 12, sgn * 8 + 0.25),
              Paint("rubber", 0, "grain", axis="y", noise=0.02, decal=lambda c: ("rubber", 2) if int(c.p[0] + 100) % 2 == 0 else None))
    L.group("panel")   # the operator's side (+x): a console tilted to him, a round dial, buttons, the lever
    L.box("console", (9, 3, -6), (13, 22, 6), C_STEEL_D)
    _rbox(L, "desk", (9, 22, -6.5), (16, 23.5, 6.5), Paint("iron", 2, "metal", noise=0.01), "z", -22.5, (9, 22, 0))
    _oct(L, "dial", (27, 0), 7, 13, 14, C_WHITE, axis="x")
    L.box("needle", (14, 26.5, -0.4), (14.25, 29.5, 0.4), C_RED)
    L.box("btn_g", (13, 17, -4.5), (14, 19, -2.5), LAMP_G)
    L.box("btn_r", (13, 17, 2.5), (14, 19, 4.5), LAMP_R)
    L.box("lamp_y", (13, 32, -1), (14, 33.5, 1), LAMP_Y if run else Paint("glow_amber", 0, noise=0))
    L.box("lever_base", (13, 6, 4), (16, 10, 8), C_DARK)
    L._bar_z = 6
    _bar(L, "lever", (14.5, 9), (17.5, 19), 1.2, C_STEEL_X, "z")
    _oct(L, "knob", (18, 6), 2.5, 19, 21.5, C_RED)
    return L.m


# ================================================================================================
# ③ 포장대: a stainless packing bench across the belt (lipped top, braced legs), a carton being packed on the rollers,
#    flat cartons, a label printer, a tape gun, a roll of stretch film, a screen on an arm
# ================================================================================================

def pack_table():
    L = Lz("factory_pack_table", gui=0.2)
    L.group("table")
    for x in (-23, 21):
        for z in (-7, 5):
            L.box("leg", (x, 0, z), (x + 2, 14, z + 2), C_STEEL)
        L._bar_x = x + 1
        _bar(L, "brace", (1, -5), (13, 5), 1, C_STEEL_D, "x")
    for x0, x1 in ((-24, -7), (7, 24)):
        L.box("top", (x0, 13.5, -8), (x1, 15.5, 8), Paint("steel", 3, "grain", axis="x", noise=0.01,
              decal=marks(Rule("up", ("steel", 2), z=(0.0, 0.08)), Rule("up", ("steel", 2), z=(0.92, 1.0)))))
        L.box("shelf", (x0 + 1, 4, -7), (x1 - 1, 5, 7), C_STEEL_D)
        _rbox(L, "lip", (x0, 13.5, -8.75), (x1, 15, -7.5), C_STEEL_X, "x", 45, (0, 15, -8))
    L.box("rollers", (-7, 13.5, -7), (7, 15, 7), Paint("iron", 1, "metal", noise=0.01,
          decal=lambda c: ("steel", 3) if c.face == "up" and int(c.p[0] + 100) % 3 == 0 else None))
    L.group("left")   # flat cartons waiting, a stack under the table
    L.box("flats", (-22, 15.5, -6), (-10, 19.5, 6), Paint("clay", 3, noise=0.03,
          decal=lambda c: ("clay", 2) if c.face != "up" and int(c.p[1] * 2) % 2 == 0 else None))
    L.box("stack", (-22, 5, -6), (-10, 13, 6), Paint("clay", 2, noise=0.03,
          decal=marks(Rule("side", ("clay", 4), y=(0.4, 0.55)), Rule("side", ("soot", 2), y=(0.7, 0.85), x=(0.15, 0.4)))))
    L.group("box")   # a carton being packed, flaps opened out
    L.box("box", (-5, 15, -5), (5, 23, 5), Paint("clay", 3, noise=0.03,
          decal=marks(Rule("side", ("clay", 4), x=(0.45, 0.55)), Rule("side", ("soot", 2), y=(0.25, 0.4), z=(0.2, 0.5)))))
    for sgn in (-1, 1):
        _rbox(L, "flap", (sgn * 5 - 0.5, 23, -5), (sgn * 5 + 0.5, 28, 5), Paint("clay", 2, noise=0.03), "z", -22.5 * sgn, (sgn * 5, 23, 0))
    L.group("right")  # the label printer, the tape gun, a roll of film, the screen
    L.box("printer", (9, 15.5, -6), (17, 21, 0), C_WHITE)
    _rbox(L, "printer_top", (9, 21, -6.5), (17, 22.5, 0), C_WHITE, "x", 22.5, (13, 21, -6))
    L.box("label", (11, 16.5, -7), (15, 19.5, -6), Paint("paper", 3, noise=0.01,
          decal=lambda c: ("soot", 1) if int(c.p[0] + 100) % 2 == 0 and c.p[1] > 17.5 else None))
    L.box("printer_lamp", (15.5, 21, -6.5), (16.5, 22, -6), LAMP_G)
    L.box("gun_body", (18, 15.5, 1), (22, 18, 3), C_RED)
    L._bar_z = 2
    _bar(L, "gun_grip", (19, 18), (21.5, 23), 1.5, C_DARK, "z")
    _oct(L, "tape", (20, 2), 5, 18, 20, Paint("clay", 4, noise=0.01), axis="y")
    _oct(L, "film", (11, 4), 5, 15.5, 27, Paint("glass", 3, noise=0.02), fine=True)
    L.box("film_core", (10.5, 27, 3.5), (11.5, 28, 4.5), Paint("clay", 2, noise=0.02))
    L.box("pole", (21.5, 15.5, 5.5), (22.5, 27, 6.5), C_STEEL_D)   # a small screen on a pole, turned to the packer (+x)
    _rbox(L, "screen", (21.5, 26, 3), (23, 31, 9), Paint("iron", 0, "metal", noise=0.01), "z", -22.5, (22.5, 26, 6))
    _rbox(L, "screen_glow", (23, 26.5, 3.5), (23.25, 30.5, 8.5), Paint("glow_cyan", 2, noise=0.03, light=False, glow=True,
          decal=lambda c: ("signal_green", 3) if c.p[1] < 28 else None), "z", -22.5, (22.5, 26, 6))
    return L.m


# ================================================================================================
# the belt: 1 wide, 10 long (z -80..80 round the line's middle), 0.6 high: braced legs, round end drums, the motor
# ================================================================================================

def conveyor(run=False):
    """The belt (factory_conveyor) and the same belt running (factory_conveyor_run: its cleats slide along, shown while the
    line works)."""
    L = Lz("factory_conveyor_run" if run else "factory_conveyor", gui=0.1)
    L.group("frame")
    rail = Paint("steel", 3, "grain", axis="z", noise=0.01,
                 decal=lambda c: ("iron", 0) if c.face in ("east", "west") and int(c.p[2] + 200) % 12 < 2 and 6.5 < c.p[1] < 8 else None)
    L.box("side", (-8, 5, -76), (-6.5, 9, 76), rail)
    L.box("side", (6.5, 5, -76), (8, 9, 76), rail)
    for sgn in (-1, 1):
        _rbox(L, "guard", (sgn * 7.75 - 0.6, 9, -76), (sgn * 7.75 + 0.6, 10.5, 76), HAZARD if False else C_YEL, "z", 22.5 * sgn, (sgn * 7.75, 9, 0))
    for z in range(-66, 67, 33):
        L.box("leg", (-8, 0, z - 0.75), (-6.5, 5, z + 0.75), C_STEEL_D)
        L.box("leg", (6.5, 0, z - 0.75), (8, 5, z + 0.75), C_STEEL_D)
        L.box("foot", (-9, 0, z - 1.5), (9, 0.75, z + 1.5), C_DARK)
        L._bar_z = z
        _bar(L, "brace", (-6.5, 1), (6.5, 4.5), 0.8, C_STEEL_D, "z") if False else None
    L.group("belt")
    if run:
        def cleats(c):
            if c.face != "up":
                return None
            return ("rubber", 3) if (c.p[2] - c.frame) % 4 < 1 else None
        L.box("belt", (-6.25, 8, -76), (6.25, 8.75, 76), Paint("rubber", 1, "grain", axis="x", noise=0.02, decal=cleats, frames=4, frametime=2))
    else:
        L.box("belt", (-6.25, 8, -76), (6.25, 8.75, 76), Paint("rubber", 1, "grain", axis="x", noise=0.02,
                                                           decal=lambda c: ("rubber", 3) if c.face == "up" and c.p[2] % 4 < 1 else None))
    for z in (-77.5, 77.5):
        _oct(L, "drum", (7, z), 4, -6.75, 6.75, C_STEEL_D, axis="x", fine=True)
    L.group("motor")
    _oct(L, "motor", (4.5, 74), 5, 8, 14, C_GREEN, axis="x", fine=True)
    L.box("gearbox", (8, 0, 71), (12, 4, 77), C_DARK)
    L.box("fan_cover", (14, 2.5, 71.5), (14.5, 6.5, 76.5), Paint("iron", 2, "metal", noise=0.01,
          decal=lambda c: ("iron", 0) if int(c.p[1] * 2) % 2 == 0 else None))
    if run:
        L.box("motor_lamp", (12, 7, 72.5), (12.5, 8, 73.5), LAMP_G)
    L.group("stop")
    L.box("estop_post", (8, 0, -74), (9.5, 11, -72.5), C_YEL)
    _oct(L, "estop", (12, -73.25), 2.5, 9.5, 10.5, C_RED, axis="x")
    return L.m


# ================================================================================================
# ④ 적재 칸: a floor scale with hazard edges and a ramp, corner bollards, a readout on a post with a beacon
# ================================================================================================

def pallet_bay():
    L = Lz("factory_pallet_bay", gui=0.3)
    L.group("scale")
    L.box("plate", (-12, 0, -12), (12, 1, 12), Paint("iron", 2, "metal", noise=0.01,
          decal=lambda c: ("iron", 1) if c.face == "up" and (int(c.p[0] + c.p[2] + 200) % 4 == 0) else None))
    for x0, z0, x1, z1 in ((-13, -13, 13, -11), (-13, 11, 13, 13), (-13, -11, -11, 11), (11, -11, 13, 11)):
        L.box("edge", (x0, 0, z0), (x1, 1.25, z1), HAZARD)
    _rbox(L, "ramp", (-13, -0.5, -17), (13, 1, -12.5), C_DARK, "x", 22.5, (0, 0, -13))
    for (x, z) in ((-14.5, 14.5), (14.5, 14.5)):
        _oct(L, "bollard", (x, z), 2.5, 0, 9, C_YEL)
        L.box("bollard_band", (x - 1.3, 6, z - 1.3), (x + 1.3, 7, z + 1.3), C_DARK)
    L.group("readout")
    _oct(L, "post", (-19, 11), 2, 0, 24, C_STEEL_D)
    L.box("display", (-22.5, 22, 7.5), (-15.5, 28, 11), C_STEEL)
    _rbox(L, "visor", (-23, 28, 6.5), (-15, 29, 11.5), C_DARK, "x", 22.5, (-19, 28, 11.5))
    L.box("digits", (-21.5, 23.5, 7), (-16.5, 26.5, 7.5), Paint("signal_green", 3, noise=0, light=False, glow=True,
          decal=lambda c: ("soot", 1) if int(c.p[0] + 100) % 2 == 0 and int(c.p[1]) % 3 == 0 else None))
    L.box("printer", (-21.5, 16, 8.5), (-16.5, 19.5, 12), C_WHITE)
    _oct(L, "beacon", (-19, 9.25), 2.5, 29, 31.5, LAMP_Y)
    return L.m


# ================================================================================================
# 사무실: x -40..56 round its middle, z -64..48 (the office floor x 4..10, z 20..26)
# ================================================================================================

def office():
    L = Lz("factory_office", gui=0.12)
    L.group("desk")   # desk at z 24, the boss sits behind it (z 25) facing the glass
    L.box("top", (-24, 12, -8), (24, 14, 8), Paint("wood", 2, "planks", axis="x", width=4))
    L.box("side", (-24, 0, -8), (-22, 12, 8), Paint("wood_dark", 2, "grain", axis="y"))
    L.box("drawers", (12, 0, -7), (24, 12, 8),
          Paint("wood_dark", 2, "grain", axis="y", decal=marks(Rule("side", ("wood_dark", 0), y=(0.0, 0.06, 3)), Rule("side", ("steel", 3), y=(0.55, 0.65, 3), x=(0.35, 0.65)))))
    L.box("modesty", (-22, 3, -7.5), (12, 11, -6.5), Paint("wood_dark", 1, "grain", axis="x"))
    L.group("monitor")
    L.box("stand", (-2, 14, 3), (2, 16, 6), BLACK)
    L.box("neck", (-0.75, 16, 4), (0.75, 20, 5), BLACK)
    L.box("bezel", (-9, 19, 2), (9, 30, 4), BLACK)
    L.box("screen", (-8, 20, 1.75), (8, 29, 2), SCREEN)
    L.box("keyboard", (-7, 14, -4), (7, 14.75, 0), Paint("soot", 2, noise=0, decal=marks(Rule("up", ("soot", 3), x=(0.1, 0.9), z=(0.1, 0.45, 3)))))
    L.box("phone", (-20, 14, -2), (-14, 16, 4), Paint("signal_red", 1, noise=0))
    L.box("papers", (14, 14, -5), (21, 14.5, 3), PAPER)
    L.group("chair")
    L.box("base", (-5, 0, 13), (5, 1.5, 23), BLACK)
    L.box("column", (-1, 1.5, 17), (1, 8, 19), STEEL)
    L.box("seat", (-6, 8, 13), (6, 10, 23), CHAIR)
    L.box("back", (-6, 10, 22), (6, 24, 24), CHAIR)
    L.group("cabinet")   # the filing cabinet to the desk's left, by the back wall: three drawers painted on
    L.box("cabinet", (-40, 0, 20), (-28, 34, 32),
          Paint("steel", 2, "metal", decal=marks(Rule("side", ("steel", 1), y=(0.0, 0.05, 3)), Rule("side", ("iron", 0), y=(0.62, 0.7, 3), x=(0.3, 0.7)),
                                                 Rule("side", ("iron", 0), y=(0.62, 0.7, 3), z=(0.3, 0.7)))))
    L.group("board")     # a rolling whiteboard on its own stand (two legs, feet with casters), a sales chart drawn on it
    L.box("frame", (-28, 16, 39), (28, 40, 40), STEEL_L)
    for x in (-29.5, 28):
        L.box("leg", (x, 0.75, 38.75), (x + 1.5, 41, 40.25), STEEL_L)
        L.box("foot", (x - 0.25, 0.75, 34), (x + 1.75, 2, 45), STEEL_L)
        L.box("caster", (x, 0, 34.5), (x + 1.5, 0.75, 44.5), BLACK)
    L.box("tray", (-26, 16, 37.5), (26, 16.75, 39), STEEL_L)
    bars = [Rule("all", ("police_blue", 3), x=(0.12 + i * 0.13, 0.19 + i * 0.13), y=(0.1, 0.1 + h)) for i, h in enumerate((0.25, 0.38, 0.33, 0.5))]
    bars.append(Rule("all", ("signal_red", 2), x=(0.64, 0.71), y=(0.1, 0.75)))
    bars.append(Rule("all", ("soot", 2), x=(0.08, 0.9), y=(0.06, 0.1)))
    L.box("white", (-27, 17, 38.75), (27, 39, 39), WHITE(decal=marks(*bars)))
    L.group("safe")      # the safe (x 9 of the lot, z 26)
    L.box("safe", (36, 0, 26), (52, 18, 40), Paint("iron", 1, "metal"))
    L.box("door", (37, 1, 25.5), (51, 17, 26), Paint("iron", 2, "metal", decal=marks(Rule("all", ("steel", 3), x=(0.4, 0.6), y=(0.62, 0.82)))))
    L.box("handle", (43, 4, 24.75), (45, 8, 25.5), STEEL_L)
    L.group("corner")    # water cooler and a plant by the glass wall
    L.box("cooler", (-38, 0, -40), (-30, 20, -32), WHITE(decal=marks(Rule("side", ("truck_blue", 2), y=(0.6, 0.7), x=(0.1, 0.4)),
                                                                     Rule("side", ("signal_red", 2), y=(0.6, 0.7), x=(0.6, 0.9)))))
    _round(L, "bottle", -34, -36, 7, 20, 30, Paint("water", 2, noise=0.02))
    _round(L, "pot", 44, -40, 8, 0, 9, POT)
    for (x, z, h) in ((44, -40, 22), (41, -38, 16), (47, -42, 17)):
        L.box("leaf", (x - 2, 8, z - 2), (x + 2, h, z + 2), LEAF)
    return L.m



# ================================================================================================
# 출하 랙: 2 wide (x -16..16), 1 deep, two levels of wrapped pallets
# ================================================================================================

def ship_rack():
    L = Lz("factory_ship_rack", gui=0.25)
    L.group("frame")
    for x in (-16, 14):
        for z in (-7, 5):
            L.box("upright", (x, 0, z), (x + 2, 36, z + 2), BEAM_ORANGE)
    for y in (1, 17, 33):
        for z in (-8, 6):
            L.box("beam", (-14.5, y, z), (14.5, y + 2, z + 2), RACK_BLUE)
    L.box("deck", (-15, 17, -6), (15, 17.5, 6), STEEL)
    L.group("pallets")
    for y in (3, 19):
        for x in (-14, 1):
            top = _pallet(L, x, y, -6, 13, 12)
            L.box("load", (x + 0.5, top, -5.5), (x + 12.5, top + 10, 5.5), CARTON)
            L.box("wrap", (x + 0.25, top + 0.5, -5.75), (x + 12.75, top + 9.5, 5.75), FILM)
            L.box("label", (x + 4, top + 4, -6), (x + 9, top + 7, -5.75), PAPER)
    L.box("sign", (-6, 36, -8.5), (6, 40, -8), Paint("sign_green", 2, noise=0))
    return L.m


# ================================================================================================
# 자동화동: a robot arm (1.2 wide, 2.8 high) and a packing robot (2 wide, 2 high)
# ================================================================================================

def robot_arm():
    L = Lz("factory_robot_arm", gui=0.3)
    L.group("base")
    L.box("plinth", (-9, 0, -9), (9, 3, 9), DARK)
    L.cyl("turntable", (0, 0), 14, 3, 7, YELLOW)
    L.cyl("shoulder", (0, 0), 10, 7, 14, YELLOW_D)
    L.group("arm")
    L.box("upper", (-3, 12, -3), (3, 34, 3), YELLOW)
    L.cyl("elbow", (34, 0), 8, -4, 4, DARK, axis="x")
    L.box("fore", (-2.5, 31, 0), (2.5, 36, 22), YELLOW)
    L.cyl("wrist", (33.5, 22), 6, -3, 3, DARK, axis="x")
    L.box("tool", (-1.5, 24, 21), (1.5, 31, 24), STEEL)
    L.box("gripper", (-3, 22, 20), (3, 24, 25), STEEL_D)
    L.box("hose", (3, 14, 2), (4, 33, 3), Paint("rubber", 0, noise=0))
    L.box("lamp", (-1, 14, -3.5), (1, 16, -3), LAMP_G)
    return L.m


def packer():
    L = Lz("factory_packer", gui=0.2)
    L.group("cabin")
    L.box("base", (-16, 0, -10), (16, 4, 10), DARK)
    L.box("frame", (-16, 4, -10), (16, 30, 10), Paint("car_white", 2, "metal"))
    L.box("window", (-12, 10, -10.5), (12, 26, -10), GLASS)
    L.box("inside_arm", (-2, 18, -6), (2, 28, 2), YELLOW)
    L.box("inside_box", (-6, 4, -6), (6, 11, 4), CARTON)
    L.box("in_slot", (-16.5, 4, -6), (-16, 12, 6), BLACK)
    L.box("out_slot", (16, 4, -6), (16.5, 12, 6), BLACK)
    L.box("roof", (-17, 30, -11), (17, 32, 11), STEEL_D)
    L.group("stacklight")
    L.box("pole", (12, 32, 6), (13, 36, 7), STEEL)
    L.box("red", (11.5, 36, 5.5), (13.5, 38, 7.5), LAMP_R)
    L.box("amber", (11.5, 38, 5.5), (13.5, 40, 7.5), LAMP_Y)
    L.box("green", (11.5, 40, 5.5), (13.5, 42, 7.5), LAMP_G)
    L.box("panel", (-15, 14, -11), (-13, 22, -10), Paint("iron", 2, "metal"))
    L.box("hazard", (-16, 4, -10.5), (16, 5.5, -10), YELLOW)
    return L.m


# ================================================================================================
# 소화기: a red extinguisher in its stand by a door (1 block, about 1.3 high with its board)
# ================================================================================================

EXT_RED = Paint("signal_red", 2, "metal", noise=0.01,
                decal=marks(Rule(("north",), ("car_white", 3), y=(0.35, 0.7), x=(0.2, 0.8)),
                            Rule(("north",), ("signal_red", 1), y=(0.45, 0.6), x=(0.3, 0.7))))
EXT_BOARD = Paint("signal_red", 2, noise=0,
                  decal=marks(Rule(("north", "south"), ("car_white", 3), y=(0.3, 0.7), x=(0.12, 0.88)),
                              Rule(("north", "south"), ("signal_red", 2), y=(0.42, 0.58), x=(0.2, 0.8))))


def extinguisher():
    L = Lz("factory_extinguisher", gui=0.5)
    L.group("stand")
    L.box("base", (-5, 0, -4), (5, 1, 4), C_STEEL_D)
    L.box("back", (-4.5, 1, 2.5), (4.5, 9, 3.5), C_STEEL)
    L.box("hoop", (-4, 6, -3.5), (4, 7, 3.5), C_STEEL)
    L.group("bottle")
    _oct(L, "body", (0, 0), 6, 1, 13, EXT_RED, fine=True)
    _oct(L, "shoulder", (0, 0), 4.6, 13, 14.2, C_RED)
    _oct(L, "neck", (0, 0), 2.2, 14.2, 15.4, C_DARK)
    L.box("valve", (-1.4, 15.4, -1.2), (1.4, 17, 1.2), C_DARK)
    L.box("handle", (-0.6, 16.4, -4.2), (0.6, 17, 0.6), C_DARK)
    L.box("lever", (-0.6, 17.4, -3.8), (0.6, 18, 1.2), C_STEEL)
    L.box("pin", (1.4, 16.2, -0.4), (2.4, 16.8, 0.4), Paint("hazard", 2, noise=0))
    L.box("gauge", (-1.2, 15.2, -1.7), (1.2, 17.2, -1.2), Paint("signal_green", 3, noise=0, light=False))
    L.group("hose")
    L.box("hose_top", (1.4, 14.8, -0.5), (3.8, 15.8, 0.5), RUBBER)
    L.box("hose_down", (2.8, 4, -0.5), (3.8, 15.8, 0.5), RUBBER)
    L.box("hose_clip", (2.6, 7, -0.7), (4, 8, 0.7), C_STEEL)
    L.box("nozzle", (2.6, 2, -0.8), (4, 4.6, 0.8), BLACK)
    L.group("board")
    L.box("post", (-0.6, 1, 3.5), (0.6, 21, 4.5), C_STEEL)
    L.box("sign", (-5, 17, 3.3), (5, 22, 3.6), EXT_BOARD)
    return L.m


# ================================================================================================
# 사무실 가구 (FactoryLayout.officeRoom): each its own prop over barriers, drawn in the lot's frame round its point
# ================================================================================================

def sofa(kind=""):
    """A three-seat sofa 4 blocks long along x, its back to -z (the front wall): base, three seat and back cushions,
    rolled arms, short legs. kind: "_old" a worn brown one with a patch, "" grey fabric, "_smart" black leather."""
    L = Lz("factory_sofa" + kind, gui=0.15)
    body, cush, leg = {
        "_old": (Paint("bean", 1, "weave"), Paint("bean", 2, "weave"), WOOD_D),
        "_smart": (Paint("leather", 0, noise=0.02), Paint("leather", 1, noise=0.02), STEEL_L),
    }.get(kind, (Paint("test_grey", 1, "weave"), Paint("test_grey", 2, "weave"), BLACK))
    L.group("sofa")
    L.box("base", (-30, 2, -6), (30, 7, 7), body)
    L.box("back", (-30, 7, -7), (30, 17, -3), body)
    for i in range(3):
        x0 = -27 + i * 18
        L.box("seat", (x0 + 0.25, 7, -3), (x0 + 17.75, 9.5, 7), cush)
        L.box("pillow", (x0 + 0.5, 9.5, -3), (x0 + 17.5, 16, -1), cush)
    for sx in (-1, 1):
        x0, x1 = (-32, -27) if sx < 0 else (27, 32)
        L.box("arm", (x0, 2, -7), (x1, 12, 7), body)
        L.box("arm_top", (x0 - 0.25, 12, -6.5), (x1 + 0.25, 13, 6.5), cush)
        for z in (-6, 5):
            L.box("leg", (x0 + 1, 0, z), (x0 + 2.5, 2, z + 1.5), leg)
    if kind == "_old":
        L.box("patch", (-8, 9.5, 2), (-3, 9.75, 6), Paint("fabric_red", 1, "weave"))
    return L.m


def coffee_table(kind=""):
    """A low table 2 blocks across: a top, a shelf under it with magazines, four legs; a mug and a tray on it."""
    L = Lz("factory_coffee_table" + kind, gui=0.25)
    top = {"_old": Paint("wood", 1, "planks", axis="x", width=4), "_smart": Paint("glass", 3, noise=0.01)}.get(kind, Paint("wood_dark", 2, "planks", axis="x", width=4))
    leg = STEEL_L if kind == "_smart" else WOOD_D
    L.group("table")
    L.box("top", (-15, 7, -7), (15, 8.5, 7), top)
    L.box("shelf", (-13, 2, -6), (13, 3, 6), leg)
    for x in (-14, 12.5):
        for z in (-6.5, 5):
            L.box("leg", (x, 0, z), (x + 1.5, 7, z + 1.5), leg)
    L.box("magazine", (-10, 3, -4), (-2, 3.5, 2), Paint("police_blue", 2, noise=0))
    L.box("magazine", (-8, 3.5, -3), (0, 4, 3), Paint("signal_red", 2, noise=0))
    L.box("tray", (2, 8.5, -4), (10, 9, 3), Paint("steel", 3, noise=0))
    L.box("mug", (4, 9, -2), (6.5, 12, 0.5), WHITE)
    L.box("mug", (7, 9, 0), (9.5, 12, 2.5), Paint("signal_red", 3, noise=0))
    L.box("book", (-12, 8.5, 1), (-5, 9.5, 6), Paint("bottle_green", 2, noise=0))
    return L.m


def bookcase():
    """A bookcase 4 blocks long along z, 3 high, its back to +x (the wall): side panels, four shelves, rows of books
    in many colours leaning a little, binders, a trophy and a plant on top."""
    L = Lz("factory_bookcase", gui=0.12)
    wood = Paint("wood_dark", 2, "grain", axis="y")
    L.group("case")
    L.box("back", (5, 0, -32), (7, 46, 32), Paint("wood_dark", 1, "planks", axis="z", width=4))
    for z in (-32, 30):
        L.box("side", (-7, 0, z), (7, 46, z + 2), wood)
    for y in (0, 11, 22, 33, 44):
        L.box("shelf", (-7, y, -30), (7, y + 2, 30), wood)
    colours = [("police_blue", 2), ("signal_red", 1), ("bottle_green", 2), ("cream", 3), ("wine", 2), ("hazard", 2), ("soot", 2), ("bean", 2)]
    L.group("books")
    for r, y in enumerate((2, 13, 24, 35)):
        z = -29.5
        i = r * 3
        while z < 26:
            w = 2 + (i * 7) % 3
            h = 7 + (i * 5) % 3
            if (i + r) % 5 == 4:
                z += 3                       # a gap: a few books gone
            else:
                L.box("book", (-5 + (i % 2), y, z), (5, y + h, z + w * 1.5), Paint(*colours[i % len(colours)], noise=0.02))
                z += w * 1.5 + 0.25
            i += 1
    L.box("binders", (-5, 24, 18), (5, 33, 28), Paint("police_blue", 3, noise=0, decal=marks(Rule("side", ("car_white", 3), y=(0.55, 0.75), z=(0.1, 0.9)))))
    L.group("top")
    L.box("trophy_base", (-2, 46, -20), (2, 48, -16), Paint("wood_dark", 1))
    L.box("trophy", (-1.5, 48, -19.5), (1.5, 54, -16.5), Paint("gold", 2, noise=0))
    _round(L, "pot", 0, 18, 6, 46, 52, POT)
    for (z, h) in ((18, 62), (16, 58), (20, 59)):
        L.box("leaf", (-2, 51, z - 2), (2, h, z + 2), LEAF)
    return L.m


def coffee_bar():
    """The coffee corner 3 blocks long along z, its back to +x: a cabinet counter with doors, a stone top, an espresso
    machine (portafilter, steam wand, cup tray), a grinder, an electric kettle, a stack of cups, mugs on a rack."""
    L = Lz("factory_coffee_bar", gui=0.15)
    L.group("counter")
    L.box("cabinet", (-6, 0, -24), (7, 13, 24),
          Paint("wood", 2, "planks", axis="y", width=4, decal=marks(Rule("side", ("steel", 3), y=(0.55, 0.65), z=(0.31, 0.35)), Rule("side", ("steel", 3), y=(0.55, 0.65), z=(0.65, 0.69)))))
    L.box("plinth", (-5, 0, -23.5), (6, 1, 23.5), BLACK)
    L.box("top", (-7, 13, -24.5), (7, 15, 24.5), Paint("stone", 3, "speckle"))
    L.group("espresso")   # at z -12
    L.box("body", (-3, 15, -19), (6, 27, -7), Paint("steel", 3, "grain", axis="y", noise=0))
    L.box("top_tray", (-3, 27, -19), (6, 28, -7), Paint("steel", 2, "metal"))
    L.box("panel", (-3.25, 21, -18), (-3, 26, -8), Paint("soot", 1, noise=0))
    L.box("lamp", (-3.5, 24, -14), (-3.25, 25, -12), LAMP_G)
    L.box("group_head", (-5, 18, -14.5), (-3, 20, -11.5), Paint("steel", 3, noise=0))
    L.box("portafilter", (-8, 17, -13.5), (-3, 18, -12.5), BLACK)
    L.box("drip_tray", (-6, 15, -16), (-3, 15.75, -9), Paint("steel", 2, "metal"))
    L.box("cup", (-5.5, 15.75, -14), (-3.5, 17.5, -12), WHITE)
    L.box("wand", (-5, 15.75, -8.5), (-4, 21, -7.5), Paint("steel", 3, noise=0))
    for z in (-18, -15, -11):
        L.box("cup_top", (-1, 28, z), (1.5, 30, z + 2.5), WHITE)
    L.group("grinder")
    L.box("base", (-2, 15, -5), (4, 21, 0), BLACK)
    L.box("hopper", (-1, 21, -4), (3, 27, -1), Paint("glass", 2, noise=0.02, decal=marks(Rule("side", ("bean", 1), y=(0.0, 0.6)))))
    L.group("kettle")
    L.box("kettle_base", (-2, 15, 5), (3, 16, 10), BLACK)
    L.box("kettle", (-1.5, 16, 5.5), (2.5, 22, 9.5), Paint("car_white", 3, noise=0))
    L.box("handle", (2.5, 17, 6.75), (3.5, 21.5, 8.25), BLACK)
    L.box("spout", (-3, 20, 7), (-1.5, 21, 8), Paint("car_white", 3, noise=0))
    L.group("cups")
    L.box("cups", (-3, 15, 13), (0, 22, 16), Paint("paper", 3, "grain", axis="y"))
    L.box("rack", (4, 15, 13), (5, 24, 22), STEEL_L)
    for i, y in enumerate((16, 19.5)):
        for j, z in enumerate((14, 18)):
            L.box("mug", (1.5, y, z), (4, y + 3, z + 3), Paint(("signal_red", "police_blue", "hazard", "bottle_green")[i * 2 + j], 2, noise=0))
    L.box("sugar", (-4, 15, 19), (-1, 18, 22), Paint("cream", 3, noise=0))
    return L.m


def floor_lamp(kind=""):
    """A standing lamp: a round foot, a thin pole, a glowing drum shade."""
    L = Lz("factory_floor_lamp" + kind, gui=0.3)
    metal = STEEL_L if kind == "_smart" else Paint("brass", 2, noise=0) if kind == "" else Paint("iron", 1, noise=0.05)
    L.group("lamp")
    _round(L, "foot", 0, 0, 9, 0, 1, metal)
    L.box("pole", (-0.6, 1, -0.6), (0.6, 26, 0.6), metal)
    _oct(L, "shade", (0, 0), 9, 26, 34, Paint("cream", 3, noise=0.02, light=False, glow=True), fine=True)
    L.box("bulb", (-1.5, 27, -1.5), (1.5, 29, 1.5), LAMP_Y)
    return L.m


def plant(kind=""):
    """A potted plant on the floor: a ceramic pot with soil, a trunk, broad leaves at different heights (kind "_old":
    a dried-out one in a cracked clay pot)."""
    L = Lz("factory_plant" + kind, gui=0.3)
    L.group("pot")
    pot = POT if kind == "_old" else Paint("car_white", 3, noise=0.01)
    _oct(L, "pot", (0, 0), 10, 0, 10, pot, fine=True)
    L.box("soil", (-4, 9.5, -4), (4, 10, 4), Paint("soil", 1, "speckle"))
    leaf = Paint("bean", 2, "speckle") if kind == "_old" else LEAF
    L.group("plant")
    L.box("trunk", (-0.75, 10, -0.75), (0.75, 26, 0.75), Paint("bark", 1, "grain", axis="y"))
    for (x, y, z, w) in ((-4, 15, 0, 5), (3, 18, -2, 5), (0, 22, 3, 6), (-2, 26, -3, 6), (2, 28, 1, 5), (0, 31, 0, 4)):
        L.box("leaf", (x - w / 2, y, z - w / 2), (x + w / 2, y + 1.5, z + w / 2), leaf)
    if kind != "_old":
        L.box("leaf_up", (-1.5, 26, -1.5), (1.5, 34, 1.5), leaf)
    return L.m


ALL = {
    "factory_stock_rack": stock_rack,
    "factory_hopper": hopper,
    "factory_processor": processor,
    "factory_processor_run": lambda: processor(run=True),
    "factory_pack_table": pack_table,
    "factory_conveyor": conveyor,
    "factory_conveyor_run": lambda: conveyor(run=True),
    "factory_pallet_bay": pallet_bay,
    "factory_office": office,
    "factory_ship_rack": ship_rack,
    "factory_robot_arm": robot_arm,
    "factory_packer": packer,
    "factory_extinguisher": extinguisher,
    "factory_sofa_old": lambda: sofa("_old"),
    "factory_sofa": sofa,
    "factory_sofa_smart": lambda: sofa("_smart"),
    "factory_coffee_table_old": lambda: coffee_table("_old"),
    "factory_coffee_table": coffee_table,
    "factory_coffee_table_smart": lambda: coffee_table("_smart"),
    "factory_bookcase": bookcase,
    "factory_coffee_bar": coffee_bar,
    "factory_floor_lamp_old": lambda: floor_lamp("_old"),
    "factory_floor_lamp": floor_lamp,
    "factory_floor_lamp_smart": lambda: floor_lamp("_smart"),
    "factory_plant_old": lambda: plant("_old"),
    "factory_plant": plant,
}
