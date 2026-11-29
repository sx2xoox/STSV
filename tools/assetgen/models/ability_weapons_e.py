"""
능력자 대전 weapons and effect models, worker E's share (화려함: 유성술사 meteor, 천검 skyblade, 불사조 phoenix,
용소환사 dragon; 환영: 환영술사 illusion). Same frame and scale rule as models/ability_weapons.py (read its header).

Weapons (held, models/ability_weapons.py's frame: upright along +y on x = z = 8, the fist at GRIP_Y, edge to -x):

    ability_weapon_meteor    별빛 지팡이   heavy: a night-blue staff as tall as its holder, silver bands, a silver crescent
                                          cradling a glowing pink eight-point star, two small white stars beside it
    ability_weapon_skyblade  하늘 장검     medium: a long, slender white blade with a glowing sky-blue core line, a guard of
                                          two swept white feathers, a blue-wrapped grip, a sky gem pommel
    ability_weapon_phoenix   불새 깃 창    heavy: a long dark-red spear, gold bands, a gold leaf blade with a glowing heart,
                                          red feathers fanned out like wings at its base, their tips burning orange
    ability_weapon_dragon    용뼈 홀       heavy: a bone staff in vertebra joints, a horned dragon skull on top looking
                                          ahead (-x) with glowing green eyes and an ember in its jaws
    ability_weapon_illusion  환영 지팡이   light: a slim wand of pale violet crystal, its tip seen three times over (two
                                          faint offset echoes), a silver ferrule

Effect models (ability_fx_*, shown by item displays through stsv:model/<name>; kit/Models.java): the pivot, model point
(8, 8, 8), is where the display stands; "fixed" is identity (scale 1 = 16 units a block); the model's front is north
(-z) and the renderer turns it to face the display's yaw. Drawn about the pivot at 1 / k (Big), so they carry fine
texels and are enlarged by the display's own scale in the game.

    ability_fx_meteor            the falling star: a pink-white burning rock at the pivot, its tail streaming up (+y)
    ability_fx_star              a small eight-point star, flat (north / south), pink with a white heart (marks, bolts)
    ability_fx_skysword          a floating sword of light, blade up (+y), pivot at its middle
    ability_fx_lightblade        the colossal sword of light: blade up (+y), guard 11 units under the pivot, blade 34
                                 units long (Skyblade.java: GUARD_BACK 0.6875, BLADE_LONG 2.125), edge to -x
    ability_fx_phoenix_wing_l/r  a burning feathered wing from the pivot (its root) out to +x (l) / -x (r), feathers
                                 trailing back (+z); flat, so they flap about z (Phoenix.java)
    ability_fx_phoenix_tail      three long flame tail feathers trailing back (+z) and down from the pivot
    ability_fx_dragon            the dragon's body: head ahead (-z, snout 23 units out: Dragon.java MOUTH 1.45),
                                 tail behind, legs tucked, shoulders 3.5 up and 4 ahead of the pivot (SHOULDER)
    ability_fx_dragon_wing_l/r   a membrane wing from its root (the pivot) out to +x (l) / -x (r), fingers sweeping back

Effect models of the polish pass (one block across at display scale 1, so the scale is the size in blocks):

    ability_fx_ring_rose/sky/flame/jade/lilac   a flat glowing shock-wave ring lying in the xz plane round the pivot (an
                                 octagon of eight bars, a hot inner line), one per ability's colour (meteor, skyblade,
                                 phoenix, dragon, illusion): scale it out from the impact
    ability_fx_crater            meteor: a night-blue scorched blotch, flat on the ground, cracked with glowing rose lines
    ability_fx_scorch            phoenix: an ash-black burn, flat, with coral embers glowing in its cracks
    ability_fx_dragon_scorch     dragon: a char of dark green-black with white-gold embers in its cracks
    ability_fx_fissure           skyblade: a long jagged cleft along z (one block long at scale 1: stretch it along the strip),
                                 dark lips and a glowing sky-blue core
    ability_fx_feather           phoenix: one long red feather along z (quill at -z), its end burning
    ability_fx_shard             illusion: a long violet crystal shard, point up, a diamond in section
"""

# filled at the bottom; defined first so that ability_weapons importing this module back half-way finds them
ALL, ROWS = {}, []

from models.ability_weapons import C, P_SILVER, P_SILVER_DARK, _bevel, _crystal, _glow, _grain, _hex, _sized, _wrap, paint, round_y  # noqa: E402
from models.skinset_frost import Shrunk  # noqa: E402

# ================================================================================================
# Colours and materials
# ================================================================================================

NIGHT = _hex("#0b0d26", "#141841", "#1e255e", "#2b3580", "#3d4aa3", "#5868c4")
ROSE = _hex("#7a1534", "#c8335f", "#ff6f91", "#ff9fb6", "#ffd3de", "#ffffff")
SKYW = _hex("#6f8aa6", "#a9c3db", "#d4e6f5", "#eef6fd", "#ffffff")
SKYB = _hex("#1d4f86", "#3d7cc9", "#90caf9", "#c8e6ff", "#ffffff")
FEATHER = _hex("#8d9bab", "#b7c4d1", "#dbe4ec", "#f2f6fa", "#ffffff")
CRIMSON = _hex("#3a0905", "#5e120a", "#8a1d10", "#b8301a", "#d84a26", "#ef6a3a")
FLAMEC = _hex("#b8301a", "#ff6a2b", "#ff8a65", "#ffb347", "#ffe7a1", "#ffffff")
GILT = _hex("#4a2c08", "#7a4d10", "#b07a1c", "#e0aa38", "#ffd66b", "#fff1b8")
BONE = _hex("#4a4436", "#6e6650", "#978d70", "#beb595", "#ddd6b9", "#f4efdc")
SCALE = _hex("#0c2410", "#143a19", "#1e5424", "#2c7032", "#43a047", "#6cc070")
BELLY = _hex("#4f5a2a", "#76823e", "#a2ac5a", "#c9cf86", "#e6e8b4")
EYE = _hex("#2e7d32", "#76ff7a", "#d4ffd0", "#ffffff")
MEMBRANE = _hex("#0f2a14", "#18401e", "#22552a", "#2f6a36", "#3f8045")
LILAC = _hex("#3a2150", "#5b3780", "#8a5cb0", "#ce93d8", "#ecd2f2", "#ffffff")
WRAPB = _hex("#0e1a2c", "#172a45", "#203a5e", "#2c4d78", "#3b6294")
LEATHER = _hex("#1a120c", "#2a1d13", "#3c2a1c", "#523a27", "#6b4d34")
EMBERH = _hex("#ff6a2b", "#ffb347", "#ffe7a1", "#ffffff")

P_NIGHT = paint("awe_night", _grain, NIGHT, 3)
P_NIGHT_DARK = paint("awe_night_dark", _bevel, NIGHT, 2)
P_NIGHT_WRAP = paint("awe_night_wrap", _wrap, NIGHT, 2)
P_ROSE = paint("awe_rose", _glow, ROSE, 2, glow=True)
P_ROSE_HOT = paint("awe_rose_hot", _glow, ROSE, 4, glow=True)
P_ROSE_DEEP = paint("awe_rose_deep", _glow, ROSE, 1, glow=True)
P_SKYW = paint("awe_skyw", _bevel, SKYW, 2, noise=0.04)
P_SKYW_LIGHT = paint("awe_skyw_light", _bevel, SKYW, 3, noise=0.04)
P_SKYB = paint("awe_skyb", _glow, SKYB, 2, glow=True)
P_SKYB_HOT = paint("awe_skyb_hot", _glow, SKYB, 3, glow=True)
P_SKYW_GLOW = paint("awe_skyw_glow", _glow, SKYW, 3, glow=True)
P_FEATHER = paint("awe_feather", _crystal, FEATHER, 2)
P_FEATHER_LIGHT = paint("awe_feather_light", _crystal, FEATHER, 3)
P_WRAPB = paint("awe_wrapb", _wrap, WRAPB, 2)
P_CRIMSON = paint("awe_crimson", _grain, CRIMSON, 3)
P_CRIMSON_DARK = paint("awe_crimson_dark", _grain, CRIMSON, 2)
P_RED_FEATHER = paint("awe_red_feather", _crystal, CRIMSON, 4)
P_RED_FEATHER_DARK = paint("awe_red_feather_dark", _crystal, CRIMSON, 3)
P_FLAME = paint("awe_flame", _glow, FLAMEC, 2, glow=True)
P_FLAME_HOT = paint("awe_flame_hot", _glow, FLAMEC, 4, glow=True)
P_FLAME_DEEP = paint("awe_flame_deep", _glow, FLAMEC, 1, glow=True)
P_GILT = paint("awe_gilt", _bevel, GILT, 3)
P_GILT_DARK = paint("awe_gilt_dark", _bevel, GILT, 2)
P_BONE = paint("awe_bone", _bevel, BONE, 3, noise=0.15)
P_BONE_DARK = paint("awe_bone_dark", _bevel, BONE, 2, noise=0.15)
P_BONE_LIGHT = paint("awe_bone_light", _bevel, BONE, 4, noise=0.1)
P_EYE = paint("awe_eye", _glow, EYE, 1, glow=True)
P_EMBER = paint("awe_ember", _glow, EMBERH, 1, glow=True)
P_SCALE = paint("awe_scale", _bevel, SCALE, 3, noise=0.2)
P_SCALE_DARK = paint("awe_scale_dark", _bevel, SCALE, 2, noise=0.2)
P_SCALE_LIGHT = paint("awe_scale_light", _bevel, SCALE, 4, noise=0.15)
P_BELLY = paint("awe_belly", _bevel, BELLY, 2, noise=0.1)
P_MEMBRANE = paint("awe_membrane", _grain, MEMBRANE, 3)
P_LILAC = paint("awe_lilac", _crystal, LILAC, 3)
P_LILAC_LIGHT = paint("awe_lilac_light", _crystal, LILAC, 4)
P_LILAC_GLOW = paint("awe_lilac_glow", _glow, LILAC, 3, glow=True)
P_LILAC_FAINT = paint("awe_lilac_faint", _glow, LILAC, 2, glow=True)
P_LEATHER = paint("awe_leather", _wrap, LEATHER, 2)


# ================================================================================================
# Shared pieces
# ================================================================================================

def star8(m, cx, cy, z0, z1, r, out, core, inner=None):
    """An eight-point sparkle facing north / south, centred (cx, cy): long points up, down and to the sides (stepped),
    short ones on the diagonals (a square turned 45 degrees about z), a proud heart."""
    c = r * 0.3
    m.box("star_core", (cx - c, cy - c, z0), (cx + c, cy + c, z1), core)
    steps = ((c, r * 0.55, r * 0.2), (r * 0.55, r * 0.8, r * 0.12), (r * 0.8, r, r * 0.06))
    for (a, b, w) in steps:
        m.box("star_up", (cx - w, cy + a, z0 + 0.1), (cx + w, cy + b, z1 - 0.1), out)
        m.box("star_down", (cx - w, cy - b, z0 + 0.1), (cx + w, cy - a, z1 - 0.1), out)
        m.box("star_left", (cx - b, cy - w, z0 + 0.1), (cx - a, cy + w, z1 - 0.1), out)
        m.box("star_right", (cx + a, cy - w, z0 + 0.1), (cx + b, cy + w, z1 - 0.1), out)
    d = r * 0.42
    m.box("star_diag", (cx - d, cy - d, z0 + 0.25), (cx + d, cy + d, z1 - 0.25), inner or out, rotation=("z", 45, (cx, cy, (z0 + z1) / 2)))
    m.box("star_heart", (cx - c * 0.55, cy - c * 0.55, z0 - 0.3), (cx + c * 0.55, cy + c * 0.55, z1 + 0.3), core)


def star4(m, cx, cy, z0, z1, r, mat):
    """A small four-point twinkle (a cross of two thin bars on a square heart): cheap, for the little stars."""
    c, w = r * 0.3, r * 0.12
    m.box("twinkle", (cx - c, cy - c, z0), (cx + c, cy + c, z1), mat)
    m.box("twinkle", (cx - w, cy + c, z0 + 0.1), (cx + w, cy + r, z1 - 0.1), mat)
    m.box("twinkle", (cx - w, cy - r, z0 + 0.1), (cx + w, cy - c, z1 - 0.1), mat)
    m.box("twinkle", (cx - r, cy - w, z0 + 0.1), (cx - c, cy + w, z1 - 0.1), mat)
    m.box("twinkle", (cx + c, cy - w, z0 + 0.1), (cx + r, cy + w, z1 - 0.1), mat)


class Big(Shrunk):
    """An effect model: every box placed k times as far from the pivot (8, 8, 8) as drawn (so it is drawn at 1 / k,
    one texel a drawn unit) — the display's scale enlarges it in the game."""

    def _p(self, p):
        return tuple(8 + self.k * (p[i] - 8) for i in range(3))

    def bx(self, name, a, b, mat, **kw):
        """A box from a to b, both relative to the pivot (drawn units)."""
        return self.box(name, tuple(8 + v for v in a), tuple(8 + v for v in b), mat, **kw)


def _fx(m, gui=0.4):
    """An effect model's views: "fixed" identity (the item display), a turned look for the inventory."""
    m.display = {
        "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
        "gui": {"rotation": [25, 145, 0], "translation": [0, 0, 0], "scale": [gui, gui, gui]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [gui * 0.6] * 3},
        "head": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [gui] * 3},
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [gui * 0.6] * 3},
        "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [gui * 0.6] * 3},
    }
    return m


# ================================================================================================
# 별빛 지팡이: heavy, a staff as tall as its holder with a star at the top
# ================================================================================================

STAFF_K = 0.54


def ability_weapon_meteor():
    m = Shrunk("ability_weapon_meteor", STAFF_K)
    m.group("shaft")
    round_y(m, "butt", 5.75, 10.25, 5.75, 10.25, -22, -19, P_SILVER, 1)
    m.box("butt_tip", (7, -24.5, 7), (9, -22, 9), P_SILVER_DARK)
    round_y(m, "shaft", 6.25, 9.75, 6.25, 9.75, -19, 31, P_NIGHT, 0.75)
    round_y(m, "grip", 5.9, 10.1, 5.9, 10.1, -3, 7, P_NIGHT_WRAP, 0.75)
    for y in (-4.25, 7, 16, 24):
        m.box("band", (5.75, y, 5.75), (10.25, y + 1.25, 10.25), P_SILVER)
    # little rose stars set in the shaft between the bands
    for y in (11, 19.5):
        m.box("inlay", (7.25, y, 5.9), (8.75, y + 1.5, 10.1), P_ROSE)
    m.group("head")
    round_y(m, "collar", 4.75, 11.25, 5.5, 10.5, 31, 34, P_SILVER, 1.25)
    # the crescent: a silver arc open to the top, cradling the star (flat, north / south)
    arc = ((-1, 34, 1.5, 36), (-3.5, 35.5, -0.5, 38.5), (-5, 38, -2.5, 42), (-5.75, 41.5, -3.5, 46), (-5.25, 45.5, -3, 49), (-4, 48.5, -1.75, 51))
    for i, (x0, y0, x1, y1) in enumerate(arc):
        m.box("moon", (C + x0, y0, 6.6 + 0.1 * (i % 2)), (C + x1, y1, 9.4 - 0.1 * (i % 2)), P_SILVER)
    m.box("moon_tip", (C - 3.25, 50.75, 6.85), (C - 1, 52.5, 9.15), P_SILVER_DARK)
    m.box("moon_rim", (C - 5.95, 41.5, 7.1), (C - 5.75, 46, 8.9), P_SILVER_DARK)
    # the star, floating in the cradle, and two small ones beside it
    star8(m, C + 1.5, 44, 6.75, 9.25, 7.5, P_ROSE, P_ROSE_HOT, P_ROSE_DEEP)
    star4(m, C + 9.5, 52.5, 7.4, 8.6, 2.4, P_ROSE_HOT)
    star4(m, C - 8.5, 33.5, 7.4, 8.6, 1.9, P_ROSE_HOT)
    return _sized(m, 1.35, 1.05)


# ================================================================================================
# 하늘 장검: medium, long and slender
# ================================================================================================

SKY_K = 0.72


def ability_weapon_skyblade():
    m = Shrunk("ability_weapon_skyblade", SKY_K)
    m.group("handle")
    m.box("pommel_gem", (6.75, -6.75, 6.75), (9.25, -4.25, 9.25), P_SKYB_HOT, rotation=("y", 45, (C, -5.5, C)))
    round_y(m, "pommel", 6.25, 9.75, 6.25, 9.75, -4.5, -3, P_SKYW, 0.75)
    round_y(m, "grip", 6.9, 9.1, 6.9, 9.1, -3, 6.5, P_WRAPB, 0.5)
    m.group("guard")
    m.box("guard", (4.25, 6.5, 6.9), (11.75, 8, 9.1), P_SKYW_LIGHT)
    m.box("guard_gem", (7.1, 6.75, 6.6), (8.9, 7.75, 9.4), P_SKYB_HOT)
    # two feathers swept up and out from the guard, layered barbs
    for side in (-1, 1):
        for i, (dx, y0, y1, w) in enumerate(((3.5, 6.75, 9.5, 2.25), (5.5, 7.5, 11.5, 2), (7.25, 8.75, 13.5, 1.6), (8.75, 10.5, 15, 1.1))):
            x = C + side * dx
            m.box("feather", (x - w / 2, y0, 7.25 + 0.1 * i), (x + w / 2, y1, 8.75 - 0.1 * i), P_FEATHER_LIGHT if i % 2 else P_FEATHER)
        m.box("quill", (C + side * 4.5 - 0.3, 7.6, 6.95), (C + side * 4.5 + 0.3, 12.5, 9.05), P_SKYB)
    m.group("blade")
    # the long blade: a white body, a glowing core line, a long taper to a needle point
    for (y0, y1, half) in ((8, 20, 2.25), (20, 30, 2), (30, 36, 1.6), (36, 39.5, 1.1), (39.5, 41.5, 0.6)):
        m.box("blade", (C - half, y0, 7.45), (C + half, y1, 8.55), P_SKYW)
    m.box("core", (C - 0.5, 8.5, 7.3), (C + 0.5, 37, 8.7), P_SKYB)
    m.box("point", (C - 0.25, 41.5, 7.7), (C + 0.25, 43, 8.3), P_SKYB_HOT)
    m.box("edge_glint", (C - 2.5, 9, 7.6), (C - 2.25, 20, 8.4), P_SKYW_GLOW)
    return _sized(m, 1.18, 1.0)


# ================================================================================================
# 불새 깃 창: heavy, a long spear with a fan of red feathers
# ================================================================================================

SPEAR_K = 0.5


def ability_weapon_phoenix():
    m = Shrunk("ability_weapon_phoenix", SPEAR_K)
    m.group("shaft")
    m.box("butt", (6.75, -25, 6.75), (9.25, -22, 9.25), P_GILT)
    m.box("butt_tip", (7.25, -26.5, 7.25), (8.75, -25, 8.75), P_GILT_DARK)
    round_y(m, "shaft", 6.4, 9.6, 6.4, 9.6, -22, 40, P_CRIMSON, 0.7)
    round_y(m, "grip", 6.1, 9.9, 6.1, 9.9, -3, 7, P_LEATHER, 0.7)
    for y in (-4, 7, 18, 30):
        round_y(m, "band", 5.75, 10.25, 5.75, 10.25, y, y + 1.25, P_GILT, 0.9)
    m.group("head")
    round_y(m, "socket", 5.5, 10.5, 5.5, 10.5, 40, 43, P_GILT, 1)
    # the feather fan: red feathers splayed out from the socket like a pair of wings, burning at the tips
    fan = ((3.5, 42, 2.2, 0), (6, 41, 2, 1), (8.5, 39.5, 1.75, 2), (10.5, 37.5, 1.5, 3), (12, 35, 1.25, 4))
    for side in (-1, 1):
        for (dx, top, w, i) in fan:
            x = C + side * dx
            bottom = 41.5 - i * 1.5
            m.box("feather", (x - w / 2, bottom, 7.3 + 0.08 * i), (x + w / 2, top + 3.5, 8.7 - 0.08 * i),
                  P_RED_FEATHER if i % 2 == 0 else P_RED_FEATHER_DARK)
            m.box("feather_tip", (x - w / 2 + 0.15, top + 3.5, 7.4 + 0.08 * i), (x + w / 2 - 0.15, top + 5.5, 8.6 - 0.08 * i), P_FLAME)
    # the leaf blade, gold with a burning heart
    for (y0, y1, half) in ((43, 45, 2.25), (45, 49, 3.25), (49, 53, 3), (53, 56, 2.25), (56, 58.5, 1.4), (58.5, 60, 0.6)):
        m.box("blade", (C - half, y0, 7.35), (C + half, y1, 8.65), P_GILT)
    m.box("blade_heart", (C - 1, 45.5, 7.15), (C + 1, 54, 8.85), P_FLAME)
    m.box("blade_spark", (C - 0.5, 47, 7.0), (C + 0.5, 51, 9.0), P_FLAME_HOT)
    return _sized(m, 1.4, 1.05)


# ================================================================================================
# 용뼈 홀: heavy, a bone staff with a dragon skull
# ================================================================================================

BONE_K = 0.54


def ability_weapon_dragon():
    m = Shrunk("ability_weapon_dragon", BONE_K)
    m.group("shaft")
    round_y(m, "butt", 6, 10, 6, 10, -24, -20, P_BONE_DARK, 1)
    for i, y in enumerate(range(-20, 31, 5)):
        m.box("bone", (6.6, y, 6.6), (9.4, y + 4, 9.4), P_BONE)
        m.box("joint", (6.1, y + 4, 6.1), (9.9, y + 5, 9.9), P_BONE_LIGHT if i % 2 else P_BONE_DARK)
    round_y(m, "grip", 6.2, 9.8, 6.2, 9.8, -3.5, 7.5, P_LEATHER, 0.75)
    m.group("skull")
    # the skull looks ahead (-x): cranium over the top of the staff, a long snout, a jaw a little open
    m.box("cranium", (3, 35, 4.5), (12, 43, 11.5), P_BONE)
    m.box("brow", (1.5, 41, 5), (6, 43.5, 11), P_BONE_LIGHT)
    m.box("snout", (-6, 37.5, 5.5), (3, 41.5, 10.5), P_BONE)
    m.box("nose", (-8, 38, 6.25), (-6, 41, 9.75), P_BONE_LIGHT)
    m.box("jaw", (-5, 34, 6), (4, 36, 10), P_BONE_DARK)
    m.box("jaw_back", (4, 33.5, 6), (9.75, 36, 10), P_BONE_DARK)
    for x in (-5, -2.5, 0):
        m.box("tooth", (x, 36, 6.25), (x + 1, 37.5, 6.75), P_BONE_LIGHT)
        m.box("tooth", (x, 36, 9.25), (x + 1, 37.5, 9.75), P_BONE_LIGHT)
    m.box("ember", (-4, 36, 7), (2.5, 37.5, 9), P_EMBER)
    m.box("eye", (2.5, 39.5, 4.25), (4.75, 41, 5.0), P_EYE)
    m.box("eye", (2.5, 39.5, 11.0), (4.75, 41, 11.75), P_EYE)
    m.box("nostril", (-8.2, 39.5, 7), (-7.8, 40.5, 9), P_EYE)
    # horns sweeping back and up
    for z0, z1 in ((4.25, 6.25), (9.75, 11.75)):
        m.box("horn", (9, 42, z0), (12.5, 45, z1), P_BONE_LIGHT)
        m.box("horn", (11.5, 44.5, z0 + 0.25), (14.5, 47.5, z1 - 0.25), P_BONE)
        m.box("horn", (13.5, 47, z0 + 0.5), (15.75, 51, z1 - 0.5), P_BONE_DARK)
    m.box("crest", (5, 43, 7.25), (10, 45, 8.75), P_BONE_DARK)
    m.box("neck", (6, 31, 6.25), (10, 35, 9.75), P_BONE_DARK)
    return _sized(m, 1.35, 1.05)


# ================================================================================================
# 환영 지팡이: light, a wand of trembling crystal
# ================================================================================================

def ability_weapon_illusion():
    from economy_machines import MModel
    m = MModel("ability_weapon_illusion")
    m.group("handle")
    m.box("cap", (7, -4.5, 7), (9, -3, 9), P_SILVER_DARK)
    round_y(m, "grip", 6.9, 9.1, 6.9, 9.1, -3, 4, P_LEATHER, 0.5)
    round_y(m, "ferrule", 6.6, 9.4, 6.6, 9.4, 4, 5.5, P_SILVER, 0.6)
    m.group("rod")
    m.box("rod", (7.1, 5.5, 7.1), (8.9, 15, 8.9), P_LILAC)
    m.box("rod_line", (7.6, 6, 6.95), (8.4, 15.5, 9.05), P_LILAC_GLOW)
    # the tip: a crystal, and two echoes of it a little off (it trembles)
    m.box("tip", (6.75, 15, 6.75), (9.25, 18.5, 9.25), P_LILAC_LIGHT, rotation=("y", 45, (C, 16.75, C)))
    m.box("tip_point", (7.4, 18.5, 7.4), (8.6, 20.5, 8.6), P_LILAC_GLOW)
    m.box("echo", (5.85, 15.4, 7.0), (8.35, 18.9, 9.5), P_LILAC_FAINT, rotation=("y", 22.5, (7.1, 17.15, 8.25)))
    m.box("echo", (7.65, 15.9, 6.5), (10.15, 19.4, 9.0), P_LILAC_FAINT, rotation=("y", -22.5, (8.9, 17.65, 7.75)))
    m.box("echo_point", (6.5, 18.9, 7.65), (7.5, 20.25, 8.65), P_LILAC_GLOW)
    m.box("echo_point", (8.5, 19.4, 7.35), (9.5, 21, 8.35), P_LILAC_GLOW)
    return _sized(m, 1.0, 1.0)


# ================================================================================================
# Effect models
# ================================================================================================

def ability_fx_meteor():
    m = Big("ability_fx_meteor", 0.5)
    m.group("rock")
    m.bx("rock", (-7, -7, -7), (7, 7, 7), P_ROSE_DEEP)
    m.bx("rock_lump", (-8.5, -5, -4), (-7, 4, 5), P_ROSE)
    m.bx("rock_lump", (7, -4, -5), (8.5, 5, 3), P_ROSE)
    m.bx("rock_lump", (-4, -5, -8.5), (5, 4, -7), P_ROSE)
    m.bx("rock_lump", (-5, -3, 7), (3, 6, 8.5), P_ROSE)
    m.bx("front", (-5, -9, -5), (5, -7, 5), P_ROSE_HOT)
    m.bx("front_core", (-3, -10.5, -3), (3, -9, 3), P_ROSE_HOT)
    m.group("tail")
    # the tail: tapering sheets of fire streaming up (+y), a white-hot core inside it
    for (y0, y1, h, mat) in ((7, 15, 6.5, P_ROSE), (15, 23, 5.25, P_ROSE), (23, 31, 4, P_ROSE_DEEP), (31, 38, 2.75, P_ROSE_DEEP), (38, 44, 1.5, P_ROSE_DEEP)):
        m.bx("tail", (-h, y0, -h), (h, y1, h), mat)
    m.bx("tail_core", (-2.5, 7, -2.5), (2.5, 24, 2.5), P_ROSE_HOT, faces={"down": None})
    for (x, z, y0, y1) in ((-6, 3, 9, 20), (5.5, -4, 11, 26), (2, 6, 14, 30), (-4, -5.5, 16, 34)):
        m.bx("streamer", (x - 0.75, y0, z - 0.75), (x + 0.75, y1, z + 0.75), P_ROSE_HOT)
    return _fx(m, 0.55)


def ability_fx_star():
    from economy_machines import MModel
    m = MModel("ability_fx_star")
    m.group("star")
    star8(m, 8, 8, 7, 9, 7.5, P_ROSE, P_ROSE_HOT, P_ROSE_DEEP)
    return _fx(m, 1.0)


def ability_fx_skysword():
    m = Big("ability_fx_skysword", 0.6)
    m.group("sword")
    m.bx("pommel", (-1.25, -18, -1.25), (1.25, -15.5, 1.25), P_SKYB_HOT)
    m.bx("grip", (-0.9, -15.5, -0.9), (0.9, -9, 0.9), P_SKYW)
    m.bx("guard", (-5, -9, -1.1), (5, -7.5, 1.1), P_SKYW_GLOW)
    for (x0, x1) in ((5, 6.5), (-6.5, -5)):
        m.bx("guard_wing", (x0, -8.5, -0.8), (x1, -6, 0.8), P_FEATHER_LIGHT)
    for (y0, y1, half) in ((-7.5, 8, 2), (8, 14, 1.5), (14, 17, 0.9), (17, 18.5, 0.4)):
        m.bx("blade", (-half, y0, -0.55), (half, y1, 0.55), P_SKYW_GLOW)
    m.bx("core", (-0.5, -7, -0.7), (0.5, 13, 0.7), P_SKYB_HOT)
    return _fx(m, 0.7)


def ability_fx_lightblade():
    m = Big("ability_fx_lightblade", 1.0)
    m.group("hilt")
    m.bx("pommel", (-2.5, -24, -2.5), (2.5, -21, 2.5), P_SKYB_HOT)
    m.bx("grip", (-1.5, -21, -1.5), (1.5, -12, 1.5), P_SKYW_LIGHT)
    m.bx("grip_ring", (-1.75, -17, -1.75), (1.75, -16, 1.75), P_SKYB)
    m.bx("guard", (-7, -12, -2), (7, -10, 2), P_SKYW_GLOW)
    m.bx("guard_gem", (-1.75, -12.25, -2.25), (1.75, -9.75, 2.25), P_SKYB_HOT)
    for side in (-1, 1):
        x0, x1 = (7, 10) if side > 0 else (-10, -7)
        m.bx("guard_wing", (x0, -11.5, -1.5), (x1, -8, 1.5), P_FEATHER_LIGHT)
        x0, x1 = (9, 11) if side > 0 else (-11, -9)
        m.bx("guard_tip", (x0, -8, -1), (x1, -5, 1), P_FEATHER)
    m.group("blade")
    for (y0, y1, half) in ((-10, 6, 4), (6, 14, 3.5), (14, 19, 2.75), (19, 22.5, 1.75), (22.5, 24, 0.75)):
        m.bx("blade", (-half, y0, -0.75), (half, y1, 0.75), P_SKYW_GLOW)
    m.bx("fuller", (-1, -9.5, -0.9), (1, 17, 0.9), P_SKYB_HOT)
    m.bx("edge", (-4.25, -9, -0.5), (-4, 6, 0.5), P_SKYB)
    return _fx(m, 0.32)


def _wing_phoenix(name, side):
    """A burning wing from the pivot out to side * +x, flat, feathers trailing back (+z)."""
    m = Big(name, 0.5)
    m.group("wing")

    def X(a, b):
        return (a, b) if side > 0 else (-b, -a)
    # the arm: from the root out, rising a little at the wrist
    for (a, b, y, h) in ((0, 14, 0, 3), (14, 30, 1, 2.5), (30, 42, 2.5, 2)):
        x0, x1 = X(a, b)
        m.bx("arm", (x0, y, -3), (x1, y + h, 1), P_RED_FEATHER_DARK)
    # coverts along the arm, then long flight feathers fanning back, longest at the middle, burning at the ends
    for i in range(9):
        a = 2 + i * 4.5
        length = (10, 13, 16, 18, 19, 19, 17, 14, 10)[i]
        y = 0.25 if a < 14 else 1.25 if a < 30 else 2.75
        x0, x1 = X(a, a + 4)
        m.bx("feather", (x0, y - 0.6, 1), (x1, y + 0.6, 1 + length * 0.7), P_RED_FEATHER if i % 2 else P_RED_FEATHER_DARK)
        m.bx("feather_fire", (x0 + 0.3, y - 0.5, 1 + length * 0.7), (x1 - 0.3, y + 0.5, 1 + length), P_FLAME if i % 2 else P_FLAME_DEEP)
        m.bx("feather_tip", (x0 + 1, y - 0.4, 1 + length), (x1 - 1, y + 0.4, 2.5 + length), P_FLAME_HOT)
    x0, x1 = X(42, 46)
    m.bx("wing_tip", (x0, 2.5, -2), (x1, 4, 6), P_FLAME)
    return _fx(m, 0.3)


def ability_fx_phoenix_wing_l():
    return _wing_phoenix("ability_fx_phoenix_wing_l", 1)


def ability_fx_phoenix_wing_r():
    return _wing_phoenix("ability_fx_phoenix_wing_r", -1)


def ability_fx_phoenix_tail():
    m = Big("ability_fx_phoenix_tail", 0.5)
    m.group("tail")
    m.bx("root", (-3, -2, -2), (3, 2, 4), P_RED_FEATHER_DARK)
    for (x, drop, length, w, tilt) in ((0, 0, 40, 3.5, 22.5), (-4.5, 1, 32, 2.75, 45), (4.5, 1, 32, 2.75, 45)):
        z, seg = 4, length / 4
        pivot = (8 + x, 8 - drop, 8 + 4)
        for k, mat in enumerate((P_RED_FEATHER, P_FLAME_DEEP, P_FLAME, P_FLAME_HOT)):
            w2 = w * (1 - 0.12 * k)
            m.bx("plume", (x - w2 / 2, -drop - 0.75, z), (x + w2 / 2, -drop + 0.75, z + seg), mat, rotation=("x", tilt, pivot))
            z += seg
        m.bx("eye", (x - w / 2 - 0.5, -drop - 0.9, z - 7), (x + w / 2 + 0.5, -drop + 0.9, z - 3), P_FLAME_HOT, rotation=("x", tilt, pivot))
    return _fx(m, 0.3)


def ability_fx_dragon():
    m = Big("ability_fx_dragon", 0.5)
    m.group("body")
    # torso round the pivot, the chest higher and ahead, the belly paler
    m.bx("chest", (-6, -4, -14), (6, 9, -2), P_SCALE)
    m.bx("torso", (-5.5, -4.5, -2), (5.5, 6, 12), P_SCALE)
    m.bx("belly", (-4, -5.5, -12), (4, -4, 10), P_BELLY)
    m.bx("hip", (-5, -3.5, 12), (5, 4.5, 18), P_SCALE_DARK)
    for z in (-12, -6, 0, 6, 12):
        y = 9 if z < -2 else 6 if z < 12 else 4.5
        m.bx("spine", (-1, y, z), (1, y + 2.5, z + 2.5), P_BONE_LIGHT)
    m.group("neck")
    for i, (y, z, w) in enumerate(((7, -20, 4), (10, -25, 3.5), (12.5, -30, 3.25))):
        m.bx("neck", (-w, y - 3, z), (w, y + 3, z + 6), P_SCALE if i % 2 else P_SCALE_DARK)
        m.bx("neck_belly", (-w + 1, y - 3.75, z + 0.5), (w - 1, y - 3, z + 5.5), P_BELLY)
        m.bx("spine", (-0.75, y + 3, z + 2), (0.75, y + 5, z + 4), P_BONE_LIGHT)
    m.group("head")
    m.bx("skull", (-4.5, 9, -38), (4.5, 17, -30), P_SCALE)
    m.bx("snout", (-3, 10, -46), (3, 15, -38), P_SCALE_LIGHT)
    m.bx("jaw", (-2.75, 7, -45), (2.75, 9, -32), P_SCALE_DARK)
    m.bx("mouth_fire", (-2.25, 9, -45.5), (2.25, 10, -33), P_EMBER)
    for x in (-3.25, 2.25):
        m.bx("horn", (x, 16, -31), (x + 1, 19, -28), P_BONE_LIGHT)
        m.bx("horn", (x, 18, -28), (x + 1, 20.5, -23), P_BONE)
    for (x0, x1) in ((-4.75, -4.5), (4.5, 4.75)):
        m.bx("eye", (x0, 13.5, -37.5), (x1, 15, -34.5), P_EYE)
    m.bx("nostril_glow", (-2, 13.5, -46.4), (2, 14.5, -46), P_EMBER)
    m.group("legs")
    for x in (-6.5, 4):
        m.bx("arm", (x, -9, -12), (x + 2.5, -3, -8), P_SCALE_DARK)
        m.bx("claw", (x, -10, -14), (x + 2.5, -9, -9), P_BONE_LIGHT)
        m.bx("thigh", (x, -8, 9), (x + 2.5, -3, 15), P_SCALE_DARK)
        m.bx("claw", (x, -9, 13), (x + 2.5, -8, 18), P_BONE_LIGHT)
    m.group("tail")
    for i, (y, w, h) in enumerate(((0, 4, 6), (-1, 3.25, 5), (-2, 2.5, 4), (-2.5, 1.75, 3), (-3, 1.2, 2.25))):
        z0 = 18 + i * 6
        m.bx("tail", (-w, y - h / 2, z0), (w, y + h / 2, z0 + 6), P_SCALE if i % 2 == 0 else P_SCALE_DARK)
        m.bx("tail_spike", (-0.6, y + h / 2, z0 + 1.5), (0.6, y + h / 2 + 2, z0 + 4), P_BONE_LIGHT)
    m.bx("tail_blade", (-3, -4.75, 44), (3, -4.0, 47.75), P_BONE)
    return _fx(m, 0.32)


def _wing_dragon(name, side):
    """A membrane wing from its root (the pivot) out to side * +x: an arm, three long fingers sweeping back, skin between."""
    m = Big(name, 0.5)
    m.group("wing")

    def X(a, b):
        return (a, b) if side > 0 else (-b, -a)
    for (a, b, y) in ((0, 14, 0), (14, 26, 1.5)):
        x0, x1 = X(a, b)
        m.bx("arm", (x0, y - 1.5, -3), (x1, y + 1.5, 0), P_SCALE_DARK)
    x0, x1 = X(24, 28)
    m.bx("thumb", (x0, 2.5, -5), (x1, 4.5, -3), P_BONE_LIGHT)
    # bone ridges back from the wrist, the skin in rows between them, its trailing edge scalloped
    for (a, b, z) in ((26, 44, 10), (20, 30, 19.5)):
        x0, x1 = X(a, b)
        m.bx("finger", (x0, 1.25, z - 0.75), (x1, 2.5, z + 0.75), P_BONE)
    x0, x1 = X(21, 23)
    m.bx("finger_root", (x0, 1.25, 0), (x1, 2.5, 18.75), P_BONE_DARK)
    for (a, b, z0, z1) in ((2, 44, 0, 10), (2, 32, 10, 19), (32, 38, 10, 14), (2, 20, 19, 27), (20, 26, 19, 22)):
        x0, x1 = X(a, b)
        m.bx("skin", (x0, 0.5, z0), (x1, 1.25, z1), P_MEMBRANE)
    x0, x1 = X(44, 47)
    m.bx("claw", (x0, 1.5, -1.5), (x1, 3, 0.5), P_BONE_LIGHT)
    return _fx(m, 0.3)


def ability_fx_dragon_wing_l():
    return _wing_dragon("ability_fx_dragon_wing_l", 1)


def ability_fx_dragon_wing_r():
    return _wing_dragon("ability_fx_dragon_wing_r", -1)


WEAPONS = (ability_weapon_meteor, ability_weapon_skyblade, ability_weapon_phoenix, ability_weapon_dragon, ability_weapon_illusion)
EFFECTS = (ability_fx_meteor, ability_fx_star, ability_fx_skysword, ability_fx_lightblade, ability_fx_phoenix_wing_l, ability_fx_phoenix_wing_r,
           ability_fx_phoenix_tail, ability_fx_dragon, ability_fx_dragon_wing_l, ability_fx_dragon_wing_r)

ALL.update({f.__name__: f for f in WEAPONS + EFFECTS})

ROWS += [("ability_weapon_meteor", "별빛 지팡이 (무거움: 키만 한 지팡이)"), ("ability_weapon_skyblade", "하늘 장검 (중간: 길고 가는 빛 검)"),
        ("ability_weapon_phoenix", "불새 깃 창 (무거움: 긴 창)"), ("ability_weapon_dragon", "용뼈 홀 (무거움: 용 두개골 지팡이)"),
        ("ability_weapon_illusion", "환영 지팡이 (가벼움: 완드)")]


# ================================================================================================
# Effect models of the polish pass: shock-wave rings, ground decals, feathers, shards
# ================================================================================================

P_JADE = paint("awe_jade", _glow, SCALE, 4, glow=True)
P_JADE_HOT = paint("awe_jade_hot", _glow, _hex("#2c7032", "#43a047", "#9be07a", "#e8ffd0", "#ffffff"), 3, glow=True)
P_LILAC_HOT = paint("awe_lilac_hot", _glow, LILAC, 4, glow=True)
P_ASH = paint("awe_ash", _grain, _hex("#120d0c", "#1c1514", "#2a2120", "#3b3130", "#4a4241"), 2)
P_ASH_DARK = paint("awe_ash_dark", _grain, _hex("#0a0707", "#120d0c", "#1c1514", "#2a2120"), 1)
P_CHAR_GREEN = paint("awe_char_green", _grain, _hex("#060d07", "#0c160d", "#142316", "#1d3320", "#284529"), 2)
P_CHAR_GREEN_DARK = paint("awe_char_green_dark", _grain, _hex("#040805", "#081009", "#0c160d", "#142316"), 1)
P_GOLDFIRE = paint("awe_goldfire", _glow, _hex("#b07a1c", "#ffb347", "#ffd66b", "#fff1c1", "#ffffff"), 2, glow=True)
P_CRATER = paint("awe_crater", _grain, NIGHT, 1)
P_CRATER_DARK = paint("awe_crater_dark", _grain, NIGHT, 0)
P_CLEFT = paint("awe_cleft", _bevel, _hex("#0b1626", "#13233a", "#1d3352", "#2a476e"), 1, noise=0.1)


def _ring(name, band, line):
    """A flat octagonal ring in the xz plane round the pivot, about one block across: eight glowing bars (four of them
    turned 45 degrees about y) and a thin hotter line on their inner edge."""
    from economy_machines import MModel
    m = MModel(name)
    m.group("ring")
    r, w, half = 7.25, 1.1, 3.05
    for turned in (False, True):
        rot = ("y", 45, (8, 8, 8)) if turned else None
        for (x0, z0, x1, z1) in ((8 - half, 8 + r - w / 2, 8 + half, 8 + r + w / 2), (8 - half, 8 - r - w / 2, 8 + half, 8 - r + w / 2),
                                 (8 + r - w / 2, 8 - half, 8 + r + w / 2, 8 + half), (8 - r - w / 2, 8 - half, 8 - r + w / 2, 8 + half)):
            m.box("band", (x0, 7.9, z0), (x1, 8.1, z1), band, rotation=rot)
    # the hot inner line: four bars only (the octagon's flats facing the axes), slightly above the band
    for (x0, z0, x1, z1) in ((8 - half, 8 + r - w / 2, 8 + half, 8 + r - w / 2 + 0.35), (8 - half, 8 - r + w / 2 - 0.35, 8 + half, 8 - r + w / 2),
                             (8 + r - w / 2, 8 - half, 8 + r - w / 2 + 0.35, 8 + half), (8 - r + w / 2 - 0.35, 8 - half, 8 - r + w / 2, 8 + half)):
        m.box("line", (x0, 8.1, z0), (x1, 8.2, z1), line)
    return _fx(m, 1.0)


def ability_fx_ring_rose():
    return _ring("ability_fx_ring_rose", P_ROSE, P_ROSE_HOT)


def ability_fx_ring_sky():
    return _ring("ability_fx_ring_sky", P_SKYB, P_SKYW_GLOW)


def ability_fx_ring_flame():
    return _ring("ability_fx_ring_flame", P_FLAME, P_FLAME_HOT)


def ability_fx_ring_jade():
    return _ring("ability_fx_ring_jade", P_JADE, P_GOLDFIRE)


def ability_fx_ring_lilac():
    return _ring("ability_fx_ring_lilac", P_LILAC_GLOW, P_LILAC_HOT)


def _blotch(name, base, dark, cracks, hot):
    """A burn flat on the ground round the pivot, about one block across: overlapping dark slabs (an irregular round
    stain), a darker heart, and glowing cracks running out from it."""
    from economy_machines import MModel
    m = MModel(name)
    m.group("stain")
    # each slab a hair higher than the last, so no two faces share a plane (no flicker where they overlap)
    for i, (x0, z0, x1, z1) in enumerate(((2.5, 4, 13.5, 12), (4, 2.5, 12, 13.5), (1.5, 6, 3, 10.5), (13, 5.5, 14.5, 10), (6, 1.5, 10.5, 3),
                                          (5.5, 13, 10, 14.5))):
        m.box("stain", (x0, 8 + 0.01 * i, z0), (x1, 8.07 + 0.01 * i, z1), base)
    m.box("heart", (5, 8.13, 5.5), (11, 8.16, 10.5), dark)
    m.group("cracks")
    for (x0, z0, x1, z1) in ((7.6, 1.5, 8.4, 6), (7.2, 10, 8.0, 14.5), (1.5, 7.4, 6, 8.2), (10.5, 8.2, 14.5, 9.0), (11, 4, 11.8, 7.5),
                             (4.5, 10.5, 5.3, 13), (4, 3.5, 6.5, 4.3)):
        m.box("crack", (x0, 8.17, z0), (x1, 8.21, z1), cracks)
    m.box("glow", (7.25, 8.22, 7.25), (8.75, 8.26, 8.75), hot)
    return _fx(m, 1.0)


def ability_fx_crater():
    return _blotch("ability_fx_crater", P_CRATER, P_CRATER_DARK, P_ROSE, P_ROSE_HOT)


def ability_fx_scorch():
    return _blotch("ability_fx_scorch", P_ASH, P_ASH_DARK, P_FLAME_DEEP, P_FLAME_HOT)


def ability_fx_dragon_scorch():
    return _blotch("ability_fx_dragon_scorch", P_CHAR_GREEN, P_CHAR_GREEN_DARK, P_GOLDFIRE, P_JADE_HOT)


def ability_fx_fissure():
    """A jagged cleft along z, one block long: dark lips stepping left and right, a glowing sky core down its middle."""
    from economy_machines import MModel
    m = MModel("ability_fx_fissure")
    m.group("cleft")
    steps = ((0, 3, -0.6), (3, 6, 0.5), (6, 9.5, -0.3), (9.5, 13, 0.6), (13, 16, -0.4))
    for (z0, z1, dx) in steps:
        m.box("lip", (8 + dx - 2.2, 8, z0), (8 + dx + 2.2, 8.08, z1), P_CLEFT)
        m.box("core", (8 + dx - 0.7, 8.08, z0), (8 + dx + 0.7, 8.16, z1), P_SKYB_HOT)
        m.box("glint", (8 + dx - 0.25, 8.16, z0 + 0.5), (8 + dx + 0.25, 8.22, z1 - 0.5), P_SKYW_GLOW)
    return _fx(m, 1.0)


def ability_fx_feather():
    """One red feather along z (quill at -z), its vane widening then narrowing, the last third burning."""
    m = Big("ability_fx_feather", 0.5)
    m.group("feather")
    m.bx("quill", (-0.4, -0.3, -12), (0.4, 0.3, 10), P_GILT)
    for (z0, z1, w, mat) in ((-9, -4, 2.5, P_RED_FEATHER_DARK), (-4, 2, 3.5, P_RED_FEATHER), (2, 6, 3, P_FLAME_DEEP), (6, 9, 2.2, P_FLAME),
                             (9, 11.5, 1.2, P_FLAME_HOT)):
        m.bx("vane", (-w, -0.15, z0), (w, 0.15, z1), mat)
    return _fx(m, 0.6)


def ability_fx_shard():
    """A long violet crystal shard, point up, a diamond in section (turned 45 degrees about y), a bright tip."""
    m = Big("ability_fx_shard", 0.5)
    m.group("shard")
    m.bx("body", (-2.5, -8, -2.5), (2.5, 6, 2.5), P_LILAC_LIGHT, rotation=("y", 45, (8, 8, 8)))
    m.bx("tip", (-1.5, 6, -1.5), (1.5, 10, 1.5), P_LILAC_HOT, rotation=("y", 45, (8, 8, 8)))
    m.bx("point", (-0.5, 10, -0.5), (0.5, 12, 0.5), P_LILAC_HOT)
    m.bx("butt", (-1.25, -10, -1.25), (1.25, -8, 1.25), P_LILAC_GLOW)
    return _fx(m, 0.8)


EFFECTS_POLISH = (ability_fx_ring_rose, ability_fx_ring_sky, ability_fx_ring_flame, ability_fx_ring_jade, ability_fx_ring_lilac,
                  ability_fx_crater, ability_fx_scorch, ability_fx_dragon_scorch, ability_fx_fissure, ability_fx_feather, ability_fx_shard)
ALL.update({f.__name__: f for f in EFFECTS_POLISH})
