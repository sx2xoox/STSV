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

Style: like the donation cars (vehicles_donation_*.py), 16 px a block, a few big clean boxes, the edges that should
read round turned 45 degrees (the cabs' front corners, the roofs' edges), the paint big and plain (bands, shut lines,
the cold trailers' icy graphics), and real 3D only where it should stand out: grilles with their bars, lamps in
housings with lenses and LED strips, mirrors, visors, marker lamps, ladders, steps, tanks, the fifth wheel, the
trailers' rods, castings, rails, crank, spare wheel and toolbox. Thin plates (lenses, trim) show only the face that is
seen (one_face). Budgets as wired (content/stsv/items/vehicles_truck5.yml, RenderBudget): a head's chassis within 600
faces (and chassis + cab within 600), its cab (a part) within 240, a trailer body within 400, its parts within 240,
the wheels within 80. The cabs' LED running lights and roof markers and the trailers' side markers glow (always on).
What does not sway with the cab stands on the chassis: the steps, and 태양's whole bonnet (_nose).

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
_ramp("t5_ice", 222, 0.070, 0.80, 0.22, 4, False)       # the cold trailers' icy blue graphics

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
# Texel density: 16 px a block, like the donation cars (vehicles_donation_*.py): clean, readable at game distance.
# Fine is a BModel whose box() takes real 16 px units and lays them down at K times (K = 1: as drawn; the hook is kept
# so a texture density change stays one number). A see-through plane is kept a quarter pixel thin about its middle.
# ================================================================================================

K = 1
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
        # only a thin plate (a lens, a trim strip, a pane) may leave faces out: its edges and back are slivers or lie
        # on the surface it is laid on (marked open, like a glass pane's inner face); a solid box keeps every face
        # (the pack drops the ones nobody sees)
        thin = min(to[q] - frm[q] for q in range(3)) <= 0.3
        dropped = []
        if faces and not thin:
            faces = None
        elif faces:
            dropped = [f for f, q in faces.items() if q is None]
        frm = tuple(v * K for v in frm)
        to = tuple(v * K for v in to)
        if rotation:
            rotation = (rotation[0], rotation[1], tuple(v * K for v in rotation[2]))
        if faces:
            faces = {f: _fine_paint(q) for f, q in faces.items()}
        out = super().box(name, frm, to, _fine_paint(paint), faces=faces, rotation=rotation, **kw)
        if dropped:
            self.elements[-1].setdefault("open", set()).update(dropped)
        return out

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
        if 1.8 <= r < 3.0 and (a * 5 / (2 * math.pi)) % 1.0 < 0.5:
            return ("blade", 4.0 if (y - 0.6 * z) > 0 else 3.0)                          # the nuts round the hub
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
    "baram": [".......", "#.....#", "+#...#+", ".+#.#+.", "..+#+..", "...#...", "......."],     # a bold chevron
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
    CABS[brand](kit["cab"], B, col, kit.body)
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
            if math.floor(z - z0) % 6 == 0 and math.floor(y) in (11, 12):
                return ("blade", 2.2)                                    # bolts
            return ("iron", 1.7)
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
                return ("blacksteel", 2.6 if math.floor(y) % 2 == 0 else 1.4)   # the leaves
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
            if 1.8 < r < 2.8 and (math.atan2(y - 7.5, x) * 8 / (2 * math.pi)) % 1 < 0.5:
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
            fy = math.floor(y)
            if fy >= 12:
                return (tank_ramp, 3.4)                                  # the round shoulder, lit
            if fy <= 6:
                return (tank_ramp, 1.2)
            if fy == 9:
                return (tank_ramp, 3.0)                                  # a pressed rib along it, catching the light
            if fy == 8:
                return (tank_ramp, 1.6)
            return (tank_ramp, 2.2)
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
            return ("iron", 2.8 if math.floor(z) % 2 else 2.2)          # ribs on the lid
        return ("iron", 2.0)
    m.box("battery_box", (9, 7, t0), (HW - 2, 13, t0 + 7), P("iron", 2, rim=0.5, decal=battery))

    def air(c):
        x, y, z = c.p
        if c.face in ("north", "south"):
            return ("steel", 3.0)
        if math.floor(z) in (t0 + 10, t1 + 3):
            return ("rubber", 1.2)                                       # the tank's bands
        return ("steel", 3.8 if y > 9.5 else 3.0 if y > 8 else 2.2)
    for xc in (11.5, 16):
        cyl(m, "air_tank", (xc, 8.5), 4, t0 + 8, max(t0 + 16, t1 + 6), P("steel", 3, rim=0.3, decal=air), axis="z")

    # the deck plate behind the cab (diamond tread), the post the lines hang from, the coiled lines
    def deck(c):
        x, z = c.p[0], c.p[2]
        if c.face == "up":
            if (math.floor(x) + math.floor(z)) % 4 == 0 and math.floor(x) % 2 == 0:
                return ("blade", 3.0)                                    # the raised diamonds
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
            return (guard_ramp, 2.2)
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
                return ("rubber", 1.6 if math.floor(x) % 2 else 1.0)    # anti-spray ribs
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
            if 0 < dy < 11.5 and abs(dx) < 2.6:
                # a coil: a turn every two pixels, lit on its left
                if math.floor(dy) % 2 == 0:
                    return raw(ramp, 3 + hi if dx < 0 else 2 + hi)
                if abs(dx) > 1.6:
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
            if 7.3 < r < 8.3:
                return ("blacksteel", 1.0)                               # a grease groove
            return ("blacksteel", 2.3 if r > 8.3 else 1.8)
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
#
# Like the donation cars (vehicles_donation_*.py): a few big clean boxes, every edge that should read round a flat
# panel turned 45 degrees (the cab's front corners, the roof's edges), the detail painted big and plain on them (bands,
# shut lines, handles), and only what should stand out real 3D: lamps in their housings, the grille's frame and bars,
# mirrors on their arms, visors, handles, ladders, marker lamps. Thin plates show only the face that is seen
# (one_face): a lamp lens or a trim strip costs one face of the cab's budget (VEHICLE_PART 240).

FACES6 = ("north", "south", "east", "west", "up", "down")


def only(paint, *keep):
    return {f: (paint if f in keep else None) for f in FACES6}


def body_paint(col, B, extra=None, a=1.3, b=2.7):
    """The cab's paint: lit up its height, flat tops; extra(c) may paint over it (bands, seams, lamps...)."""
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


def window_decal(frame, z0, z1, y0, y1, cut=None, streak=17):
    """A side window plane (x faces): the frame colour where `cut(y, z)` says it is outside the glass, a dark seal,
    a tinted sun strip, a reflection streak, the rest clear (the riders show)."""
    def decal(c):
        x, y, z = c.p
        k = cut(y, z) if cut else None
        if k == "air":
            return ("raw", CLEAR)
        if c.face not in ("east", "west") or k:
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
    round it, wipers parked along the foot, a tinted sun strip, two reflection streaks; clear from inside."""
    h = (y1 - y0) / math.cos(math.radians(tilt)) if tilt else y1 - y0

    def decal(c):
        u, v, nu, nv = c.u, c.v, c.nu, c.nv
        if c.face not in ("north", "south"):
            return raw(*frame)
        if u in (0, nu - 1) or v in (0, nv - 1):
            return raw(*frame)
        if split and abs(u - nu / 2) < 1:
            return raw(*frame)
        if v <= sun:
            return raw("tint", 2 if v < sun else 3)
        if v == nv - 2 and (2 <= u < nu // 2 - 2 or nu // 2 + 2 <= u < nu - 3):
            return raw("rubber", 0)                                    # the wipers
        if c.face == "south":
            return ("raw", CLEAR)
        d = u + v - round(nu * 0.3)
        if d in (0, 1) and v < nv - 2:
            return raw("glass", 2)
        return ("raw", CLEAR)
    gp = Paint("glass", 2, noise=0, light=False, decal=decal)
    m.box(name, (x0, y0, z), (x1, y0 + h, z + 0.25), gp, faces=only(gp, "north", "south"),
          rotation=("x", tilt, (0, y0, z)) if tilt else None)


def corner(m, name, s, x_in, z_front, y0, y1, paint, cut=2):
    """A front corner rounded off: a plate turned 45 degrees from (s * x_in, z_front) back to (s * (x_in + cut),
    z_front + cut), only its outer face (side s: +1 right, -1 left)."""
    L = cut * math.sqrt(2)
    if s > 0:
        m.box(name, (x_in, y0, z_front), (x_in + L, y1, z_front + 0.25), paint, faces=only(paint, "north"),
              rotation=("y", -45, (x_in, y0, z_front)))
    else:
        m.box(name, (-x_in - L, y0, z_front), (-x_in, y1, z_front + 0.25), paint, faces=only(paint, "north"),
              rotation=("y", 45, (-x_in, y0, z_front)))


def roof_edges(m, x_half, y_top, z_front, z_back, paint, cut=1.5, front=True):
    """The roof's edges rounded off: 45 degree plates along the front and both sides (outer faces only)."""
    L = cut * math.sqrt(2)
    if front:
        m.box("roof_edge", (-x_half + cut, y_top - cut, z_front), (x_half - cut, y_top - cut + L, z_front + 0.25), paint,
              faces=only(paint, "north"), rotation=("x", 45, (0, y_top - cut, z_front)))
    m.box("roof_edge", (x_half - 0.25, y_top - cut, z_front + cut), (x_half, y_top - cut + L, z_back), paint,
          faces=only(paint, "east"), rotation=("z", 45, (x_half, y_top - cut, 0)))
    m.box("roof_edge", (-x_half, y_top - cut, z_front + cut), (-x_half + 0.25, y_top - cut + L, z_back), paint,
          faces=only(paint, "west"), rotation=("z", -45, (-x_half, y_top - cut, 0)))


def lamp_paint(kind):
    """Lens paints: a headlamp (bright, a reflector ring), an amber indicator, a glowing LED running light (DRL),
    an amber marker (glows), red."""
    if kind == "head":
        def d(c):
            x, y = c.p[0], c.p[1]
            cx, cy = (c.lo[0] + c.hi[0]) / 2, (c.lo[1] + c.hi[1]) / 2
            r = max(abs(x - cx) / max(0.5, (c.hi[0] - c.lo[0]) / 2), abs(y - cy) / max(0.5, (c.hi[1] - c.lo[1]) / 2))
            if r < 0.45:
                return ("lamp", 3.6)
            if r < 0.8:
                return ("steel", 4.4) if y > cy else ("steel", 3.4)
            return ("rubber", 1.2)
        return P("car_white", 3, light=False, decal=d)
    if kind == "round":
        def d(c):
            x, y = c.p[0], c.p[1]
            cx, cy = (c.lo[0] + c.hi[0]) / 2, (c.lo[1] + c.hi[1]) / 2
            r = math.hypot(x - cx, y - cy) / ((c.hi[0] - c.lo[0]) / 2)
            if r > 1.0:
                return ("blade", 2.6)                                         # the chrome pod round the ring
            if r > 0.8:
                return ("blade", 3.8)                                         # the chrome ring
            if r < 0.4:
                return ("lamp", 3.6)
            return ("steel", 4.2 if y > cy else 3.2)
        return P("car_white", 3, light=False, decal=d)
    if kind == "amber":
        return P("lamp", 2, light=False, decal=lambda c: ("lamp", 3.0 if c.p[1] > (c.lo[1] + c.hi[1]) / 2 else 2.2))
    if kind == "drl":
        return P("t5_led", 2, light=False, glow=True, decal=lambda c: ("t5_led", 2.4))
    if kind == "marker":
        return P("lamp", 3, light=False, glow=True, decal=lambda c: ("lamp", 3.2))
    if kind == "white":
        return P("car_white", 3, light=False, decal=lambda c: ("car_white", 3.0))
    if kind == "red":
        return P("signal_red", 1, light=False, glow=False, decal=lambda c: ("signal_red", 1.6))
    raise ValueError(kind)


def lens(m, name, x0, x1, y0, y1, z, kind, face="north"):
    """A lamp lens: a plate a quarter pixel proud of the face at z, only its front face."""
    p = lamp_paint(kind)
    if face == "north":
        one_face(m, name, (x0, y0, z - 0.25), (x1, y1, z), p, "north")
    elif face == "south":
        one_face(m, name, (x0, y0, z), (x1, y1, z + 0.25), p, "south")
    elif face == "east":
        one_face(m, name, (x0, y0, z[0]), (x0 + 0.25, y1, z[1]), p, "east")
    else:
        one_face(m, name, (x0 - 0.25, y0, z[0]), (x0, y1, z[1]), p, "west")


def lamp_box(m, name, x0, x1, y0, y1, z, depth=1.5, ramp="rubber"):
    """A lamp housing standing out of the face at z (front face, top and the outer side seen)."""
    hp = P(ramp, 1, rim=0.6, decal=lambda c: (ramp, 2.2 if c.face == "up" else 1.2))
    m.box(name, (x0, y0, z - depth), (x1, y1, z), hp, faces=only(hp, "north", "up", "east", "west", "down"))


def interior(m, B, x_half, dash_z, seat_z):
    """What shows through the glass: the dash with its gauges, the steering wheel on the left, two seats."""
    belt, seat = B["belt"], B["seat"]

    def dash(c):
        x, y, z = c.p
        if c.face == "up" and abs(x + 9) < 3:
            return ("tint", 2.6)                                           # the gauges' hood
        if c.face == "south" and abs(x + 9) < 3 and y > belt - 1:
            return ("t5_led", 1.4)
        return ("rubber", 2)
    dp = P("rubber", 2, rim=0.4, decal=dash)
    m.box("dash", (-x_half, belt - 4, dash_z), (x_half, belt + 1.5, dash_z + 5), dp, faces=only(dp, "up", "south"))

    def wheel(c):
        u, v = c.u, c.v
        if c.face not in ("up", "down"):
            return raw("rubber", 1)
        if (v in (0, 5) and 1 <= u <= 4) or (v in (1, 2, 3, 4) and u in (0, 5)):
            return raw("rubber", 2)
        if v in (2, 3) and u in (2, 3):
            return raw("blade", 2)
        return ("raw", CLEAR)
    wp = Paint("rubber", 1, noise=0, light=False, decal=wheel)
    m.box("steering", (-12, belt + 1, dash_z + 5), (-6, belt + 1.25, dash_z + 11), wp, faces=only(wp, "up", "down"),
          rotation=("x", -22.5, (0, belt + 1, dash_z + 8)))
    seatp = dict(bolster=("rubber", 2), insert=("blacksteel", 1.6), stitch=("blacksteel", 3))
    for s in (1, -1):
        lo, hi = (min(3.5 * s, 13.5 * s), seat - 2, seat_z), (max(3.5 * s, 13.5 * s), seat + 13, seat_z + 3)
        sp = P("rubber", 2, decal=upholstery(lo=lo, hi=hi, **seatp))
        m.box("seat", lo, hi, sp, faces=only(sp, "north", "up", "east", "west"))


def mirrors(m, x, y, z, s_arm=4.5, h=11, ramp="rubber", arm=CHROME, wide=True):
    """A big truck mirror each side on two arms from the cab: the tall main glass and, under it on the same arm, a
    small wide-angle one (wide)."""
    def head(c):
        if c.face == "south":
            if c.u in (0, c.nu - 1) or c.v in (0, c.nv - 1):
                return (ramp, 1)
            return ("glass", 3 if c.v in (2, 3) else 2)
        return (ramp, 1.6 if c.face != "up" else 2.4)
    hp = P(ramp, 1, rim=0.6, decal=head)
    for s in (1, -1):
        for yy in (y + h - 2, y + 1):
            m.box("mirror_arm", (*sx(s, x, x + s_arm)[:1], yy, z), (sx(s, x, x + s_arm)[1], yy + 1, z + 1), arm,
                  faces=only(arm, "up", "north", "down", "south"))
        xa, xb = sx(s, x + s_arm - 0.5, x + s_arm + 1.5)
        main_y0 = y + (4 if wide else 0)
        m.box("mirror", (xa, main_y0, z - 1), (xb, y + h, z + 1.5), hp, faces=only(hp, "north", "south", "up", "east" if s > 0 else "west"))
        if wide:
            m.box("mirror_wide", (xa, y, z - 1), (xb, y + 3.5, z + 1.5), hp, faces=only(hp, "north", "south", "down", "east" if s > 0 else "west"))


def grab(m, s, x, y0, y1, z):
    """A chrome grab handle on the cab's side beside the door (two faces: out and front)."""
    m.box("grab", (*sx(s, x, x + 0.75)[:1], y0, z), (sx(s, x, x + 0.75)[1], y1, z + 0.75), CHROME,
          faces=only(CHROME, "east" if s > 0 else "west", "north", "up"))


def steps(m, z0, z1, ys=(4.5, 10), x_in=14):
    """The entry steps under each door (on the chassis: they do not sway with the cab): treads in a black frame."""
    for s in (1, -1):
        def d(c):
            if c.face == "up":
                return ("blade", 3.2) if math.floor(c.p[2]) % 2 else ("steel", 2.4)
            return ("rubber", 1.4)
        for y in ys:
            sp = P("rubber", 1, decal=d)
            m.box("step", (*sx(s, x_in, HW - 0.5)[:1], y, z0), (sx(s, x_in, HW - 0.5)[1], y + 1.5, z1), sp,
                  faces=only(sp, "up", "east" if s > 0 else "west", "north", "south"))
        m.box("step_hanger", (*sx(s, x_in - 1, x_in)[:1], ys[0] + 0.5, z0 + 1), (sx(s, x_in - 1, x_in)[1], ys[-1] + 0.75, z1 - 1), P("rubber", 1))


def lower_cab(m, B, paint, x_core=15, slot=10, arch_top=18.5, y1=None, cut=2, corner_paint=None):
    """The cab below the belt (a cab-over): a band across the front, a core between the front wheels, the outer slabs
    cut round the front wheel's arch, the front corners rounded off (cut)."""
    cf, cb, cy, fa = B["cf"], B["cb"], B["cy"], B["fa"]
    y1 = y1 or B["belt"]
    m.box("cab_front", (-HW + cut, cy, cf), (HW - cut, y1, cf + cut), paint)
    m.box("cab_core", (-x_core, cy, cf + cut), (x_core, y1, cb), paint)
    for s in (1, -1):
        xa, xb = sx(s, x_core, HW)
        m.box("cab_side", (xa, cy, cf + cut), (xb, y1, fa - slot), paint)
        m.box("cab_side", (xa, arch_top, fa - slot), (xb, y1, fa + slot), paint)
        m.box("cab_side", (xa, cy, fa + slot), (xb, y1, cb), paint)
        corner(m, "cab_corner", s, HW - cut, cf, cy, y1, corner_paint or paint, cut)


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


def door_paint(c, col, B, z0, z1, handle_z, handle_y, seam=0.6):
    """The door on the cab's sides: shut lines at z0 and z1 and along its foot, the handle (a dark recess, a bright
    pull), or None."""
    x, y, z = c.p
    if c.face not in ("east", "west"):
        return None
    fz, fy = math.floor(z), math.floor(y)
    if fy >= B["cy"] + 2 and fy < B["belt"] and fz in (z0, z1):
        return (col, seam)
    if fz == handle_z and fy == handle_y:
        return ("rubber", 1.0)
    if fz == handle_z + 1 and fy == handle_y:
        return ("blade", 3.4)
    return None


def upper_cab(m, B, col, paint, zw, top, frame, cut=2, glass_from=None):
    """The cab above the belt for an upright screen: the door glass each side, the solid sleeper behind it, the A
    pillars rounded off, the screen between them, the header and the roof with rounded edges."""
    cf, cb, belt, roof = B["cf"], B["cb"], B["belt"], B["roof"]
    g0 = glass_from or cf + cut
    for s in (1, -1):
        xa, xb = sx(s, HW - 0.25, HW)
        wp = window_decal(frame, g0, zw, belt, top)
        m.box("side_window", (xa, belt, g0), (xb, top, zw), wp, faces=only(wp, "east", "west"))
        corner(m, "a_pillar", s, HW - cut, cf, belt, top, paint, cut)
    m.box("cab_upper", (-HW, belt, zw), (HW, top, cb), paint)
    screen(m, -HW + cut, HW - cut, belt, top, cf)


# --- 한강모터스: the flat-faced city cab-over --------------------------------------------------------------------

def _cab_hangang(m, B, col, body):
    """Crisp and practical: a flat white face, a broad blue band round the cab under the windows, square headlamps
    in black housings with an LED strip over them, a slatted black grille between, three amber roof markers, a
    black sun visor, a tall split mirror each side, a grab handle by each door."""
    cf, cb, cy, belt, roof, fa = B["cf"], B["cb"], B["cy"], B["belt"], B["roof"], B["fa"]
    zw = cb - 12

    def extra(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        t = arch_trim(c, B)
        if t:
            return t
        d = door_paint(c, col, B, cf + 3, zw - 1, zw - 5, belt - 4)
        if d:
            return d
        if c.face in ("north", "east", "west"):
            if 22 <= fy <= 25:
                return ("sapphire", 2.7 if fy == 25 else 2.1)                 # the blue band round the cab
            if fy == 21:
                return ("sapphire", 1.2)
            if c.face == "north" and 28 <= fy <= 30 and ax < 14 and math.floor(x) % 2 == 0:
                return (col, 1.0)                                             # vent slots under the screen
        return None
    paint = body_paint(col, B, extra)
    lower_cab(m, B, paint)
    upper_cab(m, B, col, paint, zw, roof - 3.5, (col, 2.6))

    # the roof: a flat white lid with rounded edges, three amber markers on its front, a hatch
    rp = P(col, 2, rim=0.7, decal=lambda c: (col, 2.1 if math.floor(c.p[2]) % 6 else 1.7) if c.face == "up" else (col, 2.5))
    m.box("roof", (-HW + 1.5, roof - 2, cf + 1.5), (HW - 1.5, roof, cb), rp)
    m.box("roof_rim", (-HW, roof - 3.5, cf), (HW, roof - 2, cb), body_paint(col, B, extra))
    roof_edges(m, HW, roof, cf, cb, rp)
    for x in (-7, -1, 5):
        lens(m, "roof_marker", x, x + 2, roof - 1.4, roof - 0.4, cf + 1.4, "marker")
    m.box("roof_hatch", (-6, roof, cf + 10), (6, roof + 1, cf + 20), P(col, 2, rim=0.6), faces=only(P(col, 2), "up", "north", "east", "west", "south"))
    vp = P("rubber", 2, rim=0.5)
    m.box("sunvisor", (-HW + 1, roof - 4.5, cf - 2), (HW - 1, roof - 3.5, cf), vp, faces=only(vp, "north", "up", "down"))

    # the face: a black slatted grille panel between square headlamp housings, an LED strip over each, the emblem
    def grille(c):
        x, y, z = c.p
        fy = math.floor(y)
        if c.face == "north":
            if abs(x) >= 12 or fy in (12, 18):
                return ("steel", 2.6)                                         # its frame
            return ("rubber", 0.4) if fy % 2 else ("steel", 1.6)             # slats
        return ("rubber", 1.2)
    gp = P("rubber", 1, decal=grille)
    m.box("grille", (-12.5, 12, cf - 0.75), (12.5, 19, cf), gp, faces=only(gp, "north", "up", "down", "east", "west"))
    for s in (1, -1):
        lamp_box(m, "lamp_housing", *sx(s, 12.75, 19.75), 9, 17, cf)
        xa, xb = sx(s, 13.25, 16.25)
        lens(m, "headlamp", xa, xb, 10, 14.5, cf - 1.5, "head")
        xa, xb = sx(s, 16.5, 19.25)
        lens(m, "headlamp", xa, xb, 10, 14.5, cf - 1.5, "head")
        xa, xb = sx(s, 13.25, 19.25)
        lens(m, "drl", xa, xb, 15, 16.25, cf - 1.5, "drl")
        lens(m, "repeater", s * HW, s * HW, 15, 16.5, (cf + 3, cf + 5), "amber", face="east" if s > 0 else "west")
    emblem(m, "hangang", -3.5, 21.5, cf - 0.75, ("car_white", 3), ("sapphire", 1.8))
    interior(m, B, HW - 1, cf + 1, zw - 3)
    mirrors(m, HW, belt + 2, cf + 3, h=13)
    for s in (1, -1):
        grab(m, s, HW, 16, belt - 2, zw + 1)
    steps(body, fa + 10.25, fa + 16.5)


# --- 백두중공업: the tall heavy-duty cab -------------------------------------------------------------------------

def _cab_baekdu(m, B, col, body):
    """Heavy duty: a tall deep-red cab, a huge upright chrome grille (a deep frame, black bars, three chrome cross
    bars), tall headlamp clusters each side with LED strips, a heavy black visor with amber markers, a roof bar of four
    work lamps, a chrome ladder up each side behind the door, grab handles, chrome trim lines."""
    cf, cb, cy, belt, roof, fa = B["cf"], B["cb"], B["cy"], B["belt"], B["roof"], B["fa"]
    GW, G0, G1 = 12, 13, belt + 2
    zw = cb - 16

    def extra(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        t = arch_trim(c, B)
        if t:
            return t
        d = door_paint(c, col, B, cf + 3, zw - 1, zw - 5, belt - 5)
        if d:
            return d
        if c.face in ("east", "west"):
            if fy in (belt - 1, 15):
                return ("blade", 2.8)                                         # chrome trim lines
            if 18 <= fy < belt - 2 and cb - 12 < z < cb - 2:
                return ("rubber", 0.6) if fy % 2 else (col, 1.0)             # the air intake behind the door
        if c.face == "north" and fy == belt - 1:
            return ("blade", 3)
        return None
    paint = body_paint(col, B, extra, a=1.0, b=2.6)
    lower_cab(m, B, paint)
    upper_cab(m, B, col, paint, zw, roof - 3, (col, 2.4))

    def roof_d(c):
        x, y, z = c.p
        if c.face == "up":
            return (col, 2.1 if math.floor(z) % 5 else 1.7)
        return (col, 2.4)
    rp = P(col, 2, rim=0.7, decal=roof_d)
    m.box("roof", (-HW + 1.5, roof - 3, cf + 1.5), (HW - 1.5, roof, cb), rp)
    roof_edges(m, HW, roof, cf, cb, rp)
    m.box("roof_top", (-HW + 3, roof, cf + 7), (HW - 3, roof + 2, cb - 1), rp, faces=only(rp, "up", "north", "east", "west"))
    vp = P("blacksteel", 2, rim=0.5)
    m.box("sunvisor", (-HW + 0.5, roof - 4, cf - 3), (HW - 0.5, roof - 2.5, cf + 1.5), vp, faces=only(vp, "north", "up", "down", "east", "west"))
    for x in (-10, -5, 0, 5, 10):
        lens(m, "visor_marker", x - 1, x + 1, roof - 3.75, roof - 2.75, cf - 3, "marker")

    # the work lamps: a black bar on two posts, four square lamps
    def lamp_bar(c):
        x, y, z = c.p
        if c.face == "north":
            k = (x + 14) % 7
            if 1 <= k < 6 and 1 <= y - (roof + 3) < 4:
                return ("car_white", 3.4) if 2 <= k < 5 and y - (roof + 3) >= 2 else ("steel", 3.4)
            return ("blacksteel", 1.2)
        return ("blacksteel", 2.6 if c.face == "up" else 1.6)
    bp = P("blacksteel", 2, rim=0.5, decal=lamp_bar)
    m.box("work_lamps", (-14, roof + 3, cf + 3), (14, roof + 8, cf + 6), bp, faces=only(bp, "north", "up", "east", "west", "south"))
    for s in (1, -1):
        m.box("lamp_post", (*sx(s, 12, 13.5)[:1], roof, cf + 4), (sx(s, 12, 13.5)[1], roof + 3, cf + 5.5), DARKSTEEL,
              faces=only(DARKSTEEL, "north", "east", "west", "south"))

    # the huge grille: a deep chrome frame, black upright bars behind three chrome cross bars, the emblem on the top one
    def grille(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        if c.face == "north":
            if ax >= GW - 1.5 or fy <= G0 or fy >= G1 - 1:
                return ("blade", 3.4 if fy >= G1 - 1 or x < 0 else 2.6)
            return ("rubber", 0.3) if math.floor(x) % 2 else ("blacksteel", 2.0)
        return ("blade", 2.6 if c.face == "up" else 2.0)
    gp = P("blade", 2, rim=0.5, decal=grille)
    m.box("grille", (-GW, G0, cf - 1.5), (GW, G1, cf), gp, faces=only(gp, "north", "up", "down", "east", "west"))
    bar = P("blade", 3, rim=0.6, decal=lambda c: ("blade", 3.6 if c.face == "up" else 3.0))
    for y in (17, 23, 29):
        m.box("grille_bar", (-GW + 1.5, y, cf - 2.25), (GW - 1.5, y + 1, cf - 1.5), bar, faces=only(bar, "north", "up", "down"))
    emblem(m, "baekdu", -3.5, G1 - 2.5, cf - 2.25, ("rubber", 1), ("car_white", 2.4))
    for s in (1, -1):
        lamp_box(m, "lamp_housing", *sx(s, GW + 0.5, 19.5), 24, 34, cf)
        xa, xb = sx(s, GW + 1.5, 18.5)
        lens(m, "headlamp", xa, xb, 27, 31, cf - 1.5, "head")
        lens(m, "drl", xa, xb, 31.5, 33, cf - 1.5, "drl")
        lens(m, "indicator", xa, xb, 25, 26.5, cf - 1.5, "amber")

    # the ladder up each side behind the door (rungs cut out of a thin plane), grab handles beside the door
    for s in (1, -1):
        def ladder(c):
            x, y, z = c.p
            if c.face not in ("east", "west"):
                return raw("blade", 2.6)
            zz = z - (cb - 8)
            if zz < 1 or zz > 4:
                return raw("blade", 3.2 if zz < 1 else 2.2)                 # the stiles
            if math.floor(y) % 5 == 0:
                return raw("blade", 3.4)                                    # rungs
            return ("raw", CLEAR)
        lp = Paint("blade", 2, noise=0, light=False, decal=ladder)
        m.box("ladder", (*sx(s, HW + 0.5, HW + 0.75)[:1], cy + 2, cb - 8), (sx(s, HW + 0.5, HW + 0.75)[1], roof + 1, cb - 3), lp,
              faces=only(lp, "east", "west"))
        grab(m, s, HW, 18, belt + 6, cf + 6)
    interior(m, B, HW - 1, cf + 1, zw - 3)
    mirrors(m, HW, belt + 4, cf + 3, h=14)
    steps(body, fa + 10.25, fa + 16.5, ys=(3.5, 7.5))


# --- 은하트럭: the sleek aero high roof --------------------------------------------------------------------------

def _cab_eunha(m, B, col, body):
    """Aero premium: silver over navy, the front corners rounded off wide, the screen raked back 22.5 degrees, thin
    glowing LED eyes sweeping up into the corners, a navy grille of slim slats in a silver frame, the high roof
    rounded off, a navy deflector over it with side extenders, a chrome line along the belt."""
    cf, cb, cy, belt, roof, fa = B["cf"], B["cb"], B["cy"], B["belt"], B["roof"], B["fa"]
    T = math.tan(math.radians(22.5))
    top = roof - 6
    zt = cf + 1 + (top - belt) * T
    zw = cb - 16
    CUT = 3

    def extra(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        t = arch_trim(c, B)
        if t:
            return t
        d = door_paint(c, col, B, cf + 4, zw - 1, zw - 5, belt - 4)
        if d:
            return d
        if c.face == "north":
            if fy < 14:
                return ("t5_navy", lerp(y, cy, 14, 1.4, 2.4))
            if fy == belt - 1:
                return ("blade", 3.2)
            if 20 <= fy <= 27 and ax >= 11.5:
                return ("rubber", 1.0 if fy > 20 else 0.6)                    # the dark band the eyes sit in
        if c.face in ("east", "west"):
            if fy < 15:
                return ("t5_navy", lerp(y, cy, 15, 1.4, 2.4))
            if fy == 15:
                return (col, 3.4)
            if fy == belt - 1:
                return ("blade", 3.2)                                         # the chrome belt line
        return None
    paint = body_paint(col, B, extra, a=1.6, b=2.9)
    lower_cab(m, B, paint, cut=CUT)

    for s in (1, -1):
        xa, xb = sx(s, HW - 0.25, HW)

        def cut(y, z):
            if z < cf + 1 + (y - belt) * T - 0.2:
                return "air"
            if z < cf + 2.2 + (y - belt) * T:
                return "frame"
            return None
        wp = window_decal((col, 2.6), cf, zw, belt, top, cut=cut)
        m.box("side_window", (xa, belt, cf + 0.5), (xb, top, zw), wp, faces=only(wp, "east", "west"))
    m.box("cab_upper", (-HW, belt, zw), (HW, top, cb), paint)
    screen(m, -HW + 1.5, HW - 1.5, belt, top, cf + 1, tilt=22.5)
    m.box("screen_sill", (-HW + CUT, belt - 0.5, cf), (HW - CUT, belt + 0.5, cf + 2.5), paint, faces=only(paint, "up", "north"))

    def roof_d(c):
        if c.face == "up":
            return (col, 2.1)
        return (col, lerp(c.p[1], top, roof, 2.2, 2.8))
    rp = P(col, 2, grad=0, rim=0.8, decal=roof_d)
    m.box("roof", (-HW, top, zt - 1), (HW, top + 2, cb), rp)
    m.box("roof", (-HW + 2, top + 2, zt + 1), (HW - 2, roof, cb), rp)
    roof_edges(m, HW, top + 2 + 2, zt - 1, cb, rp, cut=2, front=True)

    def defl(c):
        x = c.p[0]
        if c.face == "up":
            return ("t5_navy", 2.4 if abs(x) < HW - 5 else 2.8)
        return ("t5_navy", 1.6)
    dp = P("t5_navy", 2, rim=0.6, decal=defl)
    L = (cb - (zt + 4)) / math.cos(math.radians(22.5))
    m.box("deflector", (-HW + 3, roof - 0.5, zt + 4), (HW - 3, roof + 0.5, zt + 4 + L), dp, faces=only(dp, "up", "north", "east", "west"),
          rotation=("x", -22.5, (0, roof - 0.5, zt + 4)))
    hgt = (cb - (zt + 4)) * T
    for s in (1, -1):
        sp = P("t5_navy", 2, decal=lambda c: ("t5_navy", 1.8))
        m.box("deflector_side", (*sx(s, HW - 3, HW - 2.75)[:1], roof - 1, cb - 12), (sx(s, HW - 3, HW - 2.75)[1], roof + hgt, cb - 0.5),
              sp, faces=only(sp, "east", "west"))
        ep = P("t5_navy", 2, decal=lambda c: ("t5_navy", 2.4 if c.face in ("east", "west") else 1.6))
        m.box("extender", (*sx(s, HW - 1, HW - 0.75)[:1], belt - 6, cb), (sx(s, HW - 1, HW - 0.75)[1], top + 2, cb + 6), ep,
              faces=only(ep, "east", "west"))

    # the face: a navy grille of slim slats in a silver frame; the LED eyes: a black slit sweeping up to each corner
    def grille(c):
        x, y, z = c.p
        fy = math.floor(y)
        if c.face == "north":
            if abs(x) >= 11 or fy in (14, 24):
                return (col, 3.2)
            return ("t5_navy", 0.8) if fy % 3 else ("t5_navy", 2.4)
        return (col, 2.4)
    gp = P(col, 2, decal=grille)
    m.box("grille", (-11.5, 14, cf - 0.75), (11.5, 25, cf), gp, faces=only(gp, "north", "up", "down", "east", "west"))
    emblem(m, "eunha", -3.5, 31, cf - 0.5, (col, 3.2), ("t5_navy", 1.6))
    for s in (1, -1):
        # the eye: three steps rising towards the corner, a glowing line along their tops
        for k, (x0, x1, y0) in enumerate(((12, 15, 23.5), (15, 17, 24.5), (17, 19, 25.5))):
            xa, xb = sx(s, x0, x1)
            hb = P("rubber", 1, decal=lambda c: ("rubber", 0.8))
            m.box("eye", (xa, y0, cf - 0.75), (xb, y0 + 2, cf), hb, faces=only(hb, "north", "up"))
            lens(m, "drl", xa, xb, y0 + 1.25, y0 + 2, cf - 0.75, "drl")
        xa, xb = sx(s, 12, 17.5)
        lens(m, "headlamp", xa, xb, 20.5, 23, cf, "head")
    interior(m, B, HW - 1, cf + 4, zw - 3)
    mirrors(m, HW, belt + 3, cf + 5, h=11, ramp="t5_navy", arm=P("t5_navy", 2))
    for s in (1, -1):
        grab(m, s, HW, 16, belt - 2, zw + 1)
    steps(body, fa + 10.25, fa + 16.5)


# --- 태양자동차: the classic chrome long-nose ---------------------------------------------------------------------
# The bonnet, grille, fenders, headlamps and the steps stand on the chassis (they do not sway with the cab): _nose().

TY = dict(HOOD0=-54, HOOD1=-24, HT=35, CW=18.5)


def _nose(m, B, col):
    """태양's long bonnet on the chassis: the bonnet rounded off along its top edges, louvres down its sides and a
    chrome strip along it, the tall chrome grille (a polished frame, upright bars) with the sun emblem standing on
    it, flared front fenders, big round headlamps in chrome pods on stems, amber markers, air cleaners."""
    fa = B["fa"]
    HOOD0, HOOD1, HT = TY["HOOD0"] + 0.0, TY["HOOD1"], TY["HT"]

    def hood(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        if c.face == "up":
            if ax < 0.75:
                return (col, 1.4)                                              # the centre seam
            return (col, 2.6 if 3 <= ax < 5 else 2.0)
        if c.face in ("east", "west"):
            if 25 <= fy <= 31 and HOOD0 + 6 < z < HOOD0 + 18 and math.floor(z) % 2 == 0:
                return ("blade", 2.0)                                          # louvres
            if fy == 24:
                return ("blade", 3.2)
            return (col, lerp(y, 18, HT, 1.4, 2.7))
        return (col, 2.2)
    hp = P(col, 2, grad=0, rim=0.7, decal=hood)
    m.box("hood", (-11, 18, HOOD0), (11, HT, HOOD1), hp)
    m.box("hood_top", (-9, HT, HOOD0 + 1), (9, HT + 2, HOOD1), hp)
    L = 2 * math.sqrt(2)
    m.box("hood_edge", (9, HT, HOOD0 + 1), (9 + L, HT + 0.25, HOOD1), hp, faces=only(hp, "up"), rotation=("z", 45, (9, HT + 0.25, 0)))
    m.box("hood_edge", (-9 - L, HT, HOOD0 + 1), (-9, HT + 0.25, HOOD1), hp, faces=only(hp, "up"), rotation=("z", -45, (-9, HT + 0.25, 0)))

    def grille(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        if c.face == "north":
            if ax >= 9.5 or fy <= 15 or fy >= HT:
                return ("blade", 3.6 if fy >= HT or x < 0 else 2.8)
            return ("blade", 3.4 if x < 0 else 3.0) if math.floor(x) % 2 == 0 else ("rubber", 0.6)
        if c.face == "up":
            return ("blade", 3.8)
        return ("blade", 2.6)
    gp = P("blade", 2, rim=0.6, decal=grille)
    m.box("grille", (-11, 14, HOOD0 - 1.5), (11, HT + 1.5, HOOD0), gp)
    # the sun: a gold medallion with rays standing on the grille (cut out of a plate: only the sun shows)
    def sun(c):
        x, y = c.p[0], c.p[1] - (HT + 5.5)
        r = math.hypot(x, y)
        if r < 1.7:
            return raw("gold", 3 if (x - y) < 0 else 2)
        a = math.atan2(y, x)
        if r < 3.2 and (a * 8 / (2 * math.pi) + 0.25) % 1.0 < 0.5:
            return raw("gold", 2)
        return ("raw", CLEAR)
    sp = Paint("gold", 2, noise=0, light=False, decal=sun)
    m.box("sun", (-3.5, HT + 2, HOOD0 - 0.75), (3.5, HT + 9, HOOD0 - 0.5), sp, faces=only(sp, "north", "south"))

    for s in (1, -1):
        def fender(c):
            x, y, z = c.p
            if c.face == "up":
                return (col, 2.0)
            if c.face == "down":
                return ("rubber", 0)
            return (col, lerp(y, 12, 26, 1.4, 2.5))
        fp = P(col, 2, grad=0, rim=0.7, decal=fender)
        m.box("fender", (*sx(s, 11, HW)[:1], 24, fa - 10), (sx(s, 11, HW)[1], 26, fa + 9), fp)
        m.box("fender", (*sx(s, 11, HW - 1)[:1], 17, fa - 12), (sx(s, 11, HW - 1)[1], 26, fa - 10), fp)
        m.box("fender", (*sx(s, 11, HW - 1)[:1], 18, fa + 9), (sx(s, 11, HW - 1)[1], 26, TY["HOOD1"] + 2), fp)
        # the headlamp: a chrome pod on a stem, a big round lens in a chrome ring, an amber marker on the fender
        pod = P("blade", 2, rim=0.6, decal=lambda c: ("blade", 3.4 if c.face == "up" else 2.6))
        m.box("lamp_pod", (*sx(s, 13, 18)[:1], 27, fa - 8.5), (sx(s, 13, 18)[1], 32, fa - 6), pod)
        xa, xb = sx(s, 13, 18)
        lens(m, "headlamp", xa, xb, 27, 32, fa - 8.5, "round")
        m.box("lamp_stem", (*sx(s, 14.5, 16.5)[:1], 26, fa - 7), (sx(s, 14.5, 16.5)[1], 26.5, fa - 6), CHROME)
        xa, xb = sx(s, 17, 19)
        lens(m, "fender_marker", xa, xb, 24, 25.5, fa - 12, "amber")
        # a chrome air cleaner drum on the cowl's side
        cyl(m, "air_cleaner", (s * 14.5, -27), 4, 27, 34, P("blade", 3, rim=0.4, decal=lambda c: ("blade", 3.6 if c.face == "up" else 2.8 if math.floor(c.p[1]) % 3 else 2.0)), axis="y")
    steps(m, TY["HOOD1"] + 2, TY["HOOD1"] + 10, ys=(8, 12.5), x_in=TY["CW"] - 4)


def _cab_taeyang(m, B, col, body):
    """The classic long-nose's cab (the bonnet is on the chassis: _nose): square, a flat two-pane screen under a
    chrome visor, a row of five amber marker lamps on the roof's front, two chrome air horns on the roof, chrome
    trim, the twin chrome stacks behind its corners."""
    cy, belt, roof, cb = B["cy"], B["belt"], B["roof"], B["cb"]
    HT, CW, C0 = TY["HT"], TY["CW"], TY["HOOD1"]
    _nose(body, B, col)

    def extra(c):
        x, y, z = c.p
        fy = math.floor(y)
        if c.face in ("east", "west"):
            if fy == belt - 2:
                return ("blade", 3.0)
            if math.floor(z) in (C0 + 2, C0 + 16) and fy > cy + 1:
                return (col, 0.6)
            if math.floor(z) == C0 + 13 and fy == belt - 5:
                return ("blade", 3)
            if z > C0 + 18 and 26 <= fy <= 31 and math.floor(z) % 3 == 0:
                return (col, 1.2)
        return None
    paint = body_paint(col, B, extra, a=1.4, b=2.5)
    m.box("cab_lower", (-CW, cy, C0), (CW, belt, cb), paint)
    zw = C0 + 15
    for s in (1, -1):
        xa, xb = sx(s, CW - 0.25, CW)
        wp = window_decal((col, 2.6), C0 + 2, zw, belt, roof - 3, cut=lambda y, z: "frame" if z < C0 + 2.5 else None)
        m.box("side_window", (xa, belt, C0 + 1.5), (xb, roof - 3, zw), wp, faces=only(wp, "east", "west"))
        m.box("a_pillar", (*sx(s, CW - 1.5, CW)[:1], belt, C0), (sx(s, CW - 1.5, CW)[1], roof - 3, C0 + 1.5), paint)
    m.box("cab_upper", (-CW, belt, zw), (CW, roof - 3, cb), paint)
    screen(m, -CW + 1.5, CW - 1.5, belt, roof - 3, C0, split=True)

    rp = P(col, 2, rim=0.7, decal=lambda c: (col, 2.0 if c.face == "up" else 2.4))
    m.box("roof", (-CW + 1.5, roof - 2, C0 + 1.5), (CW - 1.5, roof, cb), rp)
    m.box("roof_rim", (-CW, roof - 3, C0), (CW, roof - 2, cb), paint, faces=only(paint, "north", "east", "west", "south", "up"))
    roof_edges(m, CW, roof, C0, cb, rp)
    for x in (-10, -5, 0, 5, 10):
        lens(m, "roof_marker", x - 1, x + 1, roof - 1.3, roof - 0.3, C0 + 1.4, "marker")
    vp = P("blade", 2, rim=0.5, decal=lambda c: ("blade", 3.4 if c.face == "up" else 2.2))
    m.box("visor", (-CW, roof - 3.5, C0 - 4), (CW, roof - 2.75, C0), vp, faces=only(vp, "up", "down", "north"),
          rotation=("x", -22.5, (0, roof - 2.75, C0)))
    # two air horns on the roof, chrome trumpets pointing forward
    hornp = P("blade", 3, rim=0.5, decal=lambda c: ("rubber", 0.6) if c.face == "north" else ("blade", 3.4 if c.face == "up" else 2.6))
    for x in (-6, 4):
        m.box("air_horn", (x, roof, C0 + 4), (x + 2, roof + 2, C0 + 12), hornp, faces=only(hornp, "north", "up", "east", "west"))
        m.box("air_horn", (x - 0.5, roof - 0.5, C0 + 3), (x + 2.5, roof + 2.5, C0 + 4), hornp, faces=only(hornp, "north", "up", "east", "west"))

    for s in (1, -1):
        cyl(m, "stack", (s * (CW - 1.5), cb + 2.5), 3, 16, roof + 12,
            P("blade", 3, rim=0.3, decal=lambda c: ("blade", 3.6 if c.p[0] < 0 or c.face == "up" else 2.8)), axis="y")

        def shield(c):
            return ("blade", 3.0) if math.floor(c.p[1]) % 2 else ("rubber", 0.6)
        sp = P("blade", 2, decal=shield)
        m.box("stack_shield", (*sx(s, CW - 3.5, CW + 0.5)[:1], roof - 12, cb + 4), (sx(s, CW - 3.5, CW + 0.5)[1], roof - 1, cb + 4.25), sp,
              faces=only(sp, "south", "north"))
        m.box("stack_bracket", (*sx(s, CW - 2.5, CW - 0.5)[:1], roof - 6, cb - 0.5), (sx(s, CW - 2.5, CW - 0.5)[1], roof - 5, cb + 1.5), CHROME)
        grab(m, s, CW, 20, belt + 4, C0 + 1)
    interior(m, B, CW - 1, C0 + 1, C0 + 12)
    mirrors(m, CW, belt + 3, C0 + 2, h=13)


# --- 바람기계: the low sporty wedge ------------------------------------------------------------------------------

def _cab_baram(m, B, col, body):
    """Sporty and low: green over black, the screen raked at 45 degrees, wide rounded corners, slim glowing LED slits
    over a black mesh grille with a green lip, a black sweep rising along each side, a black roof with a green
    spoiler, small aero mirrors."""
    cf, cb, cy, belt, roof, fa = B["cf"], B["cb"], B["cy"], B["belt"], B["roof"], B["fa"]
    zt = cf + 1 + (roof - 2 - belt)
    CUT = 3

    def extra(c):
        x, y, z = c.p
        ax, fy = abs(x), math.floor(y)
        t = arch_trim(c, B)
        if t:
            return t
        d = door_paint(c, col, B, cf + 4, cb - 13, cb - 17, belt - 4)
        if d:
            return d
        if c.face == "north":
            if fy < 14:
                return ("rubber", lerp(y, cy, 14, 1.2, 2.2))
            if fy == belt - 1:
                return ("rubber", 1.6)
        if c.face in ("east", "west"):
            if fy < 14:
                return ("rubber", lerp(y, cy, 14, 1.2, 2.2))
            if fy == 14:
                return ("t5_led", 0.6)
            if y < 14 + (z - (fa + 10)) * 0.35 and z > fa + 10:
                return ("rubber", 1.8)                                         # the black sweep rising to the back
        return None
    paint = body_paint(col, B, extra, a=1.5, b=2.9)
    lower_cab(m, B, paint, cut=CUT)

    for s in (1, -1):
        xa, xb = sx(s, HW - 0.25, HW)

        def cut(y, z):
            if z < cf + 1 + (y - belt) - 0.2:
                return "air"
            if z < cf + 2.4 + (y - belt):
                return "frame"
            return None
        wp = window_decal(("rubber", 2), cf, cb - 12, belt, roof - 2, cut=cut, streak=13)
        m.box("side_window", (xa, belt, cf + 0.5), (xb, roof - 2, cb - 12), wp, faces=only(wp, "east", "west"))
    screen(m, -HW + 1.5, HW - 1.5, belt, roof - 2, cf + 1, tilt=45, frame=("rubber", 2), sun=2)
    m.box("screen_sill", (-HW + CUT, belt - 0.5, cf), (HW - CUT, belt + 0.5, cf + 2.5), paint, faces=only(paint, "up", "north"))

    def quarter(c):
        x, y, z = c.p
        if c.face in ("east", "west", "south") and y > roof - 7:
            return ("rubber", 2.2 if math.floor(y) != roof - 7 else 1.0)
        if c.face in ("east", "west") and math.floor(z) == cb - 12:
            return (col, 0.8)
        return None
    m.box("cab_upper", (-HW, belt, cb - 12), (HW, roof - 2, cb), body_paint(col, B, lambda c: quarter(c) or extra(c), a=1.5, b=2.9))

    rp = P("rubber", 2, rim=0.8, decal=lambda c: ("rubber", 2.6 if c.face == "up" else 2.2))
    m.box("roof", (-HW + 1.5, roof - 2, zt - 1), (HW - 1.5, roof, cb), rp)
    roof_edges(m, HW, roof, zt - 1, cb, rp, front=False)
    m.box("roof_lip", (-HW + 1.5, roof - 2.75, zt - 1.75), (HW - 1.5, roof - 2, zt - 1), rp, faces=only(rp, "north", "down"))
    spp = P(col, 2, rim=0.7, decal=lambda c: (col, 2.1 if c.face == "up" else 1.6))
    m.box("spoiler", (-HW + 2, roof + 2.5, cb - 12), (HW - 2, roof + 3.5, cb), spp, faces=only(spp, "up", "north", "south", "down"),
          rotation=("x", -22.5, (0, roof + 2.5, cb)))
    for s in (1, -1):
        fp = P("rubber", 2)
        m.box("spoiler_fin", (*sx(s, HW - 4, HW - 3)[:1], roof, cb - 10), (sx(s, HW - 4, HW - 3)[1], roof + 4, cb), fp,
              faces=only(fp, "east", "west", "north"))

    # the face: a black mesh grille with a green lip under it, slim glowing slits at the corners, the emblem
    def grille(c):
        x, y, z = c.p
        fy = math.floor(y)
        if c.face == "north":
            if fy == 14:
                return (col, 2.6)                                              # the green lip
            return ("rubber", 0.4) if fy % 2 else ("rubber", 1.8)
        return ("rubber", 1.2)
    gp = P("rubber", 1, decal=grille)
    m.box("grille", (-11, 14, cf - 0.75), (11, 21, cf), gp, faces=only(gp, "north", "up", "east", "west", "down"))
    for s in (1, -1):
        hb = P("rubber", 1, decal=lambda c: ("rubber", 0.8))
        xa, xb = sx(s, 12, HW - CUT + 0.5)
        m.box("lamp_slit", (xa, 16, cf - 0.75), (xb, 19, cf), hb, faces=only(hb, "north", "up", "down"))
        lens(m, "drl", xa, xb, 18, 19, cf - 0.75, "drl")
        lens(m, "headlamp", *sx(s, 13, 16.5), 16.25, 17.75, cf - 0.75, "head")
    emblem(m, "baram", -3.5, 28, cf - 0.5, ("rubber", 1.2), (col, 3.0))
    interior(m, B, HW - 1, cf + 3.5, cb - 16)
    mirrors(m, HW, belt + 2, cf + 4, h=9, ramp=col, arm=P("rubber", 2), wide=False)
    steps(body, fa + 10.25, fa + 16.5, ys=(4,))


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
    EXTRAS.get(kind, lambda k: None)(kit)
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
    # the landing gear's crank: a shaft out of the left leg's gearbox, a crank arm hanging down, its handle
    m.box("leg_gearbox", (-16.5, 14, LEGS_Z - 2), (-12, 17.5, LEGS_Z + 2), P("iron", 2, rim=0.5))
    m.box("leg_crank", (-19, 15.25, LEGS_Z - 0.5), (-16.5, 16.25, LEGS_Z + 0.5), P("blacksteel", 2))
    m.box("leg_crank_arm", (-20, 9.5, LEGS_Z - 0.5), (-19, 16.25, LEGS_Z + 0.5), P("blacksteel", 2, rim=0.5))
    m.box("leg_crank_grip", (-20, 9.5, LEGS_Z + 0.5), (-19, 10.5, LEGS_Z + 3), P("rubber", 1, rim=0.5))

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

    # the rear lamps as lenses on the light bar (tail, indicator, reversing), side marker lamps along both sides (amber,
    # glowing: always on, like a real trailer's), the plate lamp
    for s in (1, -1):
        lens(m, "tail_lamp", *sx(s, 11, 13.5), 12.5, 14.5, TRL, "red", face="south")
        lens(m, "indicator", *sx(s, 13.5, 16), 12.5, 14.5, TRL, "amber", face="south")
        lens(m, "reverse_lamp", *sx(s, 16, 18.5), 12.5, 14.5, TRL, "white", face="south")
        for k in range(7):
            z = -TRL + 10 + k * 24
            lens(m, "side_marker", s * HW, s * HW, DECK0 + 1, DECK0 + 2, (z, z + 1), "marker", face="east" if s > 0 else "west")

    # a spare wheel lying in its cradle under the frame, a toolbox on the left behind the landing legs
    def spare(c):
        x, y, z = c.p
        r = math.hypot(x, z + 16)
        if c.face in ("up", "down"):
            if r > 5.2:
                return ("rubber", 1.4)
            if r > 4.4:
                return ("steel", 3.4)
            return ("steel", 2.4 if r > 1.5 else 3.6)
        return ("rubber", 2.0 if math.floor(math.atan2(z + 16, x) * 6) % 2 else 1.2)
    sp = P("rubber", 1, rim=0.3, decal=spare)
    m.box("spare_wheel", (-6.5, 7, -19.5), (6.5, 10, -12.5), sp)           # a round wheel at this size: two boxes
    m.box("spare_wheel", (-3.5, 7, -22.5), (3.5, 10, -19.5), sp)
    m.box("spare_wheel", (-3.5, 7, -12.5), (3.5, 10, -9.5), sp)
    for zz in (-21, -11):
        m.box("spare_cradle", (-7.5, 6, zz), (7.5, 7, zz + 1), IRON)

    def toolbox(c):
        x, y, z = c.p
        if c.face == "west":
            if math.floor(y) == 17:
                return ("blade", 3.0)                                            # the lid's lip
            if math.floor(y) == 15 and math.floor(z) in (-33, -29):
                return ("rubber", 0.8)                                           # latches
            return ("blade", 2.4)
        return ("blade", 2.8 if c.face == "up" else 2.0)
    m.box("toolbox", (-19.25, 12, -34), (-13, 18, -27), P("blade", 2, rim=0.6, decal=toolbox))


def rear_rods(m, xs, y0, y1, z, ramp="blade"):
    """Locking rods down a box's rear doors (they stand out of the doors at z), each with its handle and keepers."""
    rp = P(ramp, 2, rim=0.6, decal=lambda c: (ramp, 3.2 if c.face in ("west", "up") else 2.4))
    for x in xs:
        m.box("lock_rod", (x - 0.375, y0, z), (x + 0.375, y1, z + 0.75), rp)
        hx = x + (1.5 if x < 0 else -1.5)
        m.box("rod_handle", (min(x, hx) - 0.375, (y0 + y1) / 2 - 0.5, z + 0.75), (max(x, hx) + 0.375, (y0 + y1) / 2 + 0.5, z + 1.25), rp)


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
        # an icy blue wave along the foot of each side, rising towards the back, a blue line over it
        t = smooth((z - z0) / (z1 - z0))
        edge = Y0 + 6 + 9 * t
        if y < edge:
            return ("t5_ice", 2.6 if y > edge - 2 else 2.0)
        if y < edge + 1:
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
                if Y0 + 9 <= fy <= Y0 + 11:
                    return ("t5_navy", 2.4 if fy == Y0 + 11 else 1.8)          # a navy band along the foot
                t = (z - Z0) / (Z1 - Z0)
                if fy > Y0 + 11 and y < Y0 + 12 + 18 * t * t:
                    return ("t5_ice", 2.6)                                     # an icy wedge sweeping up to the back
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
        bp = Paint("blacksteel", 2, noise=0, light=False, decal=brace)
        m.box("iso_brace", (-HW + 3, Y0 + 3, zz + 1.25), (HW - 3, Y1 - 3, zz + 1.75), bp, faces=only(bp, "north", "south"))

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


# --- the loads' hardware: what stands out of their walls (locking rods, castings, rails, steps) --------------------

def _castings(m, x_half, y0, y1, z0, z1):
    """ISO corner castings at the eight corners of a box (they stand a quarter pixel proud of it)."""
    cp = P("iron", 2, rim=0.6, decal=lambda c: ("rubber", 0.8) if abs(c.p[1] - (y0 + 1)) < 0.6 or abs(c.p[1] - (y1 - 1)) < 0.6 else ("iron", 2.2))
    for sxx in (1, -1):
        for zz, zs in ((z0, 1), (z1, -1)):
            for yy, ys in ((y0, 1), (y1, -1)):
                xa, xb = sx(sxx, x_half - 2.25, x_half + 0.25)
                za, zb = sorted((zz - 0.25 * zs, zz + 2.25 * zs))
                ya, yb = sorted((yy - 0.25 * ys, yy + 2 * ys))
                m.box("casting", (xa, ya, za), (xb, yb, zb), cp)


def _x_container(kit):
    m = kit.body
    Y0, Y1 = DECK1 + 1, DECK1 + 1 + 42
    _castings(m, HW - 0.25, Y0, Y1, -TRL + 0.5, TRL - 0.5)
    rear_rods(m, (-15, -5, 5, 15), Y0 + 3, Y1 - 4, TRL - 0.5)


def _x_cold_box(kit):
    m = kit.body
    rear_rods(m, (-15, -5, 5, 15), DECK1 + 3, DECK1 + 39, TRL)

    def cover(c):
        x, y, z = c.p
        if 37 <= y < 55 and -15.5 < x < -1.5:
            return ("steel", 1.2) if math.floor(x) % 2 else ("steel", 3.0)       # the condenser's fins
        return ("steel", 2.6)
    one_face(m, "reefer_grille", (-16, 36, -TRL - 0.25), (-1, 56, -TRL), P("steel", 2, decal=cover), "north")


def _x_cold_wing(kit):
    rear_rods(kit.body, (-15, -5, 5, 15), DECK1 + 3, DECK1 + 39, TRL)


def _x_vault_armor(kit):
    m = kit.body
    rear_rods(m, (-16, -11, 11, 16), DECK1 + 3, DECK1 + 37, TRL - 1, ramp="steel")
    # armour ribs up each side (a pixel proud, riveted), a rubbing strake along the foot, hazard chevrons on the back
    Y0, Y1 = DECK1, DECK1 + 40
    rib = P("t5_armor", 2, rim=0.7, decal=lambda c: ("t5_armor", 3.0) if math.floor(c.p[1]) % 4 == 0 and c.face in ("east", "west")
            else ("t5_armor", 2.4 if c.face in ("east", "west", "up") else 1.8))
    for s in (1, -1):
        for zz in (-50, -10, 30):
            m.box("armour_rib", (*sx(s, HW, HW + 1)[:1], Y0 + 2, zz), (sx(s, HW, HW + 1)[1], Y1 - 2, zz + 2.5), rib)
        strake = P("rubber", 1, rim=0.5, decal=lambda c: ("rubber", 2.2 if c.face == "up" else 1.4))
        m.box("strake", (*sx(s, HW, HW + 1)[:1], Y0 + 5, -TRL + 7), (sx(s, HW, HW + 1)[1], Y0 + 7, -51), strake)
        m.box("strake", (*sx(s, HW, HW + 1)[:1], Y0 + 5, -47.5), (sx(s, HW, HW + 1)[1], Y0 + 7, -11), strake)
        m.box("strake", (*sx(s, HW, HW + 1)[:1], Y0 + 5, -7.5), (sx(s, HW, HW + 1)[1], Y0 + 7, 29), strake)
        m.box("strake", (*sx(s, HW, HW + 1)[:1], Y0 + 5, 32.5), (sx(s, HW, HW + 1)[1], Y0 + 7, TRL - 4), strake)

    def chevrons(c):
        x, y, z = c.p
        k = math.floor((x + (y - Y0)) / 3)
        return ("hazard", 2.6) if k % 2 else ("rubber", 0.8)
    one_face(m, "chevrons", (-19, Y0 + 1, TRL - 0.75), (19, Y0 + 4, TRL - 0.5), P("hazard", 2, decal=chevrons), "south")


def _x_vault_cash(kit):
    m = kit.body
    rear_rods(m, (-14, -6, 6, 14), DECK1 + 3, DECK1 + 31, TRL - 1, ramp="steel")
    sp = P("blade", 2, rim=0.6, decal=lambda c: ("blade", 3.2) if c.face == "up" and math.floor(c.p[2]) % 2 else ("steel", 2.6))
    m.box("rear_step", (-6, 15.5, TRL - 1), (6, 17, TRL + 1.5), sp)


def _x_tank_round(kit):
    t = kit["tank"]
    T = TANK_ROUND
    y0 = T["cy"] + T["r"] + 2.5

    def rail(c):
        x, y, z = c.p
        if c.face not in ("east", "west"):
            return raw("hazard", 3)
        if y > y0 + 2.5:
            return raw("hazard", 3 if y > y0 + 3 else 2)                        # the hand rail, yellow
        if math.floor(z) % 12 in (0, 1):
            return raw("hazard", 2)                                              # its posts
        return ("raw", CLEAR)
    for s in (1, -1):
        rp = Paint("hazard", 2, noise=0, light=False, decal=rail)
        t.box("hand_rail", (*sx(s, 5.25, 5.5)[:1], y0, T["z0"] + 12), (sx(s, 5.25, 5.5)[1], y0 + 3.5, T["z1"] - 12), rp,
              faces=only(rp, "east", "west"))


def _x_tank_iso(kit):
    m = kit.body
    Y0, Y1 = DECK1 + 1, DECK1 + 42
    _castings(m, HW, Y0, Y1, -TRL + 1, TRL - 1)

    def ladder(c):
        x, y, z = c.p
        if c.face not in ("north", "south"):
            return raw("blade", 2.4)
        if x < 9.75 or x > 12.25:
            return raw("blade", 3.0)
        return raw("blade", 3.4) if math.floor(y) % 4 == 0 else ("raw", CLEAR)
    lp = Paint("blade", 2, noise=0, light=False, decal=ladder)
    m.box("ladder", (9, Y0 + 3, TRL - 0.75), (13, Y1 - 3, TRL - 0.5), lp, faces=only(lp, "north", "south"))


EXTRAS = {"cargo_container": _x_container, "cold_box": _x_cold_box, "cold_wing": _x_cold_wing, "vault_armor": _x_vault_armor,
          "vault_cash": _x_vault_cash, "tank_round": _x_tank_round, "tank_iso": _x_tank_iso}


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
