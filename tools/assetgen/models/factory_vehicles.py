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
    m = BModel("cargo_truck", shift=(8, 8, 8), scale=4.0)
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
    m.box("bumper", (-H + 0.5, 8, CZ0), (H - 0.5, 16, CZ0 + 3), Paint("rubber", 2, noise=0))
    m.box("fog", (-H + 2, 9, CZ0 - 0.5), (-H + 6, 12, CZ0), LAMP)
    m.box("fog", (H - 6, 9, CZ0 - 0.5), (H - 2, 12, CZ0), LAMP)
    m.box("face", (-H, 16, CZ0 + 1), (H, 29, CZ0 + 3), CAB)
    m.box("grille", (-12, 17, CZ0 + 0.5), (12, 27, CZ0 + 1), GRILLE)
    m.box("headlamp", (-H + 1, 18, CZ0 + 0.5), (-13, 22, CZ0 + 1), LAMP)
    m.box("headlamp", (13, 18, CZ0 + 0.5), (H - 1, 22, CZ0 + 1), LAMP)
    m.box("indicator", (-H + 1, 22, CZ0 + 0.5), (-13, 24, CZ0 + 1), AMBER)
    m.box("indicator", (13, 22, CZ0 + 0.5), (H - 1, 24, CZ0 + 1), AMBER)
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
        for z in range(BZ0 + 10, BZ1, 24):
            m.box("side_marker", (x0 - 0.3 if side < 0 else x0 + 1, 12, z), (x0 if side < 0 else x0 + 1.3, 14, z + 3), AMBER)
    m.box("tailgate", (-H + 1, FLOOR_Y, BZ1 - 1), (H - 1, FLOOR_Y + 14, BZ1), ALU_PLAIN)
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


ALL = {
    "factory_forklift": factory_forklift,
    "cargo_truck": cargo_truck,
    **{f"cargo_truck_load_{i}": (lambda i=i: cargo_truck_load(i)) for i in range(1, 5)},
}
