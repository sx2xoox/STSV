"""
능력자 대전 weapons (minigame · ability battle, plugin dev.stsv.core.minigame.ability): one weapon a ability, held in the
main hand all match (left click attacks with it, right click is the active, F the ultimate). Each is an item of
content/stsv/items/minigame_ability.yml (paper with item_model stsv:<id>) and a 3D model here (content/stsv/models/<id>.bbmodel).

Frame: the toy series' (models/toys.py): every weapon is built upright along +y on the axis x = z = 8, the hand closing
at GRIP_Y (2.25), the striking edge towards -x (a vanilla sword's), the flat faces north / south. Held views from
toys._held. The big ones are drawn at a large size (one texel a drawn unit, so they carry fine detail) and shrunk about
the grip into the model box by their K (skinset_frost's Shrunk): what you see in the hand is drawn size x K.

The scale rule (docs/admin/능력자_대전_능력_만들기.md §무기): action-game proportions, not realism.
  heavy     (staffs, greatswords, hammers, axes): clearly bigger than a vanilla item; a staff about as tall as the player
            standing (drawn 40+ units from butt to tip), a greatsword longer than the arm (blade 30+ units), heads chunky.
  medium    (swords, twin blades, spears' heads): a vanilla sword and a half (blade 22 to 28).
  light     (daggers, wands, cards): vanilla size or a little under, but sharp and mean: thin edges, glowing tips.
Every weapon keeps the grip in the fist (the handle crosses GRIP_Y), its weight over the hand (nothing long behind the
fist but a pommel or a staff's butt), and clears the head in first person (toys_preview.py shows all four views).

    ability_weapon_pyro     화염 지팡이   heavy: a charred staff as tall as its holder, iron bands, a brazier cage of four
                                         prongs holding a white-hot ember and tongues of flame (glowing)
    ability_weapon_blink    균열 단검     light: a wicked curved violet crystal blade with a glowing cyan edge, a black
                                         spiked guard, a rift-gem pommel
    ability_weapon_chrono   시곗바늘 검   heavy: a clock-hand greatsword: a round brass clock face for a guard (ivory dial,
                                         glowing hour marks, a gear hub), a long dark-steel hand blade ending in a spade
                                         tip with a glowing gold line
    ability_weapon_clone    쌍거울 검     medium: twin glass blades side by side from one silver hilt, meeting at the tips,
                                         silver spines, a cyan gem between them

    python3 tools/assetgen/ability_art.py --weapons     # these models only (+ the 2D art)
    python3 tools/assetgen/toys_preview.py docs/previews/ability_weapons.png --module ability_weapons
"""

import random
import zlib

from economy_machines import MModel
from models.skinset_frost import FrostPaint, Shrunk
from models.toys import C, GRIP, _held, round_y, round_z  # noqa: F401
from stsv_assets import presets


def _sized(m, third, first):
    """Held views from toys._held, enlarged about the grip: third person by third, first person by first (the heavy
    weapons read as heavy from across the arena; first person stays a little smaller so it never covers the screen)."""
    m = _held(m, "sword")
    m.display.update(presets.enlarged(m.display, {"thirdperson_righthand": third, "thirdperson_lefthand": third,
                                                   "firstperson_righthand": first, "firstperson_lefthand": first}, GRIP))
    for ctx in ("thirdperson_righthand", "thirdperson_lefthand", "firstperson_righthand", "firstperson_lefthand"):
        m.display[ctx]["translation"] = [v + 0.0 for v in m.display[ctx]["translation"]]
    return m

SIDE = {"north": 0, "south": 0, "up": 1, "down": -1, "east": -1, "west": 0}


def _hex(*hs):
    return [(int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16), 255) for h in hs]


WOOD = _hex("#140c08", "#1f140e", "#2e1e14", "#42291a", "#5c3a22", "#7a5030")
IRON = _hex("#121318", "#1d1f26", "#2c2f39", "#40444f", "#5c6170", "#848b9e")
EMBER = _hex("#8a1d05", "#d2430c", "#ff7a2f", "#ffb347", "#ffe7a1", "#ffffff")
RIFT = _hex("#1c0a36", "#35136a", "#5524a8", "#7d43e0", "#a66bff", "#d6bcff", "#f5edff")
CYAN = _hex("#1b6e86", "#36b5cf", "#7ff3ff", "#d4fdff", "#ffffff")
BLACK = _hex("#08070b", "#110e16", "#1b1622", "#272030", "#382e45", "#4d405e")
WRAP = _hex("#160d1c", "#24152d", "#352040", "#4a2d57", "#61406f")
BRASS = _hex("#3d250a", "#6a4714", "#9c6d1f", "#cf9a30", "#f2c453", "#ffe7a0")
DIAL = _hex("#8f8268", "#b8aa88", "#ddd0b0", "#f6eed8", "#fffaf0")
STEEL = _hex("#14161c", "#1f232c", "#2d333f", "#414957", "#5b6575", "#7f8a9c")
GOLD = _hex("#a86a10", "#e09a20", "#ffc94a", "#ffe28f", "#fff6d8", "#ffffff")
GLASS = _hex("#0c3a47", "#17617a", "#2896b2", "#4fd1e8", "#9ff0fb", "#e6fdff", "#ffffff")
SILVER = _hex("#2f3740", "#4b5662", "#6f7c89", "#98a6b3", "#c4cfd9", "#eef3f7")
LEATHER = _hex("#1a120c", "#2a1d13", "#3c2a1c", "#523a27", "#6b4d34")


def _clamp(ramp, i):
    return ramp[max(0, min(len(ramp) - 1, i))]


def _bevel(w, h, face, rnd, ramp, base, noise=0.12, glint=True):
    """Bevelled: light top / left edges, dark bottom / right, a glint in the top left corner, a little noise."""
    s = SIDE[face]
    out = []
    for y in range(h):
        row = []
        for x in range(w):
            i = base
            if (y == 0 and h > 1) or (x == 0 and w > 1):
                i += 1
            if (y == h - 1 and h > 2) or (x == w - 1 and w > 2):
                i -= 1
            if glint and x == 0 and y == 0 and min(w, h) >= 3:
                i += 1
            r = rnd.random()
            if r < noise:
                i -= 1
            elif r > 1 - noise * 0.6:
                i += 1
            row.append(_clamp(ramp, i + s))
        out.append(row)
    return out


def _grain(w, h, face, rnd, ramp, base):
    """Wood along the length: streaks of one shade a column, knots now and then, darker at the edges."""
    s = SIDE[face]
    cols = [base + rnd.choice((0, 0, 0, -1, 1)) for _ in range(max(1, w))]
    out = []
    for y in range(h):
        row = []
        for x in range(w):
            i = cols[x]
            if x == 0 or x == w - 1:
                i -= 1
            if rnd.random() < 0.04:
                i -= 1
            row.append(_clamp(ramp, i + s))
        out.append(row)
    return out


def _crystal(w, h, face, rnd, ramp, base):
    """Cut crystal: a lit facet above the diagonal, a shadowed one below, a bright seam, sparkles."""
    s = SIDE[face]
    out = []
    for y in range(h):
        row = []
        for x in range(w):
            if min(w, h) <= 2:
                i = base + (1 if x == 0 or y == 0 else 0)
            else:
                t = x / max(1, w - 1) + y / max(1, h - 1)
                i = base + 1 if t < 0.95 else base
                if abs(t - 0.95) * min(w, h) < 0.55:
                    i = base + 2
                if x == 0 or y == 0:
                    i += 1
                if rnd.random() < 0.05:
                    i += 2
            row.append(_clamp(ramp, i + s))
        out.append(row)
    return out


def _glow(w, h, face, rnd, ramp, base):
    """Lit from inside: brightest along the middle, a hot speck here and there."""
    out = []
    for y in range(h):
        row = []
        for x in range(w):
            mid = abs(x - (w - 1) / 2) <= max(0.5, w / 6) or abs(y - (h - 1) / 2) <= max(0.5, h / 6)
            i = base + (1 if mid else 0) + (1 if rnd.random() < 0.08 else 0)
            row.append(_clamp(ramp, i))
        out.append(row)
    return out


def _wrap(w, h, face, rnd, ramp, base):
    """A grip wrapped in diagonal bands, each with a lit edge."""
    s = SIDE[face]
    out = []
    for y in range(h):
        row = []
        for x in range(w):
            k = (x + y) % 3
            i = base + (1 if k == 0 else -1 if k == 2 else 0)
            row.append(_clamp(ramp, i + s))
        out.append(row)
    return out


def _dial(w, h, face, rnd, ramp, base):
    """An ivory clock face: a soft vignette, twelve hour ticks round its rim (only on the big faces)."""
    out = []
    cx, cy = (w - 1) / 2, (h - 1) / 2
    for y in range(h):
        row = []
        for x in range(w):
            d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5 / max(1, min(w, h) / 2)
            i = base + (1 if d < 0.5 else 0) - (1 if d > 0.9 else 0)
            row.append(_clamp(ramp, i))
        out.append(row)
    return out


def paint(tag, fn, ramp, base, glow=False, **kw):
    return FrostPaint(tag, lambda w, h, face, rnd, **_: fn(w, h, face, rnd, ramp, base, **kw), glow=glow)


# the materials
P_WOOD = paint("aw_wood", _grain, WOOD, 3)
P_WOOD_DARK = paint("aw_wood_dark", _grain, WOOD, 2)
P_IRON = paint("aw_iron", _bevel, IRON, 3)
P_IRON_DARK = paint("aw_iron_dark", _bevel, IRON, 2)
P_LEATHER = paint("aw_leather", _wrap, LEATHER, 2)
P_EMBER = paint("aw_ember", _glow, EMBER, 2, glow=True)
P_EMBER_HOT = paint("aw_ember_hot", _glow, EMBER, 4, glow=True)
P_RIFT = paint("aw_rift", _crystal, RIFT, 3)
P_RIFT_DEEP = paint("aw_rift_deep", _crystal, RIFT, 2)
P_CYAN = paint("aw_cyan", _glow, CYAN, 2, glow=True)
P_BLACK = paint("aw_black", _bevel, BLACK, 3)
P_WRAP = paint("aw_wrap", _wrap, WRAP, 2)
P_BRASS = paint("aw_brass", _bevel, BRASS, 3)
P_BRASS_DARK = paint("aw_brass_dark", _bevel, BRASS, 2)
P_DIAL = paint("aw_dial", _dial, DIAL, 2)
P_STEEL = paint("aw_steel", _bevel, STEEL, 3, noise=0.06)
P_STEEL_DARK = paint("aw_steel_dark", _bevel, STEEL, 2, noise=0.06)
P_GOLD = paint("aw_gold", _glow, GOLD, 2, glow=True)
P_GLASS = paint("aw_glass", _crystal, GLASS, 3)
P_GLASS_LIGHT = paint("aw_glass_light", _crystal, GLASS, 4)
P_SILVER = paint("aw_silver", _bevel, SILVER, 3)
P_SILVER_DARK = paint("aw_silver_dark", _bevel, SILVER, 2)
P_CYAN_GEM = paint("aw_cyan_gem", _glow, GLASS, 4, glow=True)


# ================================================================================================
# 화염 지팡이: heavy, as tall as its holder
# ================================================================================================

STAFF_K = 0.54


def ability_weapon_pyro():
    m = Shrunk("ability_weapon_pyro", STAFF_K)
    m.group("shaft")
    round_y(m, "butt", 5.75, 10.25, 5.75, 10.25, -22, -19, P_IRON, 1)
    m.box("butt_spike", (7, -24.5, 7), (9, -22, 9), P_IRON_DARK)
    round_y(m, "shaft", 6.25, 9.75, 6.25, 9.75, -19, 34, P_WOOD, 0.75)
    round_y(m, "grip", 5.9, 10.1, 5.9, 10.1, -3, 7, P_LEATHER, 0.75)
    for y in (-4.25, 7, 17, 26):
        round_y(m, "band", 5.5, 10.5, 5.5, 10.5, y, y + 1.5, P_IRON, 1)
    m.group("head")
    round_y(m, "collar", 4.75, 11.25, 4.75, 11.25, 34, 36.5, P_IRON, 1.25)
    round_y(m, "bowl", 2, 14, 2, 14, 36.5, 39.5, P_IRON_DARK, 2.25)
    round_y(m, "bowl_rim", 1.25, 14.75, 1.25, 14.75, 39.5, 41, P_IRON, 2.5)
    # four curved prongs: out and up, then in over the fire
    for sx in (-1, 1):
        for sz in (-1, 1):
            x, z = C + sx * 5.5, C + sz * 5.5
            m.box("prong", (x - 1, 41, z - 1), (x + 1, 48, z + 1), P_IRON)
            m.box("prong_bend", (x - 1 - sx * 1.5, 48, z - 1 - sz * 1.5), (x + 1 - sx * 1.5, 50, z + 1 - sz * 1.5), P_IRON)
    # the fire: an ember block, a white-hot heart, tongues of flame licking up through the cage
    m.box("ember", (3.5, 40, 3.5), (12.5, 46, 12.5), P_EMBER)
    m.box("heart", (5.5, 41.5, 5.5), (10.5, 48, 10.5), P_EMBER_HOT)
    for (x, z, top, w) in ((4, 6.5, 52, 2), (9.5, 4, 50.5, 2), (8.25, 9.4, 54.5, 1.7), (5, 10, 50, 1.75), (11, 8.5, 49.5, 1.5), (6.75, 6.75, 55, 2.5)):
        m.box("flame", (x, 46, z), (x + w, top, z + w), P_EMBER)
        m.box("flame_tip", (x + w * 0.25, top, z + w * 0.25), (x + w * 0.75, top + 1.75, z + w * 0.75), P_EMBER_HOT)
    # two iron langets down the shaft under the collar, spiked
    for sx in (-1, 1):
        lo, hi = (C + 1.75, C + 5) if sx > 0 else (C - 5, C - 1.75)
        m.box("fin", (lo, 28, 7.4), (hi, 34, 8.6), P_IRON_DARK)
        tip = (hi - 1.25, hi) if sx > 0 else (lo, lo + 1.25)
        m.box("fin_spike", (tip[0], 25.5, 7.6), (tip[1], 28, 8.4), P_IRON)
    return _sized(m, 1.35, 1.05)


# ================================================================================================
# 균열 단검: light, sharp
# ================================================================================================

def ability_weapon_blink():
    m = MModel("ability_weapon_blink")
    m.group("handle")
    m.box("pommel_gem", (7, -4.75, 7), (9, -2.75, 9), P_CYAN, rotation=("y", 45, (C, -3.75, C)))
    round_y(m, "pommel", 6.5, 9.5, 6.5, 9.5, -3, -1.75, P_BLACK, 0.75)
    round_y(m, "grip", 6.9, 9.1, 6.9, 9.1, -1.75, 4.5, P_WRAP, 0.5)
    m.group("guard")
    m.box("guard", (4.5, 4.5, 6.75), (11.5, 6, 9.25), P_BLACK)
    # spikes swept forward off both ends of the guard
    m.box("spike", (2.75, 5, 7.5), (4.5, 5.75, 8.5), P_BLACK)
    m.box("spike", (1.75, 5.75, 7.75), (3, 7.25, 8.25), P_BLACK)
    m.box("spike", (11.5, 5, 7.5), (13.25, 5.75, 8.5), P_BLACK)
    m.box("spike", (13, 5.75, 7.75), (14.25, 7.25, 8.25), P_BLACK)
    m.box("guard_gem", (7.25, 4.75, 6.5), (8.75, 5.75, 9.5), P_CYAN)
    m.group("blade")
    # a curved blade: each step leans back towards +x, the glowing edge on -x
    steps = ((6, 9, 0.0, 3.0), (9, 12, 0.5, 2.75), (12, 14.5, 1.25, 2.25), (14.5, 16.5, 2.25, 1.75), (16.5, 18, 3.25, 1.25), (18, 19.25, 4.25, 0.75))
    for i, (y0, y1, lean, half) in enumerate(steps):
        cx = C + lean
        m.box("blade", (cx - half + 0.75, y0, 7.4), (cx + half, y1, 8.6), P_RIFT if i % 2 else P_RIFT_DEEP)
        m.box("edge", (cx - half, y0, 7.6), (cx - half + 0.75, y1, 8.4), P_CYAN)
    m.box("tip", (C + 4.6, 19.25, 7.7), (C + 5.4, 20.5, 8.3), P_CYAN)
    m.box("fuller", (C + 0.6, 7, 7.3), (C + 1.2, 13, 8.7), P_BLACK)
    return _sized(m, 1.0, 1.0)


# ================================================================================================
# 시곗바늘 검: heavy, a clock-hand greatsword
# ================================================================================================

CHRONO_K = 0.55


def ability_weapon_chrono():
    m = Shrunk("ability_weapon_chrono", CHRONO_K)
    m.group("handle")
    round_y(m, "pommel", 5.5, 10.5, 5.5, 10.5, -10, -7, P_BRASS, 1.25)
    round_y(m, "grip", 6.5, 9.5, 6.5, 9.5, -7, 6, P_LEATHER, 0.5)
    round_y(m, "grip_ring", 6.25, 9.75, 6.25, 9.75, -0.5, 0.25, P_BRASS, 0.5)
    m.group("clock")
    # the round clock face: an octagon disc facing north / south, a brass rim, the ivory dial, glowing hour marks
    round_z(m, "rim", -0.5, 16.5, 6, 23, 6.5, 9.5, P_BRASS, 4.5)
    round_z(m, "dial", 0.75, 15.25, 7.25, 21.75, 6.25, 9.75, P_DIAL, 4)
    for (x, y) in ((7.5, 20), (7.5, 8), (1.75, 14), (13.75, 14)):
        m.box("hour", (x, y, 6), (x + 1, y + 1, 10), P_GOLD)
    round_z(m, "hub", 5.75, 10.25, 12.25, 16.75, 5.75, 10.25, P_BRASS_DARK, 1.25)
    m.box("hub_pin", (7.4, 13.9, 5.5), (8.6, 15.1, 10.5), P_GOLD)
    m.box("small_hand", (8.5, 11.75, 5.9), (12.5, 12.75, 10.1), P_STEEL_DARK)
    m.group("blade")
    # the big hand IS the blade: a broad tapering shaft out of the hub, a spade head with a gold eye, a point
    for (y0, y1, half) in ((23, 30, 4.5), (30, 36, 3.75), (36, 40, 3)):
        m.box("shaft", (C - half + 0.75, y0, 7.1), (C + half - 0.75, y1, 8.9), P_STEEL)
        m.box("edge", (C - half, y0, 7.4), (C - half + 0.75, y1, 8.6), P_SILVER)
        m.box("edge", (C + half - 0.75, y0, 7.4), (C + half, y1, 8.6), P_SILVER)
    m.box("shaft_line", (7.5, 23.5, 6.85), (8.5, 39.5, 9.15), P_GOLD)
    for (y0, y1, half) in ((40, 41.5, 4.5), (41.5, 43.5, 6.75), (43.5, 46.5, 8.5), (46.5, 49, 7.5), (49, 51, 5.5), (51, 52.5, 3.5), (52.5, 54, 1.75)):
        m.box("spade", (C - half + 0.75, y0, 7.1), (C + half - 0.75, y1, 8.9), P_STEEL)
        m.box("spade_edge", (C - half, y0, 7.4), (C - half + 0.75, y1, 8.6), P_SILVER)
        m.box("spade_edge", (C + half - 0.75, y0, 7.4), (C + half, y1, 8.6), P_SILVER)
    m.box("spade_eye", (6, 43.5, 6.85), (10, 48.5, 9.15), P_GOLD)
    m.box("point", (7.5, 54, 7.5), (8.5, 55.5, 8.5), P_GOLD)
    m.box("tail", (6.25, 4.5, 6.25), (9.75, 6, 9.75), P_BRASS)
    return _sized(m, 1.4, 1.05)


# ================================================================================================
# 쌍거울 검: medium, twin mirror blades
# ================================================================================================

TWIN_K = 0.78


def ability_weapon_clone():
    m = Shrunk("ability_weapon_clone", TWIN_K)
    m.group("handle")
    m.box("pommel", (6.75, -5, 6.75), (9.25, -3, 9.25), P_SILVER, rotation=("y", 45, (C, -4, C)))
    round_y(m, "grip", 6.9, 9.1, 6.9, 9.1, -3, 5, P_WRAP, 0.5)
    m.group("guard")
    m.box("guard", (2.5, 5, 6.75), (13.5, 7, 9.25), P_SILVER)
    m.box("guard_wing", (1.25, 6, 7.25), (2.5, 8.5, 8.75), P_SILVER_DARK)
    m.box("guard_wing", (13.5, 6, 7.25), (14.75, 8.5, 8.75), P_SILVER_DARK)
    m.box("gem", (7, 7, 6.5), (9, 10, 9.5), P_CYAN_GEM)
    m.group("blades")
    for side in (-1, 1):
        x0 = C + side * 1.25 if side > 0 else C - 4.75
        m.box("blade", (x0, 7, 7.3), (x0 + 3.5, 29, 8.7), P_GLASS)
        spine = (x0 + 3.5, x0 + 4.25) if side > 0 else (x0 - 0.75, x0)
        m.box("spine", (spine[0], 7, 7.5), (spine[1], 28, 8.5), P_SILVER)
        m.box("mirror", (x0 + 0.75, 8, 7.2), (x0 + 2.75, 27, 8.8), P_GLASS_LIGHT)
        # the tips lean in and meet over the middle
        m.box("tip", (x0 + (0.75 if side < 0 else 0), 29, 7.45), (x0 + 3.5 - (0 if side < 0 else 0.75), 31.5, 8.55), P_GLASS_LIGHT,
              rotation=("z", -22.5 * side, (C, 29, C)))
    m.box("point", (7.25, 31.5, 7.6), (8.75, 34, 8.4), P_CYAN_GEM)
    return _sized(m, 1.15, 1.0)


ALL = {f.__name__: f for f in (ability_weapon_pyro, ability_weapon_blink, ability_weapon_chrono, ability_weapon_clone)}

ROWS = [("ability_weapon_pyro", "화염 지팡이 (무거움: 키만 한 지팡이)"), ("ability_weapon_blink", "균열 단검 (가벼움: 작고 날카롭게)"),
        ("ability_weapon_chrono", "시곗바늘 검 (무거움: 팔보다 긴 대검)"), ("ability_weapon_clone", "쌍거울 검 (중간)")]


# the rest of the roster, one module per worker (models/ability_weapons_a .. _e: each defines ALL and ROWS like above)
import importlib as _il
for _g in "abcde":
    try:
        _m = _il.import_module("models.ability_weapons_" + _g)
    except ModuleNotFoundError:
        continue
    ALL.update(_m.ALL)
    ROWS += _m.ROWS

TITLE = "능력자 대전 무기"


def item_definitions():
    """assets/stsv/items/<name>.json is written by the content pack's item yml (minigame_ability.yml): nothing extra."""
    return {}
