"""
Inventory icons (16x16) of the Brisbane furniture, 뒷마당: textures/<id>_icon.png in the core pack, drawn like
furniture_icons_retro_yard.py (the shared pixelart Canvas and palette materials, light from the top left, outline
in the darkest step, each piece seen about the way its 3D model is). No logos or lettering.
"""

from furniture_icons import FRONT, SIDE, UP, _diamond
from stsv_assets.pixelart import Canvas

ICONS = {}


def icon(pid):
    def deco(fn):
        ICONS[pid] = fn
        return fn
    return deco


@icon("hills_hoist")
def hills_hoist():
    c = Canvas()
    c.rect(7.5, 5, 8.5, 15.5, "steel", 0, normal=FRONT, lo=3, hi=5)     # the mast
    c.rect(6.5, 10, 9.5, 11.5, "steel", 1, normal=FRONT)                # the winder and its crank
    c.put(10, 11, "rubber", 2, z=2)
    c.rect(6, 15, 10, 16, "stone", 0, normal=FRONT)
    # the square of lines seen from above at 3/4 (a wide diamond), the arms from the mast to its corners
    for k, (w, h) in enumerate(((7.5, 3.2), (4.5, 1.9))):
        pts = [(8 - w, 4), (8, 4 - h), (8 + w, 4), (8, 4 + h), (8 - w, 4)]
        for (p, q) in zip(pts, pts[1:]):
            c.line(p[0], p[1], q[0], q[1], "steel", 4 - k, z=2 + k)
    for (x, y) in ((0.5, 4), (15.5, 4), (8, 0.8), (8, 7.2)):
        c.line(8, 5, x, y, "steel", 3, z=4)
    # the washing hung from the front lines: a white sheet at the left, a pink shirt and a yellow towel at the right
    c.poly([(1, 4.5), (5.5, 6.3), (5.5, 12), (1, 10.2)], "porcelain", 5, normal=FRONT, lo=3, hi=4)
    c.poly([(9.5, 6.8), (12.5, 5.6), (12.5, 9.6), (9.5, 10.8)], "sakura", 6, normal=FRONT, lo=2, hi=4)
    c.put(13, 6, "sakura", 3, z=6)
    c.put(9, 7, "sakura", 3, z=6)
    c.poly([(13, 5.4), (15, 4.6), (15, 8.6), (13, 9.4)], "petal_yellow", 5, normal=FRONT, lo=2, hi=3)
    c.line(13, 7, 15, 6, "salmon", 3, z=6)
    for (x, y) in ((2, 5), (5, 6), (10, 7), (12, 6), (14, 5)):
        c.put(x, y, "ice", 4, z=7)
    return c.render()


@icon("kettle_bbq")
def kettle_bbq():
    c = Canvas()
    # the legs and the ash catcher
    c.line(3, 11, 2, 15, "steel", 4, z=0)
    c.line(10, 11, 11, 15, "steel", 4, z=0)
    c.line(6, 12, 6, 15, "steel", 3, z=0)
    c.ellipse(6.5, 13.5, 3, 0.8, "steel", 1, dome=0.2, gloss=0)
    # the round black bowl: its lower half, the charcoal glowing in its mouth, sausages on the grate
    c.ellipse(6.5, 7.5, 6, 5, "rubber", 1, gloss=0.85, dome=0.9)
    c.erase([p for p in c.where("rubber") if p[1] < 7])
    c.ellipse(6.5, 7, 6, 2, "rubber", 2, dome=0.1, gloss=0)
    c.ellipse(6.5, 7, 5, 1.4, "fire", 3, dome=0.2, gloss=0)
    for (x, y) in ((3, 7), (7, 7), (9, 6)):
        c.put(x, y, "fire", 5, z=4)
    c.line(3, 6, 5, 5, "clay", 2, z=5)
    c.line(6, 6, 8, 5, "clay", 2, z=5)
    c.line(8, 8, 10, 7, "clay", 1, z=5)
    # the lid hung on the side, its handle out
    c.ellipse(13, 7, 2.6, 4.6, "rubber", 6, gloss=0.85, dome=0.9)
    c.rect(14.5, 5.5, 15.5, 8.5, "steel", 7, normal=FRONT)
    return c.render()


@icon("esky")
def esky():
    c = Canvas()
    # the blue body seen at 3/4, the white lid on top
    a, b, cc, d = (1, 6), (8, 3.5), (15, 6), (8, 8.5)
    c.poly([a, d, (8, 15), (1, 12.5)], "sapphire", 0, normal=(-0.3, 0.2, 1), lo=2, hi=3)
    c.poly([d, cc, (15, 12.5), (8, 15)], "sapphire", 0, normal=SIDE, lo=1, hi=3)
    c.poly([(1, 5), (8, 2.5), (15, 5), (8, 7.5), (8, 9), (1, 6.5)], "porcelain", 1, normal=(-0.3, 0.2, 1), lo=3, hi=4)
    c.poly([(8, 7.5), (15, 5), (15, 6.5), (8, 9)], "porcelain", 2, normal=SIDE, lo=2, hi=3)
    c.poly([(1.5, 5), (8, 2.7), (14.5, 5), (8, 7.3)], "porcelain", 3, normal=UP)
    c.put(5, 4, "porcelain", 2, z=4)                       # the drink holders
    c.put(11, 4, "porcelain", 2, z=4)
    c.rect(4, 10, 5, 11, "porcelain", 4, step=4)          # the latch
    c.line(12, 10, 14, 9, "porcelain", 4, z=4)            # the handle
    return c.render()


@icon("picnic_table")
def picnic_table():
    c = Canvas()
    # the bench behind peeping over the table, the A legs, the bench in front
    c.rect(1, 4, 15, 5, "hinoki", 0, normal=UP)
    for x in (3, 13):
        c.line(x, 9, x - 2, 15, "hinoki", 1, z=1)
        c.line(x, 9, x + 1, 15, "hinoki", 1, z=1)
    c.rect(1, 6, 15, 7.5, "hinoki", 2, normal=UP)                    # the top
    c.rect(1, 7.5, 15, 9, "hinoki", 2, normal=FRONT)
    c.line(1, 6, 14, 6, "hinoki", 4, z=3)
    c.rect(0, 11.5, 16, 12.5, "hinoki", 4, normal=UP)                # the front bench
    c.rect(0, 12.5, 16, 13.5, "hinoki", 4, normal=FRONT)
    # a plate of sausages in bread, the sauce bottle, the lemonade jug
    c.rect(3, 5.5, 6, 6.5, "porcelain", 5, step=4)
    c.line(3, 5, 5, 5, "clay", 2, z=6)
    c.rect(8, 2.5, 9, 6, "tomato", 5, normal=FRONT)
    c.put(8, 2, "porcelain", 4, z=6)
    c.rect(10.5, 3, 12.5, 6.5, "petal_yellow", 5, normal=FRONT, lo=2, hi=3)
    c.rect(10.5, 2.5, 12.5, 3.5, "porcelain", 6, step=4)
    c.put(13, 4, "porcelain", 3, z=6)
    return c.render()


@icon("sun_lounger")
def sun_lounger():
    c = Canvas()
    # the umbrella: yellow and white panels, the pole down behind the lounger
    c.rect(7.5, 3, 8.5, 12, "hinoki", 0, normal=FRONT)
    c.poly([(0.5, 6), (8, 0.5), (15.5, 6)], "petal_yellow", 1, normal=(0, -0.5, 0.8), lo=2, hi=4)
    for (x0, x1) in ((3, 5.5), (10.5, 13)):
        c.poly([(x0 + 1.2, 3.8), (x1, 3.8) if x0 < 8 else (x1 - 1.2, 3.8), (x1, 6), (x0, 6)], "porcelain", 2, normal=(0, -0.5, 0.8), lo=3, hi=4)
    c.rect(0.5, 6, 15.5, 7, "petal_yellow", 3, normal=FRONT)
    c.put(8, 0, "hinoki", 3, z=4)
    # the white lounger, its aqua pad, the backrest up at the left
    c.poly([(1, 12), (11, 9.5), (14.5, 10.5), (4.5, 13)], "ice", 4, normal=UP, lo=3, hi=4)
    c.poly([(1, 12), (4.5, 13), (4.5, 14), (1, 13)], "porcelain", 4, normal=FRONT)
    c.poly([(4.5, 13), (14.5, 10.5), (14.5, 11.5), (4.5, 14)], "porcelain", 4, normal=SIDE)
    c.poly([(0.5, 12), (2, 8), (4, 8.5), (3, 12.5)], "ice", 5, normal=(-0.4, -0.2, 1), lo=3, hi=4)
    c.line(6, 12, 12, 10.5, "porcelain", 4, z=6)
    c.rect(2, 14, 3, 15.5, "porcelain", 3, normal=FRONT)
    c.rect(13, 11.5, 14, 13.5, "porcelain", 3, normal=FRONT)
    c.rect(9, 11, 11.5, 12, "sakura", 6, step=3)          # the towel
    return c.render()


@icon("surfboard_rack")
def surfboard_rack():
    c = Canvas()
    c.rect(0.5, 4, 1.5, 15.5, "hinoki", 0, normal=FRONT)
    c.rect(14.5, 4, 15.5, 15.5, "hinoki", 0, normal=FRONT)
    c.rect(0.5, 4, 15.5, 5, "hinoki", 0, normal=FRONT)
    # three boards standing on their tails: white fish, coral shortboard, aqua longboard
    c.ellipse(4, 9.5, 2.2, 5.5, "porcelain", 1, dome=0.6, gloss=0.5)
    c.line(4, 5, 4, 14, "water", 3, z=2)
    c.ellipse(8, 9.5, 2, 5.5, "salmon", 2, dome=0.6, gloss=0.5)
    c.put(8, 3, "salmon", 3, z=2)
    c.line(8, 5, 8, 14, "petal_yellow", 3, z=3)
    c.ellipse(12, 8, 2.3, 7.3, "ice", 3, dome=0.6, gloss=0.5)
    c.line(12, 2, 12, 14, "porcelain", 4, z=4)
    c.rect(0.5, 14, 15.5, 16, "hinoki", 5, normal=FRONT, lo=1, hi=3)
    return c.render()


@icon("plastic_chair")
def plastic_chair():
    c = Canvas()
    c.rect(4, 0.5, 12, 8, "porcelain", 0, normal=(0, -0.2, 1), lo=2, hi=4)     # the back
    for y in (3, 5):
        c.rect(5, y, 11, y + 1, "rubber", 1, step=1)                          # its slots
    c.poly([(3, 8), (12, 8), (14, 10.5), (5, 10.5)], "porcelain", 2, normal=UP)   # the seat
    c.rect(5, 10.5, 14, 11.5, "porcelain", 3, normal=FRONT)
    c.rect(2.5, 6, 4, 7, "porcelain", 3, normal=UP)                          # the arms
    c.rect(12, 6.5, 14, 7.5, "porcelain", 3, normal=UP)
    c.line(3, 7, 4, 9, "porcelain", 3, z=3)
    c.line(13.5, 7.5, 14, 10, "porcelain", 3, z=3)
    # the legs, flaring out
    c.line(5, 11, 4, 15, "porcelain", 3, z=1)
    c.line(13, 11, 14, 15, "porcelain", 3, z=1)
    c.line(4, 9, 3, 13, "porcelain", 1, z=0)
    c.line(11, 9, 12, 13, "porcelain", 1, z=0)
    return c.render()


@icon("rainwater_tank")
def rainwater_tank():
    c = Canvas()
    c.rect(2, 13.5, 14, 16, "hinoki", 0, normal=FRONT)               # the stand
    c.cyl(3, 2.5, 13, 14, "steel", 1, gloss=0.9)                       # the tank
    for y in range(4, 14, 2):
        c.tone([(x, y) for x in range(3, 13)], -1)                    # the corrugations
    c.ellipse(8, 2.5, 5, 1.6, "steel", 2, dome=0.3, gloss=0.5)
    c.ellipse(8, 2, 2, 0.7, "steel", 3, dome=0.1, gloss=0)
    c.rect(7, 2, 9, 3, "rubber", 4, step=2)                           # the strainer
    c.rect(7, 11, 9, 12.5, "brass", 4, normal=FRONT)                   # the tap
    c.put(7, 11, "tomato", 3, z=5)
    c.put(8, 11, "tomato", 3, z=5)
    c.put(8, 13, "water", 4, z=5)
    c.rect(13, 5, 14, 11, "porcelain", 5, normal=FRONT)                # the overflow
    return c.render()


@icon("post_letterbox")
def post_letterbox():
    c = Canvas()
    c.rect(7, 10, 9, 15.5, "hinoki", 0, normal=FRONT, lo=2, hi=4)     # the post
    # the little Queenslander: white weatherboards, a pale green gable roof
    c.rect(2.5, 5.5, 13.5, 10.5, "porcelain", 1, normal=FRONT, lo=3, hi=4)
    for y in (7, 9):
        c.tone([(x, y) for x in range(3, 13)], -1)
    c.rect(2, 10, 14, 11, "hinoki", 2, normal=FRONT)
    c.poly([(0.5, 6), (8, 0.5), (15.5, 6)], "sign_green", 3, normal=(0, -0.6, 0.8), lo=3, hi=5)
    c.poly([(4, 5.5), (8, 2.5), (12, 5.5)], "porcelain", 4, normal=FRONT, lo=3, hi=4)
    c.rect(5, 7, 11, 8, "rubber", 5, step=1)                            # the slot
    c.rect(6, 7.5, 9, 8.5, "cream", 6, step=4)                          # a letter half posted
    for (x, y, k) in ((4, 15, 2), (5, 14, 3), (11, 15, 2), (12, 14, 3)):
        c.put(x, y, "leaf", k, z=3)
    return c.render()


@icon("frangipani_tree")
def frangipani_tree():
    c = Canvas()
    # the grey candelabra branches
    c.rect(7, 10, 9, 15.5, "millstone", 0, normal=FRONT, lo=2, hi=4)
    c.line(7, 10, 3, 6, "millstone", 3, z=1)
    c.line(9, 10, 13, 6, "millstone", 2, z=1)
    c.line(8, 10, 8, 5, "millstone", 3, z=1)
    c.rect(2, 15, 14, 16, "soil", 0, normal=FRONT)
    # the leaf rosettes and the white flowers with yellow hearts on top
    for (x, y) in ((3, 5.5), (13, 5.5), (8, 4)):
        c.ellipse(x, y, 3.2, 1.6, "leaf", 2, dome=0.5, gloss=0)
    for (x, y) in ((2, 4), (4, 4), (3, 5), (12, 4), (14, 4), (13, 5), (7, 2), (9, 2), (8, 3), (6, 3), (10, 3)):
        c.put(x, y, "porcelain", 4, z=5)
    for (x, y) in ((3, 4), (13, 4), (8, 2), (10, 4)):
        c.put(x, y, "corn", 4, z=6)
    return c.render()
