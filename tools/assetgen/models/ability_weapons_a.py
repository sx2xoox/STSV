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
from models.toys import GRIP, GRIP_Y  # noqa: E402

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
    for y in (-5, 8.5, 23):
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


# The held views, worked out from the pose wanted rather than the sword's: the hand closes on the grip at the bow's
# middle (GRIP), the views turn the bow about it and move it so that the grip lands where the hand is (`at`, in the
# display's own frame: the vanilla bow's grip, in third person moved to the outer half of the fist).
#   third person   upright (vanilla's bow, held this way only while drawing, lies flat under the hanging arm): its top
#                  leaning 15 degrees forward and 12 out, its face turned 30 degrees to the front, so that from behind
#                  and from the front-right the curve, the string (behind) and the arrow (pointing forward) all show
#   first person   upright at the lower right, the top leaning 20 degrees in, turned 35 degrees so the string and the
#                  arrow (pointing in, towards the crosshair) show, clear of the middle of the screen
# A left hand gets the right hand's view mirrored, as the game mirrors it back (rotation y and z negated).
BOW_VIEWS = {
    "thirdperson_righthand": dict(rotation=[39.6, -55.1, -20.6], scale=1.0, at=(1.5, -0.5, -0.35)),
    "firstperson_righthand": dict(rotation=[26.0, -50.3, 32.4], scale=0.7, at=(0.63, 4.94, -0.9)),
}


def _bow_held(m):
    from stsv_assets.presets import _rot_xyz
    for ctx, v in BOW_VIEWS.items():
        r, s = _rot_xyz(v["rotation"]), v["scale"]
        t = [round(v["at"][i] - s * sum(r[i][j] * GRIP[j] for j in range(3)) + 0.0, 3) for i in range(3)]
        rx, ry, rz = v["rotation"]
        m.display[ctx] = {"rotation": [rx, ry, rz], "translation": t, "scale": [s, s, s]}
        m.display[ctx.replace("right", "left")] = {"rotation": [rx, -ry + 0.0, -rz + 0.0], "translation": list(t), "scale": [s, s, s]}
    return m


def ability_weapon_archer():
    """Built upright like the other weapons, the way the inventory sprite of a vanilla bow is drawn once turned onto its
    diagonal: the limbs along y about the grip (GRIP_Y), the riser's back and the arrow's head towards -x (a sword's
    edge), the limbs sweeping back to +x into recurved tips, the string across them at +x, the nocked arrow on the
    shelf above the hand, along -x, beside the riser (-z). Held as a bow, not a sword: _bow_held."""
    m = Shrunk("ability_weapon_archer", BOW_K)
    c = GRIP_Y
    m.group("riser")
    m.box("riser", (6.25, c - 4.5, 7), (9.75, c + 4.5, 9), P_EBONY_DARK)
    m.box("grip", (5.95, c - 4, 6.7), (10.05, c + 2.75, 9.3), P_LEATHER)
    m.box("shelf", (6.5, c + 3, 6.1), (9.5, c + 4, 7.25), P_EBONY_DARK)
    m.group("limbs")
    # out from the riser each limb sweeps back (+x, to the string) further the farther it goes; the tips curl forward again
    limb = ((4.5, 8.5, 0.6, 3.0), (8.5, 12, 1.4, 2.7), (12, 15, 2.6, 2.4), (15, 17.5, 4.0, 2.1), (17.5, 19.5, 5.6, 1.8), (19.5, 21.5, 7.4, 1.6))
    for sy in (1, -1):
        for i, (a, b, back, w) in enumerate(limb):
            y0, y1 = (c + a, c + b) if sy > 0 else (c - b, c - a)
            m.box("limb", (6.25 + back, y0, 7.25), (6.25 + back + w, y1, 8.75), P_EBONY if i % 2 else P_EBONY_DARK)
        y0, y1 = (c + 21.5, c + 23.5) if sy > 0 else (c - 23.5, c - 21.5)
        m.box("tip", (12.85, y0, 7.4), (15.65, y1, 8.6), P_EBONY)
        y0, y1 = (c + 23.5, c + 24.5) if sy > 0 else (c - 24.5, c - 23.5)
        m.box("tip_cap", (13.35, y0, 7.5), (15.15, y1, 8.5), P_GOLD)
    m.group("string")
    m.box("string", (15.45, c - 23, 7.8), (15.85, c + 23, 8.2), P_STRING)
    m.group("arrow")
    # nocked at the string's middle, resting on the shelf beside the riser, its head well past the bow
    ay = c + 4.35
    m.box("nock", (15.85, ay - 0.5, 6.2), (16.85, ay + 0.5, 7.0), P_LEAF)
    m.box("shaft", (-2.5, ay - 0.35, 6.25), (15.85, ay + 0.35, 6.95), P_STRING)
    m.box("head", (-5.5, ay - 0.75, 6.15), (-2.5, ay + 0.75, 7.05), P_STEEL)
    m.box("head_tip", (-7, ay - 0.3, 6.3), (-5.5, ay + 0.3, 6.9), P_SILVER)
    m.box("fletch", (11.5, ay + 0.35, 6.35), (14.5, ay + 1.75, 6.85), P_LEAF)
    m.box("fletch", (11.5, ay - 1.75, 6.35), (14.5, ay - 0.35, 6.85), P_LEAF_LIGHT)
    return _bow_held(_sized(m, 1.15, 1.0))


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


# ================================================================================================
# Effect models (ability_fx_*: shown by item displays through stsv:model/<name>, kit/Models.java). The pivot, model point
# (8, 8, 8), is where the display stands; "fixed" is identity (scale 1 = 16 units a block); the front is north (-z) and
# the renderer turns it to the display's yaw (a projectile's flight). Drawn about the pivot at 1 / k (BigA: one texel a
# drawn unit), enlarged by the display's scale in the game.
#
#     ability_fx_icicle     frost: a jagged spike of ice on the pivot, pointing up (+y), a glowing seam of frost
#                           inside, two small shards at its foot (the ultimate's spikes, crystals on the frozen)
#     ability_fx_fireball   pyro: a white-hot core in a shell of fire, tongues of flame streaming back (+z)
#     ability_fx_anvil      smith: a blacksmith's anvil standing on the pivot: a stepped foot, a waist, a long body with
#                           a horn out to -x and a red-hot glowing striking face on top
#     ability_fx_arrow      archer: an arrow along z, tip ahead (-z): a gold head, a birch shaft, green fletching
#     ability_fx_flask      venom: a round glass flask of glowing green poison, a neck, a cork, on its middle
#     ability_fx_keg        bomber: a powder keg on its middle: staves, iron hoops, a red band, a fuse and its spark
#     ability_fx_ring_<c>   a flat glowing shock-wave ring on the pivot (outer radius 15 drawn units), one per colour:
#                           frost, volt (thunder), hot (smith), fire (pyro, bomber), venom, leaf (archer)
# ================================================================================================

class BigA(Shrunk):
    """Every box placed k times as far from the pivot (8, 8, 8) as drawn (bx: corners relative to the pivot)."""

    def _p(self, p):
        return tuple(8 + self.k * (p[i] - 8) for i in range(3))

    def bx(self, name, a, b, mat, **kw):
        return self.box(name, tuple(8 + v for v in a), tuple(8 + v for v in b), mat, **kw)


def _fx(m, gui=0.4):
    m.display = {
        "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
        "gui": {"rotation": [25, 145, 0], "translation": [0, 0, 0], "scale": [gui, gui, gui]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [gui * 0.6] * 3},
        "head": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [gui] * 3},
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [gui * 0.6] * 3},
        "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [gui * 0.6] * 3},
    }
    return m


FLAMEC = _hex("#8a1d05", "#d2430c", "#ff7a2f", "#ffb347", "#ffe7a1", "#ffffff")
P_FLAME = paint("awa_flame", _glow, FLAMEC, 2, glow=True)
P_FLAME_HOT = paint("awa_flame_hot", _glow, FLAMEC, 3, glow=True)
P_FLAME_CORE = paint("awa_flame_core", _glow, FLAMEC, 4, glow=True)
P_ANVIL = paint("awa_anvil", _bevel, IRON, 2, noise=0.08)
P_ANVIL_TOP = paint("awa_anvil_top", _bevel, IRON, 3, noise=0.05)
HOTC = _hex("#6a1405", "#b8300c", "#ff5a1f", "#ff9a4a", "#ffd27a", "#ffffff")
P_HOT = paint("awa_hot", _glow, HOTC, 2, glow=True)
P_BIRCH = paint("awa_birch", _grain, _hex("#8c8466", "#b5ad8a", "#d6cfae", "#ece6cc", "#fbf8ea"), 2)
FLASKG = _hex("#1b3a40", "#2d5a62", "#4f8a92", "#8cc2c8", "#d4f0f2", "#ffffff")
P_FLASK = paint("awa_flask", _crystal, FLASKG, 3)
P_CORK = paint("awa_cork", _grain, _hex("#4a3320", "#6b4a2e", "#8f6a44", "#b08a5e"), 2)


def ability_fx_icicle():
    m = BigA("ability_fx_icicle", 0.5)
    m.group("spike")
    # tiers narrowing to a point, each offset a little (a jagged, grown look)
    tiers = ((0, 6, 5.0, 0, 0), (6, 13, 4.2, 0.6, -0.4), (13, 20, 3.3, -0.3, 0.5), (20, 26, 2.4, 0.4, 0.2), (26, 31, 1.5, -0.2, -0.3),
             (31, 35, 0.75, 0.1, 0))
    for i, (y0, y1, h, ox, oz) in enumerate(tiers):
        m.bx("tier", (ox - h, y0, oz - h), (ox + h, y1, oz + h), (P_ICE_DEEP, P_ICE, P_ICE, P_ICE_PALE, P_ICE_PALE, P_FROST)[i])
    # the frost seam inside, showing through on every side as a lit line
    m.bx("seam", (-0.6, 2, -5.2), (0.6, 24, 5.2), P_FROST)
    m.bx("seam", (-5.2, 4.5, -0.6), (5.2, 18.5, 0.6), P_FROST)
    # shards at the foot
    m.bx("shard", (4.5, 0.25, -2.5), (7.5, 9, 0.5), P_ICE_PALE)
    m.bx("shard_tip", (5.25, 9, -1.75), (6.75, 12, -0.25), P_ICE_PALE)
    m.bx("shard", (-7, 0.5, 1), (-4.5, 7, 3.5), P_ICE)
    m.bx("shard_tip", (-6.4, 7, 1.6), (-5.1, 9.5, 2.9), P_ICE_PALE)
    m.bx("shard", (-1.5, 0.75, 4.5), (1.5, 5, 7), P_ICE_DEEP)
    return _fx(m, 0.5)


def ability_fx_fireball():
    m = BigA("ability_fx_fireball", 0.5)
    m.group("ball")
    m.bx("core", (-4, -4, -4), (4, 4, 4), P_FLAME_CORE)
    # the shell: three slabs crossing (a rounded ball of fire)
    m.bx("shell", (-7, -5, -4.5), (7, 5, 4.5), P_FLAME)
    m.bx("shell", (-4.5, -7, -5), (4.5, 7, 5), P_FLAME)
    m.bx("shell", (-5, -4.5, -7), (5, 4.5, 7), P_FLAME_HOT)
    m.bx("front", (-3, -3, -8.5), (3, 3, -7), P_FLAME_CORE)
    m.group("tail")
    # tongues streaming back (+z), thinner and darker the farther they go
    for (x, y, z0, z1, h, mat) in ((0, 0, 7, 14, 4.5, P_FLAME_HOT), (0, 0.5, 14, 20, 3, P_FLAME), (0.5, 0.5, 20, 25, 1.75, P_FLAME),
                                   (-4, 2.5, 5, 12, 1.5, P_FLAME_HOT), (3.25, -2.5, 5, 13, 1.5, P_FLAME_HOT), (2.25, 3.25, 6, 16, 1, P_FLAME),
                                   (-2.5, -3, 6, 15, 1, P_FLAME)):
        m.bx("tongue", (x - h, y - h, z0), (x + h, y + h, z1), mat)
    return _fx(m, 0.6)


def ability_fx_anvil():
    m = BigA("ability_fx_anvil", 0.5)
    m.group("anvil")
    # stands on the pivot (y 0 is the floor), the horn out to -x, 40 units long
    m.bx("foot", (-11, 0, -8), (11, 3, 8), P_ANVIL)
    m.bx("foot_step", (-9, 3, -6.5), (9, 6, 6.5), P_ANVIL)
    m.bx("waist", (-6, 6, -4.5), (6, 13, 4.5), P_ANVIL)
    m.bx("shoulder", (-9, 13, -6), (9, 16, 6), P_ANVIL)
    m.bx("body", (-14, 16, -7), (14, 23, 7), P_ANVIL_TOP)
    m.bx("tail", (14, 17, -6), (19, 23, 6), P_ANVIL)
    m.bx("horn", (-20, 18, -5), (-14, 23, 5), P_ANVIL_TOP)
    m.bx("horn", (-25, 19.5, -3.5), (-20, 23, 3.5), P_ANVIL_TOP)
    m.bx("horn_tip", (-29, 21, -2), (-25, 23, 2), P_ANVIL_TOP)
    # the striking face: red-hot, glowing, with a darker hardy hole
    m.bx("face", (-13, 23, -6), (17, 24.5, 6), P_HOT)
    m.bx("hardy", (13, 24.5, -1.25), (15.5, 24.75, 1.25), P_IRON_DARK, faces={"down": None})
    m.bx("glow_seam", (-14.2, 19, -7.2), (14.2, 20, 7.2), P_HOT)
    return _fx(m, 0.35)


def ability_fx_arrow():
    m = BigA("ability_fx_arrow", 0.5)
    m.group("arrow")
    # along z, tip ahead (-z), 30 units long, the pivot at its middle
    m.bx("shaft", (-0.75, -0.75, -11), (0.75, 0.75, 15), P_BIRCH)
    m.bx("head", (-1.75, -0.5, -14), (1.75, 0.5, -11), P_GOLD)
    m.bx("head", (-0.5, -1.75, -14), (0.5, 1.75, -11), P_GOLD)
    m.bx("tip", (-0.75, -0.75, -16), (0.75, 0.75, -14), P_GOLD)
    m.bx("fletch", (-0.25, -3, 9), (0.25, 3, 15), P_LEAF)
    m.bx("fletch", (-3, -0.25, 10), (3, 0.25, 15.5), P_LEAF_LIGHT)
    m.bx("nock", (-1, -1, 15), (1, 1, 16), P_EBONY)
    return _fx(m, 0.5)


def ability_fx_flask():
    m = BigA("ability_fx_flask", 0.5)
    m.group("flask")
    # a round body (three crossing slabs) of glass, glowing poison showing inside
    m.bx("glass", (-7, -6, -4.5), (7, 4, 4.5), P_FLASK)
    m.bx("glass", (-4.5, -8, -5), (4.5, 6, 5), P_FLASK)
    m.bx("glass", (-5, -5.5, -7), (5, 3.5, 7), P_FLASK)
    m.bx("poison", (-7.2, -6.2, -4), (7.2, 0.5, 4), P_VENOM)
    m.bx("poison", (-4, -6.2, -7.2), (4, 0.5, 7.2), P_VENOM)
    m.bx("neck", (-2, 6, -2), (2, 11, 2), P_FLASK)
    m.bx("lip", (-2.75, 11, -2.75), (2.75, 12.25, 2.75), P_FLASK)
    m.bx("cork", (-1.75, 12.25, -1.75), (1.75, 15, 1.75), P_CORK)
    m.bx("label", (-4, -3, -7.4), (4, 2, -7), P_BONE)
    return _fx(m, 0.6)


def ability_fx_keg():
    m = BigA("ability_fx_keg", 0.5)
    m.group("keg")
    # upright, an octagon of staves bulging in the middle, 20 units tall
    for (y0, y1, r, mat) in ((-10, -6, 6.5, P_KEG_DARK), (-6, 6, 7.5, P_KEG), (6, 10, 6.5, P_KEG_DARK)):
        round_y(m, "stave", 8 - r, 8 + r, 8 - r, 8 + r, 8 + y0, 8 + y1, mat, r * 0.42)
    for (y0, y1, r, mat) in ((-7, -6, 7.8, P_IRON), (5.5, 6.5, 7.8, P_IRON), (-1.75, 1.75, 7.9, P_RED)):
        round_y(m, "hoop", 8 - r, 8 + r, 8 - r, 8 + r, 8 + y0, 8 + y1, mat, r * 0.42)
    m.bx("lid", (-5, 10, -5), (5, 10.75, 5), P_KEG_DARK)
    m.bx("bung", (-1.5, 10.75, -1.5), (1.5, 12, 1.5), P_IRON_DARK)
    m.bx("fuse", (-0.6, 12, -0.6), (0.6, 15.5, 0.6), P_CORD)
    m.bx("fuse", (0.6, 14.5, -0.6), (3, 15.7, 0.6), P_CORD)
    m.bx("spark", (2.25, 15, -1.25), (4.75, 17.5, 1.25), P_EMBER_HOT)
    return _fx(m, 0.5)


P_LEAF_GLOW = paint("awa_leaf_glow", _glow, LEAF, 3, glow=True)


def _shock_ring(name, mat, edge):
    """A flat glowing ring lying on the pivot (y 0), outer radius 15, drawn in rows of whole boxes (no turned parts): the
    shock wave of an impact, spread outward by the display's scale (Java: ToolsA.wave)."""
    m = BigA(name, 0.5)
    m.group("ring")
    outer, inner, step = 15.0, 12.0, 1.5
    z = -outer
    while z < outer - 1e-6:
        z1 = z + step
        zc = abs((z + z1) / 2)
        xo = round((outer ** 2 - zc ** 2) ** 0.5 * 4) / 4
        if zc < inner:
            xi = round((inner ** 2 - zc ** 2) ** 0.5 * 4) / 4
            for sgn in (-1, 1):
                a, b = sorted((sgn * xi, sgn * xo))
                m.bx("band", (a, 0, z), (b, 0.5, z1), mat)
        else:
            m.bx("band", (-xo, 0, z), (xo, 0.5, z1), mat)
        z = z1
    # a brighter crest on the four sides, a little higher
    for (x0, z0, x1, z1) in ((-1.5, -15.5, 1.5, -13.5), (-1.5, 13.5, 1.5, 15.5), (-15.5, -1.5, -13.5, 1.5), (13.5, -1.5, 15.5, 1.5)):
        m.bx("crest", (x0, 0.5, z0), (x1, 1.0, z1), edge)
    return _fx(m, 0.5)


def ability_fx_ring_frost():
    return _shock_ring("ability_fx_ring_frost", P_FROST, P_ICE_PALE)


def ability_fx_ring_volt():
    return _shock_ring("ability_fx_ring_volt", P_VOLT, P_FROST)


def ability_fx_ring_hot():
    return _shock_ring("ability_fx_ring_hot", P_HOT, P_EMBER_HOT)


def ability_fx_ring_fire():
    return _shock_ring("ability_fx_ring_fire", P_FLAME, P_FLAME_CORE)


def ability_fx_ring_venom():
    return _shock_ring("ability_fx_ring_venom", P_VENOM, P_BONE)


def ability_fx_ring_leaf():
    return _shock_ring("ability_fx_ring_leaf", P_LEAF_GLOW, P_GOLD)


EFFECTS = (ability_fx_icicle, ability_fx_fireball, ability_fx_anvil, ability_fx_arrow, ability_fx_flask, ability_fx_keg, ability_fx_ring_frost,
           ability_fx_ring_volt, ability_fx_ring_hot, ability_fx_ring_fire, ability_fx_ring_venom, ability_fx_ring_leaf)


ALL.update({f.__name__: f for f in (ability_weapon_frost, ability_weapon_thunder, ability_weapon_smith, ability_weapon_archer, ability_weapon_venom,
                               ability_weapon_bomber) + EFFECTS})

ROWS.extend([("ability_weapon_frost", "고드름 지팡이 (무거움: 키만 한 지팡이)"), ("ability_weapon_thunder", "뇌신의 창 (무거움: 긴 창)"),
        ("ability_weapon_smith", "대장 망치 (무거움: 몸통만 한 머리)"), ("ability_weapon_archer", "사냥꾼의 활 (중간)"),
        ("ability_weapon_venom", "독침 단검 (가벼움)"), ("ability_weapon_bomber", "화약 망치 (무거움: 화약통 머리)")])

TITLE = "능력자 대전 무기 (A)"
