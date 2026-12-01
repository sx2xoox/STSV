"""
5세대 대형 트럭 (docs/plans/5세대_최종안.md 4.0 - 4.2): a tractor (트럭 헤드) of one of five fictional brands pulling one
of eight semi-trailers, Euro-truck style. Original designs: no real make, no badge, no lettering anywhere (the emblems
are abstract shapes, the plates blank marks).

Heads (the driven unit; each a Kit: the chassis is the body, the cab a part on it so the plugin can sway it on its
mounts, 4.0.1 캡 서스펜션):
  truck5_hangang   한강모터스   a flat-faced city cab-over, square headlamps, short and sturdy; white, a blue band
  truck5_baekdu    백두중공업   a tall cab, a huge vertical grille, a thick steel bumper, a ladder up each side, work
                               lamps on the roof; deep red
  truck5_eunha     은하트럭     a sleek high roof, the screen raked back, thin LED eyes, an air deflector on the roof
                               and side extenders; silver over navy
  truck5_taeyang   태양자동차   a long-bonnet classic: chrome grille, round lamps on the fenders, a visor, twin
                               vertical exhaust stacks; yellow and chrome
  truck5_baram     바람기계     a low wedge: the screen raked at 45 degrees, side skirts, a low bumper with a splitter;
                               green over black
  every head: the cab (part `cab`), the frame, the front steering axle, the rear drive tandem (two axles), the fifth
  wheel behind the cab, an emblem on the grille, mirrors. Wheels are separate (wheel_truck5 in front, the twin
  wheel_truck5_dual on the drive axles), like every vehicle's.

Trailers (towed units, vehicle.train.trailers with fifth-wheel / overhang: plugin TrainSpec), all on ONE frame template
(the kingpin, landing legs, three axles, mudguards, side guards, the rear bar and lights at the same places), so any
head pulls any trailer:
  truck5_box_cargo_flat        flatbed, a load under a tarp (part `tarp`: it may flap)
  truck5_box_cargo_container   a shipping container on a skeletal frame (neutral grey: its own ramp, paintable later)
  truck5_box_cold_box          white reefer box, the refrigeration unit on its front wall
  truck5_box_cold_wing         white wing body: the two sides with their roof halves are parts `wing_l`, `wing_r`
                               (they swing up about the roof's ridge)
  truck5_box_vault_armor       dark grey armoured box, a big lock plate, a beacon on the roof (truck5_beacon)
  truck5_box_vault_cash        a shorter, rounded armoured box, two beacons
  truck5_box_tank_round        a round tank in its saddles (part `tank`: tilted for the slosh), orange diamond placards
  truck5_box_tank_iso          a tank in a steel ISO frame on a skeletal frame (part `tank`)
  truck5_beacon                the amber beacon (unscaled, attachment at its base middle: model (8, 8, 8); it spins
                               about y)

Drawn coordinates as every vehicle (models/vehicles.py): 16 px a block, front = north (-z), +x = the vehicle's RIGHT,
the driver on the left (-x). Drawn at real size and shrunk by SCALE (vehicle body-scale 4, like the buses): a head is
about 6 blocks long, a trailer 11, more than a model may hold at 2. The head's origin is its ground centre; a trailer's
the middle of its footprint on the ground (its kingpin and axles are given from there: docs/admin/truck5_models.md,
trailers' overhang). Parts are drawn in their body's space (a Kit, models/vehicles_premium.py).

Detail is painted (decals), not modelled (docs/ART_STYLE.md, 렌더 예산): every model stays within 300 faces (the
budget of a model no item names yet), the heads' chassis + cab within a vehicle body's 600, a trailer within 400.

Paints (models/vehicle_paints.py): the heads take their body colour as an argument (colour=, name=), so the tuning
shop's paints redraw them; the trailers keep their colours (냉장 white, 금고 dark grey, 위험물 orange placards).
Written by truck5_assets.py (only these models, their paints and icons; preview sheets).
"""

import math

from stsv_assets.bake import BModel, Paint, cyl, h3
from stsv_assets.palette import MATERIALS, PALETTE, build_ramp
from stsv_assets import presets
from stsv_assets.palette import ladder
from models.vehicles import CLEAR, lerp, plate, upholstery, _held_display
from models.vehicles_premium import Kit


# ================================================================================================
# Colours: the brands' body colours (4 steps like the tuning shop's paints, so a paint drops in for them)
# ================================================================================================

def _ramp(name, *spec):
    MATERIALS[name] = spec
    PALETTE[name] = build_ramp(*spec)


_ramp("t5_white", 250, 0.006, 0.88, 0.20, 4, False)     # 한강: a clean cab white
_ramp("t5_red", 22, 0.165, 0.42, 0.26, 4, True)         # 백두: deep red
_ramp("t5_silver", 245, 0.016, 0.74, 0.30, 4, False)    # 은하: silver
_ramp("t5_yellow", 86, 0.165, 0.80, 0.26, 4, True)      # 태양: yellow
_ramp("t5_green", 148, 0.150, 0.55, 0.28, 4, True)      # 바람: racing green
_ramp("t5_navy", 266, 0.090, 0.30, 0.24, 4, False)      # 은하's lower body and deflector
_ramp("t5_reefer", 230, 0.008, 0.90, 0.16, 4, False)    # the cold trailers' white
_ramp("t5_armor", 235, 0.012, 0.38, 0.22, 4, False)     # the vault trailers' dark grey
_ramp("t5_box", 220, 0.020, 0.58, 0.24, 4, False)       # the container's neutral grey
_ramp("t5_tarp", 200, 0.050, 0.46, 0.22, 4, False)      # the tarp: blue-grey canvas
_ramp("t5_placard", 55, 0.170, 0.68, 0.16, 3, True)     # the dangerous-goods diamond's orange
_ramp("t5_beacon", 70, 0.170, 0.76, 0.24, 3, True)      # the beacon's amber
_ramp("t5_led", 215, 0.050, 0.92, 0.10, 3, True)        # cool white LEDs

SCALE = 4.0

# ================================================================================================
# Shared measures (drawn px)
# ================================================================================================

WD = 16                    # wheel diameter (one block)
WR = WD / 2
FW_X, FW_W = 17.5, 5       # front (steering) wheel: middle x, width
RW_X, RW_W = 14.5, 11      # twin (dual) wheel: middle x, width (inner tyre face at 9, outer at 20)
FIFTH_Y = 19               # the fifth wheel's top = every trailer's kingpin plate (the coupling height)
HW = 20.5                  # half the width of a cab / a trailer body (2.56 blocks)

BRANDS = ("hangang", "baekdu", "eunha", "taeyang", "baram")

# every head's measures: bumper front, cab front face, cab back, cab bottom, belt (window sill), roof, front axle,
# the two drive axles, the fifth wheel's kingpin hole, the frame's end, the seat's top (riders' hip), own colour
HEAD = {
    "hangang": dict(front=-48, cf=-46, cb=-17, cy=9, belt=33, roof=54, fa=-31, ra=(10, 30), fw=17, end=42,
                    seat=29, own="t5_white"),
    "baekdu": dict(front=-51, cf=-46, cb=-10, cy=10, belt=38, roof=63, fa=-30, ra=(14, 34), fw=21, end=46,
                   seat=33, own="t5_red"),
    "eunha": dict(front=-48, cf=-46, cb=-8, cy=9, belt=35, roof=62, fa=-30, ra=(15, 35), fw=22, end=47,
                  seat=31, own="t5_silver"),
    "taeyang": dict(front=-57, cf=-55, cb=-4, cy=16, belt=36, roof=57, fa=-41, ra=(15, 35), fw=24, end=47,
                    seat=30, own="t5_yellow"),
    "baram": dict(front=-49, cf=-46, cb=-12, cy=8, belt=27, roof=47, fa=-31, ra=(14, 34), fw=21, end=46,
                  seat=26, own="t5_green"),
}

# trailers: half length, deck (underside, top), kingpin z, the three axles (z), the landing legs (z)
TRL = 88
DECK0, DECK1 = FIFTH_Y, 22
KINGPIN_Z = -72
T_AXLES = (30, 48, 66)
LEGS_Z = -40

TRAILERS = ("cargo_flat", "cargo_container", "cold_box", "cold_wing", "vault_armor", "vault_cash", "tank_round", "tank_iso")


# ================================================================================================
# 32 px a block (like the showcase car): every truck5 model is drawn in real 16 px units here, but its boxes are laid
# down at twice those numbers and shrunk twice as much (a body: BModel scale 8, still shown at body-scale 4; a wheel:
# scale 2, shown at 1), so a texel is 1/32 block. The decals still see real units (c.p in 16 px, half pixels between);
# FINE_UV holds the fine texel's (u, v, nu, nv) for decals that draw by texel. Faces cost the same: only the pictures
# are finer.
# ================================================================================================

K = 2
FINE_UV = [0, 0, 1, 1]
_WRAPPED = {}


def _fine_paint(p):
    if p is None or p.decal is None:
        return p
    key = id(p)
    if key in _WRAPPED and _WRAPPED[key][0] is p:
        return _WRAPPED[key][1]
    dec = p.decal

    def decal(c):
        pp, lo, hi, u, v, nu, nv = c.p, c.lo, c.hi, c.u, c.v, c.nu, c.nv
        FINE_UV[:] = [u, v, nu, nv]
        c.p = (pp[0] / K, pp[1] / K, pp[2] / K)
        c.lo, c.hi = [q / K for q in lo], [q / K for q in hi]
        c.u, c.v, c.nu, c.nv = u // K, v // K, (nu + K - 1) // K, (nv + K - 1) // K
        try:
            return dec(c)
        finally:
            c.p, c.lo, c.hi, c.u, c.v, c.nu, c.nv = pp, lo, hi, u, v, nu, nv
    q = p(decal=decal)
    _WRAPPED[key] = (p, q)
    return q


class Fine(BModel):
    """A BModel whose box() takes real 16 px units and lays them down at K times (see above)."""

    def box(self, name, frm, to, paint, faces=None, rotation=None, **kw):
        frm, to = list(frm), list(to)
        for q in range(3):
            # a see-through plane (0.5 px or thinner) stays one fine texel thin, about its middle
            if 0 < to[q] - frm[q] <= 0.5 + 1e-9:
                mid = (to[q] + frm[q]) / 2
                frm[q], to[q] = mid - 0.125, mid + 0.125
        frm = tuple(v * K for v in frm)
        to = tuple(v * K for v in to)
        if rotation:
            rotation = (rotation[0], rotation[1], tuple(v * K for v in rotation[2]))
        if faces:
            faces = {f: _fine_paint(q) for f, q in faces.items()}
        return super().box(name, frm, to, _fine_paint(paint), faces=faces, rotation=rotation, **kw)

    def real(self, q):
        """A model point -> real drawn px."""
        return [v / K for v in self.to_drawn(q)]


class FineKit(Kit):
    """A Kit (models/vehicles_premium.py: the tuning shop knows it) of Fine models."""

    def __init__(self, name, parts, scale=4.0):
        self.body = Fine(name, shift=(8, 8, 8), scale=scale * K)
        self.body.cabin = None
        self.parts = {}
        for part in parts:
            m = Fine(f"{name}_{part}", shift=(8, 8, 8), scale=scale * K)
            m.cabin = None
            m.display = presets.furniture(gui_scale=0.4)
            m.group(part)
            self.parts[part] = m


def one_face(m, name, frm, to, paint, face, **kw):
    """A plate that shows only one face (a lens, a strip of trim, a lamp): one face of the budget."""
    m.box(name, frm, to, paint, faces={f: (paint if f == face else None) for f in ("north", "south", "east", "west", "up", "down")}, **kw)


def raw(ramp, step):
    """An exact (unlit) colour: a ramp step, rounded to a whole one."""
    return ("raw", ladder(ramp, int(math.floor(step + 0.5))))


def smooth(t):
    t = max(0.0, min(1.0, t))
    return t * t * (3 - 2 * t)


def sx(s, a, b):
    """The x span between a and b on side s (+1 right, -1 left), low end first."""
    return (min(s * a, s * b), max(s * a, s * b))


def P(ramp, base=2, **kw):
    kw.setdefault("noise", 0)
    return Paint(ramp, base, **kw)


IRON = P("iron", 2, rim=0.5)
DARKSTEEL = P("blacksteel", 2, rim=0.5)
CHROME = P("blade", 2, grad=0, rim=0.6)
RUBBER = P("rubber", 1, rim=0.3)


def lit(ramp, a=1.4, b=2.6, y0=6, y1=60):
    """A plain painted surface lit up its height (sides), brighter on top."""
    def decal(c):
        if c.face == "up":
            return (ramp, b + 0.3)
        if c.face == "down":
            return (ramp, 0.4)
        return (ramp, lerp(c.p[1], y0, y1, a, b))
    return decal


# ================================================================================================
# Wheels (unscaled, hub at model (8, 8, 8), axle along x)
# ================================================================================================

def _truck_tyre(c, w2, rim_ramp, dual):
    """A truck tyre and its steel wheel at 32 px: the sidewall's shoulder lit on the upper front, a bead, the rim's
    bright lip, the deep dish (hand holes on a twin's outer wheel), ten hex nuts round the hub, the hub cap; on the
    running face blocks of tread in two staggered rows with a groove between (the twins: two tyres, a dark gap)."""
    x, y, z = c.p
    r = math.hypot(y, z)
    shine = (y - 0.6 * z) / max(r, 0.01)       # -1 .. 1: towards the light (above, in front)
    if c.face in ("east", "west"):
        if r > 7.0:
            return ("rubber", 1.9 if shine > 0.55 else 1.4 if shine > -0.2 else 0.9)    # the sidewall's shoulder
        if r > 6.5:
            return ("rubber", 1.2 if shine > 0.3 else 0.7)                               # the sidewall
        if r > 6.0:
            return ("rubber", 0.2)                                                       # the bead
        if r > 5.5:
            return (rim_ramp, 3.8 if shine > 0.3 else 2.8 if shine > -0.4 else 2.0)     # the rim's lip
        if r > 5.0:
            return (rim_ramp, 1.2)                                                       # its inner edge, shadowed
        a = math.atan2(z, y)
        if r < 0.9:
            return ("blade", 4.0 if shine > 0.2 else 3.2)                                # the hub cap's dome
        if r < 1.5:
            return ("blacksteel", 2.0)                                                   # the cap's rim
        # ten nuts: a lit half and a shadowed half each
        for k in range(10):
            ang = k * math.pi / 5
            ny, nz = 2.35 * math.cos(ang), 2.35 * math.sin(ang)
            d = math.hypot(y - ny, z - nz)
            if d < 0.55:
                return ("blade", 4.2 if (y - ny) - 0.6 * (z - nz) > 0 else 3.0)
        if 1.5 <= r < 3.1:
            return (rim_ramp, 3.0 if shine > 0 else 2.4)                                 # the hub's flat
        if dual and 3.6 < r < 4.6 and (a * 8 / (2 * math.pi)) % 1.0 < 0.4:
            return ("iron", 0.4)                                                         # hand holes in the dish
        if 3.1 <= r < 3.5:
            return (rim_ramp, 1.6)                                                       # the dish's step down
        return (rim_ramp, 2.2 if shine > 0.2 else 1.6)                                   # the deep dish
    if c.face in ("north", "south", "up", "down"):
        k = math.floor((math.atan2(z, y) + math.pi) / (2 * math.pi) * 64)
        if dual and abs(x) < 0.75:
            return ("rubber", 0.0)                                                       # the gap between the twins
        half = (w2 / 2) if not dual else (w2 / 4)
        g = abs(x) % (w2 if not dual else w2 / 2)
        if abs(g - half) < 0.25:
            return ("rubber", 0.4)                                                       # the groove round each tyre
        if abs(g - half) > half - 0.5:
            return ("rubber", 1.4)                                                       # the shoulder blocks' edge
        side = (g > half)
        return ("rubber", 2.2 if (k + side) % 2 else 1.3)                                # staggered tread blocks
    return ("rubber", 1)


def wheel_truck5():
    """The steering wheel: a block across, 5 px wide, a deep tyre, a silver steel wheel with ten nuts round a domed
    hub cap, which stands out on both sides."""
    m = Fine("wheel_truck5", shift=(8, 8, 8), floor=None, scale=K)
    w2 = FW_W / 2
    cyl(m, "tyre", (0, 0), WD, -w2, w2, P("rubber", 1, rim=0.2, ao=0.2, decal=lambda c: _truck_tyre(c, FW_W, "steel", False)), axis="x")

    def hub(c):
        y, z = c.p[1], c.p[2]
        if c.face in ("east", "west"):
            r = math.hypot(y, z)
            return ("blade", 4.2 if r < 0.6 else 3.6 if (y - 0.6 * z) > 0 else 2.6)
        return ("blade", 2.4)
    hp = P("blade", 3, rim=0, ao=0, decal=hub)
    m.box("hub", (w2, -1.25, -1.25), (w2 + 0.75, 1.25, 1.25), hp)
    m.box("hub", (-w2 - 0.75, -1.25, -1.25), (-w2, 1.25, 1.25), hp)
    m.display = presets.furniture(gui_scale=0.5)
    return m


def wheel_truck5_dual():
    """The twin wheel of the drive axles and the trailers: two tyres side by side (one model, a dark gap between
    them), 11 px wide, the outer dish with hand holes, the hub boss standing out."""
    m = Fine("wheel_truck5_dual", shift=(8, 8, 8), floor=None, scale=K)
    w2 = RW_W / 2
    cyl(m, "tyre", (0, 0), WD, -w2, w2, P("rubber", 1, rim=0.2, ao=0.2, decal=lambda c: _truck_tyre(c, RW_W, "steel", True)), axis="x")

    def hub(c):
        y, z = c.p[1], c.p[2]
        if c.face in ("east", "west"):
            r = math.hypot(y, z)
            return ("blade", 4.2 if r < 0.6 else 3.4 if (y - 0.6 * z) > 0 else 2.4)
        return ("blade", 2.2)
    hp = P("blade", 3, rim=0, ao=0, decal=hub)
    m.box("hub", (w2, -1.25, -1.25), (w2 + 0.75, 1.25, 1.25), hp)
    m.box("hub", (-w2 - 0.75, -1.25, -1.25), (-w2, 1.25, 1.25), hp)
    m.display = presets.furniture(gui_scale=0.5)
    return m


# ================================================================================================
# Emblems: abstract shapes, no letters (7 x 7, '#' the mark, '+' its light edge)
# ================================================================================================

EMBLEMS = {
    "hangang": [".......", "...#...", "..#+#..", ".#+.+#.", "#+.#.+#", ".#.+.#.", "..###.."],     # a wave in a diamond
    "baekdu": [".......", "...+...", "..+#+..", "..###..", ".#####.", "#######", "......."],    # a mountain, snow on top
    "eunha": ["...#...", "...#...", "..#+#..", "##+++##", "..#+#..", "...#...", "...#..."],     # a four-point star
    "taeyang": ["#..#..#", ".#.#.#.", "..###..", "###+###", "..###..", ".#.#.#.", "#..#..#"],   # a sun with rays
    "baram": [".......", "#..#..#", ".#..#..", "..#..#.", ".#..#..", "#..#..#", "......."],     # three chevrons
}


def emblem(m, brand, x, y, z, ground, mark, size=7, face="north"):
    """The brand's emblem on a small plate (its face towards `face`), its top left at (x, y) on the plane z."""
    rows = EMBLEMS[brand]

    def decal(c):
        if c.face != face:
            return ground
        col = math.floor(c.p[0] - x) if face == "north" else math.floor(x - c.p[0])
        row = math.floor(y - c.p[1])
        if 0 <= row < size and 0 <= col < size:
            ch = rows[row][col]
            if ch == "#":
                return mark
            if ch == "+":
                return (mark[0], mark[1] + 1.2)
        return ground
    z0, z1 = (z - 0.5, z) if face == "north" else (z, z + 0.5)
    m.box("emblem", (x - 0.5, y - size - 0.5, z0), (x + size + 0.5, y + 0.5, z1), P(ground[0], 2, rim=0.3, decal=decal))


# ================================================================================================
# The head: chassis (body) and cab (part)
# ================================================================================================

def head_kit(brand, colour=None, name=None):
    """A head's models: the chassis (the body) and its cab. colour: the body colour's ramp (the tuning shop's paint)."""
    B = dict(HEAD[brand])
    B["brand"] = brand
    col = colour or B["own"]
    name = name or f"truck5_{brand}"
    kit = FineKit(name, ("cab",), scale=SCALE)
    _chassis(kit.body, B, col)
    CABS[brand](kit["cab"], B, col)
    kit.body.display = _held_display(kit.body)
    for ctx in ("thirdperson_righthand", "firstperson_righthand", "firstperson_lefthand", "ground", "gui"):
        kit.body.display[ctx] = dict(kit.body.display[ctx])
        kit.body.display[ctx]["scale"] = [round(v * 2.0 / SCALE * 0.8, 3) for v in kit.body.display[ctx]["scale"]]
    return kit


_KITS = {}


def _kit(brand):
    if brand not in _KITS:
        _KITS[brand] = head_kit(brand)
    return _KITS[brand]


# --- the chassis ---------------------------------------------------------------------------------------------

def _chassis(m, B, col):
    brand = B["brand"]
    front, fa, (r1, r2), fw, end, cb = B["front"], B["fa"], B["ra"], B["fw"], B["end"], B["cb"]
    m.group("chassis")
    z0, z1 = front + 7, end - 2

    # the frame: two C-section rails, a lit top flange, the lower one in shadow, pairs of bolts along the web
    def rail(c):
        x, y, z = c.p
        if c.face in ("east", "west"):
            if y > 13.5:
                return ("iron", 3.0)
            if y < 10.5:
                return ("iron", 0.9)
            k = (z - z0) % 6
            bolt = k < 0.5 or 1.5 <= k < 2.0
            if bolt and (11.0 <= y < 11.5 or 12.5 <= y < 13.0):
                return ("blade", 2.4)
            if bolt and (10.5 <= y < 11.0 or 12.0 <= y < 12.5):
                return ("iron", 0.6)
            return ("iron", 1.3 if h3(math.floor(z * 2), math.floor(y * 2), 3, 17) < 0.06 else 1.7)
        return ("iron", 2.6 if c.face == "up" else 0.8)
    for s in (1, -1):
        m.box("rail", (*sx(s, 5, 8.5)[:1], 10, z0), (sx(s, 5, 8.5)[1], 14, z1), P("iron", 2, rim=0.5, decal=rail))
    for zc in (cb + 3, fa + 12):
        if z0 + 2 < zc < fw - 13:
            m.box("cross", (-5, 10.5, zc - 1), (5, 13, zc + 1), IRON)

    # the front axle: an I-beam, the knuckles at its ends, leaf springs (their leaves lined), the drag link to the
    # steering box on the left rail
    def beam(c):
        x, y, z = c.p
        if c.face in ("north", "south") and 7.25 <= y < 8.25:
            return ("blacksteel", 1.0)                                  # the I-beam's web, in shadow
        return ("blacksteel", 2.6 if c.face == "up" else 1.8)
    m.box("front_axle", (-14, 6.5, fa - 1.5), (14, 9, fa + 1.5), P("blacksteel", 2, rim=0.5, decal=beam))
    for s in (1, -1):
        def spring(c):
            y = c.p[1]
            if c.face in ("east", "west"):
                return ("blacksteel", 2.6 if (y * 2) % 2 < 0.5 else 1.4)   # the leaves
            return ("blacksteel", 2.4)
        m.box("spring", (*sx(s, 9.5, 12)[:1], 9, fa - 9), (sx(s, 9.5, 12)[1], 10.5, fa + 9), P("blacksteel", 2, decal=spring))
        m.box("knuckle", (*sx(s, 14, 15.5)[:1], 5.5, fa - 1), (sx(s, 14, 15.5)[1], 10.5, fa + 1), P("iron", 2, rim=0.5))
    m.box("drag_link", (-12.75, 9.25, fa - 1), (-11.75, 10.25, fa + 9), P("iron", 2))
    m.box("steering_box", (-9.5, 9, fa + 8), (-8.5, 13, fa + 12), P("blacksteel", 2, rim=0.5))

    # the drive axles: the housing, the differential's pumpkin (a ring of bolts), trailing arms up to the rails
    def diff(c):
        x, y, z = c.p
        if c.face in ("north", "south"):
            r = math.hypot(x, y - 7.5)
            if 2.0 < r < 2.5 and (math.atan2(y - 7.5, x) * 12 / (2 * math.pi)) % 1 < 0.5:
                return ("blade", 2.2)
            return ("blacksteel", 2.4 if y > 7.5 else 1.6)
        return ("blacksteel", 2.6 if c.face == "up" else 1.8)
    for a in (r1, r2):
        m.box("drive_axle", (-9, 6.5, a - 1.5), (9, 9.5, a + 1.5), DARKSTEEL)
        m.box("diff", (-3.5, 4.5, a - 3), (3.5, 10.5, a + 3), P("blacksteel", 2, rim=0.6, decal=diff))
        for s in (1, -1):
            m.box("trailing_arm", (*sx(s, 5.5, 8)[:1], 7.5, a - 9), (sx(s, 5.5, 8)[1], 9.5, a - 1.5), P("iron", 2, rim=0.4))

    _bumper(m, B, col)

    # the left side: a D-shaped fuel tank on its straps with a tread step on top, the small AdBlue tank behind it
    t0, t1 = fa + 11, min(r1 - 11, cb + 14)
    if brand == "taeyang":
        t0, t1 = cb - 16, r1 - 11
    tank_ramp = "blade" if brand in ("baekdu", "hangang", "taeyang") else "steel"

    def tank(c):
        x, y, z = c.p
        strap = abs(z - (t0 + 3)) < 0.75 or abs(z - (t1 - 3)) < 0.75
        if c.face in ("east", "west"):
            if strap:
                if 9.5 <= y < 10.5:
                    return ("blade", 3.6)                                # the strap's buckle
                return ("rubber", 1.4 if y > 6.5 else 0.8)
            if y >= 13:
                return (tank_ramp, 3.6)                                  # the round shoulder, lit
            if y >= 12:
                return (tank_ramp, 3.0)
            if y < 6.5:
                return (tank_ramp, 1.0)
            if 9.0 <= y < 9.5:
                return (tank_ramp, 3.2)                                  # a pressed rib along it, catching the light
            if 8.5 <= y < 9.0:
                return (tank_ramp, 1.6)
            return (tank_ramp, 2.0 + (y - 6.5) * 0.12)
        if c.face == "up":
            if strap:
                return ("rubber", 1.6)
            if math.hypot(z - (t1 - 7), x + 15) < 1.4:
                return ("blacksteel", 3.0) if math.hypot(z - (t1 - 7), x + 15) < 0.8 else ("blade", 3.6)   # the filler cap
            return (tank_ramp, 3.4)
        return (tank_ramp, 2.2)
    m.box("fuel_tank", (-HW + 1.5, 5.5, t0), (-9, 13.5, t1), P(tank_ramp, 2, rim=0.4, decal=tank))
    if t1 + 7 < r1 - 9:
        m.box("adblue_tank", (-HW + 3, 6.5, t1 + 1), (-10, 12.5, t1 + 6),
              P("car_white", 2, rim=0.4, decal=lambda c: ("sapphire", 2.4) if c.face == "up" and abs(c.p[0] + 15) < 1.2 else ("car_white", 2.6 if c.face == "up" else 1.8)))

    # the right side: the battery box (a ribbed lid, two latches) and two air tanks along it
    def battery(c):
        x, y, z = c.p
        if c.face in ("east", "west"):
            if 12 <= y < 13:
                return ("iron", 3.0 if y >= 12.5 else 2.4)              # the lid's lip
            if 10.5 <= y < 11.5 and (abs(z - (t0 + 2)) < 0.75 or abs(z - (t0 + 5)) < 0.75):
                return ("blade", 3.0)                                    # latches
            return ("iron", 1.8)
        if c.face == "up":
            return ("iron", 2.8 if (z * 2) % 2 < 1 else 2.2)            # ribs on the lid
        return ("iron", 2.0)
    m.box("battery_box", (9, 7, t0), (HW - 2, 13, t0 + 7), P("iron", 2, rim=0.5, decal=battery))

    def air(c):
        x, y, z = c.p
        if c.face in ("north", "south"):
            return ("steel", 3.0)
        if abs(z - (t0 + 10)) < 0.5 or abs(z - (t1 + 4)) < 0.5:
            return ("rubber", 1.2)                                       # the tank's bands
        return ("steel", 3.8 if y > 9.5 else 3.0 if y > 8 else 2.2)
    for xc in (11.5, 16):
        cyl(m, "air_tank", (xc, 8.5), 4, t0 + 8, max(t0 + 16, t1 + 6), P("steel", 3, rim=0.3, decal=air), axis="z")

    # the deck plate behind the cab (diamond tread), the post the lines hang from, the coiled lines
    def deck(c):
        x, z = c.p[0], c.p[2]
        if c.face == "up":
            u, v = (x * 2 + z * 2) % 4, (x * 2 - z * 2) % 4
            if u < 1 and v < 2:
                return ("blade", 3.2)                                    # the raised diamonds
            return ("steel", 2.6)
        return ("steel", 2)
    d0, d1 = cb + 1, fw - 13
    if d1 > d0 + 2:
        m.box("catwalk", (-9, 14, d0), (9, 15, d1), P("steel", 3, rim=0.4, decal=deck))
    m.box("line_post", (-0.75, 15, cb + 2), (0.75, 31, cb + 3.5), P("blacksteel", 2, rim=0.5))
    _lines(m, -9, 9, 15, 30.5, cb + 4)

    _fifth_wheel(m, fw)

    # rear mudguards: a top over the tandem, its ends falling away at 22.5 degrees, a mudflap behind
    guard_ramp = col if brand in ("eunha", "baram", "baekdu") else "blacksteel"

    def guard(c):
        x, y, z = c.p
        if c.face == "up":
            return (guard_ramp, 2.2 if (z * 2) % 6 < 5 else 1.6)          # pressed ribs across
        if c.face in ("east", "west"):
            if abs(z - (r1 + r2) / 2) < 1:
                return ("signal_red", 2.0)                               # a reflector
            return (guard_ramp, 1.4)
        return (guard_ramp, 1.2)
    gp = P(guard_ramp, 2, rim=0.5, decal=guard)
    for s in (1, -1):
        xa, xb = sx(s, 9, HW)
        m.box("mudguard", (xa, 17.5, r1 - 6), (xb, 18.25, r2 + 6), gp)
        m.box("mudguard", (xa, 17.5, r1 - 12), (xb, 18.25, r1 - 6), gp, rotation=("x", -22.5, (0, 18.25, r1 - 6)))
        m.box("mudguard", (xa, 17.5, r2 + 6), (xb, 18.25, r2 + 10), gp, rotation=("x", 22.5, (0, 18.25, r2 + 6)))
        m.box("guard_stay", (*sx(s, 8.5, 9.5)[:1], 13, (r1 + r2) / 2 - 1), (sx(s, 8.5, 9.5)[1], 17.5, (r1 + r2) / 2 + 1), IRON)

        def flap(c):
            x, y, z = c.p
            if c.face in ("north", "south"):
                if y < 4.5:
                    return ("rubber", 0.6)
                return ("rubber", 1.6 if (x * 2) % 2 < 0.5 else 1.0)    # anti-spray ribs
            return ("rubber", 1.3)
        m.box("mudflap", (*sx(s, 9.5, HW - 0.5)[:1], 3, r2 + 9.25), (sx(s, 9.5, HW - 0.5)[1], 15.5, r2 + 10), P("rubber", 1, decal=flap))

    # the frame's end: a bar with lamp clusters (tail, indicator, reverse in a black housing), the plate, a tow pin
    def rear(c):
        x, y, z = c.p
        ax = abs(x)
        if c.face == "south":
            if 9.5 <= ax < 18.5 and 9.5 <= y < 12.5:
                if ax < 9.75 or ax >= 18.25 or y < 9.75 or y >= 12.25:
                    return ("rubber", 1.0)                               # the housing's rim
                if ax < 12.5:
                    return ("signal_red", 3.0 if y > 11 else 2.0)
                if ax < 15:
                    return ("lamp", 3.6) if y > 11 else ("lamp", 2.6)
                return ("car_white", 3.2) if y > 11 else ("signal_red", 1.4)
            if ax < 4.5 and y >= 9:
                got = plate(math.floor(x + 4.5), 12 - math.floor(y), 9, 3)
                if got:
                    return got
            return ("iron", 1.4)
        return ("iron", 2.4 if c.face == "up" else 1.8)
    m.box("rear_bar", (-18.5, 9, end - 2), (18.5, 13, end), P("iron", 2, rim=0.5, decal=rear))
    m.box("tow_pin", (-1, 6.5, end - 3), (1, 9, end - 0.5), P("hazard", 1, rim=0.5))

    _exhausts(m, B, col)
    if brand == "baram":
        _skirts(m, B, col)
    if brand == "eunha":
        _fairings(m, B, col)


def _lines(m, x0, x1, y0, y1, z):
    """The air and electric lines to the trailer: red (supply), yellow (service) and the black electric one, coiled
    like springs and hanging from a bar on the post, on a thin see-through plane behind the cab."""
    lines = (("signal_red", -5.5), ("hazard", 0), ("rubber", 5.5))

    def decal(c):
        x, y = c.p[0], c.p[1]
        if c.nu <= 1 or c.nv <= 1:
            return ("raw", CLEAR)
        if y > y1 - 1.5 and abs(x) < 8:
            return raw("blacksteel", 3 if y > y1 - 0.75 else 2)          # the bar across the post
        for ramp, cx in lines:
            dx = x - cx
            hi = 2 if ramp == "rubber" else 0
            if y > y0 + 13 and abs(dx) < 0.5:
                return raw(ramp, 2 + hi)                                 # the line straight up to the bar
            dy = y - (y0 + 1.5)
            if 0 < dy < 11.5 and abs(dx) < 2.75:
                # a coil: each turn a lit front stroke and a darker back one, half a pixel apart
                t = (dy - 0.25 * dx) % 1.5
                if t < 0.5:
                    return raw(ramp, 3 + hi if dx < 0 else 2 + hi)
                if abs(abs(dx) - 2.5) < 0.25:
                    return raw(ramp, 1 + hi)
        return ("raw", CLEAR)
    m.box("lines", (x0, y0, z), (x1, y1, z + 0.25), Paint("iron", 2, noise=0, light=False, decal=decal))


def _fifth_wheel(m, fw):
    """The fifth wheel: a round greased plate on its mounting, a V throat open to the rear where the kingpin enters
    (its hole at z = fw), the locking jaw in it, two lead-in ramps falling behind, the release handle on the left with
    a red grip."""
    def plate_decal(c):
        x, y, z = c.p
        dz = z - fw
        if c.face == "up":
            r = math.hypot(x, dz + 2)
            throat = abs(x) < 1.3 + max(0.0, dz) * 0.45 and dz > -1.2
            if throat:
                if math.hypot(x, dz) < 1.25:
                    return ("blade", 2.4)                                # the jaw round the kingpin hole
                return ("rubber", 0.2)
            if abs(x) < 1.8 + max(0.0, dz) * 0.45 and dz > -1.7:
                return ("blacksteel", 3.0)                               # the throat's bevelled lip
            if r > 10.5:
                return ("blacksteel", 1.4)
            if 7.5 < r < 8.25 or 4.5 < r < 5.0:
                return ("blacksteel", 1.0)                               # grease grooves
            g = h3(math.floor(x * 2), 1, math.floor(z * 2), 91)
            return ("blacksteel", 2.8 if g < 0.12 else 2.1 if r > 7 else 1.7)   # the greased top, worn bright
        if c.face in ("east", "west"):
            return ("blacksteel", 2.0 if y > 18.25 else 1.4)
        return ("blacksteel", 1.4)
    pp = P("blacksteel", 2, rim=0.6, decal=plate_decal)
    m.box("fifth_wheel", (-11, 17, fw - 9), (11, FIFTH_Y, fw + 5), pp)
    m.box("fifth_wheel", (-7, 17, fw - 12), (7, FIFTH_Y, fw - 9), pp)
    m.box("fifth_wheel", (-7, 17, fw + 5), (7, FIFTH_Y, fw + 8), pp)
    m.box("fifth_mount", (-9, 14, fw - 8), (9, 17, fw + 4), IRON)
    for s in (1, -1):
        m.box("fifth_bracket", (*sx(s, 9, 11)[:1], 13, fw - 5), (sx(s, 9, 11)[1], 17.5, fw + 1), DARKSTEEL)
        m.box("fifth_ramp", (*sx(s, 3, 10)[:1], 17.5, fw + 5), (sx(s, 3, 10)[1], 18.5, fw + 13), DARKSTEEL,
              rotation=("x", 22.5, (0, 18.5, fw + 5)))
    m.box("fifth_handle", (-15, 16, fw - 3), (-11, 17, fw - 2),
          P("blacksteel", 2, decal=lambda c: ("signal_red", 2.4) if c.p[0] < -13.5 else ("blade", 2.6)))


def _bumper(m, B, col):
    brand, front, hwb = B["brand"], B["front"], HW - 0.5
    if brand == "hangang":
        # a square plastic bumper in two tones: the grey lower lip, the white upper with the lamps' recess
        def d(c):
            x, y, z = c.p
            ax = abs(x)
            if c.face == "north":
                if y < 6.5:
                    return ("steel", 1.4 if math.floor(x) % 3 else 1.0)   # the lip with slots
                if ax < 4.5 and 7 <= y < 11:
                    got = plate(math.floor(x + 4.5), 10 - math.floor(y), 9, 4)
                    if got:
                        return got
                if 9 <= ax < 14 and 8 <= y < 10:
                    return ("lamp", 3.2) if 10 <= ax < 13 else ("rubber", 0.6)   # fog lamps
                return (col, lerp(y, 6, 12, 1.6, 2.6))
            if c.face == "up":
                return (col, 3)
            return (col, 1.8) if y > 6.5 else ("steel", 1.2)
        m.box("bumper", (-hwb, 4, front), (hwb, 12, front + 5), P(col, 2, rim=0.5, decal=d))
    elif brand == "baekdu":
        # a thick black steel bumper: a deep top step, fog lamps, a tow pin, a bash plate under it
        def d(c):
            x, y, z = c.p
            ax = abs(x)
            if c.face == "north":
                if ax < 4.5 and 9 <= y < 13:
                    got = plate(math.floor(x + 4.5), 12 - math.floor(y), 9, 4)
                    if got:
                        return got
                if 11 <= ax < 17 and 9 <= y < 12:
                    return ("lamp", 3.4 if 12.5 <= ax < 15.5 and y >= 10 else 2.2)   # fog lamps
                if ax < 2 and 5 <= y < 8:
                    return ("hazard", 1.6)                                 # the tow pin
                if math.floor(y) == 13:
                    return ("blacksteel", 3)
                if math.floor(y) == 8:
                    return ("blacksteel", 0.8)
                return ("blacksteel", 2)
            if c.face == "up":
                return ("blacksteel", 3 if (math.floor(x) + math.floor(z)) % 4 else 2.4)   # tread plate step
            return ("blacksteel", 1.6)
        m.box("bumper", (-HW, 4, front), (HW, 14, front + 6), P("blacksteel", 2, rim=0.6, decal=d))
        m.box("bash_plate", (-12, 2.5, front + 2), (12, 4, front + 9), IRON)
    elif brand == "eunha":
        # a navy wrap-round bumper, an aero lip, slim fog lamps, the plate
        def d(c):
            x, y, z = c.p
            ax = abs(x)
            if c.face == "north":
                if y < 5.5:
                    return ("rubber", 1.2)
                if ax < 4.5 and 7 <= y < 11:
                    got = plate(math.floor(x + 4.5), 10 - math.floor(y), 9, 4)
                    if got:
                        return got
                if 12 <= ax < 18 and 7 <= y < 8.5:
                    return ("t5_led", 1.6)                                   # slim LED fog lamps
                if 6 <= ax < 11 and 6.5 <= y < 10:
                    return ("rubber", 0.6) if math.floor(y) % 2 else ("t5_navy", 1)   # intakes
                return ("t5_navy", lerp(y, 5, 12, 1.4, 2.6))
            if c.face == "up":
                return ("t5_navy", 3)
            return ("t5_navy", 1.8)
        m.box("bumper", (-hwb, 4, front), (hwb, 12, front + 5), P("t5_navy", 2, rim=0.5, decal=d))
    elif brand == "taeyang":
        # a big polished chrome bumper, the plate in the middle, a step either end
        def d(c):
            x, y, z = c.p
            ax = abs(x)
            if c.face == "north":
                if ax < 4.5 and 8 <= y < 12:
                    got = plate(math.floor(x + 4.5), 11 - math.floor(y), 9, 4)
                    if got:
                        return got
                fy = math.floor(y)
                return ("blade", {12: 3.8, 11: 3.2, 7: 1.4, 6: 1.6}.get(fy, 2.6))
            if c.face == "up":
                return ("blade", 3.6)
            return ("blade", 2.4)
        m.box("bumper", (-HW, 6, front), (HW, 13, front + 4), P("blade", 2, rim=0.7, decal=d))
        m.box("bumper_brace", (-8, 7, front + 4), (8, 11, B["cf"] + 8), IRON)
    else:   # baram
        # a low black bumper with a splitter, a wide mesh intake, slim lamps
        def d(c):
            x, y, z = c.p
            ax = abs(x)
            if c.face == "north":
                if ax < 4.5 and 7 <= y < 11:
                    got = plate(math.floor(x + 4.5), 10 - math.floor(y), 9, 4)
                    if got:
                        return got
                if 6 <= ax < 18 and 6 <= y < 10:
                    if 13 <= ax < 18 and y >= 9:
                        return ("t5_led", 1.8)                                 # LED strip
                    return ("rubber", 0.3) if (math.floor(x) + math.floor(y)) % 2 else ("rubber", 1.6)   # mesh
                return ("rubber", lerp(y, 4, 11, 1.4, 2.6))
            if c.face == "up":
                return ("rubber", 2.8)
            return ("rubber", 1.6)
        m.box("bumper", (-hwb, 4, front + 1), (hwb, 11, front + 5), P("rubber", 2, rim=0.6, decal=d))

        def splitter(c):
            return ("t5_led", 0.6) if c.face == "north" else ("rubber", 2.2)
        m.box("splitter", (-hwb + 1, 3, front), (hwb - 1, 4, front + 4), P("rubber", 2, decal=splitter))


def _exhausts(m, B, col):
    brand, cb = B["brand"], B["cb"]
    if brand == "baekdu":
        # one tall black stack behind the cab's right corner, a chrome heat shield, a rain cap
        cyl(m, "stack", (16.5, cb + 3), 3, 14, B["roof"] + 3, P("blacksteel", 2, rim=0.3), axis="y")
        m.box("stack_shield", (17.5, 30, cb + 1.5), (18.5, 44, cb + 4.5), P("blade", 2, decal=lambda c: ("blade", 3.2 if math.floor(c.p[1]) % 3 else 1.6)))
        m.box("stack_cap", (15, B["roof"] + 3, cb + 1.5), (18, B["roof"] + 3.5, cb + 4.5), DARKSTEEL, rotation=("x", -22.5, (16.5, B["roof"] + 3, cb + 1.5)))
    elif brand == "hangang":
        # a silencer box under the right side
        m.box("silencer", (9.5, 4.5, B["fa"] + 12), (HW - 3, 6.5, B["fa"] + 22), P("steel", 2, rim=0.4, decal=lambda c: ("steel", 2.4 if c.face != "up" else 3)))


def _skirts(m, B, col):
    """바람: side skirts between the front wheel and the tandem, green over a black sill, an air slot."""
    z0, z1 = B["fa"] + 10.5, B["ra"][0] - 10
    for s in (1, -1):
        def d(c):
            x, y, z = c.p
            if c.face in ("east", "west"):
                fy = math.floor(y)
                if fy <= 6:
                    return ("rubber", 1.6 if fy == 6 else 1.0)
                if fy == 7:
                    return ("t5_led", 0.4)                              # a thin light line along the sill
                if 10 <= fy <= 12 and z1 - 8 < z < z1 - 2 and math.floor(z) % 2 == 0:
                    return ("rubber", 0.4)                              # the air slot to the drive wheels
                return (col, lerp(y, 7, 17, 1.4, 2.6))
            if c.face == "up":
                return (col, 2.1)
            return ("rubber", 1.2)
        m.box("skirt", (*sx(s, HW - 2.5, HW)[:1], 3, z0), (sx(s, HW - 2.5, HW)[1], 17, z1), P(col, 2, rim=0.5, decal=d))


def _fairings(m, B, col):
    """은하: navy chassis fairings over the tank between the wheels."""
    z0, z1 = B["fa"] + 10.5, B["ra"][0] - 10.5
    for s in (1, -1):
        def d(c):
            x, y, z = c.p
            if c.face in ("east", "west"):
                fy = math.floor(y)
                if fy == 12:
                    return (col, 3)                                     # a silver pinline
                return ("t5_navy", lerp(y, 4, 16, 1.4, 2.6))
            return ("t5_navy", 2.6 if c.face == "up" else 1.2)
        m.box("fairing", (*sx(s, HW - 2, HW)[:1], 4, z0), (sx(s, HW - 2, HW)[1], 16, z1), P("t5_navy", 2, rim=0.5, decal=d))


# --- the cab: shared pieces ----------------------------------------------------------------------------------

def body_paint(col, B, extra=None, a=1.3, b=2.7):
    """The cab's paint: lit up its height (a soft sheen just under the roof line), a highlight along the top edges;
    extra(c) may paint over it (bands, seams, lamps...)."""
    y0, y1 = B["cy"], B["roof"]

    def decal(c):
        if extra:
            got = extra(c)
            if got is not None:
                return got
        x, y, z = c.p
        if c.face == "north" and z > B["cf"] + 3 and y >= B["belt"] - 0.01 and abs(x) < HW - 0.6:
            # the cab's inside wall behind the seats, seen through the glass: a dark bunk curtain in folds
            return ("rubber", 1.8 if math.floor(x) % 3 else 1.2)
        if c.face == "up":
            if abs(y - B["belt"]) < 0.1 and abs(x) < HW - 1.5:
                return ("rubber", 1.4 if math.floor(z) % 4 else 1.0)         # the cab floor, seen through the glass
            return (col, 2.1)
        if c.face == "down":
            return ("rubber", 0)
        t = smooth((y - y0) / (y1 - y0))
        return (col, a + (b - a) * t)
    return P(col, 2, grad=0, rim=0.6, decal=decal)


def window_decal(frame, z0, z1, y0, y1, cut=None, streak=17, door=None):
    """A side window plane (x faces): the frame colour where `cut(y, z)` says it is outside the glass, a dark seal,
    a tinted sun strip, a reflection streak now and then, the rest clear (the riders show)."""
    def decal(c):
        x, y, z = c.p
        k = cut(y, z) if cut else None
        if k == "air":
            return ("raw", CLEAR)
        if c.face not in ("east", "west"):
            return raw(*frame)
        if k:
            return raw(*frame)
        if z < z0 + 1 or z > z1 - 1 or y < y0 + 1 or y > y1 - 1:
            return raw("rubber", 1)
        if y > y1 - 3:
            return raw("tint", 2)
        d = (math.floor(z) - math.floor(y)) % streak
        if d in (0, 1):
            return raw("glass", 3)
        if d == 3:
            return raw("glass", 2)
        return ("raw", CLEAR)
    return Paint(frame[0], 2, noise=0, light=False, decal=decal)


def screen(m, x0, x1, y0, y1, z, tilt=0, frame=("rubber", 1), sun=3, name="windscreen", split=False):
    """The windscreen: a see-through plane, its foot at (y0, z), leaning back by `tilt` degrees (22.5 steps), a seal
    round it, wipers parked along the foot, a tinted sun strip, reflection streaks."""
    h = y1 - y0
    if tilt:
        h = (y1 - y0) / math.cos(math.radians(tilt))

    def decal(c):
        u, v, nu, nv = c.u, c.v, c.nu, c.nv
        if c.face not in ("north", "south"):
            return raw(*frame)
        if u in (0, nu - 1) or v in (0, nv - 1):
            return raw(*frame)
        if split and abs(u - nu / 2) < 1:
            return raw(*frame)                                     # the middle post
        if v <= sun:
            return raw("tint", 2 if v < sun else 3)
        if v == nv - 2 and (2 <= u < nu // 2 - 2 or nu // 2 + 2 <= u < nu - 3):
            return raw("rubber", 0)                                # the wipers
        if c.face == "south":
            return ("raw", CLEAR)                                  # from inside: clear
        d = u + v - round(nu * 0.25)
        if d in (0, 1) and v < nv - 2:
            return raw("glass", 3)
        if d in (5,) and v < nv - 2:
            return raw("glass", 2)
        d2 = u + v - round(nu * 0.7)
        if d2 == 0 and v < nv - 2:
            return raw("glass", 3)
        return ("raw", CLEAR)
    m.box(name, (x0, y0, z), (x1, y0 + h, z + 0.5), Paint("glass", 2, noise=0, light=False, decal=decal),
          rotation=("x", tilt, (0, y0, z)) if tilt else None)


def interior(m, B, x_half, dash_z, seat_z, col_trim="rubber"):
    """What shows through the glass: the dash, the steering wheel on the left, two seats, the bunk curtain."""
    belt, seat = B["belt"], B["seat"]
    m.box("dash", (-x_half, belt - 4, dash_z), (x_half, belt + 1.5, dash_z + 5), P("rubber", 2, rim=0.4,
          decal=lambda c: ("tint", 2.6) if c.face == "up" and abs(c.p[0] + 9) < 3 else None))

    def wheel(c):
        u, v = c.u, c.v
        if c.face not in ("up", "down"):
            return raw("rubber", 1)
        if (v in (0, 5) and 1 <= u <= 4) or (v in (1, 2, 3, 4) and u in (0, 5)):
            return raw("rubber", 2)
        if v in (2, 3) and u in (2, 3):
            return raw("blade", 2)
        return ("raw", CLEAR)
    m.box("steering", (-12, belt + 1, dash_z + 5), (-6, belt + 1.5, dash_z + 11), Paint("rubber", 1, noise=0, light=False, decal=wheel),
          rotation=("x", -22.5, (0, belt + 1, dash_z + 8)))
    seatp = dict(bolster=("rubber", 2), insert=("leather", 1), stitch=("leather", 3))
    for s in (1, -1):
        lo, hi = (min(3.5 * s, 14 * s), seat - 2, seat_z), (max(3.5 * s, 14 * s), seat + 13, seat_z + 3)
        m.box("seat", lo, hi, P("rubber", 2, decal=upholstery(lo=lo, hi=hi, **seatp)))


def mirrors(m, x, y, z, s_arm=4.5, h=11, ramp="rubber", arm=CHROME):
    """A big truck mirror each side on two arms from the A pillar: a tall main glass, a wide-angle one under it."""
    def glass(c):
        if c.face == "south":
            if c.u in (0, c.nu - 1) or c.v in (0, c.nv - 1):
                return (ramp, 1)
            return ("glass", 3 if c.v in (2, 3) else 2)
        return (ramp, 1.6 if c.face != "up" else 2.4)
    for s in (1, -1):
        m.box("mirror_arm", (*sx(s, x, x + s_arm)[:1], y + h - 2, z), (sx(s, x, x + s_arm)[1], y + h - 1, z + 1), arm)
        m.box("mirror_arm", (*sx(s, x, x + s_arm)[:1], y + 1, z), (sx(s, x, x + s_arm)[1], y + 2, z + 1), arm)
        m.box("mirror", (*sx(s, x + s_arm - 0.5, x + s_arm + 1.5)[:1], y, z - 1), (sx(s, x + s_arm - 0.5, x + s_arm + 1.5)[1], y + h, z + 1.5),
              P(ramp, 1, decal=glass))


def steps(m, B, z0, z1, ys=(5, 11), x_in=14, col=None):
    """The entry steps under each door: two treads in a black frame."""
    for s in (1, -1):
        def d(c):
            if c.face == "up":
                return ("blade", 3.2) if math.floor(c.p[2]) % 2 else ("steel", 2.4)
            return ("rubber", 1.4)
        for y in ys:
            m.box("step", (*sx(s, x_in, HW - 0.5)[:1], y, z0), (sx(s, x_in, HW - 0.5)[1], y + 1.5, z1), P("rubber", 1, decal=d))


def lower_cab(m, B, paint, x_core=15, slot=10, arch_top=18.5, y1=None):
    """The cab below the belt (a cab-over): a core between the front wheels, the outer slabs cut round the front
    wheel's arch."""
    cf, cb, cy, fa = B["cf"], B["cb"], B["cy"], B["fa"]
    y1 = y1 or B["belt"]
    m.box("cab_core", (-x_core, cy, cf), (x_core, y1, cb), paint)
    for s in (1, -1):
        xa, xb = sx(s, x_core, HW)
        m.box("cab_side", (xa, cy, cf), (xb, y1, fa - slot), paint)
        m.box("cab_side", (xa, arch_top, fa - slot), (xb, y1, fa + slot), paint)
        m.box("cab_side", (xa, cy, fa + slot), (xb, y1, cb), paint)


def arch_trim(c, B, slot=10, arch_top=18.5):
    """The black trim round the front wheel arch (on the cab's sides), or None."""
    x, y, z = c.p
    if c.face not in ("east", "west"):
        if c.face == "down" and abs(z - B["fa"]) < slot:
            return ("rubber", 0)
        return None
    d = abs(z - B["fa"])
    if d < slot + 1.2 and y < arch_top + 1.2:
        if d > slot - 0.1 or y > arch_top - 0.1:
            return ("rubber", 1.4)
    return None


# --- 한강모터스: the flat-faced city cab-over --------------------------------------------------------------------

def _cab_hangang(m, B, col):
    cf, cb, cy, belt, roof, fa = B["cf"], B["cb"], B["cy"], B["belt"], B["roof"], B["fa"]
    band = ("sapphire", 2.2)

    def extra(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        t = arch_trim(c, B)
        if t:
            return t
        if c.face == "north":
            if 13 <= fy <= 18 and ax < 13:
                if fy in (13, 18) or ax >= 12:
                    return ("rubber", 2.2)                                    # the grille's frame
                return ("rubber", 0.4) if fy % 2 else ("steel", 1.6)          # slats
            if 10 <= fy <= 15 and 13.5 <= ax < 19.5:
                # two square headlamps each side in a black housing
                if 14.5 <= ax < 16.5 and 11 <= fy <= 14:
                    return ("lamp", 3.6 if fy >= 13 else 2.8)
                if 17 <= ax < 19 and 11 <= fy <= 14:
                    return ("lamp", 3.2 if fy >= 13 else 2.6)
                if fy == 10 and 14.5 <= ax < 19:
                    return ("lamp", 2.0) if ax > 17 else ("rubber", 1)
                return ("rubber", 1)
            if 22 <= fy <= 25:
                return ("sapphire", 2.6 if fy == 25 else 2.0)                 # the blue band across the face
            if fy == 21:
                return ("sapphire", 3.2)
            if 28 <= fy <= 30 and ax < 15 and math.floor(x) % 2 == 0:
                return (col, 1.0)                                             # the vent slots under the screen
        if c.face in ("east", "west"):
            if 22 <= fy <= 25:
                return ("sapphire", 2.6 if fy == 25 else 2.0)                 # the band runs along the side
            if fy == 21:
                return ("sapphire", 3.2)
            if math.floor(z) in (cf + 2, cb - 3) and fy > cy + 2:
                return (col, 0.6)                                             # the door seams
            if math.floor(z) == cb - 7 and fy == 28:
                return ("rubber", 1)                                          # the handle
            if fy == 16 and cf + 1 <= z < cf + 3:
                return ("lamp", 2.4)                                          # side repeater
        return None
    paint = body_paint(col, B, extra)
    lower_cab(m, B, paint)

    # the upper cab: the door glass, a solid panel behind it, the roof with its marker lamps
    zw = cb - 12
    for s in (1, -1):
        xa, xb = sx(s, HW - 0.5, HW)
        m.box("side_window", (xa, belt, cf + 1.5), (xb, roof - 2, zw), window_decal((col, 2.6), cf + 2, zw, belt, roof - 2,
              cut=lambda y, z: "frame" if z < cf + 2.5 else None))
    m.box("cab_upper", (-HW, belt, zw), (HW, roof - 2, cb), paint)
    screen(m, -HW + 1, HW - 1, belt, roof - 2.5, cf, split=False)
    for s in (1, -1):
        m.box("a_pillar", (*sx(s, HW - 1.5, HW)[:1], belt, cf), (sx(s, HW - 1.5, HW)[1], roof - 2, cf + 1.5), paint)

    def roof_d(c):
        x, y, z = c.p
        if c.face == "north" and abs(x) < 12 and math.floor(x) % 6 in (0, 1):
            return ("lamp", 3.4)                                              # three marker lamps
        if c.face == "up":
            return (col, 2.1 if math.floor(z) % 6 else 1.7)                   # ribs
        return (col, 2.6)
    m.box("roof", (-HW, roof - 2, cf), (HW, roof, cb), P(col, 2, rim=0.7, decal=roof_d))
    m.box("roof_hatch", (-6, roof, cf + 10), (6, roof + 1, cf + 20), P(col, 2, rim=0.6))

    m.box("grille_recess", (-12.5, 13, cf - 0.5), (12.5, 19, cf), P("rubber", 1, decal=lambda c: extra(c) or ("rubber", 1)))
    for s in (1, -1):
        m.box("lamp_housing", (*sx(s, 14, 19.5)[:1], 10, cf - 1), (sx(s, 14, 19.5)[1], 15.5, cf), P("rubber", 1, decal=lambda c: extra(c) if c.face == "north" else ("rubber", 1.4)))
    emblem(m, "hangang", -3.5, 21.5, cf - 0.5, ("car_white", 3), ("sapphire", 1.8))
    interior(m, B, HW - 1, cf + 1, cb - 15)
    mirrors(m, HW, belt + 3, cf + 2)
    steps(m, B, fa + 11, fa + 17, ys=(4.5, 10))
    m.box("sunvisor", (-HW + 1, roof - 3, cf - 1.5), (HW - 1, roof - 2, cf), P("rubber", 1))


# --- 백두중공업: the tall heavy-duty cab -------------------------------------------------------------------------

def _cab_baekdu(m, B, col):
    cf, cb, cy, belt, roof, fa = B["cf"], B["cb"], B["cy"], B["belt"], B["roof"], B["fa"]
    GW = 12                         # the grille's half width
    G0, G1 = 13, belt + 2           # its foot and top

    def extra(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        t = arch_trim(c, B)
        if t:
            return t
        if c.face == "north":
            if 26 <= fy <= 33 and GW + 1 <= ax < 19.5:
                # tall rectangular headlamps either side of the grille
                if GW + 2 <= ax < 18.5 and 27 <= fy <= 32:
                    if fy >= 31:
                        return ("t5_led", 1.6)                                # a white running light along the top
                    return ("lamp", 3.6 if (ax < 15.5 and fy >= 28) else 2.6)
                return ("rubber", 1)
            if 22 <= fy <= 24 and GW + 2 <= ax < 18.5:
                return ("lamp", 2.4) if ax > 16.5 else ("rubber", 1.2)        # amber indicators
            if fy == belt - 1:
                return ("blade", 3)                                           # a chrome strip under the screen
        if c.face in ("east", "west"):
            if fy == belt - 1 or fy == 15:
                return ("blade", 2.6)                                         # chrome trim lines
            if math.floor(z) in (cf + 2, cb - 14) and fy > cy + 2:
                return (col, 0.6)                                             # the door seams
            if math.floor(z) == cb - 18 and fy == belt - 5:
                return ("rubber", 1)
            if 18 <= fy < belt - 2 and cb - 12 < z < cb - 2:
                # a slatted air intake on the side behind the door
                return ("rubber", 0.6) if fy % 2 else (col, 1.0)
        return None
    paint = body_paint(col, B, extra, a=1.0, b=2.6)
    lower_cab(m, B, paint)

    zw = cb - 16
    for s in (1, -1):
        xa, xb = sx(s, HW - 0.5, HW)
        m.box("side_window", (xa, belt, cf + 1.5), (xb, roof - 3, zw), window_decal((col, 2.4), cf + 2, zw, belt, roof - 3,
              cut=lambda y, z: "frame" if z < cf + 2.5 else None))
    m.box("cab_upper", (-HW, belt, zw), (HW, roof - 3, cb), paint)
    screen(m, -HW + 1, HW - 1, belt + 1, roof - 4, cf, split=True)
    for s in (1, -1):
        m.box("a_pillar", (*sx(s, HW - 1.5, HW)[:1], belt, cf), (sx(s, HW - 1.5, HW)[1], roof - 3, cf + 1.5), paint)
    m.box("screen_sill", (-HW + 1, belt, cf), (HW - 1, belt + 1, cf + 1.5), paint)

    # the raised roof: a step up behind a sun visor
    def roof_d(c):
        x, y, z = c.p
        if c.face == "up":
            return (col, 2.1 if math.floor(z) % 5 else 1.7)
        return (col, lerp(y, roof - 3, roof, 2.2, 2.7))
    m.box("roof", (-HW, roof - 3, cf), (HW, roof, cb), P(col, 2, rim=0.7, decal=roof_d))
    m.box("roof_top", (-HW + 2, roof, cf + 6), (HW - 2, roof + 2, cb - 1), P(col, 2, rim=0.7, decal=roof_d))
    m.box("sunvisor", (-HW + 0.5, roof - 4, cf - 3), (HW - 0.5, roof - 3, cf + 1), P("blacksteel", 2, rim=0.5))

    # the work lamps: a black bar across the roof's front on two posts, four square lamps
    def lamp_bar(c):
        x, y, z = c.p
        if c.face == "north":
            k = (x + 14) % 7
            if 1 <= k < 6 and 1 <= y - (roof + 3) < 4:
                return ("lamp", 3.8 if 2 <= k < 5 and y - (roof + 3) >= 2 else 3.0)
            return ("blacksteel", 1.2)
        return ("blacksteel", 2.6 if c.face == "up" else 1.6)
    m.box("work_lamps", (-14, roof + 3, cf + 3), (14, roof + 8, cf + 6), P("blacksteel", 2, rim=0.5, decal=lamp_bar))
    for s in (1, -1):
        m.box("lamp_post", (*sx(s, 12, 13.5)[:1], roof, cf + 4), (sx(s, 12, 13.5)[1], roof + 3, cf + 5.5), DARKSTEEL)

    # the huge vertical grille: a chrome frame, tall black bars, the emblem on a chrome bar across its top
    def grille(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        if c.face == "north":
            if ax >= GW - 1.2 or fy <= G0 or fy >= G1 - 1:
                return ("blade", 3.4 if fy >= G1 - 1 or x < 0 else 2.6)
            if G1 - 6 <= fy < G1 - 3:
                return ("blade", 3.0)                                          # the bar the emblem sits on
            return ("rubber", 0.3) if math.floor(x) % 2 else ("blacksteel", 2.4 if fy > 20 else 1.8)
        return ("blade", 2.4)
    m.box("grille", (-GW, G0, cf - 1.5), (GW, G1, cf), P("blade", 2, rim=0.5, decal=grille))
    emblem(m, "baekdu", -3.5, G1 - 2, cf - 1.5, ("rubber", 1), ("car_white", 2.4))
    for s in (1, -1):
        m.box("lamp_housing", (*sx(s, GW + 1, 19.5)[:1], 26, cf - 1), (sx(s, GW + 1, 19.5)[1], 34, cf), P("rubber", 1, decal=lambda c: extra(c) if c.face == "north" else ("rubber", 1.4)))

    # the ladder up each side behind the door (rungs cut out of a thin plane), grab handles beside the door
    for s in (1, -1):
        def ladder(c):
            x, y, z = c.p
            if c.face not in ("east", "west"):
                return raw("blade", 2.6)
            zz = z - (cb - 8)
            if zz < 0.8 or zz > 4.2:
                return raw("blade", 3.2 if zz < 0.8 else 2.2)                 # the stiles
            if math.floor(y) % 5 == 0:
                return raw("blade", 3.4)                                       # rungs
            return ("raw", CLEAR)
        m.box("ladder", (*sx(s, HW + 0.25, HW + 0.75)[:1], cy + 2, cb - 8), (sx(s, HW + 0.25, HW + 0.75)[1], roof + 1, cb - 3), Paint("blade", 2, noise=0, light=False, decal=ladder))
        m.box("grab", (*sx(s, HW, HW + 0.75)[:1], 18, cf + 3), (sx(s, HW, HW + 0.75)[1], belt + 6, cf + 4), CHROME)
    interior(m, B, HW - 1, cf + 1, cb - 19)
    mirrors(m, HW, belt + 4, cf + 2, h=13)
    steps(m, B, fa + 11, fa + 17, ys=(3.5, 7.5))


# --- 은하트럭: the sleek high roof -------------------------------------------------------------------------------

def _cab_eunha(m, B, col):
    cf, cb, cy, belt, roof, fa = B["cf"], B["cb"], B["cy"], B["belt"], B["roof"], B["fa"]
    T = math.tan(math.radians(22.5))
    top = roof - 6                                  # the screen's top (the high roof rises over it)
    zt = cf + 1 + (top - belt) * T                  # where the raked screen meets the roof

    def extra(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        t = arch_trim(c, B)
        if t:
            return t
        if c.face == "north":
            # the thin LED eyes: a black slit sweeping up to the corners, a cool white line along its top
            if 13 <= ax < 20 and 24 <= y < 28:
                ey = 24 + (ax - 13) * 0.35
                if ey <= y < ey + 2.2:
                    return ("t5_led", 2.2) if y >= ey + 1.2 else ("rubber", 0.4)
            if ax < 12 and 14 <= fy <= 24:
                # a dark grille of thin horizontal slats with a silver frame line
                if ax >= 11 or fy in (14, 24):
                    return (col, 3.2)
                return ("t5_navy", 0.8) if fy % 3 else ("t5_navy", 2.2)
            if fy < 14:
                return ("t5_navy", lerp(y, cy, 14, 1.4, 2.4))                  # navy lower face
        if c.face in ("east", "west"):
            if fy < 15:
                return ("t5_navy", lerp(y, cy, 15, 1.4, 2.4))                  # navy lower side
            if fy == 15:
                return (col, 3.4)                                              # a bright line over it
            if math.floor(z) in (cf + 3, cb - 14) and fy > cy + 2:
                return (col, 0.8)                                              # door seams
            if math.floor(z) == cb - 18 and fy == belt - 4:
                return ("rubber", 1)
            if fy == 18 and cf + 1 <= z < cf + 4:
                return ("t5_led", 1.4)
        return None
    paint = body_paint(col, B, extra, a=1.6, b=2.9)
    lower_cab(m, B, paint)

    # the upper cab: the raked screen, door glass cut to its line, the high roof stepping round
    zw = cb - 16
    for s in (1, -1):
        xa, xb = sx(s, HW - 0.5, HW)

        def cut(y, z):
            if z < cf + 1 + (y - belt) * T - 0.2:
                return "air"
            if z < cf + 2.2 + (y - belt) * T:
                return "frame"
            return None
        m.box("side_window", (xa, belt, cf + 0.5), (xb, top, zw), window_decal((col, 2.6), cf, zw, belt, top, cut=cut))
    m.box("cab_upper", (-HW, belt, zw), (HW, top, cb), paint)
    screen(m, -HW + 1, HW - 1, belt, top, cf + 1, tilt=22.5)
    m.box("screen_sill", (-HW + 0.5, belt - 0.5, cf), (HW - 0.5, belt + 0.5, cf + 2.5), paint)

    def roof_d(c):
        x, y, z = c.p
        if c.face == "up":
            return (col, 2.1 if abs(x) < HW - 3 else 2.4)
        if c.face == "north":
            return (col, lerp(y, top, roof, 2.0, 2.7))
        return (col, lerp(y, top, roof, 2.2, 2.8))
    rp = P(col, 2, grad=0, rim=0.8, decal=roof_d)
    m.box("roof", (-HW, top, zt - 1), (HW, top + 2, cb), rp)                       # the screen's header
    m.box("roof", (-HW + 1, top + 2, zt + 1), (HW - 1, roof - 1, cb), rp)          # the high roof, rounded in
    m.box("roof", (-HW + 3, roof - 1, zt + 3), (HW - 3, roof, cb), rp)

    # the air deflector: a navy plane rising from the roof's front to above the trailer's front, side extenders
    def defl(c):
        x, y, z = c.p
        if c.face == "up":
            return ("t5_navy", 2.6 if abs(x) < HW - 4 else 3.0)
        return ("t5_navy", 1.6)
    L = (cb - (zt + 4)) / math.cos(math.radians(22.5))
    m.box("deflector", (-HW + 3, roof - 0.5, zt + 4), (HW - 3, roof + 0.5, zt + 4 + L), P("t5_navy", 2, rim=0.6, decal=defl),
          rotation=("x", -22.5, (0, roof - 0.5, zt + 4)))
    hgt = (cb - (zt + 4)) * T
    for s in (1, -1):
        m.box("deflector_side", (*sx(s, HW - 3, HW - 2.5)[:1], roof - 1, cb - 12), (sx(s, HW - 3, HW - 2.5)[1], roof + hgt, cb - 0.5),
              P("t5_navy", 2, decal=lambda c: ("t5_navy", 1.8)))
        # side extenders: thin navy planes off the cab's back corners
        m.box("extender", (*sx(s, HW - 1, HW - 0.5)[:1], belt - 6, cb), (sx(s, HW - 1, HW - 0.5)[1], top + 2, cb + 6),
              P("t5_navy", 2, decal=lambda c: ("t5_navy", 2.4 if c.face in ("east", "west") else 1.6)))

    m.box("grille_face", (-12, 14, cf - 0.5), (12, 25, cf), P(col, 2, decal=lambda c: extra(c) or (col, 2.4)))
    emblem(m, "eunha", -3.5, 31, cf - 0.5, (col, 3.2), ("t5_navy", 1.6))
    interior(m, B, HW - 1, cf + 4, cb - 19)
    mirrors(m, HW, belt + 3, cf + 5, h=11, ramp="t5_navy", arm=P("t5_navy", 2))
    steps(m, B, fa + 11, fa + 17, ys=(4.5, 10))


# --- 태양자동차: the long-bonnet classic -------------------------------------------------------------------------

def _cab_taeyang(m, B, col):
    cf, cb, cy, belt, roof, fa = B["cf"], B["cb"], B["cy"], B["belt"], B["roof"], B["fa"]
    HOOD0, HOOD1 = cf + 1, -24             # the bonnet from the grille to the cab
    HT = 35                                # the bonnet's top
    CW = 18.5                              # the cab's half width (narrower than the fenders)
    C0 = HOOD1                             # the cab's front

    def hood(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        if c.face == "up":
            if ax < 0.75:
                return (col, 1.4)                                              # the centre seam
            if 3 <= ax < 5:
                return (col, 2.6)                                              # a reflection band
            return (col, 2.0)
        if c.face in ("east", "west"):
            if 25 <= fy <= 31 and HOOD0 + 6 < z < HOOD0 + 18 and math.floor(z) % 2 == 0:
                return ("blade", 2.0)                                          # louvres
            if fy == 24:
                return ("blade", 3.2)                                          # a chrome line along
            return (col, lerp(y, 18, HT, 1.4, 2.7))
        return (col, 2.2)
    hp = P(col, 2, grad=0, rim=0.7, decal=hood)
    m.box("hood", (-11, 18, HOOD0), (11, HT, HOOD1), hp)
    m.box("hood_top", (-9, HT, HOOD0 + 1), (9, HT + 1.5, HOOD1), hp)

    # the tall chrome grille: a polished frame, vertical bars, the sun emblem on its top
    def grille(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        if c.face == "north":
            if ax >= 10 or fy <= 15 or fy >= HT:
                return ("blade", 3.6 if fy >= HT or x < 0 else 2.8)
            return ("blade", 3.4 if x < 0 else 3.0) if math.floor(x) % 2 == 0 else ("rubber", 0.6)
        if c.face == "up":
            return ("blade", 3.8)
        return ("blade", 2.6)
    m.box("grille", (-11, 15, cf), (11, HT + 1.5, cf + 1.5), P("blade", 2, rim=0.6, decal=grille))
    emblem(m, "taeyang", -3.5, HT + 7, cf + 1, ("rubber", 1), ("gold", 2.4), size=7)
    m.box("emblem_post", (-0.5, HT + 1, cf + 1), (0.5, HT + 2, cf + 2), CHROME)

    # front fenders over the wheels, round headlamps in chrome pods on them
    for s in (1, -1):
        def fender(c):
            x, y, z = c.p
            if c.face == "up":
                return (col, 2.0)
            if c.face == "down":
                return ("rubber", 0)
            return (col, lerp(y, 12, 26, 1.4, 2.5))
        fp = P(col, 2, grad=0, rim=0.7, decal=fender)
        xa, xb = sx(s, 11, HW)
        m.box("fender", (xa, 24, fa - 10), (xb, 26, fa + 9), fp)
        m.box("fender", (*sx(s, 11, HW - 1)[:1], 13, fa - 12), (sx(s, 11, HW - 1)[1], 26, fa - 10), fp)
        m.box("fender", (*sx(s, 11, HW - 1)[:1], 18, fa + 9), (sx(s, 11, HW - 1)[1], 26, C0 + 2), fp)

        def pod(c):
            x, y, z = c.p
            if c.face == "north":
                r = math.hypot(abs(x) - 15.5, y - 29.5)
                if r < 2.4:
                    return ("lamp", 4 if (r < 1.1 and y > 29) else 3.2)
                if r < 3.0:
                    return ("blade", 3.6)
                return ("blade", 2.6)
            return ("blade", 3.2 if c.face == "up" else 2.4)
        m.box("lamp_pod", (*sx(s, 12.5, 18.5)[:1], 26.5, fa - 9), (sx(s, 12.5, 18.5)[1], 32.5, fa - 6), P("blade", 2, rim=0.6, decal=pod))
        m.box("lamp_stem", (*sx(s, 14.5, 16.5)[:1], 26, fa - 7), (sx(s, 14.5, 16.5)[1], 26.5, fa - 6), CHROME)
        # an amber marker on the fender's front
        m.box("marker", (*sx(s, 17, 19)[:1], 26, fa - 11), (sx(s, 17, 19)[1], 27, fa - 9.5), P("lamp", 3, light=False, glow=True))

    # the cab with its sleeper: square, a two-pane flat screen, a chrome visor, cab lamps over it
    def extra(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        if c.face in ("east", "west"):
            if fy == belt - 2:
                return ("blade", 3.0)                                          # chrome trim
            if math.floor(z) in (C0 + 2, C0 + 16) and fy > cy + 1:
                return (col, 0.6)                                              # the door
            if math.floor(z) == C0 + 13 and fy == belt - 5:
                return ("blade", 3)
            if z > C0 + 18 and 26 <= fy <= 31 and math.floor(z) % 3 == 0:
                return (col, 1.2)                                              # the sleeper's vents
        return None
    paint = body_paint(col, B, extra, a=1.4, b=2.8)
    m.box("cab_lower", (-CW, cy, C0), (CW, belt, cb), paint)
    zw = C0 + 15
    for s in (1, -1):
        xa, xb = sx(s, CW - 0.5, CW)
        m.box("side_window", (xa, belt, C0 + 1.5), (xb, roof - 2, zw), window_decal((col, 2.6), C0 + 2, zw, belt, roof - 2,
              cut=lambda y, z: "frame" if z < C0 + 2.5 else None))
    m.box("cab_upper", (-CW, belt, zw), (CW, roof - 2, cb), paint)
    screen(m, -CW + 1, CW - 1, belt, roof - 3, C0, split=True)
    for s in (1, -1):
        m.box("a_pillar", (*sx(s, CW - 1.5, CW)[:1], belt, C0), (sx(s, CW - 1.5, CW)[1], roof - 2, C0 + 1.5), paint)
    m.box("cowl", (-CW, HT, C0 - 1), (CW, belt, C0), paint)

    def roof_d(c):
        x, y, z = c.p
        if c.face == "north" and math.floor(y) == roof - 1 and abs(x) < 10 and math.floor(x + 10) % 5 in (1, 2):
            return ("lamp", 3.6)                                               # cab marker lamps
        return (col, 2.0 if c.face == "up" else 2.4)
    m.box("roof", (-CW, roof - 2, C0), (CW, roof, cb), P(col, 2, rim=0.7, decal=roof_d))
    m.box("visor", (-CW, roof - 3, C0 - 4), (CW, roof - 2, C0), P("blade", 2, rim=0.5, decal=lambda c: ("blade", 3.4 if c.face == "up" else 2.2)),
          rotation=("x", -22.5, (0, roof - 2, C0)))

    # twin vertical stacks behind the cab's corners: chrome pipes, a slotted heat shield, a slanted cut tip
    for s in (1, -1):
        cyl(m, "stack", (s * (CW - 1.5), cb + 2.5), 3, 16, roof + 12, P("blade", 3, rim=0.3, decal=lambda c: ("blade", 3.6 if c.p[0] * 1 < 0 or c.face == "up" else 2.8)), axis="y")

        def shield(c):
            return ("blade", 3.0) if math.floor(c.p[1]) % 2 else ("rubber", 0.6)
        m.box("stack_shield", (*sx(s, CW - 3.5, CW + 0.5)[:1], roof - 12, cb + 4), (sx(s, CW - 3.5, CW + 0.5)[1], roof - 1, cb + 4.5), P("blade", 2, decal=shield))
        m.box("stack_bracket", (*sx(s, CW - 2.5, CW - 0.5)[:1], roof - 6, cb - 0.5), (sx(s, CW - 2.5, CW - 0.5)[1], roof - 5, cb + 1.5), CHROME)
    interior(m, B, CW - 1, C0 + 1, C0 + 12)
    mirrors(m, CW, belt + 3, C0 + 2)
    steps(m, B, C0 + 2, C0 + 10, ys=(8.5, 12.5), x_in=CW - 4)


# --- 바람기계: the low sporty wedge ------------------------------------------------------------------------------

def _cab_baram(m, B, col):
    cf, cb, cy, belt, roof, fa = B["cf"], B["cb"], B["cy"], B["belt"], B["roof"], B["fa"]
    zt = cf + 1 + (roof - 2 - belt)          # where the 45 degree screen meets the roof

    def extra(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        t = arch_trim(c, B)
        if t:
            return t
        if c.face == "north":
            if fy < 14:
                return ("rubber", lerp(y, cy, 14, 1.2, 2.2))                   # black lower face
            # slim LED lamps: a sharp slit at the corners, a green-black grille between
            if 16 <= fy <= 18 and 12 <= ax < 20:
                return ("t5_led", 2.2) if fy == 18 or ax > 17 else ("rubber", 0.4)
            if 14 <= fy <= 20 and ax < 11:
                return ("rubber", 0.4) if (math.floor(x) + fy) % 2 else ("rubber", 1.8)   # mesh
            if fy == belt - 1:
                return ("rubber", 1.6)
        if c.face in ("east", "west"):
            if fy < 14:
                return ("rubber", lerp(y, cy, 14, 1.2, 2.2))
            if fy == 14:
                return ("t5_led", 0.6)
            # a black sweep rising from the front wheel to the back
            if y < 14 + (z - (fa + 10)) * 0.35 and z > fa + 10:
                return ("rubber", 1.8)
            if math.floor(z) in (cf + 3, cb - 3) and fy > cy + 2:
                return (col, 0.6)
            if math.floor(z) == cb - 7 and fy == belt - 4:
                return ("rubber", 1)
        return None
    paint = body_paint(col, B, extra, a=1.5, b=2.9)
    lower_cab(m, B, paint)

    # the 45 degree screen, the door glass cut to its line, a short black roof with a spoiler
    for s in (1, -1):
        xa, xb = sx(s, HW - 0.5, HW)

        def cut(y, z):
            if z < cf + 1 + (y - belt) - 0.2:
                return "air"
            if z < cf + 2.4 + (y - belt):
                return "frame"
            return None
        m.box("side_window", (xa, belt, cf + 0.5), (xb, roof - 2, cb - 12), window_decal(("rubber", 2), cf, cb - 12, belt, roof - 2, cut=cut, streak=13))
    screen(m, -HW + 1, HW - 1, belt, roof - 2, cf + 1, tilt=45, frame=("rubber", 2), sun=2)
    m.box("screen_sill", (-HW + 0.5, belt - 0.5, cf), (HW - 0.5, belt + 0.5, cf + 2.5), paint)

    def roof_d(c):
        x, y, z = c.p
        if c.face == "up":
            return ("rubber", 2.8 if abs(x) < HW - 2 else 3.2)
        return ("rubber", 2.2)
    m.box("roof", (-HW, roof - 2, zt - 1), (HW, roof, cb), P("rubber", 2, rim=0.8, decal=roof_d))
    # a roof spoiler: a green blade rising towards the back, on two black fins
    m.box("spoiler", (-HW + 2, roof + 2.5, cb - 12), (HW - 2, roof + 3.5, cb), P(col, 2, rim=0.7, decal=lambda c: (col, 2.1 if c.face == "up" else 1.6)),
          rotation=("x", -22.5, (0, roof + 2.5, cb)))
    for s in (1, -1):
        m.box("spoiler_fin", (*sx(s, HW - 4, HW - 3)[:1], roof, cb - 10), (sx(s, HW - 4, HW - 3)[1], roof + 4, cb), P("rubber", 2))
    # the rear quarter behind the door glass: green up to a black band under the roof (the sleeper)
    def quarter(c):
        x, y, z = c.p
        if c.face in ("east", "west", "south") and y > roof - 7:
            return ("rubber", 2.2 if math.floor(y) != roof - 7 else 1.0)
        if c.face in ("east", "west") and math.floor(z) == cb - 12:
            return (col, 0.8)
        return None
    m.box("cab_upper", (-HW, belt, cb - 12), (HW, roof - 2, cb), body_paint(col, B, lambda c: quarter(c) or extra(c), a=1.5, b=2.9))
    m.box("grille_face", (-11, 14, cf - 0.5), (11, 21, cf), P("rubber", 1, decal=lambda c: extra(c) or ("rubber", 1)))
    for s in (1, -1):
        m.box("lamp_slit", (*sx(s, 12, 20)[:1], 16, cf - 0.5), (sx(s, 12, 20)[1], 19, cf), P("rubber", 1, decal=lambda c: extra(c) or ("rubber", 1)))
    emblem(m, "baram", -3.5, 28, cf - 0.5, (col, 2.6), ("rubber", 0.6))
    interior(m, B, HW - 1, cf + 3, cb - 16)
    mirrors(m, HW, belt + 2, cf + 4, h=9, ramp=col, arm=P("rubber", 2))
    steps(m, B, fa + 11, fa + 17, ys=(4,))


CABS = {"hangang": _cab_hangang, "baekdu": _cab_baekdu, "eunha": _cab_eunha, "taeyang": _cab_taeyang, "baram": _cab_baram}


# ================================================================================================
# The trailers: one frame template, eight loads
# ================================================================================================

def trailer_kit(kind):
    parts = {"cargo_flat": ("tarp",), "cold_wing": ("wing_l", "wing_r"), "tank_round": ("tank",), "tank_iso": ("tank",)}.get(kind, ())
    kit = FineKit(f"truck5_box_{kind}", parts, scale=SCALE)
    m = kit.body
    skeletal = kind in ("cargo_container", "tank_iso")
    _frame(m, skeletal=skeletal)
    LOADS[kind](kit)
    m.display = _held_display(m)
    for ctx in ("thirdperson_righthand", "firstperson_righthand", "firstperson_lefthand", "ground", "gui"):
        m.display[ctx] = dict(m.display[ctx])
        m.display[ctx]["scale"] = [round(v * 2.0 / SCALE * 0.6, 3) for v in m.display[ctx]["scale"]]
    return kit


_TKITS = {}


def _tkit(kind):
    if kind not in _TKITS:
        _TKITS[kind] = trailer_kit(kind)
    return _TKITS[kind]


def _frame(m, skeletal=False):
    """The frame every trailer shares: the deck (or, skeletal, two side beams and cross members with twist locks), the
    kingpin plate and pin, the main beams, the landing legs, three axles with mudguards and flaps, side guards, the
    rear bar with its lights."""
    m.group("frame")
    # main beams (I-beams: a lit lower flange)
    def beam(c):
        if c.face in ("east", "west"):
            return ("iron", 2.6) if math.floor(c.p[1]) == 13 else ("iron", 1.4)
        return ("iron", 1.0 if c.face == "down" else 2.2)
    for s in (1, -1):
        m.box("beam", (*sx(s, 4, 8)[:1], 13, -TRL + 3), (sx(s, 4, 8)[1], DECK0 - 1, TRL - 3), P("iron", 2, rim=0.4, decal=beam))
    # the upper coupler plate and the kingpin
    m.box("coupler", (-14, DECK0 - 1, -TRL + 2), (14, DECK0, KINGPIN_Z + 14), P("iron", 2, rim=0.3))
    m.box("kingpin", (-1.25, DECK0 - 3, KINGPIN_Z - 1.25), (1.25, DECK0 - 1, KINGPIN_Z + 1.25), P("blade", 2))

    if not skeletal:
        # the deck: a steel side rail painted with red/white contour tape and amber marker lamps
        def deck(c):
            x, y, z = c.p
            if c.face in ("east", "west"):
                fy = math.floor(y)
                if fy == DECK0 + 1 and math.floor(z + TRL) % 24 == 10:
                    return ("lamp", 3.6)                                       # amber side markers
                if fy == DECK0 + 1:
                    k = math.floor(z + TRL) // 6
                    return ("signal_red", 2.0) if k % 2 else ("car_white", 3.2)    # contour tape
                return ("iron", 2.4 if fy == DECK1 - 1 else 1.6)
            if c.face == "up":
                return ("wood", 2.2 + (0.4 if math.floor(x / 4) % 2 else 0)) if abs(x) < HW - 1 else ("iron", 2.6)
            if c.face == "north":
                return ("iron", 1.8)
            if c.face == "south":
                return ("iron", 1.6)
            return ("iron", 1)
        m.box("deck", (-HW, DECK0, -TRL), (HW, DECK1, TRL), P("iron", 2, rim=0.5, decal=deck))
    else:
        # skeletal: two outer beams, cross members, twist locks at the corners
        def rail(c):
            x, y, z = c.p
            if c.face in ("east", "west"):
                if math.floor(z + TRL) % 24 == 10 and math.floor(y) == DECK0 + 1:
                    return ("lamp", 3.6)
                return ("iron", 2.4 if math.floor(y) == DECK1 - 1 else 1.6)
            return ("iron", 2.6 if c.face == "up" else 1.4)
        for s in (1, -1):
            m.box("side_beam", (*sx(s, HW - 3, HW)[:1], DECK0, -TRL), (sx(s, HW - 3, HW)[1], DECK1, TRL), P("iron", 2, rim=0.5, decal=rail))
        for z in (-TRL, -40, 0, 40, TRL - 3):
            m.box("cross_member", (-HW + 3, DECK0, z), (HW - 3, DECK1 - 0.5, z + 3), IRON)
        for zz in (-TRL + 1, TRL - 2):
            for s in (1, -1):
                m.box("twist_lock", (*sx(s, HW - 2.5, HW - 0.5)[:1], DECK1, zz - 1), (sx(s, HW - 2.5, HW - 0.5)[1], DECK1 + 1, zz + 1),
                      P("hazard", 1))

    # landing legs: two telescopic legs with feet, a cross brace, the crank on the left
    def leg(c):
        x, y, z = c.p
        if c.face in ("east", "west", "north", "south"):
            if math.floor(y) in (16, 17):
                return ("hazard", 1.6)                                           # a yellow band
            return ("iron", 2.4 if c.face in ("north", "west") else 1.8)
        return ("iron", 2.6)
    for s in (1, -1):
        m.box("leg", (*sx(s, 12.5, 15.5)[:1], 4, LEGS_Z - 1.5), (sx(s, 12.5, 15.5)[1], DECK0, LEGS_Z + 1.5), P("iron", 2, rim=0.5, decal=leg))
        m.box("leg_inner", (*sx(s, 13, 15)[:1], 1, LEGS_Z - 1), (sx(s, 13, 15)[1], 4, LEGS_Z + 1), P("steel", 3))
        m.box("leg_foot", (*sx(s, 11.5, 16.5)[:1], 0, LEGS_Z - 2.5), (sx(s, 11.5, 16.5)[1], 1, LEGS_Z + 2.5), IRON)
    m.box("leg_brace", (-12.5, 10, LEGS_Z - 0.5), (12.5, 11, LEGS_Z + 0.5), IRON)
    m.box("leg_crank", (-18.5, 12, LEGS_Z - 0.5), (-15.5, 13, LEGS_Z + 0.5), P("blacksteel", 2))

    # the three axles with their hangers, a mudguard over them each side, a flap behind
    for a in T_AXLES:
        m.box("axle", (-9, 7, a - 1.25), (9, 9, a + 1.25), DARKSTEEL)
    for s in (1, -1):
        def guard(c):
            x, y, z = c.p
            if c.face == "up":
                return ("blacksteel", 2.4)
            if c.face in ("east", "west") and math.floor(z) % 18 == 4 and math.floor(y) >= 17:
                return ("signal_red", 2.0)                                       # reflectors
            return ("blacksteel", 1.6)
        m.box("mudguard", (*sx(s, 8.5, HW)[:1], 17, T_AXLES[0] - 10), (sx(s, 8.5, HW)[1], 18, T_AXLES[2] + 10), P("blacksteel", 2, rim=0.4, decal=guard))

        def flap(c):
            return ("rubber", 0.5) if c.face == "south" and math.floor(c.p[1]) in (4, 5) else ("rubber", 1.3)
        m.box("mudflap", (*sx(s, 9, HW - 0.5)[:1], 3, T_AXLES[2] + 9.5), (sx(s, 9, HW - 0.5)[1], 17, T_AXLES[2] + 10.25), P("rubber", 1, decal=flap))

        # side guard: two bright rails on a cut-out plane between the legs and the wheels
        def side_guard(c):
            x, y, z = c.p
            if c.face in ("east", "west"):
                fy = math.floor(y)
                if fy in (8, 9, 14, 15):
                    return raw("blade", 3 if fy in (9, 15) else 2.2)
                if math.floor(z - (LEGS_Z + 4)) % 20 in (0, 1) and fy >= 8:
                    return raw("iron", 2)
                return ("raw", CLEAR)
            return raw("blade", 2) if c.nu <= 1 or c.nv <= 1 else ("raw", CLEAR)
        m.box("side_guard", (*sx(s, HW - 1, HW - 0.5)[:1], 8, LEGS_Z + 4), (sx(s, HW - 1, HW - 0.5)[1], DECK0, T_AXLES[0] - 11),
              Paint("blade", 2, noise=0, light=False, decal=side_guard))

    # the rear: an underrun bar striped red and white, the light bar with its lamps and the plate
    def rear(c):
        x, y, z = c.p
        ax = abs(x)
        if c.face == "south":
            if 11 <= ax < 19 and y >= 11:
                if ax < 13.5:
                    return ("signal_red", 2.6 if y > 12.5 else 1.6)
                if ax < 16:
                    return ("lamp", 3.4) if y > 12.5 else ("signal_red", 1.6)
                return ("car_white", 3.0) if y > 12.5 else ("signal_red", 2.2)
            if ax < 4.5 and y >= 10.5:
                got = plate(math.floor(x + 4.5), 14 - math.floor(y), 9, 4)
                if got:
                    return got
            return ("iron", 1.4)
        return ("iron", 2.4 if c.face == "up" else 1.8)
    m.box("light_bar", (-19, 10, TRL - 2), (19, 15, TRL), P("iron", 2, rim=0.5, decal=rear))

    def underrun(c):
        x, y = c.p[0], c.p[1]
        if c.face == "south":
            return ("signal_red", 2.0) if (math.floor(x) // 3) % 2 else ("car_white", 3.0)
        return ("iron", 2)
    m.box("underrun", (-17, 4, TRL - 1), (17, 7.5, TRL + 0.5), P("iron", 2, decal=underrun))
    for s in (1, -1):
        m.box("underrun_post", (*sx(s, 9, 11)[:1], 7.5, TRL - 3), (sx(s, 9, 11)[1], 13, TRL - 1), IRON)


# --- the loads ---------------------------------------------------------------------------------------------

def _corrugated(ramp, z0, z1, y0, y1, pitch=3, lo=1.6, hi=2.8, post=None):
    """A ribbed box wall: lit ribs every `pitch` px along it, top and bottom rails, corner posts."""
    def decal(c):
        x, y, z = c.p
        fy = math.floor(y)
        if c.face in ("east", "west"):
            if z < z0 + 1.5 or z > z1 - 1.5:
                return (ramp, 2.6 if c.face == "west" else 2.0)
            if fy >= y1 - 2 or fy <= y0 + 1:
                return (ramp, 3.0 if fy >= y1 - 1 else 2.2)
            k = math.floor(z) % pitch
            return (ramp, hi if k == 0 else lo + 0.4 if k == 1 else lo)
        return None
    return decal


def _load_cargo_flat(kit):
    """A flatbed: stake pockets along the deck, a steel headboard, and the load under a tarp (part `tarp`): three
    lumpy stacks lashed with yellow straps."""
    m = kit.body

    def head(c):
        x, y, z = c.p
        if c.face in ("north", "south"):
            return ("blade", 2.8) if math.floor(x) % 4 == 0 or math.floor(y) % 6 == 0 else ("steel", 2.6)
        return ("steel", 3)
    m.box("headboard", (-HW + 0.5, DECK1, -TRL), (HW - 0.5, 48, -TRL + 2), P("steel", 3, rim=0.6, decal=head))
    for s in (1, -1):
        for k in range(8):
            z = -TRL + 14 + k * 21
            m.box("stake", (*sx(s, HW - 0.75, HW + 0.25)[:1], DECK0 + 0.5, z), (sx(s, HW - 0.75, HW + 0.25)[1], DECK1 + 3, z + 1.5), IRON)
    t = kit["tarp"]
    stacks = [(-TRL + 3, -30, 44), (-28, 26, 38), (28, TRL - 4, 42)]

    def tarp(c):
        x, y, z = c.p
        fy = math.floor(y)
        for (z0, z1, top) in stacks:
            if z0 <= z <= z1:
                break
        straps = any(abs(z - zz) < 0.9 for zz in range(-TRL + 14, TRL, 21))
        if straps:
            return ("hazard", 1.8 if c.face == "up" else 1.2)                # the lashing straps
        if c.face == "up":
            g = h3(math.floor(x / 3), 0, math.floor(z / 4), 5)
            return ("t5_tarp", 2.6 + (0.4 if g < 0.3 else 0) - (0.4 if abs(x) > HW - 3 else 0))
        if c.face in ("east", "west"):
            if fy <= DECK1 + 1:
                return ("t5_tarp", 1.0)                                       # the hem, tucked
            if math.floor(z) % 9 == 0:
                return ("t5_tarp", 1.4)                                       # folds
            return ("t5_tarp", lerp(y, DECK1, 44, 1.6, 2.4))
        return ("t5_tarp", 1.8)
    tp = P("t5_tarp", 2, rim=0.5, decal=tarp)
    for (z0, z1, top) in stacks:
        t.box("tarp", (-HW + 1, DECK1, z0), (HW - 1, top - 1.5, z1), tp)
        t.box("tarp_top", (-HW + 2.5, top - 1.5, z0 + 1), (HW - 2.5, top, z1 - 1), tp)


def _load_cargo_container(kit):
    """A 40-foot shipping container on the skeletal frame: corrugated sides, corner castings, the doors at the back
    with their locking bars. Neutral grey (its own ramp)."""
    m = kit.body
    Y0, Y1 = DECK1 + 1, DECK1 + 1 + 42
    side = _corrugated("t5_box", -TRL + 1, TRL - 1, Y0, Y1, pitch=4)

    def decal(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        corner = (ax > HW - 2.5 and (z < -TRL + 3.5 or z > TRL - 3.5)) and (fy <= Y0 + 1 or fy >= Y1 - 2)
        if corner and c.face != "up":
            return ("iron", 2.0) if c.face in ("east", "west", "south", "north") and math.floor(y) % 2 else ("iron", 1.4)
        got = side(c)
        if got:
            return got
        if c.face == "up":
            return ("t5_box", 3.0 if math.floor(z) % 6 else 2.4)
        if c.face == "south":
            # the doors: two leaves, four locking bars, the hinges along the edges
            if ax < 0.6:
                return ("t5_box", 0.8)
            if any(abs(ax - b) < 0.6 for b in (4.5, 15)):
                return ("blade", 2.6 if fy % 8 else 1.4)
            if 22 + Y0 - DECK1 <= fy <= 24 + Y0 - DECK1 and (abs(ax - 4.5) < 1.6 or abs(ax - 15) < 1.6):
                return ("hazard", 1.4)                                         # the handles
            if fy <= Y0 + 1 or fy >= Y1 - 2 or ax > HW - 1.5:
                return ("t5_box", 2.4)
            return ("t5_box", 2.0 if math.floor(y) % 5 == 0 else 1.7)
        if c.face == "north":
            return ("t5_box", 1.8 if math.floor(x) % 4 else 2.4)
        return ("t5_box", 1)
    m.box("container", (-HW + 0.25, Y0, -TRL + 0.5), (HW - 0.25, Y1, TRL - 0.5), P("t5_box", 2, grad=0, rim=0.6, decal=decal))


def _reefer_wall(c, Y0, Y1, z0, z1):
    """The white reefer box's walls: smooth panels with a faint seam every 12 px, rails, a blue pin line low."""
    x, y, z = c.p
    fy = math.floor(y)
    if c.face in ("east", "west"):
        if z < z0 + 1.5 or z > z1 - 1.5:
            return ("blade", 2.8 if c.face == "west" else 2.2)
        if fy >= Y1 - 2:
            return ("blade", 3.0 if fy == Y1 - 1 else 2.4)
        if fy <= Y0 + 1:
            if math.floor(z + TRL) % 24 == 10 and fy == Y0 + 1:
                return ("lamp", 3.6)
            return ("blade", 2.2)
        if fy == Y0 + 4:
            return ("sapphire", 2.2)
        if math.floor(z - z0) % 24 == 0:
            return ("t5_reefer", 1.8)
        return ("t5_reefer", lerp(y, Y0, Y1, 2.0, 3.0))
    if c.face == "up":
        return ("t5_reefer", 3.2 if math.floor(z) % 8 else 2.6)
    return None


def _rear_doors(c, Y0, Y1, ramp, step=2.4):
    """Two rear doors with locking bars and hinges, a rubber seal round them (on south faces), or None."""
    if c.face != "south":
        return None
    x, y, z = c.p
    ax, fy = abs(x), math.floor(y)
    if ax > HW - 1.5 or fy >= Y1 - 2 or fy <= Y0:
        return ("blade", 2.6)
    if ax < 0.6:
        return ("rubber", 1)
    if any(abs(ax - b) < 0.6 for b in (5, 15)):
        return ("blade", 3.0 if fy % 10 else 1.6)
    if fy == Y0 + 16 and (abs(ax - 5) < 1.8 or abs(ax - 15) < 1.8):
        return ("blade", 3.4)
    if ax > HW - 2.6 and fy % 9 in (2, 3):
        return ("iron", 1.4)                                                    # hinges
    return (ramp, step)


def _load_cold_box(kit):
    """냉동 박스: a white insulated box, the refrigeration unit on its front wall (a grey case, a fan grille, vents
    that breathe out the cold), rear doors."""
    m = kit.body
    Y0, Y1, Z0 = DECK1, DECK1 + 42, -TRL + 4

    def decal(c):
        return _rear_doors(c, Y0, Y1, "t5_reefer", 3.0) or _reefer_wall(c, Y0, Y1, Z0, TRL) or ("t5_reefer", 2.0)
    m.box("box", (-HW, Y0, Z0), (HW, Y1, TRL), P("t5_reefer", 2, grad=0, rim=0.6, decal=decal))

    def unit(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        if c.face == "north":
            r = math.hypot(x - 6.5, y - 47)
            if r < 6:
                if r < 1.5:
                    return ("blade", 3)
                return ("rubber", 0.6) if (math.floor(r * 2) % 2) else ("steel", 1.6)    # the fan grille
            if -16 < x < -2 and 37 <= fy <= 55 and fy % 2 == 0:
                return ("steel", 1.2)                                          # vents
            if fy == 33 or fy == 57:
                return ("steel", 3.2)
            if -15 < x < -10 and 34 <= fy <= 35:
                return ("signal_green", 1.2)                                   # a status lamp
            return ("steel", lerp(y, 32, 58, 2.2, 3.0))
        if c.face == "up":
            return ("steel", 3.2)
        return ("steel", 2.2 if fy % 4 else 1.6)
    m.box("reefer_unit", (-17, 32, -TRL), (17, 58, Z0), P("steel", 3, grad=0, rim=0.6, decal=unit))
    m.box("reefer_tank", (-16, 12, -24), (-9, 17.5, -8), P("steel", 2, decal=lambda c: ("steel", 3 if c.face == "up" else 2)))


def _load_cold_wing(kit):
    """냉장 윙바디: a white wing body. The body holds the floor, low drop sides, the front bulkhead, the rear frame
    with doors and the roof's ridge beam; the two wings (each a side wall with its roof half: parts `wing_l`,
    `wing_r`) swing up about the ridge (x = 0, y = WING_Y) to load from the sides."""
    m = kit.body
    Y0, Y1 = DECK1, DECK1 + 42
    Z0, Z1 = -TRL + 1, TRL
    # the drop sides along the floor (aluminium), the bulkhead, the rear frame, the ridge beam
    for s in (1, -1):
        def gate(c):
            x, y, z = c.p
            if c.face in ("east", "west"):
                if math.floor(z - Z0) % 28 == 0:
                    return ("blade", 2.0)
                return ("blade", 3.0 if math.floor(y) == Y0 + 5 else 2.4)
            return ("blade", 3.2)
        m.box("drop_side", (*sx(s, HW - 1, HW)[:1], Y0, Z0 + 2), (sx(s, HW - 1, HW)[1], Y0 + 6, Z1 - 2), P("blade", 2, rim=0.5, decal=gate))

    def bulk(c):
        return _reefer_wall(c, Y0, Y1, Z0, Z1) or (("t5_reefer", 2.6) if c.face == "north" else ("t5_reefer", 2.2))
    m.box("bulkhead", (-HW, Y0, Z0), (HW, Y1, Z0 + 2), P("t5_reefer", 2, grad=0, rim=0.6, decal=bulk))

    def rear(c):
        return _rear_doors(c, Y0, Y1, "t5_reefer", 3.0) or ("blade", 2.6)
    m.box("rear_frame", (-HW, Y0, Z1 - 2), (HW, Y1, Z1), P("t5_reefer", 2, grad=0, rim=0.6, decal=rear))
    m.box("ridge", (-1.5, Y1 - 1, Z0 + 2), (1.5, Y1 + 1, Z1 - 2), P("blade", 2, rim=0.5))
    # a corner post at each end (the wings close against them)
    for s in (1, -1):
        for zz in (Z0 + 2, Z1 - 4):
            m.box("post", (*sx(s, HW - 1.5, HW)[:1], Y0 + 6, zz), (sx(s, HW - 1.5, HW)[1], Y1, zz + 2), CHROME)
    for s, part in ((-1, "wing_l"), (1, "wing_r")):
        w = kit[part]

        def wall(c, s=s):
            x, y, z = c.p
            fy = math.floor(y)
            if c.face in ("east", "west"):
                if fy >= Y1 - 2:
                    return ("blade", 3.0)
                if fy <= Y0 + 6:
                    return ("rubber", 1.0)                                     # the seal along the wing's foot
                if fy <= Y0 + 8:
                    return ("blade", 2.6 if fy == Y0 + 8 else 1.8)             # its bottom rail
                if fy == Y0 + 10:
                    return ("sapphire", 2.2)                                   # a blue pin line
                if math.floor(z - Z0) % 28 == 0:
                    return ("t5_reefer", 1.8)
                return ("t5_reefer", lerp(y, Y0, Y1, 2.0, 3.0))
            if c.face == "up":
                return ("t5_reefer", 3.2 if math.floor(z) % 8 else 2.6)
            if c.face == "down":
                return ("t5_reefer", 1.6)
            return ("blade", 2.4)
        wp = P("t5_reefer", 2, grad=0, rim=0.5, decal=wall)
        w.box("wing_side", (*sx(s, HW - 1, HW)[:1], Y0 + 6, Z0 + 2), (sx(s, HW - 1, HW)[1], Y1 - 1, Z1 - 2), wp)
        w.box("wing_roof", (*sx(s, 1.5, HW)[:1], Y1 - 1, Z0 + 2), (sx(s, 1.5, HW)[1], Y1 + 0.5, Z1 - 2), wp)
        # the hydraulic ram's bracket under the roof edge
        w.box("wing_rail", (*sx(s, HW - 2.5, HW - 1)[:1], Y1 - 3, Z0 + 2), (sx(s, HW - 2.5, HW - 1)[1], Y1 - 1, Z1 - 2), CHROME)


WING_Y = DECK1 + 42


def _armour_plates(c, Y0, Y1, z0, z1, ramp="t5_armor"):
    """Armour: riveted plates (a rivet row along each seam), a darker band low, rails."""
    x, y, z = c.p
    fy = math.floor(y)
    if c.face in ("east", "west"):
        if z < z0 + 1.5 or z > z1 - 1.5:
            return (ramp, 2.8 if c.face == "west" else 2.2)
        if fy >= Y1 - 2 or fy <= Y0 + 1:
            return (ramp, 2.8 if fy >= Y1 - 1 else 1.6)
        pz = (z - z0) % 20
        py = (y - Y0) % 14
        if pz < 0.6 or py < 0.6:
            return (ramp, 1.0)                                                   # plate seams
        if (pz < 2.2 or py < 2.2) and (math.floor(z) + math.floor(y)) % 3 == 0:
            return (ramp, 3.2)                                                   # rivets
        return (ramp, lerp(y, Y0, Y1, 1.6, 2.6))
    if c.face == "up":
        return (ramp, 2.8 if math.floor(z) % 10 else 2.2)
    return None


def _load_vault_armor(kit):
    """장갑 박스: a dark grey armoured box of riveted plates, armoured corner posts, a big lock plate on the rear
    doors, slit vents, the beacon's plinth on the roof's front (truck5_beacon goes on it)."""
    m = kit.body
    Y0, Y1, Z0 = DECK1, DECK1 + 40, -TRL + 6

    def decal(c):
        x, y, z = c.p
        if c.face == "south":
            got = _rear_doors(c, Y0, Y1, "t5_armor", 2.0)
            return got
        got = _armour_plates(c, Y0, Y1, Z0, TRL)
        if got:
            return got
        if c.face == "north":
            if 22 <= y - Y0 < 26 and abs(x) < 12 and math.floor(x) % 2 == 0:
                return ("rubber", 0.6)                                         # vents
            return ("t5_armor", 2.0)
        return ("t5_armor", 1)
    m.box("box", (-HW, Y0, Z0), (HW, Y1, TRL - 1), P("t5_armor", 2, grad=0, rim=0.6, decal=decal))
    for s in (1, -1):
        for zz in (Z0 - 1, TRL - 3):
            m.box("corner_post", (*sx(s, HW - 1.5, HW + 0.5)[:1], Y0, zz), (sx(s, HW - 1.5, HW + 0.5)[1], Y1 + 0.5, zz + 3),
                  P("iron", 2, rim=0.6, decal=lambda c: ("iron", 2.6 if math.floor(c.p[1]) % 6 else 3.2)))

    def lock(c):
        x, y, z = c.p
        if c.face == "south":
            r = math.hypot(x, y - (Y0 + 18))
            if r < 3.2:
                if r < 1:
                    return ("rubber", 0)
                a = math.atan2(y - (Y0 + 18), x)
                return ("blade", 3.6 if (a * 8 / (2 * math.pi)) % 1 < 0.5 else 2.6)   # the dial
            if abs(abs(x) - 5) < 0.7 and abs(y - (Y0 + 9)) < 0.7 or abs(abs(x) - 5) < 0.7 and abs(y - (Y0 + 27)) < 0.7:
                return ("blade", 3.8)                                          # bolts
            if 2 <= abs(x) <= 7 and abs(y - (Y0 + 18)) < 1:
                return ("blade", 3.0)                                          # the bars from the dial
            return ("iron", 2.6)
        return ("iron", 2.0)
    m.box("lock_plate", (-7, Y0 + 7, TRL - 1), (7, Y0 + 29, TRL + 0.5), P("iron", 2, rim=0.7, decal=lock))
    m.box("beacon_plinth", (-3, Y1, Z0 + 4), (3, Y1 + 1, Z0 + 10), P("iron", 2, rim=0.5))
    # small armoured inspection window either side at the front
    for s in (1, -1):
        m.box("port", (*sx(s, HW, HW + 0.5)[:1], Y0 + 24, Z0 + 8), (sx(s, HW, HW + 0.5)[1], Y0 + 29, Z0 + 16),
              P("iron", 2, decal=lambda c: ("tint", 1.2) if c.face in ("east", "west") and 1 < c.u < c.nu - 2 and 1 < c.v < c.nv - 2 else ("iron", 2.4)))


def _load_vault_cash(kit):
    """현금 수송: a shorter, rounded armoured body (its corners and roof stepped round), small dark windows, a
    yellow-black bumper band, two beacon plinths on the roof (front left, front right)."""
    m = kit.body
    Y0, Y1, Z0, Z1 = DECK1, DECK1 + 36, -TRL + 30, TRL - 1

    def decal(c):
        x, y, z = c.p
        fy = math.floor(y)
        if c.face == "south":
            return _rear_doors(c, Y0, Y1 - 3, "t5_armor", 2.4) or ("t5_armor", 2.4)
        if c.face in ("east", "west") and fy in (Y0 + 2, Y0 + 3):
            return ("hazard", 1.6) if (math.floor(z) // 3) % 2 else ("rubber", 0.8)   # the hazard band
        if c.face in ("east", "west") and Y0 + 22 <= fy <= Y0 + 26 and (z - Z0) % 30 > 10 and (z - Z0) % 30 < 18:
            return ("tint", 1.4 if fy < Y0 + 26 else 2.4)                       # small dark windows
        got = _armour_plates(c, Y0, Y1, Z0, Z1)
        if got:
            return got
        if c.face == "north":
            return ("t5_armor", 2.2)
        return ("t5_armor", 1)
    dp = P("t5_armor", 2, grad=0, rim=0.7, decal=decal)
    # the body in three nested boxes: the corners and the roof edges stepped round
    m.box("body", (-HW + 2, Y0, Z0), (HW - 2, Y1, Z1), dp)
    m.box("body", (-HW, Y0, Z0 + 2), (HW, Y1 - 3, Z1 - 2), dp)
    m.box("body", (-HW + 1, Y0, Z0 + 1), (HW - 1, Y1 - 1.5, Z1 - 1), dp)
    m.box("roof_cap", (-HW + 5, Y1, Z0 + 3), (HW - 5, Y1 + 1, Z1 - 3), dp)
    for s in (1, -1):
        m.box("beacon_plinth", (*sx(s, 10, 16)[:1], Y1 + 1, Z0 + 3), (sx(s, 10, 16)[1], Y1 + 2, Z0 + 9), P("iron", 2, rim=0.5))
    # the open deck ahead of the body: a spare wheel lying flat and a locked tool chest
    m.box("tool_chest", (-HW + 1, DECK1, Z0 - 14), (HW - 1, DECK1 + 10, Z0 - 2),
          P("iron", 2, rim=0.6, decal=lambda c: ("hazard", 1.4) if c.face == "north" and abs(c.p[0]) < 2 and 4 < c.p[1] - DECK1 < 7 else ("iron", 2.4 if c.face == "up" else 1.8)))


def _tank_shape(t, z0, z1, cy, r, paint, cap_paint, name="tank"):
    """A horizontal round tank along z from a few stepped boxes (round enough at this size), centre height cy,
    radius r, dished ends."""
    rings = ((1.0, 0.45), (0.92, 0.72), (0.74, 0.92), (0.45, 1.0))
    # each ring a little shorter than the one before (no two end faces in one plane; the ends read dished)
    for k, (hx, hy) in enumerate(rings):
        d = 0.5 * k
        t.box(name, (-r * hx, cy - r * hy, z0 + d), (r * hx, cy + r * hy, z1 - d), paint)
    for k, (hx, hy) in enumerate(rings[1:3]):
        e = 1.5 + k
        t.box(name + "_end", (-r * hx * 0.85, cy - r * hy * 0.85, z0 - e), (r * hx * 0.85, cy + r * hy * 0.85, z0 + 2 + k), cap_paint)
        t.box(name + "_end", (-r * hx * 0.85, cy - r * hy * 0.85, z1 - 2 - k), (r * hx * 0.85, cy + r * hy * 0.85, z1 + e), cap_paint)


def placard(m, at, face):
    """The orange dangerous-goods diamond (no text): a square plate turned 45 degrees on the face it hangs on, a
    black rim. at: its middle."""
    x, y, z = at

    def d(c):
        if c.face == face or (face in ("east", "west") and c.face in ("east", "west")):
            if c.u in (0, c.nu - 1) or c.v in (0, c.nv - 1):
                return ("rubber", 0.8)
            if c.u in (1, c.nu - 2) or c.v in (1, c.nv - 2):
                return ("t5_placard", 2.4)
            return ("t5_placard", 1.6)
        return ("rubber", 1)
    h = 5
    pp = P("t5_placard", 1, rim=0, ao=0, light=False, decal=d)
    if face in ("north", "south"):
        dz = 0.5 if face == "south" else -0.5
        m.box("placard", (x - h, y - h, min(z, z + dz)), (x + h, y + h, max(z, z + dz)), pp, rotation=("z", 45, (x, y, z)))
    else:
        dx = 0.5 if face == "east" else -0.5
        m.box("placard", (min(x, x + dx), y - h, z - h), (max(x, x + dx), y + h, z + h), pp, rotation=("x", 45, (x, y, z)))


TANK_ROUND = dict(cy=DECK1 + 19, r=19, z0=-TRL + 6, z1=TRL - 8)
TANK_ISO = dict(cy=DECK1 + 20, r=17.5, z0=-TRL + 14, z1=TRL - 16)


def _load_tank_round(kit):
    """원통 탱크: a polished stainless tank (part `tank`: the plugin tilts it a little for the slosh, about its middle
    TANK_ROUND) in saddles on the deck, a walkway with a fold-down rail and manhole domes on top, a ladder at the back,
    orange diamonds on both sides and the back."""
    m, t = kit.body, kit["tank"]
    T = TANK_ROUND
    cy, r, z0, z1 = T["cy"], T["r"], T["z0"], T["z1"]

    def shell(c):
        x, y, z = c.p
        h = (y - cy) / r
        seam = math.floor(z - z0) % 30 in (0, 1)
        if c.face == "up":
            if seam:
                return ("steel", 3.4)
            return ("blade", 2.6) if abs(x) < r * 0.25 else ("steel", 4.4)
        if c.face == "down":
            return ("steel", 1.0)
        if seam and c.face in ("east", "west"):
            return ("steel", 2.0)                                              # the rings between the shell's sections
        # polished stainless: dark low down, a bright reflection band just over the middle, softer above
        if h < -0.55:
            return ("steel", 1.8)
        if h < -0.1:
            return ("steel", 2.8)
        if h < 0.3:
            return ("steel", 3.8)
        if h < 0.5:
            return ("blade", 2.8)
        return ("steel", 4.4)
    sp = P("steel", 3, grad=0, rim=0.4, ao=0.5, decal=shell)
    cp = P("steel", 3, grad=0, rim=0.5, decal=lambda c: ("steel", 4.0 if c.p[1] > cy else 2.6))
    _tank_shape(t, z0, z1, cy, r, sp, cp)
    for zz in (z0 + 20, (z0 + z1) / 2, z1 - 20):
        t.box("manhole", (-3.5, cy + r, zz - 3.5), (3.5, cy + r + 2, zz + 3.5), P("blade", 2, rim=0.6, decal=lambda c: ("blade", 3.6 if c.face == "up" else 2.4)))
    t.box("walkway", (-5, cy + r + 2, z0 + 10), (5, cy + r + 2.5, z1 - 10),
          P("iron", 2, decal=lambda c: ("iron", 3.0) if (math.floor(c.p[0]) + math.floor(c.p[2])) % 4 == 0 else ("iron", 2.2)))
    placard(t, (HW - 1.0, cy - 2, 0), "east")
    placard(t, (-HW + 1.0, cy - 2, 0), "west")
    placard(t, (0, cy, z1 + 2), "south")
    # saddles on the deck, a ladder up the back, a valve cabinet under the middle
    for zz in (-TRL + 14, -10, TRL - 22):
        m.box("saddle", (-15, DECK1, zz - 2), (15, DECK1 + 4, zz + 2), P("iron", 2, rim=0.5))

    def ladder(c):
        x, y, z = c.p
        if c.face not in ("north", "south"):
            return raw("blade", 2.4)
        if abs(x - 9) > 2.2:
            return raw("blade", 3.0)
        return raw("blade", 3.4) if math.floor(y) % 4 == 0 else ("raw", CLEAR)
    m.box("ladder", (6, DECK1, TRL - 6), (12, cy + r + 2, TRL - 5.5), Paint("blade", 2, noise=0, light=False, decal=ladder))
    m.box("valves", (-3.5, DECK0 - 5, -6), (3.5, DECK0 - 1, 8), P("iron", 2, rim=0.6, decal=lambda c: ("hazard", 1.6) if c.face in ("east", "west") and math.floor(c.p[2]) % 5 == 0 else ("iron", 2.2)))


def _load_tank_iso(kit):
    """ISO 탱크: a tank container: a dark steel frame (corner posts, top and bottom rails, cross bracing at the ends)
    with the tank inside it (part `tank`, about TANK_ISO's middle), on the skeletal frame. The tank is white, the
    frame blue-black; orange diamonds on the frame's sides and back."""
    m, t = kit.body, kit["tank"]
    T = TANK_ISO
    cy, r, z0, z1 = T["cy"], T["r"], T["z0"], T["z1"]
    Y0, Y1 = DECK1 + 1, DECK1 + 42
    Z0, Z1 = -TRL + 1, TRL - 1
    fp = P("blacksteel", 2, rim=0.6, decal=lambda c: ("blacksteel", 3.0 if c.face == "up" else 2.2 if c.face in ("north", "west") else 1.8))
    for s in (1, -1):
        for zz in (Z0, Z1 - 3):
            m.box("iso_post", (*sx(s, HW - 3, HW)[:1], Y0, zz), (sx(s, HW - 3, HW)[1], Y1, zz + 3), fp)
        m.box("iso_rail", (*sx(s, HW - 2.5, HW - 0.5)[:1], Y1 - 3, Z0 + 3), (sx(s, HW - 2.5, HW - 0.5)[1], Y1, Z1 - 3), fp)
        m.box("iso_rail", (*sx(s, HW - 2.5, HW - 0.5)[:1], Y0, Z0 + 3), (sx(s, HW - 2.5, HW - 0.5)[1], Y0 + 3, Z1 - 3), fp)
    for zz in (Z0, Z1 - 3):
        m.box("iso_end", (-HW + 3, Y1 - 3, zz), (HW - 3, Y1, zz + 3), fp)
        m.box("iso_end", (-HW + 3, Y0, zz), (HW - 3, Y0 + 3, zz + 3), fp)

        # the ends' X bracing on a cut-out plane
        def brace(c, zz=zz):
            x, y, z = c.p
            if c.face not in ("north", "south"):
                return raw("blacksteel", 2)
            u = (x + HW - 3) / (2 * HW - 6)
            v = (y - Y0 - 3) / (Y1 - Y0 - 6)
            if abs(u - v) < 0.05 or abs(u + v - 1) < 0.05:
                return raw("blacksteel", 2.6)
            return ("raw", CLEAR)
        m.box("iso_brace", (-HW + 3, Y0 + 3, zz + 1.25), (HW - 3, Y1 - 3, zz + 1.75), Paint("blacksteel", 2, noise=0, light=False, decal=brace))

    def shell(c):
        x, y, z = c.p
        h = (y - cy) / r
        if c.face == "up":
            return ("t5_reefer", 3.2 if abs(x) < r * 0.3 else 2.8)
        if c.face == "down":
            return ("t5_reefer", 1.0)
        if math.floor(z - z0) % 32 in (0, 1) and c.face in ("east", "west"):
            return ("t5_reefer", 1.6)
        return ("t5_reefer", 1.6 + 1.4 * smooth((h + 0.9) / 1.4))
    sp = P("t5_reefer", 2, grad=0, rim=0.4, ao=0.5, decal=shell)
    cp = P("t5_reefer", 2, grad=0, rim=0.5, decal=lambda c: ("t5_reefer", 2.8 if c.p[1] > cy else 2.0))
    _tank_shape(t, z0, z1, cy, r, sp, cp)
    t.box("manhole", (-3.5, cy + r, -3.5), (3.5, cy + r + 2, 3.5), P("blade", 2, rim=0.6))
    t.box("walkway", (-4, Y1 - 1.5, Z0 + 4), (4, Y1 - 1, Z1 - 4),
          P("iron", 2, decal=lambda c: ("iron", 3.0) if (math.floor(c.p[0]) + math.floor(c.p[2])) % 4 == 0 else ("iron", 2.2)))
    for s, face in ((1, "east"), (-1, "west")):
        placard(m, (s * HW, Y0 + 9, 0), face)
    placard(m, (0, Y0 + 9, Z1 + 0.5), "south")


LOADS = {"cargo_flat": _load_cargo_flat, "cargo_container": _load_cargo_container, "cold_box": _load_cold_box,
         "cold_wing": _load_cold_wing, "vault_armor": _load_vault_armor, "vault_cash": _load_vault_cash,
         "tank_round": _load_tank_round, "tank_iso": _load_tank_iso}


# ================================================================================================
# The beacon (금고 트레일러; unscaled, its base middle at model (8, 8, 8), it spins about y)
# ================================================================================================

def truck5_beacon():
    """An amber rotating beacon: a black base, an amber dome with a bright reflector on one side (so the spin shows)."""
    m = Fine("truck5_beacon", shift=(8, 8, 8), floor=None, scale=K)
    m.box("base", (-2.5, 0, -2.5), (2.5, 1.5, 2.5), P("rubber", 2, rim=0.5))

    def dome(c):
        x, y, z = c.p
        if c.face == "up":
            return ("t5_beacon", 2.6)
        if c.face == "north":
            return ("t5_beacon", 3.4) if abs(x) < 1 else ("t5_beacon", 2.4)    # the reflector's hot stripe
        return ("t5_beacon", 1.4)
    m.box("dome", (-2, 1.5, -2), (2, 5, 2), P("t5_beacon", 2, light=False, glow=True, decal=dome))
    m.box("cap", (-1.5, 5, -1.5), (1.5, 5.5, 1.5), P("t5_beacon", 2, light=False, glow=True, decal=lambda c: ("t5_beacon", 2.2)))
    m.display = presets.furniture(gui_scale=0.8)
    return m


# ================================================================================================
# Every model (build.py, truck5_assets.py)
# ================================================================================================

def _head_part(brand, name):
    return lambda: _kit(brand).all()[name]


def _trailer_part(kind, name):
    return lambda: _tkit(kind).all()[name]


ALL = {"wheel_truck5": wheel_truck5, "wheel_truck5_dual": wheel_truck5_dual, "truck5_beacon": truck5_beacon}
for _b in BRANDS:
    ALL[f"truck5_{_b}"] = _head_part(_b, f"truck5_{_b}")
    ALL[f"truck5_{_b}_cab"] = _head_part(_b, f"truck5_{_b}_cab")
_TPARTS = {"cargo_flat": ("tarp",), "cold_wing": ("wing_l", "wing_r"), "tank_round": ("tank",), "tank_iso": ("tank",)}
for _k in TRAILERS:
    ALL[f"truck5_box_{_k}"] = _trailer_part(_k, f"truck5_box_{_k}")
    for _p in _TPARTS.get(_k, ()):
        ALL[f"truck5_box_{_k}_{_p}"] = _trailer_part(_k, f"truck5_box_{_k}_{_p}")

# the parts the tuning shop repaints with the body (models/vehicle_paints.py PARTS)
PARTS = ("cab",)
