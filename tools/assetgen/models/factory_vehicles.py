"""
5세대 공장 탈것 (economy/content/economy/items/factory.yml): the factory's own forklift (공장 지게차: a temporary vehicle the
factory hands its owner at the ④ 적재 spot, never an item in anyone's hands) and, later in this file, the 대형 카고 트럭.

The same rules as models/vehicles.py (read its doc first): drawn at real size (16 px a block, the vehicle's ground centre
at (0, 0, 0), front = north (-z), +x = the vehicle's RIGHT side), shrunk by the BModel scale and shown back at real size by
the item file's body-scale. Wheels are the core's (stsv:model/wheel_cart, stsv:model/wheel_coach), not drawn here.

    python3 tools/assetgen/factory_assets.py    writes only these (economy_models.ALL has them too)
"""

from stsv_assets.bake import BModel, Paint, cyl
from models.vehicles import _held_display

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


ALL = {
    "factory_forklift": factory_forklift,
}
