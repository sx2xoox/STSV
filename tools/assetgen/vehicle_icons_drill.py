"""
Inventory icons (16x16) of the 굴착 차량 (models/vehicles_drill.py): textures/<id>_icon.png in the core pack.

  drill_rig_icon            the rig from its left side (front to the left) like every vehicle icon: the stepped steel
                            cone with its bright picks, the hazard-striped mount plate, the open cab under its black
                            roll cage and yellow roof (the beacon on it), ore heaped in the hopper, the engine and its
                            stack, the track with its wheels
  drill_part_filter_icon    선별기: a vibrating screen: a yellow frame round a steel mesh on four springs, rock on the
                            mesh, the sorted grains falling into the tray under it
  drill_part_press_icon     압축기: a hydraulic press: two steel columns between a yellow head and bed, the bright ram and
                            its platen on a pressed ore block
  drill_part_furnace_icon   용광로: a small smelter: a dark steel shell on a yellow bed, the glowing mouth, a flue, molten
                            metal running from its spout

Pixel art on the shared Canvas (stsv_assets.pixelart), palette materials, the outline added round the outside. Written
by drill_assets.py (and build.py).
"""

from stsv_assets.pixelart import Canvas
import models.vehicles_drill  # noqa: F401  (registers the drill_ ramps the icons paint with)

ICONS = {}


def icon(vid):
    def deco(fn):
        ICONS[vid] = fn
        return fn
    return deco


def _draw(rows, colours):
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), [len(r) for r in rows]
    c = Canvas()
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in colours:
                mat, step = colours[ch]
                c.put(x, y, mat, step, z=1)
    return c


# shared: the rig's yellow (Y plain, y shaded, L lit), graphite (K, k lighter), steel (s, S lighter, w bright),
# black (B), ore (o, O lighter), a nugget (n)
COMMON = {"Y": ("drill_yellow", 3), "y": ("drill_yellow", 1), "L": ("drill_yellow", 4), "K": ("drill_graphite", 1),
          "k": ("drill_graphite", 3), "s": ("steel", 2), "S": ("steel", 3), "w": ("blade", 4), "B": ("rubber", 1),
          "o": ("drill_ore", 2), "O": ("drill_ore", 4), "n": ("gold", 4)}


@icon("drill_rig")
def drill_rig():
    rows = ["................",
            "................",
            "........a.......",
            ".....FLLLLLL....",
            "....wF.k..k...x.",
            "...SSFHk..k...x.",
            "..SwSFBk.eknOoxY",
            ".wSSsFHYYYYYYYYY",
            "..SSwFBYYYBYYyyY",
            "...SSFHyyyyyyyyr",
            "....wFKKKKKKKKKK",
            ".....FKhKhKhKhKK",
            "......KKKKKKKKK.",
            "................",
            "................",
            "................"]
    colours = {**COMMON, "F": ("blacksteel", 2), "a": ("lamp", 4), "x": ("steel", 3), "e": ("rubber", 2),
               "h": ("blade", 3), "r": ("signal_red", 4), "H": ("drill_yellow", 4), "S": ("steel", 4), "s": ("steel", 3)}
    return _draw(rows, colours).render()


@icon("drill_part_filter")
def filter_():
    rows = ["................",
            "................",
            "....OO.....o....",
            "..o.Oo..OO.oO...",
            ".LLLLLLLLLLLLLL.",
            ".YmMmMmMmMmMmMY.",
            ".YMmMmMmMmMmMmY.",
            ".YmMmMmMmMmMmMY.",
            ".yyyyyyyyyyyyyy.",
            "..w...n..o...w..",
            "...w....n...w...",
            "..w..o.....n.w..",
            ".kkkkkkkkkkkkkk.",
            ".KKKKKKKKKKKKKK.",
            "................",
            "................"]
    colours = {**COMMON, "m": ("steel", 4), "M": ("rubber", 1)}
    return _draw(rows, colours).render()


@icon("drill_part_press")
def press():
    rows = ["................",
            ".....kkkkkk.....",
            ".....kKKKKk.....",
            "..LLLLLLLLLLLL..",
            "..YYYYYYYYYYYY..",
            "..Ss..wwww..Ss..",
            "..Ss..SwwS..Ss..",
            "..Ss.kkkkkk.Ss..",
            "..Ss.KKKKKK.Ss..",
            "..Ss.OnOOoO.Ss..",
            "..Ss.oOonOo.Ss..",
            ".LLLLLLLLLLLLLL.",
            ".YYYBYBYBYBYYYY.",
            ".yyyyyyyyyyyyyy.",
            "................",
            "................"]
    return _draw(rows, COMMON).render()


@icon("drill_part_furnace")
def furnace():
    rows = ["................",
            "..........kk....",
            "..........KK....",
            "....kkkkkkKK....",
            "...kkkkkkkkkk...",
            "..kKKKKKKKKKKk..",
            "..kKKfFFFFfKKk..",
            "..kKfFgGGgFfKk..",
            "..kKfFGGGGFfKk..",
            "..kKKfFFFFfKKk..",
            "..kKKKKKKKKKKSS.",
            "..kKKKKKKKKKKkG.",
            ".LLLLLLLLLLLLLF.",
            ".YYYYYYYYYYYYYF.",
            ".yy..........yy.",
            "................"]
    colours = {**COMMON, "f": ("fire", 2), "F": ("fire", 3), "g": ("fire", 4), "G": ("fire", 5)}
    return _draw(rows, colours).render()
