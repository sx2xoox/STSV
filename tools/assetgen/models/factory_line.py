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
# ① 투입구: on the belt, about 1.6 wide, 2.4 high
# ================================================================================================

def hopper():
    L = Lz("factory_hopper", gui=0.3)
    L.group("legs")
    for (x, z) in ((-12, -7), (10, -7), (-12, 5), (10, 5)):
        L.box("leg", (x, 0, z), (x + 2, 22, z + 2), YELLOW_D)
    L.box("rail", (-12, 12, -7), (12, 13.5, -5), YELLOW_D)
    L.box("rail", (-12, 12, 5), (12, 13.5, 7), YELLOW_D)
    L.group("funnel")
    for i, (w, y0, y1) in enumerate(((5, 14, 18), (8, 18, 22), (11, 22, 27), (13, 27, 33))):
        L.box("funnel", (-w, y0, -w + 1), (w, y1, w - 1), STEEL if i % 2 else STEEL_L)
    L.box("rim", (-14, 33, -13), (14, 35, 13), YELLOW)
    L.box("mouth", (-12, 34.5, -11), (12, 35, 11), DARK)
    L.box("grate", (-11, 35, -1), (11, 35.5, 1), STEEL_D)
    L.box("grate", (-1, 35, -10), (1, 35.5, 10), STEEL_D)
    L.box("chute", (-3, 8, -3), (3, 14, 3), STEEL_D)
    L.group("controls")
    L.box("box", (14, 14, -4), (20, 26, 4), Paint("hazard", 1, "metal"))
    L.box("face", (20, 15, -3), (20.5, 25, 3), STEEL_D)
    L.box("lamp_g", (20.5, 21, -2), (21, 23, 0), LAMP_G)
    L.box("lamp_r", (20.5, 21, 1), (21, 23, 3), LAMP_R)
    L.box("estop", (20.5, 16, -1), (22, 19, 2), Paint("signal_red", 2, noise=0))
    L.box("arm", (12, 18, -1), (14, 20, 1), YELLOW_D)
    L.box("sign", (-6, 28, -12.5), (6, 31, -12), PAPER)
    return L.m


# ================================================================================================
# ② 가공기: 2 wide (x -8..24), 1 deep (z -8..8), 2.3 high, the belt runs through its tunnel
# ================================================================================================

def processor(run=False):
    """The 가공기 (factory_processor: its kiln window dark) and the same working (factory_processor_run: the window glows,
    the amber lamp is on), shown while a batch is in it."""
    L = Lz("factory_processor_run" if run else "factory_processor", gui=0.22)
    L.group("body")
    L.box("plinth", (-9, 0, -8), (9, 3, 8), DARK)
    L.box("left", (-9, 3, -8), (-6, 14, 8), STEEL)
    L.box("right", (6, 3, -8), (9, 14, 8), STEEL)
    L.box("cabinet", (-9, 14, -8), (9, 34, 8), Paint("sign_green", 1, "metal"))
    L.box("tunnel_top", (-6, 12, -8.5), (6, 14, 8.5), STEEL_D)
    for z in (-8.5, 8):
        L.box("curtain", (-5.5, 6, z), (5.5, 12, z + 0.5), Paint("rubber", 0, "grain", axis="y", noise=0.02))
    L.box("roof", (-10, 34, -9), (10, 36, 9), STEEL_D)
    L.group("kiln")
    L.box("window_frame", (-6, 18, -8.5), (6, 28, -8), STEEL_D)
    L.box("window", (-5, 19, -8.75), (5, 27, -8.5), GLOW_FIRE if run else Paint("soot", 2, noise=0.04))
    for x in (-3, 0, 3):
        L.box("bar", (x - 0.5, 19, -9), (x + 0.5, 27, -8.75), DARK)
    L.box("vent", (-7, 30, -8.5), (7, 32, -8), Paint("iron", 0, "grain", axis="x"))
    L.group("stack")
    L.cyl("pipe", (-4, 3), 5, 36, 48, STEEL_D)
    L.box("cap", (-7, 48, 0), (-1, 49, 6), DARK)
    L.cyl("pipe2", (4, -2), 3, 36, 42, STEEL)
    L.box("elbow", (3, 41, -3), (12, 43, -1), STEEL)
    L.group("panel")   # the operator's side (+x): dial, buttons, the lever
    L.box("panel", (9, 14, -6), (13, 30, 6), STEEL_D)
    L.box("panel_face", (13, 15, -5), (13.5, 29, 5), Paint("iron", 2, "metal"))
    L.cyl("dial_ring", (21, 0), 7, 13.5, 14, STEEL_L, axis="x")
    L.cyl("dial", (21, 0), 5, 13.75, 14.25, DIAL, axis="x")
    L.box("needle", (14.25, 21, -0.4), (14.5, 23.5, 0.4), DRUM_RED)
    L.box("btn_g", (13.5, 16, -4), (14.5, 18, -2), LAMP_G)
    L.box("btn_r", (13.5, 16, 2), (14.5, 18, 4), LAMP_R)
    L.box("lamp_y", (13.5, 27, -1), (14.5, 28.5, 1), LAMP_Y if run else Paint("glow_amber", 0, noise=0))
    L.box("lever_base", (13, 6, 4), (16, 11, 8), DARK)
    L.box("lever", (15, 10, 5.5), (16, 19, 6.5), STEEL_L)
    L.box("knob", (14.5, 19, 5), (16.5, 21, 7), DRUM_RED)
    L.box("hazard", (-9, 3, -8.5), (9, 4.5, -8), YELLOW)
    return L.m


# ================================================================================================
# ③ 포장대: 3 wide (x -24..24), 1 deep, the belt passes under its middle
# ================================================================================================

def pack_table():
    L = Lz("factory_pack_table", gui=0.2)
    L.group("table")
    for x in (-23, 21):
        for z in (-7, 5):
            L.box("leg", (x, 0, z), (x + 2, 14, z + 2), STEEL)
    for x0, x1 in ((-24, -7), (7, 24)):
        L.box("top", (x0, 14, -8), (x1, 16, 8), STAINLESS)
        L.box("shelf", (x0 + 1, 4, -7), (x1 - 1, 5, 7), STEEL)
    L.box("bridge", (-7, 14, -8), (7, 15, -6), STEEL)
    L.box("bridge", (-7, 14, 6), (7, 15, 8), STEEL)
    for x in range(-6, 7, 3):
        L.box("roller", (x, 14, -6), (x + 2, 15.5, 6), STEEL_L)
    L.group("left")   # flat cartons waiting, a stack under the table
    for i in range(5):
        L.box("flat", (-22, 16 + i, -6), (-10, 17 + i, 6), CARTON if i % 2 else CARTON_D)
    L.box("stack", (-22, 5, -6), (-10, 13, 6), CARTON_D)
    L.group("right")  # the tape gun, the label printer, a roll of film
    L.box("printer", (9, 16, -6), (17, 22, 0), WHITE)
    L.box("printer_slot", (10, 19, -6.5), (16, 20, -6), BLACK)
    L.box("label", (11, 17, -7), (15, 19, -6.5), PAPER)
    L.box("printer_lamp", (15, 21, -6.5), (16, 22, -6), LAMP_G)
    L.box("gun_frame", (18, 16, 1), (22, 19, 3), DRUM_RED)
    L.cyl("tape_roll", (20, 2), 6, 19, 21, TAPE)
    L.cyl("film_roll", (10, 4), 5, 16, 28, FILM)
    L.box("film_core", (9.5, 28, 3.5), (10.5, 29, 4.5), CARTON_D)
    L.box("knife", (17, 16, -5), (21, 16.5, -4), STEEL_L)
    L.group("box")   # a carton being packed on the rollers, flaps up
    L.box("box", (-5, 15.5, -5), (5, 24, 5), CARTON)
    L.box("flap", (-5, 24, -5), (-4, 28, 5), CARTON_D)
    L.box("flap", (4, 24, -5), (5, 28, 5), CARTON_D)
    L.box("tape_strip", (-0.75, 15.5, -5.25), (0.75, 24.25, -5), TAPE)
    return L.m


# ================================================================================================
# the belt: 1 wide, 10 long (z -80..80 round the line's middle), 0.6 high
# ================================================================================================

def conveyor(run=False):
    """The belt (factory_conveyor) and the same belt running (factory_conveyor_run: its cleats slide along, shown while the
    line works)."""
    L = Lz("factory_conveyor_run" if run else "factory_conveyor", gui=0.1)
    L.group("frame")
    L.box("side", (-8, 5, -76), (-6.5, 9, 76), STEEL)
    L.box("side", (6.5, 5, -76), (8, 9, 76), STEEL)
    for z in range(-72, 73, 24):
        L.box("leg", (-8, 0, z), (-6.5, 5, z + 1.5), STEEL_D)
        L.box("leg", (6.5, 0, z), (8, 5, z + 1.5), STEEL_D)
        L.box("foot", (-9, 0, z - 0.5), (-5.5, 0.5, z + 2), DARK)
        L.box("foot", (5.5, 0, z - 0.5), (9, 0.5, z + 2), DARK)
    for z in range(-72, 73, 12):
        L.box("roller", (-6.5, 7, z), (6.5, 8, z + 2), STEEL_L)
    L.group("belt")
    if run:
        # cleats every 4 model px (the texel grid: 16 a block) that move one a frame towards the drawing's front (model +z,
        # Lz flips it: the line's end): one loop in 4 frames
        def cleats(c):
            if c.face != "up":
                return None
            return ("rubber", 3) if (c.p[2] - c.frame) % 4 < 1 else None
        L.box("belt", (-6.25, 8, -76), (6.25, 8.75, 76), Paint("rubber", 1, "grain", axis="x", noise=0.04, decal=cleats, frames=4, frametime=2))
    else:
        L.box("belt", (-6.25, 8, -76), (6.25, 8.75, 76), Paint("rubber", 1, "grain", axis="x", noise=0.04,
                                                           decal=lambda c: ("rubber", 3) if c.face == "up" and c.p[2] % 4 < 1 else None))
    L.box("drum", (-6.5, 5.5, -79), (6.5, 9, -76), STEEL_D)
    L.box("drum", (-6.5, 5.5, 76), (6.5, 9, 79), STEEL_D)
    L.box("motor", (8, 2, 70), (13, 7, 77), Paint("sign_green", 1, "metal"))
    if run:
        L.box("motor_lamp", (13, 5, 72), (13.5, 6, 74), LAMP_G)
    L.box("guard", (-8, 9, -76), (-7.5, 10, 76), YELLOW)
    L.box("guard", (7.5, 9, -76), (8, 10, 76), YELLOW)
    return L.m


# ================================================================================================
# ④ 적재 칸: a floor scale, a readout post
# ================================================================================================

def pallet_bay():
    L = Lz("factory_pallet_bay", gui=0.3)
    L.group("scale")
    L.box("plate", (-12, 0, -12), (12, 1, 12), Paint("iron", 2, "metal"))
    for x0, z0, x1, z1 in ((-13, -13, 13, -11), (-13, 11, 13, 13), (-13, -11, -11, 11), (11, -11, 13, 11)):
        L.box("edge", (x0, 0, z0), (x1, 1.25, z1), YELLOW)
    for (x, z) in ((-10, -10), (8, -10), (-10, 8), (8, 8)):
        L.box("pad", (x, 1, z), (x + 2, 1.5, z + 2), DARK)
    L.group("readout")
    L.box("post", (-20, 0, 10), (-18, 26, 12), STEEL_D)
    L.box("display", (-22, 22, 7), (-16, 28, 11), STEEL)
    L.box("digits", (-21.5, 23.5, 6.5), (-16.5, 26.5, 7), Paint("signal_green", 3, noise=0, light=False, glow=True))
    L.box("printer", (-21, 16, 9), (-17, 19, 12), WHITE)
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
    L.group("board")     # the whiteboard on the back wall, a sales chart drawn on it
    L.box("frame", (-28, 16, 39), (28, 40, 40), STEEL_L)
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
}
