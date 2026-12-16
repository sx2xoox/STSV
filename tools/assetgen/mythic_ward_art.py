"""
결계 (a 메아리 결계석 set on the 강화대, MythicModule): what is shown round the 신화의 주괴 while it is warded, two 2D animated
looks in clean teal (no model):

    mythic_ward_bubble   the shield: a see-through sphere seen from anywhere (a camera-facing display): a bright rim, a
                         glow in three steps inward, a net of hexagons curving with the sphere's surface, a highlight arc;
                         a wave lights the cells one row after another, and runs round the rim
    mythic_ward_sigil    the circle it stands on (laid flat on the anvil, it turns): two rings with runes between them, a
                         six-pointed star, a small ring and a dot; a light runs from rune to rune

Each is a 64 x (64 * N) strip, frames top to bottom, with its .png.mcmeta. The item definitions economy:mythic/ward_bubble
and economy:mythic/ward_sigil (content assets/economy/items/mythic) point at them.

    python3 tools/assetgen/mythic_ward_art.py                   # -> economy/content/economy/textures/mythic_ward_*.png
    python3 tools/assetgen/mythic_ward_art.py --gif out.gif     # + an enlarged moving preview of both
"""
import json
import math
import sys
from pathlib import Path

from PIL import Image

HERE = Path(__file__).parent
sys.path.insert(0, str(HERE))
from stsv_assets.color import oklch_to_rgb

OUT = HERE.parent.parent / "economy" / "content" / "economy" / "textures"
S = 64
N = 16          # frames
FT = 2          # ticks a frame: a loop is 1.6 s
HUE = 195       # clean teal


def C(L, c, h=HUE, a=255):
    return tuple(oklch_to_rgb(L, c, h)) + (a,)


RIM = C(0.93, 0.09)
GLOW = [C(0.84, 0.12), C(0.80, 0.13), C(0.76, 0.13)]    # the glow's steps, outside in
NET = C(0.95, 0.08)
LIT = C(0.90, 0.11)
SHINE = C(0.99, 0.03, 200)


def over(dst, src):
    """src (r, g, b, a) laid over dst."""
    sa, da = src[3] / 255, dst[3] / 255
    a = sa + da * (1 - sa)
    if a <= 0:
        return (0, 0, 0, 0)
    return tuple(int(round((src[i] * sa + dst[i] * da * (1 - sa)) / a)) for i in range(3)) + (int(round(a * 255)),)


def with_a(c, a):
    return c[:3] + (int(max(0, min(255, a))),)


# ------------------------------------------------------------------------------------------------ the shield

R = 30.6        # texels: the sphere's edge


def hex_cell(u, v, size):
    """The hexagon (pointy top) a point of the plane is in: its centre (axial q, r) and how far the point is from its edge
    (0 on the edge, 1 at the centre)."""
    q = (math.sqrt(3) / 3 * u - v / 3) / size
    r = (2 / 3 * v) / size
    # cube round
    x, z = q, r
    y = -x - z
    rx, ry, rz = round(x), round(y), round(z)
    dx, dy, dz = abs(rx - x), abs(ry - y), abs(rz - z)
    if dx > dy and dx > dz:
        rx = -ry - rz
    elif dy > dz:
        ry = -rx - rz
    else:
        rz = -rx - ry
    cu = size * math.sqrt(3) * (rx + rz / 2)
    cv = size * 1.5 * rz
    du, dv = u - cu, v - cv
    # distance to the edge of a pointy-top hexagon of circumradius `size` (its inradius is size * sqrt(3) / 2)
    ins = size * math.sqrt(3) / 2
    e = max(abs(du), abs(du) / 2 + abs(dv) * math.sqrt(3) / 2)
    return (rx, rz), (cu, cv), 1 - e / ins


def bubble(t):
    """One frame (t of N) of the shield."""
    im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    px = im.load()
    c0 = (S - 1) / 2
    wave = -1.25 + 2.5 * t / N          # the lit row's height on the sphere (normal y), bottom to top
    run = 2 * math.pi * t / N           # the light round the rim
    for j in range(S):
        for i in range(S):
            x, y = (i - c0) / R, (c0 - j) / R
            d = math.hypot(x, y)
            if d > 1:
                continue
            col = (0, 0, 0, 0)
            # the glow: three steps in from the rim, clear in the middle (the 주괴 is seen through)
            if d > 0.62:
                step = 0 if d > 0.87 else 1 if d > 0.75 else 2
                col = with_a(GLOW[step], (92, 50, 24)[step])
            # the net: hexagons on the sphere (its surface spread flat by angle, so they bend and shrink to the rim)
            nz = math.sqrt(max(0.0, 1 - d * d))
            lon, lat = math.atan2(x, nz), math.asin(max(-1, min(1, y)))
            (q, r), (cu, cv), inside = hex_cell(lon * 3.2, lat * 3.2, 0.62)
            edge = inside < 0.16 + 0.10 * (1 - nz)       # lines a little wider where the surface turns away
            if d > 0.58 and edge:
                col = over(col, with_a(NET, 60 if d < 0.72 else 110 if d < 0.86 else 170))
            # the wave: cells whose middle is near the lit height glow, the row behind it a little less
            if d > 0.58 and not edge:
                cy = math.sin(cv / 3.2)
                k = wave - cy
                if 0 <= k < 0.28:
                    col = over(col, with_a(LIT, 120 if k < 0.14 else 60))
            # the rim, and the light running round it
            if d > 0.94:
                col = with_a(RIM, 235)
                a = math.atan2(y, x)
                gap = abs((a - run + math.pi) % (2 * math.pi) - math.pi)
                if gap < 0.35:
                    col = with_a(SHINE, 255)
            # the highlight: an arc in the upper left
            a = math.atan2(y, x)
            if 0.80 < d < 0.89 and math.radians(118) < a < math.radians(152):
                col = over(col, with_a(SHINE, 210))
            px[i, j] = col
    return im


# ------------------------------------------------------------------------------------------------ the circle

RUNES = [
    [".#.", "##.", ".#.", ".#."],
    ["#.#", ".#.", ".#.", "#.#"],
    ["##.", "#.#", "##.", "#.."],
    [".#.", "###", ".#.", "#.#"],
    ["#..", "##.", "#.#", "#.."],
    ["###", "#..", "##.", "#.."],
]
RING_OUT = (29.2, 31.0)
RING_IN = (21.6, 23.0)
RUNE_R = 26.1
STAR_R = 21.4
CORE = (7.0, 8.4)
LINE = C(0.88, 0.12)
RUNE_C = C(0.80, 0.13)
RUNE_LIT = C(1.0, 0.02, 190)
FILL = C(0.72, 0.13)


def seg_dist(px_, py_, ax, ay, bx, by):
    vx, vy = bx - ax, by - ay
    t = max(0.0, min(1.0, ((px_ - ax) * vx + (py_ - ay) * vy) / (vx * vx + vy * vy)))
    return math.hypot(px_ - ax - t * vx, py_ - ay - t * vy)


def sigil(t):
    im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    px = im.load()
    c0 = (S - 1) / 2
    star = []
    for k in range(6):
        a = math.radians(90 + 60 * k)
        star.append((c0 + STAR_R * math.cos(a), c0 - STAR_R * math.sin(a)))
    tris = [(star[0], star[2], star[4]), (star[1], star[3], star[5])]
    for j in range(S):
        for i in range(S):
            d = math.hypot(i - c0, j - c0)
            col = (0, 0, 0, 0)
            if RING_IN[1] <= d <= RING_OUT[0]:
                col = with_a(FILL, 46)                 # the band the runes stand in
            if RING_OUT[0] <= d <= RING_OUT[1] or RING_IN[0] <= d <= RING_IN[1] or CORE[0] <= d <= CORE[1]:
                col = with_a(LINE, 235)
            if d < 2.2:
                col = with_a(RUNE_C, 245)
            if d < RING_IN[0]:
                for a_, b_, c_ in tris:
                    for p, q in ((a_, b_), (b_, c_), (c_, a_)):
                        if seg_dist(i, j, *p, *q) < 0.62:
                            col = with_a(LINE, 215)
            px[i, j] = col
    # twelve runes round the band; a light runs from one to the next (two lit: the one and the one before, dimmer)
    lit = t * 12 / N
    for k in range(12):
        a = math.radians(90 - 30 * k)
        cx, cy = c0 + RUNE_R * math.cos(a), c0 - RUNE_R * math.sin(a)
        g = RUNES[k % len(RUNES)]
        behind = (lit - k) % 12
        colr = RUNE_LIT if behind < 1.5 else with_a(RUNE_C, 255) if behind >= 3 else over(with_a(RUNE_C, 255), with_a(RUNE_LIT, 140))
        x0, y0 = int(round(cx - 1)), int(round(cy - 1.5))
        for gy, row in enumerate(g):
            for gx, ch in enumerate(row):
                if ch == "#" and 0 <= x0 + gx < S and 0 <= y0 + gy < S:
                    px[x0 + gx, y0 + gy] = colr
    return im


def strip(fn):
    out = Image.new("RGBA", (S, S * N))
    for t in range(N):
        out.paste(fn(t), (0, S * t))
    return out


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for name, fn in (("mythic_ward_bubble", bubble), ("mythic_ward_sigil", sigil)):
        strip(fn).save(OUT / f"{name}.png")
        (OUT / f"{name}.png.mcmeta").write_text(json.dumps({"animation": {"frametime": FT}}) + "\n")
        print(OUT / f"{name}.png")
    if "--gif" in sys.argv:
        out = Path(sys.argv[sys.argv.index("--gif") + 1])
        frames = []
        for t in range(N):
            f = Image.new("RGBA", (S * 2 * 4 + 24, S * 4), (43, 46, 53, 255))
            f.alpha_composite(bubble(t).resize((S * 4, S * 4), Image.NEAREST), (0, 0))
            f.alpha_composite(sigil(t).resize((S * 4, S * 4), Image.NEAREST), (S * 4 + 24, 0))
            frames.append(f.convert("RGB"))
        frames[0].save(out, save_all=True, append_images=frames[1:], duration=FT * 50, loop=0)
        print(out)


if __name__ == "__main__":
    main()
