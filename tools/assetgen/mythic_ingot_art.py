"""
신화의 주괴 (economy items/mythic.yml mythic_stone, mythic.yml looks; once 신화의 원석, a 3D crystal cluster): a 2D cast bar, one animated look a step band
(+0~4 white, +5~9 green, +10~14 blue, +15~19 violet, +20~24 gold, +25 red with rainbow walls). Each look is a
16 x (16 * N) strip, frames top to bottom, with its .png.mcmeta: a shine runs over the bar every loop, the band's
sparkles twinkle in turn round it (blue 1, violet 2, gold 3), the stamp on top breathes from violet up. +25 has its
own loop (legend): crimson with a gold rim, the rainbow flowing along its walls, a prism flash, a pulsing star
stamp, six sparkles in the rainbow's colours.
The item definitions economy:mythic/ingot_<n> (content assets/economy/items/mythic) point at these.

    python3 tools/assetgen/mythic_ingot_art.py                  # -> economy/content/economy/textures/mythic_ingot_<n>.png
    python3 tools/assetgen/mythic_ingot_art.py --gif out.gif    # + an enlarged moving preview
"""
import json
import sys
from pathlib import Path

from PIL import Image

HERE = Path(__file__).parent
sys.path.insert(0, str(HERE))
from stsv_assets.color import oklch_to_rgb

OUT = HERE.parent.parent / "economy" / "content" / "economy" / "textures"


def C(L, c, h, a=255):
    return tuple(oklch_to_rgb(L, c, h)) + (a,)


def ramp(h, c, Ls=(0.34, 0.50, 0.63, 0.76, 0.88, 0.98), hs=None):
    # 0 outline, 1 end wall, 2 long wall, 3 top, 4 top edge light, 5 glint
    cs = (0.75, 0.95, 1.0, 0.9, 0.6, 0.15)
    hs = hs or (h,) * 6
    return [C(L, c * k, hh) for L, k, hh in zip(Ls, cs, hs)]


STAGES = [
    ("white", ramp(255, 0.045, (0.42, 0.62, 0.74, 0.86, 0.94, 1.0), (265, 262, 258, 250, 240, 230))),
    ("green", ramp(150, 0.165)),
    ("blue", ramp(255, 0.165)),
    ("violet", ramp(305, 0.185, (0.32, 0.48, 0.60, 0.73, 0.86, 0.98))),
    ("gold", ramp(80, 0.155, (0.44, 0.60, 0.71, 0.82, 0.91, 0.99), (58, 66, 74, 84, 92, 100))),
    ("red", ramp(22, 0.20, (0.32, 0.46, 0.57, 0.68, 0.82, 0.97), (18, 20, 24, 28, 40, 60))),
]
RUNE = {"white": C(0.99, 0.05, 230), "green": C(0.99, 0.10, 135), "blue": C(0.98, 0.09, 220), "violet": C(0.98, 0.09, 320),
        "gold": C(1.0, 0.09, 100), "red": C(0.99, 0.11, 85)}


GRID = """
................
................
..........oooo..
........ooTTTTo.
......ooTTTTTTo.
....ooTTTTTTTTo.
..ooTTTTTTTTThFo
ooTTTTTTTTThhFFo
oETTTTTTThhFFFFo
oEETTTThhFFFFFFo
oEEEThhFFFFFFoo.
oEEEEFFFFFFoo...
.oEEEFFFFoo.....
..oEEFFoo.......
...oooo.........
................
""".split()
MAP = {"o": 0, "E": 1, "F": 2, "T": 3, "h": 4}
N, FT = 20, 2                     # frames, ticks a frame (1 s loop)
SPOTS = [(4, 2), (13, 13), (14, 1), (9, 14)]
PHASE = [0, 10, 5, 15]
# a sparkle's size over the loop: 0 off, 1 dim dot, 2 bright dot, 3 small star, 4 big star
LIFE = [0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 4, 3, 2, 1]
RAIN = {"h": C(0.80, 0.16, 60), 0: C(0.88, 0.16, 100), 1: C(0.74, 0.18, 150), 2: C(0.62, 0.17, 255), "o": C(0.36, 0.14, 300)}


def cells():
    return {(x, y): ch for y, row in enumerate(GRID) for x, ch in enumerate(row) if ch != "."}


def base(i, name, R):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); px = im.load()
    cov = cells()
    for (x, y), ch in cov.items():
        px[x, y] = R[MAP[ch]]
    if name == "red":
        for (x, y), ch in cov.items():
            if ch == "h":
                px[x, y] = RAIN["h"]
            elif ch == "F":
                hy = min(yy for yy in range(16) if cov.get((x, yy)) in ("h",)) if any(cov.get((x, yy)) == "h" for yy in range(16)) else None
                if hy is None:      # the right end column: count from its top
                    hy = min(yy for yy in range(16) if cov.get((x, yy)) == "F") - 1
                px[x, y] = RAIN[min(2, y - hy - 1)]
            elif ch == "o" and cov.get((x, y - 1)) == "F":
                px[x, y] = RAIN["o"]
    return im, cov


def frame(i, name, R, t):
    im, cov = base(i, name, R)
    px = im.load()
    # the stamp on top: a dot (white), a bar (green, blue), a diamond from violet up; it breathes from violet up
    cx, cy = 8, 6
    mark = [(0, 0)] if i == 0 else [(0, 0), (1, 0), (-1, 0)] if i < 3 else [(0, 0), (1, 0), (-1, 0), (0, -1), (0, 1)]
    bright = RUNE[name]
    dim = tuple(int(a * 0.55 + b * 0.45) for a, b in zip(bright[:3], R[3][:3])) + (255,)
    breathe = i >= 3 and (t // 5) % 4 == 3
    for dx, dy in mark:
        q = (cx + dx, cy + dy)
        if cov.get(q) == "T":
            px[q] = dim if breathe and (dx, dy) != (0, 0) else bright
    # the shine: a bright band two texels wide running along the bar over the top face and its light edge
    s = t - 2                     # frames 2..9: it crosses, then rests
    if 0 <= s < 9:
        for (x, y), ch in cov.items():
            if ch in ("T", "h"):
                k = x - 2 * (y - 6) // 3           # leaning band
                if k in (2 * s - 2, 2 * s - 1):
                    px[x, y] = R[5] if ch == "h" or k == 2 * s - 1 else R[4]
    # the two fixed glints at the light edge's left end
    hs = sorted(p for p, c in cov.items() if c == "h")
    for q in hs[:1]:
        px[q] = R[5]
    # sparkles from blue up, in turn
    for n, (sx, sy) in enumerate(SPOTS[:max(0, i - 1)]):
        size = LIFE[(t + PHASE[n]) % N]
        if size == 0:
            continue
        core = R[5] if size != 1 else R[4][:3] + (200,)
        px[sx, sy] = core
        if size >= 3:
            arm = R[4][:3] + (150 if size == 3 else 230,)
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                q = (sx + dx, sy + dy)
                if 0 <= q[0] < 16 and 0 <= q[1] < 16 and (q not in cov or size == 4):
                    px[q] = arm
    return im


# +25: the legend. Its own loop (LN frames): a rainbow flowing along the walls, a prism flash over the top, a breathing
# gold aura round the bar, the stamp a pulsing star, six sparkles in the rainbow's colours twinkling round it.
LN = 24
PRISM = [C(0.70, 0.20, 25), C(0.79, 0.17, 58), C(0.90, 0.16, 100), C(0.78, 0.19, 148), C(0.66, 0.17, 245), C(0.64, 0.19, 305)]
PRISM_D = [C(0.42, 0.15, h) for h in (25, 58, 95, 148, 250, 305)]
LSPOTS = [(4, 2), (13, 13), (14, 1), (9, 14), (1, 4), (15, 11)]
LPHASE = [0, 12, 6, 18, 3, 15]
# size over the loop: 0 off, 1 dim dot, 2 dot, 3 star, 4 big star (arms of two)
LLIFE = [0] * 14 + [1, 2, 3, 4, 4, 4, 3, 2, 1, 0]


def legend(R, t):
    im, cov = base(5, "red", R)
    px = im.load()
    out = {p for p in cov}
    # the legend's own body: deep crimson, the back edge of its top a gold rim
    body = {"T": C(0.60, 0.215, 24), "E": C(0.44, 0.19, 20)}
    for (x, y), ch in cov.items():
        if ch in body:
            px[x, y] = body[ch]
        elif ch == "o" and any(cov.get((x + dx, y + dy)) == "T" for dx, dy in ((0, 1), (1, 0), (-1, 0))) and \
                not any(cov.get((x + dx, y + dy)) in ("F", "E", "h") for dx, dy in ((0, 1), (0, -1), (1, 0), (-1, 0))):
            px[x, y] = C(0.70, 0.15, 75)
    # the walls: the rainbow in columns of two, flowing along the bar (one column every other frame); its dark under it
    for (x, y), ch in cov.items():
        k = (x // 2 - t // 2) % 6
        if ch == "F":
            px[x, y] = PRISM[k]
        elif ch == "o" and cov.get((x, y - 1)) == "F":
            px[x, y] = PRISM_D[k]
        elif ch == "h":
            px[x, y] = R[5]
    # the prism flash: a band crossing the top, each of its rows a colour of the rainbow
    s = t - 1
    if 0 <= s < 10:
        for (x, y), ch in cov.items():
            if ch == "T":
                k = x - 2 * (y - 6) // 3
                if k == 2 * s - 2:
                    px[x, y] = C(0.99, 0.03, 90)
                elif k in (2 * s - 3, 2 * s - 1):
                    px[x, y] = C(0.86, 0.14, 70) if k == 2 * s - 1 else C(0.78, 0.16, 10)
    # the stamp: a gold-white diamond; at its pulse a star (its corners light too)
    cx, cy = 8, 6
    pulse = (t % 12) in (5, 6, 7)
    core = C(1.0, 0.0, 0) if pulse else C(0.97, 0.10, 92)
    for dx, dy in ((0, 0), (1, 0), (-1, 0), (0, -1), (0, 1)):
        q = (cx + dx, cy + dy)
        if cov.get(q) == "T":
            px[q] = core if (dx, dy) == (0, 0) else C(0.95, 0.12, 88)
    if pulse:
        for dx, dy in ((1, 1), (-1, -1), (1, -1), (-1, 1), (2, 0), (-2, 0)):
            q = (cx + dx, cy + dy)
            if cov.get(q) == "T":
                px[q] = C(0.92, 0.12, 70)
    # sparkles: six, each in a colour of the rainbow, twinkling in turn
    for n, (sx, sy) in enumerate(LSPOTS):
        size = LLIFE[(t + LPHASE[n]) % LN]
        if size == 0:
            continue
        hue = PRISM[n]
        px[sx, sy] = C(1.0, 0.0, 0) if size >= 2 else hue[:3] + (210,)
        if size >= 3:
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                for r in ((1, 2) if size == 4 else (1,)):
                    q = (sx + dx * r, sy + dy * r)
                    if 0 <= q[0] < 16 and 0 <= q[1] < 16 and (q not in cov or size == 4):
                        px[q] = hue[:3] + ((240 if r == 1 else 140) if size == 4 else 170,)
    return im


if __name__ == "__main__":
    allf = []
    for i, (name, R) in enumerate(STAGES):
        frames = [legend(R, t) for t in range(LN)] if name == "red" else [frame(i, name, R, t) for t in range(N)]
        strip = Image.new("RGBA", (16, 16 * len(frames)))
        for t, f in enumerate(frames):
            strip.alpha_composite(f, (0, 16 * t))
        strip.save(OUT / f"mythic_ingot_{i}.png")
        (OUT / f"mythic_ingot_{i}.png.mcmeta").write_text(json.dumps({"animation": {"frametime": FT}}) + "\n")
        allf.append(frames)
    if "--gif" in sys.argv:
        gif_out = sys.argv[sys.argv.index("--gif") + 1]
        z, pad = 12, 16
        gif = []
        for t in range(LN * 5):
            sh = Image.new("RGBA", (6 * (16 * z + pad) + pad, 16 * z + 2 * pad + 72), (70, 74, 84, 255))
            for i in range(6):
                f = allf[i][t % len(allf[i])]
                sh.alpha_composite(f.resize((16 * z, 16 * z), Image.NEAREST), (pad + i * (16 * z + pad), pad))
                slot = Image.new("RGBA", (72, 72), (139, 139, 139, 255))
                slot.alpha_composite(f.resize((64, 64), Image.NEAREST), (4, 4))
                sh.alpha_composite(slot, (pad + i * (16 * z + pad) + (16 * z - 72) // 2, 16 * z + pad))
            gif.append(sh.convert("RGB"))
        gif[0].save(gif_out, save_all=True, append_images=gif[1:], duration=FT * 50, loop=0)
    print("mythic ingot  6")
