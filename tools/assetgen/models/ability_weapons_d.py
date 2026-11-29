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
"""

# ALL / ROWS exist before the shared module is imported: it imports this one back (to merge us), and this one may be
# the first imported (toys_preview.py --module ability_weapons_d)
ALL, ROWS = {}, []

import math

from models.ability_weapons import (BLACK, IRON, LEATHER, SILVER, P_BLACK, P_IRON, P_LEATHER, P_SILVER, P_SILVER_DARK,  # noqa: F401
                                    _bevel, _clamp, _crystal, _glow, _hex, _sized, _wrap, paint)
from models.skinset_frost import Shrunk
from models.toys import C, round_y, round_z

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


ALL.update({f.__name__: f for f in (ability_weapon_gambler, ability_weapon_disguise, ability_weapon_curse, ability_weapon_mirror, ability_weapon_vampire)})

ROWS += [("ability_weapon_gambler", "카드 부채 (가벼움: 카드 다섯 장)"), ("ability_weapon_disguise", "가면 지팡이 (가벼움: 완드)"),
        ("ability_weapon_curse", "저주 인형 바늘 (가벼움: 큰 바늘)"), ("ability_weapon_mirror", "거울 원반 (중간)"),
        ("ability_weapon_vampire", "핏빛 세검 (중간)")]

TITLE = "능력자 대전 무기 · 상황 · 심리전"
