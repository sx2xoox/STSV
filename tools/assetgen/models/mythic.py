"""
신화 강화 (economy mythic.yml, items/mythic.yml): the 강화대 and its hammer, the 신화의 원석 in its six glows, the 메아리 결계석 and
its shield, the 각인대 (a machine without a job). Baked models (stsv_assets/bake.py) with the furniture conventions of
models/hands.py: 16 px a block, front = north (z 0), the anchor cell x 0..16 / z 0..16, y 0 its floor, model +x is the viewer's
LEFT, a piece grows to +x and +z.

    enhance_bench        강화대 2x1x1: a black anvil with a long horn on an iron-banded oak stump, standing on a dark stone plinth
                         with a gold edge and glowing rune grooves; a gold ring on the anvil's face holds the stone (it floats
                         above it); a little brazier of embers at the right end, a crystal lamp post at the left
    mythic_hammer        망치 (held, and shown big over the bench on a strike): built upright (handle along +y), a blacksteel
                         head with gold bands and caps, a violet gem set in both cheeks, a dark wood shaft, a leather-wrapped
                         grip, a gold pommel
    mythic_stone_0..5    신화의 원석: a cluster of crystals (one tall spire, four leaning ones) growing out of a rough
                         gold-flecked stone; white / green / blue / violet / gold / red with rainbow streaks, glowing from blue up
    echo_ward            메아리 결계석 (item): a teal shard standing in a black sculk-stone disk, two small shards beside it,
                         cyan veins in the stone
    ward_dome            the shield over the stone (an item display): a see-through bubble of stacked octagons, each panel
                         framed in bright cyan on a pale teal glass
    engraving_table_0    각인대 2x1x1 (machine, no tiers; "engraving_table" is the same look as the item's model, so the render
                         budget counts the item as one-look furniture, not a machine with five tier looks): a dark stone top engraved with a glowing rune circle on a walnut
                         frame, a candle, an ink pot with a quill, a chisel and a mallet, a box of crystals on the shelf below
    engraving_table_rune_0  its part: a glowing ring with six cyan chips floating over the circle (it turns while something is made)

    python3 tools/assetgen/mythic_assets.py                     # all
    python3 tools/assetgen/mythic_assets.py enhance_bench --render
"""

import math

from economy_machines import display
from stsv_assets import presets
from stsv_assets import matter as X
from stsv_assets.bake import Paint, h3, ring
from models.unflicker import FlickerFree as BModel

# ================================================================================================
# Paints
# ================================================================================================

PLINTH = Paint("obsidian", 2, "stone", noise=0.06)
PLINTH_D = Paint("obsidian", 1, "stone", noise=0.05)
GOLD = Paint("gold", 3, "metal")
GOLD_D = Paint("gold", 2, "metal")
STUMP = Paint("wood_dark", 2, "grain", axis="y", noise=0.05)
STUMP_TOP = Paint("wood", 3, "plain", noise=0.04)
IRON = Paint("iron", 1, "metal")
ANVIL = Paint("blacksteel", 2, "metal", noise=0.03)
ANVIL_L = Paint("blacksteel", 3, "metal", noise=0.03)
EMBER = Paint("fire", 3, "speckle", noise=0.2, light=False, glow=True)
COAL = Paint("soot", 1, "speckle", noise=0.15)
LEATHER = Paint("leather", 2, "weave", noise=0.04)
SHAFT = Paint("wood_dark", 2, "grain", axis="y", noise=0.04)
STEEL = Paint("steel", 3, "metal")
GEM_V = Paint("magic", 2, noise=0, light=False, glow=True)
SCULK = Paint("blacksteel", 1, "stone", noise=0.08)
WALNUT = Paint("wood_dark", 1, "grain", axis="x", noise=0.04)
WALNUT_V = Paint("wood_dark", 1, "grain", axis="y", noise=0.04)
SLATE = Paint("obsidian", 2, "stone", noise=0.05)
CANDLE = Paint("cream", 3, noise=0.02)
FLAME = Paint("lamp", 3, noise=0, light=False, glow=True)
INK = Paint("indigo", 1, noise=0.02)
QUILL = Paint("feather", 3, noise=0.02)
CRATE = Paint("wood", 2, "planks", axis="x", width=4)


def _hex(r, g, b, a=255):
    return ("raw", (r, g, b, a))


def runes(colour=("magic", 4), every=5, lo=1, face=None):
    """Decal: a band of little rune marks (short strokes and dots, picked by a hash) on the faces it is given."""
    def decal(c):
        if face and c.face not in face:
            return None
        x, y, z = c.i
        u = x if c.face in ("north", "south") else z
        if c.face in ("up", "down"):
            return None
        if y < lo or y > lo + 2:
            return None
        k = (u // every) * 7 + 3
        if u % every in (0, every - 1):
            return None
        bit = (k * 31 + (u % every) * 17 + (y - lo) * 13) % 5
        return colour if bit in (0, 2, 3) else None
    return decal


def _seg(px, pz, a, b):
    ax, az = a
    bx, bz = b
    dx, dz = bx - ax, bz - az
    t = max(0.0, min(1.0, ((px - ax) * dx + (pz - az) * dz) / (dx * dx + dz * dz)))
    return math.hypot(px - ax - t * dx, pz - az - t * dz)


def circle_top(cx, cz, r_out, r_in, colour=("magic", 3)):
    """Decal on 'up' faces: a glowing magic circle round (cx, cz): an outer ring (r_in..r_out), a six-point star of two
    triangles inside it, a small inner ring and a dot in the middle."""
    star = []
    for k in (0, 1):
        pts = [(cx + r_in * math.cos(math.radians(90 + 180 * k + 120 * n)),
                cz + r_in * math.sin(math.radians(90 + 180 * k + 120 * n))) for n in range(3)]
        star += [(pts[n], pts[(n + 1) % 3]) for n in range(3)]

    def decal(c):
        if c.face != "up":
            return None
        x, z = c.p[0], c.p[2]
        d = math.hypot(x - cx, z - cz)
        if r_in <= d <= r_out:
            return colour
        if 2.6 <= d <= 3.4 or d < 0.9:
            return colour
        for a, _ in star:
            if math.hypot(x - (cx + (a[0] - cx) * 0.75), z - (cz + (a[1] - cz) * 0.75)) < 0.8:
                return colour
        return None
    return decal


# ================================================================================================
# 강화대 2x1x1
# ================================================================================================

STUMP_STYLE = "both"     # 강화대 7차 시안: "box" (6차), "chamfer", "flare", "both"


def enhance_bench():
    """강화대: plinth, stump, anvil, ring, brazier, crystal post. Painted as colour only (stsv_assets/matter.py): the
    light is bake.LIGHT's contact shadow plus the game's face shading; only the runes, the gems and the fire glow."""
    SIDES = ("north", "south", "east", "west")
    m = BModel("enhance_bench")
    m.group("plinth")
    slabs = X.stone(seed=3)
    m.box("plinth", (1, 0, 1), (31, 2.5, 15), Paint("mx_vstone", 2, albedo=slabs))
    m.box("plinth_top", (2, 2.5, 2), (30, 3, 14), Paint("mx_vstone", 2, albedo=slabs))
    # the anvil's seat: one shallow step of dressed stone the stump stands in, so the bench, the stump and the anvil
    # read as one piece (the plinth's own seams stop at it)
    m.box("seat", (8.5, 3, 2.5), (23.5, 3.75, 13.5), Paint("mx_vstone", 3, albedo=X.stone(seed=8, cell=(15.0, 11.0), tones=(3,))))
    # the rune band: a groove along the front only, its glyphs spaced unevenly (the only glowing part of the stone)
    glyphs = [(4, "v"), (8, "z"), (11, "a"), (19, "u"), (22, "r"), (26, "t")]
    m.box("runes", (3, 0, 0.75), (29, 2, 1), Paint("mx_rune", 0, glow=True, albedo=X.runes(2, 0, glyphs)))
    # the emblem in the middle of the front: a gold plate on the rune band with a violet gem (the bench's mark)
    m.box("emblem", (14.25, 0.25, 0.25), (17.75, 2.75, 0.75), Paint("mx_gold", 2, albedo=X.gold(seed=19, axis=0)))
    m.box("emblem_gem", (15.5, 1, 0), (16.5, 2, 0.25), Paint("mx_gem", 2, glow=True, albedo=X.gem()))
    corners = [(1, 1), (1, 15), (31, 1), (31, 15)]
    for (x0, x1) in ((0.5, 1.5), (30.5, 31.5)):
        m.box("plinth_edge", (x0, 0, 0.5), (x1, 3, 15.5), Paint("mx_gold", 2, albedo=X.gold(seed=1, axis=2, joints=corners)))
    for (z0, z1) in ((0.5, 1.5), (14.5, 15.5)):
        m.box("plinth_edge", (1.5, 2.25, z0), (30.5, 3, z1), Paint("mx_gold", 2, albedo=X.gold(seed=2, axis=0)))

    m.group("stump")
    # the oak block: its four upright corners cut off (a log, not a crate) and a root flare where it stands in the seat
    knots = [(13.5, 6.2, 3.5, 0.8, 1.1), (22, 6.4, 9.5, 0.7, 1.0)]
    oak = Paint("mx_oak", 2, albedo=X.oak(seed=4, knots=knots, rings=(16.4, 7.8)))
    cut = STUMP_STYLE in ("chamfer", "both")
    if cut:
        m.box("stump", (11, 3, 3.5), (21, 9.5, 12.5), oak)
        m.box("stump", (10, 3, 4.5), (22, 9.5, 11.5), oak)
    else:
        m.box("stump", (10, 3, 3.5), (22, 9.5, 12.5), oak)
    root = Paint("mx_oak", 2, albedo=X.oak(seed=4))
    if STUMP_STYLE in ("flare", "both"):
        if cut:
            m.box("root", (10.25, 3, 2.75), (21.75, 4.5, 13.25), root)
            m.box("root", (9.25, 3, 3.75), (22.75, 4.5, 12.25), root)
        else:
            m.box("root", (9.25, 3, 2.75), (22.75, 4.5, 13.25), root)
    # the iron, one forging kept light so the oak shows: a collar round the top edge (its corners stand off the cut
    # corners: the only corner irons), two clamps rising from it over the anvil's foot (one nail on each leg), and a
    # thin hoop low down where there is no root flare
    bands = [(8.75, 9.5, 6)] + ([] if STUMP_STYLE in ("flare", "both") else [(4, 4.75, 5)])
    for (y0, y1, seed) in bands:
        m.box("band", (9.75, y0, 3.25), (22.25, y1, 12.75), Paint("mx_iron", 2, albedo=X.iron(seed=seed)))
    nail = lambda c: c.face in ("north", "south") and c.i[1] == 10
    for x0 in (11, 20):
        leg = Paint("mx_iron", 2, albedo=X.iron(seed=20, rivets=nail, stud=4))
        m.box("hold", (x0, 9.5, 3.25), (x0 + 1, 11.25, 4), leg)
        m.box("hold", (x0, 9.5, 12), (x0 + 1, 11.25, 12.75), leg)
        m.box("hold", (x0, 11, 4), (x0 + 1, 11.25, 12), Paint("mx_iron", 2, albedo=X.iron(seed=21)))

    m.group("anvil")
    shine = X.polished(seed=6)

    def strike(c):
        """the face's edges are worn bright only where the hammer works: the front edge across the middle, a short
        stretch of the back edge"""
        if c.face != "up":
            return False
        x = c.i[0]
        if c.v == 0:
            return 10 <= x <= 21 and h3(x, 0, 0, 77) > 0.2
        if c.v == c.nv - 1:
            return 12 <= x <= 18 and h3(x, 1, 0, 77) > 0.45
        return False

    def ridge(cz):
        return lambda c: c.face == "up" and c.i[2] == cz and h3(c.i[0], 2, 0, 78) > 0.25

    m.box("foot", (10.5, 9.5, 4), (21.5, 11, 12), Paint("mx_steel", 2, albedo=X.steel(seed=7, top=lambda c: ("mx_polish", 0))))
    # the foot steps in once before the waist, so the body rises from a wide base the way a forged anvil does
    m.box("skirt", (12.5, 11, 5), (19.5, 11.75, 11), Paint("mx_steel", 2, albedo=X.steel(seed=22, top=lambda c: ("mx_polish", 0))))
    m.box("waist", (13, 11.75, 5.5), (19, 13.5, 10.5), Paint("mx_steel", 2, albedo=X.steel(seed=8)))
    # the hardy hole near the heel (the square hole every anvil face has)
    holes = lambda c: c.face == "up" and c.i[0] in (10, 11) and c.i[2] in (7, 8)
    m.box("face", (8.5, 13.5, 4.5), (23.5, 16.5, 11.5),
          Paint("mx_steel", 2, albedo=X.steel(seed=9, top=shine, wear=strike, plate=15, holes=holes)))
    m.box("heel", (6.5, 14, 5.25), (8.5, 16.5, 10.75), Paint("mx_steel", 2, albedo=X.steel(seed=10, top=shine, plate=15)))
    # the horn drops below the face (the step a smith works soft metal on), then runs down to its tip while its belly
    # rises: three pieces, as before
    m.box("horn", (23.5, 13.75, 5.25), (26.5, 15.75, 10.75), Paint("mx_steel", 2, albedo=X.steel(seed=11, top=shine, wear=ridge(7), plate=15)))
    m.box("horn", (26.5, 14, 6.5), (28.75, 15.25, 9.5), Paint("mx_steel", 2, albedo=X.steel(seed=12, top=shine, wear=ridge(7), plate=15)))
    m.box("horn_tip", (28.75, 14.25, 7.25), (30.25, 15, 8.75), Paint("mx_steel", 2, albedo=X.steel(seed=13, top=lambda c: ("mx_polish", 3), plate=15)))

    m.group("ring")
    # a gold square ring on the face: the stone floats over it; its four mitre joints show
    ring_gold = Paint("mx_gold", 2, albedo=X.gold(seed=14, axis=0, joints=[(14, 6), (18, 6), (14, 10), (18, 10)]))
    m.box("ring", (13.5, 16.5, 5.5), (18.5, 17.25, 6.5), ring_gold)
    m.box("ring", (13.5, 16.5, 9.5), (18.5, 17.25, 10.5), ring_gold)
    m.box("ring", (13.5, 16.5, 6.5), (14.5, 17.25, 9.5), ring_gold)
    m.box("ring", (17.5, 16.5, 6.5), (18.5, 17.25, 9.5), ring_gold)
    gem = Paint("mx_gem", 2, glow=True, albedo=X.gem())
    m.box("ring_gem", (15.5, 16.5, 4.75), (16.5, 15.5 + 1.5, 5.25), gem)

    m.group("brazier")
    rubbed = lambda c: c.face == "up" and (c.v == 0 or c.u == 0)
    m.box("bowl", (25, 3, 9.5), (30, 5.5, 14), Paint("mx_iron", 2, albedo=X.iron(seed=15, rim=rubbed, lip=True)))
    m.box("coals", (25.5, 5.5, 10), (29.5, 6, 13.5), Paint("mx_ember", 1, glow=True, albedo=X.coals(seed=16)))
    m.box("ember", (26.5, 6, 11), (28.5, 6.75, 12.5), Paint("mx_ember", 5, glow=True, albedo=X.ember(seed=17)))

    m.group("post")
    # a little stone post at the left end with a violet crystal on it (the bench's lamp): stacked drums of stone
    drums = lambda c: ("mx_vstone", 2 if c.face in ("up", "down") else (2, 2, 3, 3, 2)[max(0, min(4, c.i[1] - 4))])
    m.box("post", (2.5, 3, 6), (5, 4, 8.5), Paint("mx_vstone", 1, albedo=lambda c: ("mx_vstone", 1)))
    m.box("post", (3, 4, 6.5), (4.5, 9, 8), Paint("mx_vstone", 2, albedo=drums))
    m.box("post_cap", (2.75, 9, 6.25), (4.75, 9.5, 8.25), Paint("mx_gold", 2, albedo=X.gold(seed=18, axis=0)))
    m.box("post_gem", (3.1, 9.5, 6.6), (4.4, 12, 7.9), gem, rotation=("y", 45, (3.75, 9.5, 7.25)))
    m.box("post_gem", (3.4, 12, 6.9), (4.1, 13, 7.6), gem, rotation=("y", 45, (3.75, 9.5, 7.25)))
    return display(m, (2, 1, 1), 0)


# ================================================================================================
# 망치 (held, upright: handle along +y on x = 8, z = 8)
# ================================================================================================

GRIP = (0.0, -2.0, 0.0)     # the hand, relative to the model centre (8, 8, 8)


def _upright(base):
    out = {k: {kk: list(vv) for kk, vv in v.items()} for k, v in base.items()}
    for ctx, d in (("thirdperson_righthand", -45), ("firstperson_righthand", -45), ("thirdperson_lefthand", 45), ("firstperson_lefthand", 45)):
        out[ctx]["rotation"][2] += d
    return out


def mythic_hammer():
    m = BModel("mythic_hammer", floor=None)
    m.group("handle")
    m.box("pommel", (6.5, -4.5, 6.5), (9.5, -2.5, 9.5), GOLD)
    m.box("pommel_gem", (7.25, -5, 7.25), (8.75, -4.5, 8.75), GEM_V)
    m.box("grip", (6.9, -2.5, 6.9), (9.1, 6, 9.1), LEATHER)
    for y in (-1, 1.5, 4):
        m.box("wrap", (6.75, y, 6.75), (9.25, y + 0.75, 9.25), Paint("leather", 1, noise=0))
    m.box("shaft", (7.1, 6, 7.1), (8.9, 19, 8.9), SHAFT)
    m.box("collar", (6.6, 18, 6.6), (9.4, 19.5, 9.4), GOLD_D)

    m.group("head")
    x0, x1, y0, y1, z0, z1 = -1.5, 17.5, 19.5, 27.5, 4.5, 11.5
    m.box("head", (x0 + 1.5, y0, z0), (x1 - 1.5, y1, z1), ANVIL, faces={"up": ANVIL_L})
    for (a, b) in ((x0 + 2.25, x0 + 3.5), (x1 - 3.5, x1 - 2.25)):
        m.box("band", (a, y0 - 0.25, z0 - 0.25), (b, y1 + 0.25, z1 + 0.25), GOLD)
    m.box("cap", (x0, y0 + 0.75, z0 + 0.75), (x0 + 1.5, y1 - 0.75, z1 - 0.75), STEEL)
    m.box("cap", (x1 - 1.5, y0 + 0.75, z0 + 0.75), (x1, y1 - 0.75, z1 - 0.75), STEEL)
    for (za, zb) in ((z0 - 0.4, z0), (z1, z1 + 0.4)):
        m.box("gem_rim", (5.75, 21.75, za), (10.25, 25.25, zb), GOLD_D)
    for (za, zb) in ((z0 - 0.75, z0 - 0.4), (z1 + 0.4, z1 + 0.75)):
        m.box("gem", (6.5, 22.5, za), (9.5, 24.5, zb), GEM_V)
    m.box("wedge", (6.75, y1, 7), (9.25, y1 + 0.5, 9), GOLD_D)

    base = _upright(presets.HANDHELD)
    held = presets.enlarged(base, {"thirdperson_righthand": 1.3 / 0.85, "thirdperson_lefthand": 1.3 / 0.85,
                                   "firstperson_righthand": 0.9 / 0.68, "firstperson_lefthand": 0.9 / 0.68}, GRIP)
    m.display = {
        **held,
        "gui": {"rotation": [0, 0, -45], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
        "ground": {"rotation": [0, 0, -45], "translation": [0, 2, 0], "scale": [0.4, 0.4, 0.4]},
        "fixed": {"rotation": [0, 180, -45], "translation": [0, 0, 0], "scale": [0.55, 0.55, 0.55]},
    }
    return m


# ================================================================================================
# 신화의 원석 0..5
# ================================================================================================

# per look: (ramp, base step, inner glow ramp or None, sparkle)
STONES = [
    ("pearl", 2, False),        # +0~4 흰색
    ("slime", 2, False),        # +5~9 초록
    ("sapphire", 2, True),      # +10~14 파랑
    ("magic", 2, True),         # +15~19 보라
    ("topaz", 2, True),         # +20~24 금색
    ("ruby", 2, True),          # +25 붉은 무지개
]
RAINBOW = (("ruby", 4), ("topaz", 4), ("slime", 4), ("glow_cyan", 4), ("sapphire", 4), ("magic", 4))


def _crystal(ramp, base, rainbow=False):
    """Decal for a crystal's sides: a bright streak down the left of each face, a dark right edge, a pale tip; the
    +25 stone gets a rainbow streak that climbs through six colours."""
    def decal(c):
        if c.face in ("up", "down"):
            return (ramp, min(base + 2, 5)) if c.face == "up" else None
        a = 0 if c.face in ("north", "south") else 2
        u = c.p[a] - c.lo[a]
        w = c.hi[a] - c.lo[a]
        if c.face in ("south", "west"):
            u = w - u
        if u < 0.75:
            if rainbow:
                return RAINBOW[int(c.p[1] * 1.5) % len(RAINBOW)]
            return (ramp, min(base + 2, 5))
        if u > w - 0.6:
            return (ramp, max(base - 1, 0))
        return None
    return decal


def _rock(c):
    """Decal for the rough stone the crystals grow from: a few gold flecks."""
    h = (c.i[0] * 7 + c.i[1] * 13 + c.i[2] * 5) % 17
    return ("gold", 4) if h == 0 else None


ROCK = Paint("stone", 1, "stone", noise=0.08, decal=_rock)
ROCK_D = Paint("stone", 0, "stone", noise=0.08, decal=_rock)


def _spire(m, name, x, z, y0, w, h, p, tip, rotation=None):
    """One crystal: a square column with a two-step point, upright or leaning (rotation)."""
    def turned(o):
        return rotation or None
    hw = w / 2
    m.box(name, (x - hw, y0, z - hw), (x + hw, y0 + h, z + hw), p, rotation=turned((x, y0, z)))
    t1 = hw * 0.62
    m.box(name + "_tip", (x - t1, y0 + h, z - t1), (x + t1, y0 + h + w * 0.55, z + t1), tip, rotation=turned((x, y0, z)))
    t2 = hw * 0.28
    m.box(name + "_point", (x - t2, y0 + h + w * 0.55, z - t2), (x + t2, y0 + h + w * 0.95, z + t2), tip,
          rotation=turned((x, y0, z)))


def mythic_stone(i):
    """신화의 원석: a cluster of crystals growing out of a rough gold-flecked stone, one tall spire and three smaller ones."""
    ramp, base, lit = STONES[i]
    m = BModel(f"mythic_stone_{i}", floor=None)
    rb = i == 5
    p = Paint(ramp, base, noise=0.02, glow=lit, decal=_crystal(ramp, base, rb))
    pd = Paint(ramp, max(base - 1, 0), noise=0.02, glow=lit, decal=_crystal(ramp, max(base - 1, 0), rb))
    tip = Paint(ramp, min(base + 1, 5), noise=0.02, glow=lit, decal=_crystal(ramp, min(base + 1, 5), rb))

    m.group("rock")
    m.box("rock", (3.5, 0, 4), (12.5, 3, 12), ROCK)
    m.box("rock", (4.5, 3, 5), (11, 4.25, 11), ROCK)
    m.box("rock", (10.5, 0, 9), (13.5, 2, 13), ROCK_D)
    m.box("rock", (2.5, 0, 3), (6, 1.75, 7), ROCK_D)

    m.group("crystals")
    _spire(m, "spire", 8, 8, 3.5, 4, 8.5, p, tip)
    # leaning ones: turned about z or x, so they splay out from the middle
    _spire(m, "left", 11.25, 7.5, 2.5, 2.75, 4.5, pd, tip, rotation=("z", -22.5, (11.25, 2.5, 7.5)))
    _spire(m, "right", 4.75, 8.5, 2.5, 2.5, 4.0, pd, tip, rotation=("z", 22.5, (4.75, 2.5, 8.5)))
    _spire(m, "front", 8.5, 4.75, 2.5, 2.25, 3.25, p, tip, rotation=("x", 22.5, (8.5, 2.5, 4.75)))
    _spire(m, "back", 7, 11.25, 2.75, 2.0, 2.5, pd, tip, rotation=("x", -22.5, (7, 2.75, 11.25)))
    m.display = {
        "gui": {"rotation": [20, 30, 0], "translation": [0, -1, 0], "scale": [1.0, 1.0, 1.0]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
        "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
        "head": {"rotation": [0, 0, 0], "translation": [0, 14, 0], "scale": [0.8, 0.8, 0.8]},
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2.5, 1], "scale": [0.45, 0.45, 0.45]},
        "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 2.5, 1], "scale": [0.45, 0.45, 0.45]},
        "firstperson_righthand": {"rotation": [0, -20, 0], "translation": [1.5, 3, 0], "scale": [0.5, 0.5, 0.5]},
        "firstperson_lefthand": {"rotation": [0, 20, 0], "translation": [1.5, 3, 0], "scale": [0.5, 0.5, 0.5]},
    }
    return m


# ================================================================================================
# 메아리 결계석 (item) and its shield
# ================================================================================================

def _veins(c):
    h = (c.i[0] * 11 + c.i[2] * 7 + c.i[1] * 3) % 17
    return ("glow_cyan", 2) if h == 0 else None


def echo_ward():
    m = BModel("echo_ward", floor=None)
    shard = Paint("glow_cyan", 2, noise=0.04, glow=True, decal=_crystal("glow_cyan", 2))
    shard_d = Paint("sapphire", 1, noise=0.04, glow=True, decal=_crystal("glow_cyan", 1))
    m.group("stone")
    m.box("disk", (2.5, 0, 3.5), (13.5, 3, 12.5), SCULK(decal=_veins))
    m.box("disk", (3.5, 0, 2.5), (12.5, 3, 13.5), SCULK(decal=_veins))
    m.box("rim", (4, 3, 4), (12, 3.5, 12), Paint("obsidian", 1, noise=0.05))
    m.group("shards")
    m.box("shard", (6.5, 3.5, 6.5), (9.5, 12.5, 9.5), shard)
    m.box("shard_tip", (7.25, 12.5, 7.25), (8.75, 14.5, 8.75), shard)
    m.box("shard_side", (4, 3.5, 7), (6, 8, 9), shard_d, rotation=("z", 22.5, (5, 3.5, 8)))
    m.box("shard_side", (10.5, 3.5, 6.5), (12, 7, 8.5), shard_d, rotation=("z", -22.5, (11, 3.5, 7.5)))
    m.display = {
        "gui": {"rotation": [25, 30, 0], "translation": [0, -1, 0], "scale": [0.95, 0.95, 0.95]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
        "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2.5, 1], "scale": [0.45, 0.45, 0.45]},
        "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 2.5, 1], "scale": [0.45, 0.45, 0.45]},
        "firstperson_righthand": {"rotation": [0, -20, 0], "translation": [1.5, 3, 0], "scale": [0.5, 0.5, 0.5]},
        "firstperson_lefthand": {"rotation": [0, 20, 0], "translation": [1.5, 3, 0], "scale": [0.5, 0.5, 0.5]},
    }
    return m


GLASS_LINE = (190, 255, 255, 215)
GLASS_FILL = (96, 214, 226, 52)


def _mesh(c):
    """Decal for a panel of the shield: a bright cyan frame round each panel on pale see-through teal (it reads as a
    faceted bubble)."""
    a = 0 if c.face in ("north", "south") else 2
    u, w = c.p[a] - c.lo[a], c.hi[a] - c.lo[a]
    v, h = c.p[1] - c.lo[1], c.hi[1] - c.lo[1]
    if u < 0.6 or u > w - 0.6 or v < 0.6 or v > h - 0.6:
        return _hex(*GLASS_LINE)
    return _hex(*GLASS_FILL)


def _oct(dx, dz):
    """Octagon 'radius' (apothem) of a point seen from the dome's axis."""
    return max(abs(dx), abs(dz), (abs(dx) + abs(dz)) / math.sqrt(2))


def _ring_mask(a_out, a_in):
    """Decal for a flat step of the dome: the glass only between two octagons, its outer edge bright, clear elsewhere."""
    def paint(c):
        r = _oct(c.p[0] - 8, c.p[2] - 8)
        if r > a_out or r < a_in:
            return _hex(0, 0, 0, 0)
        return _hex(*GLASS_LINE) if r > a_out - 0.7 else _hex(*GLASS_FILL)
    return paint


# bands of the dome, bottom to top: (y0, y1, apothem). A hemisphere of radius 11 around (8, 0, 8), drawn as stacked
# octagons of flat zero-thickness panels (two faces each), so the panel frames read as one see-through bubble.
DOME = ((0, 3, 10.9), (3, 5.5, 10.15), (5.5, 7.5, 8.9), (7.5, 9, 7.3), (9, 10.25, 5.35), (10.25, 11, 2.9))


def ward_dome():
    m = BModel("ward_dome", floor=None)
    glass = Paint("glow_cyan", 3, noise=0, light=False, glow=True, decal=_mesh)
    t = math.tan(math.radians(22.5))
    for k, (y0, y1, a) in enumerate(DOME):
        m.group(f"band{k}")
        h = a * t
        for turn in (None, ("y", 45, (8, y0, 8))):
            m.box("north", (8 - h, y0, 8 - a), (8 + h, y1, 8 - a), glass, rotation=turn)
            m.box("south", (8 - h, y0, 8 + a), (8 + h, y1, 8 + a), glass, rotation=turn)
            m.box("west", (8 - a, y0, 8 - h), (8 - a, y1, 8 + h), glass, rotation=turn)
            m.box("east", (8 + a, y0, 8 - h), (8 + a, y1, 8 + h), glass, rotation=turn)
        # the flat step from this band in to the next one (the last one is the cap)
        a_in = DOME[k + 1][2] if k + 1 < len(DOME) else 0
        step = Paint("glow_cyan", 3, noise=0, light=False, glow=True, decal=_ring_mask(a, a_in))
        m.box("step", (8 - a, y1, 8 - a), (8 + a, y1, 8 + a), step)
    m.display = {"fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
                 "gui": {"rotation": [20, 30, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]}}
    return m


# ================================================================================================
# 각인대 2x1x1 (machine, one look) and its rune ring
# ================================================================================================

def engraving_table(name="engraving_table_0"):
    m = BModel(name)
    m.group("frame")
    for x in (1.5, 28.5):
        for z in (1.5, 12.5):
            m.box("leg", (x, 0, z), (x + 2, 11, z + 2), WALNUT_V)
    m.box("apron", (1.5, 9, 1.5), (30.5, 11, 2.5), WALNUT)
    m.box("apron", (1.5, 9, 13.5), (30.5, 11, 14.5), WALNUT)
    m.box("shelf", (2.5, 3, 2.5), (29.5, 4, 13.5), WALNUT)
    m.box("crate", (4, 4, 4), (11, 8, 11), CRATE)
    for (x, ramp) in ((5, "glow_cyan"), (7.5, "magic"), (9, "glow_cyan")):
        m.box("crystal", (x, 8, 6), (x + 1.25, 10, 7.25), Paint(ramp, 3, noise=0, light=False, glow=True))
    m.box("book", (20, 4, 5), (27, 6, 11), Paint("wine", 2, noise=0.03), faces={"up": Paint("paper", 3, noise=0.02)})

    m.group("top")
    m.box("top", (0.5, 11, 0.5), (31.5, 14, 15.5), SLATE(decal=circle_top(16, 8, 7.0, 6.0)))
    for (x0, x1) in ((0.25, 0.75), (31.25, 31.75)):
        m.box("trim", (x0, 11, 0.25), (x1, 14.25, 15.75), GOLD_D)
    for (z0, z1) in ((0.25, 0.75), (15.25, 15.75)):
        m.box("trim", (0.75, 13.75, z0), (31.25, 14.25, z1), GOLD_D)

    m.group("desk")
    # a candle on a brass dish (left), an ink pot with a quill (right front), a chisel and a mallet (right back)
    m.box("dish", (2.5, 14, 2.5), (6.5, 14.5, 6.5), GOLD_D)
    m.box("candle", (3.75, 14.5, 3.75), (5.25, 18.5, 5.25), CANDLE)
    m.box("flame", (4.1, 18.5, 4.1), (4.9, 19.75, 4.9), FLAME)
    m.box("ink", (25, 14, 2.5), (28, 16.5, 5.5), INK)
    m.box("ink_neck", (25.75, 16.5, 3.25), (27.25, 17.25, 4.75), INK)
    m.box("quill", (26.25, 16.5, 3.75), (26.75, 23, 4.25), QUILL, rotation=("z", -22.5, (26.5, 16.5, 4)))
    m.box("chisel", (24, 14, 10.5), (30, 14.75, 11.25), STEEL, rotation=("y", 22.5, (27, 14, 11)))
    m.box("mallet_handle", (22.5, 14, 12.5), (28.5, 14.75, 13.25), WALNUT)
    m.box("mallet_head", (27.5, 14, 11.5), (30, 16, 14.25), WALNUT_V)
    return display(m, (2, 1, 1), 0)


def engraving_table_rune():
    m = BModel("engraving_table_rune_0", floor=None)
    glow = Paint("magic", 3, noise=0, light=False, glow=True)
    chip = Paint("glow_cyan", 2, noise=0, light=False, glow=True)
    m.group("ring")
    ring(m, "ring", (8, 8), 14, 12.5, 7.85, 8.15, glow)
    # six glowing chips riding the ring, turned 45 degrees so they read as little diamonds
    for k in range(6):
        a = math.radians(30 + 60 * k)
        x, z = 8 + 6.6 * math.cos(a), 8 + 6.6 * math.sin(a)
        m.box("chip", (x - 0.6, 8.2, z - 0.6), (x + 0.6, 9.4, z + 0.6), chip, rotation=("y", 45, (x, 8, z)))
    m.display = {"fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]}}
    return m


ALL = {"enhance_bench": enhance_bench, "mythic_hammer": mythic_hammer, "echo_ward": echo_ward, "ward_dome": ward_dome,
       "engraving_table_0": engraving_table, "engraving_table_rune_0": engraving_table_rune,
       "engraving_table": lambda: engraving_table("engraving_table")}
ALL.update({f"mythic_stone_{i}": (lambda i=i: mythic_stone(i)) for i in range(len(STONES))})
