"""
능력자 대전 weapons, worker C's share (농부 대지술사 중력술사 수호자 광부): the same frame and rules as
models/ability_weapons.py (upright along +y on the axis x = z = 8, the fist at GRIP_Y, the edge towards -x, flat faces
north / south; big ones drawn large and shrunk about the grip by their K).

    ability_weapon_farmer    큰 낫            heavy: a long straw-bound snath with a side peg, a broad rust-brown blade
                                             sweeping out to -x and curling down to its point, a bright honed edge
                                             under it, a sprig of green leaves and wheat tied at the collar
    ability_weapon_earth     바위 주먹 장갑    heavy: a boulder gauntlet round the fist: a leather-and-iron cuff, a
                                             rough brown stone mass, four knuckle stones out front, moss on it and
                                             amber light in its cracks
    ability_weapon_gravity   중력 구체 지팡이  heavy: a staff as tall as its holder, black with lilac glowing bands, a
                                             forked cradle under a floating glowing violet sphere, three black rings
                                             crossing round it at three angles
    ability_weapon_guardian  수호자의 철퇴    heavy: a long steel mace, a blue-wrapped grip, a big round head with a
                                             blue enamel band and glowing blue studs, spikes all round and on top
    ability_weapon_miner     광부 곡괭이      heavy: a long wooden haft, an iron head with two long curved picks
                                             honed bright at the points, a brass mining lamp glowing yellow on top

Effect models (ability_fx_*, shown by item displays through stsv:model/<name>; kit/Models.java): the pivot, model point
(8, 8, 8), is where the display stands; "fixed" is identity; the model's front is north (-z). Drawn about the pivot at
1 / k (FxModel), enlarged by the display's own scale in the game. The flat ones lie in the x-z plane (on the ground as
they are, no turn needed).

    ability_fx_reap         농부: the scythe's sweep, a flat crescent in front of the pivot (-z), leaf green outside,
                            wheat gold inside, thin at both tips
    ability_fx_sprout       농부: a thorny sprout standing on the pivot: a twisted stem, two broad leaves, thorns, a bud
    ability_fx_crack        대지술사: a flat star of ground cracks round the pivot, dark rock lips, amber light inside
    ability_fx_well         중력술사: a flat accretion ring round the pivot: a violet glowing octagon, a lilac rim, a
                            black hole in the middle
    ability_fx_ward         수호자: a flat ward sigil: a blue glowing octagon, a white cross, a diamond heart, studs
    ability_fx_rubble       광부: a low heap of broken stones on the pivot, two lamp-yellow ore glints in it
    ability_fx_clock_hand   시간술사: a flat golden clock hand from the pivot (its hub) out to -z, a diamond tip, a short
                            counterweight tail behind
"""

from models.ability_weapons import (P_IRON, P_IRON_DARK, P_LEATHER, P_SILVER, P_SILVER_DARK, P_STEEL, P_STEEL_DARK, P_WOOD, P_WOOD_DARK,
                                    _bevel, _crystal, _glow, _grain, _hex, _sized, _wrap, paint)
from models.skinset_frost import Shrunk
from models.toys import C, round_y, round_z  # noqa: F401

STRAW = _hex("#3d2f12", "#5e4a1c", "#8a6d2a", "#b8963e", "#d9bb62", "#f0d98a")
RUST = _hex("#1e100a", "#3a1d10", "#5a2e17", "#7a4220", "#9a5a2c", "#bd7a40")
LEAF = _hex("#1f3a12", "#2f5a1b", "#447a26", "#5e9a33", "#7cb342", "#a8d86a")
WHEAT = _hex("#7a5a18", "#a8822a", "#d4ab45", "#e8c66a", "#fbe7a4")
ROCK = _hex("#221b16", "#352b23", "#4c3f33", "#655446", "#7e6b59", "#9a8670", "#b5a189")
MOSS = _hex("#1a3110", "#284a17", "#3a6820", "#50862b", "#6aa236")
AMBER = _hex("#6e3606", "#b55f10", "#ff9b2e", "#ffc46b", "#ffe9b8", "#ffffff")
VOIDS = _hex("#07050c", "#0f0a18", "#181026", "#231837", "#30214a", "#40305e")
VIOLET = _hex("#2a1450", "#4a2785", "#7e57c2", "#a684e8", "#d7c4ff", "#f4eeff", "#ffffff")
BLUE = _hex("#0f2a52", "#1b4580", "#2f69b5", "#5c9ded", "#9cc6ff", "#e3f0ff", "#ffffff")
BLUEWRAP = _hex("#0b1a33", "#132b52", "#1d3f75", "#2b5799", "#3d70b8")
BRASS = _hex("#3d250a", "#6a4714", "#9c6d1f", "#cf9a30", "#f2c453", "#ffe7a0")
LAMP = _hex("#a8700c", "#e0a21a", "#ffd23f", "#ffeb8f", "#fff8d6", "#ffffff")

P_STRAW = paint("aw_c_straw", _wrap, STRAW, 3)
P_RUST = paint("aw_c_rust", _bevel, RUST, 3, noise=0.22)
P_RUST_DARK = paint("aw_c_rust_dark", _bevel, RUST, 2, noise=0.2)
P_LEAF = paint("aw_c_leaf", _crystal, LEAF, 3)
P_WHEAT = paint("aw_c_wheat", _bevel, WHEAT, 2)
P_ROCK = paint("aw_c_rock", _bevel, ROCK, 3, noise=0.2)
P_ROCK_DARK = paint("aw_c_rock_dark", _bevel, ROCK, 2, noise=0.2)
P_ROCK_LIGHT = paint("aw_c_rock_light", _bevel, ROCK, 4, noise=0.2)
P_MOSS = paint("aw_c_moss", _bevel, MOSS, 3, noise=0.35, glint=False)
P_AMBER = paint("aw_c_amber", _glow, AMBER, 2, glow=True)
P_VOID = paint("aw_c_void", _bevel, VOIDS, 3, noise=0.08)
P_VOID_DARK = paint("aw_c_void_dark", _bevel, VOIDS, 2, noise=0.08)
P_VIOLET = paint("aw_c_violet", _glow, VIOLET, 3, glow=True)
P_VIOLET_HOT = paint("aw_c_violet_hot", _glow, VIOLET, 4, glow=True)
P_LILAC = paint("aw_c_lilac", _glow, VIOLET, 4, glow=True)
P_BLUE = paint("aw_c_blue", _bevel, BLUE, 3, noise=0.05)
P_BLUE_GLOW = paint("aw_c_blue_glow", _glow, BLUE, 4, glow=True)
P_BLUEWRAP = paint("aw_c_bluewrap", _wrap, BLUEWRAP, 2)
P_BRASS = paint("aw_c_brass", _bevel, BRASS, 3)
P_LAMP = paint("aw_c_lamp", _glow, LAMP, 2, glow=True)
P_HANDLE = paint("aw_c_handle", _grain, _hex("#140c08", "#2a1a10", "#3f2a1a", "#5a3d24", "#77532f", "#946c3e"), 3)


# ================================================================================================
# 큰 낫: heavy, a scythe taller than its holder
# ================================================================================================

SCYTHE_K = 0.5


def ability_weapon_farmer():
    m = Shrunk("ability_weapon_farmer", SCYTHE_K)
    m.group("snath")
    round_y(m, "butt", 6, 10, 6, 10, -16, -13.5, P_IRON, 1)
    round_y(m, "snath", 6.5, 9.5, 6.5, 9.5, -13.5, 46, P_WOOD, 0.75)
    round_y(m, "grip", 6.2, 9.8, 6.2, 9.8, -4, 8, P_STRAW, 0.75)
    for y in (-5, 8):
        round_y(m, "grip_tie", 5.9, 10.1, 5.9, 10.1, y, y + 1, P_LEATHER, 0.75)
    # the side peg the other hand takes, half way up
    round_y(m, "peg_wrap", 6.2, 9.8, 6.2, 9.8, 18, 23, P_STRAW, 0.75)
    m.box("peg", (9.8, 19.75, 7.25), (14.5, 21.25, 8.75), P_WOOD_DARK)
    m.box("peg_knob", (14.5, 19.25, 6.75), (16, 21.75, 9.25), P_WOOD_DARK)
    m.group("collar")
    round_y(m, "collar", 5.75, 10.25, 5.75, 10.25, 41, 46.5, P_IRON, 1.25)
    round_y(m, "twine", 6.2, 9.8, 6.2, 9.8, 38.5, 40, P_STRAW, 0.75)
    m.box("tang", (5, 46.25, 7.2), (10.5, 49.5, 8.8), P_IRON_DARK)
    m.box("rivet", (7.25, 47.5, 6.9), (8.75, 49, 9.1), P_SILVER)
    # a sprig tied at the collar: two leaves and an ear of wheat
    m.box("leaf", (10.25, 38, 7.5), (12, 44, 8.5), P_LEAF, rotation=("z", -22.5, (10.25, 38, 8)))
    m.box("leaf", (3.75, 37, 7.6), (5.75, 42, 8.4), P_LEAF, rotation=("z", 22.5, (5.75, 37, 8)))
    m.box("wheat", (10.5, 39.5, 8.6), (11.75, 45.5, 9.6), P_WHEAT, rotation=("z", -22.5, (10.5, 39.5, 9)))
    m.group("blade")
    # the blade: out along -x from the heel, its back rising and falling, the point curling down
    segs = ((1.5, 10, 46.5, 56), (-5, 1.5, 46.5, 56.5), (-11, -5, 46.75, 56), (-16.5, -11, 46.5, 54.75), (-21, -16.5, 46, 53),
            (-24.5, -21, 45, 51), (-27.5, -24.5, 43.5, 48.75), (-29.5, -27.5, 41.75, 46.25), (-31, -29.5, 40, 43.5))
    for i, (x0, x1, y0, y1) in enumerate(segs):
        m.box("blade", (x0, y0 + 1, 7.35), (x1, y1 - 1, 8.65), P_RUST if i % 2 else P_RUST_DARK)
        m.box("spine", (x0, y1 - 1, 7.25), (x1, y1, 8.75), P_IRON_DARK)
        m.box("edge", (x0, y0, 7.55), (x1, y0 + 1, 8.45), P_SILVER)
    m.box("tip", (-32, 39, 7.65), (-31, 41, 8.35), P_SILVER)
    return _sized(m, 1.35, 1.05)


# ================================================================================================
# 바위 주먹 장갑: heavy, a boulder round the fist
# ================================================================================================

FIST_K = 0.85


def ability_weapon_earth():
    m = Shrunk("ability_weapon_earth", FIST_K)
    m.group("cuff")
    round_y(m, "cuff", 3, 13, 3, 13, -8, -2, P_LEATHER, 2)
    for y in (-7.5, -4):
        round_y(m, "cuff_band", 2.6, 13.4, 2.6, 13.4, y, y + 1.25, P_IRON, 2)
    m.box("cuff_stud", (7.25, -6.5, 2.2), (8.75, -5, 2.6), P_SILVER)
    m.group("rock")
    # the mass round the hand: rough, a little lopsided
    m.box("mass", (1, -2, 2), (15, 11, 14), P_ROCK)
    m.box("mass_bulge", (2.5, 0, 14), (12.5, 9.5, 15.5), P_ROCK_DARK)
    m.box("mass_bulge", (4, 1, 0.5), (13, 10, 2), P_ROCK_LIGHT)
    m.box("mass_side", (15, 0.5, 3.5), (16.5, 9, 12.5), P_ROCK_DARK)
    m.box("thumb", (-1.5, 2, 4.5), (1, 9.5, 10.5), P_ROCK_LIGHT)
    m.box("thumb_tip", (-1, 9.5, 5.5), (1.5, 12, 9.5), P_ROCK)
    # four knuckle stones across the front
    for i, (x0, x1, top) in enumerate(((1.25, 4.5, 14), (4.75, 8, 15), (8.25, 11.5, 14.75), (11.75, 14.75, 13.5))):
        m.box("knuckle", (x0, 11, 3.5 + (i % 2) * 0.5), (x1, top, 12.5 - (i % 2) * 0.5), P_ROCK_LIGHT if i % 2 else P_ROCK)
    # moss on top and down the side, amber light in the cracks
    m.box("moss", (2, 11, 13.25), (8, 12.5, 14.4), P_MOSS)
    m.box("moss", (3, 4, 15.5), (9, 8.5, 16.1), P_MOSS)
    m.box("moss", (9, -2, 1.4), (13.5, 2.5, 2.05), P_MOSS)
    m.box("moss", (15, 6, 11), (16.65, 9.25, 12.75), P_MOSS)
    m.box("crack", (6.5, 0, 15.5), (7.25, 3.5, 15.75), P_AMBER)
    m.box("crack", (7.25, 3.25, 15.5), (10.5, 4, 15.75), P_AMBER)
    m.box("crack", (5, 5, 0.25), (5.75, 9.75, 0.5), P_AMBER)
    m.box("crack", (5.75, 5, 0.25), (8.5, 5.75, 0.5), P_AMBER)
    m.box("crack", (16.5, 2, 6), (16.75, 7, 6.75), P_AMBER)
    m.box("crack", (-1.75, 4, 7), (-1.5, 8, 7.75), P_AMBER)
    return _sized(m, 1.3, 1.0)


# ================================================================================================
# 중력 구체 지팡이: heavy, as tall as its holder
# ================================================================================================

GRAV_K = 0.54


def _ring(m, name, half, cy, axis, angle):
    """A square ring of four bars round the sphere's middle (8, cy, 8), in the plane across axis, then turned."""
    c, t = C, 0.7
    if axis == "y":       # lying flat (x-z)
        bars = (((c - half, cy - t, c - half), (c + half, cy + t, c - half + 2 * t)), ((c - half, cy - t, c + half - 2 * t), (c + half, cy + t, c + half)),
                ((c - half, cy - t, c - half + 2 * t), (c - half + 2 * t, cy + t, c + half - 2 * t)),
                ((c + half - 2 * t, cy - t, c - half + 2 * t), (c + half, cy + t, c + half - 2 * t)))
    elif axis == "z":     # standing, facing north (x-y)
        bars = (((c - half, cy - half, c - t), (c + half, cy - half + 2 * t, c + t)), ((c - half, cy + half - 2 * t, c - t), (c + half, cy + half, c + t)),
                ((c - half, cy - half + 2 * t, c - t), (c - half + 2 * t, cy + half - 2 * t, c + t)),
                ((c + half - 2 * t, cy - half + 2 * t, c - t), (c + half, cy + half - 2 * t, c + t)))
    else:                 # standing, facing east (z-y)
        bars = (((c - t, cy - half, c - half), (c + t, cy - half + 2 * t, c + half)), ((c - t, cy + half - 2 * t, c - half), (c + t, cy + half, c + half)),
                ((c - t, cy - half + 2 * t, c - half), (c + t, cy + half - 2 * t, c - half + 2 * t)),
                ((c - t, cy - half + 2 * t, c + half - 2 * t), (c + t, cy + half - 2 * t, c + half)))
    for a, b in bars:
        m.box(name, a, b, P_VOID, rotation=(axis, angle, (c, cy, c)))


def ability_weapon_gravity():
    m = Shrunk("ability_weapon_gravity", GRAV_K)
    m.group("shaft")
    round_y(m, "butt", 5.75, 10.25, 5.75, 10.25, -22, -19, P_IRON_DARK, 1)
    m.box("butt_spike", (7, -24.5, 7), (9, -22, 9), P_VOID)
    round_y(m, "shaft", 6.25, 9.75, 6.25, 9.75, -19, 33, P_VOID, 0.75)
    round_y(m, "grip", 5.9, 10.1, 5.9, 10.1, -3, 7, P_LEATHER, 0.75)
    for y in (-4.25, 12, 20, 27):
        round_y(m, "band", 5.6, 10.4, 5.6, 10.4, y, y + 1, P_VIOLET if y > 0 else P_IRON, 1)
    m.group("cradle")
    round_y(m, "collar", 5, 11, 5, 11, 30, 33.5, P_VOID_DARK, 1.25)
    for sx in (-1, 1):
        x0 = C + sx * 2.75
        for (y0, y1, out, w) in ((33.5, 36, 0.75, 2), (36, 38.5, 2, 1.75), (38.5, 40.5, 3, 1.5), (40.5, 42, 3.25, 1.25)):
            x = x0 + sx * out
            m.box("fork", (min(x, x + sx * w), y0, 7.3), (max(x, x + sx * w), y1, 8.7), P_VOID_DARK)
        m.box("fork_tip", (C + sx * 6.75 - 0.5, 42, 7.5), (C + sx * 6.75 + 0.5, 43.5, 8.5), P_LILAC)
    m.group("sphere")
    cy = 47.5
    round_y(m, "sphere", 3, 13, 3, 13, cy - 4, cy + 4, P_VIOLET, 2.5)
    round_y(m, "sphere_cap", 4.5, 11.5, 4.5, 11.5, cy - 5.25, cy - 4, P_VIOLET, 2)
    round_y(m, "sphere_cap", 4.5, 11.5, 4.5, 11.5, cy + 4, cy + 5.25, P_VIOLET, 2)
    m.box("sphere_heart", (6.25, cy - 2, 2.75), (9.75, cy + 2, 13.25), P_VIOLET_HOT)
    m.box("sphere_heart", (2.75, cy - 2, 6.25), (13.25, cy + 2, 9.75), P_VIOLET_HOT)
    m.box("sphere_core", (6.5, cy - 1.5, 6.5), (9.5, cy + 1.5, 9.5), P_VOID_DARK)
    m.group("rings")
    _ring(m, "ring", 8.5, cy, "y", 22.5)
    _ring(m, "ring", 8, cy, "z", 22.5)
    _ring(m, "ring", 7.5, cy, "x", -22.5)
    return _sized(m, 1.35, 1.05)


# ================================================================================================
# 수호자의 철퇴: heavy, a spiked mace with a head like a chest
# ================================================================================================

MACE_K = 0.66


def ability_weapon_guardian():
    m = Shrunk("ability_weapon_guardian", MACE_K)
    m.group("handle")
    round_y(m, "pommel", 5.5, 10.5, 5.5, 10.5, -10, -7, P_STEEL, 1.25)
    m.box("pommel_gem", (7.25, -11, 7.25), (8.75, -10, 8.75), P_BLUE_GLOW)
    round_y(m, "grip", 6.4, 9.6, 6.4, 9.6, -7, 8, P_BLUEWRAP, 0.75)
    for y in (-1, 8):
        round_y(m, "grip_band", 6, 10, 6, 10, y, y + 1.25, P_SILVER, 0.75)
    round_y(m, "shaft", 6.75, 9.25, 6.75, 9.25, 9.25, 27, P_STEEL_DARK, 0.5)
    round_y(m, "shaft_band", 6.4, 9.6, 6.4, 9.6, 17, 18.5, P_BLUE, 0.75)
    round_y(m, "flange", 5, 11, 5, 11, 24.5, 27.5, P_STEEL, 1.25)
    m.group("head")
    cy = 34.5
    round_y(m, "head", 1, 15, 1, 15, cy - 5, cy + 5, P_STEEL, 3)
    round_y(m, "head_cap", 3, 13, 3, 13, cy - 7, cy - 5, P_STEEL_DARK, 2.25)
    round_y(m, "head_cap", 3, 13, 3, 13, cy + 5, cy + 7, P_STEEL_DARK, 2.25)
    round_y(m, "band", 0.75, 15.25, 0.75, 15.25, cy - 0.75, cy + 0.75, P_BLUE, 3)
    for (a, b) in (((7.25, cy - 3.5, 0.75), (8.75, cy - 2, 1.25)), ((7.25, cy - 3.5, 14.75), (8.75, cy - 2, 15.25)),
                   ((0.75, cy - 3.5, 7.25), (1.25, cy - 2, 8.75)), ((14.75, cy - 3.5, 7.25), (15.25, cy - 2, 8.75))):
        m.box("stud", a, b, P_BLUE_GLOW)
    # spikes: four round the band, four turned between them, a crown on top
    for rot in (None, ("y", 45, (C, cy, C))):
        for (a, b, ta, tb) in (((-2.5, cy - 1, 7), (1, cy + 1, 9), (-4, cy - 0.5, 7.5), (-2.5, cy + 0.5, 8.5)),
                               ((15, cy - 1, 7), (18.5, cy + 1, 9), (18.5, cy - 0.5, 7.5), (20, cy + 0.5, 8.5)),
                               ((7, cy - 1, -2.5), (9, cy + 1, 1), (7.5, cy - 0.5, -4), (8.5, cy + 0.5, -2.5)),
                               ((7, cy - 1, 15), (9, cy + 1, 18.5), (7.5, cy - 0.5, 18.5), (8.5, cy + 0.5, 20))):
            m.box("spike", a, b, P_SILVER, rotation=rot)
            m.box("spike_tip", ta, tb, P_SILVER_DARK, rotation=rot)
    for (x, z) in ((4.5, 4.5), (11.5, 4.5), (4.5, 11.5), (11.5, 11.5)):
        m.box("crown", (x - 0.75, cy + 7, z - 0.75), (x + 0.75, cy + 9, z + 0.75), P_SILVER)
    m.box("top_spike", (7, cy + 7, 7), (9, cy + 10.5, 9), P_SILVER)
    m.box("top_tip", (7.5, cy + 10.5, 7.5), (8.5, cy + 12, 8.5), P_SILVER_DARK)
    return _sized(m, 1.35, 1.0)


# ================================================================================================
# 광부 곡괭이: heavy, a double-headed pick with a lamp
# ================================================================================================

PICK_K = 0.55


def ability_weapon_miner():
    m = Shrunk("ability_weapon_miner", PICK_K)
    m.group("haft")
    round_y(m, "butt", 6, 10, 6, 10, -14, -11.5, P_IRON, 1)
    round_y(m, "haft", 6.5, 9.5, 6.5, 9.5, -11.5, 34, P_HANDLE, 0.75)
    round_y(m, "grip", 6.2, 9.8, 6.2, 9.8, -4, 7, P_LEATHER, 0.75)
    round_y(m, "wedge", 6, 10, 6, 10, 28.5, 31, P_IRON_DARK, 1)
    m.group("head")
    m.box("socket", (4.5, 31, 5.5), (11.5, 40, 10.5), P_IRON)
    m.box("socket_rivet", (7.25, 33, 5.2), (8.75, 34.5, 10.8), P_SILVER)
    # two picks, out and curving down, honed bright at the points
    arm = ((4.5, 33, 40, 2), (6, 33, 40, 1.9), (5.5, 32.5, 38.75, 1.6), (4.5, 31.5, 37, 1.35), (3.5, 30.25, 35, 1.1), (2.5, 29, 33, 0.9),
           (1.75, 27.75, 31, 0.7))
    for sx in (-1, 1):
        x = C - 3.5 if sx < 0 else C + 3.5
        for i, (w, y0, y1, hz) in enumerate(arm[1:]):
            nx = x + sx * w
            lo, hi = min(x, nx), max(x, nx)
            bright = i >= len(arm) - 3
            m.box("pick", (lo, y0, C - hz), (hi, y1, C + hz), P_SILVER if bright else (P_IRON if i % 2 else P_IRON_DARK))
            x = nx
        m.box("point", (x - 0.75 if sx > 0 else x - 0.5, 26.5, C - 0.4), (x + 0.5 if sx > 0 else x + 0.75, 28, C + 0.4), P_SILVER)
    m.group("lamp")
    m.box("lamp_base", (6, 40, 6), (10, 41.5, 10), P_BRASS)
    m.box("lamp_glass", (6.5, 41.5, 6.5), (9.5, 45, 9.5), P_LAMP)
    m.box("lamp_cap", (6, 45, 6), (10, 46.25, 10), P_BRASS)
    m.box("lamp_ring", (7.25, 46.25, 7.75), (8.75, 47.75, 8.25), P_BRASS)
    m.box("lamp_lens", (6.75, 42, 5.75), (9.25, 44.5, 6.5), P_LAMP)
    return _sized(m, 1.35, 1.05)


# ================================================================================================
# Effect models
# ================================================================================================

GOLD = _hex("#5a3a08", "#8f6214", "#c99a2e", "#ffc94a", "#ffe49a", "#fff6d8")
CRACK = _hex("#120c08", "#1f1610", "#2c2018", "#3b2a1c", "#4c3828")
STONE = _hex("#3a3836", "#4f4c49", "#6e6a66", "#8a8580", "#a8a39d")
KHAKI = _hex("#4a3f30", "#6b5b45", "#857258", "#9e8a6d", "#b8a487")
P_LEAF_GLOW = paint("aw_c_leaf_glow", _glow, LEAF, 3, glow=True)
P_WHEAT_GLOW = paint("aw_c_wheat_glow", _glow, WHEAT, 2, glow=True)
P_CRACK = paint("aw_c_crack", _bevel, CRACK, 2, noise=0.25, glint=False)
P_STONE = paint("aw_c_stone", _bevel, STONE, 2, noise=0.25)
P_KHAKI = paint("aw_c_khaki", _bevel, KHAKI, 2, noise=0.25)
P_GOLD_GLOW = paint("aw_c_gold_glow", _glow, GOLD, 3, glow=True)
P_GOLD_HOT = paint("aw_c_gold_hot", _glow, GOLD, 4, glow=True)
P_WHITE_GLOW = paint("aw_c_white_glow", _glow, BLUE, 5, glow=True)


class FxModel(Shrunk):
    """An effect model: every box placed k times as far from the pivot (8, 8, 8) as drawn (so it is drawn at 1 / k, one
    texel a drawn unit); the display's scale enlarges it in the game."""

    def _p(self, p):
        return tuple(8 + self.k * (p[i] - 8) for i in range(3))

    def bx(self, name, a, b, mat, **kw):
        """A box from a to b, both relative to the pivot (drawn units)."""
        return self.box(name, tuple(8 + v for v in a), tuple(8 + v for v in b), mat, **kw)


def _fx(m, gui=0.4):
    """An effect model's views: "fixed" identity (the item display), a turned look for the inventory."""
    m.display = {
        "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
        "gui": {"rotation": [35, 145, 0], "translation": [0, 0, 0], "scale": [gui, gui, gui]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [gui * 0.6] * 3},
        "head": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [gui] * 3},
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [gui * 0.6] * 3},
        "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [gui * 0.6] * 3},
    }
    return m


FLAT = {}     # every face kept (a decal seen from under a ledge must not be hollow)


def _arm(m, name, base, rot, length, width, height, mat, start=0.0, y=0.0):
    """A flat bar from the pivot out along base (+x, -x, +z or -z), start..length, then turned about y by rot (degrees,
    a multiple of 22.5 up to 45) about the pivot."""
    sx, sz = {"+x": (1, 0), "-x": (-1, 0), "+z": (0, 1), "-z": (0, -1)}[base]
    if sx:
        x0, x1 = sorted((sx * start, sx * length))
        a, b = (x0, y, -width / 2), (x1, y + height, width / 2)
    else:
        z0, z1 = sorted((sz * start, sz * length))
        a, b = (-width / 2, y, z0), (width / 2, y + height, z1)
    m.bx(name, a, b, mat, faces=FLAT, rotation=("y", rot, (8, 8, 8)) if rot else None)


def _octagon(m, name, R, w, h, mat, y=0.0):
    """A flat octagonal ring of eight bars, apothem R (drawn units), bar width w (the box rotation rule of the game:
    about +y right-handed, so a bar along z turned by a points to (sin a, cos a))."""
    import math
    half = R * 0.4142 + 0.15
    for deg in (0, 45, 90, 135, 180, -135, -90, -45):
        th = math.radians(deg)
        cx, cz = R * math.cos(th), R * math.sin(th)
        if deg in (90, -90):
            a, b, rot = (cx - half, y, cz - w / 2), (cx + half, y + h, cz + w / 2), None
        else:
            a, b = (cx - w / 2, y, cz - half), (cx + w / 2, y + h, cz + half)
            rot = None if deg in (0, 180) else ("y", -45 if deg in (45, -135) else 45, (8 + cx, 8 + y, 8 + cz))
        m.bx(name, a, b, mat, faces=FLAT, rotation=rot)


def ability_fx_reap():
    """Five tangent blades round an arc of radius R in front (-z), at -45 .. 45 degrees, tapering to the tips."""
    import math
    m = FxModel("ability_fx_reap", 0.5)
    m.group("sweep")
    R = 13.0
    for i, (deg, half, w) in enumerate(((-45, 3.4, 1.4), (-22.5, 3.0, 2.4), (0, 3.0, 3.0), (22.5, 3.0, 2.4), (45, 3.4, 1.4))):
        th = math.radians(deg)
        cx, cz = R * math.sin(th), -R * math.cos(th)
        # a box along x (the tangent at deg 0), centred on the arc, turned to the tangent
        o = (8 + cx, 8, 8 + cz)
        a = (cx - half, -0.4, cz - w / 2)
        b = (cx + half, 0.4, cz + w / 2)
        rot = None if deg == 0 else ("y", -deg, o)
        m.bx("edge", a, b, P_LEAF_GLOW, rotation=rot)
        m.bx("core", (cx - half * 0.8, -0.2, cz + w / 2), (cx + half * 0.8, 0.2, cz + w / 2 + max(0.6, w * 0.35)), P_WHEAT_GLOW,
             rotation=rot)
    return _fx(m, 0.35)


def ability_fx_sprout():
    m = FxModel("ability_fx_sprout", 0.5)
    m.group("stem")
    m.bx("root", (-2, 0, -2), (2, 1, 2), P_MOSS)
    m.bx("stem", (-0.75, 1, -0.75), (0.75, 9, 0.75), P_LEAF)
    m.bx("stem_top", (-0.6, 9, -0.6), (0.6, 14, 0.6), P_LEAF, rotation=("z", 22.5, (8, 17, 8)))
    m.bx("bud", (-1.5, 13.5, -1.5), (1.5, 16.5, 1.5), P_WHEAT, rotation=("y", 45, (8, 23, 8)))
    m.group("leaves")
    m.bx("leaf", (0.5, 5, -1.25), (7.5, 5.6, 1.25), P_LEAF, rotation=("z", 22.5, (8.5, 13, 8)))
    m.bx("leaf", (-7.5, 7, -1.25), (-0.5, 7.6, 1.25), P_LEAF, rotation=("z", -22.5, (7.5, 15, 8)))
    m.bx("leaf_tip", (6.5, 5.6, -0.75), (9, 6.1, 0.75), P_LEAF_GLOW, rotation=("z", 22.5, (8.5, 13, 8)))
    m.bx("leaf_tip", (-9, 7.6, -0.75), (-6.5, 8.1, 0.75), P_LEAF_GLOW, rotation=("z", -22.5, (7.5, 15, 8)))
    m.group("thorns")
    for (x, y, z) in ((0.75, 3, 0), (-1.5, 6, 0), (0, 10, 0.6), (0, 4.5, -1.5)):
        m.bx("thorn", (x, y, z - 0.25), (x + 0.75, y + 0.5, z + 0.25), P_WHEAT)
    return _fx(m, 0.6)


def ability_fx_crack():
    m = FxModel("ability_fx_crack", 0.5)
    arms = (("+x", 0, 14, 2.4), ("-x", 0, 11, 2.0), ("+z", 0, 13, 2.2), ("-z", 0, 9, 1.8), ("+x", 45, 12, 2.2), ("-x", 45, 8, 1.6),
            ("+z", 45, 10, 1.8), ("-z", -22.5, 13, 2.2))
    m.group("lips")
    for base, rot, length, w in arms:
        _arm(m, "lip", base, rot, length, w, 0.5, P_CRACK, 1.0)
    m.group("glow")
    for base, rot, length, w in arms:
        _arm(m, "seam", base, rot, length - 1.5, w * 0.4, 0.6, P_AMBER, 1.5, 0.1)
    m.bx("heart", (-2.5, 0.15, -2.5), (2.5, 0.8, 2.5), P_AMBER, faces=FLAT, rotation=("y", 45, (8, 8, 8)))
    return _fx(m, 0.3)


def ability_fx_well():
    m = FxModel("ability_fx_well", 0.5)
    m.group("ring")
    _octagon(m, "ring", 11.0, 2.6, 0.6, P_VIOLET)
    m.group("rim")
    _octagon(m, "rim", 13.6, 0.8, 0.4, P_LILAC, 0.1)
    m.group("hole")
    m.bx("hole", (-7, 0.05, -7), (7, 0.4, 7), P_VOID_DARK, faces=FLAT)
    m.bx("hole", (-7, 0.06, -7), (7, 0.42, 7), P_VOID_DARK, faces=FLAT, rotation=("y", 45, (8, 8, 8)))
    m.bx("lip", (-4, 0.1, -4), (4, 0.5, 4), P_VIOLET_HOT, faces=FLAT, rotation=("y", 22.5, (8, 8, 8)))
    m.bx("core", (-3.2, 0.2, -3.2), (3.2, 0.6, 3.2), P_VOID, faces=FLAT, rotation=("y", 22.5, (8, 8, 8)))
    return _fx(m, 0.3)


def ability_fx_ward():
    import math
    m = FxModel("ability_fx_ward", 0.5)
    m.group("ring")
    _octagon(m, "ring", 12.0, 1.8, 0.6, P_BLUE_GLOW)
    m.group("cross")
    m.bx("cross", (-1, 0.1, -9), (1, 0.7, 9), P_WHITE_GLOW, faces=FLAT)
    m.bx("cross", (-9, 0.15, -1), (9, 0.65, 1), P_WHITE_GLOW, faces=FLAT)
    m.bx("inner", (-5, 0.05, -5), (5, 0.45, 5), P_BLUE, faces=FLAT, rotation=("y", 45, (8, 8, 8)))
    m.bx("heart", (-2.2, 0.2, -2.2), (2.2, 1.0, 2.2), P_BLUE_GLOW, faces=FLAT, rotation=("y", 45, (8, 8, 8)))
    m.group("studs")
    for angle in (45, 135, -45, -135):
        th = math.radians(angle)
        x, z = 8.5 * math.cos(th), 8.5 * math.sin(th)
        m.bx("stud", (x - 0.9, 0.1, z - 0.9), (x + 0.9, 1.0, z + 0.9), P_STEEL, faces=FLAT)
    return _fx(m, 0.3)


def ability_fx_rubble():
    m = FxModel("ability_fx_rubble", 0.5)
    m.group("stones")
    stones = ((-6, 0, -3, 6, 5, 5, P_STONE, 0), (1, 0, -6, 5, 4, 5, P_KHAKI, 22.5), (2, 0, 1, 6, 6, 6, P_STONE, -22.5),
              (-4, 0, 3, 4, 3, 4, P_KHAKI, 45), (-1, 4, -2, 4, 4, 4, P_STONE, 22.5), (6, 0, -1, 3, 2, 3, P_KHAKI, 0),
              (-8, 0, 1, 3, 2, 3, P_STONE, 45))
    for (x, y, z, w, h, d, mat, rot) in stones:
        r = ("y", rot, (8 + x + w / 2, 8 + y, 8 + z + d / 2)) if rot else None
        m.bx("stone", (x, y, z), (x + w, y + h, z + d), mat, faces=FLAT, rotation=r)
    m.group("ore")
    m.bx("ore", (-3, 2.5, -2.6), (-1.6, 3.9, -1.9), P_LAMP)
    m.bx("ore", (4.2, 3.5, 2.5), (5.4, 4.7, 3.2), P_LAMP)
    return _fx(m, 0.45)


def ability_fx_clock_hand():
    m = FxModel("ability_fx_clock_hand", 0.5)
    m.group("hand")
    m.bx("hub", (-2, 0, -2), (2, 1.2, 2), P_GOLD_HOT, faces=FLAT, rotation=("y", 45, (8, 8, 8)))
    m.bx("shaft", (-0.9, 0.2, -22), (0.9, 0.9, 0), P_GOLD_GLOW, faces=FLAT)
    m.bx("tail", (-1.3, 0.2, 0), (1.3, 0.9, 6), P_GOLD_GLOW, faces=FLAT)
    m.bx("weight", (-2.4, 0.15, 5), (2.4, 0.95, 8), P_GOLD_HOT, faces=FLAT)
    m.bx("tip", (-2.6, 0.25, -26.6), (2.6, 0.85, -21.4), P_GOLD_HOT, faces=FLAT, rotation=("y", 45, (8, 8, -16)))
    m.bx("tip_point", (-0.6, 0.3, -31), (0.6, 0.8, -26), P_GOLD_HOT, faces=FLAT)
    return _fx(m, 0.3)


EFFECTS = (ability_fx_reap, ability_fx_sprout, ability_fx_crack, ability_fx_well, ability_fx_ward, ability_fx_rubble, ability_fx_clock_hand)

ALL = {f.__name__: f for f in (ability_weapon_farmer, ability_weapon_earth, ability_weapon_gravity, ability_weapon_guardian, ability_weapon_miner)
       + EFFECTS}

ROWS = [("ability_weapon_farmer", "큰 낫 (무거움: 키보다 긴 낫)"), ("ability_weapon_earth", "바위 주먹 장갑 (무거움: 주먹을 감싼 바위)"),
        ("ability_weapon_gravity", "중력 구체 지팡이 (무거움: 키만 한 지팡이)"), ("ability_weapon_guardian", "수호자의 철퇴 (무거움: 몸통만 한 머리)"),
        ("ability_weapon_miner", "광부 곡괭이 (무거움: 날이 둘인 큰 곡괭이)")]

TITLE = "능력자 대전 무기 (C)"


def item_definitions():
    return {}
