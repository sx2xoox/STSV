"""
5세대 공장 팔레트 (economy/content/economy/items/factory.yml pallet_<job>_<size>_<quality>): one 3D model per job and
size, 6 x 6 = 36. The quality (보통 · 좋음 · 최상) is the item's name colour, not another model.

    s / m / l   모듬 팔레트: the job's goods mixed on a wooden pallet, one, two and three layers, strapped, edge protectors
                on the big one
    basic       the job's own product (포장 쌀, 어묵 박스, 구리선 드럼, 강판 코일, 김치 수출 박스, 소주 박스)
    mid / high  the 특산 (3단계 · 4단계): 장류 세트 / 궁중 장, 통조림 / 굴비 세트, 진열 케이스 / 보석 공예,
                생활 철물 / 기계 부품, 도시락 / 명절 선물, 전통주 / 한방 보약

Drawn at real size (16 px a block) on a pallet x 1 .. 15, z 1 .. 15, floor y 0: shown as an item (gui), held, and set
on the floor by the factory (FactoryModule shows the finished one on the ④ 적재 scale). Small detail (labels, tape, caps) is painted on
(models/marks.py) and boxes that would flicker are moved apart (models/unflicker.py), so each stays in the render budget.

    python3 tools/assetgen/factory_assets.py pallet_farmer_l --render
"""

from stsv_assets import presets
from stsv_assets.bake import Paint, cyl
from models.unflicker import FlickerFree
from models.marks import Rule, marks

JOBS = ("farmer", "fisher", "miner", "blacksmith", "cook", "alchemist")
SIZES = ("s", "m", "l", "basic", "mid", "high")


class P:
    """A pallet model (boxes that would flicker are moved apart: models/unflicker.py)."""

    def __init__(self, name):
        self.m = FlickerFree(name, floor=0)
        self.m.display = presets.furniture(gui_scale=0.55, gui_translation=(0, -1.5, 0))

    def group(self, g):
        self.m.group(g)

    def box(self, name, a, b, paint):
        self.m.box(name, a, b, paint)

    def cyl(self, name, c, d, lo, hi, paint, axis="y"):
        cyl(self.m, name, c, d, lo, hi, paint, axis=axis)


WOOD = Paint("wood", 2, "planks", axis="x", width=3)
WOOD_D = Paint("wood_dark", 2, "grain", axis="z")
CARTON = Paint("clay", 3, "plain", noise=0.05)
CARTON_D = Paint("clay", 2, noise=0.04)
TAPE = ("clay", 4)
LABEL = ("paper", 2)
STRAP = Paint("fabric_red", 2, noise=0)
STEEL = Paint("steel", 3, "metal")
STEEL_D = Paint("steel", 1, "metal")
SHEET = Paint("paper", 1, "paper", noise=0.03)


def pallet(p, y=0):
    """A wooden pallet 14 x 14, 2.5 high: three bottom boards, three runners, five deck boards. The top at y + 2.5."""
    p.group("pallet")
    for z in (1, 7, 13):
        p.box("bottom", (1, y, z), (15, y + 0.5, z + 2), WOOD_D)
    for x in (1, 7, 13):
        p.box("runner", (x, y + 0.5, 1), (x + 2, y + 1.75, 15), WOOD_D)
    for z in (1, 4, 7, 10, 13):
        p.box("deck", (1, y + 1.75, z), (15, y + 2.5, z + 2), WOOD)
    return y + 2.5


def boxed(paint, tape=TAPE, label=True, band=None):
    """A carton's paint: the tape line over its top and down two sides, a label, a printed band (job colour)."""
    rules = [Rule("up", tape, x=(0.42, 0.58)), Rule(("north", "south"), tape, x=(0.42, 0.58), y=(0.82, 1.01))]
    if label:
        rules.append(Rule("side", LABEL, x=(0.12, 0.38), y=(0.3, 0.68)))
        rules.append(Rule("side", LABEL, z=(0.12, 0.38), y=(0.3, 0.68)))
    if band:
        rules.append(Rule("side", band, y=(0.12, 0.24)))
    return paint(decal=marks(*rules))


def carton(p, x0, y0, z0, w, d, h, paint=CARTON, tape=TAPE, label=True, band=None):
    p.box("carton", (x0, y0, z0), (x0 + w, y0 + h, z0 + d), boxed(paint, tape, label, band))


def sack(p, x0, y0, z0, w, d, h, paint, print_paint=None):
    """A filled sack lying flat: a fat middle, tucked ends, a printed patch on top."""
    top = paint(decal=marks(Rule("up", print_paint, x=(0.3, 0.7), z=(0.2, 0.8)))) if print_paint else paint
    p.box("sack", (x0 + 0.5, y0, z0), (x0 + w - 0.5, y0 + h, z0 + d), top)
    p.box("sack_end", (x0, y0 + 0.4, z0 + 0.5), (x0 + w, y0 + h - 0.6, z0 + d - 0.5), paint)


def crate(p, x0, y0, z0, w, d, h, wood=WOOD, fill=None, bumps=()):
    """An open slatted crate, full: slats with gaps painted on, the goods heaped over its rim (bumps: (x, z, size,
    paint) on top)."""
    gap = ("wood_dark", 0)
    p.box("crate", (x0, y0, z0), (x0 + w, y0 + h, z0 + d),
          wood(decal=marks(Rule("side", gap, y=(0.42, 0.55)), Rule("side", ("wood_dark", 1), x=(0.0, 0.1)),
                           Rule("side", ("wood_dark", 1), x=(0.9, 1.01)), Rule("side", ("wood_dark", 1), z=(0.0, 0.1)),
                           Rule("side", ("wood_dark", 1), z=(0.9, 1.01)))))
    if fill:
        p.box("goods", (x0 + 0.6, y0 + h - 0.3, z0 + 0.6), (x0 + w - 0.6, y0 + h + 0.4, z0 + d - 0.6), fill)
    for (bx, bz, s, paint) in bumps:
        p.box("bump", (x0 + bx, y0 + h + 0.2, z0 + bz), (x0 + bx + s, y0 + h + 0.2 + s * 0.7, z0 + bz + s), paint)


def round_(p, name, cx, cz, d, lo, hi, paint):
    """Something round standing up, in two crossed boxes (reads round, costs two)."""
    a, b = d / 2, d / 2 * 0.62
    p.box(name, (cx - a, lo, cz - b), (cx + a, hi, cz + b), paint)
    p.box(name, (cx - b, lo, cz - a), (cx + b, hi, cz + a), paint)


def drum(p, cx, cz, y0, d, h, paint, band=STEEL_D):
    p.cyl("drum", (cx, cz), d, y0, y0 + h, paint)
    for y in (y0 + h * 0.3, y0 + h * 0.7):
        p.cyl("hoop", (cx, cz), d + 0.4, y, y + 0.4, band)
    p.cyl("lid", (cx, cz), d - 1, y0 + h, y0 + h + 0.2, band)


def bottle(p, cx, cz, y0, h, glass, cap):
    p.cyl("bottle", (cx, cz), 1.6, y0, y0 + h * 0.7, glass)
    p.cyl("neck", (cx, cz), 0.8, y0 + h * 0.7, y0 + h, glass)
    p.box("cap", (cx - 0.45, y0 + h, cz - 0.45), (cx + 0.45, y0 + h + 0.5, cz + 0.45), cap)


def straps(p, top, x=(4.5, 10.5), paint=STRAP):
    """Two bands round the load over its top, along z (the pallet's own: 1 .. 15)."""
    for x0 in x:
        p.box("strap", (x0, 2.5, 0.7), (x0 + 1, top - 0.3, 1.0), paint)          # the sides stop under the top band
        p.box("strap", (x0, 2.5, 15.0), (x0 + 1, top - 0.3, 15.3), paint)
        p.box("strap", (x0, top - 0.3, 0.7), (x0 + 1, top + 0.2, 15.3), paint)


def corners(p, top, paint=CARTON_D):
    """Edge protectors up the four corners."""
    for (x, z) in ((1, 1), (14, 1), (1, 14), (14, 14)):
        p.box("edge", (x - 0.1, 2.5, z - 0.1), (x + 1.1, top, z + 1.1), paint)


def tag(p, y, paint, x0=11, z=0.9):
    """The shipping tag on the front: white with the job's colour band at its top."""
    band = (paint.ramp, paint.base)
    p.box("tag", (x0, y, z - 0.15), (x0 + 3.5, y + 2.5, z),
          Paint(*LABEL, noise=0, decal=marks(Rule("all", band, y=(0.72, 1.01)), Rule("all", ("soot", 2), y=(0.25, 0.32), x=(0.15, 0.85)))))


# ------------------------------------------------------------------------------------------------ each job's look

ACCENT = {
    "farmer": Paint("sprout", 2, noise=0), "fisher": Paint("truck_blue", 2, noise=0), "miner": Paint("sapphire", 2, noise=0),
    "blacksmith": Paint("vermilion", 2, noise=0), "cook": Paint("signal_red", 1, noise=0), "alchemist": Paint("bottle_green", 2, noise=0),
}

QUADS = ((1.3, 1.3), (8.2, 1.3), (1.3, 8.2), (8.2, 8.2))

# the lower layers of a 2- or 3-layer 모듬: four wrapped stacks, the job's packaging (what is in them shows on the top)
BUNDLE = {
    "farmer": (Paint("burlap", 2, "weave"), CARTON),
    "fisher": (Paint("snow", 1, noise=0.03), Paint("truck_blue", 1, noise=0.03)),
    "miner": (Paint("indigo", 1, noise=0.03), CARTON_D),
    "blacksmith": (Paint("steel", 1, "metal"), CARTON_D),
    "cook": (Paint("cream", 2, noise=0.03), CARTON),
    "alchemist": (Paint("sign_green", 2, noise=0.02), Paint("hinoki", 2, "grain", axis="x")),
}


def bundles(p, job, y, k):
    a = (ACCENT[job].ramp, ACCENT[job].base)
    for i, (x0, z0) in enumerate(QUADS):
        paint = BUNDLE[job][(i + k) % 2]
        carton(p, x0, y, z0, 6.5, 6.5, 4, paint=paint, tape=a if job in ("miner", "cook") else TAPE, label=(i + k) % 2 == 1, band=a)
    return y + 4


def layer(p, job, y, k):
    """The top layer of the 모듬 (3.5 to 4.3 high), heaped with the job's goods; k turns the layout."""
    a = ACCENT[job]
    if job == "farmer":
        if k % 2 == 0:
            crate(p, 1.3, y, 1.3, 6.5, 6.5, 4, fill=Paint("tomato", 2, "speckle"), bumps=((1, 1, 1.6, Paint("tomato", 3)), (3.5, 2.5, 1.6, Paint("tomato", 2))))
            crate(p, 8.2, y, 1.3, 6.5, 6.5, 4, fill=Paint("cabbage", 2, "speckle"), bumps=((1.5, 1.5, 2.4, Paint("cabbage", 3)),))
            sack(p, 1.3, y, 8.2, 13.4, 6.5, 4, Paint("burlap", 2, "weave"), (a.ramp, a.base))
        else:
            sack(p, 1.3, y, 1.3, 13.4, 6.5, 4, Paint("rice", 1, "weave"), (a.ramp, a.base))
            crate(p, 1.3, y, 8.2, 6.5, 6.5, 4, fill=Paint("corn", 2, "grain", axis="x"), bumps=((1, 2, 1.4, Paint("corn", 3)), (3.5, 3.5, 1.6, Paint("corn", 2))))
            carton(p, 8.2, y, 8.2, 6.5, 6.5, 4, band=(a.ramp, a.base))
        return y + 4
    if job == "fisher":
        ice = Paint("ice", 2, noise=0.05)
        for i, (x0, z0) in enumerate(QUADS):
            open_ = (i + k) % 2 == 0
            box = Paint("snow", 1, noise=0.02) if open_ else Paint("truck_blue", 1, noise=0.03)
            p.box("fishbox", (x0, y, z0), (x0 + 6.5, y + 3.5, z0 + 6.5),
                  box(decal=marks(Rule("side", ("fish_blue", 2), x=(0.25, 0.75), y=(0.35, 0.65)), Rule("side", ("fish_blue", 2), z=(0.25, 0.75), y=(0.35, 0.65)))))
            if open_:
                p.box("ice", (x0 + 0.5, y + 3.3, z0 + 0.5), (x0 + 6, y + 3.7, z0 + 6), ice)
                for j in range(2):
                    p.box("fish", (x0 + 1, y + 3.7, z0 + 1.2 + j * 2.5), (x0 + 5.5, y + 4.4, z0 + 2.6 + j * 2.5), Paint("fish_silver", 2, "grain", axis="x"))
            else:
                p.box("lid", (x0 + 0.2, y + 3.5, z0 + 0.2), (x0 + 6.3, y + 4, z0 + 6.3), box(decal=marks(Rule("up", (a.ramp, a.base), x=(0.42, 0.58)))))
        return y + 4
    if job == "miner":
        crate(p, 1.3, y, 1.3, 6.5, 13.4, 4, wood=Paint("wood_dark", 1, "planks", axis="x", width=2),
              fill=Paint("obsidian", 1, "stone"),
              bumps=((1, 2, 1.6, Paint("crystal", 3, glow=False)), (3, 6, 2, Paint("sapphire", 3)), (1.5, 10, 1.4, Paint("ruby", 3))))
        carton(p, 8.2, y, 1.3, 6.5, 6.5, 4, paint=Paint("indigo", 1, noise=0.03), tape=("gold", 2))
        p.box("case", (8.2, y, 8.2), (14.7, y + 3, 14.7), Paint("felt", 1, "weave"))
        p.box("case_lid", (8.2, y + 3, 8.2), (14.7, y + 3.6, 14.7), Paint("gold", 1, "metal", decal=marks(Rule("up", ("gold", 3), x=(0.4, 0.6), z=(0.4, 0.6)))))
        return y + 4
    if job == "blacksmith":
        for i in range(4):
            z0 = 1.4 + i * 1.7
            p.box("bar", (1.3, y + (i % 2) * 0.1, z0), (14.7, y + 1.5, z0 + 1.5), Paint("steel", 2 + i % 2, "metal"))
        p.box("bar_band", (4, y, 1.2), (5, y + 1.7, 8.4), STEEL_D)
        p.box("bar_band", (11, y, 1.2), (12, y + 1.7, 8.4), STEEL_D)
        crate(p, 1.3, y, 8.6, 13.4, 6.1, 4, fill=Paint("iron", 2, "metal"),
              bumps=((1, 1.5, 2, Paint("steel", 4, "metal")), (5, 2, 1.6, Paint("brass", 2, "metal")), (9, 1, 2.2, Paint("iron", 3, "metal"))))
        carton(p, 1.6, y + 1.5, 1.6, 6, 6.4, 2.5, paint=Paint("steel", 1, "metal"), tape=(a.ramp, a.base), label=False)
        return y + 4
    if job == "cook":
        for i, (x0, z0) in enumerate(QUADS):
            if (i + k) % 3 == 0:
                p.box("jar_box", (x0, y, z0), (x0 + 6.5, y + 1, z0 + 6.5), CARTON_D)
                lid = Paint("onggi", 2, noise=0.04, decal=marks(Rule("up", ("onggi", 1), x=(0.2, 0.8), z=(0.2, 0.8)), Rule("side", ("onggi", 3), y=(0.8, 1.01))))
                for (dx, dz) in ((1.7, 1.7), (4.8, 1.7), (1.7, 4.8), (4.8, 4.8)):
                    round_(p, "jar", x0 + dx, z0 + dz, 2.6, y + 1, y + 3.9, lid)
            else:
                carton(p, x0, y, z0, 6.5, 6.5, 4, paint=Paint("cream", 2, noise=0.03), tape=(a.ramp, a.base), band=(a.ramp, a.base))
        return y + 4
    # alchemist (주류)
    cap = Paint("bottle_green", 2, noise=0, decal=marks(Rule("up", ("signal_red", 1)), Rule("side", ("signal_red", 1), y=(0.8, 1.01)),
                                                         Rule("side", ("paper", 2), y=(0.15, 0.45))))
    for i, (x0, z0) in enumerate(QUADS):
        if (i + k) % 2 == 0:
            p.box("bottle_crate", (x0, y, z0), (x0 + 6.5, y + 2.5, z0 + 6.5),
                  Paint("sign_green", 2, noise=0.02, decal=marks(Rule("side", ("sign_green", 0), x=(0.35, 0.65), y=(0.6, 0.85)),
                                                                Rule("side", ("sign_green", 0), z=(0.35, 0.65), y=(0.6, 0.85)))))
            for dx in (1.6, 4.9):
                for dz in (1.6, 4.9):
                    p.box("bottle", (x0 + dx - 0.6, y + 2.5, z0 + dz - 0.6), (x0 + dx + 0.6, y + 4.3, z0 + dz + 0.6), cap)
        else:
            carton(p, x0, y, z0, 6.5, 6.5, 4, paint=Paint("hinoki", 2, "grain", axis="x"), tape=("indigo", 2))
    return y + 4.3


def mixed(job, size):
    p = P(f"pallet_{job}_{size}")
    y = pallet(p)
    p.group("goods")
    n = {"s": 1, "m": 2, "l": 3}[size]
    for k in range(n - 1):
        y = bundles(p, job, y, k)
    y = layer(p, job, y, n - 1)
    p.group("wrap")
    if size == "l":
        corners(p, y - 0.6)
    if size != "s":
        straps(p, y)
    tag(p, 3.2, ACCENT[job])
    return p.m


# ------------------------------------------------------------------------------------------------ the products

def farmer_basic(p, y):
    """포장 쌀: white 20 kg sacks, three layers crossed, a red print and a green leaf on each."""
    print_ = Paint("signal_red", 1, noise=0)
    for k in range(3):
        if k % 2 == 0:
            for i in range(2):
                sack(p, 1.3, y, 1.3 + i * 6.8, 13.4, 6.4, 2.8, Paint("rice", 2, "weave"), print_)
        else:
            for i in range(2):
                sack(p, 1.3 + i * 6.8, y, 1.3, 6.4, 13.4, 2.8, Paint("rice", 2, "weave"), Paint("sprout", 2, noise=0))
        y += 2.8
    straps(p, y)
    return y


def farmer_mid(p, y):
    """장류 수출 세트: 옹기 항아리 in a straw-lined crate, gift boxes of 된장 · 고추장 beside them."""
    p.box("straw", (1.3, y, 1.3), (9, y + 1, 14.7), Paint("straw", 2, "grain", axis="z"))
    for (cx, cz) in ((3.4, 3.6), (7, 3.6), (3.4, 8), (7, 8), (3.4, 12.4), (7, 12.4)):
        p.cyl("hangari", (cx, cz), 3.4, y + 1, y + 4.6, Paint("onggi", 2, noise=0.05))
        p.cyl("shoulder", (cx, cz), 2.6, y + 4.6, y + 5.2, Paint("onggi", 1, noise=0.03))
        p.cyl("lid", (cx, cz), 2.2, y + 5.2, y + 5.7, Paint("onggi", 3, noise=0))
    for i in range(3):
        z0 = 1.3 + i * 4.5
        p.box("giftbox", (9.4, y, z0), (14.7, y + 4.5, z0 + 4.2), Paint("doenjang", 2 if i % 2 else 1, noise=0.02))
        p.box("band", (9.4, y + 2, z0 - 0.05), (14.7, y + 2.8, z0), Paint("gold", 2, noise=0))
    return y + 5.7


def farmer_high(p, y):
    """궁중 장 수출품: a lacquered chest with brass corners, celadon jars on it wrapped in cloth knots."""
    lac = Paint("wine", 1, "lacquer")
    p.box("chest", (1.5, y, 1.5), (14.5, y + 6, 14.5), lac)
    p.box("chest_lid", (1.2, y + 6, 1.2), (14.8, y + 7, 14.8), lac)
    for (x, z) in ((1.0, 1.0), (13.5, 1.0), (1.0, 13.5), (13.5, 13.5)):
        p.box("brass", (x, y + 5.3, z), (x + 1.5, y + 7.3, z + 1.5), Paint("brass", 2, "metal"))
    p.box("lock", (7, y + 3.5, 1.2), (9, y + 6, 1.5), Paint("brass", 3, "metal"))
    for (cx, cz, c) in ((5, 5, "celadon"), (11, 5, "celadon"), (8, 11, "porcelain")):
        p.cyl("jar", (cx, cz), 4, y + 7, y + 11, Paint(c, 2, noise=0.02))
        p.box("knot", (cx - 1.8, y + 11, cz - 1.8), (cx + 1.8, y + 12.2, cz + 1.8), Paint("fabric_red", 2, "weave"))
        p.box("knot_ear", (cx - 0.5, y + 12.2, cz - 2.4), (cx + 0.5, y + 13.4, cz + 2.4), Paint("fabric_red", 3, noise=0))
    return y + 13.4


def fisher_basic(p, y):
    """어묵 박스: white styrofoam boxes four to a layer, three high, blue lids, a fish printed on the sides."""
    styro = Paint("snow", 1, noise=0.04, decal=marks(Rule("side", ("fish_blue", 2), x=(0.22, 0.78), y=(0.38, 0.72)),
                                                     Rule("side", ("fish_blue", 2), z=(0.22, 0.78), y=(0.38, 0.72))))
    lid = Paint("truck_blue", 2, noise=0, decal=marks(Rule("up", ("snow", 1), x=(0.15, 0.85), z=(0.44, 0.56))))
    for k in range(3):
        for (x0, z0) in QUADS:
            p.box("styro", (x0, y, z0), (x0 + 6.5, y + 3, z0 + 6.5), styro)
            p.box("lid", (x0 + 0.2, y + 3, z0 + 0.2), (x0 + 6.3, y + 3.4, z0 + 6.3), lid)
        y += 3.4
    straps(p, y, paint=Paint("truck_blue", 1, noise=0))
    return y


def fisher_mid(p, y):
    """생선 통조림 박스: open trays of tins, stacked, the top tray full of shining cans with red and blue labels."""
    tray = CARTON(decal=marks(Rule("side", ("fish_blue", 2), x=(0.1, 0.5), y=(0.25, 0.75)), Rule("side", ("fish_blue", 2), z=(0.1, 0.5), y=(0.25, 0.75))))
    for k in range(2):
        p.box("tray", (1.3, y, 1.3), (14.7, y + 4, 14.7), tray)
        y += 4
    p.box("tray", (1.3, y, 1.3), (14.7, y + 1, 14.7), CARTON_D)
    for i in range(4):
        for j in range(4):
            cx, cz = 3 + i * 3.3, 3 + j * 3.3
            label = ("signal_red", 1) if (i + j) % 2 else ("truck_blue", 1)
            tin = Paint("steel", 3, "metal", decal=marks(Rule("side", label, y=(0.2, 0.75)), Rule("up", ("steel", 4), x=(0.3, 0.7), z=(0.3, 0.7))))
            p.box("tin", (cx - 1.3, y + 1, cz - 1.3), (cx + 1.3, y + 2.8, cz + 1.3), tin)
    return y + 2.8


def fisher_high(p, y):
    """굴비 선물 세트: a woven straw case with ten dried 굴비 tied in two rows, red cloth bands, a gift box at the side."""
    p.box("case", (1.3, y, 1.3), (14.7, y + 2.5, 14.7), Paint("straw", 2, "weave"))
    for row, z0 in ((0, 2.5), (1, 8.5)):
        for i in range(5):
            x0 = 2.3 + i * 2.4
            p.box("gulbi", (x0, y + 2.5, z0), (x0 + 1.8, y + 3.6, z0 + 5), Paint("seabream", 2, "grain", axis="z"))
            p.box("gulbi_tail", (x0 + 0.4, y + 2.5, z0 + 5), (x0 + 1.4, y + 3.2, z0 + 5.8), Paint("seabream", 1, noise=0))
        p.box("straw_rope", (1.8, y + 3.6, z0 + 1.8), (14.2, y + 4, z0 + 2.4), Paint("straw", 3, "grain", axis="x"))
    p.box("ribbon", (7.3, y, 1.2), (8.7, y + 4.1, 14.8), Paint("fabric_red", 2, noise=0))
    p.box("bow", (6.3, y + 4.1, 7.2), (9.7, y + 5.2, 8.8), Paint("fabric_red", 3, noise=0))
    return y + 5.2


def miner_basic(p, y):
    """구리선 드럼: a big wooden cable reel on its side, wound with copper wire, chocked."""
    cz, cy = 8, y + 6.5
    # the flanges: disks along x (axis x takes c = (y, z))
    for x0 in (1.5, 12.5):
        cyl(p.m, "flange", (cy, cz), 13, x0, x0 + 1.5, Paint("wood", 2, "grain", axis="y"), axis="x")
    cyl(p.m, "wire", (cy, cz), 10, 3, 12.5, Paint("copper", 2, "grain", axis="x"), axis="x")
    cyl(p.m, "hub", (cy, cz), 3, 0.8, 15.2, STEEL_D, axis="x")
    p.box("chock", (3, y, 1.2), (13, y + 1.5, 2.5), WOOD_D)
    p.box("chock", (3, y, 13.5), (13, y + 1.5, 14.8), WOOD_D)
    p.box("wire_end", (12, cy + 4.5, 9), (12.6, cy + 5.2, 14), Paint("copper", 3, noise=0))
    return cy + 6.5


def miner_mid(p, y):
    """장신구 진열 케이스: two glass-topped velvet cases of rings and necklaces, a stack of ring boxes."""
    for z0 in (1.3, 8.2):
        p.box("case", (1.3, y, z0), (10.5, y + 2.5, z0 + 6.5), Paint("wood_dark", 1, "lacquer"))
        p.box("velvet", (1.8, y + 2.5, z0 + 0.5), (10, y + 2.7, z0 + 6), Paint("indigo", 1, "weave"))
        for i in range(4):
            p.box("ring", (2.5 + i * 2, y + 2.7, z0 + 1.5), (3.6 + i * 2, y + 3.3, z0 + 2.6), Paint("gold", 2, "metal"))
            p.box("gem", (2.8 + i * 2, y + 3.3, z0 + 1.8), (3.3 + i * 2, y + 3.7, z0 + 2.3), Paint(("ruby", "sapphire", "topaz", "pearl")[i], 3, noise=0))
        p.box("chain", (2.5, y + 2.7, z0 + 4), (9.5, y + 2.9, z0 + 4.4), Paint("gold", 3, "metal"))
        p.box("pendant", (5.6, y + 2.7, z0 + 4.4), (6.4, y + 3.1, z0 + 5.2), Paint("crystal", 3, noise=0))
        p.box("glass", (1.3, y + 3.8, z0), (10.5, y + 4, z0 + 6.5), Paint("glass", 2, noise=0))
    for k in range(4):
        p.box("ringbox", (11.2, y + k * 2, 2 + (k % 2) * 0.4), (14.5, y + k * 2 + 1.9, 5.5 + (k % 2) * 0.4), Paint("felt", 2 if k % 2 else 1, noise=0.02))
    p.box("bag", (11.2, y, 8.5), (14.5, y + 5, 14), Paint("paper", 1, noise=0.02))
    p.box("bag_logo", (12.2, y + 2, 8.4), (13.5, y + 3.3, 8.5), Paint("gold", 2, noise=0))
    return y + 8


def miner_high(p, y):
    """보석 공예 수출품: a carved chest open, a crystal cluster and gold works inside, a gold vase beside."""
    p.box("chest", (1.3, y, 1.3), (11, y + 5, 11), Paint("wood_dark", 1, "lacquer"))
    p.box("lining", (1.8, y + 4.6, 1.8), (10.5, y + 5.1, 10.5), Paint("felt", 1, "weave"))
    p.box("lid", (1.3, y + 5, 10.6), (11, y + 11, 11.4), Paint("wood_dark", 1, "lacquer"))
    p.box("lid_trim", (1.6, y + 5.3, 10.5), (10.7, y + 10.7, 10.6), Paint("gold", 2, "metal"))
    for (x, z, h, c) in ((3, 3, 5, "crystal"), (5.5, 4, 7, "crystal"), (7.5, 3, 4.5, "sapphire"), (4, 6.5, 4, "ruby"), (7.5, 6.5, 5.5, "crystal")):
        p.box("crystal", (x, y + 5, z), (x + 1.6, y + 5 + h, z + 1.6), Paint(c, 3, noise=0))
    p.box("gold_bar", (2.5, y + 5.1, 8.2), (6, y + 6.2, 9.8), Paint("gold", 3, "metal"))
    p.cyl("vase", (13.2, 5), 3.2, y, y + 6, Paint("gold", 2, "metal"))
    p.cyl("vase_neck", (13.2, 5), 2, y + 6, y + 8, Paint("gold", 3, "metal"))
    p.box("vase_gem", (11.5, y + 3, 4.4), (11.6, y + 4, 5.6), Paint("ruby", 3, noise=0))
    p.box("tag_box", (11.8, y, 9), (14.7, y + 2, 14.7), Paint("indigo", 1, noise=0))
    return y + 11


def blacksmith_basic(p, y):
    """강판 코일: a rolled steel coil standing on its edge in a cradle, banded, a blue end cap."""
    cy = y + 6.4
    p.box("cradle", (1.5, y, 2), (14.5, y + 2, 4), WOOD_D)
    p.box("cradle", (1.5, y, 12), (14.5, y + 2, 14), WOOD_D)
    cyl(p.m, "coil", (8, cy), 12.6, 2, 14, Paint("steel", 3, "grain", axis="x"), axis="z")
    cyl(p.m, "eye", (8, cy), 4.5, 1.8, 14.2, Paint("iron", 0, noise=0), axis="z")
    cyl(p.m, "cap", (8, cy), 12.8, 1.4, 2, Paint("truck_blue", 2, noise=0), axis="z")
    cyl(p.m, "cap", (8, cy), 12.8, 14, 14.6, Paint("truck_blue", 2, noise=0), axis="z")
    for x0 in (4, 11):
        p.box("band", (x0, y + 0.1, 1.6), (x0 + 0.8, cy + 6.5, 14.4), STEEL_D)
    return cy + 6.4


def blacksmith_mid(p, y):
    """생활 철물 세트: a crate of shovels and rakes standing up, boxes of nails and hinges, a stack of pots."""
    crate(p, 1.3, y, 1.3, 7, 13.4, 4, fill=Paint("iron", 1, "metal"))
    for i in range(4):
        x = 2.2 + (i % 2) * 3
        z = 2.5 + i * 3
        p.box("handle", (x + 0.8, y + 4, z), (x + 1.4, y + 10, z + 0.6), Paint("wood", 2, "grain", axis="y"))
        p.box("blade", (x, y + 3, z - 0.6), (x + 2.2, y + 5, z + 1.2), Paint("steel", 3, "metal"))
    for k in range(3):
        carton(p, 9, y + k * 2.4, 1.3, 5.7, 6.5, 2.3, paint=Paint("steel", 1, "metal"), tape=("vermilion", 2), label=k == 0)
    for k in range(3):
        p.cyl("pot", (11.8, 11.5), 5 - k * 0.6, y + k * 1.6, y + k * 1.6 + 1.5, Paint("blacksteel", 2, "metal"))
    p.box("pot_handle", (14, y + 4, 11.2), (15.2, y + 4.5, 11.8), Paint("wood_dark", 1, noise=0))
    return y + 10


def blacksmith_high(p, y):
    """기계 부품 팔레트: an engine block on skids, a big gear leaning on it, a crate of bearings."""
    p.box("skid", (1.5, y, 2), (10.5, y + 1, 3.5), WOOD_D)
    p.box("skid", (1.5, y, 9.5), (10.5, y + 1, 11), WOOD_D)
    p.box("block", (2, y + 1, 2.5), (10, y + 6, 10.5), Paint("blacksteel", 2, "metal"))
    p.box("head", (2.5, y + 6, 3), (9.5, y + 8, 10), Paint("steel", 2, "metal"))
    for i in range(4):
        p.cyl("intake", (3.8 + i * 1.6, 6.5), 1.1, y + 8, y + 9.2, Paint("steel", 4, "metal"))
    p.box("pulley", (10, y + 2, 4.5), (10.6, y + 5, 7.5), Paint("vermilion", 2, "metal"))
    # the gear: a disc along x with teeth
    cyl(p.m, "gear", (y + 5.5, 12.8), 9, 12, 13.6, Paint("brass", 2, "metal"), axis="x")
    for (dz, dy) in ((0, 4.8), (0, -4.8), (4.8, 0), (-4.8, 0), (3.4, 3.4), (-3.4, 3.4), (3.4, -3.4), (-3.4, -3.4)):
        p.box("tooth", (12, y + 5.5 + dy - 0.6, 12.8 + dz - 0.6), (13.6, y + 5.5 + dy + 0.6, 12.8 + dz + 0.6), Paint("brass", 3, "metal"))
    cyl(p.m, "gear_hub", (y + 5.5, 12.8), 2.5, 11.6, 14, STEEL_D, axis="x")
    crate(p, 1.5, y, 11.5, 8.5, 3.3, 3, fill=Paint("steel", 3, "metal"),
          bumps=((1, 0.8, 1.4, Paint("steel", 4, "metal")), (3.5, 0.8, 1.4, Paint("steel", 4, "metal")), (6, 0.8, 1.4, Paint("steel", 4, "metal"))))
    return y + 10.5


def cook_basic(p, y):
    """김치 수출 박스: red and green printed cartons, three layers, a red lid band, a chilled sticker on the front."""
    for k in range(3):
        for i, (x0, z0) in enumerate(QUADS):
            red = (i + k) % 2 == 0
            ink = ("signal_red", 1) if red else ("cabbage", 2)
            p.box("kimchi_box", (x0, y, z0), (x0 + 6.5, y + 3.3, z0 + 6.5),
                  Paint("snow", 1, noise=0.02, decal=marks(Rule("up", ("signal_red", 1), z=(0.4, 0.6)), Rule("side", ink, y=(0.18, 0.8), x=(0.06, 0.94)),
                                                           Rule("side", ink, y=(0.18, 0.8), z=(0.06, 0.94)))))
        y += 3.3
    p.box("chill", (2, 4, 1.15), (4.5, 5.6, 1.3), Paint("ice", 3, noise=0))
    straps(p, y)
    return y


def cook_mid(p, y):
    """도시락 박스: rows of lunch boxes (black trays, clear lids, rice and sides inside), in open cartons."""
    for k in range(2):
        p.box("tray_box", (1.3, y, 1.3), (14.7, y + 3, 14.7), CARTON)
        y += 3
    for i in range(3):
        for j in range(2):
            x0, z0 = 1.6 + i * 4.4, 1.6 + j * 6.6
            p.box("bento", (x0, y, z0), (x0 + 4.2, y + 1.6, z0 + 6.4), Paint("obsidian", 1, noise=0))
            p.box("rice", (x0 + 0.3, y + 1.6, z0 + 0.3), (x0 + 2, y + 1.9, z0 + 6.1), Paint("rice", 2, noise=0.05))
            p.box("side", (x0 + 2.2, y + 1.6, z0 + 0.3), (x0 + 3.9, y + 1.9, z0 + 3), Paint("tomato" if (i + j) % 2 else "cabbage", 2, "speckle"))
            p.box("side", (x0 + 2.2, y + 1.6, z0 + 3.4), (x0 + 3.9, y + 1.9, z0 + 6.1), Paint("corn", 2, "speckle"))
            p.box("lid", (x0, y + 2, z0), (x0 + 4.2, y + 2.2, z0 + 6.4), Paint("glass", 3, noise=0))
    return y + 2.2


def cook_high(p, y):
    """명절 선물 세트: 보자기-wrapped gift boxes (silk knots on top), a tiered wooden box, a 한과 tray."""
    silk = (("fabric_red", 2), ("indigo", 2), ("sakura", 2), ("celadon", 2))
    spots = ((1.3, 1.3), (8.2, 1.3), (1.3, 8.2))
    for i, (x0, z0) in enumerate(spots):
        r, s = silk[i]
        p.box("bojagi", (x0, y, z0), (x0 + 6.5, y + 4.5, z0 + 6.5), Paint(r, s, "weave"))
        p.box("knot", (x0 + 2.2, y + 4.5, z0 + 2.2), (x0 + 4.3, y + 5.6, z0 + 4.3), Paint(r, s + 1, noise=0))
        p.box("ear", (x0 + 0.8, y + 4.5, z0 + 2.8), (x0 + 5.7, y + 5.1, z0 + 3.7), Paint(r, s + 1, noise=0))
        p.box("ear", (x0 + 2.8, y + 4.5, z0 + 0.8), (x0 + 3.7, y + 5.1, z0 + 5.7), Paint(r, s - 1, noise=0))
    for k in range(3):
        p.box("tier", (8.4 + k * 0.3, y + k * 2.2, 8.4 + k * 0.3), (14.6 - k * 0.3, y + k * 2.2 + 2.1, 14.6 - k * 0.3), Paint("wine", 1, "lacquer"))
        p.box("tier_line", (8.25 + k * 0.3, y + k * 2.2 + 1.2, 8.25 + k * 0.3), (14.75 - k * 0.3, y + k * 2.2 + 1.6, 14.75 - k * 0.3), Paint("gold", 2, noise=0))
    p.box("handle", (11, y + 6.6, 11.2), (12, y + 8.4, 11.8), Paint("gold", 2, "metal"))
    return y + 8.4


def alchemist_basic(p, y):
    """소주 박스: green bottle crates, two layers, nine bottles a crate with green shoulders and red caps showing."""
    shut = Paint("sign_green", 2, noise=0.02, decal=marks(Rule("side", ("sign_green", 0), x=(0.33, 0.67), y=(0.62, 0.84)),
                                                          Rule("side", ("sign_green", 0), z=(0.33, 0.67), y=(0.62, 0.84))))
    tops = Paint("bottle_green", 2, noise=0, decal=marks(Rule("up", ("signal_red", 1), x=(0.3, 0.7, 3), z=(0.3, 0.7, 3)),
                                                         Rule("up", ("bottle_green", 0), x=(0.0, 0.12, 3)),
                                                         Rule("up", ("bottle_green", 0), z=(0.0, 0.12, 3)),
                                                         Rule("side", ("bottle_green", 0), x=(0.0, 0.12, 3)),
                                                         Rule("side", ("bottle_green", 0), z=(0.0, 0.12, 3))))
    for k in range(2):
        for (x0, z0) in QUADS:
            p.box("crate", (x0, y, z0), (x0 + 6.5, y + 3, z0 + 6.5), shut)
            p.box("bottles", (x0 + 0.5, y + 3, z0 + 0.5), (x0 + 6, y + 4.3, z0 + 6), tops)
        y += 4.3
    return y


def alchemist_mid(p, y):
    """전통주 선물 세트: white porcelain bottles in open paulownia boxes, a 막걸리 jar, a gift bag."""
    for z0 in (1.3, 8.2):
        p.box("box", (1.3, y, z0), (10, y + 2, z0 + 6.5), Paint("hinoki", 2, "grain", axis="x"))
        for dx in (2.8, 5.6, 8.4):
            bottle(p, dx, z0 + 3.2, y + 0.8, 6, Paint("porcelain", 2, noise=0), Paint("indigo", 2, noise=0))
            p.box("bottle_label", (dx - 0.8, y + 2.6, z0 + 2.3), (dx + 0.8, y + 4.4, z0 + 2.35), Paint("indigo", 1, noise=0))
    p.cyl("makgeolli", (12.4, 4.5), 4.2, y, y + 5.5, Paint("onggi", 2, noise=0.04))
    p.cyl("makgeolli_lid", (12.4, 4.5), 3, y + 5.5, y + 6.2, Paint("straw", 2, "weave"))
    p.box("bag", (10.6, y, 9), (14.6, y + 6.5, 14.2), Paint("washi_lit", 1, noise=0.02))
    p.box("bag_band", (10.5, y + 4.5, 8.95), (14.7, y + 5, 9), Paint("indigo", 2, noise=0))
    return y + 7


def alchemist_high(p, y):
    """한방 보약 세트: a black lacquer gift case of pouches, ginseng roots on red silk, a herb chest of drawers."""
    p.box("case", (1.3, y, 1.3), (9.5, y + 2.5, 14.7), Paint("obsidian", 1, "lacquer"))
    p.box("silk", (1.8, y + 2.5, 1.8), (9, y + 2.7, 14.2), Paint("fabric_red", 2, "weave"))
    for i in range(3):
        z0 = 2.5 + i * 4
        p.box("root", (2.5, y + 2.7, z0), (8, y + 3.5, z0 + 1.2), Paint("cream", 1, "grain", axis="x"))
        p.box("root_leg", (6.5, y + 2.7, z0 + 1.2), (8.4, y + 3.3, z0 + 2.2), Paint("cream", 2, noise=0))
        p.box("leaf", (1.9, y + 2.7, z0), (2.6, y + 3.6, z0 + 1.3), Paint("leaf", 3, noise=0))
    for k in range(2):
        p.box("cabinet", (10, y + k * 4, 1.5), (14.6, y + k * 4 + 3.9, 14.5), Paint("wood", 1, "grain", axis="x"))
        for j in range(3):
            z0 = 2 + j * 4.2
            p.box("drawer", (9.9, y + k * 4 + 0.5, z0), (10, y + k * 4 + 3.4, z0 + 3.8), Paint("wood", 2, noise=0.02))
            p.box("pull", (9.6, y + k * 4 + 1.7, z0 + 1.5), (9.9, y + k * 4 + 2.2, z0 + 2.3), Paint("brass", 2, "metal"))
    p.box("seal", (2, y + 1, 1.2), (4, y + 2, 1.3), Paint("gold", 2, noise=0))
    return y + 8


PRODUCTS = {
    ("farmer", "basic"): farmer_basic, ("farmer", "mid"): farmer_mid, ("farmer", "high"): farmer_high,
    ("fisher", "basic"): fisher_basic, ("fisher", "mid"): fisher_mid, ("fisher", "high"): fisher_high,
    ("miner", "basic"): miner_basic, ("miner", "mid"): miner_mid, ("miner", "high"): miner_high,
    ("blacksmith", "basic"): blacksmith_basic, ("blacksmith", "mid"): blacksmith_mid, ("blacksmith", "high"): blacksmith_high,
    ("cook", "basic"): cook_basic, ("cook", "mid"): cook_mid, ("cook", "high"): cook_high,
    ("alchemist", "basic"): alchemist_basic, ("alchemist", "mid"): alchemist_mid, ("alchemist", "high"): alchemist_high,
}


def product(job, size):
    p = P(f"pallet_{job}_{size}")
    y = pallet(p)
    p.group("goods")
    PRODUCTS[(job, size)](p, y)
    tag(p, 3.0 if size == "basic" else 0.6, ACCENT[job], x0=1.4 if size != "basic" else 11, z=0.9)
    return p.m


def make(job, size):
    return mixed(job, size) if size in ("s", "m", "l") else product(job, size)


ALL = {f"pallet_{j}_{s}": (lambda j=j, s=s: make(j, s)) for j in JOBS for s in SIZES}
