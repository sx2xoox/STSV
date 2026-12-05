"""
Inventory icons (16x16) of the Brisbane furniture, 실내: textures/<id>_icon.png in the core pack, drawn like
furniture_icons_retro_room.py (the shared pixelart Canvas and palette materials, light from the top left, outline in
the darkest step, each piece seen about the way its 3D model is).
"""

import math

from stsv_assets.pixelart import Canvas

ICONS = {}

UP = (0, -1, 0.35)        # a surface facing up (lit)
FRONT = (0, 0, 1)         # facing the viewer
SIDE = (0.8, 0.2, 0.55)   # facing right, away from the light


def icon(pid):
    def deco(fn):
        ICONS[pid] = fn
        return fn
    return deco


def _box(c, x0, y0, x1, y1, d, mat, z=0, front=None, top=None, side=None):
    """A box seen from the front, a little from above and the right: its front (x0..x1, y0..y1), a top `d` deep
    leaning right, and the right side."""
    c.poly([(x0, y0), (x0 + d, y0 - d), (x1 + d, y0 - d), (x1, y0)], top or mat, z, normal=UP)
    c.poly([(x1, y0), (x1 + d, y0 - d), (x1 + d, y1 - d), (x1, y1)], side or mat, z, normal=SIDE)
    c.rect(x0, y0, x1, y1, front or mat, z + 1, normal=FRONT)


@icon("vj_dresser")
def vj_dresser():
    c = Canvas()
    _box(c, 3, 9, 12, 15, 1.5, "glass", 0)                           # the cupboard
    for x in (4, 6, 9, 11):
        c.line(x, 11, x, 14, "glass", 1, z=5)                        # VJ grooves on the doors
    c.line(7.5, 9, 7.5, 15, "glass", 0, z=5)
    c.line(3, 10.5, 12, 10.5, "glass", 1, z=5)                       # the drawers
    c.put(6, 12, "porcelain", 4, z=6)                                # china knobs
    c.put(9, 12, "porcelain", 4, z=6)
    _box(c, 2, 8, 13, 9, 1.5, "hinoki", 2)                           # the bench top
    _box(c, 3.5, 1.5, 11.5, 8, 1, "glass", 3, front="feather")       # the hutch with its white back
    for (x, m) in ((5, "sakura"), (7.5, "musk"), (10, "ice")):
        c.ellipse(x, 3.3, 1.1, 1.1, m, 6, dome=0.3)                  # plates on the rail
    c.line(4, 5, 11, 5, "feather", 1, z=6)                           # a shelf
    for (x, m) in ((5, "topaz"), (7, "grape"), (9, "corn")):
        c.rect(x - 0.5, 5.5, x + 0.8, 7.5, m, 6, step=3)             # jars
    c.line(7.5, 1.5, 7.5, 8, "glass", 2, z=8)                        # the glass doors' frames
    c.line(3.5, 1.5, 3.5, 8, "glass", 2, z=8)
    c.line(11.5, 1.5, 11.5, 8, "glass", 2, z=8)
    c.put(5, 6, "ice", 5, z=9)                                       # a glint on the glass
    c.put(10, 3, "ice", 5, z=9)
    _box(c, 2.5, 0.5, 12.5, 1.5, 1, "hinoki", 9)                     # the cornice
    return c.render()


@icon("canopy_bed")
def canopy_bed():
    c = Canvas()
    # the bed: a timber frame, a pink coverlet over a white mattress, pillows at the back
    c.poly([(1, 10), (4, 7), (15, 7), (12, 10)], "sakura", 2, normal=UP)
    c.rect(1, 10, 12, 12.5, "sakura", 3, normal=FRONT)
    c.rect(1, 12.5, 12, 14, "hinoki", 3, normal=FRONT)               # the foot board
    c.poly([(12, 10), (15, 7), (15, 11), (12, 14)], "hinoki", 3, normal=SIDE)
    c.rect(4, 8.2, 12, 9, "ice", 4, step=3)                          # the throw over the foot
    c.ellipse(7, 7, 1.8, 0.8, "feather", 5, dome=0.5)                # pillows
    c.ellipse(11, 7, 1.8, 0.8, "feather", 5, dome=0.5)
    # four posts and the canopy, the net gathered and tied at the posts
    for (x, y0, y1, z) in ((1, 1, 15, 8), (12, 3, 15, 8), (4, 0, 8, 1), (15, 0, 11, 1)):
        c.line(x, y0, x, y1, "feather", 3, z=z)
        c.put(x, (y0 + y1) // 2, "sakura", 4, z=z + 1)               # the ribbon
    c.line(1, 1, 12, 1, "feather", 4, z=9)                           # the canopy frame with the valance
    c.line(1, 2, 12, 2, "feather", 3, z=9)
    c.line(4, 0, 15, 0, "feather", 4, z=2)
    c.line(12, 1, 15, 0, "feather", 3, z=9)
    for x in range(2, 12, 2):
        c.put(x, 3, "feather", 2, z=9)                               # its scallops
    return c.render()


@icon("rattan_pendant")
def rattan_pendant():
    c = Canvas()
    c.rect(6, 0, 10, 1, "feather", 3, normal=FRONT)                  # the ceiling rose
    c.line(8, 1, 8, 4, "cream", 3, z=2)                              # the cord
    c.ellipse(8, 11, 5.6, 6.4, "straw", 3, dome=0.7)                 # the woven bell
    c.erase([(x, y) for x in range(16) for y in range(11, 16)])
    for (x, y) in c.where("straw"):
        if (x + y) % 3 == 0:
            c.put(x, y, "wood", 1, z=5)                              # dark strands on the diagonal
        elif (x - y) % 3 == 0:
            c.put(x, y, "straw", 4, z=5)                             # light strands crossing them
    c.rect(2, 10.5, 14, 11.5, "straw", 6, normal=FRONT)              # the wrapped rim
    c.ellipse(8, 11.8, 4.6, 0.9, "glow_amber", 7, dome=0, gloss=0)   # the glow inside
    c.ellipse(8, 13, 1.4, 1.5, "lamp", 8, dome=0.4)                  # the bulb
    c.put(8, 13, "lamp", 3, z=9)
    return c.render()


@icon("bamboo_shelf")
def bamboo_shelf():
    c = Canvas()
    for x in (2, 13):
        c.rect(x, 0, x + 1.5, 16, "straw", 3, normal=FRONT)          # bamboo posts
        for y in (3, 8, 13):
            c.put(x, y, "straw", 1, z=3)                             # their nodes
    c.rect(3.5, 0.5, 13, 15.5, "straw", 1, normal=FRONT)             # the back, in shade
    for y in (5, 10, 15):
        c.rect(2, y, 14.5, y + 1, "straw", z=2, normal=UP)        # the slatted shelves
    c.rect(4, 11.5, 8, 15, "burlap", z=3, normal=FRONT)           # a seagrass basket
    c.line(4, 12, 8, 12, "burlap", 1, z=4)
    for k, m in enumerate(("ice", "sakura", "musk", "cream", "denim")):
        c.rect(7 + k, 6.5, 8 + k, 10, m, 3, normal=FRONT)       # books
    c.rect(9, 12.5, 12, 15, "sakura", z=3, normal=UP)             # a stack lying flat
    c.rect(9, 13.5, 12, 14, "feather", z=4, normal=FRONT)
    c.rect(4, 2.5, 7, 5, "musk", z=3, normal=FRONT)               # the pothos in its pot
    c.ellipse(5.5, 2, 2.5, 1.5, "sprout", 5, dome=0.6)
    for (x, y) in ((4, 6), (3, 8), (4, 9), (7, 6)):
        c.put(x, y, "sprout", 3, z=6)                                # trailing down
    c.rect(10, 3, 12, 5, "feather", z=3, normal=FRONT)            # a fern
    c.ellipse(11, 2.3, 1.8, 1.2, "leaf", 5, dome=0.5)
    return c.render()


@icon("rattan_armchair")
def rattan_armchair():
    c = Canvas()
    c.ellipse(8, 8, 7.6, 8, "straw", 1, dome=0.1, gloss=0)           # the fan back
    c.erase([(x, y) for x in range(16) for y in range(9, 16)])
    for a in range(-4, 5):                                           # its cane spokes
        ang = a * math.pi / 9
        for k in range(4, 15):
            r = k * 0.5
            x, y = round(7.5 + r * math.sin(ang) * 1.05), round(9 - r * math.cos(ang))
            if (x, y) in c.px:
                c.put(x, y, "straw", 4, z=5)
    for (x, y) in c.where("straw"):
        r = math.hypot((x + 0.5 - 8) / 7.6, (y + 0.5 - 8) / 8)
        if r > 0.86 or 0.5 < r < 0.6:
            c.put(x, y, "straw", 3, z=6)                             # the rolled rim and a ring
    c.rect(5.5, 5.5, 10.5, 9, "sakura", 7, normal=FRONT)             # the pink back cushion
    c.rect(2, 8, 4, 11.5, "straw", 8, normal=FRONT)                  # the arms
    c.rect(12, 8, 14, 11.5, "straw", 8, normal=FRONT)
    c.ellipse(8, 10, 4.6, 1.6, "musk", 9, dome=0.5)                  # the mint seat cushion
    c.poly([(3.5, 11.5), (12.5, 11.5), (9.5, 13.2), (6.5, 13.2)], "straw", 4, normal=FRONT)    # the hourglass base
    c.poly([(6.5, 13), (9.5, 13), (12, 15.5), (4, 15.5)], "straw", 4, normal=FRONT)
    for y in (12, 14):
        for x in range(4, 12):
            if (x, y) in c.px and x % 2:
                c.put(x, y, "straw", 2, z=5)
    return c.render()


@icon("timber_table")
def timber_table():
    c = Canvas()
    for (x, y1) in ((1, 15), (12, 15), (4, 12.5), (14, 12.5)):
        c.rect(x, 9, x + 1, y1, "hinoki", 1, normal=FRONT)           # turned legs
    c.poly([(0, 10), (3, 7), (16, 7), (13, 10)], "hinoki", 0, normal=UP)    # the top
    c.rect(0, 10, 13, 11, "hinoki", 1, normal=FRONT)
    c.poly([(13, 10), (16, 7), (16, 8), (13, 11)], "hinoki", 1, normal=SIDE)
    c.poly([(3.5, 9), (5, 7.7), (12.5, 7.7), (11, 9)], "cream", 3, normal=UP)    # the runner
    c.ellipse(8, 7.5, 3, 1.2, "feather", 6, dome=0.3)                # the bowl
    c.put(6, 6, "salmon", 4, z=7)                                    # mangoes
    c.put(10, 6, "topaz", 4, z=7)
    c.rect(7, 2.5, 9.5, 6.5, "corn", 7, normal=FRONT)                # the pineapple
    for (x, y) in ((7, 3), (8, 4), (7, 5), (9, 3), (9, 5)):
        c.put(x, y, "onion", 2, z=8)
    for (x0, y0, x1, y1) in ((8, 2, 8, 0), (8, 2, 6, 0), (8, 2, 10, 0)):
        c.line(x0, y0, x1, y1, "leaf_dark", 3, z=8)                  # its crown
    c.rect(12, 4, 13.5, 8, "glass", 6, step=4)                       # a carafe of water
    c.rect(12, 6, 13.5, 8, "water", 7, step=3)
    c.rect(2.5, 6, 3.5, 8, "ice", 6, step=4)                         # a little vase of frangipani
    c.put(3, 5, "feather", 5, z=7)
    c.put(2, 4, "feather", 5, z=7)
    c.put(3, 4, "corn", 4, z=8)
    return c.render()


@icon("daybed")
def daybed():
    c = Canvas()
    c.rect(1, 4, 15, 9, "straw", 2, normal=FRONT)                    # the cane back
    for x in range(2, 15, 2):
        for y in range(5, 9, 2):
            c.put(x, y, "straw", 0, z=3)                             # the webbing's holes
    c.rect(1, 3, 15, 4, "straw", 4, normal=UP)                  # its top rail
    c.ellipse(4, 8, 2.2, 1.8, "feather", 5, dome=0.6)                # cushions: palm print, blue, pink
    c.put(3, 8, "leaf", 3, z=6)
    c.put(5, 7, "leaf", 3, z=6)
    c.ellipse(8, 8, 2.2, 1.8, "ice", 5, dome=0.6)
    c.ellipse(12, 8, 2.2, 1.8, "sakura", 5, dome=0.6)
    c.rect(1, 9.5, 15, 11, "feather", 7, normal=UP)                  # the mattress
    for x in range(2, 15, 2):
        c.put(x, 11, "ice", 3, z=8)                                  # its ticking stripe
        c.put(x, 12, "ice", 3, z=8)
    c.rect(1, 11, 15, 12.5, "feather", 7, step=3)
    c.rect(10, 9.5, 13, 12.5, "musk", 9, normal=FRONT)               # the folded throw
    c.rect(0, 6, 1.5, 13.5, "straw", 10, normal=FRONT)               # the rolled ends
    c.rect(14.5, 6, 16, 13.5, "straw", 10, normal=FRONT)
    c.rect(0, 12.5, 16, 13.5, "straw", 10, normal=FRONT)             # the front rail and its loop skirt
    for x in range(1, 15, 2):
        c.put(x, 14, "straw", 3, z=10)
    c.rect(0.5, 13.5, 1.5, 16, "straw", 10, normal=FRONT)            # legs
    c.rect(14.5, 13.5, 15.5, 16, "straw", 10, normal=FRONT)
    return c.render()


@icon("palm_leaf_rug")
def palm_leaf_rug():
    c = Canvas()
    c.poly([(0, 9), (7, 3), (16, 7), (9, 14)], "musk", 2, normal=UP)              # the border
    c.poly([(1.5, 9), (7.2, 4.2), (14.5, 7.3), (8.8, 12.6)], "cream", 3, normal=UP)
    # two big torn leaves, a smaller one, a frangipani
    for (x0, y0, x1, y1, m) in ((3, 9, 9, 6, "leaf"), (13, 7.5, 8, 10.5, "musk"), (6, 5, 9, 9, "sprout")):
        n = 8
        for k in range(n + 1):
            t = k / n
            x, y = x0 + (x1 - x0) * t, y0 + (y1 - y0) * t
            w = 1.6 * math.sin(math.pi * t)
            for s in (-1, 0, 1):
                c.put(round(x + s * w * 0.5), round(y - s * w * 0.6), m, 3 if s >= 0 else 2, z=5)
        c.line(x0, y0, x1, y1, m, 4, z=6)
    c.put(11, 5, "feather", 5, z=7)
    c.put(10, 5, "feather", 4, z=7)
    c.put(11, 4, "corn", 4, z=8)
    for (x, y) in ((0, 10), (1, 11), (3, 12), (5, 13), (7, 14)):
        c.put(x, y, "cream", 4, z=1)                                 # the fringe
    for (x, y) in ((8, 2), (10, 3), (12, 4), (14, 5), (16, 6)):
        c.put(x, y, "cream", 4, z=1)
    return c.render()


@icon("pedestal_fan")
def pedestal_fan():
    c = Canvas()
    c.ellipse(8, 14.5, 4.5, 1.3, "car_white", 2, dome=0.4)           # the round base
    for (x, m) in ((6, "musk"), (7, "ice"), (8, "sakura")):
        c.put(x, 15, m, 4, z=3)                                      # its buttons
    c.rect(7.3, 9, 8.7, 14.5, "car_white", 2, normal=FRONT)          # the stem
    c.rect(7.6, 7, 8.4, 9, "blade", 3, normal=FRONT)                 # the chrome extension
    c.ellipse(8, 5.5, 5.8, 5.4, "car_white", 1, dome=0.2, gloss=0)   # the cage's rim
    c.ellipse(8, 5.5, 4.7, 4.3, "iron", 3, dome=0, gloss=0)          # dark behind the blades
    for k in range(3):                                               # three celadon blades
        a0 = k * 2 * math.pi / 3 - 0.9
        pts = [(8 + 0.8 * math.cos(a0 + 0.9), 5.5 + 0.8 * math.sin(a0 + 0.9))]
        for t in (-0.25, 0.35, 0.75):
            pts.append((8 + 4.4 * math.cos(a0 + t), 5.5 + 4.1 * math.sin(a0 + t)))
        c.poly(pts, "celadon", 5, normal=(math.cos(a0) * 0.5, math.sin(a0) * 0.5, 0.8), lo=1, hi=3)
    for x in range(3, 14):
        c.put(x, 5, "car_white", 2, z=7)                             # the grille's spokes
    for y in range(1, 11):
        c.put(8, y, "car_white", 2, z=7)
    c.ellipse(8, 5.5, 1.3, 1.3, "car_white", 8, dome=0.4)            # the badge
    c.put(8, 5, "musk", 3, z=9)
    return c.render()


@icon("monstera_pot")
def monstera_pot():
    c = Canvas()
    c.cyl(4, 10, 12, 15.5, "burlap", 3, rounded=0.4)                 # the seagrass basket
    for y in (11, 13, 15):
        c.line(4, y, 11, y, "burlap", 2, z=4)
    c.rect(3.5, 9.5, 12.5, 10.5, "burlap", 5, normal=FRONT)          # its rim
    c.put(3, 12, "burlap", 1, z=5)                                   # rope handles
    c.put(12, 12, "burlap", 1, z=5)
    # three split leaves on their stems
    for (cx, cy, rx, ry, z) in ((4.5, 4.5, 3.4, 3.2, 6), (11.5, 4, 3.4, 3.4, 7), (8, 6.5, 3, 2.8, 8)):
        c.ellipse(cx, cy, rx, ry, "leaf_dark", z, dome=0.4)
    c.erase([(2, 3), (3, 6), (13, 2), (14, 5), (6, 7), (10, 7), (1, 5), (15, 4)])    # the splits
    for (x, y) in ((4, 3), (12, 3), (7, 6), (9, 6)):
        c.put(x, y, "sprout", 3, z=9)                                # the midribs
    c.line(8, 9, 8, 8, "leaf", 3, z=9)
    return c.render()
