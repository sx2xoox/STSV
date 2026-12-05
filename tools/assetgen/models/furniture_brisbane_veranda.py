"""
Brisbane furniture, 베란다 (content/stsv/items/furniture_brisbane_veranda.yml): ten pieces of a Queenslander's wide
veranda in Brisbane (white lattice and lace, cane and rattan, a ceiling fan, ferns and bougainvillea), built as baked
models (stsv_assets/bake.py) with the same conventions as models/furniture_retro_yard.py (16 px a block, front =
north (z 0), anchor cell x 0..16 / z 0..16, y 0 its floor; model +x is the viewer's LEFT; every piece centred in its
cells; collision from the model: a cell gets a barrier when the model fills 30% of it, in voxels of 1/4 block, a voxel
counting when the model touches it at all). No logos anywhere.

Hanging and wall pieces: pieces cannot hang below the block they are placed in, but right-clicking the underside of a
ceiling places a piece in the block just below it, so the ceiling fan is drawn hanging from the top of its one cell
(like the Japanese chochin: floor=None, a ceiling plane at y 16); its blades reach a little past the cell (not solid,
nothing to bump into). Placed on a floor it simply hangs at head height. Its light (the frosted bowl under the motor)
is in its one cell, which is never solid. The louvre shutter hangs flat on the wall behind its cell (z 16), like the
retro wall clock (BrisbaneFurnitureTest.WALL_HUNG).

Seats: the cane rocker, the rattan loveseat and the hammock are not solid (a barrier would swallow the seat).
The railing is solid and tiles side by side without a seam (its rails run the whole cell between half posts, so two
bays side by side share one post).

PIECES: id -> (builder, cells as (w, h, d) for the previews, floor offset)
"""

import math

from economy_machines import display
from models.furniture_japanese import flat
from models.furniture_retro_kitchen import centre
from stsv_assets.bake import BModel, Paint, cyl, h3, ring, vnoise

# ================================================================================================
# Paints
# ================================================================================================

CLEAR = ("raw", (0, 0, 0, 0))
WHITE = Paint("snow", 2, "grain", axis="long", noise=0.03)           # painted timber, a little cool
WHITE_LIT = Paint("snow", 2, noise=0.02)
TIMBER = Paint("hinoki", 2, "grain", axis="long")                    # light timber (silky oak, pine)
TIMBER_DARK = Paint("hinoki", 1, "grain", axis="long")
CANE = Paint("straw", 3, "bamboo", axis="long", node=7)               # rattan poles with their nodes
IRON_WHITE = Paint("snow", 1, "metal", noise=0.02)                    # wrought iron painted white
BRASS = Paint("brass", 2, "metal")
SIDE_FACES = ("north", "south", "east", "west")


def glow(ramp, step, decal=None):
    """A lit surface (the fan's frosted bowl): no shading, its own colours."""
    return Paint(ramp, step, glow=True, light=False, noise=0, decal=decal)


def rod(m, name, pts, w, paint, d=None, tol=None):
    """A thin bent rod (a stem, a chain, a rope, a curved iron) through pts [(x, y, z)]: one box per segment, w across
    (d across in z when given); every other box a hair thinner so the overlapping ends never share a face plane.
    Slanted segments are cut into steps that drift at most tol across (default 3/4 of the rod's width)."""
    d = w if d is None else d
    fine = [pts[0]]
    for a, b in zip(pts, pts[1:]):
        ext = sorted(abs(b[i] - a[i]) for i in range(3))
        n = max(1, math.ceil(ext[1] / (tol or 0.75 * min(w, d))))
        fine += [tuple(a[i] + (b[i] - a[i]) * j / n for i in range(3)) for j in range(1, n + 1)]
    pts = fine
    for k, (a, b) in enumerate(zip(pts, pts[1:])):
        e = 0.03125 * (k % 4)
        lo = [min(a[i], b[i]) for i in range(3)]
        hi = [max(a[i], b[i]) for i in range(3)]
        half = (w / 2, w / 2, d / 2)
        m.box(name, tuple(lo[i] - half[i] + e for i in range(3)), tuple(hi[i] + half[i] - e for i in range(3)), paint)


def octagon(m, name, c, r, w, zr, paint):
    """An octagonal ring of thin bars in the x-y plane round c = (x, y), r to the outside of its flat sides, the
    bars w wide and zr = (z0, z1) deep (the slanted ones a hair thinner so the corners never share a face plane)."""
    cx, cy = c
    side = 2 * r * math.tan(math.pi / 8)
    z0, z1 = zr
    for k in range(8):
        th = k * math.pi / 4
        mx, my = cx + (r - w / 2) * math.cos(th), cy + (r - w / 2) * math.sin(th)
        if k % 2 == 0:
            if k in (0, 4):
                m.box(name, (mx - w / 2, my - side / 2, z0), (mx + w / 2, my + side / 2, z1), paint)
            else:
                m.box(name, (mx - side / 2, my - w / 2, z0), (mx + side / 2, my + w / 2, z1), paint)
        else:
            m.box(name, (mx - side / 2, my - w / 2, z0 + 0.03125), (mx + side / 2, my + w / 2, z1 - 0.03125), paint,
                  rotation=("z", -45 if k in (1, 5) else 45, (mx, my, (z0 + z1) / 2)))


def bar(m, name, a, b, w, zr, paint, ext=0.0):
    """A thin straight bar in the x-y plane from a to b (x, y), w wide and zr = (z0, z1) deep, run ext past both
    ends; its slant must be one the game can turn a box by (0, 22.5, 45, 67.5 or 90 degrees either way)."""
    (ax, ay), (bx, by) = a, b
    ln = math.hypot(bx - ax, by - ay) + 2 * ext
    mx, my = (ax + bx) / 2, (ay + by) / 2
    ang = math.degrees(math.atan2(by - ay, bx - ax))
    ang = (ang + 90) % 180 - 90                             # -90 .. 90
    z0, z1 = zr
    if abs(ang) <= 45:
        lo, hi, rot = (mx - ln / 2, my - w / 2), (mx + ln / 2, my + w / 2), ang
    else:
        lo, hi, rot = (mx - w / 2, my - ln / 2), (mx + w / 2, my + ln / 2), ang - 90 if ang > 0 else ang + 90
    rot = round(rot * 2) / 2
    assert rot in (0, 22.5, -22.5, 45, -45), (name, a, b, rot)
    m.box(name, (lo[0], lo[1], z0), (hi[0], hi[1], z1), paint,
          rotation=("z", rot, (mx, my, (z0 + z1) / 2)) if rot else None)


def cane_weave(seed=0):
    """Decal for a woven cane panel (0.5 thick or less): golden strands round little open holes (Vienna cane)."""
    def decal(c):
        if c.face in ("up", "down"):
            a, b = c.i[0], c.i[2]
        elif c.face in ("north", "south"):
            a, b = c.i[0], c.i[1]
        else:
            a, b = c.i[2], c.i[1]
        if a % 2 == 1 and b % 2 == 1:
            return CLEAR
        if (a + b) % 6 == 0 or (a - b) % 6 == 0:
            return ("straw", 4)                         # the diagonal strands catching the light
        return ("straw", 3)
    return decal


def rattan_weave(c):
    """Decal for a closed rattan panel (a seat box, an arm side): wicker: weavers in 2 px rows, lit on top, passing
    over and under the stakes (every 4 px, each row shifted), a dark tuck where a weaver goes under."""
    if c.face in ("up", "down"):
        a, b = c.i[0], c.i[2]
    elif c.face in ("north", "south"):
        a, b = c.i[0], c.i[1]
    else:
        a, b = c.i[2], c.i[1]
    row = b // 2
    if (a + 2 * (row % 2)) % 4 == 0:
        return ("straw", 1) if b % 2 == 0 else ("straw", 2)
    return ("straw", 3.5) if b % 2 == 1 else ("straw", 2.5)


HIBISCUS = [".oo.oo.",
            "oSSoSSo",
            "oSSSyyo",
            ".oSeSo.",
            "oSSSSSo",
            "oSSoSSo",
            ".oo.oo."]
PALM_LEAF = ["......LLm",
             "....LL.mD",
             "...LLLmDD",
             "..L.LmD.D",
             ".LLLmDDD.",
             ".L.mDD.D.",
             ".LmDDD...",
             ".mDD.....",
             "m........"]
INK = {"o": ("salmon", 2), "S": ("salmon", 3), "e": ("ruby", 1), "y": ("corn", 3), "L": ("leaf_dark", 3),
       "D": ("leaf_dark", 2), "m": ("leaf_dark", 1)}


def tropical_motifs(motifs):
    """Rasterise cushion print motifs into {(u, v): colour}: ("frond", (u, v), flip) the 9 x 9 banana palm leaf
    (flip mirrors it), ("hibiscus", (u, v)) the 7 x 7 coral flower, each with its lower corner at (u, v)."""
    pix = {}
    for mo in motifs:
        pic = PALM_LEAF if mo[0] == "frond" else HIBISCUS
        (u0, v0), flip = mo[1], mo[2] if len(mo) > 2 else False
        n = len(pic)
        for r, row in enumerate(pic):
            for i, ch in enumerate(row):
                if ch != ".":
                    pix[(u0 + (len(row) - 1 - i if flip else i), v0 + n - 1 - r)] = INK[ch]
    return pix


def tropical_print(up=(), north=()):
    """Decal for cushion cotton: plain cream, with the motifs given printed on its top (u, v = x, z) and on its face
    (u, v = x, y)."""
    tops, faces = tropical_motifs(up), tropical_motifs(north)

    def decal(c):
        if c.face == "up":
            return tops.get((c.i[0], c.i[2]), ("cream", 3))
        if c.face == "north":
            return faces.get((c.i[0], c.i[1]), ("cream", 3))
        return ("cream", 3)
    return decal


# ================================================================================================
# 등나무 흔들의자 1x1: a bentwood rocking chair with a woven cane seat and back
# ================================================================================================

def cane_rocker():
    """등나무 흔들의자: a light bentwood rocker: two long curved runners, a woven cane seat and a tall cane back
    leaning back, rolled arms on turned posts, a little pastel cushion tied on the seat."""
    m = BModel("cane_rocker")
    m.group("rockers")
    run = Paint("hinoki", 1, "grain", axis="z")
    for x in (2.5, 12.5):
        for (z0, z1) in ((-1, 1), (1, 4), (4, 12), (12, 15), (15, 17)):
            zc = (z0 + z1) / 2
            y0 = round(3.2 * ((zc - 8) / 9) ** 2 * 4) / 4
            m.box("runner", (x, y0, z0), (x + 1, y0 + 1.25, z1), run)
    m.group("frame")
    post = Paint("hinoki", 2, "grain", axis="y")
    for x in (2.5, 12.5):
        m.box("front_leg", (x + 0.125, 1.375, 3.125), (x + 0.875, 6.5, 4.25), post)
        m.box("back_leg", (x + 0.125, 1.375, 11.5), (x + 0.875, 6.5, 12.75), post)
        m.box("stretcher", (x + 0.0625, 3, 4.25), (x + 0.9375, 3.75, 11.5), TIMBER_DARK)
        m.box("arm_post", (x + 0.125, 7.5, 3.25), (x + 0.875, 11.5, 4.25), post)
        m.box("arm", (x - 0.5, 11.5, 2.5), (x + 1.5, 12.5, 11.5), Paint("hinoki", 2, "grain", axis="z"))
        m.box("arm_roll", (x - 0.625, 10.875, 2.25), (x + 1.625, 12.375, 3.25), TIMBER)
    m.box("stretcher", (3.5, 3, 7.5), (12.5, 3.75, 8.5), TIMBER_DARK)
    # the seat ring and the cane inside it
    m.box("seat_rail", (2.5, 6.5, 2.75), (13.5, 7.5, 3.75), TIMBER)
    m.box("seat_rail", (2.5, 6.5, 11.5), (13.5, 7.5, 12.5), TIMBER)
    m.box("seat_rail", (2.5, 6.5, 3.75), (3.5, 7.5, 11.5), TIMBER)
    m.box("seat_rail", (12.5, 6.5, 3.75), (13.5, 7.5, 11.5), TIMBER)
    m.box("seat_cane", (3.5, 7, 3.75), (12.5, 7.25, 11.5), Paint("straw", 3, noise=0, decal=cane_weave(1)))
    m.group("back")
    lean = ("x", 22.5, (8, 7, 12.5))
    m.box("back_post", (2.75, 7, 11.75), (3.75, 23, 12.75), post, rotation=lean)
    m.box("back_post", (12.25, 7, 11.75), (13.25, 23, 12.75), post, rotation=lean)
    m.box("back_top", (2.25, 22, 11.5), (13.75, 24, 13), TIMBER, rotation=lean)
    m.box("back_finial", (2.5, 24, 11.75), (3.5, 24.75, 12.75), TIMBER_DARK, rotation=lean)
    m.box("back_finial", (12.5, 24, 11.75), (13.5, 24.75, 12.75), TIMBER_DARK, rotation=lean)
    m.box("back_rail", (3.75, 10, 11.75), (12.25, 11, 12.75), TIMBER, rotation=lean)
    m.box("back_cane", (3.75, 11, 12), (12.25, 22, 12.5), Paint("straw", 3, noise=0, decal=cane_weave(2)), rotation=lean)
    m.group("cushion")
    pad = Paint("sakura", 2, noise=0.02, rim=0.8, decal=lambda c: ("sakura", 1) if c.face == "up" and
                (abs(c.p[0] - 8) < 0.4 or abs(c.p[2] - 7.5) < 0.4) else None)
    m.box("cushion", (4, 7.25, 4.25), (12, 8.5, 11), pad)
    m.box("cushion", (4.5, 8.5, 4.75), (11.5, 8.75, 10.5), flat("sakura", 3))
    for x in (4.25, 11):
        m.box("tie", (x, 7.25, 10.75), (x + 0.75, 8, 11.75), flat("cream", 3))
    return display(centre(m), (1, 1, 1), 0)


# ================================================================================================
# 라탄 2인 소파 2x1
# ================================================================================================

def rattan_loveseat():
    """라탄 2인 소파 2x1: a woven rattan two-seater with rolled pole arms and a curved woven back, plump cream
    seat cushions printed with palm and monstera leaves and coral hibiscus, two back cushions leaning on it."""
    m = BModel("rattan_loveseat")
    m.cells_wd = (2, 1)
    weave = Paint("straw", 2, noise=0, rim=0.8, decal=rattan_weave)
    pole = CANE
    m.group("base")
    for (x, z) in ((2.5, 2.5), (28, 2.5), (2.5, 12), (28, 12)):
        m.box("foot", (x, 0, z), (x + 1.5, 1.25, z + 1.5), Paint("straw", 1, "grain", axis="y"))
    m.box("seat_box", (3, 1.5, 2.75), (29, 6, 13), weave)
    m.box("seat_lip", (3, 5.5, 2.5), (29, 6.5, 3.125), pole)
    m.box("seat_lip", (3, 1.25, 2.5), (29, 2, 3.125), pole)
    m.group("back")
    m.box("back", (3, 6, 12), (29, 15, 13.5), weave)
    # the back's top: a thick rolled pole curving down at the ends
    m.box("back_roll", (5, 15, 11.75), (27, 16.5, 13.75), pole)
    m.box("back_roll", (3.5, 14, 11.75), (5, 15.75, 13.75), pole)
    m.box("back_roll", (27, 14, 11.75), (28.5, 15.75, 13.75), pole)
    m.group("arms")
    for (x0, x1) in ((0.75, 3.25), (28.75, 31.25)):
        m.box("arm_side", (x0 + 0.25, 1.5, 3), (x1 - 0.25, 10, 13), weave)
        m.box("arm_roll", (x0, 10, 2.25), (x1, 12, 13.75), Paint("straw", 3, "bamboo", axis="z", node=5))
        m.box("arm_front", (x0, 1.25, 2.25), (x1, 10, 3.25), Paint("straw", 3, "bamboo", axis="y", node=4))
        for zb in (5.5, 9.5):                               # cane bindings round the roll
            m.box("binding", (x0 - 0.125, 10.25, zb), (x1 + 0.125, 11.875, zb + 0.75), flat("straw", 1))
    m.group("cushions")
    # one big motif on each cushion: a hibiscus and a banana palm leaf in turn
    cush = Paint("cream", 3, noise=0, rim=0.5, decal=tropical_print(
        up=[("hibiscus", (6, 4)), ("frond", (18, 3), True)],
        north=[("frond", (6, 8)), ("hibiscus", (19, 9))]))
    plain = Paint("cream", 3, noise=0, rim=0.5)
    for (x0, x1) in ((3.25, 15.875), (16.125, 28.75)):
        # a plump cushion: the body, a crown on top and a rolled front edge, coral piping round the front
        m.box("seat_cushion", (x0, 6, 2.625), (x1, 8.25, 12), cush)
        m.box("seat_cushion", (x0 + 0.5, 8.25, 3), (x1 - 0.5, 8.75, 11.5), cush)
        m.box("cushion_roll", (x0 + 0.375, 6.25, 2), (x1 - 0.375, 8, 2.625), plain)
        m.box("piping", (x0 + 0.25, 8, 2.25), (x1 - 0.25, 8.375, 2.625), flat("salmon", 2))
    lean = ("x", 22.5, (16, 8.5, 11.5))
    for (x0, x1) in ((4.5, 15.25), (16.75, 27.5)):
        m.box("back_cushion", (x0, 8.5, 9.5), (x1, 16, 11.75), cush, rotation=lean)
    return display(centre(m), (2, 1, 1), 0)


# ================================================================================================
# 천장 선풍기 1x1 (hangs from the ceiling: placed against a ceiling it fills the top of its block)
# ================================================================================================

def fan_blades(m, dy):
    """The ceiling fan's four broad timber paddle blades (a woven cane panel let into each, see-through) on their
    white irons, round the fan's axis (8, *, 8), their plane at y 8.375 + dy."""

    def blade_face(c):
        # a timber paddle with a cane panel let in: the panel's strands round little open holes, a dark rebate
        # round it; seen from above and below
        if c.face not in ("up", "down"):
            return None
        r = max(abs(c.p[0] - 8), abs(c.p[2] - 8))
        w = min(abs(c.p[0] - 8), abs(c.p[2] - 8))
        if 7.5 < r < 21 and w < 1.9:
            a, b = math.floor(c.p[0]), math.floor(c.p[2])
            if a % 2 == 1 and b % 2 == 1:
                return CLEAR
            return ("straw", 4) if (a + b) % 4 == 0 else ("straw", 3)
        if 6.5 < r < 22 and w < 2.9:
            return ("hinoki", 0)
        return None
    blade = Paint("hinoki", 2, "grain", axis="long", rim=0.8, decal=blade_face)
    for sgn in (1, -1):
        x0, x1 = (12.5, 23.5) if sgn > 0 else (-7.5, 3.5)
        m.box("blade", (x0, 8.25 + dy, 4.75), (x1, 8.5 + dy, 11.25), blade)
        m.box("blade", (4.75, 8.25 + dy, x0), (11.25, 8.5 + dy, x1), blade)
    for (lo, hi) in ((11, 14), (2, 5)):
        m.box("iron", (lo, 8.4375 + dy, 7.25), (hi, 8.9375 + dy, 8.75), IRON_WHITE)
        m.box("iron", (7.25, 8.40625 + dy, lo), (8.75, 8.90625 + dy, hi), IRON_WHITE)


def ceiling_fan():
    """천장 선풍기: a white ceiling fan hanging from its canopy on a downrod: a stout round motor housing banded in
    brass and a frosted glass dome under it on a brass fitter, the warm lamp glowing inside (the piece's light), two
    pull chains. The four blades are a part of their own (ceiling_fan_blades, yml furniture.parts) that spins round
    the fan's axis; right-clicking the fan turns it on and off."""
    m = BModel("ceiling_fan", floor=None, planes=(("y>", 16),))
    m.group("mount")
    cyl(m, "canopy", (8, 8), 6, 15.25, 16, WHITE_LIT)
    cyl(m, "canopy", (8, 8), 4, 14.5, 15.25, Paint("snow", 2, noise=0, decal=lambda c: ("brass", 3) if c.face in
                                                  SIDE_FACES and c.p[1] < 14.875 else None))
    m.box("downrod", (7.375, 12, 7.375), (8.625, 14.5, 8.625), Paint("snow", 1, "metal"))
    m.group("motor")
    cyl(m, "collar", (8, 8), 4, 11.75, 12.5, BRASS)
    trim = Paint("snow", 2, noise=0, decal=lambda c: ("brass", 3) if c.face in SIDE_FACES and 9.5 < c.p[1] < 10
                 else ("brass", 2) if c.face in SIDE_FACES and 9.25 < c.p[1] < 9.5 else None)
    cyl(m, "housing", (8, 8), 7, 11, 11.75, WHITE_LIT)
    cyl(m, "housing", (8, 8), 9, 9.25, 11, trim)
    cyl(m, "housing", (8, 8), 7, 8.5, 9.25, WHITE_LIT)
    m.group("lamp")

    def frost(c):
        # frosted glass: milky, the lamp brightest low down, faint ribs round the dome
        y = c.p[1]
        if c.face == "down":
            return ("glow_amber", 3)
        if c.face in SIDE_FACES and math.floor(c.p[0] + c.p[2]) % 3 == 0:
            return ("pearl", 1)
        return ("pearl", 2) if y > 7 else ("glow_amber", 3)
    cyl(m, "fitter", (8, 8), 6, 8, 8.5, BRASS)
    cyl(m, "bowl", (8, 8), 6, 7, 8, glow("pearl", 2, decal=frost))
    cyl(m, "bowl", (8, 8), 5, 6, 7, glow("pearl", 2, decal=frost))
    cyl(m, "bowl", (8, 8), 3, 5.5, 6, glow("pearl", 2, decal=frost))
    m.box("finial", (7.625, 4.75, 7.625), (8.375, 5.5, 8.375), BRASS)
    m.group("chains")
    # two pull chains from the fitter's rim, a bob each: their tops stay under the blade irons as they turn
    for (x, z, h) in ((11.0625, 8.375, 4.375), (8.375, 11.0625, 3.375)):
        m.box("chain", (x, 8.375 - h, z), (x + 0.25, 8.375, z + 0.25), flat("brass", 1))
        m.box("bob", (x - 0.25, 8.375 - h - 0.75, z - 0.125), (x + 0.5, 8.375 - h, z + 0.375), flat("hinoki", 1))
    return display(m, (1, 1, 1), 0)


def ceiling_fan_blades():
    """The ceiling fan's blades as their own part (a separate display that spins): built round the part's centre
    (8, 8, 8), the blade plane at y 8; placed at FAN_BLADES_AT in the fan's model (furniture parts:)."""
    m = BModel("ceiling_fan_blades", floor=None)
    m.group("blades")
    fan_blades(m, 8 - 8.375)
    return display(m, (1, 1, 1), 0)


FAN_BLADES_AT = (8, 8.375, 8)       # where the part's centre goes in ceiling_fan (its yml parts: position)


# ================================================================================================
# 흰 격자 칸막이 1x1, 높이 2
# ================================================================================================

def lattice_screen():
    """흰 격자 칸막이: a free-standing white painted screen: square posts on little feet, a top rail with a shallow
    arched fretwork and ball finials, the panel a diagonal lattice of thin laths (see-through), a star jasmine
    climbing it from the bottom with a few white flowers."""
    m = BModel("lattice_screen")
    m.group("frame")
    post = Paint("snow", 2, "grain", axis="y", noise=0.03)
    for x in (1, 13.5):
        m.box("post", (x, 1.25, 7), (x + 1.5, 29, 9), post)
        m.box("foot", (x - 0.25, 0, 4.5), (x + 1.75, 1.25, 11.5), WHITE)
        m.box("finial", (x + 0.125, 29, 7.125), (x + 1.375, 29.75, 8.875), WHITE_LIT)
        m.box("finial", (x + 0.375, 29.75, 7.375), (x + 1.125, 30.75, 8.625), WHITE_LIT)
    m.box("top_rail", (2.5, 27, 7.25), (13.5, 28.5, 8.75), WHITE)
    m.box("bottom_rail", (2.5, 2, 7.25), (13.5, 3.5, 8.75), WHITE)

    def fret(c):
        # a band of fretwork under the top rail: a row of slim slots with round heads
        x, y = math.floor(c.p[0]), c.p[1]
        if x % 2 == 1 and 23.5 < y < 26:
            return CLEAR
        return ("snow", 2)
    m.box("fret", (2.5, 22.5, 7.75), (13.5, 27, 8.25), Paint("snow", 2, noise=0, decal=fret))
    m.box("fret_rail", (2.5, 21.5, 7.25), (13.5, 22.5, 8.75), WHITE)
    # the lattice: laths on the slant both ways (one layer in front, one behind), each cut to the panel
    lath = Paint("snow", 3, "grain", axis="x", noise=0.03, rim=0.8)
    X0, X1, Y0, Y1 = 2.5, 13.5, 3.5, 21.5
    for (sgn, z0, ang) in ((1, 7.25, 45), (-1, 8.25, -45)):
        # lines y = sgn * x + c, every 3 px (perpendicular spacing about 2.1 px)
        c = Y0 - max(sgn * X0, sgn * X1) + 1.5
        cmax = Y1 - min(sgn * X0, sgn * X1)
        while c < cmax:
            pts = []
            for x in (X0, X1):
                y = sgn * x + c
                if Y0 <= y <= Y1:
                    pts.append((x, y))
            for y in (Y0, Y1):
                x = (y - c) * sgn
                if X0 < x < X1:
                    pts.append((x, y))
            if len(pts) >= 2:
                (xa, ya), (xb, yb) = pts[0], pts[1]
                mx, my = (xa + xb) / 2, (ya + yb) / 2
                ln = math.hypot(xb - xa, yb - ya)
                if ln > 1.2:
                    m.box("lath", (mx - ln / 2, my - 0.5, z0), (mx + ln / 2, my + 0.5, z0 + 0.5), lath,
                          rotation=("z", ang, (mx, my, z0 + 0.25)))
            c += 3
    m.group("jasmine")
    leaf = Paint("leaf_dark", 2, noise=0.1)
    vine = [(3.5, 3.5), (5, 7), (7, 10.5), (6.5, 13.5), (9, 17), (10, 19.5), (8, 22.5)]
    rod(m, "stem", [(x + 0.03125, y + 0.09375, 6.75) for (x, y) in vine], 0.5, flat("bark", 3), tol=1.5)
    for k, (x, y) in enumerate(vine[1:]):
        e = 0.0625 * (k % 3)
        side = -1 if k % 2 else 1
        m.box("leaf", (x + 0.25 * side - 0.75 + e, y - 0.25, 6.125 + e), (x + 0.25 * side + 0.75 + e, y + 0.75, 7.125), leaf)
        if k % 2 == 0:
            m.box("flower", (x + 0.75 * side - 0.375 + e, y + 0.75, 5.875), (x + 0.75 * side + 0.375 + e, y + 1.5, 6.5),
                  flat("feather", 3, rim=0.4))
    return display(centre(m), (1, 2, 1), 0)


# ================================================================================================
# 레이스 장식 베란다 난간 1x1 (tiles side by side)
# ================================================================================================

def veranda_railing():
    """레이스 장식 베란다 난간: one bay of veranda railing: a white handrail with a rounded cap, a bottom rail on a
    low plinth, half a pale sage post at each bay end (side by side two halves make one post) and between them a
    see-through white cast-iron lace panel: two linked rings with a little flower in each, curls in the corners
    and a fringe of drops under the handrail."""
    m = BModel("veranda_railing")
    m.group("posts")
    post = Paint("celadon", 3, "grain", axis="y", noise=0.03)
    for (x0, x1) in ((0, 1), (15, 16)):
        m.box("post", (x0, 0, 6.5), (x1, 16, 9.5), post)
    m.group("rails")
    m.box("handrail", (1, 14, 6.25), (15, 15.5, 9.75), Paint("snow", 2, "grain", axis="x", noise=0.03))
    m.box("handrail_cap", (1, 15.5, 6.75), (15, 16, 9.25), WHITE_LIT)
    m.box("bottom_rail", (1, 1, 7), (15, 3, 9), Paint("snow", 2, "grain", axis="x"))
    m.box("plinth", (1, 0, 7.25), (15, 1, 8.75), Paint("snow", 1, noise=0.02))
    m.group("lace")
    # the lace in thin cast iron (finer than the pixel grid): two octagonal rings linked side by side, a spoked
    # flower with a raised boss in each, a little fleur between them above and below; the fine bits (a fringe of
    # drops under the handrail, beads on the bottom rail, curls in the corners) are cut out of a thin plane behind
    iron = Paint("snow", 3, noise=0, rim=0.6)
    for cx in (4.5, 11.5):
        octagon(m, "lace_ring", (cx, 8.5), 3.5, 0.5, (7.75, 8.25), iron)
        m.box("lace_spoke", (cx - 3, 8.25, 7.8125), (cx + 3, 8.75, 8.1875), iron)
        m.box("lace_spoke", (cx - 0.25, 3, 7.84375), (cx + 0.25, 14, 8.15625), iron)
        m.box("lace_boss", (cx - 0.75, 7.75, 7.5), (cx + 0.75, 9.25, 8.5), WHITE_LIT, rotation=("z", 45, (cx, 8.5, 8)))
    for (y0, y1, yd) in ((10.75, 14, 12.5), (3, 6.25, 4.5)):
        m.box("lace_stem", (7.75, y0, 7.8125), (8.25, y1, 8.1875), iron)
        m.box("lace_fleur", (7.375, yd - 0.625, 7.75), (8.625, yd + 0.625, 8.25), iron, rotation=("z", 45, (8, yd, 8)))

    def fine(c):
        x, y = math.floor(c.p[0]), math.floor(c.p[1])
        if y == 13 and x % 2 == 0 and x not in (8,):
            return ("snow", 3)                              # drops under the handrail
        if y == 3 and x % 2 == 1 and x not in (7,):
            return ("snow", 3)                              # beads on the bottom rail
        return CLEAR
    m.box("lace_fine", (1, 3, 7.875), (15, 14, 8.125), Paint("snow", 3, noise=0, decal=fine))
    return display(m, (1, 1, 1), 0)



# ================================================================================================
# 베란다 해먹 2x1
# ================================================================================================

def veranda_hammock():
    """베란다 해먹 2x1: a striped cotton hammock (cream, sea green, coral, butter yellow) with a knotted fringe on
    timber spreader bars, slung by fans of cord from the hooks at the tips of a light timber stand (a long base on
    two feet, the arms raking out); a pink pillow at one end."""
    m = BModel("veranda_hammock")
    m.cells_wd = (2, 1)
    m.group("stand")
    beam = Paint("hinoki", 2, "grain", axis="long")
    m.box("base", (5, 0.75, 7), (27, 2.25, 9), beam)
    for x in (6, 24):
        m.box("foot", (x, 0, 3), (x + 2, 0.75, 13), beam)
        m.box("foot_cap", (x + 0.25, 0.75, 4), (x + 1.75, 1.25, 12), TIMBER_DARK)
    arm = Paint("hinoki", 2, "grain", axis="y")
    for (xr, ang) in ((7, 22.5), (25, -22.5)):
        # each arm leans out 22.5 degrees from its root on the base; its tip (17 px up the arm) holds the hook
        m.box("arm", (xr - 0.75, 2.25, 7.25), (xr + 0.75, 19.25, 8.75), arm, rotation=("z", ang, (xr, 2.25, 8)))
        m.box("arm_block", (xr - 1.25, 2.25, 6.75), (xr + 1.25, 3.25, 9.25), TIMBER_DARK)
    TIP = 6.5                                               # how far out the tips lean (17 * sin 22.5)
    m.group("hammock")
    L, R = 2.5, 29.5                                        # the spreader bars

    def sag(x):
        return 6.5 + 5.5 * ((x - 16) / 13.5) ** 2

    stripes = [("cream", 3), ("bottle_green", 3), ("cream", 3), ("salmon", 3), ("cream", 3), ("corn", 3), ("cream", 3),
               ("bottle_green", 3)]

    def cloth(c):
        if c.face in ("east", "west"):
            return ("cream", 2)
        return stripes[int(math.floor(c.p[2] - 3.75)) % len(stripes)]
    fabric = Paint("cream", 3, noise=0.03, rim=0.6, decal=cloth)
    def edge(c):
        # the side of the cloth, its knotted fringe hanging below it (every other pixel a cord)
        if c.p[1] < c.lo[1] + 1.75:
            return ("cream", 2) if math.floor(c.p[0]) % 2 == 0 and c.face in ("north", "south") else CLEAR
        return cloth(c)
    x = L
    while x < R:
        w = 2 if R - x >= 2 else R - x
        y = round(sag(x + w / 2) * 4) / 4
        m.box("cloth", (x, y - 0.5, 4), (x + w, y, 12), fabric)
        for (z0, z1) in ((3.5, 4), (12, 12.5)):
            m.box("cloth_edge", (x, y - 2.25, z0), (x + w, y + 1.25, z1), Paint("cream", 3, noise=0.03, rim=0.6, decal=edge))
        x += w
    ys = sag(L) + 0.25
    for xs in (L - 1, R):
        m.box("spreader", (xs, ys - 0.5, 3), (xs + 1, ys + 0.5, 13), TIMBER)
    # the cord fans: flat planes straight above the spreaders, the cords drawn on them, up to the hooks
    top = 2.25 + 17 * math.cos(math.radians(22.5)) - 1.25

    def cords(c):
        for z in (3.5, 5.75, 8, 10.25, 12.5):
            # the line from (z, ys + 0.5) to (8, top)
            t = (c.p[1] - (ys + 0.5)) / (top - ys - 0.5)
            if 0 <= t <= 1 and abs(c.p[2] - (z + (8 - z) * t)) < 0.5:
                return ("cream", 2)
        return CLEAR
    for xs in (L - 0.75, R + 0.25):
        m.box("cords", (xs, ys + 0.5, 3), (xs + 0.5, top, 13), Paint("cream", 2, noise=0, decal=cords))
    for (xh, xa) in ((L - 0.5, 7 - TIP), (R + 0.5, 25 + TIP)):
        m.box("hook", (min(xh, xa) - 0.375, top - 0.25, 7.75), (max(xh, xa) + 0.375, top + 0.5, 8.25), flat("steel", 3))
    m.group("pillow")
    pillow = Paint("sakura", 2, noise=0.02, rim=0.8)
    py = sag(6.5)
    m.box("pillow", (4.625, py - 0.5, 5), (8.625, py + 2, 11), pillow)
    m.box("pillow", (4.875, py + 2, 5.5), (8.375, py + 2.5, 10.5), pillow)
    return display(centre(m), (2, 1, 1), 0)


# ================================================================================================
# 고사리 행잉 바구니 1x1, 높이 2: a hanging basket on a white wrought-iron arch stand
# ================================================================================================

def fern_basket():
    """고사리 행잉 바구니: a Boston fern in a wire basket lined with coir, hung by three chains from the crown of a
    white wrought-iron plant arch (two legs on cross feet, a scroll in each shoulder); its fronds arch out of the
    basket and spill down over the rim."""
    m = BModel("fern_basket")
    m.group("stand")
    iron = Paint("snow", 1, "metal", noise=0.02)
    for x in (0.75, 14.25):
        m.box("leg", (x + 0.0625, 0.75, 7.5625), (x + 0.9375, 25.5, 8.4375), iron)
        m.box("foot", (x - 0.25, 0, 3.5), (x + 1.25, 0.75, 12.5), IRON_WHITE)
    # the arch and the C scroll in each shoulder: one flat iron plate, cut out
    def arch(c):
        x, y = c.p[0], c.p[1]
        e = math.hypot((x - 8) / 6.75, (y - 25.5) / 3)
        if y >= 25.5 and abs(e - 1) * 3 < 0.6:
            return ("snow", 2)
        for (cx, sgn) in ((4.25, 1), (11.75, -1)):
            r = math.hypot(x - cx, y - 25.25)
            ang = math.atan2(y - 25.25, (x - cx) * sgn)
            if abs(r - 1.3) < 0.5 and not (-1.3 < ang < -0.2):
                return ("snow", 2)
        return CLEAR
    m.box("arch", (0.75, 25, 7.75), (15.25, 29, 8.25), Paint("snow", 2, noise=0, decal=arch))
    # the hanger: a white iron ring (a diamond of thin bars) on a short stem from the arch's crest, a finial on top
    for k, (p0, p1) in enumerate((((8, 24.5), (9.25, 25.75)), ((9.25, 25.75), (8, 27)), ((8, 27), (6.75, 25.75)),
                                  ((6.75, 25.75), (8, 24.5)))):
        e = 0.03125 * (k % 2)
        bar(m, "hook_ring", p0, p1, 0.375, (7.8125 + e, 8.1875 - e), IRON_WHITE, ext=0.125)
    m.box("hook_stem", (7.8125, 26.75, 7.8125), (8.1875, 28.25, 8.1875), IRON_WHITE)
    m.box("finial", (7.5, 28.75, 7.6875), (8.5, 29.75, 8.3125), WHITE_LIT, rotation=("z", 45, (8, 29.25, 8)))
    m.group("chains")
    # four chains from the rim to the hook: drawn on two crossing planes (left-right and front-back)
    def chains(axis):
        def decal(c):
            u = c.p[0] if axis == "x" else c.p[2]
            t = (c.p[1] - 17) / (25 - 17)
            for u0 in (3.5, 12.5):
                if 0 <= t <= 1 and abs(u - (u0 + (8 - u0) * t)) < 0.45:
                    return ("steel", 5 if math.floor(c.p[1]) % 2 else 4)
            return CLEAR
        return decal
    m.box("chains", (3, 17, 7.875), (13, 25, 8.125), Paint("steel", 4, noise=0, decal=chains("x")))
    m.box("chains", (7.875, 17, 3), (8.125, 24.875, 13), Paint("steel", 4, noise=0, decal=chains("z")))
    m.group("basket")
    coir = Paint("burlap", 1, noise=0.15, decal=lambda c: ("steel", 3) if c.face in SIDE_FACES and int(c.p[1] * 2) % 4 == 0 else None)
    for (d, lo, hi) in ((6, 11, 12.5), (9, 12.5, 14.5), (11, 14.5, 17)):
        cyl(m, "basket", (8, 8), d, lo, hi, coir)
    ring(m, "basket_rim", (8, 8), 12, 10, 16.75, 17.25, flat("steel", 4))
    m.group("fern")

    def pinnae(c):
        r = h3(c.i[0], c.i[1], c.i[2], 21)
        return ("sprout", 3) if r < 0.22 else ("leaf", 1) if r > 0.85 else None
    frond = Paint("leaf", 3, noise=0.0, decal=pinnae, rim=0.7)
    cyl(m, "crown", (8, 8), 9, 17, 19.5, Paint("leaf", 2, noise=0.15))
    # fronds: arching up and out over the rim, then hanging down; long and short ones in turn
    for k in range(8):
        a = 2 * math.pi * k / 8 + 0.3 * (k % 3)
        dx, dz = math.cos(a), math.sin(a)
        reach = 5.5 if k % 2 == 0 else 4.75
        prof = [(2, 20), (4.5, 20.5 - 0.5 * (k % 3)), (reach, 17.5), (reach + 0.5, 13.5), (reach, 9.5)]
        prof = prof[:5 if k % 2 == 0 else 4]
        e = 0.015625 * k
        rod(m, "frond", [(8 + dx * r, y + e, 8 + dz * r) for (r, y) in prof], 1 + e, frond, tol=2)
    m.box("frond_young", (7.625, 19.75, 7.625), (8.375, 22, 8.375), Paint("sprout", 3, noise=0.1))
    return display(centre(m), (1, 2, 1), 0)


# ================================================================================================
# 루버 덧창 1x1, 높이 2 (hung flat on the wall behind its cell)
# ================================================================================================

def louvre_shutter():
    """루버 덧창: a timber louvre shutter in classic Queenslander green, hung flat on the wall: a frame with a
    middle rail and a light bead moulding round each panel, two banks of angled louvres (each lit along its top,
    a dark line under it), black iron strap hinges with their knuckles on one side, a brass turn button."""
    m = BModel("louvre_shutter", floor=None, planes=(("z>", 16),))
    m.group("frame")
    frame = Paint("bottle_green", 1, "grain", axis="long", noise=0.03)
    Z0 = 13.5
    m.box("stile", (2, 3, Z0), (3.75, 30, 16), frame)
    m.box("stile", (12.25, 3, Z0), (14, 30, 16), frame)
    m.box("rail", (3.75, 28, Z0), (12.25, 30, 16), frame)
    m.box("rail", (3.75, 15.5, Z0), (12.25, 17.5, 16), frame)
    m.box("rail", (3.75, 3, Z0), (12.25, 5.5, 16), frame)
    m.box("back", (3.75, 5.5, 15.5), (12.25, 28, 15.875), flat("bottle_green", 0))
    # the bead moulding: a slim lighter strip standing proud of the frame round each opening
    bead = Paint("bottle_green", 3, noise=0, rim=1.2)
    for (lo, hi) in ((5.5, 15.5), (17.5, 28)):
        m.box("bead", (3.5, hi, 13.25), (12.5, hi + 0.5, 13.5), bead)
        m.box("bead", (3.5, lo - 0.5, 13.25), (12.5, lo, 13.5), bead)
        m.box("bead", (3.5, lo, 13.25), (4, hi, 13.5), bead)
        m.box("bead", (12, lo, 13.25), (12.5, hi, 13.5), bead)
    m.group("louvres")
    slat = Paint("bottle_green", 2, noise=0.02, rim=1.4,
                 decal=lambda c: ("bottle_green", 3) if c.face == "up" else ("bottle_green", 0) if c.face == "down"
                 else None)
    for (lo, hi) in ((5.5, 15.5), (17.5, 28)):
        y = lo + 0.5
        while y + 1.25 <= hi:
            m.box("louvre", (4, y, 14), (12, y + 0.5, 15.75), slat, rotation=("x", -22.5, (8, y + 0.25, 14.875)))
            y += 1.5
    m.group("hardware")
    iron = flat("iron", 3)
    for y in (6.5, 25):
        m.box("hinge_strap", (10.5, y + 0.75, 13), (13.75, y + 1.75, 13.375), iron)
        m.box("hinge_tip", (10, y + 0.875, 13), (10.5, y + 1.625, 13.375), iron)
        m.box("hinge_knuckle", (13.75, y, 12.75), (14.75, y + 2.5, 13.75), Paint("iron", 3, "metal"))
    m.box("button", (2.25, 16, 12.875), (3.25, 17, 13.5), BRASS)
    m.box("button_bar", (2.5, 15.25, 12.625), (3, 17.75, 12.875), BRASS)
    return display(m, (1, 2, 1), 0)


# ================================================================================================
# 부겐빌레아 큰 화분 1x1, 높이 2
# ================================================================================================

def bougainvillea_spray(seed):
    """The picture on one of the bougainvillea's spray planes, as {(u, y): colour} (u across the plane from its
    middle line, y up): on each half one or two canes rise out of the pot, arch over and spill down, with little
    leaves along them and clusters of hot pink bracts (a cream flower in some), heaviest towards the tips."""
    pix = {}

    def put(u, y, col, over=True):
        k = (int(math.floor(u)), int(math.floor(y)))
        if over or k not in pix:
            pix[k] = col
    for sgn in (-1, 1):
        n = 2 if h3(seed, sgn, 0, 3) < 0.6 else 1
        for j in range(n):
            r1 = h3(seed, sgn, j, 5)
            r2 = h3(seed, sgn, j, 6)
            H = 22 + 7 * r1 - 4 * j                         # how high the cane rises
            R = 5.5 + 3.5 * r2                              # how far out it reaches
            drop = H - 6 - 12 * h3(seed, sgn, j, 7) if R > 7.4 else H - 2 - 5 * r1
            P = [(sgn * 0.5, 11), (sgn * R * 0.2, H + 2), (sgn * R * 0.85, H + 1.5), (sgn * R, drop)]

            def bez(t, P=P):
                a = [(1 - t) ** 3, 3 * (1 - t) ** 2 * t, 3 * (1 - t) * t ** 2, t ** 3]
                return (sum(a[i] * P[i][0] for i in range(4)), sum(a[i] * P[i][1] for i in range(4)))
            for k in range(80):
                u, y = bez(k / 79)
                put(u, y, ("bark", 2) if k < 30 else ("leaf_dark", 2), over=False)
            t = 0.3 + 0.06 * h3(seed, sgn, j, 8)
            side = 1
            while t < 1.0:
                u, y = bez(t)
                du = side * (1 if h3(seed, int(t * 50), j, 9) < 0.5 else 1.5)
                bract = h3(seed, int(t * 50), sgn, 11) < 0.1 + 0.6 * t
                if bract:
                    # a cluster of bracts: a little round head, lit on top, darker under, maybe a cream flower
                    cu, cy = u + du * 0.6, y + 0.6
                    for (a, b) in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, 1)):
                        put(cu + a, cy + b, ("pink", 1) if b > 0 else ("ruby", 1) if b == 0 else ("ruby", 0))
                    if h3(seed, int(t * 50), sgn, 12) < 0.3:
                        put(cu, cy, ("cream", 3))
                    if h3(seed, int(t * 50), sgn, 13) < 0.5:
                        put(cu + 2 * (1 if du > 0 else -1), cy, ("pink", 1))
                else:
                    for (a, b) in ((0, 0), (1, 0), (0, 1)):
                        put(u + du + a * (1 if du > 0 else -1), y + b, ("leaf", 4) if b else ("leaf", 2 + a))
                side = -side
                t += 0.13
    return pix


def bougainvillea_pot():
    """부겐빌레아 큰 화분: a bougainvillea in a big terracotta pot with a rolled rim band: woody stems out of the
    soil and long arching canes all round, small green leaves along them and clusters of hot pink bracts (some with
    their tiny cream flowers), heaviest at the tips, a few spilling down over the rim."""
    m = BModel("bougainvillea_pot")
    m.group("pot")
    pot = Paint("terracotta", 2, noise=0.05)
    cyl(m, "pot_foot", (8, 8), 10, 0, 1, Paint("terracotta", 1, noise=0.04))
    for (d, lo, hi) in ((11, 1, 4.5), (12, 4.5, 8)):
        cyl(m, "pot", (8, 8), d, lo, hi, pot)
    band = Paint("terracotta", 3, noise=0.04, rim=1.2,
                 decal=lambda c: ("terracotta", 1) if c.face in SIDE_FACES and 8.5 < c.p[1] < 9 else None)
    ring(m, "pot_rim", (8, 8), 14, 11, 8, 10.5, band)
    cyl(m, "soil", (8, 8), 12, 8, 9.75, Paint("soil", 2, "speckle"))
    m.group("stems")
    bark = Paint("bark", 2, "grain", axis="y")
    rod(m, "trunk", [(7.5, 9.75, 7.75), (7.75, 12.5, 8), (7, 15, 7.5)], 1, bark, tol=1.5)
    rod(m, "trunk", [(8.5, 9.75, 8.5), (9, 13, 9), (9.75, 15.5, 8.75)], 0.75, bark, tol=1.5)
    m.group("canes")
    # eight thin planes round the middle (a star, every 22.5 degrees), each painted with its own canes
    for k, (axis_x, ang) in enumerate(((True, 0), (True, 22.5), (True, 45), (True, -22.5),
                                       (False, 0), (False, 22.5), (False, -22.5), (False, -45))):
        pix = bougainvillea_spray(k + 1)
        e = 0.015625 * k

        def spray(c, pix=pix, axis_x=axis_x):
            u = c.p[0] - 8 if axis_x else c.p[2] - 8
            return pix.get((int(math.floor(u)), int(math.floor(c.p[1]))), CLEAR)
        paint = Paint("leaf", 2, noise=0, decal=spray, rim=0.4)
        if axis_x:
            m.box("spray", (-1.5, 4 + 2 * e, 7.875 + e), (17.5, 31.5 - 2 * e, 8.125 + e), paint,
                  rotation=("y", ang, (8, 16, 8)) if ang else None)
        else:
            m.box("spray", (7.875 + e, 4 + 2 * e, -1.5), (8.125 + e, 31.5 - 2 * e, 17.5), paint,
                  rotation=("y", ang, (8, 16, 8)) if ang else None)
    return display(centre(m), (1, 2, 1), 0)


# ================================================================================================
# 방충망 문 1x1, 높이 2
# ================================================================================================

def screen_door():
    """방충망 문: a Queenslander screen door in its white frame: a pale sage timber door with soft grey fly-screen
    (see-through), ornate fretwork brackets in the top corners, a band of turned spindles across the middle, a
    raised kick panel at the bottom, a brass handle and the long door spring."""
    m = BModel("screen_door")
    m.group("frame")
    jamb = Paint("snow", 2, "grain", axis="y", noise=0.03)
    m.box("jamb", (0.5, 0.5, 6.5), (2, 31, 9.5), jamb)
    m.box("jamb", (14, 0.5, 6.5), (15.5, 31, 9.5), jamb)
    m.box("head", (0.25, 31, 6.25), (15.75, 31.5, 9.75), WHITE)
    m.box("head_cap", (0, 31.5, 6), (16, 32, 10), WHITE_LIT)
    m.box("sill", (0.5, 0, 6), (15.5, 0.5, 10), Paint("hinoki", 1, "grain", axis="x"))
    m.group("door")
    Z0, Z1 = 7.25, 8.75
    door = Paint("celadon", 3, "grain", axis="y", noise=0.03)
    m.box("stile", (2, 0.5, Z0), (3.5, 31, Z1), door)
    m.box("stile", (12.5, 0.5, Z0), (14, 31, Z1), door)
    rail = Paint("celadon", 3, "grain", axis="x", noise=0.03)
    m.box("rail", (3.5, 29, Z0), (12.5, 31, Z1), rail)
    m.box("rail", (3.5, 17.75, Z0), (12.5, 18.75, Z1), rail)
    m.box("rail", (3.5, 12.5, Z0), (12.5, 14, Z1), rail)
    m.box("rail", (3.5, 6.75, Z0), (12.5, 7.75, Z1), rail)
    m.box("rail", (3.5, 0.5, Z0), (12.5, 1.5, Z1), rail)
    # the kick panel: a flat board with a raised field on it
    m.box("kick", (3.5, 1.5, 7.75), (12.5, 6.75, 8.25), Paint("celadon", 2, noise=0.02))
    m.box("kick_field", (5, 2.5, 7.375), (11, 5.75, 7.75), Paint("celadon", 3, noise=0.02, rim=1.3))

    def mesh(c):
        # fly screen: a fine grid of light grey wire (a clear hole in every other row and column), a soft glint
        x, y = math.floor(c.p[0]), math.floor(c.p[1])
        if x % 2 == 1 and y % 2 == 1:
            return CLEAR
        return ("steel", 5) if (x + y) % 9 in (0, 1) else ("steel", 4)
    for (lo, hi) in ((7.75, 12.5), (14, 17.75), (18.75, 29)):
        m.box("screen", (3.5, lo, 7.875), (12.5, hi, 8.125), Paint("steel", 4, noise=0, light=False, decal=mesh))
    m.group("fretwork")
    fret = Paint("snow", 3, noise=0, rim=0.6)
    for (cx, sx) in ((3.5, 1), (12.5, -1)):
        # a sunburst corner bracket: five thin rays fanning out of a little hub in the corner, a bead at each tip
        for k, (deg, ln) in enumerate(((0, 2.5), (22.5, 3.75), (45, 4.5), (67.5, 3.75), (90, 2.5))):
            t = math.radians(deg)
            e = 0.03125 * k
            tip = (cx + sx * ln * math.cos(t), 29 - ln * math.sin(t))
            if deg in (0, 90):
                tip = (tip[0] + 0.25 * sx, tip[1]) if deg == 0 else (tip[0], tip[1] - 0.25)
            bar(m, "bracket_ray", (cx + sx * 0.75 * math.cos(t), 29 - 0.75 * math.sin(t)), tip, 0.5,
                (7.5 + e, 7.875 - e), fret)
            if deg not in (0, 90):
                bx, by = cx + sx * (ln + 0.25) * math.cos(t), 29 - (ln + 0.25) * math.sin(t)
                m.box("bracket_bead", (bx - 0.4375, by - 0.4375, 7.4375 + e), (bx + 0.4375, by + 0.4375, 7.9375 - e),
                      WHITE_LIT)
        hx0, hx1 = sorted((cx, cx + 1.25 * sx))
        m.box("bracket_hub", (hx0, 27.75, 7.375), (hx1, 29, 8.0), WHITE_LIT)
    # the spindle band: six turned spindles between the lock rail and the rail above it
    for x in (4.5, 6, 7.5, 9, 10.5, 12):
        xc = x - 0.25
        m.box("spindle", (xc - 0.25, 14, 7.75), (xc + 0.25, 17.75, 8.25), WHITE_LIT)
        m.box("spindle_bead", (xc - 0.4375, 15, 7.625), (xc + 0.4375, 16.75, 8.375), fret)
    m.group("hardware")
    m.box("handle_plate", (10.875, 13.5, 6.875), (11.875, 17, 7.25), BRASS)
    m.box("handle", (11.125, 14.25, 6.125), (11.625, 16.25, 6.5), BRASS)
    for y in (14.25, 15.75):
        m.box("handle_leg", (11.125, y, 6.5), (11.625, y + 0.5, 6.875), BRASS)
    m.box("spring", (2.25, 20, 6.75), (2.75, 27, 7.25), flat("steel", 3))
    for y in (4, 27):
        m.box("hinge", (1.75, y, 7), (2.25, y + 1.75, 9), flat("brass", 1))
    return display(m, (1, 2, 1), 0)


# ================================================================================================
# Registry
# ================================================================================================

PIECES = {
    # id: (builder, cells as (w, h, d) blocks, floor)
    "cane_rocker": (cane_rocker, (1, 1, 1), 0),
    "rattan_loveseat": (rattan_loveseat, (2, 1, 1), 0),
    "ceiling_fan": (ceiling_fan, (1, 1, 1), 0),
    "lattice_screen": (lattice_screen, (1, 2, 1), 0),
    "veranda_railing": (veranda_railing, (1, 1, 1), 0),
    "veranda_hammock": (veranda_hammock, (2, 1, 1), 0),
    "fern_basket": (fern_basket, (1, 2, 1), 0),
    "louvre_shutter": (louvre_shutter, (1, 2, 1), 0),
    "bougainvillea_pot": (bougainvillea_pot, (1, 2, 1), 0),
    "screen_door": (screen_door, (1, 2, 1), 0),
}

ALL = {k: v[0] for k, v in PIECES.items()}

# parts: models of their own that a piece shows as separate displays (yml furniture.parts), not furniture items;
# part -> (builder, the piece it belongs to, where its centre (8, 8, 8) goes in that piece's model)
PARTS = {"ceiling_fan_blades": (ceiling_fan_blades, "ceiling_fan", FAN_BLADES_AT)}
SIZES = {k: v[1] for k, v in PIECES.items()}

# the real thing each piece stands for, roughly (1 block ~ 1 m, a player 1.8 m)
REAL = {
    "cane_rocker": "폭 65 cm, 등받이 높이 1.4 m", "rattan_loveseat": "폭 1.9 m, 높이 1 m",
    "ceiling_fan": "날개 지름 1.3 m (천장에 매달기)", "lattice_screen": "폭 90 cm, 높이 1.9 m",
    "veranda_railing": "한 칸 1 m, 높이 95 cm", "veranda_hammock": "스탠드 길이 2 m",
    "fern_basket": "바구니 지름 60 cm, 스탠드 높이 1.8 m", "louvre_shutter": "폭 75 cm, 높이 1.7 m",
    "bougainvillea_pot": "화분 지름 85 cm, 높이 1.7 m", "screen_door": "문틀 높이 2 m",
}
