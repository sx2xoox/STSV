"""
Inventory icons (16x16) of the 5세대 대형 트럭 (models/vehicles_truck5.py): textures/<id>_icon.png in the core pack.

  truck5_<brand>_icon        the five heads, seen from the left side (front to the left) like every vehicle icon: the
                             cab in the brand's shape and colours, the frame, the fifth wheel, the front wheel and
                             the drive tandem
  cargo_kit_<kind>_icon      the eight trailer kits (items cargo_kit_<kind>, docs/plans/5세대_최종안.md 4.2): the trailer
                             from its left side, its load's look (tarp, container, reefer, wings up, armour, cash
                             body, tank, ISO frame), the landing leg in front, the three axles behind

Pixel art on the shared Canvas (stsv_assets.pixelart), palette materials, the outline added round the outside. Written
by truck5_assets.py (and build.py).
"""

from stsv_assets.pixelart import Canvas
import models.vehicles_truck5  # noqa: F401  (registers the t5_ ramps the icons paint with)

ICONS = {}


def icon(vid):
    def deco(fn):
        ICONS[vid] = fn
        return fn
    return deco


def box(c, x0, y0, x1, y1, mat, step, z=1):
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            c.put(x, y, mat, step, z)


def _draw(rows, colours):
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), [len(r) for r in rows]
    c = Canvas()
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in colours:
                mat, step = colours[ch]
                c.put(x, y, mat, step, z=1)
    return c


# shared: tyres round a bright hub (k tyre, h hub, H glint), the frame (r), the fifth wheel (f), the mudguard (m),
# the tail lamp (t), glass (g tint, G glint), a lamp (y)
COMMON = {"k": ("rubber", 1), "h": ("blade", 3), "H": ("blade", 5), "r": ("iron", 2), "f": ("blacksteel", 1),
          "m": ("blacksteel", 2), "t": ("signal_red", 4), "g": ("tint", 2), "G": ("glass", 4), "y": ("lamp", 5)}
# the wheels' lower rows: the front wheel under the cab, the tandem behind
TANDEM = ("khHkkhHk", "khhkkhhk", ".kk..kk.")


# ================================================================================================
# Heads
# ================================================================================================

@icon("truck5_hangang")
def hangang():
    # a short flat-faced white cab-over, a blue band round it, a square lamp, the grey bumper
    rows = ["................",
            "................",
            "................",
            ".wwwwwww........",
            ".WGgggGW........",
            ".WgGgggW........",
            ".WgggggW........",
            ".WWWWWWW........",
            ".BBBBBBB..ffff..",
            ".WWWWWWWmmmmmmmm",
            "yWWWWWWWrrrrrrrt",
            "sWkhHkWW" + TANDEM[0],
            "..khhk.." + TANDEM[1],
            "...kk..." + TANDEM[2],
            "................",
            "................"]
    colours = {**COMMON, "w": ("t5_white", 5), "W": ("t5_white", 4), "B": ("sapphire", 3), "s": ("steel", 3)}
    return _draw(rows, colours).render()


@icon("truck5_baekdu")
def baekdu():
    # a tall deep-red cab, work lamps on a bar over the roof, the ladder up its side, a thick black bumper
    rows = ["..y.y.y.........",
            ".xxxxxxx........",
            ".wwwwwwL........",
            ".RGgggRL........",
            ".RgGggRL........",
            ".RgggggL........",
            ".RRRRRRL........",
            ".ccccccL........",
            ".RRRRRRL..ffff..",
            "yRRRRRRLnnnnnnnn",
            "XRRRRRRLrrrrrrrt",
            "XXkhHkRL" + TANDEM[0],
            "..khhk.." + TANDEM[1],
            "...kk..." + TANDEM[2],
            "................",
            "................"]
    colours = {**COMMON, "w": ("t5_red", 4), "R": ("t5_red", 3), "c": ("blade", 4), "L": ("blade", 4),
               "x": ("blacksteel", 1), "X": ("blacksteel", 2), "n": ("t5_red", 2)}
    return _draw(rows, colours).render()


@icon("truck5_eunha")
def eunha():
    # a sleek silver high roof over navy, the screen raked back, the deflector rising off the roof, a thin LED eye
    rows = ["................",
            ".....DDD........",
            "...DDDDD........",
            "..gsssss........",
            ".gGggSSS........",
            ".gggGSSS........",
            ".SSSSSSS........",
            ".eSSSSSS........",
            ".SSSSSSS..ffff..",
            ".NNNNNNNmmmmmmmm",
            ".NNNNNNNNNrrrrrt",
            "NkhHkNNN" + TANDEM[0],
            ".khhk..." + TANDEM[1],
            "..kk...." + TANDEM[2],
            "................",
            "................"]
    colours = {**COMMON, "s": ("t5_silver", 5), "S": ("t5_silver", 4), "N": ("t5_navy", 3), "D": ("t5_navy", 4),
               "e": ("t5_led", 5)}
    return _draw(rows, colours).render()


@icon("truck5_taeyang")
def taeyang():
    # the long bonnet with its chrome grille and round lamp, the cab set back, a chrome visor and the tall stack
    rows = ["..........c.....",
            ".....cccc.c.....",
            ".....YYYY.c.....",
            ".....YGgY.c.....",
            ".....YgGY.c.....",
            "c....YYYY.c.....",
            "cuuuuYYYY.c.....",
            "cYYYYYYYY.c.....",
            "cOYYYYYYY.c.ffff",
            "cYYYYYYYYmmmmmmm",
            "cYYYYYYYYrrrrrrt",
            "ckhHkYYY" + TANDEM[0],
            ".khhk..." + TANDEM[1],
            "..kk...." + TANDEM[2],
            "................",
            "................"]
    colours = {**COMMON, "Y": ("t5_yellow", 3), "u": ("t5_yellow", 4), "c": ("blade", 4), "O": ("lamp", 5)}
    return _draw(rows, colours).render()


@icon("truck5_baram")
def baram():
    # a low green wedge: the screen raked at 45 degrees, a black roof with a green spoiler, black lower body and skirts
    rows = ["................",
            "................",
            "................",
            "......uuu.......",
            "....bbbbb.......",
            "...gGgGGG.......",
            "..gGgggGG.......",
            ".gGGGGGGG.......",
            ".eGGGGGGG..ffff.",
            ".GGGGGGGGmmmmmmm",
            ".bbbbbbbbbrrrrrt",
            "bkhHkbbb" + TANDEM[0],
            ".khhk..." + TANDEM[1],
            "..kk...." + TANDEM[2],
            "................",
            "................"]
    colours = {**COMMON, "G": ("t5_green", 3), "u": ("t5_green", 4), "b": ("rubber", 2), "e": ("t5_led", 5)}
    colours["g"] = ("tint", 2)
    return _draw(rows, colours).render()


# ================================================================================================
# Trailer kits
# ================================================================================================

def frame(c, x0=0, x1=15, deck=("iron", 2)):
    """The trailer's deck, landing leg, three axles (3 px wheels: a bright hub in a dark tyre)."""
    box(c, x0, 11, x1, 11, *deck, 2)
    c.put(x0 + 4, 11, "lamp", 4, 3)                                # a side marker
    box(c, 4, 12, 4, 13, "steel", 3, 2)                             # the landing leg
    c.put(3, 13, "iron", 2, 2)
    c.put(x1, 11, "signal_red", 4, 3)
    for x in (8, 11, 14):
        c.put(x - 1, 12, "rubber", 1, 4)
        c.put(x, 12, "blade", 4, 5)
        c.put(x + 1, 12, "rubber", 1, 4)
        c.put(x, 13, "rubber", 1, 4)


@icon("cargo_kit_cargo_flat")
def cargo_flat():
    c = Canvas()
    box(c, 0, 4, 0, 10, "steel", 4, 2)                               # the headboard
    box(c, 1, 6, 6, 10, "t5_tarp", 3)                               # three lumps under the tarp
    box(c, 6, 7, 11, 10, "t5_tarp", 2)
    box(c, 11, 6, 15, 10, "t5_tarp", 3)
    box(c, 1, 6, 6, 6, "t5_tarp", 4)
    box(c, 11, 6, 15, 6, "t5_tarp", 4)
    for x in (3, 8, 13):
        box(c, x, 6 if x != 8 else 7, x, 10, "hazard", 3, 3)        # the straps
    frame(c)
    return c.render()


@icon("cargo_kit_cargo_container")
def cargo_container():
    c = Canvas()
    box(c, 0, 3, 15, 10, "t5_box", 3)
    for x in range(1, 15, 2):
        box(c, x, 4, x, 9, "t5_box", 2, 2)                          # the corrugation
    box(c, 0, 3, 15, 3, "t5_box", 4, 2)
    for x, y in ((0, 3), (15, 3), (0, 10), (15, 10)):
        c.put(x, y, "iron", 2, 3)                                   # corner castings
    frame(c, deck=("iron", 1))
    return c.render()


@icon("cargo_kit_cold_box")
def cold_box():
    c = Canvas()
    box(c, 1, 3, 15, 10, "t5_reefer", 3)
    box(c, 1, 3, 15, 3, "t5_reefer", 4)
    box(c, 1, 9, 15, 9, "sapphire", 3, 2)                            # the blue line
    box(c, 0, 4, 1, 8, "steel", 3, 3)                                # the refrigeration unit
    c.put(0, 5, "rubber", 1, 4)
    c.put(1, 6, "rubber", 1, 4)
    c.put(0, 7, "signal_green", 4, 4)
    frame(c)
    return c.render()


@icon("cargo_kit_cold_wing")
def cold_wing():
    # the wing body with its left wing raised: the white panel swung up off the ridge, the load space open under it
    c = Canvas()
    box(c, 0, 5, 0, 10, "t5_reefer", 3, 2)                           # the bulkhead
    box(c, 15, 5, 15, 10, "t5_reefer", 3, 2)                         # the rear frame
    box(c, 1, 5, 14, 5, "blade", 4, 2)                               # the ridge
    box(c, 1, 6, 14, 9, "rubber", 2, 1)                              # the open load space
    box(c, 3, 8, 6, 9, "wood", 3, 2)                                 # a pallet inside
    box(c, 9, 7, 12, 9, "t5_tarp", 3, 2)
    box(c, 1, 10, 14, 10, "blade", 3, 2)                              # the drop side
    for x in range(0, 16):                                           # the raised wing
        y = 4 - (x * 3) // 15
        c.put(x, y, "t5_reefer", 4, 3)
        c.put(x, y - 1, "t5_reefer", 3, 3)
    frame(c)
    return c.render()


@icon("cargo_kit_vault_armor")
def vault_armor():
    c = Canvas()
    box(c, 1, 3, 15, 10, "t5_armor", 3)
    box(c, 1, 3, 15, 3, "t5_armor", 4)
    for x in (1, 5, 10, 15):
        box(c, x, 4, x, 10, "t5_armor", 2, 2)                         # plate seams
    for x in (3, 8, 13):
        c.put(x, 5, "steel", 4, 3)                                    # rivets
        c.put(x, 9, "steel", 4, 3)
    box(c, 14, 6, 15, 8, "blade", 4, 3)                                # the lock plate
    c.put(3, 2, "t5_beacon", 3, 4)                                     # the beacon
    c.put(3, 1, "t5_beacon", 4, 4)
    frame(c)
    return c.render()


@icon("cargo_kit_vault_cash")
def vault_cash():
    c = Canvas()
    box(c, 5, 4, 15, 10, "t5_armor", 3)
    c.erase([(5, 4), (15, 4)])                                         # the rounded corners
    box(c, 6, 4, 14, 4, "t5_armor", 4)
    for x in (7, 10, 13):
        c.put(x, 6, "tint", 2, 3)                                      # small dark windows
    for x in range(5, 16):
        c.put(x, 9, "hazard" if x % 2 else "rubber", 3 if x % 2 else 1, 3)   # the hazard band
    for x in (7, 10):
        c.put(x, 3, "t5_beacon", 3, 4)
        c.put(x, 2, "t5_beacon", 4, 4)
    box(c, 1, 8, 3, 10, "iron", 3, 2)                                   # the tool chest on the deck
    frame(c)
    return c.render()


@icon("cargo_kit_tank_round")
def tank_round():
    c = Canvas()
    box(c, 1, 4, 14, 10, "steel", 3)
    box(c, 0, 5, 15, 9, "steel", 3)
    box(c, 1, 5, 14, 5, "steel", 5, 2)                                  # the reflection
    box(c, 1, 9, 14, 10, "steel", 2, 2)
    box(c, 3, 3, 12, 3, "iron", 3, 2)                                   # the walkway
    for x in (5, 10):
        box(c, x, 4, x, 10, "steel", 2, 2)                              # rings
    c.put(8, 6, "t5_placard", 3, 4)                                     # the orange diamond
    c.put(7, 7, "t5_placard", 3, 4)
    c.put(9, 7, "t5_placard", 3, 4)
    c.put(8, 8, "t5_placard", 3, 4)
    c.put(8, 7, "t5_placard", 2, 4)
    frame(c)
    return c.render()


@icon("cargo_kit_tank_iso")
def tank_iso():
    c = Canvas()
    box(c, 0, 2, 15, 2, "blacksteel", 2, 3)                              # the ISO frame
    box(c, 0, 10, 15, 10, "blacksteel", 2, 3)
    box(c, 0, 2, 0, 10, "blacksteel", 2, 3)
    box(c, 15, 2, 15, 10, "blacksteel", 2, 3)
    box(c, 2, 4, 13, 8, "t5_reefer", 3, 2)                                # the tank inside
    box(c, 1, 5, 14, 7, "t5_reefer", 3, 2)
    box(c, 2, 4, 13, 4, "t5_reefer", 4, 2)
    box(c, 2, 8, 13, 8, "t5_reefer", 2, 2)
    c.put(8, 5, "t5_placard", 3, 4)
    c.put(7, 6, "t5_placard", 3, 4)
    c.put(9, 6, "t5_placard", 3, 4)
    c.put(8, 7, "t5_placard", 3, 4)
    c.put(8, 6, "t5_placard", 2, 4)
    frame(c)
    return c.render()
