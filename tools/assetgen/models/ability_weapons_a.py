"""
능력자 대전 weapons, roster A (frost thunder smith archer venom bomber). The frame, scale rule and helpers are those of
models/ability_weapons.py (read its header): upright along +y on the axis x = z = 8, the hand at GRIP_Y, the edge to
-x, flat faces north / south; the big ones drawn large and shrunk about the grip by their K.

    ability_weapon_frost    고드름 지팡이  heavy: a silver staff as tall as its holder, blue ice shards set along it, a
                                          crown of icicle crystals round a glowing frost core, icicles hanging under it
    ability_weapon_thunder  뇌신의 창      heavy: a long dark spear wound with copper, lightning-bolt wings at the socket,
                                          a broad steel leaf head with a glowing yellow zigzag down it
    ability_weapon_smith    대장 망치      heavy: a long leather-wrapped haft under a head as big as a chest: an anvil-
                                          shaped block of iron, one striking face glowing red-hot, a horn on the other
    ability_weapon_archer   사냥꾼의 활    medium: a recurved ebony bow, green-fletched arrow on the string, gold tips
    ability_weapon_venom    독침 단검      light: two fangs from one bone hilt, green venom glowing in their grooves
    ability_weapon_bomber   화약 망치      heavy: a powder keg on a haft (staves, iron hoops, a red band), a lit fuse
                                          spitting a glowing spark

    python3 tools/assetgen/ability_art.py --weapons
    python3 tools/assetgen/toys_preview.py out.png --module ability_weapons_a
"""

# filled at the bottom; defined first so that importing this module on its own (toys_preview --module) survives
# ability_weapons importing it back half-way
ALL, ROWS = {}, []

from models.ability_weapons import (  # noqa: E402  # noqa: F401
    BLACK, C, EMBER, GOLD, IRON, LEATHER, SILVER, STEEL, WOOD, Shrunk, MModel, P_EMBER, P_EMBER_HOT, P_GOLD, P_IRON,
    P_IRON_DARK, P_LEATHER, P_WOOD, P_SILVER, P_SILVER_DARK, P_STEEL, P_STEEL_DARK, _bevel, _crystal, _glow, _grain, _hex, _sized,
    _wrap, paint, round_y, round_z,
)

ICE = _hex("#123a63", "#1f5d93", "#3d8fd0", "#7fd4ff", "#bfeaff", "#eefaff", "#ffffff")
FROSTC = _hex("#4fb6f0", "#9fe3ff", "#d8f6ff", "#ffffff", "#ffffff")
VOLT = _hex("#9c8a10", "#d8cc2a", "#f4f06b", "#fffbb0", "#ffffff")
COPPER = _hex("#3a1a0c", "#6a3417", "#9a5226", "#c8743a", "#e8a066", "#ffd0a0")
SPEARWOOD = _hex("#0d0b10", "#17131c", "#221c29", "#2f2738", "#41364c")
EBONY = _hex("#0b0806", "#16100c", "#221812", "#30231a", "#433226")
LEAF = _hex("#2e5016", "#4c7d22", "#6fa534", "#8bc34a", "#b5e27a", "#e2f7c4")
BONE = _hex("#6b5f48", "#948467", "#bcae8c", "#ddd2b3", "#f3ecd8")
VENOM = _hex("#1f5a1a", "#33912a", "#6fd34b", "#b5f27e", "#ecffd6")
KEG = _hex("#2a160a", "#432512", "#603719", "#7d4b22", "#9c6430", "#bf8546")
RED = _hex("#4a0b0b", "#7a1414", "#a82020", "#d03a2a", "#ee6a50")
CORD = _hex("#2a2218", "#4a3c2a", "#6e5c40", "#93805c")

P_ICE = paint("awa_ice", _crystal, ICE, 3)
P_ICE_DEEP = paint("awa_ice_deep", _crystal, ICE, 2)
P_ICE_PALE = paint("awa_ice_pale", _crystal, ICE, 4)
P_FROST = paint("awa_frost", _glow, FROSTC, 1, glow=True)
P_VOLT = paint("awa_volt", _glow, VOLT, 2, glow=True)
P_COPPER = paint("awa_copper", _bevel, COPPER, 3)
P_COPPER_WRAP = paint("awa_copper_wrap", _wrap, COPPER, 3)
P_SPEARWOOD = paint("awa_spearwood", _grain, SPEARWOOD, 3)
P_EBONY = paint("awa_ebony", _grain, EBONY, 3)
P_EBONY_DARK = paint("awa_ebony_dark", _bevel, EBONY, 2)
P_LEAF = paint("awa_leaf", _bevel, LEAF, 3)
P_LEAF_LIGHT = paint("awa_leaf_light", _bevel, LEAF, 4)
P_BONE = paint("awa_bone", _bevel, BONE, 3)
P_BONE_WRAP = paint("awa_bone_wrap", _wrap, BONE, 2)
P_VENOM = paint("awa_venom", _glow, VENOM, 2, glow=True)
P_KEG = paint("awa_keg", _grain, KEG, 3)
P_KEG_DARK = paint("awa_keg_dark", _grain, KEG, 2)
P_RED = paint("awa_red", _bevel, RED, 3)
P_CORD = paint("awa_cord", _wrap, CORD, 2)
P_STRING = paint("awa_string", _bevel, BONE, 4, noise=0.02)
P_IRON_LIGHT = paint("awa_iron_light", _bevel, IRON, 4)


# ================================================================================================
# 고드름 지팡이: heavy, a staff as tall as its holder
# ================================================================================================

STAFF_K = 0.54


def ability_weapon_frost():
    m = Shrunk("ability_weapon_frost", STAFF_K)
    m.group("shaft")
    round_y(m, "butt", 6, 10, 6, 10, -21, -18, P_SILVER, 1)
    m.box("butt_icicle", (7.1, -24.5, 7.1), (8.9, -21, 8.9), P_ICE_PALE)
    round_y(m, "shaft", 6.4, 9.6, 6.4, 9.6, -18, 35, P_SILVER_DARK, 0.75)
    round_y(m, "grip", 6.0, 10.0, 6.0, 10.0, -3, 7, P_LEATHER, 0.75)
    for y in (-4.5, 7, 18.5, 28):
        round_y(m, "band", 5.6, 10.4, 5.6, 10.4, y, y + 1.5, P_SILVER, 1)
    # ice shards set into the shaft between the bands, alternating sides, leaning up
    for (y, side) in ((11, -1), (14.5, 1), (22, 1), (25, -1)):
        x0 = 9.2 if side > 0 else 4.3
        m.box("shard", (x0, y, 7.3), (x0 + 2.5, y + 3.5, 8.7), P_ICE, rotation=("z", -22.5 * side, (C + side * 1.6, y, C)))
    m.group("head")
    round_y(m, "collar", 5.2, 10.8, 5.2, 10.8, 35, 37.5, P_SILVER, 1.25)
    round_y(m, "cup", 3.5, 12.5, 3.5, 12.5, 37.5, 40, P_SILVER_DARK, 1.75)
    # hanging icicles under the cup's rim
    for (x, z, top, low) in ((3.8, 7.3, 38, 33), (11.1, 7.6, 38, 34), (7.4, 3.8, 38, 34.5), (7.5, 11.1, 38, 33.5)):
        m.box("icicle", (x, low, z), (x + 1.1, top, z + 1.1), P_ICE_PALE)
    # the frost core: a white-blue light in a cage of crystals
    m.box("core", (5.5, 40, 5.5), (10.5, 47, 10.5), P_FROST)
    m.box("spire", (6.5, 47, 6.5), (9.5, 54, 9.5), P_ICE_PALE)
    m.box("spire_tip", (7.3, 54, 7.3), (8.7, 56.5, 8.7), P_FROST)
    for (sx, sz, h, mat) in ((-1, 0, 12, P_ICE), (1, 0, 11, P_ICE_DEEP), (0, -1, 10, P_ICE_DEEP), (0, 1, 9.5, P_ICE)):
        x, z = C + sx * 4.2, C + sz * 4.2
        axis, ang = ("z", 22.5 * sx) if sx else ("x", -22.5 * sz)
        m.box("crystal", (x - 1.3, 39.5, z - 1.3), (x + 1.3, 39.5 + h, z + 1.3), mat, rotation=(axis, ang, (x, 39.5, z)))
    for (sx, sz) in ((-1, -1), (1, 1), (1, -1), (-1, 1)):
        x, z = C + sx * 3.6, C + sz * 3.6
        m.box("chip", (x - 0.7, 40, z - 0.7), (x + 0.7, 45, z + 0.7), P_ICE_PALE, rotation=("y", 45, (x, 40, z)))
    return _sized(m, 1.35, 1.05)


# ================================================================================================
# 뇌신의 창: heavy, a long spear
# ================================================================================================

SPEAR_K = 0.475


def ability_weapon_thunder():
    m = Shrunk("ability_weapon_thunder", SPEAR_K)
    m.group("shaft")
    m.box("butt_spike", (7.1, -24, 7.1), (8.9, -20.5, 8.9), P_STEEL)
    round_y(m, "butt", 6.2, 9.8, 6.2, 9.8, -20.5, -18, P_COPPER, 0.75)
    round_y(m, "shaft", 6.6, 9.4, 6.6, 9.4, -18, 40, P_SPEARWOOD, 0.5)
    round_y(m, "grip", 6.2, 9.8, 6.2, 9.8, -3.5, 7.5, P_COPPER_WRAP, 0.75)
    for y in (-5, 8.5, 14, 19.5, 25, 30.5):
        round_y(m, "wind", 6.3, 9.7, 6.3, 9.7, y, y + 1, P_COPPER, 0.6)
    m.group("socket")
    round_y(m, "socket", 5.6, 10.4, 5.6, 10.4, 36, 41, P_STEEL_DARK, 1)
    round_y(m, "socket_ring", 5.2, 10.8, 5.2, 10.8, 40, 41.5, P_COPPER, 1.2)
    # lightning-bolt wings out of the socket, zig-zagging out and up
    for side in (-1, 1):
        steps = ((1.8, 37, 4.5, 39), (4.0, 38.5, 6.5, 41.5), (5.5, 41, 7.3, 42.5), (6.8, 42, 9.2, 46))
        for i, (a, y0, b, y1) in enumerate(steps):
            x0, x1 = (C + a, C + b) if side > 0 else (C - b, C - a)
            m.box("wing", (x0, y0, 7.45 + 0.05 * i), (x1, y1, 8.55 - 0.05 * i), P_VOLT)
    m.group("head")
    # a broad leaf blade: widening, then tapering to a long point
    blade = ((41.5, 44, 2.6), (44, 47, 3.6), (47, 51, 4.1), (51, 55, 3.6), (55, 58.5, 2.6), (58.5, 61.5, 1.6), (61.5, 64, 0.8))
    for i, (y0, y1, half) in enumerate(blade):
        m.box("blade", (C - half + 0.6, y0, 7.3), (C + half - 0.6, y1, 8.7), P_STEEL)
        m.box("edge", (C - half, y0, 7.5), (C - half + 0.6, y1, 8.5), P_SILVER)
        m.box("edge", (C + half - 0.6, y0, 7.5), (C + half, y1, 8.5), P_SILVER)
    # the glowing zigzag down the middle of both faces
    zig = ((42, 45.5, -0.6), (45, 48.5, 0.4), (48, 51.5, -0.6), (51, 54.5, 0.4), (54, 57.5, -0.4), (57, 60, 0.2))
    for i, (y0, y1, dx) in enumerate(zig):
        z0 = 7.12 if i % 2 else 7.16
        m.box("bolt", (C + dx - 0.55, y0, z0), (C + dx + 0.55, y1, 16 - z0), P_VOLT)
    return _sized(m, 1.4, 1.05)


# ================================================================================================
# 대장 망치: heavy, a head as big as a chest
# ================================================================================================

HAMMER_K = 0.55


def ability_weapon_smith():
    m = Shrunk("ability_weapon_smith", HAMMER_K)
    m.group("haft")
    round_y(m, "pommel", 5.8, 10.2, 5.8, 10.2, -10, -7.5, P_IRON, 1)
    round_y(m, "haft", 6.5, 9.5, 6.5, 9.5, -7.5, 30, P_WOOD, 0.6)
    round_y(m, "grip", 6.1, 9.9, 6.1, 9.9, -6.5, 9, P_LEATHER, 0.75)
    round_y(m, "grip_cap", 5.9, 10.1, 5.9, 10.1, 9, 10.5, P_IRON, 0.75)
    for y in (16, 22):
        round_y(m, "strap", 6.2, 9.8, 6.2, 9.8, y, y + 1.2, P_IRON_DARK, 0.6)
    m.group("head")
    # the block: an anvil's body on its side, wider at the striking face
    m.box("eye", (5.2, 28, 5.2), (10.8, 30.5, 10.8), P_IRON_DARK)
    m.box("body", (-1, 30.5, 2.5), (17, 41, 13.5), P_IRON_LIGHT)
    m.box("top_plate", (-2, 41, 2), (16, 43.5, 14), P_IRON_DARK)
    m.box("band", (6, 30.2, 2.2), (10, 41.2, 13.8), P_COPPER)
    # the striking face (-x): a thick plate, red-hot, glowing
    m.box("face", (-4.5, 29.5, 1.5), (-1, 43, 14.5), P_IRON_DARK)
    m.box("hot", (-5.5, 31, 3), (-4.5, 41.5, 13), P_EMBER)
    m.box("hot_core", (-5.8, 33.5, 5.5), (-5.5, 39, 10.5), P_EMBER_HOT)
    # the back: an anvil horn tapering out
    m.box("horn", (17, 33, 4.5), (20.5, 41, 11.5), P_IRON_LIGHT)
    m.box("horn", (20.5, 35, 5.75), (23.5, 40.5, 10.25), P_IRON)
    m.box("horn_tip", (23.5, 37, 7), (25.5, 40, 9), P_IRON_DARK)
    for (x, z) in ((1, 2.2), (14, 2.2), (1, 13.3), (14, 13.3)):
        m.box("rivet", (x, 39, z - 0.3), (x + 1.2, 40.2, z + 0.5), P_SILVER)
    return _sized(m, 1.4, 1.05)


# ================================================================================================
# 사냥꾼의 활: medium, a recurved bow with an arrow nocked
# ================================================================================================

BOW_K = 0.48


def ability_weapon_archer():
    """Held with the bow upright in the world: in this frame its limbs run along x (the held pose turns x upright),
    sweeping back (-y, towards the archer) to recurved tips, the string behind, the nocked arrow along +y (forward)."""
    m = Shrunk("ability_weapon_archer", BOW_K)
    m.group("riser")
    m.box("riser", (3.5, 0.5, 7), (12.5, 4, 9), P_EBONY_DARK)
    m.box("grip", (5.5, 0.2, 6.7), (10.5, 4.3, 9.3), P_LEATHER)
    m.box("shelf", (8.6, 4, 7.25), (10, 5.5, 8.75), P_EBONY_DARK)
    m.group("limbs")
    # out from the riser each limb sweeps back (-y) further the farther it goes; the tips curl forward again
    limb = ((12.5, 16.5, 0.6, 3.0), (16.5, 20, 1.4, 2.7), (20, 23, 2.6, 2.4), (23, 25.5, 4.0, 2.1), (25.5, 27.5, 5.6, 1.8), (27.5, 29.5, 7.4, 1.6))
    for sx in (1, -1):
        for i, (a, b, back, w) in enumerate(limb):
            x0, x1 = (a, b) if sx > 0 else (16 - b, 16 - a)
            y1 = 4 - back
            m.box("limb", (x0, y1 - w, 7.25), (x1, y1, 8.75), P_EBONY if i % 2 else P_EBONY_DARK)
        xt0, xt1 = (29.5, 31.5) if sx > 0 else (-15.5, -13.5)
        m.box("tip", (xt0, -5.4, 7.4), (xt1, -2.6, 8.6), P_EBONY)
        xc0, xc1 = (31.5, 32.5) if sx > 0 else (-16.5, -15.5)
        m.box("tip_cap", (xc0, -4.9, 7.5), (xc1, -3.1, 8.5), P_GOLD)
    m.group("string")
    m.box("string", (-15, -7.2, 7.8), (31, -6.8, 8.2), P_STRING)
    m.group("arrow")
    # the arrow nocked at the string's middle, along the riser's shelf, its head well past the bow
    m.box("shaft", (9.0, -6.8, 7.65), (9.7, 13, 8.35), P_STRING)
    m.box("head", (8.6, 13, 7.55), (10.1, 16, 8.45), P_STEEL)
    m.box("head_tip", (9.05, 16, 7.7), (9.65, 17.5, 8.3), P_SILVER)
    for dx in (1, -1):
        x0, x1 = (9.7, 11) if dx > 0 else (7.7, 9.0)
        m.box("fletch", (x0, -6.2, 7.75), (x1, -3.2, 8.25), P_LEAF if dx > 0 else P_LEAF_LIGHT)
    m = _sized(m, 1.15, 1.0)
    # own eyes: stood upright at the right of the screen, the arrow pointing in (as the vanilla bow is seen)
    for ctx, sg in (("firstperson_righthand", 1), ("firstperson_lefthand", -1)):
        d = m.display[ctx]
        d["rotation"][2] += sg * 90
        d["translation"] = [round(d["translation"][0] - 2.5, 3), round(d["translation"][1] + 5.5, 3), d["translation"][2]]
    return m


# ================================================================================================
# 독침 단검: light, two fangs from one hilt
# ================================================================================================

def ability_weapon_venom():
    m = MModel("ability_weapon_venom")
    m.group("hilt")
    m.box("pommel", (6.9, -4.5, 6.9), (9.1, -2.5, 9.1), P_VENOM, rotation=("y", 45, (C, -3.5, C)))
    round_y(m, "grip", 6.8, 9.2, 6.8, 9.2, -2.5, 4.5, P_BONE_WRAP, 0.5)
    m.box("guard", (4, 4.5, 6.9), (12, 6, 9.1), P_BONE)
    m.box("guard_knob", (3, 4.75, 7.25), (4, 6.75, 8.75), P_BONE)
    m.box("guard_knob", (12, 4.75, 7.25), (13, 6.75, 8.75), P_BONE)
    m.box("gem", (7.2, 4.9, 6.6), (8.8, 6.4, 9.4), P_VENOM)
    m.group("fangs")
    # two thin curved fangs, leaning apart then hooking in, a glowing groove down each
    for side in (-1, 1):
        steps = ((6, 9.5, 1.9, 1.5), (9.5, 12.5, 2.2, 1.3), (12.5, 15, 2.3, 1.1), (15, 17, 2.1, 0.9), (17, 18.5, 1.6, 0.6))
        for i, (y0, y1, off, half) in enumerate(steps):
            cx = C + side * off
            m.box("fang", (cx - half, y0, 7.5), (cx + half, y1, 8.5), P_STEEL if i % 2 else P_STEEL_DARK)
            if i < 4:
                m.box("groove", (cx - 0.3, y0 + 0.2, 7.4), (cx + 0.3, y1 - 0.2, 8.6), P_VENOM)
        m.box("fang_tip", (C + side * 1.2 - 0.3, 18.5, 7.7), (C + side * 1.2 + 0.3, 19.8, 8.3), P_VENOM)
    # a drop of venom hanging off one guard knob
    m.box("drop", (2.95, 3.6, 7.6), (3.75, 4.75, 8.4), P_VENOM)
    return _sized(m, 1.0, 1.0)


# ================================================================================================
# 화약 망치: heavy, a powder keg for a head
# ================================================================================================

KEG_K = 0.55


def ability_weapon_bomber():
    m = Shrunk("ability_weapon_bomber", KEG_K)
    m.group("haft")
    round_y(m, "pommel", 5.8, 10.2, 5.8, 10.2, -9, -6.5, P_IRON, 1)
    round_y(m, "haft", 6.5, 9.5, 6.5, 9.5, -6.5, 27, P_WOOD, 0.6)
    round_y(m, "grip", 6.1, 9.9, 6.1, 9.9, -5.5, 8.5, P_CORD, 0.75)
    round_y(m, "collar", 5.6, 10.4, 5.6, 10.4, 24, 27.5, P_IRON_DARK, 0.9)
    m.group("keg")
    # the keg lies across the haft (its axis along x): an octagon drum of staves, bulging in the middle
    for (x0, x1, r, mat) in ((-4, -1.5, 6.0, P_KEG_DARK), (-1.5, 4, 7.0, P_KEG), (4, 12, 7.6, P_KEG), (12, 17.5, 7.0, P_KEG), (17.5, 20, 6.0, P_KEG_DARK)):
        cy, cz, cut = 34.5, C, r * 0.42
        m.box("stave", (x0, cy - r + cut, cz - r), (x1, cy + r - cut, cz + r), mat)
        m.box("stave", (x0, cy - r, cz - r + cut), (x1, cy - r + cut, cz + r - cut), mat)
        m.box("stave", (x0, cy + r - cut, cz - r + cut), (x1, cy + r, cz + r - cut), mat)
    for (x0, x1, r, mat) in ((-1.9, -0.9, 7.25, P_IRON), (16.9, 17.9, 7.25, P_IRON), (6.3, 9.7, 7.85, P_RED)):
        cy, cz, cut = 34.5, C, r * 0.42
        m.box("hoop", (x0, cy - r + cut, cz - r), (x1, cy + r - cut, cz + r), mat)
        m.box("hoop", (x0, cy - r, cz - r + cut), (x1, cy - r + cut, cz + r - cut), mat)
        m.box("hoop", (x0, cy + r - cut, cz - r + cut), (x1, cy + r, cz + r - cut), mat)
    # the ends: a lid of planks with an iron rim (the striking face is -x)
    m.box("lid", (-5, 30.5, 4), (-4, 38.5, 12), P_KEG_DARK)
    m.box("lid", (20, 30.5, 4), (21, 38.5, 12), P_KEG_DARK)
    # the fuse out of the top, a glowing spark at its end
    m.box("bung", (6.5, 41.5, 6.5), (9.5, 43, 9.5), P_IRON_DARK)
    m.box("fuse", (7.4, 43, 7.4), (8.6, 46.5, 8.6), P_CORD)
    m.box("fuse", (8.6, 45.5, 7.4), (11, 46.7, 8.6), P_CORD)
    m.box("fuse", (11, 46.5, 7.4), (12.2, 49, 8.6), P_CORD)
    m.box("spark", (10.6, 49, 7), (12.6, 51, 9), P_EMBER_HOT)
    m.box("spark_ray", (11.35, 51, 7.75), (11.85, 52.5, 8.25), P_EMBER)
    m.box("spark_ray", (12.6, 49.75, 7.75), (13.8, 50.25, 8.25), P_EMBER)
    m.box("spark_ray", (9.4, 49.75, 7.75), (10.6, 50.25, 8.25), P_EMBER)
    return _sized(m, 1.4, 1.05)


ALL.update({f.__name__: f for f in (ability_weapon_frost, ability_weapon_thunder, ability_weapon_smith, ability_weapon_archer, ability_weapon_venom,
                               ability_weapon_bomber)})

ROWS.extend([("ability_weapon_frost", "고드름 지팡이 (무거움: 키만 한 지팡이)"), ("ability_weapon_thunder", "뇌신의 창 (무거움: 긴 창)"),
        ("ability_weapon_smith", "대장 망치 (무거움: 몸통만 한 머리)"), ("ability_weapon_archer", "사냥꾼의 활 (중간)"),
        ("ability_weapon_venom", "독침 단검 (가벼움)"), ("ability_weapon_bomber", "화약 망치 (무거움: 화약통 머리)")])

TITLE = "능력자 대전 무기 (A)"
