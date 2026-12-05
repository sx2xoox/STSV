"""
The inventory icon (16x16) of the donation vehicle 할리데이비슨 (harley_cruiser), drawn like the other vehicle icons
(pixel art on the shared Canvas, palette materials, the outline added round the outside), seen from its left side with
the front to the left: two fat tyres on black discs with chrome lips, the long raked chrome fork, the round chrome
headlamp, tall ape hangers with a mirror, the gloss black teardrop tank with its pinstripe, the finned V-twin over the
chrome primary cover, the low black saddle and pillion, the sissy bar, the long black rear fender with its red tail
lamp, the fringed saddlebag, the chrome straight pipes running back low (on the far side, behind the wheels).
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
    # the shotgun pipes, on the far side: behind the wheels
    box(c, 5, 13, 15, 13, CH, 3, 1)
    box(c, 6, 14, 15, 14, CH, 2, 1)
    # the wheels: fat tyres, chrome lips round dark discs, chrome hubs
    for cx in (3, 12):
        wheel(c, cx, 12, 3, tyre=(R, 0), rim=(CH, 3), hub=(CH, 5), spokes=False)
        c.put(cx, 11, K, 2, 4)                # a dark disc face round the hub
        c.put(cx - 1, 12, K, 1, 4)
        c.put(cx + 1, 12, K, 1, 4)
        c.put(cx, 13, K, 1, 4)
    # the front fender, the raked fork, the headlamp
    box(c, 1, 8, 4, 8, K, 2, 5)
    c.put(2, 8, K, 4, 5)
    c.put(0, 9, K, 1, 5)
    c.line(3, 12, 5, 5, CH, 4, 6)
    box(c, 1, 5, 2, 6, CH, 4, 6)
    c.put(1, 5, CH, 5, 6)
    c.put(0, 5, "hd_lamp", 4, 7)
    c.put(0, 6, "hd_lamp", 3, 7)
    c.put(2, 7, "hd_lamp", 3, 7)              # a passing lamp
    # the ape hanger, its grip, the mirror
    c.line(5, 4, 5, 1, CH, 4, 6)
    c.put(6, 1, R, 2, 6)
    c.put(5, 0, "hd_glass", 2, 6)
    # the teardrop tank: gloss black, a sky streak along its crown, the pinstripe
    box(c, 6, 5, 9, 6, K, 1, 5)
    box(c, 7, 5, 8, 5, K, 4, 5)
    c.put(7, 6, "hd_pin", 3, 6)
    c.put(8, 6, "hd_pin", 2, 6)
    # the V-twin: two finned cylinders in a vee (polished fin edges), the crankcase, the chrome primary cover
    for x in (6, 8):
        c.put(x, 7, CH, 3, 5)
        c.put(x, 8, "hd_engine", 1, 5)
        c.put(x + (1 if x == 8 else 0), 9, CH, 3, 5)
    c.put(7, 8, CH, 5, 5)                     # the air cleaner peeking out of the vee
    box(c, 6, 10, 9, 10, "hd_engine", 2, 5)
    box(c, 6, 11, 9, 11, CH, 4, 6)
    c.put(5, 12, CH, 3, 6)                    # the forward peg
    # the low saddle, the pillion, the sissy bar and its pad
    box(c, 10, 7, 11, 7, L, 3, 5)
    box(c, 12, 6, 13, 6, L, 3, 5)
    c.line(14, 2, 14, 7, CH, 4, 6)
    box(c, 13, 3, 13, 5, L, 2, 6)
    # the rear fender, the tail lamp
    box(c, 10, 8, 15, 8, K, 2, 5)
    c.put(12, 8, K, 4, 5)
    c.put(15, 9, K, 1, 5)
    c.put(15, 7, "hd_red", 4, 6)
    # the saddlebag: black leather, studs, a fringe under it
    box(c, 10, 9, 14, 10, L, 1, 7)
    c.put(11, 9, CH, 3, 7)
    c.put(13, 9, CH, 3, 7)
    for x in (10, 12, 14):
        c.put(x, 11, L, 2, 7)
    return c.render()


ICONS = vehicle_icons.ICONS
