"""
Brisbane furniture, 실내 (content/stsv/items/furniture_brisbane_room.yml): ten pieces for the rooms of a Queenslander
house: VJ boards, cane, rattan and bamboo, mosquito nets, white and soft pastels, light timber and tropical greens.
Baked models (stsv_assets/bake.py) with the conventions of models/furniture_retro_room.py (16 px a block, front =
north (z 0), anchor cell x 0..16 / z 0..16, y 0 its floor; model +x is the viewer's LEFT; every piece centred in its
cells; collision from the model: a cell gets a barrier when the model fills 30% of it). No logo is drawn.

Faces read from the front use col = (right edge x) - x (left to right as seen) and row = (top y) - y.
Nothing is animated (the fan's blades stand still). Cut-out openwork (cane webbing, the mosquito net, the fan's
cage, the monstera's split leaves) is only on planes 0.5 thick or less.

The pendant: furniture is placed in the cell next to the clicked face and the plugin has no ceiling mode (cells
are never below the anchor), but nothing needs a floor under it either. So the pendant is one cell, drawn hanging
from the top of its cell (a ceiling rose at y 16, the cord, the shade low in the cell): right-clicking the underside
of a ceiling puts it in the cell under the ceiling, where it hangs from it (like the retro wall clock is hung on a
wall by clicking the wall). It lets light out of that cell and has no barrier (pass under or through it).

PIECES: id -> (builder, cells as (w, h, d) for the previews, floor offset)
"""

import math

from economy_machines import display
from stsv_assets import presets
from stsv_assets.bake import BModel, Paint, cyl, h3, ring, voxels

# ================================================================================================
# Paints
# ================================================================================================

TIMBER = Paint("hinoki", 2, "grain", axis="y", noise=0)                 # light timber (hoop pine, silky oak)
TIMBER_X = Paint("hinoki", 2, "grain", axis="x", noise=0)
CANE = Paint("straw", 3, "bamboo", axis="long", node=5, noise=0)        # a rolled rattan pole
CLEAR = ("raw", (0, 0, 0, 0))
SIDE_FACES = ("north", "south", "east", "west")


def flat(ramp_name, step, **kw):
    """A plain paint without pattern or noise (small parts, cloth)."""
    return Paint(ramp_name, step, noise=0, **kw)


def uv(c):
    """Integer (u, v) of a texel on its face's plane (world space)."""
    if c.face in ("up", "down"):
        return c.i[0], c.i[2]
    if c.face in ("north", "south"):
        return c.i[0], c.i[1]
    return c.i[2], c.i[1]


def weave(ramp="straw", base=3):
    """Decal of tight rattan weave on a solid part: strands two texels long, over and under."""
    def decal(c):
        u, v = uv(c)
        if c.face in ("up", "down"):
            v = c.i[2]
        over = (u // 2 + v) % 2 == 0
        if over:
            return (ramp, base + 0.4 if u % 2 == 0 else base)
        return (ramp, base - 0.6 if v % 2 else base - 1)
    return decal


def webbing(ramp="straw", base=3, period=3):
    """Decal of cane webbing on a thin plane: a lattice of strands round little see-through holes."""
    def decal(c):
        u, v = uv(c)
        if u % period == 1 and v % period == 1:
            return CLEAR
        if (u + v) % (2 * period) == 0:
            return (ramp, base + 1)
        return (ramp, base if (u // period + v // period) % 2 else base - 0.5)
    return decal


def vj(ramp, base, x_axis=True):
    """Decal of VJ (tongue-and-groove) boards standing upright: a dark V-groove every 3 texels."""
    def decal(c):
        a = c.i[0] if (x_axis and c.face in ("north", "south")) else c.i[2] if c.face in ("east", "west") else c.i[0]
        if a % 3 == 2:
            return (ramp, base - 1.2)
        if a % 3 == 0:
            return (ramp, base + 0.4)
        return (ramp, base)
    return decal


def net(base=3, fold=3, roof=False):
    """Decal of a sheer white mosquito net on a thin plane: mostly see-through, the folds of the net hanging in
    soft vertical lines (on the roof, a sparse grid of seams) and a thread across now and then."""
    def decal(c):
        u, v = uv(c)
        if roof:
            return ("feather", base - (0.5 if v % 4 else 0)) if v % 2 == 0 else CLEAR   # sagging in soft lines
        if u % 2 == 0:
            return ("feather", base if (u % fold == 0) else base - 0.6)   # the folds hanging down
        return CLEAR
    return decal


# ================================================================================================
# 판자벽(VJ) 찬장 1x1, 높이 2
# ================================================================================================

def vj_dresser():
    """판자벽(VJ) 찬장 1x1, 높이 2: a Queenslander kitchen dresser painted duck-egg blue: a cupboard of VJ boards
    (two framed doors of upright tongue-and-groove boards, two drawers with white china knobs) on a plinth, a silky
    oak bench top with canisters on it, and a glazed hutch above (two glass doors with glazing bars, see-through)
    showing pastel plates on the white VJ back, cups on hooks and jars of mango and passionfruit, under a timber
    cornice."""
    m = BModel("vj_dresser")
    paint = Paint("glass", 2, noise=0.02)
    side_vj = Paint("glass", 2, noise=0, decal=vj("glass", 2))
    m.group("cupboard")
    m.box("plinth", (2, 0, 3.5), (14, 1, 12.5), Paint("glass", 1, noise=0))
    m.box("carcass", (1.5, 1, 3), (14.5, 13.5, 13), side_vj)

    def door(x0, x1):
        def decal(c):
            if c.face != "north":
                return ("glass", 2)
            x, y = c.p[0], c.p[1]
            if min(x - x0, x1 - x, y - 1.75, 9.75 - y) < 1.0:
                return ("glass", 2.6)                      # the door's frame
            return vj("glass", 2)(c)
        return decal
    m.box("door", (8.25, 1.75, 2.75), (14, 9.75, 3), Paint("glass", 2, noise=0, decal=door(8.25, 14)))
    m.box("door", (2, 1.75, 2.75), (7.75, 9.75, 3), Paint("glass", 2, noise=0, decal=door(2, 7.75)))
    for (x0, x1) in ((8.25, 14), (2, 7.75)):
        m.box("drawer", (x0, 10.25, 2.75), (x1, 13, 3), Paint("glass", 2, noise=0, rim=0.8, decal=lambda c: ("glass", 2.5)))
    china = Paint("porcelain", 2, noise=0, rim=1.2)
    for x in (9.25, 6.75):                                  # door knobs by the middle, drawer knobs in the middle
        m.box("knob", (x - 0.5, 5.25, 2.25), (x + 0.5, 6.25, 2.75), china)
    for x in (11.125, 4.875):
        m.box("knob", (x - 0.5, 11.125, 2.25), (x + 0.5, 12.125, 2.75), china)
    m.group("bench")
    m.box("bench_top", (1, 13.5, 2.5), (15, 14.5, 13.5), Paint("hinoki", 2, "planks", axis="x", width=3, noise=0))
    m.group("hutch")
    m.box("hutch_side", (1.5, 14.5, 7.5), (2.5, 29.5, 13), side_vj)
    m.box("hutch_side", (13.5, 14.5, 7.5), (14.5, 29.5, 13), side_vj)
    m.box("hutch_back", (2.5, 14.5, 12.5), (13.5, 29.5, 13), Paint("feather", 2, noise=0, decal=vj("feather", 2)))
    m.box("hutch_top", (1.5, 29.5, 7.5), (14.5, 30.25, 13), paint)
    m.box("cornice", (1, 30.25, 7), (15, 31, 13.5), TIMBER_X)
    m.box("cornice", (1.25, 31, 7.25), (14.75, 31.5, 13.25), Paint("hinoki", 3, "grain", axis="x", noise=0))
    shelf = flat("feather", 2, rim=0.8)
    for y in (19.5, 24.5):
        m.box("shelf", (2.5, y, 8), (13.5, y + 0.5, 12.5), shelf)
        m.box("plate_rail", (2.5, y + 2.25, 11.25), (13.5, y + 2.5, 11.5), flat("hinoki", 2))
    # the glass doors: a thin plane each, frame and glazing bars painted, the panes see-through with a glint
    def glazed(x0, x1):
        def decal(c):
            x, y = c.p[0], c.p[1]
            if min(x - x0, x1 - x, y - 15, 29.25 - y) < 0.75 or abs(y - 20) < 0.4 or abs(y - 25) < 0.4:
                return ("glass", 2.6)
            if c.face not in ("north", "south"):
                return ("glass", 2.6)
            d = (x + y) % 13
            if 2 < d < 2.9:
                return ("ice", 3)                          # light across the glass
            return CLEAR
        return decal
    for (x0, x1) in ((8.125, 13.75), (2.25, 7.875)):
        m.box("glass_door", (x0, 15, 7.25), (x1, 29.25, 7.5), Paint("glass", 2, noise=0, light=False, decal=glazed(x0, x1)))
    m.box("door_knob", (7.625, 21.5, 6.75), (8.375, 22.25, 7.25), china)
    m.group("china")
    # plates standing on the plate rails: pale pink, mint and blue with white rims
    for (x, ramp) in ((12, "sakura"), (8, "musk"), (4, "ice")):
        cyl(m, "plate", (x, 27.25), 4, 10.75, 11.25, Paint(ramp, 3, noise=0, decal=lambda c, x=x: ("feather", 3) if c.face == "north" and
                                                                math.hypot(c.p[0] - x, c.p[1] - 27.25) > 1.4 else None), axis="z")
    for (x, ramp) in ((10.5, "ice"), (5.5, "sakura")):
        m.box("cup", (x - 0.75, 20, 8.75), (x + 0.75, 21.25, 10.25), Paint(ramp, 3, noise=0, rim=1.0))
        m.box("cup_handle", (x + 0.75, 20.25, 9.25), (x + 1.25, 21, 9.75), flat(ramp, 3))
    m.box("jug", (7, 20, 9), (9, 23, 11), Paint("feather", 3, noise=0, rim=1.0))
    m.box("jug_lip", (8.75, 22, 9.75), (9.5, 22.75, 10.25), flat("feather", 3))
    for (x, fill, lid) in ((11.25, "topaz", "musk"), (8, "grape", "sakura"), (4.75, "corn", "ice")):
        m.box("jar", (x - 1.25, 15, 8.75), (x + 1.25, 18, 11.25), Paint(fill, 2, noise=0, rim=1.0,
              decal=lambda c: ("glass", 3) if c.face == "north" and c.i[1] == 17 else None))
        m.box("jar_lid", (x - 1, 18, 9), (x + 1, 18.75, 11), flat(lid, 3, rim=1.0))
    m.group("canisters")
    for (x, ramp, h) in ((12.5, "sakura", 2), (9.75, "musk", 1.5)):
        cyl(m, "canister", (x, 5), 2, 14.5, 14.5 + h, Paint(ramp, 3, noise=0, rim=0.8))
        cyl(m, "canister_lid", (x, 5), 2, 14.5 + h, 15 + h, flat("feather", 3, rim=0.8))
    m.box("tea_towel", (3, 13, 2.25), (5.5, 13.5, 2.5), flat("cream", 3))          # a tea towel over the bench's edge
    m.box("tea_towel", (3, 10.5, 2), (5.5, 13, 2.25), flat("cream", 3, decal=lambda c: ("sakura", 3) if c.i[1] % 2 == 0 else None))
    return display(m, (1, 2, 1), 0)


# ================================================================================================
# 모기장 캐노피 침대 2x2, 높이 2
# ================================================================================================

def canopy_bed():
    """모기장 캐노피 침대 2x2, 높이 2: a light timber four-poster bed with turned posts, a VJ headboard and a low
    foot board, made up in white with a pale pink quilted coverlet, a turned-down sheet, two pillows and a mint
    cushion, an aqua throw over the foot; a white mosquito net over the canopy frame: a sheer roof, a scalloped
    valance all round, a sheer panel behind the headboard and the net gathered and tied with pink ribbons at the
    four posts. Sit on it."""
    m = BModel("canopy_bed")
    m.group("frame")
    post = Paint("hinoki", 2, "grain", axis="y", noise=0,
                 decal=lambda c: ("hinoki", 1) if c.face in SIDE_FACES and c.i[1] in (4, 8, 26) else None)
    posts = [(2.5, 1.5), (28, 1.5), (2.5, 29), (28, 29)]
    for (x, z) in posts:
        m.box("post", (x, 0, z), (x + 1.5, 30, z + 1.5), post)
        m.box("finial", (x + 0.25, 30, z + 0.25), (x + 1.25, 31.25, z + 1.25), Paint("hinoki", 3, noise=0, rim=1.0))
    rail = TIMBER_X
    m.box("rail", (3, 3, 3), (4, 6, 29), Paint("hinoki", 2, "grain", axis="z", noise=0))
    m.box("rail", (28, 3, 3), (29, 6, 29), Paint("hinoki", 2, "grain", axis="z", noise=0))
    m.box("foot_board", (4, 3, 1.75), (28, 6.5, 2.75), Paint("hinoki", 2, noise=0, decal=vj("hinoki", 2)))
    m.box("foot_cap", (3.75, 6.5, 1.5), (28.25, 7, 3), rail)
    m.box("head_board", (4, 3, 29.25), (28, 16, 30.25), Paint("hinoki", 2, noise=0, decal=vj("hinoki", 2)))
    m.box("head_cap", (3.75, 16, 29), (28.25, 16.75, 30.5), rail)
    # the canopy frame on top of the posts
    m.box("canopy_rail", (4, 29, 1.75), (28, 30, 2.75), rail)
    m.box("canopy_rail", (4, 29, 29.25), (28, 30, 30.25), rail)
    m.box("canopy_rail", (2.75, 29, 3), (3.75, 30, 29), Paint("hinoki", 2, "grain", axis="z", noise=0))
    m.box("canopy_rail", (28.25, 29, 3), (29.25, 30, 29), Paint("hinoki", 2, "grain", axis="z", noise=0))
    m.group("bedding")

    def ticking(c):
        return ("feather", 2) if c.i[0] % 3 else ("ice", 3)
    m.box("mattress", (4, 6, 3), (28, 9, 29), flat("feather", 2, rim=0.8, decal=ticking))

    def quilted(c):
        u, v = uv(c)
        if c.face == "up":
            if (u + v) % 4 == 0 or (u - v) % 4 == 0:
                return ("sakura", 3)                       # the quilting stitched in diamonds
            return ("sakura", 2.4)
        if c.p[1] < 6.5:
            return ("feather", 3)                          # a white scalloped hem
        return ("sakura", 2.2 if u % 4 else 2.8)
    cover = Paint("sakura", 2, noise=0, rim=0.8, decal=quilted)
    m.box("coverlet", (3.75, 9, 2.75), (28.25, 9.75, 21), cover)
    m.box("coverlet_side", (3.75, 6, 2.75), (4, 9, 21), cover)
    m.box("coverlet_side", (28, 6, 2.75), (28.25, 9, 21), cover)
    m.box("coverlet_front", (4, 5.75, 2.75), (28, 9, 3), cover)
    m.box("sheet_fold", (3.625, 9, 20.5), (28.375, 10.25, 22.5), Paint("feather", 3, noise=0, rim=1.0,
          decal=lambda c: ("sakura", 3) if c.face in ("north", "up") and c.p[2] < 21 else None))
    m.box("sheet", (4, 9, 22.5), (28, 9.5, 29), flat("feather", 2))
    for (x0, x1) in ((16.75, 27), (5, 15.25)):
        m.box("pillow", (x0, 9.5, 23.5), (x1, 11.75, 28.5), Paint("feather", 3, noise=0, rim=1.2,
              decal=lambda c, x0=x0, x1=x1: ("ice", 3) if c.face in ("north", "up") and min(c.p[0] - x0, x1 - c.p[0]) < 0.5 else None))
        m.box("pillow_puff", (x0 + 0.5, 11.75, 24), (x1 - 0.5, 12.25, 28), flat("feather", 3, rim=1.0))

    def leafy(c):
        u, v = uv(c)
        return ("musk", 2.2) if (u + 2 * v) % 5 == 0 else ("musk", 3)
    m.box("cushion", (12.5, 9.5, 21.5), (19.5, 14.5, 23), Paint("musk", 3, noise=0, rim=1.2, decal=leafy))
    m.box("throw", (6, 9.75, 4.5), (26, 10.25, 9.5), Paint("ice", 2, noise=0, rim=0.8,
          decal=lambda c: ("ice", 1.4) if uv(c)[0] % 2 == 0 and c.face == "up" else None))
    m.box("throw_flap", (6, 6.5, 4.25), (26, 10.25, 4.5), Paint("ice", 2, noise=0,
          decal=lambda c: CLEAR if c.p[1] < 7 and c.i[0] % 2 else ("ice", 1.4) if c.i[0] % 2 == 0 else None))
    m.group("net")
    sheer = Paint("feather", 3, noise=0, light=False, decal=net())
    m.box("net_roof", (2.5, 30, 1.5), (29.5, 30.25, 30.5), Paint("feather", 3, noise=0, light=False, decal=net(roof=True)))

    def valance(c):
        u, v = uv(c)
        y = c.p[1]
        if y - 26.5 < 1.2 * abs(math.sin(math.pi * u / 4)):
            return CLEAR                                   # the scalloped hem
        if y > 29.25 or y - 26.5 < 1.2 * abs(math.sin(math.pi * u / 4)) + 0.75:
            return ("feather", 3)                          # the binding and the hem
        return ("feather", 2.4 if u % 2 else 3)
    val = Paint("feather", 3, noise=0, light=False, decal=valance)
    m.box("valance", (2.25, 26, 1.25), (29.75, 30, 1.5), val)
    m.box("valance", (2.25, 26, 30.5), (29.75, 30, 30.75), val)
    m.box("valance", (2.25, 26, 1.5), (2.5, 30, 30.5), val)
    m.box("valance", (29.5, 26, 1.5), (29.75, 30, 30.5), val)
    m.box("net_back", (4.5, 16.75, 30.5), (27.5, 26, 30.75), sheer)
    # the net gathered at each post: a bunch from the canopy, tied with a pink ribbon, flaring to a hem
    gather = Paint("feather", 3, noise=0, light=False,
                   decal=lambda c: ("feather", 2.2) if uv(c)[0] % 2 else ("feather", 3))
    ribbon = flat("sakura", 2, rim=1.0)
    for (x, z) in posts:
        cx, cz = x + 0.75, z + 0.75
        for (y0, y1, r) in ((23, 26.5, 1.25), (16.5, 23, 1.0), (15.5, 16.5, 0.875), (9, 15.5, 1.0), (5, 9, 1.25)):
            m.box("net_gather", (cx - r, y0, cz - r), (cx + r, y1, cz + r), gather)
        m.box("ribbon", (cx - 1.125, 15.25, cz - 1.125), (cx + 1.125, 16.75, cz + 1.125), ribbon)
    return display(m, (2, 2, 2), 0)


# ================================================================================================
# 등나무 펜던트 조명 1x1 (천장에)
# ================================================================================================

def rattan_pendant():
    """등나무 펜던트 조명 1x1: a bell of woven rattan (light and dark strands crossing on the diagonal) about 11 px
    wide, hung on a thin cream cord from a round white ceiling rose. The bottom is open: inside it glows warm and the
    bulb hangs just below the wrapped rim. Drawn hanging from the top of its cell (see the module doc)."""
    m = BModel("rattan_pendant", floor=None, planes=(("y>", 16),))
    white = Paint("feather", 3, noise=0, rim=1.0)
    m.group("rose")
    m.box("rose", (6.5, 15.5, 6.5), (9.5, 16, 9.5), white)
    m.box("rose_boss", (7.25, 15, 7.25), (8.75, 15.5, 8.75), white)
    m.box("cord", (7.75, 12, 7.75), (8.25, 15, 8.25), flat("cream", 3))
    m.group("shade")

    def twill(c):
        """Rattan woven in rounds: each round of strands one pixel tall, over and under the upright spokes (a
        diagonal run of light where the strands cross over); on the top, rounds about the cord."""
        x, y, z = c.p
        u, v = uv(c)
        if c.face == "up":
            r = max(abs(x - 8), abs(z - 8))
            return ("straw", 3.6 if int(r) % 2 else 2.6)
        if u % 3 == 0:
            return ("straw", 2.2)                          # an upright spoke
        if (u + v) % 3 == 1:
            return ("straw", 4)                            # a strand passing over, catching the light
        return ("straw", 3.2 if v % 2 else 2.8)
    shade = Paint("straw", 3, noise=0, rim=0, ao=0.4, decal=twill)
    glow_in = Paint("glow_amber", 3, glow=True, light=False, noise=0,
                    decal=lambda c: ("lamp", 4) if math.hypot(c.p[0] - 8, c.p[2] - 8) < 2.6 else
                    ("lamp", 3) if math.hypot(c.p[0] - 8, c.p[2] - 8) < 4.2 else ("glow_amber", 3))
    def tier(name, w, lo, hi, paint, faces=None):
        """One slab of the bell: a square w wide with its corners cut (a cross of two boxes; the narrow one a
        little shorter so their faces never lie on each other), so the shade reads round and smooth."""
        h = w / 2
        k = h - (1 if w < 7 else 1.5 if w < 10 else 2)
        m.box(name, (8 - h, lo, 8 - k), (8 + h, hi, 8 + k), paint, faces=faces)
        m.box(name, (8 - k, lo + 0.0625, 8 - h), (8 + k, hi - 0.0625, 8 + h), paint, faces=faces)
    m.box("cap", (7.25, 11.25, 7.25), (8.75, 12, 8.75), flat("straw", 2))
    tier("shade", 4, 10.5, 11.25, shade)
    tier("shade", 6.5, 9.5, 10.5, shade)
    tier("shade", 8.5, 8.25, 9.5, shade)
    tier("shade", 10, 6.5, 8.25, shade)
    tier("rim", 11, 5.25, 6.5, Paint("straw", 2, noise=0, rim=0.6,
         decal=lambda c: ("straw", 3.6) if c.face == "up" else ("straw", 2) if sum(uv(c)) % 3 == 0 else ("straw", 3.2)),
         faces={"down": glow_in})                          # the rim, bound round and round with cane
    m.box("socket", (7.5, 4.5, 7.5), (8.5, 5.25, 8.5), flat("feather", 2))
    cyl(m, "bulb", (8, 8), 3, 2.5, 4.5, Paint("lamp", 4, glow=True, light=False, noise=0))
    m.box("bulb_tip", (7.5, 2, 7.5), (8.5, 2.5, 8.5), Paint("lamp", 4, glow=True, light=False, noise=0))
    return display(m, (1, 1, 1), 0)


# ================================================================================================
# 대나무 책장 1x1, 높이 2
# ================================================================================================

def bamboo_shelf():
    """대나무 책장 1x1, 높이 2: an open shelf of dried bamboo: four culm posts with their nodes, slatted shelves on
    rails, crossbars behind; a seagrass basket and a stack of books below, pastel books and a white jug of
    frangipani, a little fern and a shell, a pothos on top trailing down the front."""
    m = BModel("bamboo_shelf")
    m.group("frame")
    def nodes(c):
        """The culm's nodes: a dark ring with a pale swelling just above it, every 7 px (not where rails join)."""
        if c.face in ("up", "down"):
            return None
        k = c.i[1] % 7
        if k == 4:
            return ("wood", 1.5)
        if k == 5:
            return ("straw", 4)
        if k == 3:
            return ("straw", 2)
        return None
    culm = Paint("straw", 3, "bamboo", axis="y", node=50, noise=0, decal=nodes)
    cut = flat("straw", 1)
    for (x, z) in ((1.5, 3.5), (13, 3.5), (1.5, 11), (13, 11)):
        m.box("post", (x, 0, z), (x + 1.5, 31, z + 1.5), culm, faces={"up": cut})
    rod = Paint("straw", 3, "bamboo", axis="long", node=5, noise=0,
                decal=lambda c: ("wood", 1.5) if c.face in ("north", "south", "up") and c.i[0] in (5, 10) else None)
    slats = Paint("straw", 3, "planks", axis="x", width=2, noise=0)
    for y in (1.5, 9.5, 17.5, 25):
        m.box("shelf", (3, y, 4), (13, y + 0.75, 12), slats)
        m.box("rail", (3, y - 0.75, 3.75), (13, y, 4.75), rod)
        m.box("rail", (3, y - 0.75, 11.25), (13, y, 12.25), rod)
        m.box("rail", (1.75, y - 0.75, 5), (2.75, y, 11), rod)
        m.box("rail", (13.25, y - 0.75, 5), (14.25, y, 11), rod)
    m.box("top_rail", (3, 30, 3.75), (13, 30.75, 4.75), rod)
    m.box("top_rail", (3, 30, 11.25), (13, 30.75, 12.25), rod)
    m.box("top_rail", (1.75, 30, 5), (2.75, 30.75, 11), rod)
    m.box("top_rail", (13.25, 30, 5), (14.25, 30.75, 11), rod)
    for y in (6, 14, 21.5):
        m.box("back_bar", (3, y, 11.5), (13, y + 0.75, 12.25), rod)
    m.group("things")
    # the bottom shelf: a seagrass basket and a stack of books lying flat
    cyl(m, "basket", (9.5, 7.5), 6, 2.25, 6.5, Paint("burlap", 2, noise=0, decal=weave("burlap", 2)), faces={"up": flat("burlap", 0)})
    ring(m, "basket_rim", (9.5, 7.5), 6, 4, 6.5, 7, flat("burlap", 1, rim=1.0))
    for k, (ramp, x0, x1) in enumerate((("musk", 3.25, 6.5), ("feather", 3.5, 6.25), ("sakura", 3.25, 6.75))):
        m.box("book", (x0, 2.25 + k, 5), (x1, 3.25 + k, 10), Paint(ramp, 2, noise=0, rim=1.0,
              decal=lambda c: ("paper", 2) if c.face in ("east", "south") else None))
    # the second: books standing, a white jug of frangipani
    books = [("ice", 3, 6.5), ("sakura", 2, 6), ("musk", 3, 6.75), ("cream", 2, 5.5), ("denim", 3, 6.25),
             ("bean", 2, 6.5)]
    x = 12.75
    for (ramp, st, h) in books:
        w = 1
        m.box("book", (x - w, 10.25, 5.5), (x, 10.25 + h, 10.5), Paint(ramp, st, noise=0, rim=0.8,
              decal=lambda c, h=h: ("gold", 2) if c.face == "north" and abs(c.p[1] - (10.25 + h - 1.25)) < 0.3 else None))
        x -= w
    m.box("jug", (3.5, 10.25, 6.5), (5.75, 13.75, 8.75), Paint("feather", 3, noise=0, rim=1.0))
    m.box("stem", (4.5, 13.75, 7.5), (4.75, 15, 7.75), flat("leaf", 2))
    for (fx, fy, fz) in ((4.25, 15, 7.25), (3.5, 14.5, 7.75), (5.25, 14.75, 7)):
        m.box("frangipani", (fx - 0.5, fy, fz - 0.5), (fx + 0.5, fy + 0.5, fz + 0.5), flat("feather", 3,
              decal=lambda c: ("corn", 3) if c.face == "up" and abs(c.p[0] - round(c.p[0] - 0.5) - 0.5) < 0.3 else None))
    m.box("leaf", (5, 14.25, 8), (6, 14.5, 9), flat("leaf_dark", 2))
    # the third: a little fern in a white pot, a shell, a framed photo
    cyl(m, "pot", (10.5, 8), 3, 18.25, 20.25, Paint("feather", 3, noise=0, rim=1.0))
    fern = Paint("leaf", 3, noise=0, decal=lambda c: ("leaf", 2) if (c.i[0] + c.i[1] + c.i[2]) % 2 else None)
    for (x0, y0, z0, x1, y1, z1) in ((9.5, 20.25, 7, 11.5, 22.75, 9), (8.25, 20.5, 7.5, 9.5, 21.75, 8.5),
                                     (11.5, 20.5, 7.5, 12.75, 21.5, 8.5), (10, 22.75, 7.5, 11, 23.5, 8.5),
                                     (10, 20.5, 5.75, 11, 21.5, 7)):
        m.box("fern", (x0, y0, z0), (x1, y1, z1), fern)
    m.box("photo", (4, 18.25, 9.5), (7, 22.25, 10), flat("hinoki", 3, decal=lambda c: (
        ("ice", 3) if c.p[1] > 20.5 else ("water", 2) if c.p[1] > 19.5 else ("bean", 3))
        if c.face == "north" and 4.5 < c.p[0] < 6.5 and 18.75 < c.p[1] < 21.75 else None))
    m.box("shell", (4.25, 18.25, 5.5), (6.25, 19.25, 7), Paint("salmon", 3, noise=0, rim=1.2,
          decal=lambda c: ("feather", 3) if c.i[0] % 2 == 0 else None))
    # the top shelf: a pothos in a pot, its vines trailing down the front
    cyl(m, "pot", (8, 8), 4, 25.75, 28.5, Paint("musk", 3, noise=0, rim=1.0))
    m.box("soil", (6.5, 28.25, 6.5), (9.5, 28.5, 9.5), flat("soil", 1))
    pothos = Paint("sprout", 3, noise=0, rim=1.2, decal=lambda c: ("cabbage", 3) if h3(c.i[0], c.i[1], c.i[2], 5) < 0.3 else None)
    for (x0, y0, z0, x1, y1, z1) in ((6.25, 28.5, 6.5, 9.75, 30, 9.5), (7, 30, 7, 9, 30.75, 9)):
        m.box("pothos", (x0, y0, z0), (x1, y1, z1), pothos)
    vine = flat("leaf", 1)
    for (vx, y_lo, side) in ((10.25, 18.5, 1), (5.75, 21.5, -1)):
        m.box("vine", (vx - 0.25, y_lo, 3.25), (vx + 0.25, 28.5, 3.75), vine)
        m.box("vine", (vx - 0.25, 28.25, 3.75), (vx + 0.25, 28.75, 6.5), vine)
        for k, y in enumerate(range(int(y_lo), 28, 2)):
            dx = 0.25 if k % 2 else -1.25
            m.box("vine_leaf", (vx + dx, y, 3), (vx + dx + 1, y + 1, 3.5), pothos)
    return display(m, (1, 2, 1), 0)


# ================================================================================================
# 라탄 암체어 (피콕 체어) 1x1, 높이 2
# ================================================================================================

def _fan_hw(y):
    """Half width of the peacock chair's fan back at height y."""
    if y > 22:
        return math.sqrt(max(0.0, 64 - (y - 22) ** 2))
    return min(8.0, 5.0 + (y - 8) * 0.3)


def rattan_armchair():
    """라탄 암체어 1x1, 높이 2: a rattan peacock chair: a tall round fan back of openwork (spokes from the seat,
    rings and loops between them, see-through) edged with a rolled rim, rolled arms, a round woven seat on an
    hourglass base, a soft mint seat cushion with a leaf print and a pink cushion against the back. Sit in it."""
    m = BModel("rattan_armchair")
    m.group("base")
    woven = Paint("straw", 3, noise=0, decal=weave())
    ring(m, "foot_ring", (8, 8), 11, 8, 0, 1, CANE)
    for (d, y0, y1) in ((9, 1, 2), (7, 2, 3), (6, 3, 4.5), (7, 4.5, 5.5), (9, 5.5, 6.25)):
        cyl(m, "base", (8, 8), d, y0, y1, woven)
    cyl(m, "seat", (8, 8), 12, 6.25, 7.5, Paint("straw", 3, noise=0, decal=lambda c: ("straw", 2.4 if uv(c)[0] % 2 else 3.4)))
    m.group("cushion")

    def palm(c):
        u, v = uv(c)
        if c.face == "up" and (u % 4, v % 4) in ((1, 1), (2, 1), (1, 2), (3, 3)):
            return ("musk", 3) if (u // 4 + v // 4) % 2 else None    # a scatter of little leaves
        return None
    cyl(m, "seat_cushion", (8, 7.5), 11, 7.5, 9, Paint("musk", 4, noise=0, rim=1.0, decal=lambda c: ("musk", 3) if c.face in SIDE_FACES and c.p[1] > 8.5 else palm(c)))
    m.box("back_cushion", (4.5, 9, 10.25), (11.5, 14.5, 11.75), Paint("sakura", 3, noise=0, rim=1.2,
          decal=lambda c: ("feather", 3) if c.face == "north" and min(abs(c.p[0] - 4.75), abs(c.p[0] - 11.25),
                                                                       abs(c.p[1] - 9.25), abs(c.p[1] - 14.25)) < 0.3 else None))
    m.group("back")
    OX, OY = 8, 8.5

    def fan(c):
        x, y = c.p[0], c.p[1]
        dx, dy = x - OX, y - OY
        r = math.hypot(dx, dy)
        a = math.atan2(dx, dy)                             # 0 straight up
        if r < 5:
            return ("straw", 3.8 if (c.i[0] + c.i[1]) % 2 else 3.2)  # tight weave over the seat
        if 9 <= r < 10 or 15 <= r < 16:
            return ("straw", 4)                            # rings of rolled cane
        step = math.pi / (10 if r < 9 else 14 if r < 15 else 20)    # more spokes further out
        k = round(a / step)
        if abs(a - k * step) * r < 0.7:
            return ("straw", 3.4)                          # the spokes fanning out
        return CLEAR
    def inside(x, y):
        return abs(x + 0.5 - 8) < round(_fan_hw(y + 0.5) * 2) / 2
    # the rolled rim round the fan: 1 px cells along its outline (in runs along each row); the openwork is one
    # plane behind it, cut to the fan's shape
    rim = set()
    for y in range(8, 31):
        for x in range(0, 16):
            if inside(x, y) and any(not inside(xx, yy) for (xx, yy) in ((x - 1, y), (x + 1, y), (x, y + 1))):
                rim.add((x, y))

    def openwork(c):
        cell = (math.floor(c.p[0] - 0.01 * c.n[0]), math.floor(c.p[1] - 0.01 * c.n[1]))
        if not inside(*cell) or cell in rim:
            return CLEAR
        return fan(c)
    m.box("fan", (0.25, 8.25, 12), (15.75, 30.75, 12.5), Paint("straw", 3, noise=0, light=False, decal=openwork))
    for y in range(8, 31):
        xs = sorted(x for (x, yy) in rim if yy == y)
        while xs:
            x0 = x1 = xs.pop(0)
            while xs and xs[0] == x1 + 1:
                x1 = xs.pop(0)
            m.box("fan_rim", (x0, y, 11.75), (x1 + 1, y + 1, 12.75), CANE)
    m.group("arms")
    for (x0, x1) in ((1.25, 3), (13, 14.75)):
        m.box("arm", (x0, 10.5, 3.5), (x1, 12, 11.5), CANE)
        m.box("arm_scroll", (x0 - 0.125, 7.5, 2.75), (x1 + 0.125, 12.25, 4.25), CANE)
        m.box("arm_side", (x0 + 0.5, 7.5, 4.25), (x1 - 0.5, 10.5, 11.5), woven)
    return display(m, (1, 2, 1), 0)


# ================================================================================================
# 원목 식탁 2x1
# ================================================================================================

def timber_table():
    """원목 식탁 2x1: a light silky oak dining table on four turned legs with an apron, a linen runner down the
    middle, a white bowl of mangoes with a pineapple standing in it, a glass carafe of water with a tumbler, and a
    little vase of frangipani."""
    m = BModel("timber_table")
    m.group("table")
    m.box("top", (1, 12, 2), (31, 13.25, 14), Paint("hinoki", 2, "planks", axis="x", width=3, noise=0))
    leg = Paint("hinoki", 2, "grain", axis="y", noise=0)
    turn = Paint("hinoki", 3, noise=0, rim=1.0)
    for x in (2.5, 27.5):
        for z in (3, 11):
            m.box("leg_block", (x, 9, z), (x + 2, 12, z + 2), leg)
            m.box("leg", (x + 0.25, 5.25, z + 0.25), (x + 1.75, 9, z + 1.75), leg)
            m.box("leg_ring", (x, 4.5, z), (x + 2, 5.25, z + 2), turn)
            m.box("leg", (x + 0.375, 1, z + 0.375), (x + 1.625, 4.5, z + 1.625), leg)
            m.box("leg_foot", (x + 0.125, 0, z + 0.125), (x + 1.875, 1, z + 1.875), turn)
    m.box("apron", (4.5, 9.5, 3.25), (27.5, 12, 3.75), TIMBER_X)
    m.box("apron", (4.5, 9.5, 12.25), (27.5, 12, 12.75), TIMBER_X)
    m.box("apron", (3, 9.5, 5), (3.5, 12, 11), Paint("hinoki", 2, "grain", axis="z", noise=0))
    m.box("apron", (28.5, 9.5, 5), (29, 12, 11), Paint("hinoki", 2, "grain", axis="z", noise=0))
    m.group("runner")
    linen = Paint("cream", 3, "weave", noise=0, decal=lambda c: ("musk", 3) if abs(c.p[0] - 6.5) < 0.4 or abs(c.p[0] - 25.5) < 0.4 else None)
    m.box("runner", (5, 13.25, 5.5), (27, 13.5, 10.5), linen)
    m.group("fruit")
    cyl(m, "bowl", (16, 8), 6, 13.5, 14.25, Paint("feather", 3, noise=0, rim=0.8))
    cyl(m, "bowl", (16, 8), 8, 14.25, 15.25, Paint("feather", 3, noise=0, rim=1.0))
    for (x, z, ramp) in ((13.25, 6.625, "salmon"), (13.75, 9.375, "topaz"), (18.25, 9.375, "corn"), (18.5, 6.375, "salmon")):
        mp = Paint(ramp, 3, noise=0, rim=1.2, decal=lambda c: ("sprout", 3) if c.face == "up" and h3(c.i[0], 0, c.i[2], 3) < 0.35 else None)
        m.box("mango", (x - 1, 15.25, z - 0.75), (x + 1, 16, z + 0.75), mp)               # a plump oval:
        m.box("mango", (x - 0.75, 15, z - 0.5), (x + 0.75, 16.25, z + 0.5), mp)           # rounder in the middle

    def pine(c):
        u, v = uv(c)
        if (u + v) % 2 == 0:
            return ("onion", 2)                            # the scales' dark eyes
        return ("corn", 2.4 if (u - v) % 4 == 1 else 1.8)
    m.box("pineapple", (14.75, 15, 6.75), (17.25, 19, 9.25), Paint("corn", 2, noise=0, rim=0.8, decal=pine))
    crown = flat("leaf_dark", 2, rim=1.2)
    m.box("crown", (15.25, 19, 7.25), (16.75, 20.25, 8.75), crown)
    m.box("crown", (15.75, 20.25, 7.75), (16.25, 23, 8.25), flat("leaf_dark", 3))
    for (ax, ang) in (("z", 22.5), ("z", -22.5), ("x", 22.5), ("x", -22.5)):
        m.box("crown_leaf", (15.75, 19.5, 7.75), (16.25, 22.5, 8.25), flat("leaf_dark", 2),
              rotation=(ax, ang, (16, 19.5, 8)))
    m.group("carafe")
    glass = Paint("glass", 3, noise=0, rim=1.3, decal=lambda c: ("water", 3) if c.p[1] < 16.25 and c.face in SIDE_FACES else None)
    cyl(m, "carafe", (25, 8), 4, 13.5, 16.75, glass)
    cyl(m, "carafe_shoulder", (25, 8), 2, 16.75, 18.75, Paint("glass", 3, noise=0, rim=1.0))
    m.box("carafe_lip", (24.25, 18.75, 7.25), (25.75, 19.25, 8.75), Paint("glass", 3, noise=0, rim=1.2))
    cyl(m, "tumbler", (21.5, 10), 2, 13.5, 15.25, glass)
    m.group("vase")
    cyl(m, "vase", (7.5, 8), 2, 13.5, 16, Paint("ice", 3, noise=0, rim=1.0))
    m.box("stem", (7.375, 16, 7.875), (7.625, 17.25, 8.125), flat("leaf", 2))
    for (fx, fy, fz) in ((7.5, 17.25, 8), (6.5, 16.75, 8.25), (8.5, 16.5, 7.5)):
        m.box("frangipani", (fx - 0.625, fy, fz - 0.625), (fx + 0.625, fy + 0.5, fz + 0.625), flat("feather", 3,
              decal=lambda c, fx=fx, fz=fz: ("corn", 3) if c.face == "up" and math.hypot(c.p[0] - fx, c.p[2] - fz) < 0.4 else None))
    return display(m, (2, 1, 1), 0)


# ================================================================================================
# 데이베드 2x1
# ================================================================================================

def daybed():
    """데이베드 2x1: a cane daybed: a frame of rolled rattan poles with wrapped joints, cane webbing in the back
    and the ends (see-through) and a skirt of loops along the front, a white mattress with a pale blue ticking stripe,
    a bolster at each end, three cushions against the back (a palm print, pale blue, pink) and a folded mint throw.
    Two can sit on it."""
    m = BModel("daybed")
    m.group("frame")
    wrap = Paint("straw", 2, noise=0, decal=lambda c: ("straw", 1.4) if (c.i[0] + c.i[1] + c.i[2]) % 2 else None)
    for x in (1, 29.5):
        for z in (1.5, 13):
            m.box("leg", (x, 0, z), (x + 1.5, 4, z + 1.5), CANE)
    for (x0, x1) in ((1, 2.5), (29.5, 31)):
        m.box("end_post", (x0, 4, 1.5), (x1, 12.5, 3), CANE)
        m.box("back_post", (x0, 4, 13), (x1, 17, 14.5), CANE)
        m.box("arm_rail", (x0, 11.5, 3), (x1, 12.75, 13), CANE)
        m.box("wrap", (x0 - 0.125, 11, 1.375), (x1 + 0.125, 12.875, 3.125), wrap)
        m.box("wrap", (x0 - 0.125, 3.25, 1.375), (x1 + 0.125, 4.75, 3.125), wrap)
        m.box("wrap", (x0 - 0.125, 3.25, 12.875), (x1 + 0.125, 4.75, 14.625), wrap)
        m.box("end_cane", (x0 + 0.5, 5, 3), (x1 - 0.5, 11.5, 13), Paint("straw", 3, noise=0, light=False, decal=webbing(period=2)))
    m.box("front_rail", (2.5, 3.5, 1.5), (29.5, 5, 3), CANE)
    m.box("back_rail", (2.5, 3.5, 13), (29.5, 5, 14.5), CANE)
    m.box("side_rail", (1, 3.5, 3), (2.5, 5, 13), CANE)
    m.box("side_rail", (29.5, 3.5, 3), (31, 5, 13), CANE)
    m.box("top_rail", (2.5, 15.5, 13), (29.5, 17, 14.5), CANE)
    m.box("mid_post", (15.25, 5, 13.25), (16.75, 15.5, 14.25), CANE)
    m.box("back_cane", (2.5, 5, 13.5), (29.5, 15.5, 14), Paint("straw", 3, noise=0, light=False, decal=webbing(period=2)))

    def loops(c):
        x, y = c.p[0], c.p[1]
        if y > 3.25:
            return ("straw", 3)
        k = math.floor((x - 2.5) / 3)
        d = math.hypot((x - 2.5) - 3 * k - 1.5, y - 2)
        if d < 0.75:
            return CLEAR                                   # a row of little loops
        if d < 1.6:
            return ("straw", 3.4 if y > 2 else 2.6)
        return CLEAR if y < 1.25 else ("straw", 2.6)
    m.box("skirt", (2.5, 0.5, 2), (29.5, 3.5, 2.25), Paint("straw", 3, noise=0, light=False, decal=loops))
    m.group("mattress")

    def ticking(c):
        u, v = uv(c)
        a = c.i[0]
        if c.face in ("east", "west"):
            a = c.i[2]
        return ("ice", 3) if a % 4 == 0 else None
    m.box("mattress", (2.5, 5, 3), (29.5, 8.25, 13), Paint("feather", 2, noise=0, rim=0.8, decal=ticking))
    m.box("piping", (2.625, 8, 2.75), (29.375, 8.5, 3.25), flat("ice", 2))
    for x in (5, 27):
        cyl(m, "bolster", (x, 10.25), 4, 3.25, 12.5, Paint("sakura", 3, noise=0, rim=0.8,
            decal=lambda c, x=x: ("feather", 3) if c.face == "north" and math.hypot(c.p[0] - x, c.p[1] - 10.25) < 0.7 else
            ("sakura", 2.4) if c.face == "up" and c.i[2] % 3 == 0 else None), axis="z")
    m.group("cushions")

    def palm_print(c):
        u, v = uv(c)
        if (u - v) % 4 == 0 and v % 3 != 1:
            return ("leaf", 3)
        return ("feather", 3)
    for (x0, x1, p) in ((20.5, 26, Paint("feather", 3, noise=0, rim=1.2, decal=palm_print)),
                        (13.25, 18.75, Paint("ice", 3, noise=0, rim=1.2)),
                        (6, 11.5, Paint("sakura", 3, noise=0, rim=1.2))):
        m.box("cushion", (x0, 8.25, 11), (x1, 14.5, 12.75), p)
        m.box("cushion_puff", (x0 + 0.5, 8.75, 10.5), (x1 - 0.5, 14, 11), p)
    m.box("throw", (19, 8.25, 3.75), (25, 9.25, 8.5), Paint("musk", 4, noise=0, rim=1.0,
          decal=lambda c: ("musk", 3) if c.i[2] % 2 == 0 and c.face == "up" else None))
    m.box("throw_flap", (19, 5.5, 2.25), (25, 9.25, 2.75), Paint("musk", 4, noise=0,
          decal=lambda c: ("musk", 3) if c.i[0] % 2 == 0 else None))
    return display(m, (2, 1, 1), 0)


# ================================================================================================
# 열대 잎 무늬 러그 2x2
# ================================================================================================

LEAVES = [   # (x, z of the stalk, angle (radians, 0 = towards +x), length, half width, ramp, step)
    (3.5, 5.5, 0.62, 18, 4.5, "leaf", 3),
    (28.5, 7, 2.45, 16, 4.0, "musk", 2),
    (28.5, 26.5, 3.75, 18, 4.5, "leaf", 3),
    (3.5, 25.5, 5.5, 15, 4.0, "musk", 2),
    (12, 17.5, 0.15, 9, 2.75, "sprout", 3),
    (20, 14, 3.3, 9, 2.75, "sprout", 3),
]
FLOWERS = [(16, 7.5), (16, 24.5), (8.5, 15.5), (24, 17.5)]


def rug_top(c):
    x, z = c.p[0], c.p[2]
    e = min(x - 2, 30 - x, z - 3, 29 - z)
    if e < 1:
        return ("musk", 2)                                 # the border
    if e < 1.75:
        return ("cream", 3)
    if e < 2.25:
        return ("sakura", 2)
    for (fx, fz) in FLOWERS:                               # frangipani: five white petals round a yellow eye
        d = math.hypot(x - fx, z - fz)
        if d < 0.6:
            return ("corn", 3)
        if d < 1.7:
            a = math.atan2(z - fz, x - fx)
            if math.cos(5 * a) > -0.3:
                return ("feather", 3)
    got = None
    for (sx, sz, ang, L, W, ramp, st) in LEAVES:
        dx, dz = x - sx, z - sz
        s = dx * math.cos(ang) + dz * math.sin(ang)
        t = -dx * math.sin(ang) + dz * math.cos(ang)
        if not (0 < s < L):
            continue
        t -= 1.5 * (s / L) ** 2                            # the leaf curves a little towards its tip
        if s < 3:
            if abs(t) < 0.5:
                got = (ramp, st - 1)                       # the stalk
            continue
        u = (s - 3) / (L - 3)
        env = W * math.sin(math.pi * min(1.0, u * 0.9 + 0.08)) ** 0.7
        if abs(t) > env:
            continue
        vein = (s - abs(t) * 0.9) % 2.6
        if abs(t) > env * 0.5 and vein < 0.7 and int((s - abs(t) * 0.9) / 2.6) % 2 == 0:
            continue                                       # a tear in the leaf between two veins
        if abs(t) < 0.5:
            got = (ramp, st + 0.6)                         # the midrib, pale
        elif vein < 0.6:
            got = (ramp, st - 0.9)                         # the veins
        else:
            got = (ramp, st if t > 0 else st - 0.5)        # the two halves, one lit and one in shade
    return got or ("cream", 3)


def palm_leaf_rug():
    """열대 잎 무늬 러그 2x2: a flat-woven cotton rug, cream, printed with big torn banana and palm leaves in
    tropical greens and a few white frangipani, a green border with a pink line, a fringe at each end. Walk over it."""
    m = BModel("palm_leaf_rug")
    m.group("rug")
    m.box("rug", (2, 0, 3), (30, 0.25, 29), Paint("cream", 3, "weave", noise=0, light=False,
          decal=lambda c: rug_top(c) if c.face == "up" else ("musk", 2)))

    def fringe(c):
        return ("cream", 3) if c.i[0] % 2 == 0 else CLEAR
    for (z0, z1) in ((2, 3), (29, 30)):
        m.box("fringe", (2.5, 0, z0), (29.5, 0.125, z1), Paint("cream", 3, noise=0, light=False, decal=fringe))
    return display(m, (2, 1, 2), 0)


# ================================================================================================
# 스탠드 선풍기 1x1, 높이 2
# ================================================================================================

def pedestal_fan():
    """스탠드 선풍기 1x1, 높이 2: a white pedestal fan: a round weighted base with four soft-touch buttons, a white
    stem with a chrome extension, the motor and a round cage (a domed centre with a mint badge, rings and spokes,
    see-through) round three still pale aqua blades. No maker's name."""
    m = BModel("pedestal_fan")
    WHITE = Paint("car_white", 2, noise=0.02)
    CHROME = Paint("blade", 2, "metal", noise=0)
    CX, CY = 8, 23
    m.group("base")
    cyl(m, "base", (8, 8), 11, 0, 1, WHITE)
    cyl(m, "base_dome", (8, 8), 8, 1, 1.75, WHITE)
    cyl(m, "base_cap", (8, 8), 4, 1.75, 2.25, CHROME)
    for k, ramp in enumerate(("musk", "ice", "sakura")):
        x = 9.25 - k * 1.25
        m.box("button", (x - 0.5, 1, 3), (x + 0.5, 1.5, 4.25), flat(ramp, 3, rim=1.0))
    m.group("stem")
    cyl(m, "stem", (8, 8), 2, 2.25, 11, WHITE)
    m.box("collar", (6.75, 10.5, 6.75), (9.25, 11.75, 9.25), WHITE)
    m.box("extension", (7.5, 11.75, 7.5), (8.5, 18, 8.5), CHROME)
    m.group("motor")
    m.box("yoke", (6.75, 18, 8), (9.25, 18.75, 10), WHITE)                  # the fork holding the motor
    m.box("yoke_arm", (6.25, 18, 8.25), (6.75, 21.5, 9.75), WHITE)
    m.box("yoke_arm", (9.25, 18, 8.25), (9.75, 21.5, 9.75), WHITE)
    cyl(m, "tilt_knob", (21, 9), 2.5, 9.75, 10.75, flat("car_white", 3, rim=1.0), axis="x")   # the tilt joint
    cyl(m, "tilt_knob", (21, 9), 2.5, 5.25, 6.25, flat("car_white", 3, rim=1.0), axis="x")
    cyl(m, "motor", (CX, CY), 6, 7.25, 11, WHITE, axis="z")
    cyl(m, "motor_back", (CX, CY), 4, 11, 12.5, WHITE, axis="z")
    m.box("motor_neck", (7.25, 19.25, 8.5), (8.75, 20.5, 9.5), WHITE)
    m.box("switch", (7.5, 26, 9), (8.5, 26.75, 10), flat("musk", 3, rim=1.0))
    m.box("shaft", (7.5, 22.5, 6), (8.5, 23.5, 7.25), CHROME)            # the motor's shaft (the blades turn on it)
    # the blades and their hub are a separate spinning part: pedestal_fan_blades (PARTS), centred at (8, 23, 5.5)
    m.group("cage")
    wire = ("blade", 1)

    def grille(part):
        def decal(c):
            if c.face not in ("north", "south"):
                return CLEAR
            dx, dy = c.p[0] - CX, c.p[1] - CY
            r = math.hypot(dx, dy)
            if part == "badge":
                if r < 1.6:
                    return ("musk", 3) if r < 1 else ("car_white", 3)
                return CLEAR
            if part == "front":
                if abs(r - 3.7) < 0.5:
                    return wire                            # a ring round the badge
                if 1.5 <= r < 6 and (0 <= dx < 1 or 0 <= dy < 1):
                    return wire                            # four spokes out to the rim
                return CLEAR
            if 5.6 <= r < 6.5:
                return wire
            if 1.2 <= r < 6 and abs(abs(dx) - abs(dy)) < 0.5:
                return wire                                # the back's spokes
            return CLEAR
        return decal
    GR = lambda part: Paint("car_white", 3, noise=0, light=False, decal=grille(part))
    m.box("grille_badge", (CX - 2, CY - 2, 3.25), (CX + 2, CY + 2, 3.75), GR("badge"))
    m.box("grille_front", (CX - 6.5, CY - 6.5, 3.75), (CX + 6.5, CY + 6.5, 4.25), GR("front"))
    m.box("grille_back", (CX - 6.5, CY - 6.5, 6.75), (CX + 6.5, CY + 6.5, 7.25), GR("back"))
    rim = {}
    for i in range(0, 16):
        for j in range(15, 31):
            if 5.6 <= math.hypot(i + 0.5 - CX, j + 0.5 - CY) < 6.5:
                rim[(i, j, 5)] = "rim"
    voxels(m, "rim", rim, lambda _l: Paint("blade", 2, noise=0, rim=0.4))
    return display(m, (1, 2, 1), 0)


# ================================================================================================
# 몬스테라 화분 1x1, 높이 2
# ================================================================================================

def leaf_decal(origin, along, across, L, W, seed=0):
    """Decal of a monstera leaf on a thin plane (in the plane's own, unturned coordinates): origin = the stem's
    point, along / across = unit vectors in the plane (x, y, z), L its length, W its half width. Heart-shaped,
    split from the edge towards the midrib, a row of holes either side of it."""
    def decal(c):
        p = [c.p[q] - origin[q] for q in range(3)]
        s = sum(p[q] * along[q] for q in range(3)) / L
        t = sum(p[q] * across[q] for q in range(3)) / W
        if not (0 <= s <= 1):
            return CLEAR
        env = math.sqrt(max(0.0, 1 - (2 * s - 1.05) ** 2)) * (0.92 + 0.15 * (1 - s))
        if abs(t) > env or (s < 0.12 and abs(t) < 0.22):
            return CLEAR
        if abs(t) < 0.1:
            return ("sprout", 3)                           # the midrib
        # splits: from the edge in, slanting towards the tip
        q = (s * 4.5 + abs(t) * 0.9 + seed * 0.37) % 1
        if abs(t) > 0.55 and q < 0.14 and s > 0.15:
            return CLEAR
        if 0.28 < abs(t) < 0.45 and 0.55 < q < 0.75 and 0.25 < s < 0.8:
            return CLEAR                                   # the holes near the midrib
        return ("leaf_dark", 2.6 if (t > 0) == (seed % 2 == 0) else 2.1)
    return decal


def monstera_pot():
    """몬스테라 화분 1x1, 높이 2: a monstera in a seagrass belly basket with rope handles: big glossy split leaves
    on long stems, some held up and facing out, some splayed to the sides, a young rolled leaf in the middle."""
    m = BModel("monstera_pot")
    m.group("basket")
    seagrass = Paint("burlap", 3, noise=0, grad=0, rim=0.4, ao=0.5, decal=lambda c: (
        ("burlap", 2.4) if c.i[1] % 2 == 0 and uv(c)[0] % 3 == 0 else ("burlap", 3.3 if c.i[1] % 2 else 2.8)))
    for (d, y0, y1) in ((9, 0, 1), (10, 1, 2), (11, 2, 7), (10, 7, 8)):
        cyl(m, "basket", (8, 8), d, y0, y1, seagrass)
    ring(m, "basket_rim", (8, 8), 10, 8, 8, 9, flat("burlap", 2, rim=1.0))
    m.box("soil", (4.5, 7.75, 4.5), (11.5, 8.5, 11.5), flat("soil", 1))
    for x0 in (2, 13.5):
        m.box("handle", (x0, 6.5, 7.25), (x0 + 0.5, 8.5, 8.75), flat("burlap", 1, rim=1.0))
    m.group("stems")
    stem = flat("leaf", 2)
    # leaves: (name, plane box from..to, decal origin, along, across, L, W, rotation, stem box)
    def upright(sx, sy, sz, L, W, rot, seed):
        """A leaf held up on its stem, its face towards -z before it is turned."""
        return ((sx - W, sy, sz), (sx + W, sy + L, sz + 0.25), (sx, sy, sz), (0, 1, 0), (1, 0, 0), L, W, rot, seed)

    def lying(sx, sy, sz, dz, L, W, rot, seed):
        """A leaf held out flat over the basket's rim (towards dz = -1 the front, +1 the back) before it is turned."""
        z0, z1 = (sz - L, sz) if dz < 0 else (sz, sz + L)
        return ((sx - W, sy, z0), (sx + W, sy + 0.25, z1), (sx, sy, sz), (0, 0, dz), (-dz, 0, 0), L, W, rot, seed)
    leaves = [
        upright(8, 17, 5.5, 10, 4.0, ("x", -22.5, (8, 17, 5.5)), 0),             # the front one, leaning back
        upright(8, 18, 10.5, 9.5, 3.75, ("x", 22.5, (8, 18, 10.5)), 1),          # the back one
        upright(10.5, 13.5, 8, 8.5, 3.5, ("y", 22.5, (10.5, 13.5, 8)), 2),       # turned to the left
        upright(5.5, 13.5, 8, 8.5, 3.5, ("y", -22.5, (5.5, 13.5, 8)), 3),        # turned to the right
        lying(8, 11.75, 6.5, -1, 6.5, 3.25, ("x", 45, (8, 11.75, 6.5)), 4),       # drooping over the front
        lying(8, 11.75, 9.5, 1, 6.5, 3.25, ("x", -45, (8, 11.75, 9.5)), 5),       # and over the back
    ]
    stems = [
        ((7.75, 8.5, 6.5), (8.25, 17.5, 7)), ((7.75, 8.5, 9), (8.25, 18.5, 9.5)),
        ((10.25, 8.5, 7.5), (10.75, 13.75, 8)), ((5.25, 8.5, 7.5), (5.75, 13.75, 8)),
        ((8.25, 8.5, 6.5), (8.75, 12, 7)), ((7.25, 8.5, 9), (7.75, 12, 9.5)),
    ]
    for (frm, to) in stems:
        m.box("stem", frm, to, stem)
    m.group("leaves")
    for (frm, to, o, al, ac, L, W, rot, seed) in leaves:
        m.box("leaf", frm, to, Paint("leaf_dark", 2, noise=0, light=False, decal=leaf_decal(o, al, ac, L, W, seed)),
              rotation=rot, shade=False)
    # a young leaf, still rolled, standing in the middle
    m.box("young_leaf", (7.5, 8.5, 7.5), (8.5, 13, 8.5), flat("sprout", 2, rim=1.0))
    m.box("young_tip", (7.75, 13, 7.75), (8.25, 14.25, 8.25), flat("sprout", 3))
    return display(m, (1, 2, 1), 0)


# ================================================================================================
# 스탠드 선풍기의 날개 (돌아가는 부품)
# ================================================================================================

FAN_BLADES_AT = (8, 23, 5.5)       # where the part's centre (8, 8, 8) goes in pedestal_fan's model (its yml `position`)


def pedestal_fan_blades():
    """The pedestal fan's three celadon blades on a chrome hub, a separate part that spins about z (front-back)
    inside the cage: centred on (8, 8, 8) with the shaft along z through it (the plugin turns it about that
    point). Not furniture by itself: in PARTS, not PIECES."""
    m = BModel("pedestal_fan_blades", floor=None)

    def blades(c):
        dx, dy = c.p[0] - 8, c.p[1] - 8
        r = math.hypot(dx, dy)
        if c.face not in ("north", "south") or r > 5.4:
            return CLEAR
        a = math.atan2(dy, dx) + 0.3
        s = (a % (2 * math.pi / 3)) / (2 * math.pi / 3)    # 0..1 round each blade's sector
        w = 0.72 * min(1.0, 0.45 + r / 6)                  # wider towards the tip
        if s < w and r > 0.8:
            return ("celadon", 3 if s < w * 0.35 else 2)
        return CLEAR
    m.box("blades", (2.5, 2.5, 7.75), (13.5, 13.5, 8.25), Paint("glass", 2, noise=0, light=False, decal=blades))
    m.box("hub", (7.25, 7.25, 7), (8.75, 8.75, 9.5), Paint("blade", 2, "metal", noise=0))
    m.display = presets.furniture()
    return m


# ================================================================================================
# Registry
# ================================================================================================

PIECES = {
    # id: (builder, cells as (w, h, d) blocks, floor)
    "vj_dresser": (vj_dresser, (1, 2, 1), 0),
    "canopy_bed": (canopy_bed, (2, 2, 2), 0),
    "rattan_pendant": (rattan_pendant, (1, 1, 1), 0),
    "bamboo_shelf": (bamboo_shelf, (1, 2, 1), 0),
    "rattan_armchair": (rattan_armchair, (1, 2, 1), 0),
    "timber_table": (timber_table, (2, 1, 1), 0),
    "daybed": (daybed, (2, 1, 1), 0),
    "palm_leaf_rug": (palm_leaf_rug, (2, 1, 2), 0),
    "pedestal_fan": (pedestal_fan, (1, 2, 1), 0),
    "monstera_pot": (monstera_pot, (1, 2, 1), 0),
}

# spinning parts of the pieces (their own models, placed and turned by the plugin: the yml's furniture.parts);
# not furniture by themselves, so not in PIECES (the furniture list and its tests)
PARTS = {
    # name: (builder, the piece it belongs to, where its centre (8, 8, 8) goes in the piece's model)
    "pedestal_fan_blades": (pedestal_fan_blades, "pedestal_fan", FAN_BLADES_AT),
}

ALL = {k: v[0] for k, v in PIECES.items()}
SIZES = {k: v[1] for k, v in PIECES.items()}

# the real thing each piece stands for, roughly (1 block ~ 1 m, a player 1.8 m)
REAL = {
    "vj_dresser": "폭 85 cm, 높이 1.95 m", "canopy_bed": "퀸 침대 1.5 × 2 m, 모기장 틀 높이 1.9 m",
    "rattan_pendant": "갓 지름 75 cm", "bamboo_shelf": "폭 85 cm, 높이 1.9 m", "rattan_armchair": "등받이 높이 1.85 m",
    "timber_table": "1.9 × 0.75 m, 높이 80 cm", "daybed": "1.9 × 0.85 m", "palm_leaf_rug": "1.75 × 1.6 m",
    "pedestal_fan": "날개 지름 70 cm, 높이 1.8 m", "monstera_pot": "바구니 지름 70 cm, 키 1.6 m",
}
