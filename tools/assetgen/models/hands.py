"""
일꾼 (economy hands.yml, items/hands.yml): the two 일터 and the two 창고 in their five looks, baked models (stsv_assets/bake.py)
with the furniture conventions of models/furniture_farm.py: 16 px a block, front = north (z 0), the anchor cell x 0..16 /
z 0..16, y 0 its floor, model +x is the viewer's LEFT, the piece grows to +x and +z.

    farm_office      농장 관리소 2x2x2: a raised straw-roofed hut on four posts (원두막), a ladder in front, a lantern, seed
                     sacks, a basket of the harvest and a watering can on its floor, a hoe at its post, and its 허수아비
                     standing at its front corner (the piece is its chunk's scarecrow)
    fishing_spot     낚시 자리 1x1 (walk-through): a plank mat, a forked rod rest with a spare rod over the water, a tackle
                     box with a lantern on it, a bait bucket with a tail out of it. The worker stands in the middle.
    granary_0..4     곳간 2x1x2 (wide, one deep, two high), each tier keeping what the one before had:
                     0 a straw-roofed plank shed on a stone footing, sacks and a basket of the harvest
                     1 + shelves along the back with baskets and corn, a wheat sheaf, a third sack
                     2 the roof in grey 기와 with lifted eaves, two 옹기 jars in front, a name board
                     3 + two glowing lanterns, a stack of 가마니 (rice bags), crates of tomatoes
                     4 dancheong-painted beams, a gold-framed board, braids of garlic and dried peppers, a pumpkin pile
    fish_tank_0..4   어창 2x1x1:
                     0 a plank pallet with one hooped wooden tub (a fish's back in the water) and a bucket
                     1 two tubs and a scoop net
                     2 a long plank trough with three fish, a blue crate of fish on ice
                     3 a steel-framed glass live tank (fish behind the glass), an air pump with its hose and bubbles
                     4 a stainless live tank lit blue inside, a golden fish on its lid, a price board on a post

    mine_entrance    갱도 입구 2x2x2: a timber-framed shaft mouth cut into a rocky mound, rails coming out of the dark onto
                     the ground in front, a lantern under the lintel, a board over it, a pickaxe against the left post and a
                     little pile of ore at the right
    ore_cart_0..4    광차 2x1x1: a mine cart on a short piece of track, heaped with what came up:
                     0 a plank cart heaped with coal, a shovel at its end
                     1 + iron hoops round the cart, a crate of copper ore at the right
                     2 a riveted iron cart, iron and copper in the heap, a lantern on a post at the left
                     3 + gold in the heap and nuggets on top, a 광석 board on the post
                     4 a steel cart with gold bands, diamonds and emeralds glinting in the heap, a gold pick on the board

Machine budgets for the 창고 tiers (RenderBudget: a behavior and a tier look = 400/460/640/720/800 faces), furniture for
the 일터 (440 the 2x2x2, 300 the 1x1).
"""

import math

from economy_machines import display
from stsv_assets.bake import Paint
from models.unflicker import FlickerFree as BModel

# ================================================================================================
# Paints
# ================================================================================================

WOOD = Paint("wood", 2, "planks", axis="x", width=4)
WOOD_V = Paint("wood", 2, "planks", axis="y", width=4)
WOOD_L = Paint("wood", 3, "planks", axis="x", width=4)
POST = Paint("wood", 1, "grain", axis="y")
BEAM = Paint("wood", 1, "grain", axis="x")
DARK = Paint("wood_dark", 1, "grain", axis="x")
DARK_V = Paint("wood_dark", 1, "grain", axis="y")
STRAW = Paint("straw", 3, "grain", axis="y", noise=0.03)
STRAW_D = Paint("straw", 2, "grain", axis="y", noise=0.03)
SACK = Paint("burlap", 2, "weave", noise=0.03)
SACK_L = Paint("burlap", 3, "weave", noise=0.03)
RICE_BAG = Paint("straw", 2, "weave", noise=0.04)
ROPE = Paint("bean", 1, noise=0, rim=0.5)
BASKET = Paint("straw", 1, "weave", noise=0.02)
STONE = Paint("stone", 1, "stone")
IRON = Paint("iron", 1, "metal")
STEEL = Paint("steel", 3, "metal")
STEEL_D = Paint("steel", 1, "metal")
TILE = Paint("iron", 1, "grain", axis="z", noise=0.03)
TILE_D = Paint("iron", 0, "grain", axis="x", noise=0.02)
ONGGI = Paint("onggi", 1, "plain", noise=0.03)
ONGGI_L = Paint("onggi", 2, "plain", noise=0.02)
WATER = Paint("water", 1, noise=0.04)
ICE = Paint("ice", 3, noise=0.06)
FISH = Paint("fish_silver", 2, noise=0)
FISH_D = Paint("fish_blue", 1, noise=0)
CRATE_BLUE = Paint("truck_blue", 2, "plain", noise=0.02)
GOLD = Paint("gold", 2, "metal")
GOLD_D = Paint("gold", 1, "metal")
RED = Paint("vermilion", 2, noise=0.02)
GREEN = Paint("sign_green", 1, noise=0.02)


def flat(ramp, step, **kw):
    """A plain paint without pattern or noise (small parts)."""
    return Paint(ramp, step, noise=0, **kw)


LAMP = Paint("lamp", 2, noise=0, light=False)
LAMP_BLUE = Paint("glow_cyan", 2, noise=0, light=False)
CARROT = flat("fox", 2)
CABBAGE = Paint("cabbage", 2, noise=0.05)
POTATO = Paint("bean", 2, "speckle", noise=0.05)
BEET = flat("wine", 2)
CORN = Paint("corn", 2, "speckle", noise=0.05)
LEAF = flat("leaf", 2)
TOMATO = flat("tomato", 2)
PUMPKIN = Paint("fox", 2, "grain", axis="y", noise=0.03)
GARLIC = flat("garlic", 2)
PEPPER = flat("pepper", 2)


def fish_side(at=(), face="north"):
    """Decal: fish seen from the side behind glass: at = [(x centre, y centre, length, facing +1 / -1)]: a silver body with a
    blue back, a dark eye near the head, a forked tail."""
    def decal(c):
        if c.face != face:
            return None
        x, y = c.p[0], c.p[1]
        for (fx, fy, ln, d) in at:
            u = (x - fx) * d                      # + towards the head
            h = ln * 0.24
            body = ln * 0.36
            if abs(u) <= body:
                half = h * math.sqrt(max(0.0, 1 - (u / body) ** 2))
                if abs(y - fy) <= half + 0.25:
                    if body * 0.45 <= u <= body * 0.45 + 1 and fy + 0.1 <= y <= fy + 1.1:
                        return ("rubber", 0)
                    return ("fish_blue", 2) if y - fy > half * 0.2 else ("fish_silver", 3)
            if -ln * 0.5 <= u < -body + 0.5 and abs(y - fy) <= (-body - u) * 1.1 + 0.5:
                return ("fish_blue", 2)
        return None
    return decal


def _gold_fish():
    """Decal: the trophy fish's eye and a gill line."""
    def decal(c):
        if c.face not in ("north", "south"):
            return None
        x, y = c.p[0], c.p[1]
        if 3.5 <= x < 4.5 and 16.5 <= y < 17.5:
            return ("rubber", 0)
        if 5.25 <= x < 5.75 and 15.5 <= y < 17.5:
            return ("gold", 0)
        return None
    return decal


def ring_marks(step_every=4, ramp=("iron", 0), axis=1, lo=0.0):
    """Decal: hoop lines round a tub every `step_every` px up its sides."""
    def decal(c):
        if c.face in ("up", "down"):
            return None
        v = c.p[axis] - lo
        return ramp if 0 <= v % step_every < 1 and v > 1 else None
    return decal


def water_top(rim=0.75, ramp=("water", 1)):
    """Decal: a vessel's top as water inside a rim (the box's own paint on the rim)."""
    def decal(c):
        if c.face != "up":
            return None
        lo, hi = c.lo, c.hi
        if lo[0] + rim <= c.p[0] <= hi[0] - rim and lo[2] + rim <= c.p[2] <= hi[2] - rim:
            return ramp
        return None
    return decal


def bands(colours, axis=0, width=2):
    """Decal: 단청-like bands across a beam (colours repeat every len(colours) * width px along `axis`)."""
    def decal(c):
        k = int(c.p[axis] // width) % len(colours)
        return colours[k]
    return decal


# ================================================================================================
# helpers
# ================================================================================================

def sack(m, x0, z0, w, d, h, paint=SACK, y0=0):
    """A filled sack: body, its gathered neck and a twine tie."""
    m.box("sack", (x0, y0, z0), (x0 + w, y0 + h, z0 + d), paint)
    m.box("sack_neck", (x0 + w * 0.3, y0 + h, z0 + d * 0.3), (x0 + w * 0.7, y0 + h + 1.5, z0 + d * 0.7), paint)
    m.box("sack_tie", (x0 + w * 0.25, y0 + h + 0.25, z0 + d * 0.25), (x0 + w * 0.75, y0 + h + 0.75, z0 + d * 0.75), ROPE)


def basket(m, x0, y0, z0, w, d, h, fill):
    """A woven basket heaped with produce: fill = [(paint, (x0, z0, x1, z1), height)] in the basket's own frame."""
    m.box("basket", (x0, y0, z0), (x0 + w, y0 + h, z0 + d), BASKET)
    for (p, (a, b, c, e), hh) in fill:
        m.box("produce", (x0 + a, y0 + h - 0.5, z0 + b), (x0 + c, y0 + h - 0.5 + hh, z0 + e), p)


def jar(m, cx, cz, r, h, y0=0, paint=ONGGI, lid=ONGGI_L):
    """An 옹기 jar: a wide belly, a narrower shoulder and foot, a lid."""
    m.box("jar_foot", (cx - r * 0.7, y0, cz - r * 0.7), (cx + r * 0.7, y0 + h * 0.2, cz + r * 0.7), paint)
    m.box("jar_belly", (cx - r, y0 + h * 0.2, cz - r), (cx + r, y0 + h * 0.75, cz + r), paint)
    m.box("jar_shoulder", (cx - r * 0.75, y0 + h * 0.75, cz - r * 0.75), (cx + r * 0.75, y0 + h * 0.92, cz + r * 0.75), paint)
    m.box("jar_lid", (cx - r * 0.55, y0 + h * 0.92, cz - r * 0.55), (cx + r * 0.55, y0 + h, cz + r * 0.55), lid)


def lantern(m, x, y, z, paint=LAMP, hang=3):
    """A hanging lantern: its cord from y up, a glowing body under it and a dark cap."""
    if hang > 0:
        m.box("lantern_cord", (x - 0.25, y, z - 0.25), (x + 0.25, y + hang, z + 0.25), flat("rubber", 1, ao=0))
    m.box("lantern_cap", (x - 1.25, y - 0.75, z - 1.25), (x + 1.25, y, z + 1.25), DARK)
    m.box("lantern", (x - 1.25, y - 3.75, z - 1.25), (x + 1.25, y - 0.75, z + 1.25), paint, glow=True)
    m.box("lantern_foot", (x - 1, y - 4.25, z - 1), (x + 1, y - 3.75, z + 1), DARK)


def tub(m, x0, z0, w, d, h, fish_at=(), y0=0):
    """A hooped wooden tub of water, a fish's back breaking the surface at each (x, z) of fish_at."""
    hoops = ring_marks(4, ("iron", 0), 1, y0)
    m.box("tub", (x0, y0, z0), (x0 + w, y0 + h, z0 + d), WOOD_V(decal=lambda c: water_top()(c) or hoops(c)))
    for (fx, fz) in fish_at:
        m.box("fish_back", (fx - 2, y0 + h, fz - 0.6), (fx + 2, y0 + h + 0.5, fz + 0.6), FISH_D)
        m.box("fish_fin", (fx - 0.5, y0 + h + 0.5, fz - 0.25), (fx + 0.75, y0 + h + 1.5, fz + 0.25), FISH_D)


# ================================================================================================
# 농장 관리소 (2 x 2 x 2)
# ================================================================================================

def farm_office():
    """농장 관리소: a raised hut on four posts, straw roof in three steps with a rope along its eaves, half-walls at the
    back and sides, a ladder up its front, a lantern from the front beam, seed sacks, a basket of the harvest and a
    watering can on its floor, a hoe at the left post; its little 허수아비 in a red shirt and straw hat at the front
    left corner of the floor."""
    m = BModel("farm_office")
    m.group("frame")
    for x in (2, 27):
        for z in (1.5, 27):
            m.box("post", (x, 0, z), (x + 3, 26, z + 3), POST)
    m.box("beam", (1, 7.5, 2.5), (31, 9, 4), BEAM)
    m.box("beam", (1, 7.5, 27.5), (31, 9, 29), BEAM)
    m.box("floor", (1, 9, 1), (31, 11, 31), WOOD)
    m.box("back_wall", (5, 11, 28.25), (27, 19, 29.75), WOOD)
    m.box("side_rail", (2.75, 15, 4.5), (4.25, 16.5, 27), BEAM)
    m.box("side_rail", (27.75, 15, 4.5), (29.25, 16.5, 27), BEAM)
    m.box("front_beam", (1, 23.5, 1.25), (31, 25.5, 4.75), BEAM)

    m.group("roof")
    m.box("thatch", (0, 25.5, -2.5), (32, 28, 32), STRAW)
    m.box("thatch_rope", (0, 26, -2.75), (32, 26.75, -2.5), ROPE)
    m.box("thatch", (2.5, 28, 0.5), (29.5, 30.25, 29), STRAW_D)
    m.box("thatch", (6.5, 30.25, 5), (25.5, 32, 24.5), STRAW)

    m.group("ladder")
    for x in (9.5, 16.5):
        m.box("ladder_rail", (x, 0, -3), (x + 1.25, 11, -1.75), POST)
    for y in (2.5, 5.5, 8.5):
        m.box("ladder_rung", (10.75, y, -2.75), (16.5, y + 1, -2), BEAM)

    m.group("lantern")
    lantern(m, 15.5, 21.75, 3, hang=1.75)

    m.group("goods")
    sack(m, 6, 18, 6, 6, 7, y0=11)
    sack(m, 12.5, 21, 5, 5, 5.5, SACK_L, y0=11)
    basket(m, 6, 11, 7, 8, 7, 3.5, [(CARROT, (0.75, 0.75, 3.5, 3.5), 1.25), (CABBAGE, (3.5, 1.5, 7.25, 5.5), 2.25),
                                    (POTATO, (1, 3.75, 3.5, 6.25), 1)])
    m.box("can", (19, 11, 22), (23.5, 15, 26), STEEL)
    m.box("can_spout", (17, 13, 23.5), (19, 14, 24.5), STEEL_D)
    m.box("hoe_handle", (25.5, 0, -1), (26.5, 19, 0), POST)
    m.box("hoe_blade", (24.5, 17.5, -2.75), (27.5, 19, -1), STEEL)

    m.group("scarecrow")
    m.box("sc_mound", (24.5, 0, -8.5), (30.5, 1, -2.5), Paint("soil", 1, "speckle"))
    m.box("sc_post", (27, 1, -6), (28, 21, -5), POST)
    m.box("sc_arms", (21.5, 16.5, -6), (31.5, 17.5, -5), POST)
    m.box("sc_shirt", (24.5, 11.5, -7), (30.5, 18, -4), flat("fabric_red", 2))
    m.box("sc_belt", (24.25, 12.5, -7.25), (30.75, 13.25, -3.75), ROPE)
    m.box("sc_cuff", (21, 15.75, -6.5), (22, 18, -4.5), STRAW)
    m.box("sc_cuff", (31, 15.75, -6.5), (32, 18, -4.5), STRAW)
    m.box("sc_head", (25.5, 18, -7.5), (29.5, 22, -3.5), SACK)
    for x in (26.25, 28):
        m.box("sc_eye", (x, 20, -7.75), (x + 0.75, 20.75, -7.5), flat("rubber", 1, ao=0, rim=0))
    m.box("sc_hat", (24, 22, -9), (31, 22.75, -2), STRAW)
    m.box("sc_hat_top", (25.75, 22.75, -7.25), (29.25, 24, -3.75), STRAW_D)
    return display(m, (2, 2, 2), 0)


# ================================================================================================
# 낚시 자리 (1 x 1, walk-through)
# ================================================================================================

def fishing_spot():
    """낚시 자리: a plank mat to stand on; at its back a green tackle box with a lantern on it and a blue bait bucket with
    a tail out of it; at its front left a forked rest with a spare rod laid in it, tip out over the water."""
    m = BModel("fishing_spot")
    m.group("mat")
    m.box("mat", (0.5, 0, 0.5), (15.5, 0.5, 15.5), WOOD_L)
    m.group("tackle")
    m.box("tackle_box", (10, 0.5, 11), (15, 3.75, 15), Paint("sign_green", 1, "metal"))
    m.box("tackle_latch", (12, 2.5, 10.75), (13, 3.25, 11), STEEL)
    m.box("tackle_handle", (11.5, 3.75, 12.75), (13.5, 4.5, 13.25), flat("rubber", 1))
    lantern(m, 12.5, 9, 13, hang=0)
    m.box("lantern_foot", (11, 3.75, 11.5), (14, 4.5, 14.5), DARK)
    m.group("bucket")
    ribs = ring_marks(3, ("truck_blue", 1), 1, 0.5)
    m.box("bucket", (1.5, 0.5, 10.5), (6, 5, 15), CRATE_BLUE(decal=lambda c: water_top(0.5)(c) or ribs(c)))
    m.box("bucket_tail", (3, 4.75, 13.25), (4.5, 7, 14), FISH)
    m.box("bucket_handle", (1.25, 5, 12.5), (6.25, 5.5, 13), STEEL_D)
    m.group("rest")
    m.box("rest", (12.75, 0.5, 1.5), (13.75, 6.5, 2.5), POST)
    m.box("rest_fork", (12.25, 6.5, 1.5), (12.75, 8, 2.5), POST)
    m.box("rest_fork", (13.75, 6.5, 1.5), (14.25, 8, 2.5), POST)
    rot = ("x", 22.5, (13.25, 7, 2))
    m.box("rod", (13, 6.75, -13), (13.5, 7.25, 9), flat("wood_dark", 1), rotation=rot)
    m.box("rod_grip", (12.75, 6.5, 5), (13.75, 7.5, 9.5), flat("cream", 2), rotation=rot)
    m.box("rod_reel", (12, 5.5, 4), (13, 6.75, 5.5), STEEL, rotation=rot)
    return display(m, (1, 1, 1), 0)


# ================================================================================================
# 곳간 (2 wide x 1 deep x 2 high) in five looks
# ================================================================================================

def granary(tier):
    m = BModel(f"granary_{tier}")
    tiled, lit, grand = tier >= 2, tier >= 3, tier >= 4

    m.group("frame")
    m.box("footing", (0, 0, 0), (32, 2, 16), STONE)
    m.box("floor", (1, 2, 1), (31, 3, 15), WOOD)
    beam = BEAM(decal=bands([("vermilion", 2), ("sign_green", 1), ("cream", 3), ("sign_green", 1)], 0, 2)) if grand else BEAM
    post = DARK_V if grand else POST
    for x in (1, 28.5):
        m.box("post", (x, 3, 0.75), (x + 2.5, 23, 3.25), post)
        m.box("post", (x, 3, 12.75), (x + 2.5, 23, 15.25), post)
    m.box("back_wall", (3.5, 3, 13.5), (28.5, 23, 15), WOOD)
    m.box("side_wall", (1.5, 3, 3.25), (3, 23, 12.75), WOOD_V)
    m.box("side_wall", (29, 3, 3.25), (30.5, 23, 12.75), WOOD_V)
    m.box("front_beam", (1, 21, 0.5), (31, 23.5, 3.25), beam)

    m.group("roof")
    if tiled:
        m.box("tiles", (0, 23.5, -3), (32, 25.5, 18), TILE)
        for x in (0, 28.5):
            m.box("eave_lift", (x, 25.5, -3), (x + 3.5, 26.75, -0.5), TILE_D)
        m.box("tiles", (2, 25.5, -0.5), (30, 28, 16), TILE)
        m.box("tiles", (4, 28, 2.5), (28, 30, 13), TILE)
        m.box("ridge", (2.5, 30, 6.5), (29.5, 31.5, 9), TILE_D)
        for x in (1.5, 28):
            m.box("ridge_end", (x, 30, 6), (x + 2.5, 31.75, 9.5), TILE_D)
    else:
        m.box("thatch", (0, 23.5, -3), (32, 26.5, 18), STRAW)
        m.box("thatch_rope", (0, 24, -3.25), (32, 24.75, -3), ROPE)
        m.box("thatch", (1.5, 26.5, -0.5), (30.5, 29, 15.5), STRAW_D)
        m.box("thatch", (3.5, 29, 2.5), (28.5, 30.75, 12.5), STRAW)
        m.box("ridge_rope", (3, 30.75, 6.75), (29, 31.75, 8.25), ROPE)

    m.group("goods")
    sack(m, 4, 5, 6, 6, 8, y0=3)
    sack(m, 10.5, 6.5, 5, 5, 6, SACK_L, y0=3)
    basket(m, 21, 3, 5, 6, 6, 4, [(CARROT, (0.5, 0.5, 3, 3), 1.25), (CABBAGE, (2.75, 2.5, 5.5, 5.5), 2),
                                  (BEET, (0.5, 3.25, 2.5, 5.5), 1)])
    if tier >= 1:
        for y in (12.5, 18):
            m.box("shelf", (3.5, y, 10), (28.5, y + 0.75, 13.5), BEAM)
        basket(m, 5, 13.25, 10.25, 5, 3, 2.5, [(POTATO, (0.5, 0.5, 4.5, 2.5), 1)])
        basket(m, 11, 13.25, 10.25, 5, 3, 2.5, [(CARROT, (0.5, 0.5, 4.5, 2.5), 1)])
        m.box("wheat_bundle", (18, 13.25, 10.5), (22.5, 15.5, 13), STRAW(axis="x"))
        m.box("wheat_tie", (19.75, 13, 10.25), (20.75, 15.75, 13.25), ROPE)
        for x in (6, 22.5):
            m.box("corn", (x, 18.75, 10.75), (x + 2.5, 22.5, 12.5), CORN)
            m.box("corn_husk", (x + 0.5, 18.75, 12.5), (x + 2, 21.5, 13), LEAF)
        m.box("sheaf", (16, 3, 2.5), (19.5, 13, 6), STRAW)
        m.box("sheaf_tie", (15.75, 6.5, 2.25), (19.75, 7.5, 6.25), ROPE)
        m.box("sack_lying", (4, 3, 1), (11, 6.5, 4.5), SACK_L)
        m.box("sack_lying_tie", (10.25, 3.5, 1.5), (11.25, 6, 4), ROPE)
    if tiled:
        jar(m, 5.5, -3.5, 2.75, 8)
        jar(m, 26.5, -3.5, 2.25, 6.5)
        m.box("board", (10, 18.5, 0), (22, 20.75, 0.5),
              Paint("wood_dark", 2, "grain", axis="x", decal=_board_frame((10, 22), (18.5, 20.75), grand)))
    if lit:
        lantern(m, 4.25, 20.5, -0.5, hang=0.5)
        lantern(m, 27.75, 20.5, -0.5, hang=0.5)
        for (x0, y0, z0, x1, y1, z1) in ((20.5, 3, 0.75, 27.5, 6, 4.5), (21, 6, 1, 27, 9, 4.25), (21.5, 9, 1.25, 26.5, 11.5, 4)):
            m.box("rice_bag", (x0, y0, z0), (x1, y1, z1), RICE_BAG)
        m.box("crate", (15.75, 3, 7), (20.75, 6.5, 11.5), WOOD)
        m.box("crate_fill", (16.25, 6.5, 7.5), (20.25, 7.25, 11), TOMATO)
    if grand:
        for x in (5, 25.5):
            m.box("garlic_braid", (x, 14, -0.25), (x + 1.5, 21, 0.75), GARLIC)
        for x in (8, 22.5):
            m.box("pepper_string", (x, 13.5, -0.25), (x + 1, 21, 0.75), PEPPER)
        m.box("pumpkin", (11.5, 0, -4.5), (17, 3.5, -0.5), PUMPKIN)
        m.box("pumpkin_stem", (13.75, 3.5, -2.75), (14.75, 4.5, -2.25), LEAF)
        m.box("pumpkin", (17.5, 0, -4), (21, 2.75, -0.75), PUMPKIN)
    return display(m, (2, 2, 1), 0)


def _board_frame(xs, ys, gold):
    """Decal: a name board's frame (cream, or gold on the 4강) and two dark marks like painted letters."""
    frame = ("gold", 2) if gold else ("cream", 2)

    def decal(c):
        if c.face != "north":
            return None
        x, y = c.p[0], c.p[1]
        if x < xs[0] + 0.5 or x > xs[1] - 0.5 or y < ys[0] + 0.5 or y > ys[1] - 0.5:
            return frame
        mid = (xs[0] + xs[1]) / 2
        if abs(y - (ys[0] + ys[1]) / 2) < 0.6 and (mid - 4 < x < mid - 0.75 or mid + 0.75 < x < mid + 4):
            return ("cream", 3)
        return None
    return decal


# ================================================================================================
# 어창 (2 wide x 1 deep x 1 high) in five looks
# ================================================================================================

def fish_tank(tier):
    m = BModel(f"fish_tank_{tier}")
    m.group("base")
    m.box("pallet", (0.5, 0, 0.5), (31.5, 1.5, 15.5), WOOD)
    if tier <= 1:
        tub(m, 17, 2, 13, 12, 8.5, [(23.5, 8)], y0=1.5)
        if tier == 1:
            tub(m, 2.5, 3, 11, 10, 7.5, [(7, 7.5), (9.5, 10)], y0=1.5)
            m.box("net_pole", (14.5, 1.5, 13.5), (15.5, 15, 14.5), POST)
            m.box("net_hoop", (13, 13, 13.25), (17, 16, 13.5), flat("rubber", 1, rim=0.3))
            m.box("net_bag", (13.5, 10.5, 13.5), (16.5, 13, 14.5), flat("cream", 1, rim=0.3))
        else:
            ribs = ring_marks(3, ("truck_blue", 1), 1, 1.5)
            m.box("bucket", (4, 1.5, 4), (10, 7.5, 10), CRATE_BLUE(decal=lambda c: water_top(0.5)(c) or ribs(c)))
            m.box("bucket_handle", (3.75, 7.5, 6.75), (10.25, 8, 7.25), STEEL_D)
    elif tier == 2:
        slats = ring_marks(4, ("wood_dark", 0), 1, 1.5)
        m.box("trough", (1.5, 1.5, 4), (22, 9, 15), WOOD_V(decal=lambda c: water_top(1)(c) or slats(c)))
        for (fx, fz) in ((6, 7.5), (12, 11), (17.5, 8)):
            m.box("fish_back", (fx - 2.25, 9, fz - 0.6), (fx + 2.25, 9.5, fz + 0.6), FISH_D)
            m.box("fish_fin", (fx - 0.5, 9.5, fz - 0.25), (fx + 0.75, 10.5, fz + 0.25), FISH_D)
        m.box("crate", (23, 1.5, 3), (31, 7, 13), CRATE_BLUE)
        m.box("crate_ice", (23.5, 6.5, 3.5), (30.5, 7.25, 12.5), ICE)
        for z in (5, 8.5):
            m.box("crate_fish", (24, 7.25, z), (30, 8.25, z + 2.25), FISH)
        m.box("crate", (23.5, 7, 13), (30.5, 9, 15.5), CRATE_BLUE)
    else:
        top = tier >= 4
        frame = STEEL if top else STEEL_D
        fish = ((8, 7.5, 9, 1), (17, 4.5, 8, -1), (15, 9.5, 5, 1)) + (((23, 7.5, 7, -1),) if top else ())
        side = fish_side(at=fish)
        surface = water_top(0.5, ("glow_cyan", 1) if top else ("water", 1))
        x1 = 27.5 if top else 24
        m.box("tank_glass", (2, 1.5, 3), (x1, 12, 14), Paint("water", 3, noise=0.02, decal=lambda c: surface(c) or side(c)))
        m.box("tank_frame", (1.5, 1.5, 2.5), (x1 + 0.5, 2.5, 14.5), frame)
        for (a, b) in (((1.5, 2.5), (x1 + 0.5, 3.25)), ((1.5, 13.75), (x1 + 0.5, 14.5))):
            m.box("tank_rim", (a[0], 11.5, a[1]), (b[0], 12.5, b[1]), frame)
        for x in (1.5, x1 - 0.5):
            m.box("tank_rim", (x, 11.5, 3.25), (x + 1, 12.5, 13.75), frame)
            m.box("tank_corner", (x, 2.5, 2.5), (x + 1, 11.5, 3.25), frame)
        if top:
            m.box("tank_lid", (2.5, 12, 3.25), (10, 12.75, 13.75), STEEL)
            m.box("trophy_base", (4, 12.75, 6.5), (9, 13.75, 10.5), GOLD_D)
            m.box("trophy_post", (6, 13.75, 8), (7, 15, 9), GOLD_D)
            m.box("trophy_fish", (2.5, 15, 8), (8.5, 18, 9), GOLD(decal=_gold_fish()))
            m.box("trophy_tail", (8.5, 14.75, 8), (10.5, 18.25, 9), GOLD)
            m.box("trophy_fin", (4.5, 18, 8.25), (7, 19, 8.75), GOLD_D)
            m.box("board_post", (29.5, 1.5, 7), (30.5, 20, 8), POST)
            m.box("board", (27.5, 14, 6.5), (32, 19.5, 7), Paint("cream", 3, noise=0, decal=_price_marks()))
        else:
            m.box("pump", (25.5, 1.5, 5), (30.5, 6.5, 11), flat("signal_blue", 1))
            m.box("pump_grill", (26, 3, 4.75), (30, 5.5, 5), STEEL_D)
            m.box("hose", (24.25, 5.5, 7.5), (25.5, 6.25, 8.25), flat("rubber", 1))
            m.box("hose", (24.25, 6.25, 7.5), (25, 13.5, 8.25), flat("rubber", 1))
            m.box("hose", (20.5, 12.75, 7.5), (24.25, 13.5, 8.25), flat("rubber", 1))
            m.box("hose", (20.5, 10, 7.5), (21.25, 12.75, 8.25), flat("rubber", 1))
            for (bx, by) in ((20.25, 3), (21, 6.25), (20.25, 10)):
                m.box("bubble", (bx, by, 2.75), (bx + 1, by + 1, 3), flat("snow", 2, ao=0, rim=0))
    return display(m, (2, 1, 1), 0)


def _price_marks():
    """Decal: a 시세 board's dark lines (prices) and a red heading line."""
    def decal(c):
        if c.face not in ("north", "south"):
            return None
        y = c.p[1]
        if 18 <= y < 18.75:
            return ("vermilion", 2)
        if y < 18 and int(y * 2) % 3 == 0 and 27.5 < c.p[0] < 31.5:
            return ("wood_dark", 1)
        return None
    return decal


# ================================================================================================
# 갱도 입구 (2 x 2 x 2)
# ================================================================================================

ROCK = Paint("stone", 1, "stone", noise=0.04)
ROCK_D = Paint("stone", 0, "stone", noise=0.04)
VOID = flat("rubber", 0, ao=0, rim=0)
COAL = Paint("soot", 1, "speckle", noise=0.05)
COPPER = Paint("copper", 2, "speckle", noise=0.04)
IRON_ORE = Paint("terracotta", 3, "speckle", noise=0.04)
GOLD_ORE = Paint("gold", 2, "speckle", noise=0.03)


def specks(colours, every=3):
    """Decal: ore specks over a heap's faces, picked by a hash of the texel (colours = ramps, a speck about every `every` px)."""
    def decal(c):
        x, y, z = int(c.p[0] * 2), int(c.p[1] * 2), int(c.p[2] * 2)
        h = (x * 73856093) ^ (y * 19349663) ^ (z * 83492791)
        if h % (every * every * 2) != 0:
            return None
        return colours[(h // 7) % len(colours)]
    return decal


def mine_entrance():
    """갱도 입구: a rocky mound with the shaft's dark mouth, two timber posts and a lintel with a cap, a board over it, the
    track coming out of the dark onto the ground in front (ties under two iron rails), a lantern under the lintel, a
    pickaxe leaning on the left post, a little pile of coal, copper and iron ore at the front right."""
    m = BModel("mine_entrance")
    m.group("mound")
    m.box("rock", (0, 0, 8), (32, 20, 32), ROCK(decal=specks([("soot", 0), ("copper", 1)], 5)))
    m.box("rock", (3, 20, 11), (29, 27, 32), ROCK_D)
    m.box("rock", (8, 27, 15), (24, 31, 30), ROCK)
    moss = Paint("cucumber", 1, "speckle", noise=0.08, decal=specks([("leaf_dark", 1), ("sprout", 1), ("stone", 2)], 2))
    m.box("moss", (10, 31, 18), (19, 31.5, 27), moss)
    m.box("moss", (3.5, 27, 22), (8, 27.5, 30), moss)
    m.box("shaft", (9.5, 0, 7.75), (22.5, 16.5, 8.25), VOID)

    m.group("frame")
    for x in (7, 22.5):
        m.box("post", (x, 0, 4.75), (x + 2.5, 18, 7.5), DARK_V)
    m.box("lintel", (6, 18, 4.5), (26, 21, 7.75), DARK)
    m.box("lintel_cap", (5.5, 21, 4), (26.5, 22, 8), BEAM)
    m.box("board", (10.5, 22, 5.5), (21.5, 26, 6.25), Paint("cream", 2, noise=0, decal=_board_frame((10.5, 21.5), (22, 26), False)))

    m.group("track")
    for z in (-5.5, -2, 1.5, 5):
        m.box("tie", (10, 0, z), (22, 0.5, z + 1.5), DARK)
    for x in (12, 19):
        m.box("rail", (x, 0.5, -6), (x + 1, 1.25, 7.5), IRON)

    m.group("lantern")
    lantern(m, 16, 18, 6, hang=0)

    m.group("tools")
    rot = ("z", -22.5, (3.5, 0, 3))
    m.box("pick_handle", (3, 0, 2.5), (4, 15, 3.5), POST, rotation=rot)
    m.box("pick_head", (0.5, 13.5, 2.25), (7.5, 15, 3.75), STEEL, rotation=rot)

    m.group("ore")
    m.box("ore", (24.5, 0, 0.5), (28.5, 2, 4), COAL)
    m.box("ore", (27, 0, 2.5), (30.5, 1.75, 6), COPPER)
    m.box("ore", (25.5, 2, 1.25), (28, 3.5, 3.5), IRON_ORE)
    return display(m, (2, 2, 2), 0)


# ================================================================================================
# 광차 (2 wide x 1 deep x 1 high) in five looks
# ================================================================================================

def ore_cart(tier):
    m = BModel(f"ore_cart_{tier}")
    m.group("track")
    for x in (1.5, 9.5, 17.5, 25.5):
        m.box("tie", (x, 0, 1.5), (x + 2.5, 0.5, 14.5), DARK)
    for z in (3.5, 11.5):
        m.box("rail", (0, 0.5, z), (32, 1.25, z + 1), IRON)

    m.group("cart")
    steel = tier >= 2
    if tier >= 4:
        body = STEEL(decal=bands([("gold", 2), ("steel", 3), ("steel", 3), ("steel", 3)], 0, 2))
    elif steel:
        body = Paint("iron", 1, "metal", decal=ring_marks(3, ("iron", 0), 0, 5))
    elif tier == 1:
        body = WOOD(decal=ring_marks(5, ("iron", 0), 0, 5))
    else:
        body = WOOD
    m.box("cart", (5, 3, 2.75), (25, 10.5, 13.25), body)
    m.box("cart_rim", (4.5, 10.5, 2.25), (25.5, 11.25, 13.75), STEEL_D if steel else DARK)
    for x in (6.5, 19.5):
        for z in (2, 13.25):
            m.box("wheel", (x, 0.75, z), (x + 4, 4.75, z + 0.75), flat("blacksteel", 1))
    m.box("axle", (7, 2.25, 2.75), (24, 3, 13.25), STEEL_D)

    m.group("heap")
    colours = [("soot", 0), ("soot", 1)]
    if tier >= 1:
        colours.append(("copper", 2))
    if tier >= 2:
        colours.append(("terracotta", 3))
    if tier >= 3:
        colours.append(("gold", 3))
    heap = Paint("soot", 1, "speckle", noise=0.05, decal=specks(colours, 2))
    m.box("heap", (5.5, 11.25, 3.25), (24.5, 12.75, 12.75), heap)
    m.box("heap", (8, 12.75, 4.5), (21.5, 14.25, 11.5), heap)
    m.box("lump", (10.5, 14.25, 6), (14, 15.5, 9), COAL)
    if tier >= 3:
        m.box("nugget", (16, 14.25, 7), (18, 15.25, 9), GOLD)
        m.box("nugget", (12, 12.75, 10.75), (13.5, 13.75, 12), GOLD)
    if tier >= 4:
        m.box("gem", (18.5, 14.25, 5.5), (20, 16, 7), Paint("glow_cyan", 3, noise=0), glow=True)
        m.box("gem", (14.5, 15.5, 7), (15.75, 16.75, 8.25), Paint("ice", 3, noise=0), glow=True)
        m.box("gem", (9, 12.75, 4.75), (10.5, 14.25, 6.25), flat("bottle_green", 2), glow=True)

    m.group("side")
    if tier == 0:
        m.box("shovel_handle", (27, 0.5, 12), (28, 13, 13), POST)
        m.box("shovel_blade", (26, 0.5, 11.5), (29, 4, 12), STEEL)
    elif tier == 1:
        m.box("crate", (26, 1.25, 3.5), (31, 6, 12.5), WOOD)
        m.box("crate_ore", (26.5, 6, 4), (30.5, 7.25, 12), COPPER)
    else:
        m.box("post", (1, 0.5, 7), (2.5, 22, 8.5), POST)
        lantern(m, 3.75, 20, 7.75, hang=0)
        m.box("lantern_arm", (2.5, 20, 7.25), (4.25, 20.75, 8.25), DARK)
        if tier >= 3:
            m.box("board", (-0.5, 12, 6.25), (4, 17, 7), Paint("cream", 2, noise=0, decal=_board_frame((-0.5, 4), (12, 17), tier >= 4)))
        if tier >= 4:
            m.box("gold_pick", (-0.25, 17.5, 6.5), (3.75, 18.5, 7), GOLD)
            m.box("gold_pick_handle", (1.25, 15.25, 6.5), (2, 18, 7), GOLD_D)
        m.box("crate", (26, 1.25, 3.5), (31, 6, 12.5), STEEL_D if tier >= 3 else WOOD)
        m.box("crate_ore", (26.5, 6, 4), (30.5, 7.25, 12), GOLD_ORE if tier >= 3 else IRON_ORE)
    return display(m, (2, 1, 1), 0)


# ================================================================================================
# Registry
# ================================================================================================

# 농장 관리소 · 낚시 자리 (farm_office, fishing_spot) are kept as functions only: 3.200.0 dropped them (workers live in a 숙소)
ALL = {"mine_entrance": mine_entrance}
for _t in range(5):
    ALL[f"granary_{_t}"] = (lambda t: lambda: granary(t))(_t)
    ALL[f"fish_tank_{_t}"] = (lambda t: lambda: fish_tank(t))(_t)
    ALL[f"ore_cart_{_t}"] = (lambda t: lambda: ore_cart(t))(_t)
