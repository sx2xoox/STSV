"""
장기알까기 (docs/plans/미니게임_알까기_점프맵_기획안.md §5 · §6 작업 계약): the minigame's 3D models. Core models
(content/stsv/models/<id>.bbmodel), each also an item of the same id (content/stsv/items/minigames_extra.yml) that nobody is
given: the games show them with ItemDisplays (item model "stsv:model/<id>", or the item's own).

Display convention (every model here): an ItemDisplay with display context FIXED and no transform of its own (scale 1)
shows the model's pivot, model point (8, 8, 8), at the display's position. The item display renderer turns models 180°
about y, so model north (-z, "front") ends up facing the way the display's yaw faces (yaw 0: world south, +z).
Sizes are baked in: nothing needs a display scale.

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

All colours are palette ramp steps (or the quarter steps between two of them, premium_art style); the hanja pictures
come from fonts/janggi_hanja (janggi_hanja.py). Assets: python3 minigame_extra_assets.py (only these models) and the full
build (build.py, MINIGAME_EXTRA); preview sheet docs/previews/minigame_extra.png.
"""

import math
from pathlib import Path

from PIL import Image

from stsv_assets import presets
from stsv_assets import textures as T
from stsv_assets.bake import FACES, BModel, Paint, _turn, h3, vnoise
from stsv_assets.model import Model
from stsv_assets.palette import ladder

HERE = Path(__file__).resolve().parent.parent
GLYPH_DIR = HERE / "fonts" / "janggi_hanja"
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
})
