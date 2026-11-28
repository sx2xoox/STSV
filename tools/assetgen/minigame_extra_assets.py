"""
장기알까기 · 점프맵 models (models/minigame_extra.py): writes only these models into the core pack and renders their sheet.

    python3 minigame_extra_assets.py            # content/stsv/models/<id>.bbmodel for every model in minigame_extra.ALL
    python3 minigame_extra_assets.py --preview  # + docs/previews/minigame_extra.png (needs: cd render && npm install)

The full build (build.py) includes them too (MINIGAME_EXTRA). Items: content/stsv/items/minigames_extra.yml.
"""

import json
import math
import subprocess
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from models import minigame_extra as MX     # noqa: E402

REPO = HERE.parent.parent
CONTENT = REPO / "content" / "stsv"
BUILD = HERE / "build"
PREVIEWS = REPO / "docs" / "previews"
RENDER = HERE / "render" / "render.mjs"
FONT = "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc"


def write():
    BUILD.mkdir(exist_ok=True)
    out = {}
    for name, fn in MX.ALL.items():
        m = fn()
        m.write(CONTENT / "models" / f"{name}.bbmodel", BUILD / f"{name}.preview.json")
        glow = any(e["glow"] for e in m.elements)
        turned = any(e["rotation"] for e in m.elements)
        print(f"model   {name}: {len(m.elements)} elements{' · glows' if glow else ''}{' · turned' if turned else ''}")
        out[name] = m
    return out


# ================================================================================================
# Preview
# ================================================================================================

def _mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]


def place(name, at=(0, 0, 0), yaw=0, models=None):
    """A model's preview elements in the world (px): its pivot at `at`, turned by `yaw` degrees about y (model space as
    drawn: no item display 180° turn), at its own display scale."""
    m = models[name]
    data = json.loads((BUILD / f"{name}.preview.json").read_text())
    s = m.s
    a = math.radians(yaw)
    c, sn = math.cos(a), math.sin(a)
    T1 = [[1, 0, 0, -8], [0, 1, 0, -8], [0, 0, 1, -8], [0, 0, 0, 1]]
    S = [[s, 0, 0, 0], [0, s, 0, 0], [0, 0, s, 0], [0, 0, 0, 1]]
    R = [[c, 0, sn, 0], [0, 1, 0, 0], [-sn, 0, c, 0], [0, 0, 0, 1]]
    T2 = [[1, 0, 0, at[0]], [0, 1, 0, at[1]], [0, 0, 1, at[2]], [0, 0, 0, 1]]
    M = _mul(T2, _mul(R, _mul(S, T1)))
    flat = [v for row in M for v in row]
    els = []
    for e in data["elements"]:
        e = dict(e)
        e["matrix"] = flat
        els.append(e)
    return data["textures"], els


def _solid(rgb):
    import base64
    import io
    b = io.BytesIO()
    Image.new("RGBA", (16, 16), (*rgb, 255)).save(b, "PNG")
    return "data:image/png;base64," + base64.b64encode(b.getvalue()).decode()


def render(data, tag):
    src, png = BUILD / f"mx_{tag}.json", BUILD / f"mx_{tag}.png"
    src.write_text(json.dumps(data))
    subprocess.run(["node", str(RENDER), str(src), str(png)], check=True, capture_output=True)
    return Image.open(png).convert("RGB")


PIECE_ORDER = ["king", "cha", "po", "ma", "sang", "sa", "jol"]


def preview(models, out):
    textures, elements, views, labels = {}, [], [], []

    def add(name, at, yaw=0):
        t, e = place(name, at, yaw, models)
        textures.update(t)
        elements.extend(e)

    W = 1800
    # --- row 1 + 2: every piece from above at play distance (eye 4 blocks away, 60 degrees up), on board tiles
    # glyph top = model -z: the camera stands at +z (south) looking north, so they read upright
    for r, side in enumerate(("cho", "han")):
        for i, kind in enumerate(PIECE_ORDER):
            ox = (i * 20, 0, r * 400)
            if i == 0:
                # one long strip of tiles under the row
                for tx in range(-6, 6 * 20 + 7):
                    for tz in (-4, -3, -2, -1, 0, 1):
                        add("janggi_board_tile", (tx * 16, 0, ox[2] + tz * 16))
            add(f"janggi_{side}_{kind}", (ox[0] * 16, 0, ox[2]))
    cw, ch = W // 7, 300
    for r in range(2):
        for i in range(7):
            views.append({"x": i * cw, "y": r * ch, "w": cw, "h": ch, "az": 180, "el": 60, "k": 1.0, "radius": 44, "fov": 40,
                          "center": [i * 20 * 16, 1, r * 400], "far": 5000})
    labels.append((10, 6, "장기알 14종 · 위에서 (4블록 거리, 60°) · 초 = 초록, 한 = 빨강 · 궁 1.0 / 차포마상 0.82 / 사졸병 0.66블록"))

    # --- row 3: a board corner: corner, edges, tiles, the palace's X, pieces at play, aim dot and power ring
    B = (0, 0, 3000)
    for gx in range(6):
        for gz in range(5):
            at = (B[0] + gx * 16, 0, B[2] + gz * 16)
            if gx == 0 and gz == 0:
                add("janggi_board_corner", at, 0)
            elif gz == 0:
                add("janggi_board_edge", at, 0)
            elif gx == 0:
                add("janggi_board_edge", at, 90)      # the plain half turned to -x
            else:
                add("janggi_board_tile", at, 0)
    add("janggi_palace_x", (B[0] + 4 * 16, 0, B[2] + 1 * 16))
    add("janggi_cho_cha", (B[0], 0, B[2]))
    add("janggi_cho_ma", (B[0] + 16, 0, B[2]))
    add("janggi_cho_sa", (B[0] + 3 * 16, 0, B[2]))
    add("janggi_cho_king", (B[0] + 4 * 16, 0, B[2] + 16))
    add("janggi_cho_po", (B[0] + 16, 0, B[2] + 32))
    add("janggi_cho_jol", (B[0] + 2 * 16, 0, B[2] + 48))
    add("janggi_han_jol", (B[0] + 3 * 16 + 5, 0, B[2] + 3 * 16 - 4), 180)
    add("janggi_power_ring", (B[0] + 2 * 16, 0.6, B[2] + 48))
    add("janggi_aim_dot", (B[0] + 4 * 16, 0.6, B[2] + 64))
    views.append({"x": 0, "y": 2 * ch, "w": W // 2, "h": 420, "az": 150, "el": 48, "k": 1.0, "radius": 110, "fov": 40,
                  "center": [B[0] + 40, 0, B[2] + 36], "far": 5000})
    views.append({"x": W // 2, "y": 2 * ch, "w": W // 2, "h": 420, "az": 200, "el": 28, "k": 1.0, "radius": 70, "fov": 40,
                  "center": [B[0] + 30, 2, B[2] + 30], "far": 5000})
    labels.append((10, 2 * ch + 6, "장기판 모서리: corner · edge (돌려서) · tile · palace_x · 알 · 조준 점 · 힘 고리 (빛남, 색은 코드)"))

    # --- row 4: the parkour props (lit), each with a block for scale
    props = [("parkour_start", 0), ("parkour_pad_jump", 0), ("parkour_pad_vanish", 8), ("parkour_checkpoint", 0),
             ("parkour_checkpoint_done", 0), ("parkour_gate_time", 0), ("parkour_portal", 0), ("parkour_finish", 0),
             ("parkour_lowgrav", 24)]
    P0 = (6000, 0, 0)
    y4 = 2 * ch + 420
    pw = [1, 1, 1, 1, 1, 1.5, 1.5, 2.2, 1]
    x = 0
    tot = sum(pw)
    for i, (name, lift) in enumerate(props):
        at = (P0[0] + i * 300, lift, 0)
        add(name, at)
        if name != "parkour_pad_vanish":
            add("janggi_board_tile", (at[0] + (40 if pw[i] < 1.4 else 100), 0, 30))
        w = int(W * pw[i] / tot)
        big = {"parkour_finish": 90, "parkour_portal": 52, "parkour_gate_time": 52, "parkour_checkpoint": 42,
               "parkour_checkpoint_done": 42}.get(name, 26)
        cy = {"parkour_finish": 36, "parkour_portal": 24, "parkour_gate_time": 22, "parkour_checkpoint": 26,
              "parkour_checkpoint_done": 26, "parkour_lowgrav": 24, "parkour_pad_vanish": 8}.get(name, 2)
        views.append({"x": x, "y": y4, "w": w, "h": 400, "az": 155, "el": 22 if big > 30 else 35, "k": 1.0, "radius": big * 2.2,
                      "fov": 40, "center": [at[0], cy, 0], "far": 5000})
        labels.append((x + 6, y4 + 6, name.replace("parkour_", "")))
        x += w
    H = y4 + 400
    # the vanishing pad wraps a block: a plain stone block inside it
    textures["_stone"] = _solid((128, 124, 118))
    vx = P0[0] + 2 * 300
    elements.append({"from": [vx - 8, 0, -8], "to": [vx + 8, 16, 8], "glow": False, "shade": True, "rotation": None,
                     "faces": {f: {"uv": [0, 0, 16, 16], "texture": "_stone"} for f in ("north", "south", "east", "west", "up", "down")}})
    data = {"textures": textures, "elements": elements, "grid": False, "size": [W, H], "views": views}
    im = render(data, "sheet")
    d = ImageDraw.Draw(im)
    for v in views:
        d.rectangle((v["x"], v["y"], v["x"] + v["w"] - 1, v["y"] + v["h"] - 1), outline=(27, 29, 34), width=2)
    f = ImageFont.truetype(FONT, 18)
    for (lx, ly, text) in labels:
        d.rectangle((lx - 4, ly - 2, lx + 8 + d.textlength(text, font=f), ly + 22), fill=(27, 29, 34))
        d.text((lx, ly), text, font=f, fill=(240, 236, 224))
    im.save(out, optimize=True)
    print("sheet", out)


if __name__ == "__main__":
    models = write()
    if "--preview" in sys.argv:
        PREVIEWS.mkdir(parents=True, exist_ok=True)
        preview(models, PREVIEWS / "minigame_extra.png")
