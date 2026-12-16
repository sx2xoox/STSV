"""
메아리 결계석 (economy items/mythic.yml echo_ward; once a 3D teal shard in a sculk disk): a 2D teal glass orb on a little
silver stand, the 결계 (mythic_ward_art.py) kept small. Lit from the upper left in three steps, a dark rim, a white
highlight; inside it an echo ring goes out from the bright heart and fades at the glass, once a loop.
A 16 x (16 * N) strip, frames top to bottom, with its .png.mcmeta.

    python3 tools/assetgen/mythic_ward_stone_art.py                 # -> economy/content/economy/textures/echo_ward.png
    python3 tools/assetgen/mythic_ward_stone_art.py --gif out.gif   # + an enlarged moving preview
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
N, FT = 16, 2           # frames, ticks a frame (1.6 s loop)


def C(L, c, h, a=255):
    return tuple(oklch_to_rgb(L, c, h)) + (a,)


# the glass: 0 rim, 1 the inner rim away from the light, 2 shade, 3 body, 4 lit side, 5 echo, 6 highlight
T = [C(0.30, 0.07, 205), C(0.45, 0.10, 200), C(0.58, 0.12, 197), C(0.70, 0.13, 195), C(0.82, 0.12, 192),
     C(0.93, 0.07, 190), C(0.99, 0.02, 190)]
# the stand: cool silver, 0 dark .. 4 glint
SV = [C(0.36, 0.035, 285), C(0.52, 0.035, 270), C(0.68, 0.03, 255), C(0.82, 0.02, 245), C(0.95, 0.01, 240)]
CX, CY, R = 8.0, 6.2, 5.6
# two prongs up the sides, a cup, a neck and a foot (lit from the left)
STAND = {(2, 7): 4, (2, 8): 3, (2, 9): 3, (2, 10): 2, (3, 11): 2, (13, 7): 2, (13, 8): 1, (13, 9): 1, (13, 10): 1, (12, 11): 1,
         (4, 12): 2, (5, 12): 3, (6, 12): 3, (7, 12): 3, (8, 12): 2, (9, 12): 2, (10, 12): 1, (11, 12): 1,
         (6, 13): 2, (7, 13): 3, (8, 13): 2, (9, 13): 1,
         (4, 14): 3, (5, 14): 3, (6, 14): 3, (7, 14): 4, (8, 14): 3, (9, 14): 2, (10, 14): 2, (11, 14): 1,
         (4, 15): 0, (5, 15): 1, (6, 15): 1, (7, 15): 1, (8, 15): 1, (9, 15): 1, (10, 15): 0, (11, 15): 0}


def frame(t):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    glass = {(x, y): math.hypot(x + 0.5 - CX, y + 0.5 - CY) for y in range(16) for x in range(16)
             if math.hypot(x + 0.5 - CX, y + 0.5 - CY) <= R}
    rim = set()
    for (x, y), d in glass.items():
        if any((x + dx, y + dy) not in glass for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
            rim.add((x, y))
            px[x, y] = T[0]
            continue
        u, v = (x + 0.5 - CX) / R, (y + 0.5 - CY) / R
        k = 4 if u + v < -0.75 else 3 if u + v < 0.45 else 2
        if d > R - 1.6 and u + v > 0.55:
            k = 1
        px[x, y] = T[k]
    # the echo: a ring from the heart out to the glass, bright first, fading as it goes
    ph = t / N
    rr = 0.4 + ph * (R - 1.7)
    for (x, y), d in glass.items():
        if (x, y) not in rim and abs(d - rr) < 0.5:
            px[x, y] = T[6] if ph < 0.35 else T[5] if ph < 0.75 else T[4]
    # the heart and the highlight
    px[7, 5] = T[6]
    for q in ((8, 5), (7, 6), (8, 6)):
        px[q] = T[5]
    for q in ((4, 3), (5, 2), (6, 2), (4, 4)):
        px[q] = T[6]
    for q, k in STAND.items():
        px[q] = SV[k]
    return im


def main():
    frames = [frame(t) for t in range(N)]
    strip = Image.new("RGBA", (16, 16 * N), (0, 0, 0, 0))
    for t, f in enumerate(frames):
        strip.paste(f, (0, 16 * t))
    strip.save(OUT / "echo_ward.png")
    (OUT / "echo_ward.png.mcmeta").write_text(json.dumps({"animation": {"frametime": FT}}) + "\n")
    print("echo_ward", N, "frames")
    if "--gif" in sys.argv:
        out = sys.argv[sys.argv.index("--gif") + 1]
        gif = [f.resize((256, 256), Image.NEAREST) for f in frames]
        bg = [Image.new("RGBA", (256, 256), (139, 139, 139, 255)) for _ in gif]
        for b, g in zip(bg, gif):
            b.alpha_composite(g)
        bg = [b.convert("RGB") for b in bg]
        bg[0].save(out, save_all=True, append_images=bg[1:], duration=FT * 50, loop=0)


if __name__ == "__main__":
    main()
