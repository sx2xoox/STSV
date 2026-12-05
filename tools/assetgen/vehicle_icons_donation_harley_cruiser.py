"""
The inventory icon (16x16) of the donation vehicle 할리데이비슨 (harley_cruiser), drawn like the other vehicle icons
(pixel art on the shared Canvas, palette materials, the outline added round the outside), seen from its left side with
the front to the left: a heavy touring bagger. Two fat tyres on black discs with chrome lips under deep gloss black
fenders, the batwing fairing with its round chrome-ringed headlamp and the short smoked windshield, a passing lamp,
the pull-back bar and a mirror, the wide tall tank, the finned V-twin over the wide chrome primary cover, a floorboard,
the low thick seat stepping up to the pillion, the tour pack with its chrome line, the big hard saddlebag with its
chrome line and latch, the red tail lamp, the twin chrome pipes running back low (on the far side, behind the wheels).
"""

import vehicle_icons
from vehicle_icons import icon
from vehicle_icons_road import box, wheel
from stsv_assets.pixelart import Canvas
import models.vehicles_donation_harley_cruiser  # noqa: F401  (registers the hd_ ramps)


@icon("harley_cruiser")
def harley_cruiser():
    c = Canvas()
    K, CH, L, R = "hd_black", "hd_chrome", "hd_leather", "hd_rubber"
    # the twin pipes, on the far side: behind the wheels
    box(c, 6, 14, 15, 14, CH, 3, 1)
    # the wheels: fat tyres, chrome lips round dark discs, chrome hubs
    for cx in (3, 12):
        wheel(c, cx, 12, 3, tyre=(R, 0), rim=(CH, 3), hub=(CH, 5), spokes=False)
        c.put(cx, 11, K, 2, 4)                # a dark disc face round the hub
        c.put(cx - 1, 12, K, 1, 4)
        c.put(cx + 1, 12, K, 1, 4)
        c.put(cx, 13, K, 1, 4)
    # the deep front fender over the front tyre's top half
    box(c, 1, 8, 5, 8, K, 2, 5)
    c.put(3, 8, K, 4, 5)
    c.put(0, 9, K, 1, 5)
    c.put(0, 10, K, 1, 5)
    c.put(5, 9, K, 1, 5)
    c.line(3, 12, 4, 9, CH, 4, 6)             # the fork leg below the fairing
    # the batwing fairing: a wide black shell, the chrome-ringed headlamp in its nose, a sky line along it
    box(c, 0, 4, 4, 7, K, 1, 6)
    box(c, 1, 3, 4, 3, K, 3, 6)
    box(c, 1, 5, 4, 5, K, 4, 6)
    c.put(0, 5, CH, 5, 7)
    c.put(0, 6, "hd_lamp", 4, 7)
    c.put(1, 6, CH, 3, 7)
    c.put(1, 8, "hd_lamp", 3, 7)              # a passing lamp under it
    # the short smoked windshield, the pull-back bar's grip, a mirror
    box(c, 2, 1, 3, 2, "hd_smoke", 2, 6)
    c.put(3, 1, "hd_smoke", 4, 6)
    c.put(5, 3, CH, 4, 6)
    c.put(6, 3, R, 2, 6)
    c.put(5, 1, "hd_glass", 2, 6)
    c.put(5, 2, CH, 3, 6)
    # the wide, tall tank: gloss black, a sky streak along its crown, the chrome console on top
    box(c, 5, 5, 8, 7, K, 1, 5)
    box(c, 5, 5, 8, 5, K, 4, 5)
    box(c, 6, 4, 8, 4, CH, 4, 5)
    # the V-twin: two finned cylinders in a vee (polished fin edges), the crankcase, the wide chrome primary cover
    for x in (5, 7):
        c.put(x, 8, CH, 3, 5)
        c.put(x + 1, 8, "hd_engine", 1, 5)
        c.put(x, 9, "hd_engine", 1, 5)
        c.put(x + 1, 9, CH, 3, 5)
    box(c, 5, 10, 8, 11, "hd_engine", 1, 5)
    box(c, 5, 10, 8, 10, CH, 4, 6)
    c.put(6, 10, CH, 5, 6)
    box(c, 4, 12, 6, 12, R, 2, 6)             # the floorboard, its chrome rim
    c.put(6, 12, CH, 4, 6)
    # the low thick seat stepping up to the pillion
    box(c, 8, 6, 10, 7, L, 3, 5)
    box(c, 9, 6, 10, 6, L, 4, 5)
    box(c, 11, 5, 12, 7, L, 3, 5)
    c.put(11, 5, L, 4, 5)
    # the tour pack behind the pillion: black, a chrome line under its lid, the backrest pad
    box(c, 12, 1, 15, 4, K, 1, 6)
    box(c, 12, 1, 15, 1, K, 4, 6)
    box(c, 12, 2, 15, 2, CH, 4, 6)
    c.put(12, 3, L, 2, 7)
    c.put(12, 4, L, 2, 7)
    # the rear fender over the rear tyre, the tail lamp
    box(c, 10, 8, 15, 8, K, 2, 5)
    c.put(15, 9, K, 1, 5)
    c.put(15, 7, "hd_red", 4, 6)
    # the big hard saddlebag: gloss black, a chrome line under the lid, a latch
    box(c, 10, 8, 14, 11, K, 1, 7)
    box(c, 10, 8, 14, 8, K, 3, 7)
    box(c, 10, 9, 14, 9, CH, 4, 7)
    c.put(12, 10, CH, 5, 7)
    return c.render()


ICONS = vehicle_icons.ICONS
