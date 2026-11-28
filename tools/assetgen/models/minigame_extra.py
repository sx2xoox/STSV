"""
장기알까기 · 점프맵 (docs/plans/미니게임_알까기_점프맵_기획안.md §5 · §6 작업 계약): the two minigames' 3D models. Core models
(content/stsv/models/<id>.bbmodel), each also an item of the same id (content/stsv/items/minigames_extra.yml) that nobody is
given: the games show them with ItemDisplays (item model "stsv:model/<id>", or the item's own).

Display convention (every model here): an ItemDisplay with display context FIXED and no transform of its own (scale 1)
shows the model's pivot, model point (8, 8, 8), at the display's position. The item display renderer turns models 180°
about y, so model north (-z, "front") ends up facing the way the display's yaw faces (yaw 0: world south, +z).
Sizes are baked in: nothing needs a display scale. The big parkour props (finish arch, gate, portal, checkpoint flags)
are drawn at real size and shrunk to fit a model's -16..32 box; their own "fixed" display transform scales them back
up, so they too are spawned at scale 1.

장기 (all lie flat, pivot = the middle of their BOTTOM, i.e. put the display on the board's surface):

  janggi_<cho|han>_<king|cha|po|ma|sang|sa|jol>
            Octagonal pale maple pieces (flat to flat: king 1.0 block, cha/po/ma/sang 0.82, sa/jol 0.66; 0.18 of that
            thick), a chamfer round the top edge, wood grain, an inked groove round the side and an inked border line on
            top. The hanja is carved into the top and filled with ink (초: green 楚 車 包 馬 象 士 卒, 한: red 漢 車 包 馬
            象 士 兵), drawn at 128 texels a block. The glyph's TOP points to model north (-z): it reads upright to someone
            looking along -z, i.e. (with the renderer's 180° turn) a display with yaw Y shows the glyph upright to a viewer
            who looks in the direction Y (standing on the opposite side, the glyph's top away from them).
  janggi_board_tile
            One board cell: 1 x 1 block (x, z 0..16), top at the pivot (model y 8), 1/4 block thick, a warm wooden top
            with grain, the board's two lines crossing in its middle (an intersection = the tile's centre). 9 x 10 tiles
            side by side make the playing grid; the grain runs on seamlessly along x.
  janggi_board_edge
            A tile on the board's outer edge: the edge line (a little heavier) runs along x through the middle, the
            other line only reaches from the middle to the SOUTH edge (+z, model); the north half (-z) is plain margin.
            Turn it (yaw) so its plain half faces out of the board.
  janggi_board_corner
            A corner tile: heavy lines from the middle to the EAST (+x) and SOUTH (+z) edges only; the -x / -z quarter
            is margin. Turn it so the margin faces out.
  janggi_palace_x
            The palace's diagonals: an X of two ink lines from corner to corner of a 2 x 2 cell square (each ±1 block
            from the pivot in x and z), centred on the palace's middle intersection, lying on the board (pivot at its
            bottom; 1/32 block proud of the tile top).
  janggi_aim_dot
            A small glowing round dot (0.25 block across, 1/32 thick), white with a gold rim and a dark outline.
  janggi_power_ring
            A flat glowing white ring, round (16 sides), outer Ø 1.0 block, inner Ø 0.8125 at scale 1, 1/32 thick,
            pivot at its centre bottom. Scale it to grow it. To colour it: every face carries tintindex 0, and the item
            model stsv:janggi_power_ring_tint (assets/stsv/items/janggi_power_ring_tint.json) tints it with
            custom_model_data colors[0] (white by default); through stsv:model/janggi_power_ring it shows white.

점프맵 (pivot = the middle of the floor they stand on, unless said otherwise):

  parkour_checkpoint       a pole 2.75 blocks tall on a round foot, a glowing sky-blue swallowtail flag with a white
                           ring on it flying to +x, a glowing orb on top.
  parkour_checkpoint_done  the same, claimed: the flag green with a white check mark, the orb and the foot's band gold.
  parkour_finish           the finish arch: two red-and-white pillars (the opening 4.5 blocks wide x 3.1 tall), a beam
                           6 blocks long on top (4.1 to 5.1 blocks up) with a lit chequered "FINISH" banner on both faces,
                           pennants on its ends, a row of bulbs under it. The arch stands across x; players run through it
                           along z.
  parkour_pad_jump         a 1 x 1 launch pad 5/32 tall: a steel frame with hazard stripes, a glowing lime plate with two
                           white chevrons pointing to model north (turn it to the launch direction).
  parkour_pad_vanish       an overlay for a vanishing block, CENTRED on the block (pivot = the block's centre): six
                           cut-out sheets just outside its faces with cracks and an orange dashed rim.
  parkour_gate_time        a time gate across x, 3.25 blocks wide and 3 tall: steel posts, a lintel with a glowing clock
                           face (both sides), glowing amber bars filling the 2.5 x 2.25 opening. One model: the game
                           "opens" it by removing it (or sinking it).
  parkour_portal           an octagonal stone portal frame across x (2.75 blocks, standing on a plinth) with violet
                           runes, glowing crystals at its corners and a glowing, animated swirl filling it (both sides).
  parkour_lowgrav          a floating marker, CENTRED on the pivot (put it in the air): a glowing violet orb with up
                           chevrons inside three crossed rings (a bubble), about 1 block across.
  parkour_start            a 1 x 1 start pad 3/32 tall: a glowing green border, a chequered strip and "START" with an
                           arrow to model north.

All colours are palette ramp steps (or the quarter steps between two of them, premium_art style); the hanja pictures
come from fonts/janggi_hanja (janggi_hanja.py). Assets: python3 minigame_extra_assets.py (only these models) and the full
build (build.py, MINIGAME_EXTRA); preview sheet docs/previews/minigame_extra.png.
"""

import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

from stsv_assets import presets
from stsv_assets import textures as T
from stsv_assets.bake import FACES, BModel, Paint, _turn, h3, vnoise
from stsv_assets.model import Model
from stsv_assets.palette import ladder

HERE = Path(__file__).resolve().parent.parent
GLYPH_DIR = HERE / "fonts" / "janggi_hanja"
FONT = HERE / "fonts" / "Sunflower-Medium.ttf"
T22 = math.tan(math.radians(22.5))
T11 = math.tan(math.radians(11.25))
FACES6 = ("north", "east", "south", "west", "up", "down")
LIGHT = (0.6, -0.8)        # the light's horizontal direction (x, z): bake.LIGHT_H


# ================================================================================================
# Colours: a fractional ramp step (quarter steps between neighbours, continued past the ends by the ladder)
# ================================================================================================

def sh(ramp, v, a=255):
    v = round(v * 4) / 4
    i = math.floor(v)
    f = v - i
    c0 = ladder(ramp, i)
    if f == 0:
        return (*c0[:3], a)
    c1 = ladder(ramp, i + 1)
    return tuple(int(round(c0[k] + (c1[k] - c0[k]) * f)) for k in range(3)) + (a,)


def raw(ramp, v):
    return ("raw", sh(ramp, v))


# ================================================================================================
# The model: baked faces, plus plates wearing pictures, tint and its own display
# ================================================================================================

class PModel(BModel):
    """A baked model drawn in texels: k texels a model px; size s: the display's "fixed" scale (big props drawn at real
    size and shrunk by k * s). P(x, y, z): a point x, y, z texels from the pivot (model (8, 8, 8))."""

    def __init__(self, name, k=2, s=1):
        super().__init__(name, floor=None, scale=k * s)
        self.k, self.s = k, s
        self._plates = []
        self.tint = False

    @staticmethod
    def P(x, y, z):
        return (8 + x, 8 + y, 8 + z)

    def bx(self, name, a, b, paint, **kw):
        return self.box(name, self.P(*a), self.P(*b), paint, **kw)

    def plate(self, name, a, b, face, tex, glow=False, rotation=None):
        """A one-sided picture (the whole texture tex) on a flat plate from a to b (texels from the pivot), facing `face`."""
        self._plates.append((self._group, name, self.P(*a), self.P(*b), face, tex, glow, rotation))

    def bake(self):
        if self._baked:
            return
        super().bake()
        keep = self._group
        back = {"north": "south", "south": "north", "east": "west", "west": "east", "up": "down", "down": "up"}
        for group, name, frm, to, face, tex, lit, rot in self._plates:
            self._group = group
            if rot:
                rot = (rot[0], rot[1], self.to_model(self.P(*rot[2])))
            w, h = T.size_of(tex)
            Model.box(self, name, self.to_model(frm), self.to_model(to), None, glow=lit, rotation=rot,
                      faces={f: (tex if f == face else None) for f in FACES6}, uv={face: [0, 0, w, h]})
            self.elements[-1]["open"] = (back[face],)
        self._group = keep

    def to_bbmodel(self):
        out = super().to_bbmodel()
        if self.tint:
            for el in out["elements"]:
                for f in el["faces"].values():
                    if f.get("texture") is not None:
                        f["tint"] = 0
        return out


def surface(name, fn):
    T.SURFACES[name] = fn
    T._SIZE_CACHE.pop(name, None)
    T._ALPHA_CACHE.pop(name, None)
    return name


def display(m, gui_rot=(30, 225, 0), fill=0.85):
    """fixed: scale s (the drawing back at real size); gui: the model's bounds fitted into the slot."""
    m.bake()
    lo = [min(e["from"][i] for e in m.elements) for i in range(3)]
    hi = [max(e["to"][i] for e in m.elements) for i in range(3)]
    big = max(hi[i] - lo[i] for i in range(3)) / 16
    scale = round(min(fill / big, 3.5), 3)
    off = [(lo[i] + hi[i]) / 2 - 8 for i in range(3)]
    rot = presets._rot_xyz(list(gui_rot))
    t = [-sum(rot[i][j] * off[j] * scale for j in range(3)) for i in range(3)]
    d = presets.furniture(gui_scale=scale, gui_translation=tuple(round(v, 3) for v in t))
    d["gui"]["rotation"] = list(gui_rot)
    d["fixed"] = {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [m.s] * 3}
    for ctx in ("thirdperson_righthand", "firstperson_righthand", "firstperson_lefthand", "ground"):
        d[ctx] = dict(d[ctx])
        d[ctx]["scale"] = [round(min(v / max(big, 1), 4), 3) for v in d[ctx]["scale"]]
    m.display = d
    return m


# ================================================================================================
# Round things on the y axis: n planks through the middle (2n-gon), each a side's length wide
# ================================================================================================

def polygon(m, name, r, y0, y1, decal, n=4, c=(0, 0), glow=False, ramp="hinoki", faces=None):
    """A prism of 2n sides (n = 4: an octagon, 8: sixteen sides) round the y axis at c (texels from the pivot), inradius r,
    y0..y1 texels: n planks 2r long and a side's length wide, turned 0, 180/n, ... degrees (allowed angles only: the
    planks are built along x or z and turned at most 45). decal(x, y, z, face, nx, nz): the colour ("raw", rgba) of a
    texel at world point (texels from the pivot); face "up" / "down" / "side" (nx, nz its outward normal). The tops
    are a hair apart, so no two faces lie in one plane."""
    step = 180 / n
    s = 2 * r * math.tan(math.radians(step / 2))
    cx, cz = 8 + c[0], 8 + c[1]
    e = 0.03
    for i in range(n):
        ang = i * step
        base = round(ang / 90) * 90 % 180          # 0 (along x) or 90 (along z)
        turn = ang - round(ang / 90) * 90
        if base == 0:
            a, b = (cx - r, cz - s / 2), (cx + r, cz + s / 2)
        else:
            a, b = (cx - s / 2, cz - r), (cx + s / 2, cz + r)
        dy = i * e

        def dec(ct, turn=turn):
            p, nrm = ct.p, FACES[ct.face][0]
            if turn:
                p = _turn(p, "y", turn, (cx, p[1], cz))
                nrm = _turn(nrm, "y", turn, (0, 0, 0))
            x, y, z = p[0] - 8, p[1] - 8, p[2] - 8
            f = ct.face if ct.face in ("up", "down") else "side"
            return decal(x, y, z, f, nrm[0], nrm[2])
        paint = Paint(ramp, 1, noise=0, light=False, glow=glow, decal=dec)
        rot = ("y", turn, (cx, 8 + y0, cz)) if turn else None
        m.box(name, (a[0], 8 + y0 + dy, a[1]), (b[0], 8 + y1 - dy, b[1]), paint, rotation=rot, faces=faces)
    return s


def octagon_metric(x, z):
    """Distance to the middle as an octagon measures it (its inradius at the point)."""
    ax, az = abs(x), abs(z)
    return max(ax, az, (ax + az) / math.sqrt(2))


def side_normal(x, z, n=8):
    """The outward normal of the side of a regular n-gon (sides facing +x first) nearest the point's direction."""
    k = round(math.atan2(z, x) / (2 * math.pi / n))
    a = k * 2 * math.pi / n
    return math.cos(a), math.sin(a)


# ================================================================================================
# 장기알
# ================================================================================================

PIECES = {"king": 1.0, "cha": 0.82, "po": 0.82, "ma": 0.82, "sang": 0.82, "sa": 0.66, "jol": 0.66}
GLYPH = {("cho", "king"): "chu", ("han", "king"): "han", ("cho", "jol"): "jol", ("han", "jol"): "byeong"}
INK = {"cho": ("bottle_green", 1.0), "han": ("vermilion", 1.5)}
WOOD = "hinoki"
PK = 8                     # texels a model px: 128 a block


def glyph_mask(name, size):
    """The glyph shrunk to fit a size x size box (kept square-ish, centred) as a set of ink texels {(i, j)} (j = row from
    the top), cleaned: lone texels dropped, one-texel holes and notches filled."""
    im = Image.open(GLYPH_DIR / f"{name}.png").convert("L")
    k = size / max(im.size)
    # the smaller pieces' glyphs: every stroke thickened first (up to half a texel), so the serif face's thin
    # horizontals stay whole; the king's are big enough as they are
    grow = int(round(max(0.0, (72 - size) / 50) / k))
    if grow:
        from PIL import ImageFilter, ImageOps
        g = min(4, grow)
        im = ImageOps.expand(im, g, 0).filter(ImageFilter.MaxFilter(g * 2 + 1))
        k = size / max(im.size)
    w, h = max(1, round(im.width * k)), max(1, round(im.height * k))
    sm = im.resize((w, h), Image.BOX)
    ox, oy = (size - w) // 2, (size - h) // 2
    px = sm.load()
    ink = {(i + ox, j + oy) for j in range(h) for i in range(w) if px[i, j] > 104}
    for _ in range(2):
        add = set()
        rem = set()
        for j in range(size):
            for i in range(size):
                nb = sum((i + di, j + dj) in ink for di, dj in ((1, 0), (-1, 0), (0, 1), (0, -1)))
                if (i, j) in ink and nb == 0:
                    rem.add((i, j))
                elif (i, j) not in ink and nb >= 3:
                    add.add((i, j))
        ink = (ink | add) - rem
    return ink


def glyph_picture(side, glyph, size):
    """The carved, inked hanja: ink in its groove (the wall towards the light in shadow, the far wall lit), transparent
    round it."""
    ramp, base = INK[side]
    ink = glyph_mask(glyph, size)
    full = -(-size // 16) * 16                   # the picture padded to a multiple of 16 (mipmaps), the glyph centred
    o = (full - size) // 2
    im = Image.new("RGBA", (full, full), (0, 0, 0, 0))
    px = im.load()
    for (i, j) in ink:
        if not (0 <= i < size and 0 <= j < size):
            continue
        v = base
        # light from +x, -z (up the picture): the wall on that side shades the ink beside it
        if (i + 1, j - 1) not in ink or (i, j - 1) not in ink:
            v -= 0.75
        elif (i - 1, j + 1) not in ink or (i, j + 1) not in ink:
            v += 0.5
        v += (h3(i, j, 7) - 0.5) * 0.25
        px[i + o, j + o] = sh(ramp, v)
    return im


def grain(x, z, seed, along="x"):
    """Fine maple grain (ramp step offset): wavy lines along x, latewood a shade darker, a few flecks."""
    if along == "z":
        x, z = z, x
    w = z + 2.4 * math.sin(x * 0.043 + seed) + 1.2 * math.sin(x * 0.13 + seed * 1.7) + 2.5 * vnoise(x, 0, z, 9, seed)
    f = (w * 0.42) % 1.0
    d = -0.3 if f < 0.16 else -0.1 if f < 0.3 else 0.05
    r = h3(math.floor(x), math.floor(z), seed + 3)
    if r < 0.04:
        d -= 0.2
    elif r > 0.97:
        d += 0.15
    return d


def piece(side, kind):
    f = PIECES[kind]
    name = f"janggi_{side}_{kind}"
    m = PModel(name, k=PK)
    D = 128 * f
    r = D / 2
    h = round(0.18 * D, 2)
    b = round(max(3.0, 0.045 * D), 2)          # the chamfer
    ac = r - b                                   # the crown's inradius
    seed = sum(map(ord, name)) % 97
    ramp, ink_v = INK[side]
    border = ac * 0.85
    bw = max(1.5, 2.2 * f)
    groove_y = round((h - b) * 0.46, 2)
    gw = max(1.2, 1.6 * f)

    def body(x, y, z, face, nx, nz):
        if face == "down":
            return raw(WOOD, 1.5 + grain(x, z, seed) * 0.5)
        if face == "up":
            # the chamfer ring round the crown: facing up and out, lit towards the light
            sx, sz = side_normal(x, z)
            lit = sx * LIGHT[0] + sz * LIGHT[1]
            return raw(WOOD, 2.55 + 0.45 * lit + grain(x, z, seed) * 0.6)
        lit = nx * LIGHT[0] + nz * LIGHT[1]
        v = 2.0 + 0.35 * lit
        u = x * -nz + z * nx                    # along the side
        v += grain(u * 0.6, y * 3.0, seed + 5) * 0.7
        if y > h - b - 1.2:
            v += 0.35                           # the top edge catches the light
        if y < 1.6:
            v -= 0.5                            # where it meets the board
        if abs(y - groove_y) < gw / 2:
            return raw(ramp, ink_v - 0.25)
        if 0 <= y - (groove_y + gw / 2) < 1.0:
            v -= 0.6                            # the groove's upper wall in shadow
        return raw(WOOD, v)

    def crown(x, y, z, face, nx, nz):
        if face == "down":
            return raw(WOOD, 1.5)
        if face == "side":
            lit = nx * LIGHT[0] + nz * LIGHT[1]
            return raw(WOOD, 2.35 + 0.45 * lit + grain(x, y * 3, seed + 9) * 0.5)
        d = octagon_metric(x, z)
        v = 2.45 + grain(x, z, seed)
        if abs(d - border) < bw / 2:
            return raw(ramp, ink_v)
        if 0 <= d - (border + bw / 2) < 1.0 and (x * LIGHT[0] - z * LIGHT[1]) < 0:
            v -= 0.3
        if d > ac - 1.6:
            sx, sz = side_normal(x, z)
            v += 0.25 + 0.2 * (sx * LIGHT[0] + sz * LIGHT[1])
        # a soft darkening towards the rim (a hand-rubbed piece is lighter in the middle)
        v -= 0.25 * max(0.0, d / ac - 0.6)
        return raw(WOOD, v)

    m.group("body")
    polygon(m, "body", r, 0, h - b, body)
    m.group("crown")
    polygon(m, "crown", ac, h - b, h, crown)
    # the hanja: a cut-out sheet a hair above the crown, its picture's top towards north (-z)
    gs = int(round(ac * 1.22))
    gs -= gs % 2
    glyph = GLYPH.get((side, kind), kind)
    tex = surface(f"{name}_glyph", lambda s=side, g=glyph, n=gs: glyph_picture(s, g, n))
    m.group("glyph")
    y = h + 0.3
    full = -(-gs // 16) * 16
    m.plate("glyph", (-full / 2, y, -full / 2), (full / 2, y, full / 2), "up", tex)
    return display(m, gui_rot=(70, 0, 0), fill=0.9 * f)


# ================================================================================================
# 장기판
# ================================================================================================

BK = 2                     # board pieces: 32 texels a block
BOARD = "wood"
LINE = ("bark", 0)


def _board_top(x, z, lines, seed=5):
    """The board's wooden top (texels from the tile's middle, -16..16) with its ink lines: lines(x, z) -> True on ink."""
    if lines(x, z):
        return raw(*LINE) if h3(math.floor(x), math.floor(z), 11) > 0.08 else raw("bark", 0.5)
    # seamless along x: the waves repeat every tile (32 texels)
    w = z * 1.0 + 1.6 * math.sin(x * math.pi / 16 + seed) + 0.8 * math.sin(x * math.pi / 8 + 1.3)
    f = (w * 0.3) % 1.0
    v = 2.7 + (-0.35 if f < 0.18 else -0.12 if f < 0.32 else 0)
    if h3(math.floor(x) % 32, math.floor(z), 4) < 0.03:
        v -= 0.25
    return raw(BOARD, v)


def _tile(name, lines, margin=None):
    m = PModel(name, k=BK)

    def top(c):
        x, z = c.p[0] - 8, c.p[2] - 8
        if c.face == "up":
            got = _board_top(x, z, lines)
            if margin and margin(x, z) and got[1] != sh(*LINE):
                # the margin: a shade darker, its outer edge rounded off (lit rim)
                v = 2.4 + grain(x, z, 3) * 0.5
                if margin(x, z) == "rim":
                    v = 3.0
                return raw(BOARD, v)
            return got
        if c.face == "down":
            return raw("wood_dark", 1)
        y = c.p[1] - 8
        n = FACES[c.face][0]
        lit = n[0] * LIGHT[0] + n[2] * LIGHT[1]
        v = 1.9 + 0.3 * lit + grain(x + z, y * 4, 8) * 0.5
        if y > -1:
            v += 0.4
        return raw(BOARD, v)
    m.bx(name, (-16, -8, -16), (16, 0, 16), Paint(BOARD, 2, noise=0, light=False, decal=top))
    return display(m, gui_rot=(30, 225, 0), fill=0.8)


def board_tile():
    return _tile("janggi_board_tile", lambda x, z: -1 <= x < 1 or -1 <= z < 1)


def board_edge():
    def lines(x, z):
        return -1 <= z < 2 or (-1 <= x < 1 and z >= -1)

    def margin(x, z):
        if z < -1:
            return "rim" if z < -14.5 else True
        return False
    return _tile("janggi_board_edge", lines, margin)


def board_corner():
    def lines(x, z):
        return (-1 <= z < 2 and x >= -1) or (-1 <= x < 2 and z >= -1)

    def margin(x, z):
        if x < -1 or z < -1:
            return "rim" if x < -14.5 or z < -14.5 else True
        return False
    return _tile("janggi_board_corner", lines, margin)


def palace_x():
    m = PModel("janggi_palace_x", k=BK)
    L = 32 * math.sqrt(2)
    ink = Paint("bark", 0, noise=0, light=False, decal=lambda c: raw(*LINE))
    for i, ang in enumerate((45, -45)):
        dy = 0.04 * i
        m.bx("diagonal", (-L, dy, -1), (L, 1 + dy, 1), ink, rotation=("y", ang, (8, 8, 8)), faces={"down": None})
    return display(m, gui_rot=(90, 0, 0), fill=0.9)


def aim_dot():
    m = PModel("janggi_aim_dot", k=4)
    r = 8

    def dec(x, y, z, face, nx, nz):
        d = math.hypot(x, z)
        if face == "side":
            return raw("rubber", 1)
        if d > r - 1.3:
            return raw("rubber", 1)
        if d > r - 3.2:
            return raw("gold", 2.5)
        return raw("lamp", 3.0 if d < 2.5 else 2.75)
    polygon(m, "dot", r, 0, 2, dec, n=8, glow=True, ramp="lamp")
    return display(m, gui_rot=(70, 0, 0), fill=0.5)


def power_ring():
    m = PModel("janggi_power_ring", k=4)
    m.tint = True
    Ro, Ri = 32.0, 26.0
    L = 2 * Ro * T11
    white = ladder("glow_cyan", 3)

    def dec(c, turn):
        p = c.p
        if turn:
            p = _turn(p, "y", turn, (8, p[1], 8))
        d = math.hypot(p[0] - 8, p[2] - 8)
        if c.face in ("up", "down") and (d > Ro - 1.2 or d < Ri + 1.2):
            return ("raw", sh("feather", 2.5))
        return ("raw", white)
    k = 0
    for base in (0, 90, 180, 270):
        for turn in (-22.5, 0, 22.5, 45):
            if base == 0:
                a, b = (8 + Ri - 0.6, 8 - L / 2), (8 + Ro, 8 + L / 2)
            elif base == 180:
                a, b = (8 - Ro, 8 - L / 2), (8 - Ri + 0.6, 8 + L / 2)
            elif base == 90:
                a, b = (8 - L / 2, 8 + Ri - 0.6), (8 + L / 2, 8 + Ro)
            else:
                a, b = (8 - L / 2, 8 - Ro), (8 + L / 2, 8 - Ri + 0.6)
            dy = 0.02 * (k % 4)
            k += 1
            p = Paint("glow_cyan", 3, noise=0, light=False, glow=True, decal=lambda c, t=turn: dec(c, t))
            m.box("ring", (a[0], 8 + dy, a[1]), (b[0], 8 + 2 - dy, b[1]), p, rotation=("y", turn, (8, 8, 8)) if turn else None)
    return display(m, gui_rot=(70, 0, 0), fill=0.9)


# ================================================================================================
# 점프맵
# ================================================================================================

def P(ramp, step, **kw):
    return Paint(ramp, step, noise=kw.pop("noise", 0.03), **kw)


def glowing(ramp, step, decal=None, frames=None):
    return Paint(ramp, step, noise=0, glow=True, light=False, decal=decal, frames=frames)


# --- 체크포인트 ------------------------------------------------------------------------------------

def _check_mark(u, v):
    """A check mark in a 1 x 1 square (u right, v down)."""
    d1 = abs((v - 0.62) - (u - 0.28)) if 0.12 <= u <= 0.42 else 9      # the short stroke going down-right
    d2 = abs((v - 0.72) + (u - 0.38)) if 0.36 <= u <= 0.88 else 9      # the long stroke going up-right
    return min(d1, d2) < 0.09


def checkpoint(done=False):
    name = "parkour_checkpoint_done" if done else "parkour_checkpoint"
    m = PModel(name, k=2, s=2)
    flag_ramp, flag_v = ("slime", 1) if done else ("spectral", 1)
    band = ("gold", 2) if done else ("spectral", 2)
    # the foot: a round stone base with a glowing band
    stone = P("millstone", 2, kind="stone")
    polygon(m, "foot", 10, 0, 3, lambda x, y, z, f, nx, nz: raw("millstone", 2.6 if f == "up" else 1.8 + 0.3 * (nx * LIGHT[0] + nz * LIGHT[1])), n=4,
            ramp="millstone")
    polygon(m, "band", 7, 3, 5, lambda x, y, z, f, nx, nz: raw(band[0], band[1] + (0.6 if f == "up" else 0)), n=4, glow=True, ramp=band[0])
    # the pole and its cap
    m.bx("pole", (-1.5, 5, -1.5), (1.5, 86, 1.5), P("steel", 4, kind="metal", axis="y"))
    m.bx("collar", (-2.5, 80, -2.5), (2.5, 82, 2.5), P("steel", 3))
    orb = glowing(band[0], band[1] + 1, decal=lambda c: raw(band[0], band[1] + (1.5 if c.face == "up" else 0.8)))
    m.bx("orb", (-3.5, 86, -3.5), (3.5, 93, 3.5), orb)
    m.bx("orb_cap", (-2.5, 93, -2.5), (2.5, 94, 2.5), orb)
    # the flag: three panels flying to +x, a little wave (z), a swallowtail cut out of the last
    FY0, FY1 = 52, 80
    panels = [(1.5, 15, 0.0), (15, 28, 1.2), (28, 40, 0.3)]

    def flag(c):
        x, y = c.p[0] - 8, c.p[1] - 8
        u = (x - 1.5) / 38.5
        v = (FY1 - y) / (FY1 - FY0)
        # swallowtail: a V notch in the free end
        if u > 0.82 and abs(v - 0.5) < (u - 0.82) / 0.18 * 0.5:
            return ("raw", (0, 0, 0, 0))
        cu, cv = (u - 0.36) / 0.36 * (38.5 / 28), (v - 0.5)
        if done:
            if _check_mark((u - 0.13) / 0.5, (v - 0.0)):
                return raw("feather", 3.2)
        else:
            d = math.hypot((u - 0.36) * 38.5, (v - 0.5) * 28)
            if 6.0 <= d < 9.0:
                return raw("feather", 3.2)
            if d < 3.0:
                return raw("feather", 3.0)
        edge = v < 0.07 or v > 0.93
        return raw(flag_ramp, flag_v + (0.6 if edge else 0) + (0.35 if (math.floor(x / 2) % 6 == 0) else 0))
    for i, (x0, x1, zo) in enumerate(panels):
        m.bx("flag", (x0, FY0, zo - 0.25), (x1, FY1, zo + 0.25), glowing(flag_ramp, flag_v, decal=flag))
    # the rope ties at the pole
    m.bx("tie", (1.5, FY1 - 2, -1), (3, FY1, 1), P("cream", 2))
    m.bx("tie", (1.5, FY0, -1), (3, FY0 + 2, 1), P("cream", 2))
    return display(m, fill=0.95)


# --- 결승 아치 -------------------------------------------------------------------------------------

def _text_picture(text, w, h, px, fill_top, fill_bottom, outline=("rubber", 0), bg=None):
    """Words in Sunflower, filled top to bottom with a gradient of two palette colours, a 1 px dark outline."""
    f = ImageFont.truetype(str(FONT), px)
    mask = Image.new("L", (w * 4, h * 4), 0)
    d = ImageDraw.Draw(mask)
    box = d.textbbox((0, 0), text, font=ImageFont.truetype(str(FONT), px * 4))
    tw, th = box[2] - box[0], box[3] - box[1]
    d.text(((w * 4 - tw) / 2 - box[0], (h * 4 - th) / 2 - box[1]), text, font=ImageFont.truetype(str(FONT), px * 4), fill=255)
    mask = mask.resize((w, h), Image.BOX).point(lambda v: 255 if v > 100 else 0)
    im = Image.new("RGBA", (w, h), bg or (0, 0, 0, 0))
    mp = mask.load()
    ip = im.load()
    for y in range(h):
        for x in range(w):
            if mp[x, y]:
                continue
            if any(0 <= x + dx < w and 0 <= y + dy < h and mp[x + dx, y + dy] for dx in (-1, 0, 1) for dy in (-1, 0, 1)):
                ip[x, y] = sh(*outline)
    ys = [y for y in range(h) for x in range(w) if mp[x, y]]
    y0, y1 = (min(ys), max(ys)) if ys else (0, h)
    for y in range(h):
        t = (y - y0) / max(1, y1 - y0)
        for x in range(w):
            if mp[x, y]:
                ip[x, y] = sh(fill_top[0], fill_top[1] + (fill_bottom[1] - fill_top[1]) * t) if fill_top[0] == fill_bottom[0] \
                    else sh(*(fill_top if t < 0.5 else fill_bottom))
    return im


def _finish_banner():
    """The beam's banner (32 px a block): chequered ends, FINISH in gold in the middle on a dark band."""
    W, H = 192, 32
    im = Image.new("RGBA", (W, H), sh("iron", 1.5))
    d = ImageDraw.Draw(im)
    sq = 5
    for x in range(0, W, sq):
        for y in range(0, H, sq):
            if x < 44 or x >= W - 44:
                d.rectangle([x, y, x + sq - 1, y + sq - 1], fill=sh("car_white", 3.2) if (x // sq + y // sq) % 2 == 0 else sh("iron", 0.5))
    d.rectangle([44, 0, W - 45, H - 1], fill=sh("tomato", 1.6))
    d.rectangle([44, 0, W - 45, 1], fill=sh("tomato", 2.6))
    d.rectangle([44, H - 2, W - 45, H - 1], fill=sh("tomato", 0.8))
    text = _text_picture("FINISH", 104, 28, 23, ("gold", 3.3), ("gold", 2.0))
    im.alpha_composite(text, (44, 2))
    d.rectangle([0, 0, W - 1, H - 1], outline=sh("iron", 0.5))
    return im


def finish():
    m = PModel("parkour_finish", k=1, s=3)
    X0, X1 = 36, 44            # a pillar from |x| 36 to 44 (half a block wide), the opening 4.5 blocks
    H = 50                     # the pillars' tops (the opening 3.1 blocks tall)

    def stripes(c):
        y = c.p[1] - 8
        return ("tomato", 2) if math.floor((y + (c.p[0] + c.p[2]) * 0.0) / 6) % 2 == 0 else ("car_white", 2.5)
    pillar = P("tomato", 2, decal=stripes)
    for sx in (-1, 1):
        a, b = sorted((sx * X0, sx * X1))
        m.bx("plinth", (a - 2, 0, -6), (b + 2, 4, 6), P("millstone", 2, kind="stone"))
        m.bx("pillar", (a, 4, -4), (b, H - 2, 4), pillar)
        m.bx("pillar_cap", (a - 1, H - 2, -5), (b + 1, H, 5), P("iron", 3))
    # the beam with the banner on both faces
    BY0, BY1 = H, H + 16
    m.bx("beam", (-48, BY0, -3), (48, BY1, 3), P("iron", 2), faces={"north": None, "south": None})
    m.elements[-1]["open"] = ("north", "south")
    tex = surface("parkour_finish_banner", _finish_banner)
    for face, z in (("north", -3), ("south", 3)):
        m.plate("banner", (-48, BY0, z), (48, BY1, z), face, tex, glow=True)
    # bulbs under the beam
    bulb = glowing("lamp", 3)
    for i in range(-4, 5):
        x = i * 8
        if abs(x) > X0 - 3:
            continue
        m.bx("bulb", (x - 1, BY0 - 2, -1), (x + 1, BY0, 1), bulb)
    # pennants on the beam's ends
    for sx in (-1, 1):
        x = sx * (X1 - 2)
        m.bx("staff", (x - 0.5, BY1, -0.5), (x + 0.5, BY1 + 6, 0.5), P("steel", 3))
        def pen_d(c, x=x):
            u, v = abs(c.p[0] - 8 - x), c.p[1] - 8 - (BY1 + 4)
            return None if abs(v) < 2 * (1 - u / 6.5) else ("raw", (0, 0, 0, 0))
        pen = Paint("gold", 2, noise=0, decal=pen_d)
        a, b = sorted((x + sx * 0.5, x + sx * 6.5))
        m.bx("pennant", (a, BY1 + 2, -0.25), (b, BY1 + 6, 0.25), pen)
    return display(m, fill=0.95)


# --- 점프대 ---------------------------------------------------------------------------------------

def pad_jump():
    m = PModel("parkour_pad_jump", k=2)

    def hazard(c):
        x, z = c.p[0] - 8, c.p[2] - 8
        t = x + z if c.face == "up" else (x - z) + (c.p[1] - 8)
        return ("hazard", 1) if math.floor(t / 4) % 2 == 0 else ("rubber", 2)
    m.bx("frame", (-16, 0, -16), (16, 3, 16), P("hazard", 1, decal=hazard, noise=0), faces={"down": None})
    m.elements[-1]["open"] = ("down",)

    def plate(c):
        x, z = c.p[0] - 8, c.p[2] - 8
        if c.face != "up":
            return raw("slime", 1.2)
        # two chevrons pointing north (-z)
        for z0 in (-6, 4):
            dz = z - z0 - abs(x) * 0.9
            if 0 <= dz < 3.6 and abs(x) < 9:
                return raw("feather", 3.2)
        if max(abs(x), abs(z)) > 11:
            return raw("slime", 2.4)
        return raw("slime", 1.6 + (0.25 if (math.floor(x / 2) + math.floor(z / 2)) % 2 else 0))
    m.bx("plate", (-12, 3, -12), (12, 5, 12), glowing("slime", 2, decal=plate))
    bolt = P("steel", 4, noise=0)
    for sx in (-1, 1):
        for sz in (-1, 1):
            m.bx("bolt", (sx * 14 - 1, 3, sz * 14 - 1), (sx * 14 + 1, 3.6, sz * 14 + 1), bolt, faces={"down": None})
    return display(m, fill=0.9)


# --- 사라지는 발판 표지 ------------------------------------------------------------------------------

def _cracks(seed):
    """A 32 x 32 sheet: dark cracks (each with a lit lip), an orange dashed rim, the rest see-through."""
    import random
    rnd = random.Random(seed)
    W = 32
    im = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    px = im.load()
    crack = set()
    for _ in range(2):
        x, y = rnd.uniform(10, 22), rnd.uniform(10, 22)
        for _ in range(rnd.randint(2, 3)):
            a = rnd.uniform(0, 2 * math.pi)
            cx, cy = x, y
            for _ in range(rnd.randint(7, 13)):
                a += rnd.uniform(-0.6, 0.6)
                cx, cy = cx + math.cos(a), cy + math.sin(a)
                if not (2 <= cx < W - 2 and 2 <= cy < W - 2):
                    break
                crack.add((int(cx), int(cy)))
                if rnd.random() < 0.15:
                    a2 = a + rnd.choice((-1, 1)) * rnd.uniform(0.7, 1.2)
                    bx, by = cx, cy
                    for _ in range(rnd.randint(3, 6)):
                        bx, by = bx + math.cos(a2), by + math.sin(a2)
                        if 2 <= bx < W - 2 and 2 <= by < W - 2:
                            crack.add((int(bx), int(by)))
    for (x, y) in crack:
        px[x, y] = sh("soot", 0)
    for (x, y) in crack:
        for (dx, dy) in ((-1, 0), (0, -1)):
            q = (x + dx, y + dy)
            if q not in crack and 0 <= q[0] < W and 0 <= q[1] < W:
                px[q] = sh("stone", 1)
    for i in range(W):
        on = (i // 4) % 2 == 0
        for (x, y) in ((i, 0), (i, W - 1), (0, i), (W - 1, i)):
            px[x, y] = sh("fox", 3) if on else sh("iron", 1)
    for i in range(1, W - 1):
        for (x, y) in ((i, 1), (i, W - 2), (1, i), (W - 2, i)):
            if (i // 4) % 2 == 0:
                px[x, y] = sh("fox", 2)
    return im


def pad_vanish():
    m = PModel("parkour_pad_vanish", k=2)
    e = 16.25
    sides = {"up": ((-16, e, -16), (16, e, 16)), "down": ((-16, -e, -16), (16, -e, 16)),
             "north": ((-16, -16, -e), (16, 16, -e)), "south": ((-16, -16, e), (16, 16, e)),
             "west": ((-e, -16, -16), (-e, 16, 16)), "east": ((e, -16, -16), (e, 16, 16))}
    for i, (face, (a, b)) in enumerate(sides.items()):
        tex = surface(f"parkour_pad_vanish_{face}", lambda s=i: _cracks(40 + s))
        m.plate("sheet_" + face, a, b, face, tex)
    return display(m, fill=0.8)


# --- 시간 문 --------------------------------------------------------------------------------------

def gate_time():
    m = PModel("parkour_gate_time", k=1, s=2)
    W0, W1 = 20, 26           # the posts from |x| 20 to 26
    TOP = 36                  # the opening's top
    steel = P("blacksteel", 2, kind="metal")

    def post_d(c):
        y = c.p[1] - 8
        if c.face in ("north", "south") and (y < 6) and math.floor((y + c.p[0]) / 3) % 2 == 0:
            return ("hazard", 1)
        return None
    for sx in (-1, 1):
        a, b = sorted((sx * W0, sx * W1))
        m.bx("post", (a, 2, -3), (b, TOP, 3), P("blacksteel", 2, kind="metal", decal=post_d))
        m.bx("foot", (a - 1, 0, -4), (b + 1, 2, 4), P("blacksteel", 1))
    m.bx("lintel", (-W1 - 1, TOP, -3.5), (W1 + 1, TOP + 10, 3.5), steel)
    # the clock faces on both sides of the lintel (round dials with hands at 10 past)
    def clock_d(c):
        x, y = c.p[0] - 8, c.p[1] - 8 - (TOP + 5)
        d = math.hypot(x, y)
        if d > 5.4:
            return ("gold", 1)
        if d < 0.8:
            return ("iron", 0)
        ang = math.atan2(x, y)          # 0 = up
        for (a, L) in ((0.0, 4.4), (math.radians(60), 3.0)):
            # a hand: a thin line from the middle at angle a
            px, py = math.sin(a), math.cos(a)
            t = x * px + y * py
            if 0 <= t <= L and abs(x * py - y * px) < 0.6:
                return ("iron", 0)
        for k in range(12):
            a = k * math.pi / 6
            if abs(d - 4.8) < 0.6 and abs(math.atan2(math.sin(ang - a), math.cos(ang - a))) < 0.12:
                return ("iron", 1)
        return ("glow_amber", 3)
    for z0, z1 in ((-4.5, -3.5), (3.5, 4.5)):
        m.bx("clock", (-6, TOP - 1, z0), (6, TOP + 11, z1), glowing("glow_amber", 3, decal=clock_d))
    # the bars: glowing amber energy bars across the opening, a cross bar
    bar = glowing("glow_amber", 1, decal=lambda c: ("glow_amber", 1.6 if math.floor(c.p[1] / 2) % 4 == 0 else 0.8))
    for i in range(-4, 5):
        x = i * 4
        m.bx("bar", (x - 0.75, 0, -0.75), (x + 0.75, TOP, 0.75), bar)
    m.bx("rail", (-W0, 16, -1), (W0, 18, 1), P("blacksteel", 3))
    m.bx("rail", (-W0, TOP - 2, -1), (W0, TOP, 1), P("blacksteel", 3))
    return display(m, fill=0.95)


# --- 순간이동 문 -----------------------------------------------------------------------------------

def portal():
    m = PModel("parkour_portal", k=1, s=2)
    CY = 23                    # the middle's height
    RO, RI = 22, 17            # outer / inner inradius
    L = 2 * RO * T22
    cx, cy = 8, 8 + CY

    def rune(c):
        x, y = c.p[0] - 8, c.p[1] - 8 - CY
        if c.face in ("north", "south"):
            ang = math.atan2(y, x)
            d = math.hypot(x, y)
            if abs(d - 19.5) < 0.8 and (math.floor(ang * 16 / math.pi) % 4 == 1):
                return ("magic", 3)
        return None
    frame = P("millstone", 2, kind="stone", decal=rune)
    # four straight sides and four turned ones, in the x-y plane, 3 deep
    for base in ("right", "left", "top", "bottom"):
        if base == "right":
            a, b = (cx + RI, cy - L / 2), (cx + RO, cy + L / 2)
        elif base == "left":
            a, b = (cx - RO, cy - L / 2), (cx - RI, cy + L / 2)
        elif base == "top":
            a, b = (cx - L / 2, cy + RI), (cx + L / 2, cy + RO)
        else:
            a, b = (cx - L / 2, cy - RO), (cx + L / 2, cy - RI)
        m.box("frame", (a[0], a[1], 8 - 3), (b[0], b[1], 8 + 3), frame)
        if base in ("right", "left"):
            for ang in (45, -45):
                m.box("frame", (a[0], a[1], 8 - 2.95), (b[0], b[1], 8 + 2.95), frame, rotation=("z", ang, (cx, cy, 8)))
    # the swirl: an octagonal sheet of four planks, animated
    FR = 8

    def swirl(ct, turn=0):
        p = ct.p
        if turn:
            p = _turn(p, "z", turn, (cx, cy, p[2]))
        x, y = p[0] - cx, p[1] - cy
        d = math.hypot(x, y) / RI
        ang = math.atan2(y, x)
        t = ct.frame / FR * 2 * math.pi
        w = math.sin(3 * ang - d * 7.5 + t)
        v = 1.4 + 1.1 * w * (1 - d * 0.4) + (1.2 if d < 0.18 else 0) + (0.6 * (1 - d))
        return ("magic", max(0.0, min(3.6, v)))
    S = 2 * (RI + 0.5) * T22
    R = RI + 0.5
    for i, (a, b, turn) in enumerate((((cx - R, cy - S / 2), (cx + R, cy + S / 2), 0), ((cx - S / 2, cy - R), (cx + S / 2, cy + R), 0),
                                      ((cx - R, cy - S / 2), (cx + R, cy + S / 2), 45), ((cx - R, cy - S / 2), (cx + R, cy + S / 2), -45))):
        dz = 0.5 - i * 0.05
        p = Paint("magic", 2, noise=0, glow=True, light=False, frames=FR, frametime=2, decal=lambda c, t=turn: swirl(c, t))
        m.box("swirl", (a[0], a[1], 8 - dz), (b[0], b[1], 8 + dz), p, rotation=("z", turn, (cx, cy, 8)) if turn else None)
    # crystals on the four diagonal corners, the plinth
    crystal = glowing("crystal", 3)
    for (sx, sy) in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        x, y = sx * (RO + 0.5) * 0.7071, CY + sy * (RO + 0.5) * 0.7071
        m.bx("crystal", (x - 1.5, y - 1.5, -4), (x + 1.5, y + 1.5, 4), crystal)
    m.bx("plinth", (-12, 0, -6), (12, 1.5, 6), P("millstone", 1, kind="stone"))
    return display(m, fill=0.95)


# --- 낮은 중력 표지 ---------------------------------------------------------------------------------

def lowgrav():
    m = PModel("parkour_lowgrav", k=2)
    R0, R1 = 13.0, 14.5        # the rings' inner / outer inradius (texels)
    L = 2 * R1 * T22
    ring = glowing("aurora", 3, decal=lambda c: ("aurora", 3.5 if c.face in ("up", "north", "east") else 2.8))
    # a horizontal ring (y rotation) and two upright ones (x-y and z-y planes)
    for plane, dr in (("xz", 0.0), ("xy", -0.2), ("zy", -0.4)):
        # each ring a hair smaller than the last, so no two faces lie in one plane where they cross
        segs = [((R0 + dr, R1 + dr), (-L / 2, L / 2)), ((-R1 - dr, -R0 - dr), (-L / 2, L / 2))]
        for (r0, r1), (t0, t1) in segs:
            for turn in (0, 45, -45, 90):
                if plane == "xz":
                    a, b = (r0, -0.75, t0), (r1, 0.75, t1)
                    rot = "y"
                elif plane == "xy":
                    a, b = (r0, t0, -0.75), (r1, t1, 0.75)
                    rot = "z"
                else:
                    a, b = (-0.75, t0, r0), (0.75, t1, r1)
                    rot = "x"
                if turn == 90:
                    # the quarter turn: the same plank swapped into the other in-plane axis
                    if plane == "xz":
                        a, b = (t0, -0.75, r0), (t1, 0.75, r1)
                    elif plane == "xy":
                        a, b = (t0, r0, -0.75), (t1, r1, 0.75)
                    else:
                        a, b = (-0.75, r0, t0), (0.75, r1, t1)
                    m.bx("ring", a, b, ring)
                elif turn == 0:
                    m.bx("ring", a, b, ring)
                else:
                    m.bx("ring", a, b, ring, rotation=(rot, turn, (8, 8, 8)))
    # the orb: a round glowing core (three stacked octagons), white up chevrons on its sides
    def core(x, y, z, face, nx, nz):
        if face != "side":
            return raw("aurora", 4.2 if face == "up" else 2.6)
        u = x * -nz + z * nx
        dy = y + 2.5 - (4 - abs(u)) * 0.9
        if 0 <= dy < 1.8 and abs(u) < 4:
            return raw("feather", 3.4)
        return raw("aurora", 2.9 + y / 8 * 0.9)
    polygon(m, "core", 7, -4.5, 4.5, core, n=4, glow=True, ramp="aurora")
    polygon(m, "core_cap", 4.5, 4.5, 7, core, n=4, glow=True, ramp="aurora")
    polygon(m, "core_cap", 4.5, -7, -4.5, core, n=4, glow=True, ramp="aurora")
    return display(m, fill=0.8)


# --- 출발 발판 ------------------------------------------------------------------------------------

def _start_top():
    W = 64
    im = Image.new("RGBA", (W, W), sh("rubber", 2.4))
    d = ImageDraw.Draw(im)
    # chequered strip across the north (front) side
    sq = 4
    for x in range(4, W - 4, sq):
        for y in range(8, 16, sq):
            d.rectangle([x, y, x + sq - 1, y + sq - 1], fill=sh("car_white", 3.2) if (x // sq + y // sq) % 2 else sh("iron", 0.6))
    # an arrow pointing north under it
    for i in range(8):
        d.line([(32 - i, 20 + i), (32 + i, 20 + i)], fill=sh("slime", 3))
    d.rectangle([29, 27, 35, 33], fill=sh("slime", 3))
    text = _text_picture("START", 56, 18, 15, ("feather", 3.2), ("feather", 2.4))
    im.alpha_composite(text, (4, 37))
    # the glowing green border
    d.rectangle([0, 0, W - 1, W - 1], outline=sh("slime", 2.2))
    d.rectangle([1, 1, W - 2, W - 2], outline=sh("slime", 3.0))
    d.rectangle([2, 2, W - 3, W - 3], outline=sh("slime", 1.6))
    return im


def start():
    m = PModel("parkour_start", k=2)
    side = P("slime", 1, decal=lambda c: ("slime", 1.4) if c.p[1] - 8 > 1.5 else ("rubber", 2))
    m.bx("pad", (-16, 0, -16), (16, 3, 16), side, faces={"up": None, "down": None})
    m.elements[-1]["open"] = ("up", "down")
    m.plate("top", (-16, 3, -16), (16, 3, 16), "up", surface("parkour_start_top", _start_top), glow=True)
    return display(m, fill=0.9)


# ================================================================================================

ALL = {}
for _side in ("cho", "han"):
    for _kind in PIECES:
        ALL[f"janggi_{_side}_{_kind}"] = (lambda s=_side, k=_kind: piece(s, k))
ALL.update({
    "janggi_board_tile": board_tile,
    "janggi_board_edge": board_edge,
    "janggi_board_corner": board_corner,
    "janggi_palace_x": palace_x,
    "janggi_aim_dot": aim_dot,
    "janggi_power_ring": power_ring,
    "parkour_checkpoint": checkpoint,
    "parkour_checkpoint_done": lambda: checkpoint(done=True),
    "parkour_finish": finish,
    "parkour_pad_jump": pad_jump,
    "parkour_pad_vanish": pad_vanish,
    "parkour_gate_time": gate_time,
    "parkour_portal": portal,
    "parkour_lowgrav": lowgrav,
    "parkour_start": start,
})
