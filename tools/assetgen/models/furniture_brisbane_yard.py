"""
Brisbane furniture, 뒷마당 (content/stsv/items/furniture_brisbane_yard.yml): ten pieces of the backyard behind a
Queenslander, built as baked models (stsv_assets/bake.py) with the same conventions as models/furniture_retro_yard.py
(16 px a block, front = north (z 0), anchor cell x 0..16 / z 0..16, y 0 its floor; model +x is the viewer's LEFT;
every piece centred in its cells; collision from the model: a cell gets a barrier when the model fills 30% of it,
in voxels of 1/4 block, a voxel counting when the model touches it at all).
Brand names are only in the item names (Hills Hoist, Weber, Esky): no logo or lettering is drawn on any piece.

Every piece is drawn once, measured (its bounds, turned parts included) and drawn again shifted so that it sits in
the middle of its cells (`centred`). Pieces three blocks tall (the Hills Hoist, the frangipani) are drawn from y 0
and moved down a block (dy -16; the item moves them back up with translation [0, 1, 0]).

Lights and barriers: the kettle grill's charcoal glows (light 6); the grill is not solid (walk past it like the
dalgona stand), so its light cell has no barrier. The seats (the Esky, the picnic benches, the lounger, the plastic
chair) are in cells without a barrier: the benches are low and thin, the others are not solid.

PIECES: id -> (builder, cells as (w, h, d) for the previews, floor offset)
"""

import math

from economy_machines import display
from models.furniture_japanese import STONE, STONE_LIGHT, flat, flicker
from stsv_assets.bake import BModel, Paint, cyl, h3, ring

# ================================================================================================
# Paints
# ================================================================================================

TIMBER = Paint("hinoki", 2, "grain", axis="long")                 # light treated pine
TIMBER_DARK = Paint("hinoki", 1, "grain", axis="long")
GALV = Paint("steel", 4, "metal", noise=0.04)                     # galvanised steel: pale, a little mottled
GALV_DARK = Paint("steel", 3, "metal", noise=0.03)
WHITE = Paint("porcelain", 3, noise=0.01)                         # white paint, white plastic
SIDE_FACES = ("north", "south", "east", "west")


def glow(ramp, step, decal=None, frames=None, frametime=3):
    """A lit surface (embers): no shading, its own colours."""
    return Paint(ramp, step, glow=True, light=False, noise=0, decal=decal, frames=frames, frametime=frametime)


def _turned(lo, hi, rot):
    """The eight corners of a box (model coords), turned by its rotation."""
    pts = [(x, y, z) for x in (lo[0], hi[0]) for y in (lo[1], hi[1]) for z in (lo[2], hi[2])]
    if not rot:
        return pts
    axis, deg, o = rot
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    out = []
    for (x, y, z) in pts:
        x, y, z = x - o[0], y - o[1], z - o[2]
        if axis == "x":
            y, z = y * c - z * s, y * s + z * c
        elif axis == "y":
            x, z = x * c + z * s, -x * s + z * c
        else:
            x, y = x * c - y * s, x * s + y * c
        out.append((x + o[0], y + o[1], z + o[2]))
    return out


def centred(name, draw, cells_x, cells_z, dy=0, **kw):
    """Draws the piece, measures its bounds and draws it again moved into the middle of its cells
    (cells_x / cells_z: the first and last cell along x / z)."""
    m = BModel(name, shift=(0, dy, 0), **kw)
    draw(m)
    lo, hi = [1e9, 1e9], [-1e9, -1e9]
    for e in m.elements:
        for p in _turned(e["from"], e["to"], e["rotation"]):
            for k, a in ((0, 0), (1, 2)):
                lo[k], hi[k] = min(lo[k], p[a]), max(hi[k], p[a])
    want = ((cells_x[0] + cells_x[1] + 1) * 8, (cells_z[0] + cells_z[1] + 1) * 8)
    dx = want[0] - (lo[0] + hi[0]) / 2
    dz = want[1] - (lo[1] + hi[1]) / 2
    m = BModel(name, shift=(dx, dy, dz), **kw)
    draw(m)
    return m


def peg(m, x, y, z, along="x"):
    """A plastic clothes peg on a line at (x, y, z), pastel."""
    col = ("sakura", "ice", "petal_yellow")[int(h3(int(x * 3), int(y), int(z * 3), 7) * 3)]
    if along == "x":
        m.box("peg", (x - 0.25, y - 1, z - 0.6), (x + 0.25, y + 0.5, z + 0.6), flat(col, 2, rim=1.2))
    else:
        m.box("peg", (x - 0.6, y - 1, z - 0.25), (x + 0.6, y + 0.5, z + 0.25), flat(col, 2, rim=1.2))


# ================================================================================================
# Hills Hoist 3x3, 높이 3: the rotary clothesline
# ================================================================================================

def hills_hoist():
    """Hills Hoist (3 blocks, 3 x 3 wide): a galvanised mast in a little concrete footing with its winding gearbox
    and crank, the head on top and four arms rising from it along the diagonals (stepped, turned 45 degrees about
    y), each held by a thin strut from lower on the mast; four squares of grey line strung across the arms, each
    higher than the one inside it. On the lines, with pastel pegs: a white sheet, a striped beach towel, a pink
    shirt, board shorts, a yellow singlet, a little blue shirt and a pair of socks; a blue plastic laundry basket
    at the foot of the mast."""
    def h_at(r):
        return round((37.5 + r * 0.21) * 4) / 4     # the arms' height r px out along the diagonal (on the 1/4 px grid)

    def draw(m):
        m.group("mast")
        cyl(m, "footing", (8, 8), 6, 0, 1, STONE_LIGHT)
        m.box("mast", (7, 1, 7), (9, 38, 9), GALV(axis="y"))
        m.box("sleeve", (6.75, 1, 6.75), (9.25, 5, 9.25), GALV_DARK)
        # the winding gearbox and its crank handle, out at the front
        m.box("gearbox", (6.5, 13, 6), (9.5, 17, 10), Paint("steel", 3, "metal", rim=1.2))
        m.box("crank", (7.75, 14.5, 3.5), (8.25, 15.5, 6), flat("steel", 2))
        m.box("crank", (7.75, 11.5, 3.5), (8.25, 14.5, 4), flat("steel", 2))
        m.box("crank_grip", (7.5, 11, 2.25), (8.5, 12.5, 3.5), flat("rubber", 2))
        m.group("head")
        cyl(m, "head", (8, 8), 4, 36, 39.5, Paint("steel", 3, "metal", rim=1.2))
        cyl(m, "cap", (8, 8), 3, 39.5, 40.5, GALV)
        m.group("arms")
        arm = Paint("steel", 4, "metal", noise=0.02, rim=1.2)
        def diag(name, r0, r1, y0, y1, half, paint):
            """A piece of arm from r0 to r1 px out along each of the four diagonals (turned about its own middle)."""
            rm, ln = (r0 + r1) / 2, r1 - r0
            for (dx, dz) in ((1, -1), (1, 1), (-1, 1), (-1, -1)):
                cx, cz = 8 + rm * dx / math.sqrt(2), 8 + rm * dz / math.sqrt(2)
                ang = 45 if dx * dz < 0 else -45
                m.box(name, (cx - ln / 2, y0, cz - half), (cx + ln / 2, y1, cz + half), paint,
                      rotation=("y", ang, (cx, (y0 + y1) / 2, cz)))
        r = 1.5
        while r < 31:
            r1 = min(r + 4, 31)
            y = h_at((r + r1) / 2)
            diag("arm", r - 0.3, r1 + 0.3, y - 0.5, y + 0.75, 0.5, arm)
            r = r1
        # the struts: from the mast at y 27 up to each arm 12 px out, in 1 px steps
        for k in range(11):
            rr = 1 + k * 1.1
            diag("strut", rr, rr + 1.3, 27.5 + k, 28.5 + k, 0.25, flat("steel", 3))
        m.box("strut_collar", (6.75, 26.5, 6.75), (9.25, 28, 9.25), GALV_DARK)
        m.group("lines")
        cord = flat("steel", 5)
        lines = {}
        for s in (7, 12, 17, 21):
            h = h_at(s * math.sqrt(2))
            lines[s] = h
            m.box("line", (8 - s, h - 0.5, 8 - s - 0.25), (8 + s, h, 8 - s + 0.25), cord)
            m.box("line", (8 - s, h - 0.5, 8 + s - 0.25), (8 + s, h, 8 + s + 0.25), cord)
            m.box("line", (8 - s - 0.25, h - 0.5, 8 - s + 0.25), (8 - s + 0.25, h, 8 + s - 0.25), cord)
            m.box("line", (8 + s - 0.25, h - 0.5, 8 - s + 0.25), (8 + s + 0.25, h, 8 + s - 0.25), cord)

        m.group("washing")
        # the white sheet on the outer line at the front, folded over it, a faint blue stripe near its hem
        h, z = lines[21], 8 - 21
        def sheet(c):
            if c.face in ("north", "south") and c.i[1] == int(h - 13):
                return ("ice", 3)
            return None
        m.box("sheet", (-11, h - 15, z - 0.5), (5, h - 0.25, z), Paint("porcelain", 4, "weave", decal=sheet, rim=0.4))
        m.box("sheet", (-11, h - 6, z), (5, h - 0.25, z + 0.5), Paint("porcelain", 3, "weave"))
        for x in (-10, -2, 4):
            peg(m, x, h, z)
        # a pink shirt next to it
        x0 = 9
        shirt = Paint("sakura", 2, "weave", rim=0.5)
        m.box("shirt", (x0, h - 10, z - 0.25), (x0 + 7, h - 0.5, z + 0.25), shirt)
        m.box("sleeve", (x0 - 2, h - 4, z - 0.25), (x0, h - 0.5, z + 0.25), shirt)
        m.box("sleeve", (x0 + 7, h - 4, z - 0.25), (x0 + 9, h - 0.5, z + 0.25), shirt)
        m.box("collar", (x0 + 2.5, h - 1, z - 0.35), (x0 + 4.5, h - 0.5, z + 0.35), flat("porcelain", 4))
        peg(m, x0 + 0.5, h, z)
        peg(m, x0 + 6.5, h, z)
        # the striped beach towel on the middle line at the front
        h, z = lines[17], 8 - 17

        def towel(c):
            band = int(math.floor((c.p[1] - (h - 13)) / 2)) % 4
            return [("ice", 3), ("petal_yellow", 2), ("salmon", 3), ("porcelain", 4)][band]
        m.box("towel", (14, h - 13, z - 0.25), (22, h - 0.5, z + 0.25), Paint("ice", 3, "weave", decal=towel, rim=0.4))
        peg(m, 15, h, z)
        peg(m, 21, h, z)
        # board shorts on the outer line at the viewer's left (+x)
        h, x = lines[21], 8 + 21
        shorts = Paint("water", 3, "weave", decal=lambda c: ("petal_yellow", 2) if c.i[2] % 4 == 0 else None, rim=0.5)
        m.box("shorts", (x - 0.25, h - 4, -3), (x + 0.25, h - 0.5, 5), shorts)
        m.box("shorts_leg", (x - 0.25, h - 9, -3), (x + 0.25, h - 4, 0.5), shorts)
        m.box("shorts_leg", (x - 0.25, h - 9, 1.5), (x + 0.25, h - 4, 5), shorts)
        peg(m, x, h, -2.5, along="z")
        peg(m, x, h, 4.5, along="z")
        # a yellow singlet on the inner line at the viewer's right (-x)
        h, x = lines[12], 8 - 12
        singlet = Paint("petal_yellow", 2, "weave", rim=0.5)
        m.box("singlet", (x - 0.25, h - 8, 4), (x + 0.25, h - 3, 10), singlet)
        m.box("strap", (x - 0.25, h - 3, 4), (x + 0.25, h - 0.5, 5.5), singlet)
        m.box("strap", (x - 0.25, h - 3, 8.5), (x + 0.25, h - 0.5, 10), singlet)
        peg(m, x, h, 4.75, along="z")
        peg(m, x, h, 9.25, along="z")
        # a little blue shirt and a pair of socks on the outer line at the back
        h, z = lines[21], 8 + 21
        kid = Paint("ice", 2, "weave", rim=0.5)
        m.box("kid_shirt", (-2, h - 6, z - 0.25), (3, h - 0.5, z + 0.25), kid)
        m.box("kid_sleeve", (-3.5, h - 3, z - 0.25), (-2, h - 0.5, z + 0.25), kid)
        m.box("kid_sleeve", (3, h - 3, z - 0.25), (4.5, h - 0.5, z + 0.25), kid)
        peg(m, -1.5, h, z)
        peg(m, 2.5, h, z)
        for x in (12, 15):
            sock = Paint("porcelain", 4, "weave", decal=lambda c: ("salmon", 3) if c.p[1] > h - 2 else None)
            m.box("sock", (x, h - 4.5, z - 0.25), (x + 1.25, h - 0.5, z + 0.25), sock)
            m.box("sock_foot", (x - 1, h - 4.5, z - 0.2), (x, h - 3.25, z + 0.2), sock)
            peg(m, x + 0.6, h, z)
        m.group("basket")
        # the laundry basket at the mast's foot, its sides a grid of holes, a towel heaped in it
        def holes(c):
            if c.face in SIDE_FACES and 1 <= c.i[1] <= 2:
                u = c.i[0] if c.face in ("north", "south") else c.i[2]
                return ("water", 2) if u % 2 == 0 else None
            return None
        m.box("basket", (10.5, 0, 10.5), (15.5, 3.5, 15.5), Paint("water", 4, noise=0, rim=0.8, decal=holes))
        m.box("basket_rim", (10.25, 3.5, 10.25), (15.75, 4, 15.75), Paint("ice", 2, noise=0, rim=1.2))
        m.box("wash", (11, 4, 11), (15, 4.75, 15), Paint("porcelain", 3, "weave"))
        m.box("wash", (11.5, 4.75, 11.5), (14, 5.5, 14), Paint("sakura", 2, "weave"))

    m = centred("hills_hoist", draw, (-1, 1), (-1, 1), dy=-16)
    return display(m, (3, 2.95, 3), -16)


# ================================================================================================
# Weber 둥근 바비큐 그릴 1x1
# ================================================================================================

def kettle_bbq():
    """Weber kettle grill: a round black enamel bowl on three legs (two with little wheels), an aluminium ash
    catcher and a triangle rack between them, the vents at the bottom; inside, the charcoal glowing (it breathes,
    animated) under the steel grate with four sausages and two onion rings on it; the domed lid hung open on the
    side by its hook (at the viewer's right), its handle out, a pair of tongs hooked on the bowl's rim."""
    def draw(m):
        m.group("legs")
        leg = Paint("steel", 4, "metal", noise=0.02, rim=1.2)
        feet = []
        for deg in (90, 210, 330):
            a = math.radians(deg)
            x, z = 8 + 4.3 * math.cos(a), 8 - 4.3 * math.sin(a)
            feet.append((x, z))
            m.box("leg", (x - 0.5, 0, z - 0.5), (x + 0.5, 7, z + 0.5), leg)
        # the two back legs ride on wheels
        for (x, z) in feet[1:]:
            cyl(m, "wheel", (1.25, z), 2.5, x - 1.25, x - 0.5, flat("rubber", 2), axis="x")
            cyl(m, "hub", (1.25, z), 1, x - 1.5, x - 1.25, flat("steel", 4), axis="x")
        cyl(m, "ash_catcher", (8, 8), 6, 2.5, 3, Paint("steel", 5, "metal", rim=1.2))
        ring(m, "ash_rim", (8, 8), 6, 5, 3, 3.5, Paint("steel", 5, "metal"))
        m.group("bowl")
        enamel = Paint("rubber", 2, "lacquer", noise=0.02, rim=1.4)

        def vents(c):
            if c.face in SIDE_FACES and c.p[1] < 9.5 and int(math.floor(math.atan2(c.p[2] - 8, c.p[0] - 8) * 3)) % 3 == 0:
                return ("steel", 4)                         # the vent dampers' little plates
            return None
        cyl(m, "bowl", (8, 8), 5, 5, 6, enamel(decal=vents))
        cyl(m, "bowl", (8, 8), 8, 6, 7, enamel(decal=vents))
        cyl(m, "bowl", (8, 8), 10, 7, 8.5, enamel(decal=vents))
        cyl(m, "bowl", (8, 8), 11, 8.5, 10.5, enamel)
        ring(m, "bowl", (8, 8), 12, 10, 10.5, 13, enamel)
        m.group("fire")

        def coals(c):
            r = h3(c.i[0], 0, c.i[2], 13)
            breath = flicker(c.frame, int(r * 12)) * 2
            if r < 0.3:
                return ("soot", 1)                          # a coal gone grey
            return ("fire", int(round(3 + breath + (1 if r > 0.8 else 0))))
        cyl(m, "coals", (8, 8), 9, 10.5, 11.25, glow("fire", 3, decal=coals, frames=12, frametime=4))
        m.group("grate")
        grate = flat("steel", 4, rim=0.6)
        for x in (4, 5.5, 7, 8.5, 10, 11.5):
            half = math.floor(math.sqrt(max(0.0, 4.9 ** 2 - (abs(x + 0.25 - 8) + 0.25) ** 2)) * 4) / 4
            m.box("grate_bar", (x, 12, 8 - half), (x + 0.5, 12.25, 8 + half), grate)
        m.group("food")
        snag = Paint("clay", 1, noise=0.03, rim=1.2, decal=lambda c: ("clay", 0) if c.i[2] % 3 == 0 and c.face == "up" else None)
        for (x, z) in ((4.5, 5.5), (6.5, 4.5), (9.5, 6.5)):
            m.box("sausage", (x, 12.25, z), (x + 1, 13.25, z + 4), snag)
        m.group("lid")
        # the lid hung open behind the bowl on its hook, its dome facing out (back), the handle across it
        lid = Paint("rubber", 2, "lacquer", noise=0.02, rim=1.4)
        m.box("lid_hook", (7.5, 12.5, 13.5), (8.5, 13.5, 14.75), flat("steel", 4))
        cyl(m, "lid", (8, 12), 12, 14.75, 15.75, lid, axis="z")
        cyl(m, "lid", (8, 12), 10, 15.75, 16.75, lid, axis="z")
        cyl(m, "lid", (8, 12), 7, 16.75, 17.5, lid, axis="z")
        cyl(m, "lid_vent", (8, 15), 2, 17.5, 17.75, flat("steel", 4), axis="z")
        m.box("lid_handle_post", (4.5, 11.5, 17.5), (5.5, 12.5, 18.5), flat("steel", 4))
        m.box("lid_handle_post", (10.5, 11.5, 17.5), (11.5, 12.5, 18.5), flat("steel", 4))
        m.box("lid_handle", (4, 11.25, 18.5), (12, 12.75, 19.5), Paint("rubber", 3, "lacquer", rim=1.2))
        cyl(m, "lid_inside", (8, 12), 10, 14.5, 14.75, flat("steel", 2), axis="z")
        m.group("tongs")
        m.box("tongs", (13.25, 7, 10.5), (13.75, 13, 11), flat("steel", 5))
        m.box("tongs", (13.75, 7, 11), (14.25, 13, 11.5), flat("steel", 5))
        m.box("tongs_hook", (12.25, 13, 10.5), (14.25, 13.5, 11.5), flat("steel", 5))

    m = centred("kettle_bbq", draw, (0, 0), (0, 0))
    return display(m, (1, 1, 1), 0)


# ================================================================================================
# Esky 아이스박스 1x1
# ================================================================================================

def esky():
    """Esky: the classic cool box, a blue body with rounded corners and ribbed ends, a white lid with a raised
    rim and two drink holders moulded in, the white grab handles at both ends, a white button latch at the front
    and a drain plug at the foot; a few scuffs."""
    def draw(m):
        m.group("body")

        def scuffs(c):
            if c.face in SIDE_FACES and c.p[1] < 1.5:
                return ("sapphire", 1)                      # grubby at the foot
            if c.face in ("east", "west") and c.i[2] % 2 == 0 and 1.5 <= c.p[1] <= 4.5:
                return ("sapphire", 2)                      # the ribbed ends
            if c.face in SIDE_FACES and c.i[1] == 5:
                return ("sapphire", 1)                      # the groove under the lid
            return None
        blue = Paint("sapphire", 2, noise=0.01, rim=1.2, decal=scuffs)
        m.box("body", (2, 0.5, 4), (14, 6.5, 12), blue)
        m.box("body_corner", (1.75, 0.5, 4.5), (2, 6.5, 11.5), blue)
        m.box("body_corner", (14, 0.5, 4.5), (14.25, 6.5, 11.5), blue)
        m.box("foot", (2.5, 0, 4.5), (13.5, 0.5, 11.5), flat("porcelain", 2))
        m.box("plug", (12, 0.75, 3.75), (13, 1.75, 4), flat("porcelain", 3))
        m.group("lid")
        lid = Paint("porcelain", 3, noise=0.01, rim=1.3)
        m.box("lid", (1.5, 6.5, 3.5), (14.5, 7.5, 12.5), lid)
        m.box("lid_top", (2, 7.5, 4), (14, 8, 12), lid)
        for x in (3.5, 11):
            cyl(m, "cup_holder", (x + 0.75, 10.5), 2, 7.75, 8.01, flat("porcelain", 1))
        m.box("latch", (7, 5, 3.25), (9, 7.25, 4), Paint("porcelain", 4, rim=1.2))
        m.group("handles")
        hd = Paint("porcelain", 3, rim=1.2)
        for (bar, arm) in (((0.75, 1.25), (1.25, 1.75)), ((14.75, 15.25), (14.25, 14.75))):
            m.box("handle", (bar[0], 4.5, 6), (bar[1], 5.25, 10), hd)
            m.box("handle_arm", (arm[0], 4.5, 6), (arm[1], 5.25, 6.5), hd)
            m.box("handle_arm", (arm[0], 4.5, 9.5), (arm[1], 5.25, 10), hd)

    m = centred("esky", draw, (0, 0), (0, 0))
    return display(m, (1, 1, 1), 0)


# ================================================================================================
# 피크닉 테이블 2x3
# ================================================================================================

def picnic_table():
    """피크닉 테이블 (2 x 3 cells, the anchor in the middle row): a treated-pine picnic table, its top of five
    boards along the length on two cleats, the benches fixed to it on two long bearers at each end, the legs
    splayed in an A (turned 22.5 degrees); on it a plate of sausage sizzle in bread, a red sauce bottle, a jug of
    lemonade and two glasses."""
    def draw(m):
        m.group("frame")
        for x in (3, 27):
            m.box("bearer", (x, 5, -13), (x + 2, 6.5, 29), TIMBER_DARK)
            m.box("cleat", (x, 10.5, 0.5), (x + 2, 11.5, 15.5), TIMBER_DARK)
            for (ang, z0) in ((22.5, 7.0), (-22.5, 7.0)):
                m.box("leg", (x, -0.5, z0), (x + 2, 11, z0 + 2), TIMBER(axis="y"), rotation=("x", ang, (x + 1, 11, 8)))
        m.box("brace", (5, 7.5, 7), (27, 8.75, 9), TIMBER_DARK)
        m.group("top")
        boards = Paint("hinoki", 3, "planks", axis="x", width=3, joint=0.5, rim=1.2)
        m.box("top", (0.5, 11.5, 0.5), (31.5, 12.75, 15.5), boards)
        m.group("benches")
        bench = Paint("hinoki", 3, "planks", axis="x", width=3, joint=0.5, rim=1.2)
        m.box("bench", (0.5, 6.5, -13), (31.5, 7.5, -7), bench)
        m.box("bench", (0.5, 6.5, 23), (31.5, 7.5, 29), bench)
        m.group("food")
        cyl(m, "plate", (11, 6), 6, 12.75, 13.25, Paint("porcelain", 4, rim=1.2))
        bread = Paint("bean", 3, noise=0.04, rim=1.2)
        snag = flat("clay", 1, rim=1.2)
        for (x, z) in ((9, 4.5), (11.5, 5.5)):
            m.box("bread", (x, 13.25, z), (x + 2, 14.25, z + 4), bread)
            m.box("sausage", (x + 0.5, 14, z - 0.5), (x + 1.5, 14.75, z + 4.5), snag)
            m.box("sauce", (x + 0.5, 14.75, z + 0.5), (x + 1.5, 14.85, z + 3.5), flat("tomato", 2))
        # the sauce bottle: red, a white cap
        cyl(m, "sauce_bottle", (16.5, 9), 2, 12.75, 17, Paint("tomato", 2, "lacquer", rim=1.2))
        cyl(m, "sauce_cap", (16.5, 9), 1, 17, 18, flat("porcelain", 4))
        # the jug of lemonade and two glasses
        jug = Paint("petal_yellow", 2, noise=0, rim=1.2,
                    decal=lambda c: ("porcelain", 4) if c.p[1] > 18.5 else None)
        cyl(m, "jug", (22, 7), 4, 12.75, 19, jug)
        m.box("jug_handle", (24, 14, 6.5), (25, 18, 7.5), flat("porcelain", 4))
        m.box("jug_lip", (19.5, 18.5, 6.5), (20, 19.25, 7.5), flat("porcelain", 4))
        for (x, z) in ((19, 11.5), (25.5, 11)):
            cyl(m, "glass", (x, z), 2, 12.75, 15, Paint("petal_yellow", 2, noise=0, rim=1.2,
                                                       decal=lambda c: ("porcelain", 4) if c.p[1] > 14.25 else None))
            m.box("lemon", (x + 0.75, 14.5, z - 0.75), (x + 1.25, 15.5, z), flat("corn", 3))

    m = centred("picnic_table", draw, (0, 1), (-1, 1))
    return display(m, (2, 1, 3), 0)


# ================================================================================================
# 선베드와 파라솔 2x2, 높이 2
# ================================================================================================

def sun_lounger():
    """선베드와 파라솔 (2 x 2 cells, two high): a white plastic sun lounger along the front, its slatted bed
    under a striped aqua and white pad, the backrest at the viewer's left raised (turned 45 degrees), two little
    wheels at its head; a folded beach towel at its foot and a pair of thongs on the ground; behind it a beach
    umbrella on a round weighted base, its canopy of yellow and white panels shading the lounger."""
    def draw(m):
        m.group("lounger")
        frame = Paint("porcelain", 3, noise=0.01, rim=1.2)
        for x in (2, 13, 27):
            for z in (4, 11):
                m.box("leg", (x, 0, z), (x + 1, 4.5, z + 1), frame)
        for z in (2.5, 12.75):
            cyl(m, "wheel", (29.5, 1.5), 3, z, z + 0.75, flat("rubber", 3), axis="z")
        m.box("rail", (1, 4.5, 3.5), (25, 5.5, 4.5), frame)
        m.box("rail", (1, 4.5, 11.5), (25, 5.5, 12.5), frame)
        m.box("rail", (1, 4.5, 4.5), (2, 5.5, 11.5), frame)
        m.box("rail", (30, 4.5, 4.5), (31, 5.5, 11.5), frame)
        m.box("rail", (25, 4.5, 3.5), (31, 5.5, 4.5), frame)
        m.box("rail", (25, 4.5, 11.5), (31, 5.5, 12.5), frame)

        def stripes(c):
            u = c.p[2] if c.face in ("up", "east", "west") else c.p[2]
            return ("porcelain", 4) if int(math.floor(u / 2)) % 2 else None
        pad = Paint("ice", 3, "weave", rim=1.0, decal=stripes)
        m.box("pad", (1.5, 5.5, 4), (25, 6.5, 12), pad)
        # the backrest, raised from its hinge at x 25
        m.box("backrest", (25, 5.5, 4), (32, 6.5, 12), pad, rotation=("z", 45, (25, 5.5, 8)))
        m.box("backrest_frame", (25, 4.5, 3.5), (32, 5.5, 4.5), frame, rotation=("z", 45, (25, 5.5, 8)))
        m.box("backrest_frame", (25, 4.5, 11.5), (32, 5.5, 12.5), frame, rotation=("z", 45, (25, 5.5, 8)))
        m.box("prop", (27, 0.5, 7.5), (28, 6.5, 8.5), frame, rotation=("z", 22.5, (27.5, 0.5, 8)))
        m.group("towel")
        towel = Paint("sakura", 3, "weave", rim=0.6, decal=lambda c: ("porcelain", 4) if c.i[0] % 4 == 0 else None)
        m.box("towel", (3, 6.5, 4.5), (9, 7.5, 11.5), towel)
        m.box("towel", (3.5, 7.5, 5), (8.5, 8, 11), towel)
        m.group("thongs")
        for (x, z, col) in ((14, 0.5, "water"), (17, 1, "water")):
            m.box("thong", (x, 0, z), (x + 1.75, 0.5, z + 3.5), flat(col, 3, rim=1.0))
            m.box("thong_strap", (x + 0.5, 0.5, z + 0.75), (x + 1.25, 0.9, z + 1.25), flat("porcelain", 4))
        m.group("umbrella")
        cx, cz = 16, 20
        cyl(m, "base", (cx, cz), 7, 0, 1.5, Paint("porcelain", 2, rim=1.2))
        cyl(m, "base", (cx, cz), 4, 1.5, 2.5, Paint("porcelain", 2, rim=1.2))
        m.box("pole", (cx - 0.5, 2.5, cz - 0.5), (cx + 0.5, 28.5, cz + 0.5), Paint("hinoki", 3, "grain", axis="y"))
        m.box("pole_clamp", (cx - 0.75, 15, cz - 0.75), (cx + 0.75, 16.5, cz + 0.75), flat("steel", 4))

        def panels(c):
            a = math.atan2(c.p[2] - cz, c.p[0] - cx)
            if c.face == "down":
                return ("petal_yellow", 1) if int(math.floor((a + math.pi) / (math.pi / 4))) % 2 else ("porcelain", 2)
            return ("petal_yellow", 2) if int(math.floor((a + math.pi) / (math.pi / 4))) % 2 else ("porcelain", 4)
        canopy = Paint("petal_yellow", 2, noise=0, rim=1.0, decal=panels)
        cyl(m, "canopy", (cx, cz), 24, 24, 25, canopy)
        cyl(m, "canopy", (cx, cz), 20, 25, 26.25, canopy)
        cyl(m, "canopy", (cx, cz), 14, 26.25, 27.5, canopy)
        cyl(m, "canopy", (cx, cz), 7, 27.5, 28.5, canopy)
        cyl(m, "finial", (cx, cz), 2, 28.5, 30, flat("hinoki", 3))
        # the scalloped valance round the rim
        ring(m, "valance", (cx, cz), 24, 23, 23, 24, Paint("porcelain", 4, noise=0, decal=lambda c: ("petal_yellow", 2) if c.i[1] % 2 else None))

    m = centred("sun_lounger", draw, (0, 1), (0, 1))
    return display(m, (2, 2, 2), 0)


# ================================================================================================
# 서핑보드 거치대 2x1, 높이 2
# ================================================================================================

def board(m, name, cx, length, width, nose, z0, z1, base, stripe, rails, fins=3):
    """A surfboard standing on its tail at x = cx, its deck facing the front (north), from y 1.5 up `length` px:
    rows of boxes tapering to the nose (nose: 'round' a longboard, 'point' a shortboard), the tail rounded; base
    colour, a stripe colour and its rail colour."""
    y0 = 1.5
    hw_full = width / 2

    def hw_at(t):                       # t 0 = tail, 1 = nose
        if t < 0.12:
            return hw_full * (0.65 + 0.35 * t / 0.12)
        if t > 0.7:
            k = (t - 0.7) / 0.3
            return hw_full * (math.sqrt(max(0.0, 1 - k * k)) if nose == "round" else (1 - k) ** 0.8)
        return hw_full

    def deck(c):
        x, y = c.p[0], c.p[1]
        t = (y - y0) / length
        if c.face in ("east", "west"):
            return rails
        if c.face == "north":
            if abs(x - cx) < 0.75 and 0.15 < t < 0.9:
                return stripe                               # the stringer stripe
            if 0.55 < t < 0.62:
                return stripe
        return None
    paint = Paint(base[0], base[1], noise=0, rim=1.2, decal=deck)
    rows = int(length)
    prev = None
    start = 0
    for k in range(rows + 1):
        if k < rows:
            hw = math.floor(hw_at((k + 0.5) / rows) * 2 + 0.5) / 2
            hw = max(0.5, hw)
        else:
            hw = None
        if hw != prev:
            if prev is not None:
                m.box(name, (cx - prev, y0 + start, z0), (cx + prev, y0 + k, z1), paint)
            prev, start = hw, k
    # the fins on the back near the tail
    for (dx, h) in ((0, 3.5), (-2, 2.5), (2, 2.5))[:fins]:
        m.box(name + "_fin", (cx + dx - 0.25, y0 + 1, z1), (cx + dx + 0.25, y0 + 1 + h, z1 + 1.5), flat("rubber", 3))


def surfboard_rack():
    """서핑보드 거치대 (2 x 1 cells, two high): a treated-pine rack, a slotted base with dividers and a top rail
    padded with blue foam, three boards standing in it on their tails: a long aqua longboard with a white
    stringer, a coral shortboard with a yellow band and a white fish with blue rails; a block of wax on the base."""
    def draw(m):
        m.group("rack")
        m.box("base", (0.5, 0, 4), (31.5, 1.5, 13), TIMBER_DARK)
        for x in (0.5, 10.5, 21, 30.5):
            m.box("divider", (x, 1.5, 4), (x + 1, 5, 6), TIMBER)
            m.box("divider", (x, 1.5, 9.5), (x + 1, 5, 11), TIMBER)
        for x in (0.5, 30.5):
            m.box("post", (x, 1.5, 11), (x + 1, 24, 13), TIMBER(axis="y"))
        m.box("top_rail", (1.5, 22, 11.25), (30.5, 23.5, 12.75), TIMBER)
        m.box("foam", (1.5, 21.5, 10.5), (30.5, 23, 11), flat("water", 3))
        m.box("wax", (26.5, 1.5, 11.25), (28, 2.5, 12.5), flat("cream", 3))
        m.group("boards")
        board(m, "longboard", 26, 30, 8, "round", 7, 9, ("ice", 1), ("porcelain", 4), ("water", 3), fins=1)
        board(m, "shortboard", 16, 24, 7, "point", 7, 8.75, ("salmon", 3), ("petal_yellow", 2), ("porcelain", 4))
        board(m, "fish", 5.75, 21, 8, "round", 7, 8.75, ("porcelain", 4), ("water", 3), ("water", 3), fins=2)

    m = centred("surfboard_rack", draw, (0, 1), (0, 0))
    return display(m, (2, 2, 1), 0)


# ================================================================================================
# 흰 플라스틱 정원 의자 1x1
# ================================================================================================

def plastic_chair():
    """흰 플라스틱 정원 의자: the white moulded monobloc chair: four broad legs flaring at the foot, the seat with
    a rolled front edge, armrests sweeping down from the back, and the back tilted (22.5 degrees) with three
    horizontal slots across it under an arched top."""
    plastic = Paint("porcelain", 3, "lacquer", noise=0.01, rim=1.3)

    def draw(m):
        m.group("legs")
        # the legs flare out sideways to the floor (turned 22.5 degrees about z)
        for (x, z) in ((3, 3), (11.25, 3), (3, 11), (11.25, 11)):
            ang = 22.5 if x > 8 else -22.5
            m.box("leg", (x, -0.5, z), (x + 1.75, 6.5, z + 1.75), plastic, rotation=("z", ang, (x + 0.875, 6.5, z + 0.875)))
        m.group("seat")
        m.box("seat", (2.5, 6.5, 2.5), (13.5, 7.5, 13), plastic)
        m.box("seat_lip", (2.75, 5.75, 2.25), (13.25, 7.25, 2.75), plastic)
        m.group("arms")
        for x in (2, 12.75):
            m.box("arm", (x, 10.5, 3.5), (x + 1.25, 11.5, 12), plastic)
            m.box("arm_post", (x, 7.5, 3.5), (x + 1.25, 10.5, 4.5), plastic)
        m.group("back")
        rot = ("x", 22.5, (8, 7.5, 12.25))
        z0, z1 = 11.5, 13
        m.box("back_side", (2.5, 7.5, z0), (4, 14.5, z1), plastic, rotation=rot)
        m.box("back_side", (12, 7.5, z0), (13.5, 14.5, z1), plastic, rotation=rot)
        for y in (7.5, 10, 12.5):
            m.box("back_slat", (4, y, z0 + 0.25), (12, y + 1.5, z1 - 0.25), plastic, rotation=rot)
        m.box("back_top", (2.5, 14.5, z0), (13.5, 15.5, z1), plastic, rotation=rot)
        m.box("back_top", (4, 15.5, z0), (12, 16, z1), plastic, rotation=rot)

    m = centred("plastic_chair", draw, (0, 0), (0, 0))
    return display(m, (1, 1, 1), 0)


# ================================================================================================
# 골함석 빗물 탱크 1x1, 높이 2
# ================================================================================================

def rainwater_tank():
    """골함석 빗물 탱크 (two blocks): a round corrugated galvanised tank on a treated-pine stand, the corrugations
    in light and dark rings, its domed lid with the leaf strainer of the inlet and a rolled seam; at the foot a
    brass tap over a dripping drop, a short overflow pipe up the side, a water line of rust streaks and a green
    hose coiled on the stand."""
    def draw(m):
        m.group("stand")
        m.box("stand", (1, 0, 1), (15, 2.5, 15), Paint("hinoki", 2, "planks", axis="x", width=3, joint=0.5, rim=1.2))
        m.group("tank")

        def corrugated(c):
            if c.face in ("up", "down"):
                return None
            band = c.i[1] % 2
            streak = h3(c.i[0], 0, c.i[2], 77) < 0.06 and c.p[1] < 7 + h3(c.i[0], 1, c.i[2], 78) * 5
            if streak:
                return ("clay", 4 if band else 3)           # a faint rust streak
            return ("steel", 5 if band else 4)
        tank = Paint("steel", 4, noise=0.02, decal=corrugated, grad=0)
        cyl(m, "tank", (8, 8), 14, 2.5, 26, tank)
        cyl(m, "seam", (8, 8), 14.5, 26, 26.75, Paint("steel", 5, "metal", rim=1.3))
        cyl(m, "lid", (8, 8), 12, 26.75, 27.75, GALV)
        cyl(m, "lid", (8, 8), 8, 27.75, 28.5, GALV)
        cyl(m, "strainer", (8, 8), 5, 28.5, 29, Paint("steel", 2, decal=lambda c: ("steel", 1) if (c.i[0] + c.i[2]) % 2 else None))
        ring(m, "strainer_rim", (8, 8), 6, 5, 28.5, 29.25, flat("steel", 4))
        m.group("tap")
        m.box("tap_pipe", (7.5, 4, 0), (8.5, 5, 1.5), Paint("brass", 2, "metal"))
        m.box("tap", (7.25, 3, -0.5), (8.75, 5.25, 0.5), Paint("brass", 3, "metal", rim=1.3))
        m.box("tap_handle", (6.5, 5.25, -0.25), (9.5, 5.75, 0.25), flat("tomato", 2))
        m.box("drip", (7.75, 2, -0.25), (8.25, 2.5, 0.25), flat("water", 4))
        m.group("overflow")
        m.box("overflow", (15, 17, 7.5), (16, 25.5, 8.5), flat("porcelain", 3, rim=1.2))
        m.box("overflow_elbow", (15, 16, 7.5), (16.75, 17, 8.5), flat("porcelain", 3, rim=1.2))

    m = centred("rainwater_tank", draw, (0, 0), (0, 0))
    return display(m, (1, 2, 1), 0)


# ================================================================================================
# 기둥 위 마당 우편함 1x1, 높이 2
# ================================================================================================

def post_letterbox():
    """기둥 위 마당 우편함 (1.8 blocks): a letterbox made like a little Queenslander on a treated-pine post: white
    weatherboards, a pale green corrugated iron gable roof, a little lattice under the floor line, the slot at
    the front with a letter half posted, the house number (12) on a plate below; a clump of mondo grass at the
    foot of the post."""
    def draw(m):
        m.group("post")
        m.box("post", (6.5, 0, 6.5), (9.5, 18, 9.5), Paint("hinoki", 2, "grain", axis="y"))
        m.box("bracket", (5, 17, 6.25), (11, 18, 9.75), TIMBER_DARK)
        m.group("box")

        def boards(c):
            if c.face in SIDE_FACES and c.i[1] % 2 == 0:
                return ("porcelain", 2)                     # the shadow line under each weatherboard
            return None
        m.box("box", (3, 18.75, 3.5), (13, 25, 12.5), Paint("porcelain", 3, noise=0.01, rim=1.2, decal=boards))
        m.box("floor", (2.75, 18, 3.25), (13.25, 18.75, 12.75), flat("hinoki", 3, rim=1.2))
        # the gable front and back: stepped triangles
        for (y0, y1, hw) in ((25, 26, 4.5), (26, 27, 3.25), (27, 28, 2)):
            m.box("gable", (8 - hw, y0, 3.5), (8 + hw, y1, 12.5), Paint("porcelain", 3, noise=0.01, rim=1.0))
        m.group("roof")

        def corrugations(c):
            return ("sign_green", 4) if c.i[2] % 2 else None
        roof = Paint("celadon", 3, noise=0, rim=1.2, decal=corrugations)
        for (y0, x0, x1) in ((24.75, 1.75, 4.5), (25.75, 3, 5.75), (26.75, 4.25, 7), (27.75, 5.5, 8)):
            m.box("roof", (x0, y0, 2.75), (x1, y0 + 1, 13.25), roof)
            m.box("roof", (16 - x1, y0, 2.75), (16 - x0, y0 + 1, 13.25), roof)
        m.box("ridge", (7, 28.5, 2.5), (9, 29.25, 13.5), flat("porcelain", 4, rim=1.2))
        m.group("front")
        m.box("slot", (5, 21.5, 3.25), (11, 22.5, 3.5), flat("rubber", 1, light=False))
        m.box("slot_flap", (4.75, 22.5, 3), (11.25, 23.25, 3.5), flat("celadon", 3, rim=1.2))
        m.box("letter", (6, 21.75, 1.5), (9.5, 22.25, 3.5), flat("cream", 4))
        digits = {"1": (".#", "##", ".#", ".#"), "2": ("##.", "..#", ".#.", "###")}

        def number(c):
            if c.face != "north":
                return None
            col, row = 10 - c.i[0], 15 - c.i[1]
            if not 0 <= row < 4:
                return None
            if 0 <= col < 2 and digits["1"][row][col] == "#":
                return ("rubber", 2)
            if 3 <= col < 6 and digits["2"][row][col - 3] == "#":
                return ("rubber", 2)
            return None
        m.box("number_plate", (4, 11, 6), (12, 17, 6.5), Paint("cream", 4, noise=0, rim=1.2, decal=number))
        m.group("grass")
        grass = Paint("leaf", 2, "speckle", rim=0.6)
        for (cx, cz) in ((4, 4.5), (11.5, 5), (5, 11.5), (11, 11)):
            for k, (dx, dz, h) in enumerate(((0, 0, 3.5), (1, 0.5, 2.5), (-0.5, 1, 2), (0.5, -0.75, 3))):
                m.box("grass", (cx + dx, 0, cz + dz), (cx + dx + 0.5, h, cz + dz + 0.5), grass)

    m = centred("post_letterbox", draw, (0, 0), (0, 0))
    return display(m, (1, 2, 1), 0)


# ================================================================================================
# 프랜지파니 나무 3x3, 높이 3
# ================================================================================================

def frangipani_tree():
    """프랜지파니 나무 (3 blocks, a canopy 3 x 3 wide): a smooth grey trunk forking low into thick blunt branches
    that turn up like a candelabra (turned 22.5 / 45 degrees), each ending in a rosette of long dark leaves with a
    cluster of white flowers with yellow hearts on top; a few fallen flowers in the mulch round its foot."""
    bark = Paint("millstone", 3, noise=0.03, rim=1.0,
                 decal=lambda c: ("millstone", 2) if h3(c.i[0], c.i[1] // 3, c.i[2], 91) < 0.15 else None)

    def limb(m, x, y, z, length, axis, ang):
        """A 2 x 2 limb up from (x, y, z) (its foot's centre), leaning by `ang` about `axis`; returns its tip."""
        m.box("limb", (x - 1, y - 0.5, z - 1), (x + 1, y + length, z + 1), bark, rotation=(axis, ang, (x, y, z)))
        a = math.radians(ang)
        if axis == "z":
            return (x - length * math.sin(a), y + length * math.cos(a), z)
        return (x, y + length * math.cos(a), z + length * math.sin(a))

    def rosette(m, tx, ty, tz, seed):
        leaf = Paint("leaf", 1, noise=0.03, rim=0.8, decal=lambda c: ("leaf", 2) if c.face == "up" and c.i[0] % 3 == 0 else None)
        m.box("tip", (tx - 1.25, ty - 1, tz - 1.25), (tx + 1.25, ty + 1.5, tz + 1.25), bark)
        for k, (dx, dz) in enumerate(((1, 0), (-1, 0), (0, 1), (0, -1))):
            ln = 6 + int(h3(seed, k, 0, 3) * 2)
            y = ty + 0.5 + (k % 2) * 0.5
            if dx:
                x0, x1 = (tx + 0.5, tx + 0.5 + ln) if dx > 0 else (tx - 0.5 - ln, tx - 0.5)
                m.box("leaf", (x0, y, tz - 1.25), (x1, y + 0.75, tz + 1.25), leaf,
                      rotation=("z", 22.5 * -dx, (tx, y, tz)))
            else:
                z0, z1 = (tz + 0.5, tz + 0.5 + ln) if dz > 0 else (tz - 0.5 - ln, tz - 0.5)
                m.box("leaf", (tx - 1.25, y, z0), (tx + 1.25, y + 0.75, z1), leaf,
                      rotation=("x", 22.5 * dz, (tx, y, tz)))
        for ang in (45, -45):
            ln = 5
            m.box("leaf", (tx - ln, ty + 1.25, tz - 1), (tx + ln, ty + 2, tz + 1), leaf, rotation=("y", ang, (tx, ty, tz)))
        # the flowers on top: five-petalled white stars with yellow hearts, a few to a cluster
        petal = Paint("porcelain", 4, noise=0, rim=0.8)
        heart = flat("corn", 3)
        for (dx, dz, dy) in ((0, 0, 0.75), (1.75, 1, 0), (-1.75, 0.75, 0.25), (0.5, -1.75, 0), (-0.75, 1.75, 1.0)):
            fx, fy, fz = tx + dx, ty + 1.75 + dy, tz + dz
            m.box("petals", (fx - 1, fy, fz - 0.5), (fx + 1, fy + 0.5, fz + 0.5), petal)
            m.box("petals", (fx - 0.5, fy + 0.25, fz - 1), (fx + 0.5, fy + 0.75, fz + 1), petal)
            m.box("heart", (fx - 0.5, fy + 0.75, fz - 0.5), (fx + 0.5, fy + 1, fz + 0.5), heart)

    def draw(m):
        m.group("ground")
        cyl(m, "mulch", (8, 8), 9, 0, 0.75, Paint("soil", 2, "speckle"))
        for (x, z) in ((4, 11), (12, 5), (11, 12)):
            m.box("fallen", (x, 0.75, z), (x + 1.5, 1, z + 1.5), flat("porcelain", 4, decal=lambda c: ("corn", 3) if c.face == "up" and c.i[0] % 2 == 0 else None))
        m.group("trunk")
        m.box("trunk", (6.5, 0.75, 6.5), (9.5, 12, 9.5), bark)
        m.box("trunk_foot", (6, 0.75, 6), (10, 2.5, 10), bark)
        m.group("branches")
        # four limbs out from the fork, each turning up to a rosette
        tips = []

        def up_to(t, top, seed):
            m.box("limb", (t[0] - 1, t[1] - 0.5, t[2] - 1), (t[0] + 1, top, t[2] + 1), bark)
            tips.append((t[0], top, t[2], seed))
        # +x (viewer's left)
        t = limb(m, 8.5, 11, 8, 12, "z", -45)
        up_to(limb(m, t[0], t[1], t[2], 6, "z", -22.5), 32, 0)
        # -x
        t = limb(m, 7.5, 10, 8, 13, "z", 45)
        up_to(limb(m, t[0], t[1], t[2], 5, "z", 22.5), 31, 1)
        # +z (back)
        up_to(limb(m, 8, 12, 8.5, 12, "x", 45), 33.5, 2)
        # -z (front)
        up_to(limb(m, 7.5, 11.5, 7.5, 12.5, "x", -45), 30.5, 3)
        # the leader up the middle, forking twice more near the top
        m.box("leader", (7, 11, 7), (9, 36, 9), bark)
        tips.append((8, 36, 8, 4))
        up_to(limb(m, 8.5, 24, 8, 9, "z", -45), 35, 5)
        up_to(limb(m, 7.5, 24, 8, 9, "z", 45), 35.5, 6)
        m.group("leaves")
        for (tx, ty, tz, s) in tips:
            rosette(m, tx, ty, tz, s)

    m = centred("frangipani_tree", draw, (-1, 1), (-1, 1), dy=-16)
    return display(m, (3, 2.95, 3), -16)


# ================================================================================================
# Registry
# ================================================================================================

PIECES = {
    # id: (builder, cells as (w, h, d) blocks, floor)
    "hills_hoist": (hills_hoist, (3, 3, 3), -16),
    "kettle_bbq": (kettle_bbq, (1, 1, 1), 0),
    "esky": (esky, (1, 1, 1), 0),
    "picnic_table": (picnic_table, (2, 1, 3), 0),
    "sun_lounger": (sun_lounger, (2, 2, 2), 0),
    "surfboard_rack": (surfboard_rack, (2, 2, 1), 0),
    "plastic_chair": (plastic_chair, (1, 1, 1), 0),
    "rainwater_tank": (rainwater_tank, (1, 2, 1), 0),
    "post_letterbox": (post_letterbox, (1, 2, 1), 0),
    "frangipani_tree": (frangipani_tree, (3, 3, 3), -16),
}

ALL = {k: v[0] for k, v in PIECES.items()}
SIZES = {k: v[1] for k, v in PIECES.items()}

# the real thing each piece stands for, roughly (1 block ~ 1 m, a player 1.8 m)
REAL = {
    "hills_hoist": "폭 2.7 m, 높이 2.8 m", "kettle_bbq": "지름 57 cm, 높이 90 cm", "esky": "75 L, 75×50 cm",
    "picnic_table": "1.9×2.4 m, 높이 75 cm", "sun_lounger": "길이 2 m, 파라솔 지름 1.5 m",
    "surfboard_rack": "폭 2 m, 롱보드 1.9 m", "plastic_chair": "좌판 높이 45 cm",
    "rainwater_tank": "지름 90 cm, 높이 1.8 m", "post_letterbox": "높이 1.8 m", "frangipani_tree": "높이 3 m, 폭 3 m",
}
