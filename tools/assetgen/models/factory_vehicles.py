"""
5세대 공장 탈것 (economy/content/economy/items/factory.yml): the factory's own forklift (공장 지게차: a temporary vehicle the
factory hands its owner at the ④ 적재 spot, never an item in anyone's hands) and, later in this file, the 대형 카고 트럭.

The same rules as models/vehicles.py (read its doc first): drawn at real size (16 px a block, the vehicle's ground centre
at (0, 0, 0), front = north (-z), +x = the vehicle's RIGHT side), shrunk by the BModel scale and shown back at real size by
the item file's body-scale. Wheels are the core's (stsv:model/wheel_cart, stsv:model/wheel_coach), not drawn here.

    python3 tools/assetgen/factory_assets.py    writes only these (economy_models.ALL has them too)
"""

from stsv_assets.bake import BModel, Paint, cyl
from models.vehicles import _held_display, glass

YELLOW = Paint("hazard", 1, noise=0.02)
YELLOW_DARK = Paint("hazard", 0, noise=0.02)
DARK = Paint("iron", 1, noise=0.03)
STEEL = Paint("steel", 2, "metal")
CHROME = Paint("blade", 2, noise=0, grad=0)
RUBBER = Paint("rubber", 1, noise=0.03)
SEAT = Paint("tint", 1, noise=0.02)
LAMP = Paint("lamp", 3, noise=0, light=False, glow=True)
AMBER = Paint("glow_amber", 2, noise=0, light=False, glow=True)
RED = Paint("signal_red", 2, noise=0, light=False, glow=True)


# ================================================================================================
# 공장 지게차 2.6 x 1.3 x 2.4 blocks (drawn px: z -26 .. 16, x -10 .. 10, y 0 .. 39)
# ================================================================================================

def factory_forklift():
    """A small counterbalance forklift like the 하역장's (models/docks.py), drawn as a vehicle: yellow body, a heavy
    counterweight at the back, an overhead guard over the seat, the mast and forks in front. The pallet it lifts is the
    factory's own block displays (FactoryModule), set on the forks."""
    m = BModel("factory_forklift", shift=(8, 8, 8), scale=2.0)
    m.group("body")
    m.box("chassis", (-9, 3, -9), (9, 11, 9), YELLOW)
    m.box("counterweight", (-9.25, 2.75, 9), (9.25, 16, 16), YELLOW_DARK)
    m.box("hood", (-8, 11, 4), (8, 14.5, 9), YELLOW)
    m.box("step", (-10, 3, -6), (-9, 5, 2), DARK)
    m.box("step", (9, 3, -6), (10, 5, 2), DARK)
    m.box("floor", (-8, 11, -7.75), (8, 12, 4), RUBBER)
    m.box("seat", (-5, 12, -2), (5, 15, 4), SEAT)
    m.box("seatback", (-5, 15, 3), (5, 22, 5), SEAT)
    m.box("column", (-1, 11, -8), (1, 19, -6), DARK)
    cyl(m, "steering", (0, -7), 7, 19, 20, Paint("tint", 2, noise=0), axis="y")
    m.box("lever", (4, 11, -8), (5, 17, -7), CHROME)
    m.box("lever", (6, 11, -8), (7, 16, -7), CHROME)
    m.group("guard")
    for (x, z) in ((-9.5, -8), (7.5, -8), (-9.5, 10), (7.5, 10)):
        m.box("post", (x, 11, z), (x + 2, 36, z + 2), DARK)
    m.box("roof", (-9.5, 36, -8), (9.5, 37.5, 12), DARK)
    for z in (-5, -1, 3, 7):
        m.box("slat", (-8, 37.5, z), (8, 38, z + 1), STEEL)
    m.box("beacon", (-1.5, 38, 9), (1.5, 40, 12), AMBER)
    m.group("mast")
    for x in (-8, 5):
        m.box("rail", (x, 2, -13), (x + 3, 39, -10), STEEL)
    m.box("crossbar", (-5, 36, -12.5), (5, 38, -10.5), STEEL)
    m.box("cylinder", (-1, 4, -11.5), (1, 30, -10), CHROME)
    m.box("carriage", (-8, 2, -15), (8, 10, -13), DARK)
    for x in (-6, 3):
        m.box("fork", (x, 1, -36), (x + 3, 2.5, -15), STEEL)
        m.box("heel", (x, 2.5, -17), (x + 3, 9, -15), STEEL)
    m.group("lamps")
    m.box("lamp", (-8, 30, -10), (-5, 33, -9.5), LAMP)
    m.box("lamp", (5, 30, -10), (8, 33, -9.5), LAMP)
    m.box("tail", (-8, 12, 16), (-5, 14, 16.5), RED)
    m.box("tail", (5, 12, 16), (8, 14, 16.5), RED)
    m.display = _held_display(m)
    return m


# ================================================================================================
# 대형 카고 트럭 9.0 x 2.4 x 3.0 blocks (drawn px: z -72 .. 72, x -19 .. 19, y 0 .. 50), body-scale 4
# ================================================================================================
# A 25-ton cab-over cargo truck of the 국도: a white flat-faced cab with a stripe, a big black grille, a wind deflector
# with five amber marker lamps on its roof; behind it a long bed with silver aluminium drop sides (three panels a side), a
# wooden floor, a mesh head guard; a black ladder frame, chrome fuel tank, mud flaps, a red-and-white under-run bar.
# No logo, no lettering. Three axles: one steering in front, two behind (wheels are stsv:model/wheel_coach).

CAB = Paint("car_white", 2, noise=0, grad=0)
CAB_SHADE = Paint("car_white", 1, noise=0, grad=0)
STRIPE = Paint("police_blue", 2, noise=0, grad=0)
GRILLE = Paint("rubber", 0, "grain", axis="x", noise=0)
ALU = Paint("steel", 3, "planks", axis="y", width=4, rim=0.6)
ALU_PLAIN = Paint("steel", 3, noise=0)
FLOOR = Paint("wood", 2, "planks", axis="z", width=3)
FRAME = Paint("rubber", 1, noise=0.02)
MIRROR = Paint("rubber", 1, noise=0)
REFLECT = Paint("signal_red", 2, noise=0, light=False)
WHITE_BAR = Paint("car_white", 3, noise=0, light=False)

CZ0, CZ1 = -72, -42          # the cab, front to back
BZ0, BZ1 = -39, 72           # the bed
H = 19                       # half width
FLOOR_Y = 18                 # the bed's floor top


def cargo_truck():
    m = _truck("cargo_truck")
    # --- the frame and the running gear ------------------------------------------------------------
    m.group("frame")
    for x in (-11, 8):
        m.box("rail", (x, 9, CZ0 + 6), (x + 3, 14, BZ1 - 2), FRAME)
    m.box("tank", (H - 5, 9, -30), (H - 0.5, 15, -12), CHROME)
    m.box("airtank", (-H + 0.5, 9, -30), (-H + 5, 14, -16), Paint("iron", 2, noise=0))
    m.box("battery", (-H + 0.5, 9, -14), (-H + 6, 14, -6), FRAME)
    for z in (28, 62):
        m.box("flap", (-H, 2, z), (-H + 6, 10, z + 0.5), FRAME)
        m.box("flap", (H - 6, 2, z), (H, 10, z + 0.5), FRAME)
    m.box("underrun", (-H + 2, 6, BZ1 - 1), (H - 2, 10, BZ1 + 1), Paint("signal_red", 2, noise=0))
    m.box("underrun_white", (-4, 6.5, BZ1 + 1), (4, 9.5, BZ1 + 1.5), WHITE_BAR)
    # --- the cab -----------------------------------------------------------------------------------
    m.group("cab")
    m.box("cab_floor", (-H, 12, CZ0 + 2), (H, 16, CZ1), CAB_SHADE)
    _face(m, CAB, CAB_SHADE, CHROME, CAB)
    m.box("stripe", (-H - 0.25, 16, CZ0 + 3), (-H + 0.5, 22, CZ1 - 2), STRIPE)
    m.box("stripe", (H - 0.5, 16, CZ0 + 3), (H + 0.25, 22, CZ1 - 2), STRIPE)
    m.box("side", (-H, 22, CZ0 + 3), (-H + 1, 29, CZ1 - 2), CAB)          # under the side windows (the door)
    m.box("side", (H - 1, 22, CZ0 + 3), (H, 29, CZ1 - 2), CAB)
    m.box("back", (-H, 16, CZ1 - 2), (H, 48, CZ1), CAB_SHADE)
    m.box("pillar", (-H, 29, CZ0 + 1), (-H + 2, 46, CZ0 + 3), CAB)
    m.box("pillar", (H - 2, 29, CZ0 + 1), (H, 46, CZ0 + 3), CAB)
    m.box("bpillar", (-H, 29, CZ1 - 6), (-H + 1, 46, CZ1 - 2), CAB)
    m.box("bpillar", (H - 1, 29, CZ1 - 6), (H, 46, CZ1 - 2), CAB)
    m.box("windshield", (-H + 2, 29, CZ0 + 2), (H - 2, 44, CZ0 + 2.5), glass(sun=2, wipers=True))
    m.box("window", (-H + 0.25, 29, CZ0 + 3), (-H + 0.75, 44, CZ1 - 6), glass(sun=1))
    m.box("window", (H - 0.75, 29, CZ0 + 3), (H - 0.25, 44, CZ1 - 6), glass(sun=1))
    m.box("visor", (-H + 1, 44, CZ0 - 1), (H - 1, 46, CZ0 + 2.5), Paint("rubber", 1, noise=0))
    m.box("roof", (-H, 46, CZ0 + 1), (H, 48, CZ1 - 2), CAB)
    m.box("deflector", (-H + 2, 48, CZ0 + 6), (H - 2, 53, CZ1 - 1), CAB_SHADE)
    for x in (-12, -6, -1, 4, 9):
        m.box("marker", (x, 48, CZ0 + 3), (x + 3, 50, CZ0 + 5), AMBER)
    m.box("steps", (-H - 0.5, 4, CZ0 + 8), (-H + 1, 12, CZ0 + 14), FRAME)
    m.box("steps", (H - 1, 4, CZ0 + 8), (H + 0.5, 12, CZ0 + 14), FRAME)
    for sx in (-1, 1):
        x0 = -H - 5 if sx < 0 else H + 1
        m.box("mirror_arm", (min(x0, x0 + 4), 38, CZ0 + 4), (max(x0, x0 + 4), 39, CZ0 + 5), MIRROR)
        m.box("mirror", (x0 - 0.5 if sx < 0 else x0 + 3, 30, CZ0 + 3), ((x0 + 1.5) if sx < 0 else x0 + 4.5, 41, CZ0 + 6), MIRROR)
    # inside: two seats, a big wheel lying low
    m.box("seat", (-14, 16, CZ1 - 12), (-4, 20, CZ1 - 4), Paint("tint", 1, noise=0.02))
    m.box("seat", (4, 16, CZ1 - 12), (14, 20, CZ1 - 4), Paint("tint", 1, noise=0.02))
    m.box("seatback", (-14, 20, CZ1 - 5), (-4, 32, CZ1 - 2), Paint("tint", 1, noise=0.02))
    m.box("seatback", (4, 20, CZ1 - 5), (14, 32, CZ1 - 2), Paint("tint", 1, noise=0.02))
    m.box("dash", (-H + 1, 16, CZ0 + 3), (H - 1, 26, CZ0 + 8), Paint("rubber", 1, noise=0))
    cyl(m, "wheel", (-9, CZ0 + 10), 9, 27, 28, Paint("rubber", 0, noise=0), axis="y")
    # --- the bed ---------------------------------------------------------------------------------------
    m.group("bed")
    m.box("bed_floor", (-H, 14, BZ0), (H, FLOOR_Y, BZ1), FLOOR)
    m.box("headboard", (-H, FLOOR_Y, BZ0), (H, 40, BZ0 + 2), Paint("steel", 2, "grain", axis="y", noise=0))
    for side, x0 in ((-1, -H), (1, H - 1)):
        for i in range(3):
            z0 = BZ0 + 2 + i * 36.6
            m.box("drop_side", (x0, FLOOR_Y, z0), (x0 + 1, FLOOR_Y + 14, z0 + 35.6), ALU)
            m.box("latch", (x0 - 0.5 if side < 0 else x0 + 1, FLOOR_Y + 10, z0 + 16), (x0 if side < 0 else x0 + 1.5, FLOOR_Y + 12, z0 + 19), CHROME)
        m.box("reflector", (x0 - 0.25 if side < 0 else x0 + 1, 15, BZ0 + 4), (x0 if side < 0 else x0 + 1.25, 16.5, BZ1 - 4), REFLECT)
        for z in range(BZ0 + 10, BZ1, 36):
            m.box("side_marker", (x0 - 0.3 if side < 0 else x0 + 1, 12, z), (x0 if side < 0 else x0 + 1.3, 14, z + 3), AMBER)
    m.box("tailgate", (-H + 1, FLOOR_Y, BZ1 - 1), (H - 1, FLOOR_Y + 14, BZ1), ALU_PLAIN)
    # a ladder rack over the headboard (the cab's guard), steel posts at the back corners
    rack = Paint("steel", 2, "metal")
    for x0 in (-H, H - 2):
        m.box("rack_post", (x0, 40, BZ0), (x0 + 2, 52, BZ0 + 2), rack)
        m.box("corner_post", (x0, FLOOR_Y, BZ1 - 2), (x0 + 2, FLOOR_Y + 18, BZ1), rack)
    for y in (45, 51):
        m.box("rack_bar", (-H + 2, y, BZ0 + 0.5), (H - 2, y + 1, BZ0 + 1.5), rack)
    for x in range(-14, 15, 7):
        m.box("rack_rung", (x, 40, BZ0 + 0.75), (x + 1, 51, BZ0 + 1.25), rack)
    m.box("taillight", (-H + 1, 10, BZ1), (-H + 6, 13, BZ1 + 0.5), RED)
    m.box("taillight", (H - 6, 10, BZ1), (H - 1, 13, BZ1 + 0.5), RED)
    m.box("reverse", (-2, 10, BZ1), (2, 13, BZ1 + 0.5), LAMP)
    m.display = _held_display(m)
    return m


# The load (cargo stages): pallets on the bed, rows of two across, 3 / 6 / 9 / 12 of them. Drawn at real size on the bed
# floor, shrunk by 4 like the body and shown back at 4 by the model's own fixed transform (a load part is shown at 1).
PALLET_W, PALLET_D, PALLET_H = 15, 16, 14


def cargo_truck_load(stage):
    m = BModel(f"cargo_truck_load_{stage}", shift=(8, 8, 8), scale=4.0)
    m.group("load")
    crate = Paint("wood", 1, "planks", axis="y", width=4)
    wrap = Paint("paper", 2, noise=0.04)
    n = stage * 3
    for i in range(n):
        row, side = divmod(i, 2)
        x0 = -16.5 if side == 0 else 1.5
        z0 = BZ1 - 4 - (row + 1) * (PALLET_D + 1.2)
        m.box("pallet", (x0, FLOOR_Y, z0), (x0 + PALLET_W, FLOOR_Y + 2, z0 + PALLET_D), Paint("wood_dark", 1, "grain", axis="x"))
        m.box("boxes", (x0 + 0.5, FLOOR_Y + 2, z0 + 0.5), (x0 + PALLET_W - 0.5, FLOOR_Y + PALLET_H, z0 + PALLET_D - 0.5),
              wrap if (row + side) % 3 == 0 else crate)
        m.box("strap", (x0 + 6.5, FLOOR_Y + 2, z0 + 0.25), (x0 + 8.5, FLOOR_Y + PALLET_H + 0.25, z0 + PALLET_D - 0.25),
              Paint("fabric_red", 2, noise=0))
    m.display = _held_display(m)
    m.display["fixed"] = {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [4, 4, 4]}
    return m


# ================================================================================================
# The other four 대형 카고 트럭 (items/factory.yml cargo_truck_<style>): the same size, wheels, bed floor height and load
# (cargo_truck_load_1..4 draw on BZ0 .. BZ1 at FLOOR_Y for all five); each its own cab and its own bed: 보닛 a wooden
# stake bed, 윙바디 (cargo_truck_curtain) wings swung up, 레트로 a canvas 호로, 블랙 a steel flatbed. Picked at /회사 트럭.
# ================================================================================================

def _frame(m, frame=FRAME, tank=CHROME, flap=FRAME, cz0=CZ0):
    m.group("frame")
    for x in (-11, 8):
        m.box("rail", (x, 9, cz0 + 6), (x + 3, 14, BZ1 - 2), frame)
    m.box("tank", (H - 5, 9, -30), (H - 0.5, 15, -12), tank)
    m.box("airtank", (-H + 0.5, 9, -30), (-H + 5, 14, -16), Paint("iron", 2, noise=0))
    m.box("battery", (-H + 0.5, 9, -14), (-H + 6, 14, -6), frame)
    for z in (28, 62):
        m.box("flap", (-H, 2, z), (-H + 6, 10, z + 0.5), flap)
        m.box("flap", (H - 6, 2, z), (H, 10, z + 0.5), flap)
    m.box("underrun", (-H + 2, 6, BZ1 - 1), (H - 2, 10, BZ1 + 1), Paint("signal_red", 2, noise=0))
    m.box("underrun_white", (-4, 6.5, BZ1 + 1), (4, 9.5, BZ1 + 1.5), WHITE_BAR)


def _tail(m):
    m.box("taillight", (-H + 1, 10, BZ1), (-H + 6, 13, BZ1 + 0.5), RED)
    m.box("taillight", (H - 6, 10, BZ1), (H - 1, 13, BZ1 + 0.5), RED)
    m.box("reverse", (-2, 10, BZ1), (2, 13, BZ1 + 0.5), LAMP)


def _bed_floor(m, headboard):
    m.box("bed_floor", (-H, 14, BZ0), (H, FLOOR_Y, BZ1), FLOOR)
    m.box("headboard", (-H, FLOOR_Y, BZ0), (H, 40, BZ0 + 2), headboard)


def _drop_sides(m, side, gate, latch=CHROME, panels=3):
    """Drop sides (panels a side) and a tailgate, 14 high, reflectors and side markers under them."""
    span = (BZ1 - BZ0 - 3) / panels
    for sd, x0 in ((-1, -H), (1, H - 1)):
        for i in range(panels):
            z0 = BZ0 + 2 + i * span
            m.box("drop_side", (x0, FLOOR_Y, z0), (x0 + 1, FLOOR_Y + 14, z0 + span - 1), side)
            m.box("latch", (x0 - 0.5 if sd < 0 else x0 + 1, FLOOR_Y + 10, z0 + span / 2 - 1.5), (x0 if sd < 0 else x0 + 1.5, FLOOR_Y + 12, z0 + span / 2 + 1.5), latch)
        m.box("reflector", (x0 - 0.25 if sd < 0 else x0 + 1, 15, BZ0 + 4), (x0 if sd < 0 else x0 + 1.25, 16.5, BZ1 - 4), REFLECT)
        for z in range(BZ0 + 10, BZ1, 24):
            m.box("side_marker", (x0 - 0.3 if sd < 0 else x0 + 1, 12, z), (x0 if sd < 0 else x0 + 1.3, 14, z + 3), AMBER)
    m.box("tailgate", (-H + 1, FLOOR_Y, BZ1 - 1), (H - 1, FLOOR_Y + 14, BZ1), gate)


def _face(m, cab, shade, bars, bumper_top, round_lamps=False, plate=None):
    """A cab-over's face (CZ0 .. CZ0 + 3, under the windshield): a recessed grille with horizontal bars and a trim, lamp
    clusters in dark housings (main lamp, a DRL strip under it, an amber corner), corner panels wrapping the edges, a
    two-tone bumper (dark lower lip, a body or chrome top) with fog lamps and a step. plate: a panel behind the bars in
    place of the dark grille (the retro's cream)."""
    dark = Paint("rubber", 1, noise=0)
    m.box("face", (-H, 15, CZ0 + 1), (H, 29, CZ0 + 3), cab)
    m.box("grille", (-11, 17, CZ0 + 0.5), (11, 27.5, CZ0 + 1), plate or GRILLE)
    for y in (18.2, 20.6, 23.0, 25.4):
        m.box("grille_bar", (-10.5, y, CZ0 + 0.1), (10.5, y + 1.1, CZ0 + 0.5), bars)
    m.box("grille_trim", (-11.5, 27.5, CZ0 + 0.2), (11.5, 28.6, CZ0 + 1), bars)
    for sx in (-1, 1):
        def X(a, b):
            return (min(sx * a, sx * b), max(sx * a, sx * b))
        if round_lamps:
            cx = sx * 15
            cyl(m, "headlamp_rim", (cx, 21.5), 4.5, CZ0 + 0.25, CZ0 + 1, CHROME, axis="z")
            cyl(m, "headlamp", (cx, 21.5), 3.25, CZ0 - 0.25, CZ0 + 0.25, LAMP, axis="z")
            x0, x1 = X(12, 18)
            m.box("indicator", (x0, 25.5, CZ0 + 0.4), (x1, 27, CZ0 + 1), AMBER)
        else:
            x0, x1 = X(11.75, H - 0.5)
            m.box("lamp_housing", (x0, 16, CZ0 + 0.4), (x1, 23, CZ0 + 1), dark)
            x0, x1 = X(12.5, 16.5)
            m.box("headlamp", (x0, 17.75, CZ0 + 0.05), (x1, 22.25, CZ0 + 0.4), LAMP)
            x0, x1 = X(16.75, H - 1)
            m.box("indicator", (x0, 17.75, CZ0 + 0.05), (x1, 22.25, CZ0 + 0.4), AMBER)
            x0, x1 = X(12.5, H - 1)
            m.box("drl", (x0, 16.5, CZ0 + 0.05), (x1, 17.25, CZ0 + 0.4), LAMP)
        x0, x1 = X(H - 1.5, H + 0.25)
        m.box("corner", (x0, 15, CZ0 + 0.5), (x1, 29, CZ0 + 6), shade)
        x0, x1 = X(12.5, 17)
        m.box("fog", (x0, 9.5, CZ0 - 0.9), (x1, 11.75, CZ0 - 0.4), LAMP)
    m.box("bumper", (-H + 0.25, 7, CZ0 - 0.5), (H - 0.25, 11.5, CZ0 + 3), dark)
    m.box("bumper_top", (-H + 0.25, 11.5, CZ0 - 0.5), (H - 0.25, 15, CZ0 + 3), bumper_top)
    m.box("step", (-5, 12, CZ0 - 1), (5, 13.5, CZ0 - 0.5), Paint("steel", 3, "grain", axis="x", noise=0))


def _cabover(m, cab, shade, grille, stripe=None, cz1=CZ1, roof_extra=None, round_lamps=False, bumper=None, bars=None, plate=None):
    """A flat-faced cab over the front axle (CZ0 .. cz1), its glass, mirrors, steps and inside."""
    m.group("cab")
    m.box("cab_floor", (-H, 12, CZ0 + 2), (H, 16, cz1), shade)
    _face(m, cab, shade, bars or CHROME, bumper or cab, round_lamps=round_lamps, plate=plate)
    if stripe:
        m.box("stripe", (-H - 0.25, 16, CZ0 + 3), (-H + 0.5, 22, cz1 - 2), stripe)
        m.box("stripe", (H - 0.5, 16, CZ0 + 3), (H + 0.25, 22, cz1 - 2), stripe)
    m.box("side", (-H, 22, CZ0 + 3), (-H + 1, 29, cz1 - 2), cab)
    m.box("side", (H - 1, 22, CZ0 + 3), (H, 29, cz1 - 2), cab)
    m.box("back", (-H, 16, cz1 - 2), (H, 48, cz1), shade)
    for x0 in (-H, H - 2):
        m.box("pillar", (x0, 29, CZ0 + 1), (x0 + 2, 46, CZ0 + 3), cab)
    m.box("bpillar", (-H, 29, cz1 - 6), (-H + 1, 46, cz1 - 2), cab)
    m.box("bpillar", (H - 1, 29, cz1 - 6), (H, 46, cz1 - 2), cab)
    m.box("windshield", (-H + 2, 29, CZ0 + 2), (H - 2, 44, CZ0 + 2.5), glass(sun=2, wipers=True))
    m.box("window", (-H + 0.25, 29, CZ0 + 3), (-H + 0.75, 44, cz1 - 6), glass(sun=1))
    m.box("window", (H - 0.75, 29, CZ0 + 3), (H - 0.25, 44, cz1 - 6), glass(sun=1))
    m.box("roof", (-H, 46, CZ0 + 1), (H, 48, cz1 - 2), cab)
    if roof_extra:
        roof_extra(m)
    m.box("steps", (-H - 0.5, 4, CZ0 + 8), (-H + 1, 12, CZ0 + 14), FRAME)
    m.box("steps", (H - 1, 4, CZ0 + 8), (H + 0.5, 12, CZ0 + 14), FRAME)
    _mirrors(m, CZ0)
    _inside(m, CZ0, cz1)


def _mirrors(m, z0, y=30):
    for sx in (-1, 1):
        x0 = -H - 5 if sx < 0 else H + 1
        m.box("mirror_arm", (min(x0, x0 + 4), y + 8, z0 + 4), (max(x0, x0 + 4), y + 9, z0 + 5), MIRROR)
        m.box("mirror", (x0 - 0.5 if sx < 0 else x0 + 3, y, z0 + 3), ((x0 + 1.5) if sx < 0 else x0 + 4.5, y + 11, z0 + 6), MIRROR)


def _inside(m, z0, z1, seat=None):
    seat = seat or Paint("tint", 1, noise=0.02)
    m.box("seat", (-14, 16, z1 - 12), (-4, 20, z1 - 4), seat)
    m.box("seat", (4, 16, z1 - 12), (14, 20, z1 - 4), seat)
    m.box("seatback", (-14, 20, z1 - 5), (-4, 32, z1 - 2), seat)
    m.box("seatback", (4, 20, z1 - 5), (14, 32, z1 - 2), seat)
    m.box("dash", (-H + 1, 16, z0 + 3), (H - 1, 26, z0 + 8), Paint("rubber", 1, noise=0))
    cyl(m, "wheel", (-9, z0 + 10), 9, 27, 28, Paint("rubber", 0, noise=0), axis="y")


def _truck(name):
    from models.unflicker import FlickerFree
    return FlickerFree(name, shift=(8, 8, 8), scale=4.0)


def _done(m):
    m.display = _held_display(m)
    return m


def cargo_truck_bonnet():
    """보닛 트럭: a long-nosed American-style tractor face on the same chassis: a red bonnet with a tall chrome grille
    and round lamps on the wings, a short day cab behind it, twin chrome exhaust stacks, a sun visor and five roof
    markers, polished aluminium drop sides. The seats sit further back (items/factory.yml)."""
    m = _truck("cargo_truck_bonnet")
    red = Paint("signal_red", 1, noise=0, grad=0)
    red_d = Paint("signal_red", 0, noise=0, grad=0)
    _frame(m, tank=CHROME)
    m.group("bonnet")
    BN = -54                     # the bonnet's back (the cab's front)
    m.box("bumper", (-H, 7, CZ0), (H, 13, CZ0 + 3), CHROME)
    m.box("bonnet", (-13, 13, CZ0 + 2), (13, 30, BN), red)
    m.box("bonnet_top", (-11, 30, CZ0 + 3), (11, 32, BN), red)
    m.box("grille", (-10, 14, CZ0 + 1.5), (10, 31, CZ0 + 2), CHROME)
    for y in range(16, 30, 3):
        m.box("grille_bar", (-9, y, CZ0 + 1), (9, y + 1, CZ0 + 1.5), Paint("rubber", 0, noise=0))
    m.box("emblem_bar", (-3, 31.5, CZ0 + 2.5), (3, 33, CZ0 + 3.5), CHROME)
    for sx in (-1, 1):
        x0, x1 = (-H + 0.25, -13) if sx < 0 else (13, H - 0.25)
        m.box("wing", (x0, 13, CZ0 + 4), (x1, 21, BN - 0.5), red_d)
        m.box("wing_top", (x0 + (1 if sx < 0 else 0), 21, CZ0 + 6), (x1 - (0 if sx < 0 else 1), 22, BN), red)
        cx = (x0 + x1) / 2
        cyl(m, "headlamp_rim", (cx, 17), 5, CZ0 + 3.5, CZ0 + 4.5, CHROME, axis="z")
        cyl(m, "headlamp", (cx, 17), 3.5, CZ0 + 3, CZ0 + 3.5, LAMP, axis="z")
        m.box("indicator", (x0 + 1, 21.2, CZ0 + 5), (x1 - 1, 22.4, CZ0 + 6.5), AMBER)
        m.box("airfilter", (x1 - 2 if sx < 0 else x0 - 0.5, 22, BN - 4.5), (x1 + 0.5 if sx < 0 else x0 + 2, 34, BN - 0.75), CHROME)
    m.group("cab")
    cz0, cz1 = BN, BZ0 - 1
    m.box("cab_floor", (-H, 12, cz0), (H, 16, cz1), red_d)
    m.box("firewall", (-H, 16, cz0), (H, 29, cz0 + 2), red)
    m.box("side", (-H, 16, cz0 + 2), (-H + 1, 29, cz1 - 1), red)
    m.box("side", (H - 1, 16, cz0 + 2), (H, 29, cz1 - 1), red)
    m.box("back", (-H, 16, cz1 - 1), (H, 50, cz1), red_d)
    for x0 in (-H, H - 2):
        m.box("pillar", (x0, 29, cz0), (x0 + 2, 48, cz0 + 2), red)
    m.box("windshield", (-H + 2, 29, cz0 + 0.5), (H - 2, 47, cz0 + 1), glass(sun=2, wipers=True))
    m.box("window", (-H + 0.25, 29, cz0 + 2), (-H + 0.75, 46, cz1 - 3), glass(sun=1))
    m.box("window", (H - 0.75, 29, cz0 + 2), (H - 0.25, 46, cz1 - 3), glass(sun=1))
    m.box("bpillar", (-H, 29, cz1 - 3), (-H + 1, 48, cz1 - 1), red)
    m.box("bpillar", (H - 1, 29, cz1 - 3), (H, 48, cz1 - 1), red)
    m.box("roof", (-H, 48, cz0), (H, 50, cz1 - 1), red)
    m.box("visor", (-H + 1, 46, cz0 - 3), (H - 1, 48, cz0 + 0.5), red_d)
    for x in (-12, -6, -1, 4, 9):
        m.box("marker", (x, 50, cz0 + 1), (x + 3, 51.5, cz0 + 3), AMBER)
    for sx in (-1, 1):
        x0 = -H - 3 if sx < 0 else H
        m.box("stack", (x0, 16, cz1 - 3), (x0 + 3, 62, cz1), CHROME)
        m.box("stack_top", (x0 - 0.25, 62, cz1 - 3.25), (x0 + 3.25, 63, cz1 + 0.25), Paint("rubber", 0, noise=0))
        m.box("stack_guard", (x0 - 0.5, 26, cz1 - 3.5), (x0 + 3.5, 36, cz1 + 0.5), Paint("steel", 4, "grain", axis="y"))
    m.box("steps", (-H - 0.5, 4, cz0 + 2), (-H + 1, 12, cz0 + 8), CHROME)
    m.box("steps", (H - 1, 4, cz0 + 2), (H + 0.5, 12, cz0 + 8), CHROME)
    _mirrors(m, cz0 - 2, y=32)
    seat = Paint("leather", 1, noise=0.02)
    m.box("seat", (-14, 16, cz1 - 9), (-4, 20, cz1 - 2), seat)
    m.box("seat", (4, 16, cz1 - 9), (14, 20, cz1 - 2), seat)
    m.box("seatback", (-14, 20, cz1 - 3.5), (-4, 32, cz1 - 1.5), seat)
    m.box("seatback", (4, 20, cz1 - 3.5), (14, 32, cz1 - 1.5), seat)
    m.box("dash", (-H + 1, 16, cz0 + 2), (H - 1, 27, cz0 + 5), Paint("rubber", 1, noise=0))
    cyl(m, "wheel", (-9, cz0 + 6), 9, 27, 28, Paint("rubber", 0, noise=0), axis="y")
    m.group("bed")
    m.box("bed_floor", (-H, 14, BZ0 + 1), (H, FLOOR_Y, BZ1), Paint("wood_dark", 2, "planks", axis="z", width=3))
    _stake_bed(m, red, red_d)
    _tail(m)
    return _done(m)


def _stake_bed(m, stake, stake_d):
    """A farm-style stake bed: tall sides of three long boards with gaps between them, red stakes in their pockets,
    a boarded headboard and a rear gate of boards, a red rub rail along the floor's edge."""
    board = Paint("wood", 2, "planks", axis="z", width=6, rim=0.5)
    board_x = Paint("wood", 2, "planks", axis="x", width=6, rim=0.5)
    TOP = FLOOR_Y + 26
    for sd, x0 in ((-1, -H), (1, H - 1.5)):
        for y in (FLOOR_Y + 2, FLOOR_Y + 11, FLOOR_Y + 20):
            m.box("board", (x0, y, BZ0 + 2), (x0 + 1.5, y + 6, BZ1 - 1), board)
        for z in (BZ0 + 2, BZ0 + 30, BZ0 + 58, BZ0 + 86, BZ1 - 3):
            m.box("stake", (x0 - 0.5 if sd < 0 else x0, FLOOR_Y - 4, z), (x0 + 1.5 if sd < 0 else x0 + 2, TOP + 1, z + 2.5), stake)
        m.box("rub_rail", (x0 - 0.75 if sd < 0 else x0 + 1, 13, BZ0 + 1), (x0 + 0.5 if sd < 0 else x0 + 2.25, 16, BZ1), stake_d)
    m.box("headboard", (-H, FLOOR_Y, BZ0 + 1), (H, TOP + 2, BZ0 + 2.5), board_x)
    for y in (FLOOR_Y + 2, FLOOR_Y + 11, FLOOR_Y + 20):
        m.box("gate_board", (-H + 1.5, y, BZ1 - 1.5), (H - 1.5, y + 6, BZ1), board_x)
    m.box("reflector", (-H - 0.25, 15, BZ1 - 8), (-H + 0.5, 16.5, BZ1 - 2), REFLECT)
    m.box("reflector", (H - 0.5, 15, BZ1 - 8), (H + 0.25, 16.5, BZ1 - 2), REFLECT)


def cargo_truck_curtain():
    """윙바디: a navy cab-over with a silver stripe and a white aluminium box behind it whose two halves (roof and side
    in one) are swung up on the middle ridge like wings, so the pallets stand open to both sides: the roof halves upright,
    the sides out flat over them, navy edging; a box front, rear doors with locking bars, low side sills."""
    m = _truck("cargo_truck_curtain")
    navy = Paint("police_blue", 1, noise=0, grad=0)
    navy_d = Paint("police_blue", 0, noise=0, grad=0)
    _frame(m)

    def roof(mm):
        mm.box("deflector", (-H + 2, 48, CZ0 + 6), (H - 2, 56, CZ1 - 1), navy_d)
        mm.box("deflector_lip", (-H + 2, 56, CZ0 + 6), (H - 2, 57, CZ1 - 1), Paint("steel", 4, noise=0))
    _cabover(m, navy, navy_d, GRILLE, stripe=Paint("steel", 4, noise=0, grad=0), roof_extra=roof, bars=Paint("steel", 4, noise=0, grad=0))
    m.group("bed")
    alu = Paint("car_white", 2, "planks", axis="z", width=8, rim=0.4)
    alu_in = Paint("steel", 3, "grain", axis="z", noise=0)
    frame = Paint("steel", 3, "metal")
    TOP = FLOOR_Y + 30
    m.box("bed_floor", (-H, 14, BZ0), (H, FLOOR_Y, BZ1), Paint("wood_dark", 1, "planks", axis="z", width=3))
    m.box("box_front", (-H, FLOOR_Y, BZ0), (H, TOP + 1, BZ0 + 2), alu)
    m.box("front_edge", (-H - 0.25, TOP - 2, BZ0 - 0.25), (H + 0.25, TOP + 1.25, BZ0 + 2.25), navy)
    for x0 in (-H, H - 2):
        m.box("sill", (x0, FLOOR_Y, BZ0 + 2), (x0 + 2, FLOOR_Y + 6, BZ1 - 3), frame)
        m.box("rear_post", (x0, FLOOR_Y, BZ1 - 3), (x0 + 2, TOP + 1, BZ1), frame)
    m.box("rear_top", (-H + 2, TOP - 1, BZ1 - 3), (H - 2, TOP + 1, BZ1), frame)
    for x0, x1 in ((-H + 2, -0.25), (0.25, H - 2)):
        m.box("rear_door", (x0, FLOOR_Y, BZ1 - 1), (x1, TOP - 1, BZ1), alu)
    for x in (-12, -5, 4, 11):
        m.box("lock_bar", (x, FLOOR_Y + 1, BZ1), (x + 1, TOP - 2, BZ1 + 0.75), CHROME)
    m.box("ridge", (-1, TOP, BZ0 + 2), (1, TOP + 2, BZ1 - 1), frame)
    # the wings, swung up: each roof half stands on the ridge, its side lies out flat over the bed
    W = 30                       # a side's height (its reach out when open)
    for sd in (-1, 1):
        rx0, rx1 = (-1.75, -0.75) if sd < 0 else (0.75, 1.75)
        m.box("wing_roof", (rx0, TOP + 1, BZ0 + 2.5), (rx1, TOP + 1 + H, BZ1 - 1.5), alu_in if sd < 0 else alu)
        sx0, sx1 = (rx0 - W, rx1) if sd < 0 else (rx0, rx1 + W)
        hinge = ((rx0 + rx1) / 2, TOP + H + 0.5, (BZ0 + BZ1) / 2)
        droop = ("z", 22.5 * sd, hinge)          # the sides hang a little below level, as a wing body's do
        m.box("wing_side", (sx0, TOP + H, BZ0 + 2.5), (sx1, TOP + H + 1, BZ1 - 1.5), alu, rotation=droop)
        ex0, ex1 = (sx0 - 0.25, sx0 + 1.5) if sd < 0 else (sx1 - 1.5, sx1 + 0.25)
        m.box("wing_edge", (ex0, TOP + H - 0.25, BZ0 + 2.25), (ex1, TOP + H + 1.25, BZ1 - 1.25), navy, rotation=droop)
        m.box("strut", (sd * 3 - 0.5, TOP + 2, (BZ0 + BZ1) / 2 - 0.5), (sd * 3 + 0.5, TOP + H, (BZ0 + BZ1) / 2 + 0.5), CHROME)
    m.box("reflector", (-H - 0.25, 15, BZ0 + 4), (-H, 16.5, BZ1 - 4), REFLECT)
    m.box("reflector", (H, 15, BZ0 + 4), (H + 0.25, 16.5, BZ1 - 4), REFLECT)
    _tail(m)
    return _done(m)


def cargo_truck_retro():
    """레트로 트럭: an old-style cab-over in mint and cream, round headlamps in chrome rims, a chrome bumper and a
    roof rack with a spare tyre, varnished wooden drop sides with steel corners."""
    m = _truck("cargo_truck_retro")
    mint = Paint("celadon", 2, noise=0, grad=0)
    cream = Paint("cream", 3, noise=0, grad=0)
    _frame(m, tank=Paint("celadon", 1, noise=0))

    def roof(mm):
        for x in (-H + 2, H - 3):
            mm.box("rack_rail", (x, 48, CZ0 + 4), (x + 1, 50, CZ1 - 3), CHROME)
        for z in (CZ0 + 5, CZ1 - 6):
            mm.box("rack_bar", (-H + 2, 49, z), (H - 2, 50, z + 1), CHROME)
        cyl(mm, "spare", (0, CZ0 + 15), 16, 50, 53, Paint("rubber", 1, noise=0.02), axis="y")
        cyl(mm, "spare_hub", (0, CZ0 + 15), 7, 53, 53.5, Paint("cream", 3, noise=0), axis="y")
    _cabover(m, mint, Paint("celadon", 1, noise=0, grad=0), None, roof_extra=roof, round_lamps=True, bumper=CHROME,
             bars=CHROME, plate=Paint("cream", 2, "grain", axis="x", noise=0))
    m.box("two_tone", (-H - 0.25, 22, CZ0 + 3), (-H + 0.5, 29, CZ1 - 2), cream)
    m.box("two_tone", (H - 0.5, 22, CZ0 + 3), (H + 0.25, 29, CZ1 - 2), cream)
    m.box("face_tone", (-H, 28.6, CZ0 + 0.75), (H, 29, CZ0 + 1.25), cream)
    m.group("bed")
    _bed_floor(m, Paint("wood", 1, "planks", axis="x", width=3))
    # 호로: low varnished sides, iron bows over the bed, a khaki canvas on them with its sides rolled up and tied
    wood = Paint("wood", 3, "planks", axis="z", width=4, rim=0.5)
    iron = Paint("iron", 1, noise=0)
    canvas = Paint("burlap", 2, "weave")
    TOP = FLOOR_Y + 32
    for sd, x0 in ((-1, -H), (1, H - 1.5)):
        m.box("side", (x0, FLOOR_Y, BZ0 + 2), (x0 + 1.5, FLOOR_Y + 9, BZ1 - 1), wood)
        m.box("roll", (x0 - 1 if sd < 0 else x0, TOP - 6, BZ0 + 3), (x0 + 1.5 if sd < 0 else x0 + 2.5, TOP - 3, BZ1 - 1), canvas)
        for z in (BZ0 + 3, (BZ0 + BZ1) / 2 - 0.75, BZ1 - 3):
            m.box("bow", (x0, FLOOR_Y + 9, z), (x0 + 1.5, TOP, z + 1.5), iron)
    for z in (BZ0 + 3, (BZ0 + BZ1) / 2 - 0.75, BZ1 - 3):
        m.box("bow_top", (-H, TOP, z), (H, TOP + 1.5, z + 1.5), iron)
    m.box("canvas_top", (-H - 0.5, TOP + 1.5, BZ0 + 2), (H + 0.5, TOP + 2.5, BZ1), canvas)
    m.box("canvas_ridge", (-H + 4, TOP + 2.5, BZ0 + 2), (H - 4, TOP + 4, BZ1), canvas)
    m.box("canvas_front", (-H - 0.5, FLOOR_Y + 9, BZ0 + 1.5), (H + 0.5, TOP + 2.5, BZ0 + 2.5), canvas)
    m.box("tailgate", (-H + 1.5, FLOOR_Y, BZ1 - 1.5), (H - 1.5, FLOOR_Y + 9, BZ1), Paint("wood", 3, "planks", axis="x", width=4, rim=0.5))
    m.box("tail_flap", (-H + 1, TOP - 7, BZ1 - 0.5), (H - 1, TOP + 2, BZ1 + 0.5), canvas)
    _tail(m)
    return _done(m)


def cargo_truck_black():
    """블랙 에디션: a gloss-black cab-over with a thin red pinstripe, a chrome bumper and grille surround, an LED light
    bar on the roof, chrome tanks both sides, black aluminium drop sides with chrome latches."""
    m = _truck("cargo_truck_black")
    black = Paint("rubber", 1, "lacquer", grad=0)
    black_d = Paint("rubber", 0, noise=0, grad=0)
    _frame(m, tank=CHROME)
    m.box("tank2", (-H + 0.5, 9, -4), (-H + 5, 15, 10), CHROME)

    def roof(mm):
        mm.box("deflector", (-H + 2, 48, CZ0 + 6), (H - 2, 53, CZ1 - 1), black_d)
        mm.box("lightbar", (-H + 3, 48, CZ0 + 2), (H - 3, 50, CZ0 + 4), Paint("blacksteel", 1, noise=0))
        for x in range(-H + 4, H - 4, 3):
            mm.box("led", (x, 48.5, CZ0 + 1.5), (x + 2, 49.5, CZ0 + 2), LAMP)
        for x in (-12, -6, -1, 4, 9):
            mm.box("marker", (x, 53, CZ0 + 7), (x + 3, 54.5, CZ0 + 9), AMBER)
    _cabover(m, black, black_d, GRILLE, stripe=Paint("signal_red", 1, noise=0, grad=0), roof_extra=roof, bumper=CHROME)
    m.group("bed")
    # 평판: a flat bed of black checker plate with no sides, a chrome headache rack, stake pockets and a red line along
    # its edges, toolboxes under it, LED strips at the back
    plate = Paint("blacksteel", 1, "metal")
    m.box("bed_floor", (-H, 14, BZ0), (H, FLOOR_Y, BZ1), plate)
    for sd, x0 in ((-1, -H - 0.5), (1, H - 0.5)):
        m.box("edge", (x0, 13.5, BZ0), (x0 + 1, 17, BZ1), CHROME)
        m.box("pinline", (x0 - 0.1 if sd < 0 else x0 + 1, 15, BZ0 + 1), (x0 if sd < 0 else x0 + 1.1, 15.6, BZ1 - 1), Paint("signal_red", 1, noise=0, grad=0))
        for z in range(BZ0 + 8, BZ1 - 4, 18):
            m.box("pocket", (x0 - 0.5 if sd < 0 else x0 + 1, 15.8, z), (x0 if sd < 0 else x0 + 1.5, 17.8, z + 3), Paint("blacksteel", 2, noise=0))
        tz = 12 if sd < 0 else -8          # clear of the tanks and the battery
        m.box("toolbox", (x0 + (1 if sd < 0 else -6), 4, tz), (x0 + (7 if sd < 0 else 0), 13, tz + 14), black)
        m.box("toolbox_lid", (x0 + (0.5 if sd < 0 else -6.5), 12.5, tz - 0.5), (x0 + (7.5 if sd < 0 else 0.5), 13.5, tz + 14.5), CHROME)
    m.box("rack_frame", (-H, FLOOR_Y, BZ0), (-H + 2, 48, BZ0 + 2), CHROME)
    m.box("rack_frame", (H - 2, FLOOR_Y, BZ0), (H, 48, BZ0 + 2), CHROME)
    m.box("rack_top", (-H, 46, BZ0), (H, 48, BZ0 + 2), CHROME)
    m.box("rack_mesh", (-H + 2, FLOOR_Y, BZ0 + 0.5), (H - 2, 46, BZ0 + 1.5), Paint("blacksteel", 1, "weave"))
    m.box("rack_led", (-H + 4, 44, BZ0 + 2), (H - 4, 45, BZ0 + 2.5), AMBER)
    m.box("rear_bar", (-H, 14, BZ1 - 1.5), (H, 18, BZ1), CHROME)
    m.box("led_strip", (-H + 7, 15, BZ1), (H - 7, 16, BZ1 + 0.4), RED)
    _tail(m)
    return _done(m)


# key -> (the style word shown at /회사 트럭, the model): cargo_truck is the first one (흰색 캡오버)
STYLES = {
    "cargo_truck": cargo_truck, "cargo_truck_bonnet": cargo_truck_bonnet, "cargo_truck_curtain": cargo_truck_curtain,
    "cargo_truck_retro": cargo_truck_retro, "cargo_truck_black": cargo_truck_black,
}


ALL = {
    "factory_forklift": factory_forklift,
    **STYLES,
    **{f"cargo_truck_load_{i}": (lambda i=i: cargo_truck_load(i)) for i in range(1, 5)},
}
