"""
Inventory / hotbar icons (16x16) of the 볼링 minigame: textures/<id>_icon.png in the core pack.

  bowling_icon                 the game: a blue ball striking two pins (white, two red neck stripes)
  bowling_spin_left_icon       회전 (왼쪽): the ball under a gold arrow that hooks to the LEFT
  bowling_spin_straight_icon   회전 없음: the ball under a green arrow straight up
  bowling_spin_right_icon      회전 (오른쪽): the ball under a red arrow that hooks to the RIGHT

The three spin icons differ in shape (where the arrow's head is) and in colour, so they read apart in the hotbar.
Pixel art on the shared Canvas (stsv_assets.pixelart), palette materials, the outline added round the outside. Written
by bowling_assets.py (and build.py).
"""

import math

from stsv_assets.pixelart import Canvas
import models.bowling  # noqa: F401  (registers the bowl_ ramps the icons paint with)

ICONS = {}
INK = ("iron", 0)        # the pale pins' outline (their own darkest step is too light to read)


def icon(vid):
    def deco(fn):
        ICONS[vid] = fn
        return fn
    return deco


def _draw(layers, colours):
    """layers: lists of 16 rows, the later ones in front (their outline and contact shadow fall on the earlier ones)."""
    c = Canvas()
    for z, rows in enumerate(layers):
        assert len(rows) == 16 and all(len(r) == 16 for r in rows), [len(r) for r in rows]
        for y, row in enumerate(rows):
            for x, ch in enumerate(row):
                if ch in colours:
                    mat, step = colours[ch]
                    c.put(x, y, mat, step, z=z + 1)
    return c


# the ball (B plain, L lit, H glint, b shaded, d deep), its finger holes (k); a pin (W, w shaded, v deep, R / r stripes)
COMMON = {"B": ("bowl_blue", 3), "L": ("bowl_blue", 4), "H": ("bowl_blue", 5), "b": ("bowl_blue", 2), "d": ("bowl_blue", 1),
          "k": ("rubber", 0), "W": ("feather", 5), "w": ("feather", 3), "v": ("feather", 2),
          "R": ("toadstool", 3), "r": ("toadstool", 2), "g": ("gold", 4), "G": ("gold", 5)}


def _pin(c, base, angle, length, z, half=2.6, mat="feather", tone=0):
    """A pin drawn along its axis: base (x, y) the middle of its foot, angle degrees from straight up (+ = leaning
    right), length px. Its radius follows a pin's profile; two red stripes round the neck; the side away from the
    light (right / under) a step darker."""
    a = math.radians(angle)
    ux, uy = math.sin(a), -math.cos(a)             # along the pin (the picture's y grows downwards)
    vx, vy = math.cos(a), math.sin(a)              # across it, to its right

    def radius(t):
        if t < 0 or t > 1:
            return -1
        if t < 0.45:
            return half * (0.66 + 0.34 * math.sin(math.pi * min(1.0, (t + 0.1) / 0.55)) ** 0.8)
        if t < 0.55:
            return half * (0.66 - 0.36 * (t - 0.45) / 0.10)
        if t < 0.70:
            return half * 0.3
        return half * (0.3 + 0.34 * math.sin(math.pi * (t - 0.70) / 0.30) ** 0.5)
    for y in range(16):
        for x in range(16):
            hits, sa, st = 0, 0.0, 0.0
            for sy in range(4):
                for sx in range(4):
                    dx, dy = x + (sx + 0.5) / 4 - base[0], y + (sy + 0.5) / 4 - base[1]
                    t, w = (dx * ux + dy * uy) / length, dx * vx + dy * vy
                    r = radius(t)
                    if abs(w) <= r:
                        hits += 1
                        sa += w / max(r, 0.01)
                        st += t
            if hits < 8:
                continue
            t, w = st / hits, sa / hits
            if 0.46 <= t < 0.54 or 0.60 <= t < 0.68:
                c.put(x, y, "toadstool", 3 if w < 0.3 else 2, z=z)
            else:
                c.put(x, y, mat, (5 if w < 0.15 else 3 if w < 0.7 else 2) + tone, z=z)


def _ball(c, rows, z):
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in COMMON:
                c.put(x, y, *COMMON[ch], z=z)


@icon("bowling")
def bowling():
    c = Canvas()
    c.ink["feather"] = c.ink["car_white"] = INK
    _pin(c, (12.5, 13.4), 0, 11.6, 1, mat="car_white", tone=-1)     # the pin behind, a shade darker
    behind = set(c.px)
    _pin(c, (8.5, 14.4), 0, 12.6, 2)                                # the pin being hit
    # the front pin's outline where it stands in front of the other
    front = {p for p, v in c.px.items() if v[2] == 2}
    for (x, y) in front:
        for q in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
            if q in behind and q not in front:
                c.put(q[0], q[1], *INK, z=1)
    _ball(c, ["................"] * 8 + [
              "...BBB..........",
              "..BLLBB.........",
              ".BLHBkBb........",
              ".BLBkBBb........",
              ".BBBBkbd........",
              "..BBbbd.........",
              "...bdd..........",
              "................"], 3)
    return c.render()


BALL = ["................"] * 9 + [
        "......BBBB......",
        ".....BLLBBb.....",
        ".....BLBkBb.....",
        ".....BBkBkd.....",
        ".....BBbbbd.....",
        "......bddd......",
        "................"]

HOOK = ["................",
        "....A...........",
        "...AA...........",
        "..AAAAAAA.......",
        "..aaaaaaAA......",
        "...aa...AA......",
        "....a...Aa......",
        "........Aa......"] + ["................"] * 8

UP = ["................",
      ".......AA.......",
      "......AAAa......",
      ".....AAAAaa.....",
      ".......Aa.......",
      ".......Aa.......",
      ".......Aa.......",
      ".......Aa......."] + ["................"] * 8


def _spin(arrow, mat, lit=4, shade=3):
    return _draw([BALL, arrow], {**COMMON, "A": (mat, lit), "a": (mat, shade)}).render()


@icon("bowling_spin_left")
def spin_left():
    return _spin(HOOK, "gold", 5, 4)


@icon("bowling_spin_straight")
def spin_straight():
    return _spin(UP, "slime", 4, 3)


@icon("bowling_spin_right")
def spin_right():
    return _spin([r[::-1] for r in HOOK], "tomato", 4, 3)
