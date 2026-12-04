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
The railing is solid and tiles side by side without a seam (its rails run the whole cell, balusters every 4 px).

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
        if a % 2 == 0 and b % 2 == 0:
            return ("straw", 2)                         # where the strands cross
        return ("straw", 4 if h3(a, b, 0, seed) < 0.25 else 3)
    return decal


def rattan_weave(c):
    """Decal for a closed rattan panel (a seat box, an arm side): a tight basket weave."""
    if c.face in ("up", "down"):
        a, b = c.i[0], c.i[2]
    elif c.face in ("north", "south"):
        a, b = c.i[0], c.i[1]
    else:
        a, b = c.i[2], c.i[1]
    # weavers (rows) passing over and under the stakes: 3 px dashes, each row shifted, a dark gap at the stakes
    if (a + 2 * (b % 2)) % 4 == 3:
        return ("straw", 1)
    return ("straw", 3 if (a + 2 * (b % 2)) % 4 == 1 else 2)


def tropical_print(c):
    """Decal for cushion cotton: cream printed with green banana / palm leaves on the slant (a midrib down each,
    turned the other way in every other tile) and little coral hibiscus between them."""
    if c.face in ("up", "down"):
        u, v = c.p[0], c.p[2]
    elif c.face in ("north", "south"):
        u, v = c.p[0], c.p[1]
    else:
        u, v = c.p[2], c.p[1]
    tu, tv = math.floor(u / 7), math.floor(v / 7)
    lu, lv = u - 7 * tu - 3.5, v - 7 * tv - 3.5
    s = 1 if (tu + tv) % 2 == 0 else -1
    along, across = (lu + s * lv) / 1.414, (lu - s * lv) / 1.414
    if (along / 4.0) ** 2 + (across / 1.7) ** 2 < 1:
        if abs(across) < 0.45:
            return ("leaf_dark", 1)
        return ("leaf_dark", 3) if (tu * 3 + tv) % 3 else ("musk", 1)
    if abs(lu) > 2.6 and abs(lv) > 2.6 and (tu + 2 * tv) % 3 == 0:
        return ("salmon", 3)
    return ("cream", 3)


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
        for k in range(18):
            z0 = -1 + k
            zc = z0 + 0.5
            y0 = round(3.2 * ((zc - 8) / 9) ** 2 * 4) / 4
            m.box("runner", (x, y0, z0), (x + 1, y0 + 1.25, z0 + 1), run)
    m.group("frame")
    post = Paint("hinoki", 2, "grain", axis="y")
    for x in (2.5, 12.5):
        m.box("front_leg", (x + 0.125, 1.25, 3.125), (x + 0.875, 6.5, 4.25), post)
        m.box("back_leg", (x + 0.125, 1.25, 11.5), (x + 0.875, 6.5, 12.75), post)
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
    cush = Paint("cream", 3, noise=0, rim=0.7, decal=tropical_print)
    for (x0, x1) in ((3.25, 15.875), (16.125, 28.75)):
        m.box("seat_cushion", (x0, 6, 2.25), (x1, 8.5, 12), cush)
        m.box("seat_cushion", (x0 + 0.5, 8.5, 2.75), (x1 - 0.5, 8.75, 11.5), cush)
        m.box("piping", (x0, 8.25, 2), (x1, 8.75, 2.25), flat("leaf_dark", 2))
    lean = ("x", 22.5, (16, 8.5, 11.5))
    for (x0, x1) in ((4.5, 15.25), (16.75, 27.5)):
        m.box("back_cushion", (x0, 8.5, 9.5), (x1, 16, 11.75), cush, rotation=lean)
    return display(centre(m), (2, 1, 1), 0)


# ================================================================================================
# 천장 선풍기 1x1 (hangs from the ceiling: placed against a ceiling it fills the top of its block)
# ================================================================================================

def ceiling_fan():
    """천장 선풍기: a white ceiling fan hanging from its canopy on a short downrod: a round white motor housing with
    a brass band, four light timber blades (a little pitched) on white irons, and a frosted glass bowl underneath
    with the warm lamp inside (the piece's light). Blades still (no motor)."""
    m = BModel("ceiling_fan", floor=None, planes=(("y>", 16),))
    m.group("mount")
    cyl(m, "canopy", (8, 8), 5, 15, 16, WHITE_LIT)
    cyl(m, "canopy", (8, 8), 3, 14.5, 15, WHITE_LIT)
    m.box("downrod", (7.5, 11.5, 7.5), (8.5, 14.5, 8.5), Paint("snow", 1, "metal"))
    m.group("motor")
    cyl(m, "collar", (8, 8), 3, 11, 11.75, BRASS)
    cyl(m, "housing", (8, 8), 6, 10.25, 11, WHITE_LIT)
    cyl(m, "housing", (8, 8), 7, 9, 10.25, Paint("snow", 2, noise=0, decal=lambda c: ("brass", 2) if c.face in SIDE_FACES
                                                                          and 9.5 < c.p[1] < 10 else None))
    cyl(m, "housing", (8, 8), 6, 8.5, 9, WHITE_LIT)
    m.group("blades")
    # four timber paddle blades out along x and z on white irons, a woven cane panel let into each (the
    # Queenslander look), seen mostly from below
    def blade_face(c):
        r = max(abs(c.p[0] - 8), abs(c.p[2] - 8))
        w = min(abs(c.p[0] - 8), abs(c.p[2] - 8))
        if c.face in ("up", "down") and 6 < r < 14 and w < 1.1:
            return cane_weave(5)(c) if cane_weave(5)(c) != CLEAR else ("straw", 1)
        return None
    blade = Paint("hinoki", 2, "grain", axis="long", rim=0.8, decal=blade_face)
    for sgn in (1, -1):
        x0, x1 = (11, 23.5) if sgn > 0 else (-7.5, 5)
        m.box("blade", (x0, 8.5, 6.25), (x1, 8.75, 9.75), blade)
        m.box("blade", (6.25, 8.5, x0), (9.75, 8.75, x1), blade)
    m.box("iron", (10.5, 8.75, 7.5), (13, 9.25, 8.5), IRON_WHITE)
    m.box("iron", (3, 8.75, 7.5), (5.5, 9.25, 8.5), IRON_WHITE)
    m.box("iron", (7.5, 8.75, 10.5), (8.5, 9.25, 13), IRON_WHITE)
    m.box("iron", (7.5, 8.75, 3), (8.5, 9.25, 5.5), IRON_WHITE)
    m.group("lamp")

    def bowl(c):
        y = c.p[1]
        if c.face == "down":
            return ("glow_amber", 3 if math.hypot(c.p[0] - 8, c.p[2] - 8) < 1.6 else 2)
        return ("glow_amber", 3 if y < 7 else 2)
    cyl(m, "bowl_rim", (8, 8), 5, 8, 8.5, BRASS)
    cyl(m, "bowl", (8, 8), 5, 6.75, 8, glow("glow_amber", 2, decal=bowl))
    cyl(m, "bowl", (8, 8), 3, 6, 6.75, glow("glow_amber", 2, decal=bowl))
    m.box("finial", (7.625, 5.25, 7.625), (8.375, 6, 8.375), BRASS)
    m.group("chains")
    for (x, h) in ((10.75, 4), (8, 2.5)):                   # the two pull chains with little wooden bobs
        z = 8.875 if x > 9 else 10.875
        m.box("chain", (x, 8.5 - h, z), (x + 0.25, 8.5, z + 0.25), flat("brass", 1))
        m.box("bob", (x - 0.25, 8.5 - h - 0.75, z - 0.125), (x + 0.5, 8.5 - h, z + 0.375), flat("hinoki", 1))
    return display(m, (1, 1, 1), 0)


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
    vine = [(3.5, 3.5), (4.5, 6), (6, 8), (7, 10.5), (6.5, 13), (8, 15), (9.5, 17), (10, 19.5), (9, 21.5), (7.5, 22.5)]
    rod(m, "stem", [(x + 0.03125, y + 0.09375, 6.75) for (x, y) in vine], 0.5, flat("bark", 3))
    for k, (x, y) in enumerate(vine[1:]):
        e = 0.0625 * (k % 3)
        side = -1 if k % 2 else 1
        m.box("leaf", (x + 0.25 * side - 0.625 + e, y - 0.25, 6.25 + e), (x + 0.25 * side + 0.625 + e, y + 0.625, 7.125), leaf)
        m.box("leaf", (x - 0.75 * side - 0.5 - e, y + 0.75, 8.875), (x - 0.75 * side + 0.5 - e, y + 1.5 + e, 9.75 - e), leaf)
        if k % 3 != 1:
            m.box("flower", (x + 0.75 * side - 0.375 + e, y + 0.5, 6), (x + 0.75 * side + 0.375 + e, y + 1.25, 6.75),
                  flat("feather", 3, rim=0.4))
    for (x, y) in ((5.25, 7), (8.75, 16), (8.25, 22)):
        m.box("flower", (x, y, 9.125), (x + 0.75, y + 0.75, 9.875), flat("feather", 3, rim=0.4))
    return display(centre(m), (1, 2, 1), 0)


# ================================================================================================
# 레이스 장식 베란다 난간 1x1 (tiles side by side)
# ================================================================================================

def veranda_railing():
    """레이스 장식 베란다 난간: one bay of veranda railing in white: a broad handrail with a rounded cap, a bottom
    rail on a low plinth and between them a cast-iron lace panel (a ring with a boss in the middle of the bay, arms
    out to a bar at each bay end). No posts at the ends: side by side the rails run on, the bay-end half bars meet
    in one and the lace repeats."""
    m = BModel("veranda_railing")
    m.group("rails")
    m.box("handrail", (0, 12, 6.5), (16, 13.75, 9.5), Paint("snow", 2, "grain", axis="x", noise=0.03))
    m.box("handrail_cap", (0, 13.75, 7), (16, 14.25, 9), WHITE_LIT)
    m.box("bottom_rail", (0, 1.5, 7), (16, 3, 9), Paint("snow", 2, "grain", axis="x"))
    m.box("plinth", (0, 0, 7.5), (16, 1.5, 8.5), Paint("snow", 1, noise=0.02))
    m.group("lace")
    RING = ["..####..", ".#....#.", "#......#", "#..##..#", "#......#", ".#....#.", "..####.."]
    LACE = ["#" + " " * 14 + "#"]
    for r, ring_row in enumerate(RING):
        row = [" "] * 16
        row[0] = row[15] = "#"                              # half a bar at each bay end (side by side: one bar)
        for i, ch in enumerate(ring_row):
            row[4 + i] = ch
        k = abs(r - 3)                                      # the arms from the bars to the ring, a "<" each side
        if 0 < k <= 3:
            row[4 - k] = row[11 + k] = "#"
        LACE.append("".join(row))
    LACE.append("#" + " " * 14 + "#")

    def lace(c):
        # the panel y 3..12, a free row above and below the motif
        col, row = math.floor(c.p[0]) % 16, 11 - math.floor(c.p[1])
        if 0 <= row < len(LACE) and LACE[row][col] == "#":
            return ("snow", 3)
        return CLEAR
    m.box("lace", (0, 3, 7.75), (16, 12, 8.25), Paint("snow", 2, noise=0, decal=lace))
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
    x = L
    while x < R:
        y = round(sag(x + 0.5) * 4) / 4
        m.box("cloth", (x, y - 0.5, 4), (x + 1, y, 12), fabric)
        m.box("cloth_edge", (x, y - 0.5, 3.5), (x + 1, y + 1.25, 4), fabric)
        m.box("cloth_edge", (x, y - 0.5, 12), (x + 1, y + 1.25, 12.5), fabric)
        if int(x) % 2 == 0 and L + 2 < x < R - 3:           # the knotted fringe down both sides
            m.box("fringe", (x + 0.25, y - 2.25, 3.25), (x + 0.75, y - 0.5, 3.5), flat("cream", 2))
            m.box("fringe", (x + 0.25, y - 2.25, 12.5), (x + 0.75, y - 0.5, 12.75), flat("cream", 2))
        x += 1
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
        for z in (3, 12):
            m.box("ball", (x - 0.375, 0.25, z), (x + 1.375, 1.25, z + 1), IRON_WHITE)
    # the arch: a half ellipse from leg to leg, the hook at its crown
    pts = [(8 - 6.75 * math.cos(math.pi * k / 12), 25.5 + 3 * math.sin(math.pi * k / 12), 8) for k in range(13)]
    rod(m, "arch", pts, 1, iron)
    for (cx, sgn) in ((4.25, 1), (11.75, -1)):               # a C scroll in each shoulder
        sc = [(cx + sgn * 1.3 * math.cos(a), 25.25 + 1.3 * math.sin(a), 8) for a in
              [math.pi * (0.5 + 1.5 * k / 8) for k in range(9)]]
        rod(m, "scroll", sc, 0.5, IRON_WHITE)
    m.box("hook", (7.625, 26.25, 7.625), (8.375, 28.25, 8.375), flat("steel", 3))
    m.group("chains")
    # four chains from the rim to the hook: drawn on two crossing planes (left-right and front-back)
    def chains(axis):
        def decal(c):
            u = c.p[0] if axis == "x" else c.p[2]
            t = (c.p[1] - 17) / (26.5 - 17)
            for u0 in (3.5, 12.5):
                if 0 <= t <= 1 and abs(u - (u0 + (8 - u0) * t)) < 0.55:
                    return ("steel", 3 if math.floor(c.p[1]) % 2 else 2)
            return CLEAR
        return decal
    m.box("chains", (3, 17, 7.875), (13, 26.5, 8.125), Paint("steel", 3, noise=0, decal=chains("x")))
    m.box("chains", (7.875, 17, 3), (8.125, 26.25, 13), Paint("steel", 3, noise=0, decal=chains("z")))
    m.group("basket")
    coir = Paint("burlap", 1, noise=0.15, decal=lambda c: ("steel", 3) if c.face in SIDE_FACES and int(c.p[1] * 2) % 4 == 0 else None)
    for (d, lo, hi) in ((5, 11, 12), (8, 12, 13.5), (10, 13.5, 15.5), (11, 15.5, 17)):
        cyl(m, "basket", (8, 8), d, lo, hi, coir)
    ring(m, "basket_rim", (8, 8), 12, 10, 16.75, 17.25, flat("steel", 4))
    m.group("fern")

    def pinnae(c):
        r = h3(c.i[0], c.i[1], c.i[2], 21)
        return ("sprout", 3) if r < 0.22 else ("leaf", 1) if r > 0.85 else None
    frond = Paint("leaf", 3, noise=0.0, decal=pinnae, rim=0.7)
    cyl(m, "crown", (8, 8), 9, 17, 18.5, Paint("leaf", 2, noise=0.15))
    cyl(m, "crown", (8, 8), 6, 18.5, 19.75, Paint("leaf", 3, noise=0.15))
    # fronds: arching up and out over the rim, then hanging down; long and short ones in turn
    for k in range(10):
        a = 2 * math.pi * k / 10 + 0.25 * (k % 3)
        dx, dz = math.cos(a), math.sin(a)
        reach = 5.5 if k % 2 == 0 else 4.75
        prof = [(1.5, 19.5), (3.25, 20.75 - 0.5 * (k % 3)), (5, 20), (reach, 17.5), (reach + 0.5, 14.5), (reach + 0.25, 11.5),
                (reach - 0.25, 9)]
        prof = prof[:7 if k % 2 == 0 else (5 if k % 3 else 6)]
        e = 0.015625 * k
        rod(m, "frond", [(8 + dx * r, y + e, 8 + dz * r) for (r, y) in prof], 0.875 + e, frond, tol=1.25)
    for (x, z, h) in ((8, 8, 22), (6.75, 9, 21), (9.25, 7, 21.5)):        # young fronds in the middle
        m.box("frond_young", (x - 0.375, 19.75, z - 0.375), (x + 0.375, h, z + 0.375), Paint("sprout", 3, noise=0.1))
    return display(centre(m), (1, 2, 1), 0)


# ================================================================================================
# 루버 덧창 1x1, 높이 2 (hung flat on the wall behind its cell)
# ================================================================================================

def louvre_shutter():
    """루버 덧창: a timber louvre shutter painted soft sage green, hung flat on the wall: a frame with a middle
    rail, two banks of angled louvres (the slats pitched to shed the rain), black iron hinges on one side and a
    brass turn button on the other."""
    m = BModel("louvre_shutter", floor=None, planes=(("z>", 16),))
    m.group("frame")
    frame = Paint("celadon", 2, "grain", axis="long", noise=0.03)
    Z0 = 13.5
    m.box("stile", (2, 3, Z0), (3.75, 30, 16), frame)
    m.box("stile", (12.25, 3, Z0), (14, 30, 16), frame)
    m.box("rail", (3.75, 28, Z0), (12.25, 30, 16), frame)
    m.box("rail", (3.75, 15.5, Z0), (12.25, 17.5, 16), frame)
    m.box("rail", (3.75, 3, Z0), (12.25, 5.5, 16), frame)
    m.box("back", (3.75, 5.5, 15.5), (12.25, 28, 15.875), flat("celadon", 0))
    m.group("louvres")
    slat = Paint("celadon", 2, noise=0.02, rim=1.2)
    for (lo, hi) in ((5.5, 15.5), (17.5, 28)):
        y = lo + 0.5
        while y + 1.25 <= hi:
            m.box("louvre", (3.75, y, 14), (12.25, y + 0.5, 15.75), slat, rotation=("x", -22.5, (8, y + 0.25, 14.875)))
            y += 1.5
    m.group("hardware")
    for y in (6.5, 25):
        m.box("hinge", (13.5, y, 13.25), (14.5, y + 2.5, 13.5), flat("iron", 3))
        m.box("hinge_strap", (11.5, y + 0.75, 13.25), (13.5, y + 1.75, 13.5), flat("iron", 3))
    m.box("button", (2.25, 16, 13), (3.25, 17, 13.5), BRASS)
    return display(m, (1, 2, 1), 0)


# ================================================================================================
# 부겐빌레아 큰 화분 1x1, 높이 2
# ================================================================================================

def bougainvillea_pot():
    """부겐빌레아 큰 화분: a bougainvillea in a big rolled-rim terracotta pot: woody stems out of the soil into a
    loose, airy mound of green leaves with sprays of magenta bracts (each cluster with its tiny cream flowers),
    the sprays heaviest on top and arching out over the rim."""
    m = BModel("bougainvillea_pot")
    m.group("pot")
    pot = Paint("terracotta", 2, noise=0.06)
    for (d, lo, hi) in ((10, 0, 1.5), (11, 1.5, 4.5), (12, 4.5, 7), (13, 7, 9)):
        cyl(m, "pot", (8, 8), d, lo, hi, pot)
    cyl(m, "pot_rim", (8, 8), 14, 9, 10.75, Paint("terracotta", 3, noise=0.05, rim=1.3))
    cyl(m, "soil", (8, 8), 12, 10.5, 10.625, Paint("soil", 2, "speckle"))
    m.group("stems")
    bark = Paint("bark", 2, "grain", axis="y")
    for (x, z, h) in ((7, 7.5, 15), (9, 8.5, 14), (7.5, 9.5, 13)):
        m.box("stem", (x, 10.625, z), (x + 1, h, z + 1), bark)
    m.group("bush")
    # an airy mound from 2 px cells: inside a few blobs (rougher at the edge), the bracts where a noise is high
    blobs = [((8, 15.5, 8), 4.5), ((8, 20, 8), 6.2), ((5.5, 23.5, 9), 4.2), ((10.5, 24, 7), 4.2), ((8, 26.5, 8.5), 3.6),
             ((2.5, 16.5, 6), 2.6), ((13.5, 17.5, 10), 2.6), ((7, 16.5, 2.5), 2.6), ((9.5, 15.5, 13.5), 2.6)]
    cells = {}
    for i in range(0, 16, 2):
        for j in range(12, 32, 2):
            for k in range(0, 16, 2):
                p = (i + 1, j + 1, k + 1)
                inside = min(math.dist(p, c) - r for (c, r) in blobs)
                if inside + (vnoise(p[0], p[1], p[2], 3, 31) - 0.5) * 2.4 > 0:
                    continue
                bract = vnoise(p[0], p[1], p[2], 3, 7) + (p[1] - 20) * 0.025
                cells[(i, j, k)] = "b" if bract > 0.62 and inside > -2.5 else "g"

    def bract(c):
        r = h3(c.i[0], c.i[1], c.i[2], 9)
        if r < 0.025:
            return ("cream", 3)                             # the tiny true flowers
        if c.face == "up" or r > 0.75:
            return ("ruby", 2)
        return None
    paints = {"b": Paint("ruby", 1, noise=0, decal=bract, rim=0.8),
              "g": Paint("leaf", 2, noise=0.12, rim=0.7, decal=lambda c: ("leaf", 3) if c.face == "up" or
                             h3(c.i[0], c.i[1], c.i[2], 13) < 0.15 else ("leaf", 1) if h3(c.i[0], c.i[1], c.i[2], 14) < 0.2 else None)}
    for label in ("g", "b"):
        todo = {p for p, v in cells.items() if v == label}
        for p in sorted(todo, key=lambda q: (q[1], q[2], q[0])):
            if p not in todo:
                continue
            x, y, z = p
            x1 = x + 2
            while (x1, y, z) in todo:
                x1 += 2
            z1 = z + 2
            while all((q, y, z1) in todo for q in range(x, x1, 2)):
                z1 += 2
            for q in range(x, x1, 2):
                for w in range(z, z1, 2):
                    todo.discard((q, y, w))
            m.box("bush", (x, y, z), (x1, y + 2, z1), paints[label])
    return display(centre(m), (1, 2, 1), 0)


# ================================================================================================
# 방충망 문 1x1, 높이 2
# ================================================================================================

def screen_door():
    """방충망 문: a Queenslander screen door in its white frame: a painted timber door with fine grey fly-screen
    (see-through), fretwork brackets in the top corners, a turned spindle rail across the middle, a timber kick
    panel, a brass handle and the long door spring."""
    m = BModel("screen_door")
    m.group("frame")
    jamb = Paint("snow", 2, "grain", axis="y", noise=0.03)
    m.box("jamb", (0.5, 0.5, 6.5), (2, 31, 9.5), jamb)
    m.box("jamb", (14, 0.5, 6.5), (15.5, 31, 9.5), jamb)
    m.box("head", (0, 31, 6), (16, 32, 10), WHITE)
    m.box("sill", (0.5, 0, 6), (15.5, 0.5, 10), Paint("hinoki", 1, "grain", axis="x"))
    m.group("door")
    Z0, Z1 = 7.25, 8.75
    m.box("stile", (2, 0.5, Z0), (3.5, 31, Z1), jamb)
    m.box("stile", (12.5, 0.5, Z0), (14, 31, Z1), jamb)
    m.box("rail", (3.5, 29.5, Z0), (12.5, 31, Z1), WHITE)
    m.box("rail", (3.5, 14, Z0), (12.5, 15.5, Z1), WHITE)
    m.box("rail", (3.5, 7.5, Z0), (12.5, 8.75, Z1), WHITE)
    m.box("rail", (3.5, 0.5, Z0), (12.5, 2.5, Z1), WHITE)
    # the kick panel: white tongue and groove boards
    m.box("kick", (3.5, 2.5, 7.75), (12.5, 7.5, 8.25),
          Paint("snow", 2, noise=0, decal=lambda c: ("snow", 0) if c.face in ("north", "south") and int(c.p[0]) % 3 == 0 else None))

    def mesh(c):
        # fly screen: dark grey, the fine wire catching the light here and there
        return ("steel", 2) if h3(c.i[0], c.i[1], c.i[2], 3) < 0.18 else ("steel", 1)
    for (lo, hi) in ((8.75, 14), (15.5, 29.5)):
        m.box("screen", (3.5, lo, 7.875), (12.5, hi, 8.125), Paint("steel", 1, noise=0, decal=mesh))
    m.group("fretwork")

    def bracket(cx, cy, sx):
        # a corner bracket: a concave fillet (solid towards the corner, cut on a circle round the far point) with a
        # little teardrop hanging at its tip
        def decal(c):
            u, v = (c.p[0] - cx) * sx, cy - c.p[1]          # u, v >= 0 into the bracket from its corner
            if math.hypot(u - 4.5, v - 4.5) > 3.6 or math.hypot(u - 2.6, v - 2.6) < 0.8:
                return ("snow", 2)
            return CLEAR
        return decal
    m.box("bracket", (8.5, 25, 7.75), (12.5, 29.5, 8.25), Paint("snow", 2, noise=0, decal=bracket(12.5, 29.5, -1)))
    m.box("bracket", (3.5, 25, 7.75), (7.5, 29.5, 8.25), Paint("snow", 2, noise=0, decal=bracket(3.5, 29.5, 1)))
    # the spindle rail across the middle of the upper screen
    m.box("spindle_rail", (3.5, 20.5, 7.5), (12.5, 21.25, 8.5), WHITE)
    m.box("spindle_rail", (3.5, 18, 7.5), (12.5, 18.75, 8.5), WHITE)
    for x in (4.75, 6.75, 8.75, 10.75):
        m.box("spindle", (x, 18.75, 7.75), (x + 0.75, 20.5, 8.25), WHITE_LIT)
    m.group("hardware")
    m.box("handle", (11, 15, 6.5), (11.75, 17.5, 7.25), BRASS)
    m.box("handle", (11, 14.75, 8.75), (11.75, 17.75, 9.5), BRASS)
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
SIZES = {k: v[1] for k, v in PIECES.items()}

# the real thing each piece stands for, roughly (1 block ~ 1 m, a player 1.8 m)
REAL = {
    "cane_rocker": "폭 65 cm, 등받이 높이 1.4 m", "rattan_loveseat": "폭 1.9 m, 높이 1 m",
    "ceiling_fan": "날개 지름 1.3 m (천장에 매달기)", "lattice_screen": "폭 90 cm, 높이 1.9 m",
    "veranda_railing": "한 칸 1 m, 높이 95 cm", "veranda_hammock": "스탠드 길이 2 m",
    "fern_basket": "바구니 지름 60 cm, 스탠드 높이 1.8 m", "louvre_shutter": "폭 75 cm, 높이 1.7 m",
    "bougainvillea_pot": "화분 지름 85 cm, 높이 1.7 m", "screen_door": "문틀 높이 2 m",
}
