"""
Inventory icons (16x16) of the Brisbane furniture, 베란다: textures/<id>_icon.png in the core pack, drawn like
furniture_icons.py (the shared pixelart Canvas and palette materials, light from the top left, outline in the
darkest step, each piece seen about the way its 3D model is).
"""

from furniture_icons import FRONT, SIDE, UP, _diamond
from stsv_assets.pixelart import Canvas

ICONS = {}


def icon(pid):
    def deco(fn):
        ICONS[pid] = fn
        return fn
    return deco


@icon("cane_rocker")
def cane_rocker():
    c = Canvas()
    # the rockers: two curved runners along the bottom
    c.line(1, 13, 3, 14, "hinoki", 1, z=1)
    c.line(4, 15, 12, 15, "hinoki", 1, z=1)
    c.line(13, 14, 15, 13, "hinoki", 1, z=1)
    # the back: two posts leaning back, the woven cane between them
    c.poly([(4, 1), (12, 1), (11, 8), (5, 8)], "straw", 2, normal=FRONT)
    for y in range(2, 8):
        for x in range(5, 12):
            if x % 2 == 1 and y % 2 == 0:
                c.put(x, y, "straw", 0, z=3)
    c.line(4, 1, 5, 9, "hinoki", 3, z=4)
    c.line(12, 1, 11, 9, "hinoki", 3, z=4)
    c.rect(3.5, 0.5, 12.5, 1.5, "hinoki", 5, normal=FRONT)
    # the seat with its pink cushion, the legs, the arms
    c.poly([(3, 9), (13, 9), (14, 11), (2, 11)], "sakura", 5, normal=UP)
    c.rect(2, 11, 14, 12, "hinoki", 5, normal=FRONT)
    for x in (2.5, 12.5):
        c.rect(x, 12, x + 1, 15, "hinoki", 4, normal=FRONT)
        c.rect(x - 0.5, 7, x + 1.5, 8, "hinoki", 6, normal=FRONT)
        c.rect(x, 8, x + 1, 11, "hinoki", 6, normal=FRONT)
    return c.render()


@icon("rattan_loveseat")
def rattan_loveseat():
    c = Canvas()
    # the woven body, the back behind
    c.rect(1.5, 3, 14.5, 9, "straw", 0, normal=FRONT, lo=2, hi=3)
    c.rect(0.5, 9, 15.5, 14, "straw", 1, normal=FRONT, lo=2, hi=3)
    for y in range(4, 14):
        for x in range(1, 15):
            if (x + 2 * (y % 2)) % 4 == 3:
                c.tone([(x, y)], -1)
    c.rect(1, 14, 2.5, 15.5, "straw", 1, normal=FRONT)
    c.rect(13.5, 14, 15, 15.5, "straw", 1, normal=FRONT)
    c.rect(1, 2, 15, 3.5, "straw", 3, normal=UP)              # the rolled top
    # the cream cushions with a green leaf each, the rolled arms in front
    for (x0, x1) in ((2.5, 7.75), (8.25, 13.5)):
        c.rect(x0, 4, x1, 9, "cream", 4, normal=FRONT, lo=3, hi=4)
        c.rect(x0 - 0.5, 9, x1 + 0.5, 11.5, "cream", 5, normal=UP)
        c.line(x0 - 0.5, 11, x1 + 0.5, 11, "salmon", 2, z=6)      # the coral piping
    for (x, y) in ((4, 5), (6, 5), (5, 6), (4, 7), (6, 7)):     # a hibiscus on the left back cushion
        c.put(x, y, "salmon", 3, z=6)
    c.put(5, 6, "ruby", 1, z=7)
    for (x, y) in ((9, 8), (10, 7), (11, 6), (12, 5)):            # a palm leaf on the right one
        c.put(x, y, "leaf_dark", 1, z=6)
    for (x, y) in ((10, 6), (11, 5), (9, 7)):
        c.put(x, y, "leaf_dark", 3, z=6)
    for (x, y) in ((11, 7), (12, 6), (10, 8)):
        c.put(x, y, "leaf_dark", 2, z=6)
    c.rect(0, 7, 2.5, 14, "straw", 7, normal=FRONT, lo=2, hi=4)
    c.rect(13.5, 7, 16, 14, "straw", 7, normal=FRONT, lo=2, hi=4)
    c.rect(0, 6.5, 2.5, 8, "straw", 8, normal=UP)
    c.rect(13.5, 6.5, 16, 8, "straw", 8, normal=UP)
    return c.render()


@icon("ceiling_fan")
def ceiling_fan():
    c = Canvas()
    # seen from a little below: the canopy and downrod, the white motor with its brass band, the long blades
    # out to both sides (the cane panel in each), the glowing glass bowl underneath with its pull chain
    c.rect(5.5, 1, 10.5, 2.5, "snow", 1, normal=FRONT)
    c.rect(7.5, 2.5, 8.5, 5, "snow", 1, normal=FRONT)
    c.poly([(0.5, 8.5), (6, 7), (6, 9), (0.5, 10)], "hinoki", 2, normal=(-0.2, 0.7, 0.7))
    c.poly([(15.5, 8.5), (10, 7), (10, 9), (15.5, 10)], "hinoki", 2, normal=(0.2, 0.7, 0.7))
    for x in (2, 3, 4):
        c.put(x, 9, "straw", 4 if x % 2 else 2, z=4)
        c.put(15 - x, 9, "straw", 4 if x % 2 else 2, z=4)
    c.ellipse(8, 7, 3.8, 2.6, "snow", 5, dome=0.7, gloss=0.8)
    c.rect(4.5, 8, 11.5, 8.75, "brass", 6, normal=FRONT)
    c.ellipse(8, 10.6, 2.6, 1.9, "pearl", 7, dome=0.4, gloss=0.3)
    c.put(8, 11, "glow_amber", 3, z=8)
    c.put(7, 11, "glow_amber", 3, z=8)
    c.put(8, 12, "glow_amber", 2, z=8)
    c.line(10.5, 10, 10.5, 12, "brass", 2, z=6)
    return c.render()


@icon("lattice_screen")
def lattice_screen():
    c = Canvas()
    for x in (2, 12.5):
        c.rect(x, 0.5, x + 1.5, 14.5, "snow", 2, normal=FRONT, lo=2, hi=4)
        c.rect(x - 1, 14, x + 2.5, 15.5, "snow", 2, normal=FRONT)
    c.rect(3.5, 1, 12.5, 4, "snow", 1, normal=FRONT)        # the top rail and the fretwork band with its slots
    for x in (5, 7, 9, 11):
        c.put(x, 2, "rubber", 1, z=3)
    c.rect(3.5, 3.5, 12.5, 4.5, "snow", 3, normal=FRONT)
    c.rect(3.5, 12.5, 12.5, 13.5, "snow", 3, normal=FRONT)
    # the diagonal lattice: laths on the two slants, see-through between them
    for y in range(5, 12):
        for x in range(4, 12):
            if (x + y) % 4 == 0:
                c.put(x, y, "snow", 4, z=2)
            elif (x - y) % 4 == 0:
                c.put(x, y, "snow", 3, z=2)
    # the jasmine climbing it
    for (x, y) in ((5, 11), (6, 10), (6, 9), (7, 8), (8, 7), (8, 6), (9, 5)):
        c.put(x, y, "leaf_dark", 2, z=5)
    for (x, y) in ((7, 10), (5, 8), (9, 7), (7, 5), (10, 6)):
        c.put(x, y, "leaf_dark", 3, z=5)
    for (x, y) in ((6, 7), (9, 8), (8, 4)):
        c.put(x, y, "feather", 3, z=6)
    return c.render()

@icon("veranda_railing")
def veranda_railing():
    c = Canvas()
    c.rect(0, 1, 1.5, 16, "celadon", 1, normal=FRONT, lo=2, hi=3)     # half a sage post at each end
    c.rect(14.5, 1, 16, 16, "celadon", 1, normal=FRONT, lo=2, hi=3)
    c.rect(1.5, 2, 14.5, 4.5, "snow", 2, normal=FRONT, lo=2, hi=4)    # the handrail
    c.rect(1.5, 1.5, 14.5, 2.5, "snow", 5, normal=UP)
    c.rect(1.5, 12, 14.5, 14, "snow", 2, normal=FRONT, lo=2, hi=3)   # the bottom rail, the plinth
    c.rect(1.5, 14, 14.5, 15.5, "snow", 1, normal=FRONT)
    # the lace: two linked rings with a boss in each, ties to the rails, a fleur between, drops under the rail
    lace = []
    for cx in (5, 10):
        lace += [(cx - 1, 6), (cx, 6), (cx + 1, 6), (cx - 2, 7), (cx + 2, 7), (cx - 2, 8), (cx + 2, 8),
                 (cx - 2, 9), (cx + 2, 9), (cx - 1, 10), (cx, 10), (cx + 1, 10), (cx, 8), (cx, 5), (cx, 11)]
    lace += [(7, 5), (8, 5), (7, 11), (8, 11), (2, 8), (13, 8)]
    for (x, y) in lace:
        c.put(x, y, "snow", 4, z=3)
    return c.render()


@icon("veranda_hammock")
def veranda_hammock():
    c = Canvas()
    # the stand: the base on its feet, the arms raking out to the tips
    c.rect(3, 13.5, 13, 14.5, "hinoki", 0, normal=FRONT)
    c.rect(3, 14.5, 5, 15.5, "hinoki", 0, normal=FRONT)
    c.rect(11, 14.5, 13, 15.5, "hinoki", 0, normal=FRONT)
    c.line(4, 13, 1, 3, "hinoki", 3, z=1)
    c.line(12, 13, 15, 3, "hinoki", 3, z=1)
    # the striped cloth sagging between the tips: each column a band, thickest in the middle
    stripes = [("cream", 4), ("bottle_green", 3), ("salmon", 3), ("cream", 4), ("corn", 3)]
    for x in range(2, 15):
        t = (x - 8) / 6.5
        top = round(3.5 + 6 * (1 - t * t))
        n = 2 + round(2.5 * (1 - t * t))
        for k in range(n):
            m, st = stripes[k % len(stripes)]
            c.put(x, top + k, m, st, z=3)
        if x % 2 == 0 and 3 < x < 13:
            c.put(x, top + n, "cream", 2, z=3)                    # the fringe
    c.ellipse(4.5, 6.8, 1.5, 1.0, "sakura", 6, dome=0.6, gloss=0)
    return c.render()

@icon("fern_basket")
def fern_basket():
    c = Canvas()
    # the white iron arch on its feet
    c.rect(1, 3, 2, 15, "snow", 0, normal=FRONT)
    c.rect(14, 3, 15, 15, "snow", 0, normal=FRONT)
    c.rect(0, 15, 3, 16, "snow", 0, normal=FRONT)
    c.rect(13, 15, 16, 16, "snow", 0, normal=FRONT)
    c.line(2, 2, 4, 1, "snow", 3, z=1)
    c.line(5, 0, 11, 0, "snow", 3, z=1)
    c.line(12, 1, 14, 2, "snow", 3, z=1)
    c.put(8, 1, "snow", 4, z=2)                                # the white ring hook
    c.put(7, 2, "snow", 4, z=2)
    c.put(9, 2, "snow", 4, z=2)
    c.put(8, 3, "snow", 4, z=2)
    c.line(7, 4, 5, 6, "steel", 5, z=1)
    c.line(9, 4, 11, 6, "steel", 5, z=1)
    # the coir basket and the fern spilling over it
    c.ellipse(8, 9.5, 4, 2.6, "burlap", 2, dome=0.6, gloss=0)
    c.erase([p for p in c.where("burlap") if p[1] < 8])
    c.ellipse(8, 6.5, 4.5, 2, "leaf", 4, dome=0.8, gloss=0)
    for (x0, y0, x1, y1) in ((4, 6, 3, 11), (12, 6, 13, 11), (5, 7, 5, 12), (11, 7, 11, 12), (7, 8, 7, 13), (9, 8, 9.5, 12)):
        c.line(x0, y0, x1, y1, "leaf", 2, z=5)
    for (x, y) in ((3, 10), (13, 9), (5, 11), (11, 11), (7, 12), (6, 5), (9, 5), (8, 6)):
        c.put(x, y, "sprout", 3, z=6)
    return c.render()


@icon("louvre_shutter")
def louvre_shutter():
    c = Canvas()
    c.rect(3, 0.5, 13, 15.5, "bottle_green", 1, normal=FRONT, lo=1, hi=2)
    for (y0, y1) in ((1.5, 7.5), (8.5, 14.5)):
        c.rect(4, y0 - 0.5, 12, y1 + 0.5, "bottle_green", 2, normal=FRONT, lo=3, hi=3)   # the bead moulding
        c.rect(4.5, y0, 11.5, y1, "bottle_green", 3, normal=FRONT, lo=1, hi=1)
    for y in list(range(2, 8, 2)) + list(range(9, 15, 2)):     # the louvres, lit along their top edge
        c.rect(4.5, y, 11.5, y + 1, "bottle_green", 4, normal=FRONT, lo=3, hi=3)
    for y in (2, 12):
        c.rect(2, y, 6, y + 1, "iron", 5, normal=FRONT)
        c.rect(2, y - 0.5, 3, y + 1.5, "iron", 5, normal=FRONT)
    c.put(12, 8, "brass", 4, z=6)
    return c.render()


@icon("bougainvillea_pot")
def bougainvillea_pot():
    c = Canvas()
    # the terracotta pot with its rolled rim band
    c.poly([(4.5, 11), (11.5, 11), (10.5, 15.5), (5.5, 15.5)], "terracotta", 0, normal=FRONT, lo=1, hi=3)
    c.rect(3.5, 9.5, 12.5, 11.5, "terracotta", 1, normal=FRONT, lo=3, hi=4)
    c.line(4, 11, 12, 11, "terracotta", 1, z=2)
    # a loose leafy mound, arching canes, small leaves along them, clusters of hot pink bracts, a few spilling
    # over the rim
    c.ellipse(8, 6, 5, 4, "leaf", 1, dome=0.6, gloss=0)
    for pts in (((7, 10), (5, 4), (2, 6), (1, 11)), ((9, 10), (11, 3), (14, 5), (15, 10)), ((8, 10), (8, 1)),
                ((7, 9), (4, 2)), ((9, 9), (12, 2))):
        for a, b in zip(pts, pts[1:]):
            c.line(a[0], a[1], b[0], b[1], "leaf_dark", 2, z=3)
    for (x, y) in ((3, 4), (6, 3), (9, 2), (12, 4), (14, 7), (2, 8), (10, 6), (5, 7), (13, 9), (7, 6)):
        c.put(x, y, "leaf", 3, z=4)
        c.put(x + 1, y, "leaf", 2, z=4)
    for (x, y) in ((4, 2), (7, 1), (11, 1), (13, 3), (2, 5), (15, 7), (1, 9), (6, 5), (10, 4), (14, 11), (1, 12),
                   (8, 4), (12, 7)):
        c.put(x, y, "pink", 2, z=5)
        c.put(x + 1, y, "ruby", 2, z=5)
        c.put(x, y + 1, "ruby", 1, z=5)
    for (x, y) in ((4, 2), (11, 1), (2, 5)):
        c.put(x + 1, y + 1, "cream", 3, z=6)
    return c.render()


@icon("screen_door")
def screen_door():
    c = Canvas()
    c.rect(1.5, 1, 14.5, 16, "snow", 1, normal=FRONT, lo=2, hi=3)    # the white frame
    c.rect(1, 0, 15, 1.5, "snow", 2, normal=FRONT, lo=3, hi=4)
    c.rect(3, 1.5, 13, 16, "celadon", 2, normal=FRONT, lo=2, hi=3)    # the pale sage door
    for (y0, y1) in ((2, 8), (10, 12)):                             # the soft grey fly screen, see-through
        for y in range(y0, y1):
            for x in range(4, 12):
                c.put(x, y, "steel", 2 if (x % 2 and y % 2) else 4, z=2)
    for (x, y) in ((4, 2), (5, 2), (6, 2), (4, 3), (4, 4), (5, 3), (11, 2), (10, 2), (9, 2), (11, 3), (11, 4),
                   (10, 3)):                                      # the sunburst brackets
        c.put(x, y, "snow", 4, z=3)
    for x in range(4, 12):                                        # the spindle band between two rails
        c.put(x, 8, "celadon", 3, z=3)
        c.put(x, 9, "snow", 4 if x % 2 == 0 else 1, z=3)
    c.rect(5, 13, 11, 15, "celadon", 3, normal=FRONT, lo=3, hi=4)    # the raised kick panel
    c.put(11, 10, "brass", 4, z=4)
    c.put(11, 11, "brass", 2, z=4)
    return c.render()
