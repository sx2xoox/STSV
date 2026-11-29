"""
능력자 대전 weapons, worker D's share (the mind-game abilities): same frame and rules as models/ability_weapons.py
(upright on x = z = 8, the hand at GRIP_Y, flat faces north / south; drawn large with Shrunk so each carries detail).

    ability_weapon_gambler   카드 부채      light: five glowing playing cards fanned from a gold rivet (the middle one a
                                           gold-trimmed ace), their gathered ends a little deck in the fist
    ability_weapon_disguise  가면 지팡이    light: a short black wand topped with a grinning white mask (black happy
                                           eyes, a wide grin, rosy cheeks), grey jester ribbons with gold bells
    ability_weapon_curse     저주 인형 바늘  light: a long doll's needle: a silver shaft with a glowing violet rune line,
                                           a sharp point, a grip wound in violet thread, the needle's eye for a pommel
    ability_weapon_mirror    거울 원반      medium: a round silver-rimmed mirror on a short handle (a shield you swing),
                                           a bright streak across the glass, filigree points round the rim
    ability_weapon_vampire   핏빛 세검      medium: a slender dark-crimson rapier, bat-wing guard, a glowing ruby pommel

Effect models (ability_fx_*, item displays through stsv:model/<name>, kit/Models.java): the pivot, model point (8, 8, 8),
is where the display stands; "fixed" is identity; the model's front is north (-z) and the renderer turns it 180 degrees
about y. Drawn about the pivot at 1 / k (Big) for fine texels.

    ability_fx_card          a glowing playing card standing in the x-y plane (rose suit), 0.31 x 0.44 blocks
    ability_fx_card_gold     the same card with a gold suit and rim (the ace: 6, 대박)
    ability_fx_die           a white die 0.375 blocks a side, glowing rose pips; model up = 1, down = 6, north = 2,
                             south = 5, east = 3, west = 4 (opposite faces add to 7). After the renderer's half turn
                             about y, in display space: +y 1, -y 6, +z 2, -z 5, -x 3, +x 4 (Gambler.java DIE_FACES)
    ability_fx_coin          a gold chip standing up (faces north / south), a rose gem in its heart
    ability_fx_mask          the grinning white mask, flat, the same face on both sides (the 변장술사's bolt and theft)
    ability_fx_sigil         a curse circle lying flat (thin in y), 1.5 blocks across at scale 1: a glowing violet
                             ring of 16 strokes, an inner ring of 8, an eye-diamond in the middle
    ability_fx_mirror_shard  a long silver mirror shard standing in the x-y plane, point up, a bright edge line
    ability_fx_clone_shard   the same shard in the 분신술사's cyan glass
    ability_fx_moon          a blood moon: a crimson glowing disc facing north / south, darker craters
"""

# ALL / ROWS exist before the shared module is imported: it imports this one back (to merge us), and this one may be
# the first imported (toys_preview.py --module ability_weapons_d)
ALL, ROWS = {}, []

import math

from models.ability_weapons import (BLACK, IRON, LEATHER, SILVER, P_BLACK, P_IRON, P_LEATHER, P_SILVER, P_SILVER_DARK,  # noqa: F401
                                    _bevel, _clamp, _crystal, _glow, _hex, _sized, _wrap, paint)
from models.skinset_frost import Shrunk
from models.toys import C, round_y, round_z
from models.ability_weapons import CYAN, P_CYAN  # noqa: E402

ROSE = _hex("#6e1530", "#a8264a", "#e94e77", "#f78aa6", "#ffd0dc", "#ffffff")
CREAM = _hex("#b9ac98", "#ddd2bf", "#f4ecdc", "#fffaf0", "#ffffff")
GOLDS = _hex("#7a4a08", "#b07514", "#e0a42c", "#ffd54a", "#fff0a8", "#ffffff")
ASH = _hex("#3a3a3a", "#5e5e5e", "#8a8a8a", "#bdbdbd", "#e0e0e0", "#ffffff")
INKS = _hex("#050506", "#0e0e10", "#1a1a1e", "#26262b")
VIOLET = _hex("#2a0636", "#4a0f5e", "#6d1a86", "#8e24aa", "#c160d6", "#ecc2f5", "#ffffff")
MIRROR = _hex("#5d7f96", "#8fb2c8", "#bcd6e6", "#e2f0f8", "#f6fbff", "#ffffff")
BLOOD = _hex("#2a0306", "#4a070c", "#7a0f16", "#b71c1c", "#e04848", "#ff9a9a", "#ffffff")


def _card(w, h, face, rnd, ramp, base, ink=None):
    """A playing card face: a rim of the suit colour, cream paper, a corner index and a diamond in the middle."""
    ink = ink or ROSE
    out = []
    cx, cy = (w - 1) / 2, (h - 1) / 2
    for y in range(h):
        row = []
        for x in range(w):
            if min(w, h) < 4:
                row.append(_clamp(ramp, base))
                continue
            if x == 0 or y == 0 or x == w - 1 or y == h - 1:
                c = _clamp(ink, 2)
            elif x == 1 or y == 1 or x == w - 2 or y == h - 2:
                c = _clamp(ramp, base - 1 if (x + y) % 2 else base)
            else:
                c = _clamp(ramp, base + (1 if y < h / 3 else 0))
            # the diamond (suit) in the middle, an index pip top left and bottom right
            if abs(x - cx) / max(1, w * 0.22) + abs(y - cy) / max(1, h * 0.2) <= 1:
                c = _clamp(ink, 3 if abs(x - cx) + abs(y - cy) < 1.5 else 2)
            if (x in (2, 3) and y in (2, 3)) or (x in (w - 3, w - 4) and y in (h - 3, h - 4)):
                c = _clamp(ink, 2)
            row.append(c)
        out.append(row)
    return out


def _mirror(w, h, face, rnd, ramp, base):
    """Polished glass: a cool sky gradient, two bright diagonal streaks, a darker rim."""
    out = []
    for y in range(h):
        row = []
        for x in range(w):
            t = (x + y) / max(1, w + h - 2)
            i = base + (1 if t < 0.4 else 0) - (1 if t > 0.8 else 0)
            d = (x - y) - (w - h) / 2
            if abs(d + w * 0.15) < 1.2 or abs(d - w * 0.12) < 0.6:
                i = len(ramp) - 1
            if x == 0 or y == 0 or x == w - 1 or y == h - 1:
                i -= 1
            row.append(_clamp(ramp, i))
        out.append(row)
    return out


P_CARD = paint("aw_card", _card, CREAM, 2, glow=True)
P_CARD_ACE = paint("aw_card_ace", _card, CREAM, 2, glow=True, ink=GOLDS)
P_CARD_EDGE = paint("aw_card_edge", _bevel, CREAM, 2, noise=0.02, glint=False)
P_GOLD_RIVET = paint("aw_gold_rivet", _bevel, GOLDS, 3)
P_ROSE_GEM = paint("aw_rose_gem", _glow, ROSE, 3, glow=True)
P_MASK = paint("aw_mask", _bevel, CREAM, 3, noise=0.03)
P_INK = paint("aw_ink", _bevel, INKS, 1, noise=0.0, glint=False)
P_CHEEK = paint("aw_cheek", _glow, ROSE, 3)
P_ASH = paint("aw_ash", _wrap, ASH, 3)
P_ASH_DARK = paint("aw_ash_dark", _bevel, ASH, 1)
P_BELL = paint("aw_bell", _bevel, GOLDS, 3)
P_THREAD = paint("aw_thread", _wrap, VIOLET, 3)
P_RUNE = paint("aw_rune", _glow, VIOLET, 4, glow=True)
P_NEEDLE = paint("aw_needle", _bevel, SILVER, 4, noise=0.04)
P_MIRROR = paint("aw_mirror", _mirror, MIRROR, 2)
P_MIRROR_GLOW = paint("aw_mirror_glow", _glow, MIRROR, 3, glow=True)
P_BLOOD = paint("aw_blood", _bevel, BLOOD, 3, noise=0.05)
P_BLOOD_DARK = paint("aw_blood_dark", _bevel, BLOOD, 1, noise=0.05)
P_BLOOD_EDGE = paint("aw_blood_edge", _glow, BLOOD, 4, glow=True)
P_RUBY = paint("aw_ruby", _crystal, BLOOD, 3)
P_WING = paint("aw_wing", _bevel, INKS, 2, noise=0.08)
P_MEMBRANE = paint("aw_membrane", _bevel, BLOOD, 1, noise=0.1, glint=False)


# ================================================================================================
# 카드 부채: light, five cards fanned in the fist
# ================================================================================================

CARD_K = 0.5


def ability_weapon_gambler():
    m = Shrunk("ability_weapon_gambler", CARD_K)
    m.group("deck")
    # the gathered ends of the cards: a little deck in the fist
    m.box("deck", (5, -6, 6.75), (11, 3, 9.25), P_CARD_EDGE)
    m.box("deck_band", (4.75, -2, 6.5), (11.25, 0, 9.5), P_GOLD_RIVET)
    m.group("fan")
    # five cards turned about one rivet, each in its own thin layer (no face shares a plane with another)
    for i, a in enumerate((45, 22.5, 0, -22.5, -45)):
        z0 = 6.5 + i * 0.6
        mat = P_CARD_ACE if a == 0 else P_CARD
        m.box("card", (2, 2, z0), (14, 19, z0 + 0.45), mat, faces={"east": P_CARD_EDGE, "west": P_CARD_EDGE, "up": P_CARD_EDGE, "down": P_CARD_EDGE},
              rotation=("z", a, (C, 3, C)))
    m.box("rivet", (7, 2, 6), (9, 4, 10), P_GOLD_RIVET)
    m.box("rivet_gem", (7.5, 2.5, 5.75), (8.5, 3.5, 10.25), P_ROSE_GEM)
    return _sized(m, 1.12, 1.0)


# ================================================================================================
# 가면 지팡이: light, a wand with a grinning mask
# ================================================================================================

MASK_K = 0.5


def ability_weapon_disguise():
    m = Shrunk("ability_weapon_disguise", MASK_K)
    m.group("wand")
    round_y(m, "pommel", 6, 10, 6, 10, -14, -10, P_MASK, 1)
    round_y(m, "grip", 6.75, 9.25, 6.75, 9.25, -10, 8, P_ASH, 0.5)
    round_y(m, "shaft", 7, 9, 7, 9, 8, 21, P_INK, 0.5)
    round_y(m, "collar", 6.25, 9.75, 6.25, 9.75, 19, 21, P_BELL, 0.75)
    m.group("mask")
    # the face: an oval plate, white on both sides
    round_z(m, "mask", 1, 15, 21, 39, 7, 9, P_MASK, 4)
    round_z(m, "brow", 2.5, 13.5, 35, 40.5, 7.25, 8.75, P_MASK, 2)
    # happy closed eyes: little upturned arcs, a grin from cheek to cheek, rosy cheeks (both faces)
    for (x0, x1) in ((3.5, 7), (9, 12.5)):
        m.box("eye", (x0 + 0.75, 32, 6.75), (x1 - 0.75, 33, 9.25), P_INK)
        m.box("eye_end", (x0, 30.75, 6.75), (x0 + 0.75, 32, 9.25), P_INK)
        m.box("eye_end", (x1 - 0.75, 30.75, 6.75), (x1, 32, 9.25), P_INK)
    m.box("grin", (5.25, 24.5, 6.75), (10.75, 26, 9.25), P_INK)
    m.box("grin_end", (3.5, 25.5, 6.75), (5, 28, 9.25), P_INK)
    m.box("grin_end", (11, 25.5, 6.75), (12.5, 28, 9.25), P_INK)
    m.box("tooth", (7.25, 26, 6.9), (8.75, 27, 9.1), P_MASK)
    m.box("cheek", (2.25, 27.5, 6.85), (4.25, 29, 9.15), P_CHEEK)
    m.box("cheek", (11.75, 27.5, 6.85), (13.75, 29, 9.15), P_CHEEK)
    m.group("ribbons")
    for side in (-1, 1):
        x = 0 if side < 0 else 15
        m.box("ribbon", (x, 22, 7.5), (x + 1, 31, 8.5), P_ASH_DARK)
        m.box("ribbon_tail", (x - 0.25, 19, 7.6), (x + 1.25, 22, 8.4), P_ASH)
        m.box("bell", (x - 0.75, 17, 7.25), (x + 1.75, 19, 8.75), P_BELL)
    return _sized(m, 1.1, 1.0)


# ================================================================================================
# 저주 인형 바늘: light, a long doll's needle
# ================================================================================================

NEEDLE_K = 0.5


def ability_weapon_curse():
    m = Shrunk("ability_weapon_curse", NEEDLE_K)
    m.group("eye")
    # the needle's eye: a ring for a pommel, a tail of violet thread through it
    m.box("eye_l", (5.5, -14, 7.25), (7, -6, 8.75), P_NEEDLE)
    m.box("eye_r", (9, -14, 7.25), (10.5, -6, 8.75), P_NEEDLE)
    m.box("eye_top", (5.5, -15.5, 7.25), (10.5, -14, 8.75), P_NEEDLE)
    m.box("thread_tail", (7, -13, 7.6), (9, -11.5, 8.4), P_THREAD)
    m.box("thread_tail", (9.5, -17, 7.7), (11, -12.5, 8.3), P_THREAD)
    m.group("grip")
    round_y(m, "grip", 6, 10, 6, 10, -6, 7, P_THREAD, 1)
    round_y(m, "knot", 5.5, 10.5, 5.5, 10.5, 7, 9, P_RUNE, 1.25)
    m.group("needle")
    round_y(m, "shaft", 6.5, 9.5, 6.5, 9.5, 9, 30, P_NEEDLE, 0.75)
    round_y(m, "shaft_thin", 7, 9, 7, 9, 30, 40, P_NEEDLE, 0.5)
    m.box("taper", (7.4, 40, 7.4), (8.6, 44, 8.6), P_NEEDLE)
    m.box("point", (7.75, 44, 7.75), (8.25, 46.5, 8.25), P_RUNE)
    # the curse written down the needle: a glowing violet line, a few knots of thread
    m.box("rune", (7.6, 11, 6.25), (8.4, 34, 9.75), P_RUNE)
    for y in (13, 19, 25):
        m.box("rune_mark", (6.25, y, 7.5), (9.75, y + 1, 8.5), P_RUNE)
    return _sized(m, 1.0, 1.0)


def _disc(m, name, cx, cy, r, z0, z1, mat, bands=7):
    """A round plate facing north / south: horizontal strips each as wide as the circle at its height."""
    step = 2 * r / bands
    for i in range(bands):
        y0, y1 = cy - r + i * step, cy - r + (i + 1) * step
        mid = (y0 + y1) / 2 - cy
        half = math.sqrt(max(0.0, r * r - mid * mid))
        half = round(half * 4) / 4
        m.box(name, (cx - half, round(y0, 3), z0), (cx + half, round(y1, 3), z1), mat)


# ================================================================================================
# 거울 원반: medium, a round mirror swung like a shield
# ================================================================================================

MIRROR_K = 0.66


def ability_weapon_mirror():
    m = Shrunk("ability_weapon_mirror", MIRROR_K)
    m.group("handle")
    round_y(m, "pommel", 6, 10, 6, 10, -9, -6, P_SILVER, 1)
    round_y(m, "grip", 6.75, 9.25, 6.75, 9.25, -6, 7, P_LEATHER, 0.5)
    round_y(m, "neck", 6.25, 9.75, 6.25, 9.75, 7, 9.5, P_SILVER_DARK, 0.75)
    m.group("mirror")
    # a round disc: a silver rim behind, the glass proud of it on both sides, a boss in the middle
    _disc(m, "rim", C, 18, 10.5, 6.6, 9.4, P_SILVER)
    _disc(m, "glass", C, 18, 9, 6.3, 9.7, P_MIRROR)
    _disc(m, "boss", C, 18, 2.25, 6, 10, P_SILVER_DARK, bands=3)
    m.box("boss_gem", (7.25, 17.25, 5.75), (8.75, 18.75, 10.25), P_MIRROR_GLOW)
    # small studs round the rim, a pointed finial on top
    for k in range(8):
        a = math.pi * 2 * k / 8 + math.pi / 8
        x, y = C + math.cos(a) * 9.9, 18 + math.sin(a) * 9.9
        m.box("stud", (x - 0.6, y - 0.6, 6.4), (x + 0.6, y + 0.6, 9.6), P_SILVER_DARK)
    m.box("finial", (7, 28.25, 7.25), (9, 30.5, 8.75), P_SILVER)
    m.box("finial_tip", (7.5, 30.5, 7.5), (8.5, 32, 8.5), P_MIRROR_GLOW)
    return _sized(m, 1.15, 1.0)


# ================================================================================================
# 핏빛 세검: medium, a slender rapier
# ================================================================================================

RAPIER_K = 0.69


def ability_weapon_vampire():
    m = Shrunk("ability_weapon_vampire", RAPIER_K)
    m.group("handle")
    m.box("pommel", (6.75, -8, 6.75), (9.25, -5.5, 9.25), P_RUBY, rotation=("y", 45, (C, -6.75, C)))
    m.box("pommel_glow", (7.4, -8.6, 7.4), (8.6, -4.9, 8.6), P_BLOOD_EDGE)
    round_y(m, "grip", 7, 9, 7, 9, -5, 5, P_WING, 0.5)
    for y in (-3, 0, 3):
        round_y(m, "grip_ring", 6.75, 9.25, 6.75, 9.25, y, y + 0.75, P_BLOOD_DARK, 0.5)
    m.group("guard")
    # bat wings spread from the guard: a bony top edge, scalloped crimson membranes
    m.box("guard", (6, 5, 6.75), (10, 7, 9.25), P_WING)
    for side in (-1, 1):
        def bx(a, b):
            return (C + side * a, C + side * b) if side > 0 else (C + side * b, C + side * a)
        for (a, b, y0, y1) in ((2, 4.5, 4.5, 9), (4.5, 7, 6, 10.5), (7, 9, 5.5, 12), (9, 10.5, 8, 12.75)):
            lo, hi = bx(a, b)
            m.box("wing_bone", (lo, y1 - 1, 7.25), (hi, y1, 8.75), P_WING)
            m.box("wing", (lo, y0, 7.5), (hi, y1 - 1, 8.5), P_MEMBRANE)
        lo, hi = bx(10.5, 11.75)
        m.box("wing_claw", (lo, 11.5, 7.4), (hi, 14, 8.6), P_WING)
    m.box("guard_gem", (7.25, 5.5, 6.5), (8.75, 7.25, 9.5), P_RUBY)
    m.group("blade")
    m.box("ricasso", (7, 7, 7.25), (9, 11, 8.75), P_BLOOD_DARK)
    m.box("blade", (7.25, 11, 7.5), (8.75, 39, 8.5), P_BLOOD)
    m.box("edge", (6.75, 12, 7.65), (7.25, 38, 8.35), P_BLOOD_EDGE)
    m.box("fuller", (7.75, 12, 7.4), (8.25, 30, 8.6), P_BLOOD_DARK)
    m.box("tip", (7.5, 39, 7.6), (8.5, 42.5, 8.4), P_BLOOD)
    m.box("point", (7.75, 42.5, 7.75), (8.25, 45, 8.25), P_BLOOD_EDGE)
    return _sized(m, 1.15, 1.0)


# ================================================================================================
# Effect models
# ================================================================================================

class Big(Shrunk):
    """An effect model: every box placed k times as far from the pivot (8, 8, 8) as drawn (one texel a drawn unit)."""

    def _p(self, p):
        return tuple(8 + self.k * (p[i] - 8) for i in range(3))

    def bx(self, name, a, b, mat, **kw):
        """A box from a to b, both relative to the pivot (drawn units)."""
        return self.box(name, tuple(8 + v for v in a), tuple(8 + v for v in b), mat, **kw)


def _fx(m, gui=0.6):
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


PIPS = _hex("#6e1530", "#c8335f", "#ff5a86", "#ffb3c8", "#ffffff")
CRIMSON_MOON = _hex("#3a0508", "#6e0d12", "#a3161d", "#d42a2a", "#ff5a4a", "#ffb0a0")
P_DIE = paint("awdfx_die", _bevel, CREAM, 2, noise=0.02)
P_PIP = paint("awdfx_pip", _glow, PIPS, 2, glow=True)
P_COIN = paint("awdfx_coin", _bevel, GOLDS, 3, noise=0.05)
P_COIN_RIM = paint("awdfx_coin_rim", _bevel, GOLDS, 2, noise=0.05)
P_SIGIL = paint("awdfx_sigil", _glow, VIOLET, 3, glow=True)
P_SIGIL_HOT = paint("awdfx_sigil_hot", _glow, VIOLET, 4, glow=True)
P_SHARD = paint("awdfx_shard", _mirror, MIRROR, 2)
P_SHARD_EDGE = paint("awdfx_shard_edge", _glow, MIRROR, 3, glow=True)
P_CSHARD = paint("awdfx_cshard", _mirror, CYAN, 1)
P_MOON = paint("awdfx_moon", _glow, CRIMSON_MOON, 2, glow=True)
P_MOON_DARK = paint("awdfx_moon_dark", _glow, CRIMSON_MOON, 1, glow=True)


def _fx_card(name, face):
    m = Big(name, 0.5)
    m.group("card")
    # one thin plate, the face on both sides, plain edges
    m.bx("card", (-5, -7, -0.25), (5, 7, 0.25), face, faces={"east": P_CARD_EDGE, "west": P_CARD_EDGE, "up": P_CARD_EDGE, "down": P_CARD_EDGE})
    return _fx(m, 1.2)


def ability_fx_card():
    return _fx_card("ability_fx_card", P_CARD)


def ability_fx_card_gold():
    return _fx_card("ability_fx_card_gold", P_CARD_ACE)


# pip spots on a 12-unit face, in its own (u, v) frame: -1, 0, 1 thirds
_PIP_LAYOUT = {1: [(0, 0)], 2: [(-1, -1), (1, 1)], 3: [(-1, -1), (0, 0), (1, 1)], 4: [(-1, -1), (1, -1), (-1, 1), (1, 1)],
               5: [(-1, -1), (1, -1), (0, 0), (-1, 1), (1, 1)], 6: [(-1, -1), (1, -1), (-1, 0), (1, 0), (-1, 1), (1, 1)]}


def ability_fx_die():
    m = Big("ability_fx_die", 0.5)
    m.group("die")
    h = 6
    m.bx("cube", (-h, -h, -h), (h, h, h), P_DIE)
    m.group("pips")
    g, r, d = 3.4, 1.1, 0.35          # spacing, half size, how proud
    for n, (axis, sign) in {1: ("y", 1), 6: ("y", -1), 2: ("z", -1), 5: ("z", 1), 3: ("x", 1), 4: ("x", -1)}.items():
        rr = r * 1.4 if n == 1 else r
        for (u, v) in _PIP_LAYOUT[n]:
            a, b = u * g, v * g
            if axis == "y":
                lo, hi = (a - rr, sign * h - d, b - rr), (a + rr, sign * h + d, b + rr)
            elif axis == "z":
                lo, hi = (a - rr, b - rr, sign * h - d), (a + rr, b + rr, sign * h + d)
            else:
                lo, hi = (sign * h - d, a - rr, b - rr), (sign * h + d, a + rr, b + rr)
            m.bx("pip", lo, hi, P_PIP)
    return _fx(m, 1.4)


def ability_fx_coin():
    m = Big("ability_fx_coin", 0.5)
    m.group("coin")
    _disc(m, "rim", 8, 8, 6, 7.25, 8.75, P_COIN_RIM, bands=7)
    _disc(m, "face", 8, 8, 4.75, 7, 9, P_COIN, bands=5)
    m.bx("gem", (-1.25, -1.25, -1.25), (1.25, 1.25, 1.25), P_ROSE_GEM)
    return _fx(m, 1.6)


def ability_fx_mask():
    m = Big("ability_fx_mask", 0.5)
    m.group("mask")
    # the weapon's mask face, centred on the pivot (drawn: x 1..15, y 21..40 there; here shifted down by 30.5)
    dy = -22.5
    round_z(m, "mask", 1, 15, 21 + dy, 39 + dy, 7, 9, P_MASK, 4)
    for (x0, x1) in ((3.5, 7), (9, 12.5)):
        m.box("eye", (x0 + 0.75, 32 + dy, 6.75), (x1 - 0.75, 33 + dy, 9.25), P_INK)
        m.box("eye_end", (x0, 30.75 + dy, 6.75), (x0 + 0.75, 32 + dy, 9.25), P_INK)
        m.box("eye_end", (x1 - 0.75, 30.75 + dy, 6.75), (x1, 32 + dy, 9.25), P_INK)
    m.box("grin", (5.25, 24.5 + dy, 6.75), (10.75, 26 + dy, 9.25), P_INK)
    m.box("grin_end", (3.5, 25.5 + dy, 6.75), (5, 28 + dy, 9.25), P_INK)
    m.box("grin_end", (11, 25.5 + dy, 6.75), (12.5, 28 + dy, 9.25), P_INK)
    m.box("tooth", (7.25, 26 + dy, 6.9), (8.75, 27 + dy, 9.1), P_MASK)
    m.box("cheek", (2.25, 27.5 + dy, 6.85), (4.25, 29 + dy, 9.15), P_CHEEK)
    m.box("cheek", (11.75, 27.5 + dy, 6.85), (13.75, 29 + dy, 9.15), P_CHEEK)
    return _fx(m, 1.0)


def ability_fx_sigil():
    m = Big("ability_fx_sigil", 1.0)
    m.group("ring")
    # 16 strokes on a ring (radius 11), each turned to its tangent: angles in steps of 22.5 degrees, a stroke laid
    # along x for tangents within 45 degrees of x and along z otherwise, so every turn stays within -45..45
    for (radius, n, length, width, mat) in ((11, 16, 4.6, 0.9, P_SIGIL), (6.5, 8, 4.2, 0.7, P_SIGIL)):
        for k in range(n):
            phi = 360.0 * k / n
            cx, cz = radius * math.cos(math.radians(phi)), radius * math.sin(math.radians(phi))
            tangent = (phi + 90) % 180          # 0..180
            if tangent <= 45 or tangent >= 135:
                turn = tangent if tangent <= 45 else tangent - 180
                lo, hi = (cx - length / 2, -0.25, cz - width / 2), (cx + length / 2, 0.25, cz + width / 2)
            else:
                turn = tangent - 90
                lo, hi = (cx - width / 2, -0.25, cz - length / 2), (cx + width / 2, 0.25, cz + length / 2)
            rot = ("y", -turn, (8 + cx, 8, 8 + cz)) if abs(turn) > 1e-6 else None
            kw = {"rotation": rot} if rot else {}
            m.bx("stroke", lo, hi, mat, **kw)
    m.group("eye")
    # four rune ticks pointing in, an eye-diamond in the middle
    for (x, z) in ((0, 9), (0, -9), (9, 0), (-9, 0)):
        m.bx("tick", (x - 0.6 if x == 0 else x - 1.5, -0.25, z - 1.5 if z else z - 0.6), (x + 0.6 if x == 0 else x + 1.5, 0.3, z + 1.5 if z else z + 0.6),
             P_SIGIL_HOT)
    m.bx("eye", (-2.5, -0.25, -2.5), (2.5, 0.35, 2.5), P_SIGIL_HOT, rotation=("y", 45, (8, 8, 8)))
    m.bx("pupil", (-0.9, -0.25, -0.9), (0.9, 0.5, 0.9), P_INK)
    return _fx(m, 0.6)


def _fx_shard(name, glass, edge):
    m = Big(name, 0.5)
    m.group("shard")
    # a long sliver narrowing to a point (+y), a little lean in its steps, a bright edge down one side
    for (y0, y1, x0, x1) in ((-9, -4, -2.5, 2), (-4, 1, -2, 1.75), (1, 5, -1.5, 1.25), (5, 8, -1, 0.75), (8, 10, -0.5, 0.25)):
        m.bx("glass", (x0, y0, -0.3), (x1, y1, 0.3), glass)
    m.bx("edge", (-3, -8.5, -0.35), (-2.5, -3.5, 0.35), edge)
    m.bx("edge", (-2.5, -3.5, -0.35), (-2, 1.5, 0.35), edge)
    return _fx(m, 1.4)


def ability_fx_mirror_shard():
    return _fx_shard("ability_fx_mirror_shard", P_SHARD, P_SHARD_EDGE)


def ability_fx_clone_shard():
    return _fx_shard("ability_fx_clone_shard", P_CSHARD, P_CYAN)


def ability_fx_moon():
    m = Big("ability_fx_moon", 0.5)
    m.group("moon")
    _disc(m, "moon", 8, 8, 12, 7.5, 8.5, P_MOON, bands=11)
    for (x, y, r) in ((-4, 3, 2.5), (3.5, -2.5, 3), (4, 5, 1.5), (-2.5, -6, 1.75)):
        m.bx("crater", (x - r, y - r, -0.65), (x + r, y + r, 0.65), P_MOON_DARK)
    return _fx(m, 0.8)


WEAPONS = (ability_weapon_gambler, ability_weapon_disguise, ability_weapon_curse, ability_weapon_mirror, ability_weapon_vampire)
EFFECTS = (ability_fx_card, ability_fx_card_gold, ability_fx_die, ability_fx_coin, ability_fx_mask, ability_fx_sigil, ability_fx_mirror_shard,
           ability_fx_clone_shard, ability_fx_moon)

ALL.update({f.__name__: f for f in WEAPONS + EFFECTS})

ROWS += [("ability_weapon_gambler", "카드 부채 (가벼움: 카드 다섯 장)"), ("ability_weapon_disguise", "가면 지팡이 (가벼움: 완드)"),
        ("ability_weapon_curse", "저주 인형 바늘 (가벼움: 큰 바늘)"), ("ability_weapon_mirror", "거울 원반 (중간)"),
        ("ability_weapon_vampire", "핏빛 세검 (중간)")]

TITLE = "능력자 대전 무기 · 상황 · 심리전"
