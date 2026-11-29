"""
편의점 마무리 (docs/plans/편의점_점검.md §10, 2026-11-29): the pieces the audit left without a model. Every id is an item
of economy/content/economy/items/store.yml, shown by the store's logic with an ItemDisplay (nobody is given one).

  store_door        유리문 한 짝: an aluminium-framed glass leaf, 1 block wide and 2 tall, a long steel pull handle at its
                    free edge on both faces, a green GS26 band across the glass at chest height (readable from both
                    faces), a dark kick plate. NOT bottom-centred: the model's (8, 8, 8) is its HINGE axis at mid
                    height (the leaf runs model +x from x 8 to x 24, y -8 .. 24, centred on z 8), so the store turns
                    the display about its hinge: the left leaf faces into the store (yaw 0) and the right one out
                    (yaw 180), both running from their hinge to the middle of the doorway; open = turned 85 degrees
                    out over the pavement (StoreDoors).
  store_basket      장바구니 (a customer carrying three things or more): a red plastic basket with slotted walls, two
                    black handles folded up together, goods showing over its rim (a bag of crisps, a green bottle,
                    a cup ramen). Held hanging from the fist of a standing mannequin (bus_hold's solver); the
                    model's handles' top is the grip.
  store_basket_empty  the same basket, empty: set down at the customer's feet at the till while their things go on
                    the counter (its bottom on the display's position + 0.375: the basket's floor is drawn at y 2).
  store_clipboard   본사 점검원's clipboard: a brown board with a steel clip and a checked sheet, lying face up
                    (reading from the north, bottom on the display's position: the score sheet left on the counter);
                    held up in the fist facing out (third person) like the licences.
  store_sticker_24  the 24시 sticker on the glass by the door: a lit green disc with a white ring, "24" big and "시간"
                    under it, its print on the north face (the street), a plain white back. Centred on the display's
                    position, flat in the x-y plane.

    python3 tools/assetgen/store_assets.py --finish-only   # these five .bbmodel files + docs/previews/store_finish.png
"""

import math

from PIL import Image

from stsv_assets.bake import Paint, cyl

from models import store as S
import store_art as ART

GREEN = S.GREEN


def flat(ramp, step, **kw):
    return Paint(ramp, step, noise=0, **kw)


# ================================================================================================
# 유리문
# ================================================================================================

DOOR_W, DOOR_H = 16, 32          # px: one block wide, two tall
DOOR_T = 0.75                    # half the leaf's thickness (px)


def logo_strip(w, h, bg, fg, edge):
    """A strip w x h with GS26 in the sign's own block letters (store_art.LETTERS, 6 x 9) centred on it."""
    im = Image.new("RGBA", (w, h), ART._c(*bg))
    px = im.load()
    for x in range(w):
        for y in (0, h - 1):
            px[x, y] = ART._c(*edge)
    word = "GS26"
    tw = len(word) * 6 + (len(word) - 1) * 2
    ox, oy = (w - tw) // 2, (h - 9) // 2
    for k, ch in enumerate(word):
        for j, row in enumerate(ART.LETTERS[ch]):
            for i, v in enumerate(row):
                if v == "#" and 0 <= ox + k * 8 + i < w and 0 <= oy + j < h:
                    px[ox + k * 8 + i, oy + j] = ART._c(*fg)
    return im


def door_band():
    """The green band on the glass: GS26 in white, 64 x 12."""
    return logo_strip(64, 12, (GREEN, 2), ("snow", 2), (GREEN, 1))


def door():
    m = S.HModel("store_door", floor=None)
    x0, x1 = 8, 8 + DOOR_W                    # hinge .. free edge
    y0, y1 = 8 - DOOR_H / 2, 8 + DOOR_H / 2   # floor .. top
    frame = Paint("steel", 4, "metal", noise=0.02, rim=1.25)
    m.group("frame")
    m.box("stile", (x0, y0, 8 - DOOR_T), (x0 + 1.5, y1, 8 + DOOR_T), frame)          # the hinge stile
    m.box("stile", (x1 - 1.5, y0, 8 - DOOR_T), (x1, y1, 8 + DOOR_T), frame)          # the lock stile
    m.box("rail", (x0 + 1.5, y1 - 1.5, 8 - DOOR_T), (x1 - 1.5, y1, 8 + DOOR_T), frame)
    m.box("kick", (x0 + 1.5, y0, 8 - DOOR_T), (x1 - 1.5, y0 + 3.5, 8 + DOOR_T),
          Paint("iron", 2, "metal", noise=0.02, rim=1.1, decal=lambda c: ("iron", 3) if c.face in ("north", "south") and c.p[1] > y0 + 3 else None))
    m.box("hinge", (x0 - 0.25, y1 - 5, 8 - DOOR_T - 0.25), (x0 + 0.5, y1 - 3, 8 + DOOR_T + 0.25), flat("steel", 3))
    m.box("hinge", (x0 - 0.25, y0 + 4.5, 8 - DOOR_T - 0.25), (x0 + 0.5, y0 + 6.5, 8 + DOOR_T + 0.25), flat("steel", 3))
    m.group("glass")
    m.box("glass", (x0 + 1.5, y0 + 3.5, 8), (x1 - 1.5, y1 - 1.5, 8), Paint("ice", 3, noise=0, decal=S.glass(x0 + 1.5, x1 - 1.5, y0 + 3.5, y1 - 1.5)))
    band = S._surface("store_door_band", door_band)
    for f, z in (("north", 8 - 0.02), ("south", 8 + 0.02)):
        m.plate("band", (x0 + 1.5, 11.5, z), (x1 - 1.5, 14, z), {f: (band, [0, 0, 64, 12])}, one_sided=True)
    m.group("handle")
    steel = Paint("steel", 5, "metal", noise=0.02, rim=1.4)
    for side in (-1, 1):                      # a pull bar on each face, near the free edge
        z_in, z_out = (8 - DOOR_T, 8 - DOOR_T - 1.75) if side < 0 else (8 + DOOR_T, 8 + DOOR_T + 1.75)
        za, zb = min(z_in, z_out), max(z_in, z_out)
        bar_z = (za, za + 0.75) if side < 0 else (zb - 0.75, zb)
        m.box("bar", (x1 - 3.75, 2, bar_z[0]), (x1 - 3, 17, bar_z[1]), steel)
        pz = (bar_z[1], zb) if side < 0 else (za, bar_z[0])        # from the leaf's face to the bar's back
        for hy in (2.5, 15.5):
            m.box("post", (x1 - 3.6, hy, pz[0]), (x1 - 3.15, hy + 1, pz[1]), flat("steel", 3))
    m.bake()
    return S.gui(m, fill=0.8)


# ================================================================================================
# 장바구니
# ================================================================================================

BASKET_RED = ("pepper", 2)


def basket(full=True):
    """Drawn at twice its size (2 units a px): the basket 8 px long (x), 5.5 px deep (z), 4.5 px tall, its floor at
    model y 2, the handles' top (the grip) at model y 8.9."""
    name = "store_basket" if full else "store_basket_empty"
    m = S.HModel(name, floor=None, scale=2)

    def d(px):
        return 8 + 2 * px

    def B(nm, a, b, paint, **kw):
        m.box(nm, (d(a[0]), d(a[1]), d(a[2])), (d(b[0]), d(b[1]), d(b[2])), paint, **kw)

    bottom, rim = -6.0, -1.5                  # px: the floor and the rim's top (the grip at 3.5)
    L, D = 4.0, 2.75                          # half its length and depth (px)

    def slots(c):
        """The slotted walls: holes in rows, a solid band at the top and the bottom."""
        y = (c.p[1] - 8) / 2
        if c.face in ("up", "down") or y > rim - 1.0 or y < bottom + 0.75:
            return None
        u = (c.p[0] if c.face in ("north", "south") else c.p[2]) - 8
        if math.floor(u * 0.75) % 2 == 0 or math.floor((y - bottom) * 1.5) % 2 == 0:
            return None
        return ("raw", (0, 0, 0, 0))
    red = Paint(BASKET_RED[0], BASKET_RED[1], "lacquer", noise=0.02, rim=1.2, decal=slots)
    m.group("basket")
    t = 0.25
    B("floor", (-L + 0.25, bottom, -D + 0.25), (L - 0.25, bottom + 0.5, D - 0.25), Paint(BASKET_RED[0], 1, noise=0.02))
    B("wall", (-L, bottom, -D), (L, rim, -D + t), red)
    B("wall", (-L, bottom, D - t), (L, rim, D), red)
    B("wall", (-L, bottom, -D + t), (-L + t, rim, D - t), red)
    B("wall", (L - t, bottom, -D + t), (L, rim, D - t), red)
    lip = flat(BASKET_RED[0], 3, rim=1.2)
    B("lip", (-L - 0.25, rim, -D - 0.25), (L + 0.25, rim + 0.5, -D + 0.25), lip)
    B("lip", (-L - 0.25, rim, D - 0.25), (L + 0.25, rim + 0.5, D + 0.25), lip)
    B("lip", (-L - 0.25, rim, -D + 0.25), (-L + 0.25, rim + 0.5, D - 0.25), lip)
    B("lip", (L - 0.25, rim, -D + 0.25), (L + 0.25, rim + 0.5, D - 0.25), lip)
    # a white GS26 plate on the long sides
    for z in (-D - 0.01, D + 0.01):
        f = "north" if z < 0 else "south"
        plate = S._surface("store_basket_plate", lambda: logo_strip(40, 11, ("snow", 2), (GREEN, 2), ("snow", 1)))
        m.plate("plate", (d(-1.75), d(rim - 1.75), d(z)), (d(1.75), d(rim - 0.75), d(z)), {f: (plate, [0, 0, 40, 11])}, one_sided=True)
    m.group("handles")
    black = Paint("rubber", 1, noise=0.05, rim=1.2)
    # two handles from the long sides' middles, folded up together over the middle: each a post up and a bar across
    for z in (-D, D):
        zi = -0.25 if z < 0 else 0.25
        for x in (-2.5, 2.25):
            B("post", (x, rim + 0.5, z - 0.15), (x + 0.25, rim + 1.5, z + 0.15), black)
        B("rise", (-2.5, rim + 1.5, min(z, zi)), (2.5, rim + 2.0, max(z, zi)), black)
    B("grip", (-2.5, rim + 2.0, -0.5), (2.5, rim + 2.75, 0.5), black)
    B("grip_wrap", (-1.25, rim + 1.85, -0.6), (1.25, rim + 2.9, 0.6), Paint("rubber", 2, "speckle", noise=0.2))
    if full:
        m.group("goods")
        # a bag of crisps leaning back, a green bottle, a red cup ramen, all over the rim
        chips = Paint("corn", 2, noise=0.03, rim=1.2, decal=lambda c: ("pepper", 2) if c.face == "north" and abs(c.p[1] - d(-0.5)) < 1 else None)
        B("chips", (-3.5, bottom + 0.5, -1.75), (-0.75, rim + 1.75, 0.25), chips, rotation=("z", 22.5, (d(-2), d(bottom), d(0))))
        B("chips_crimp", (-3.5, rim + 1.75, -1.25), (-0.75, rim + 2.25, -0.25), flat("corn", 3), rotation=("z", 22.5, (d(-2), d(bottom), d(0))))
        cyl(m, "bottle", (d(1.25), d(-1.0)), 4.0, d(bottom + 0.5), d(rim + 1.0), Paint("bottle_green", 2, noise=0.02, rim=1.3,
            decal=lambda c: ("snow", 2) if abs(c.p[1] - d(rim - 1.0)) < 1.2 and c.face != "up" else None))
        cyl(m, "bottle_neck", (d(1.25), d(-1.0)), 2.0, d(rim + 1.0), d(rim + 2.0), flat("bottle_green", 1))
        cyl(m, "bottle_cap", (d(1.25), d(-1.0)), 2.5, d(rim + 2.0), d(rim + 2.5), flat(GREEN, 2))
        cyl(m, "cup", (d(2.5), d(1.25)), 5.0, d(bottom + 0.5), d(rim + 0.5), Paint("pepper", 2, noise=0.02, rim=1.2,
            decal=lambda c: ("snow", 2) if c.face == "up" else ("snow", 2) if abs(c.p[1] - d(rim - 0.5)) < 0.8 else None))
        B("sandwich", (-0.5, bottom + 0.5, 0.75), (1.0, rim - 0.25, 2.25), Paint("snow", 2, noise=0.02,
          decal=lambda c: (GREEN, 2) if c.face in ("north", "south") and c.p[1] > d(rim - 1.25) else None))
    m.bake()
    from models import bus_hold as BH
    grip = m.to_model((8, d(rim + 2.4), 8))
    tr = BH.hold_transform(grip=grip, at=BH.fist(0, 0.25), turn=BH.turn(), scale=1.0, pose=BH.STANDING)
    BH.displays(m, tr, gui_fill=0.85)
    return m


# ================================================================================================
# 클립보드
# ================================================================================================

def clip_sheet():
    """The checklist on the board, 40 x 56: a green header, rows of lines with tick boxes."""
    im = Image.new("RGBA", (40, 56), ART._c("paper", 2))
    px = im.load()
    for x in range(40):
        for y in range(2, 8):
            px[x, y] = ART._c(GREEN, 2)
    for r in range(7):
        y = 12 + r * 6
        for x in range(4, 8):
            for yy in (y, y + 3):
                px[x, yy] = ART._c("iron", 2)
        for yy in range(y, y + 4):
            px[4, yy] = ART._c("iron", 2)
            px[7, yy] = ART._c("iron", 2)
        if r % 3 != 1:                         # a tick
            px[5, y + 2] = ART._c("pepper", 2)
            px[6, y + 1] = ART._c("pepper", 2)
        for x in range(10, 34 - (r % 3) * 4):
            px[x, y + 2] = ART._c("iron", 3)
    return im


def clipboard():
    from models import bus_hold as BH
    m = S.HModel("store_clipboard", floor=8, scale=2)
    sheet = S._surface("store_clip_sheet", clip_sheet)
    m.group("board")
    m.box("board", (1, 8, -2), (15, 8.75, 17), Paint("hinoki", 2, "grain", axis="z", noise=0.04, rim=1.1))
    m.plate("sheet", (2, 8.79, 1), (14, 8.79, 16.5), {"up": (sheet, [40, 56, 0, 0])})
    m.box("clip", (4.5, 8.75, -1.5), (11.5, 9.75, 1.5), Paint("steel", 4, "metal", noise=0.02, rim=1.3))
    m.box("clip_ring", (6.75, 9.75, -1), (9.25, 10.25, 0.5), flat("steel", 3))
    grip = m.to_model((1.5, 8.4, 3))
    tr = BH.hold_transform(grip=grip, at=BH.fist(dx=0.5), turn=BH.turn(x=-90), scale=1.0, pose=BH.STANDING)
    BH.displays(m, tr, gui_fill=0.9)
    m.display["fixed"] = {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]}
    return S._face_gui(m)


# ================================================================================================
# 24시 스티커
# ================================================================================================

STICKER_PX = 11          # its width and height (px): about 0.7 block


def sticker_face():
    """64 x 64: a green disc, a white ring inside its edge, "24" big and "시간" under it, white."""
    n = 64
    im = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    px = im.load()
    c = (n - 1) / 2
    for y in range(n):
        for x in range(n):
            r = math.hypot(x - c, y - c)
            if r <= 31.5:
                px[x, y] = ART._c(GREEN, 1 if r > 29.5 else 2)
            if 26 <= r <= 27.5:
                px[x, y] = ART._c("snow", 2)
    scale_mask = ART.GA.scale_mask
    big = scale_mask([[ch == "#" for ch in row] for row in ART.DIG7["2"]], 4)
    four = scale_mask([[ch == "#" for ch in row] for row in ART.DIG7["4"]], 4)
    w = len(big[0]) + 4 + len(four[0])
    ox, oy = (n - w) // 2, 12
    for mk, dx in ((big, 0), (four, len(big[0]) + 4)):
        for j, row in enumerate(mk):
            for i, v in enumerate(row):
                if v:
                    px[ox + dx + i, oy + j] = ART._c("snow", 2)
    word = ART.mask("시간")
    ox, oy = (n - len(word[0])) // 2, 43
    for j, row in enumerate(word):
        for i, v in enumerate(row):
            if v and 0 <= ox + i < n and 0 <= oy + j < n:
                px[ox + i, oy + j] = ART._c("snow", 2)
    return im


def sticker_back():
    """The back seen through the glass: a plain white disc."""
    n = 64
    im = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    px = im.load()
    c = (n - 1) / 2
    for y in range(n):
        for x in range(n):
            if math.hypot(x - c, y - c) <= 31.5:
                px[x, y] = ART._c("snow", 1)
    return im


def sticker_24():
    m = S.HModel("store_sticker_24", floor=None, scale=1)
    face = S._surface("store_sticker_24_face", sticker_face)
    back = S._surface("store_sticker_24_back", sticker_back)
    h = STICKER_PX / 2
    m.plate("sticker", (8 - h, 8 - h, 8), (8 + h, 8 + h, 8), {"north": (face, [0, 0, 64, 64]), "south": (back, [64, 0, 0, 64])}, glow=True)
    m.bake()
    return S.gui(m, fill=0.8)


ALL5 = {"store_door": door, "store_basket": lambda: basket(True), "store_basket_empty": lambda: basket(False),
        "store_clipboard": clipboard, "store_sticker_24": sticker_24}
