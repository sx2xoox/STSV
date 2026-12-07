"""5세대 공장 (README "회사 · 공장"): the 공장 설계도 and the factory's small icons (the pallets are 3D: models/factory_pallets.py). 16x16 on the pixelart Canvas like economy_goods.py (light from the top left, the
darkest step as the outline).

    factory_blueprint   a rolled-out blue factory plan, white lines and a pencil
    tin_can             a tin can with a ribbed side and a blue paper band
    vehicle_parts       a gear and a spring on a steel bracket (the 차량 부품)
    import_goods        a slatted import crate with a blue customs stamp and a red tag
    cargo_truck_icon    the 대형 카고 트럭 from its left side, front to the left: a white cab-over, a flatbed with pallets
    cargo_truck_<style>_icon   the other four (보닛 · 커튼 · 레트로 · 블랙), the same picture in their colours

Writes economy/content/economy/textures/<name>.png directly (these icons are not part of economy_build.py).

    python3 factory_art.py [preview.png]
"""
import sys
from pathlib import Path

from PIL import Image

from stsv_assets.pixelart import Canvas

PACK = Path(__file__).resolve().parents[2] / "economy" / "content" / "economy" / "textures"
ICONS = {}


def icon(fn):
    ICONS[fn.__name__] = lambda: fn().render()
    return fn


@icon
def factory_blueprint():
    """A blue factory plan unrolled, white lines (a roof and a door), rolled up at the right, a pencil over it."""
    c = Canvas()
    c.poly([(1.0, 3.0), (12.6, 2.0), (13.4, 12.6), (1.8, 13.6)], "police_blue", 0, normal=(-0.1, -0.2, 1), lo=2, hi=4)
    c.cyl(12, 2, 14, 13, "police_blue", 1, lo=2, hi=5)
    c.line(3, 9, 6, 6, "snow", 4, z=3)
    c.line(6, 6, 9, 9, "snow", 4, z=3)
    c.line(3, 9, 3, 12, "snow", 4, z=3)
    c.line(9, 9, 9, 12, "snow", 4, z=3)
    c.line(3, 12, 9, 12, "snow", 4, z=3)
    c.line(5, 12, 5, 10, "snow", 4, z=3)
    c.line(6, 12, 6, 10, "snow", 4, z=3)
    c.line(3, 4, 10, 4, "snow", 3, z=3)
    c.tube([(4.0, 14.4), (14.6, 7.6)], [0.9, 0.9], "petal_yellow", 5, lo=2, hi=5)
    c.put(14, 7, "soot", 2, z=6)
    return c


def _box(c, x0, y0, x1, y1, mat, step, z=1):
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            c.put(x, y, mat, step, z)


@icon
def tin_can():
    """통조림 캔: a squat steel can seen a little from above, ribbed side, a blue paper band with a white fish."""
    c = Canvas()
    c.cyl(3, 4, 13, 14, "steel", 1, lo=2, hi=5)
    c.poly([(3.0, 4.0), (13.0, 4.0), (13.0, 5.6), (3.0, 5.6)], "steel", 2, normal=(0, -0.8, 1), lo=3, hi=5)
    for y in (6, 13):
        c.line(3, y, 13, y, "steel", 2, z=3)
    _box(c, 3, 8, 13, 11, "police_blue", 3, 4)
    c.line(6, 9, 9, 9, "snow", 4, z=5)
    c.line(6, 10, 9, 10, "snow", 4, z=5)
    c.put(10, 9, "snow", 4, 5)
    c.put(10, 10, "snow", 4, 5)
    c.put(11, 9, "snow", 4, 5)
    return c


@icon
def vehicle_parts():
    """차량 부품: a steel gear over a coil spring, held on a dark bracket."""
    c = Canvas()
    _box(c, 2, 12, 14, 14, "iron", 2, 1)                     # the bracket
    for x in range(9, 14):
        c.put(x, 11 - (x % 2), "steel", 4, 3)                # the spring
    c.line(9, 8, 13, 8, "steel", 3, z=3)
    c.line(9, 10, 13, 10, "steel", 3, z=3)
    for x, y in ((5, 2), (5, 10), (1, 6), (9, 6), (2, 3), (8, 3), (2, 9), (8, 9)):
        c.put(x, y, "steel", 4, 4)                           # the teeth
    c.cyl(2, 3, 9, 10, "steel", 3, lo=2, hi=5)               # the gear
    _box(c, 4, 5, 6, 7, "iron", 1, 6)                        # its hole
    return c


@icon
def import_goods():
    """수입 원자재 상자: a slatted wooden crate seen a little from above, dark corner posts, a blue customs stamp on its face,
    a red paper tag on a string."""
    c = Canvas()
    c.poly([(2.0, 3.0), (14.0, 3.0), (15.0, 5.0), (1.0, 5.0)], "wood", 0, normal=(0, -0.6, 1), lo=3, hi=5)   # the lid
    _box(c, 1, 5, 15, 14, "wood", 3, 1)
    for y in (7, 10, 13):
        c.line(1, y, 15, y, "wood_dark", 2, z=2)                     # the slats' gaps
    for x in (1, 15):
        c.line(x, 5, x, 14, "wood_dark", 1, z=3)                     # corner posts
    _box(c, 5, 8, 10, 11, "police_blue", 3, 4)                       # the customs stamp
    _box(c, 6, 9, 9, 10, "snow", 4, 5)
    c.line(6, 9, 9, 10, "police_blue", 2, z=6)
    c.line(12, 5, 13, 8, "paper", 3, z=6)                            # the tag's string
    _box(c, 12, 8, 14, 10, "signal_red", 3, 7)
    return c


def _truck_icon(cab=("car_white", 5, 3), stripe=("police_blue", 3), side=("steel", 4), bonnet=False, roof=None,
                round_lamp=False, roll=None):
    """A 대형 카고 트럭 seen from the left, front to the left: the cab (cab-over, or a bonnet in front of a short cab),
    the bed with two pallets of boxes, its drop sides, one front axle and two behind."""
    c = Canvas()
    m, top, lit = cab
    if bonnet:
        _box(c, 0, 7, 2, 11, m, top, lit)              # the bonnet
        _box(c, 0, 7, 0, 10, "steel", 5, 5)            # the grille
        _box(c, 2, 3, 4, 11, m, top, lit)              # the short cab
        _box(c, 2, 4, 3, 6, "tint", 2, 4)
        c.put(2, 4, "glass", 4, 5)
        c.line(4, 1, 4, 6, "steel", 5, z=5)            # the exhaust stack
        c.put(1, 8, "lamp", 5, 5)
    else:
        _box(c, 0, 4, 4, 11, m, top, lit)              # the cab
        _box(c, 1, 2, 4, 3, m, max(0, top - 2), lit)   # the deflector / roof
        _box(c, 0, 5, 3, 7, "tint", 2, 4)              # windscreen and side window
        c.put(1, 5, "glass", 4, 5)
        c.put(0, 10, "lamp", 5, 5 if not round_lamp else 6)
    if stripe:
        _box(c, 0 if not bonnet else 2, 9, 4, 9, stripe[0], stripe[1], 4)
    if roof:
        _box(c, 1, 1, 3, 1, roof[0], roof[1], 4)
    _box(c, 0, 11, 4, 11, "rubber", 2, 4)              # bumper
    _box(c, 5, 5, 5, 10, "steel", 2, 3)                # the headboard
    _box(c, 6, 5, 11, 8, "wood", 3, 2)                 # pallet boxes
    _box(c, 12, 6, 15, 8, "paper", 4, 2)
    c.line(9, 5, 9, 8, "fabric_red", 3, z=3)
    c.line(14, 6, 14, 8, "fabric_red", 3, z=3)
    if roll:                                           # the curtain frame: roof, posts, rolled curtains
        _box(c, 6, 3, 15, 3, "snow", 3, 4)
        for x in (6, 15):
            c.line(x, 4, x, 8, roll[0], roll[1], z=4)
    _box(c, 6, 9, 15, 10, side[0], side[1], 4)         # the drop sides
    c.line(10, 9, 10, 10, side[0], max(0, side[1] - 2), z=5)
    _box(c, 5, 11, 15, 11, "iron", 2, 3)               # chassis
    c.put(15, 10, "signal_red", 4, 5)
    from vehicle_icons_road import wheel
    for x in (3, 9, 13):
        wheel(c, x, 13, 2, tyre=("rubber", 2))
    return c


@icon
def cargo_truck_icon():
    """The white cab-over with a blue stripe and a deflector, aluminium drop sides."""
    return _truck_icon()


@icon
def cargo_truck_bonnet_icon():
    """The red bonnet truck: a long nose with a chrome grille, a short cab, an exhaust stack, polished sides."""
    return _truck_icon(cab=("signal_red", 1, 3), stripe=None, side=("steel", 5), bonnet=True)


@icon
def cargo_truck_curtain_icon():
    """The navy cab-over with a silver stripe, a curtain frame over the bed (orange rolls at the posts)."""
    return _truck_icon(cab=("police_blue", 2, 3), stripe=("steel", 5), side=("steel", 3), roll=("test_orange", 2))


@icon
def cargo_truck_retro_icon():
    """The mint-and-cream retro cab-over, round lamps, a spare tyre on the roof, wooden drop sides."""
    return _truck_icon(cab=("celadon", 2, 3), stripe=("cream", 3), side=("wood", 3), roof=("rubber", 1), round_lamp=True)


@icon
def cargo_truck_black_icon():
    """The black edition: a black cab-over with a red stripe, black drop sides."""
    return _truck_icon(cab=("rubber", 1, 3), stripe=("signal_red", 1), side=("rubber", 1))


# ---- the 공정 screens' pieces (items/factory.yml factory_ui_*, shown only inside the factory screens) ----------------

def _carton(c, dent=False, label=False, open_top=False):
    """A brown corrugated carton seen a little from above: its lid, front and the taped seam."""
    c.poly([(2.0, 4.0), (13.0, 4.0), (15.0, 6.0), (4.0, 6.0)], "clay", 2, normal=(0, -0.7, 1), lo=3, hi=5)   # the lid
    c.poly([(13.0, 4.0), (15.0, 6.0), (15.0, 14.0), (13.0, 12.0)], "clay", 1, normal=(0.7, 0, 1), lo=1, hi=3)  # the side
    _box(c, 2, 6, 13, 14, "clay", 3, 1)                       # the front (slightly lit)
    _box(c, 2, 6, 14, 6, "clay", 4, 2)
    if open_top:
        _box(c, 3, 4, 12, 5, "soot", 1, 3)                    # flaps open: dark inside
        c.line(1, 3, 4, 5, "clay", 4, z=4)
        c.line(14, 3, 11, 5, "clay", 4, z=4)
    else:
        c.line(7, 4, 8, 6, "paper", 3, z=3)                   # tape over the lid
    for y in (8, 11):
        c.line(3, y, 12, y, "clay", 2, z=2)                   # corrugation lines
    if label:
        _box(c, 4, 7, 11, 12, "snow", 4, 4)                   # the white shipping label
        c.line(6, 9, 9, 9, "soot", 2, z=5)
        c.line(6, 10, 8, 10, "soot", 2, z=5)
        c.put(9, 10, "signal_red", 4, 5)
    if dent:
        for (x, y) in ((4, 7), (5, 8), (6, 8), (7, 9), (5, 10), (8, 10), (9, 11), (10, 12)):
            c.put(x, y, "clay", 0, 6)                         # the crushed corner, a crack
        c.put(3, 6, "soot", 2, 6)
        c.put(4, 6, "soot", 2, 6)
        _box(c, 11, 12, 13, 14, "clay", 1, 5)
    return c


@icon
def factory_ui_box():
    """③ 포장대: a good carton on the belt, no label yet."""
    return _carton(Canvas())


@icon
def factory_ui_box_labeled():
    """③ 포장대: a carton with its shipping label on."""
    return _carton(Canvas(), label=True)


@icon
def factory_ui_box_dented():
    """③ 포장대: a crushed carton (take it off the belt)."""
    return _carton(Canvas(), dent=True)


@icon
def factory_ui_box_new():
    """③ 포장대 [새 상자]: a fresh carton, flaps still open, a blue arrow into it."""
    c = _carton(Canvas(), open_top=True)
    c.line(8, 0, 8, 3, "police_blue", 4, z=7)
    c.put(7, 2, "police_blue", 4, 7)
    c.put(9, 2, "police_blue", 4, 7)
    return c


@icon
def factory_ui_tape():
    """③ 포장대 [봉함]: a tape gun with its roll of brown tape and a red handle."""
    c = Canvas()
    c.ellipse(9.5, 6.5, 4.6, 4.6, "clay", 3, lo=2, hi=5, dome=0.6)   # the roll
    c.hole(9.5, 6.5, 1.8, 1.8)
    _box(c, 3, 5, 6, 7, "steel", 3, 2)                               # the frame
    c.line(2, 4, 3, 10, "steel", 2, z=3)                             # the teeth edge
    _box(c, 5, 10, 7, 14, "signal_red", 3, 4)                        # the handle
    c.line(4, 9, 8, 9, "steel", 3, z=5)
    return c


@icon
def factory_ui_done():
    """① 투입: fed (a green check on a steel tag)."""
    c = Canvas()
    _box(c, 3, 3, 12, 12, "steel", 2, 1)
    for (x, y) in ((5, 8), (6, 9), (7, 10), (8, 9), (9, 8), (10, 7), (11, 6)):
        c.put(x, y, "signal_green", 4, 4)
        c.put(x, y - 1, "signal_green", 5, 4)
    return c


def main():
    PACK.mkdir(parents=True, exist_ok=True)
    out = {}
    for name, make in ICONS.items():
        im = make()
        im.save(PACK / f"{name}.png")
        out[name] = im
    if len(sys.argv) > 1:
        sheet = Image.new("RGBA", (len(out) * 18 * 8, 18 * 8), (40, 44, 52, 255))
        for i, im in enumerate(out.values()):
            sheet.paste(im.resize((16 * 8, 16 * 8), Image.NEAREST), (i * 18 * 8 + 8, 8), im.resize((16 * 8, 16 * 8), Image.NEAREST))
        sheet.save(sys.argv[1])
    print("wrote", ", ".join(out))


if __name__ == "__main__":
    main()
