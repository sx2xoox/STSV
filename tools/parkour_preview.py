"""
Previews of the 점프맵 courses (plugin dev.stsv.core.minigame.parkour: the courses built by code), drawn from the JSON the
plugin's test writes (cd plugin && ./gradlew test --tests '*ParkourCoursesTest*': plugin/build/parkour/<id>.json):

    python3 tools/parkour_preview.py                       # docs/previews/parkour_<id>.png
    python3 tools/parkour_preview.py --colors <client.jar>  # once: block colours from the game's textures -> tools/parkour_colors.json

One picture a course: a big view from above at an angle (every block as its shape, lit from the upper left, the route as
a line from stand to stand, checkpoints numbered, the start and finish marked, gadgets outlined in their colour), the
plan from straight above (height as light) and a side view along the course's long axis.
"""

import io
import json
import math
import sys
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
REPO = HERE.parent
DATA = REPO / "plugin" / "build" / "parkour"
OUT = REPO / "docs" / "previews"
COLORS = HERE / "parkour_colors.json"
FONT = REPO / "tools" / "assetgen" / "fonts" / "Sunflower-Medium.ttf"

TINT = {"grass_block": (110, 170, 80), "oak_leaves": (77, 140, 45), "spruce_leaves": (85, 120, 85), "birch_leaves": (120, 160, 80),
        "jungle_leaves": (60, 150, 40), "acacia_leaves": (95, 140, 40), "dark_oak_leaves": (65, 115, 35), "mangrove_leaves": (90, 140, 50),
        "vine": (70, 130, 40), "lily_pad": (40, 120, 40), "short_grass": (100, 160, 70), "tall_grass": (100, 160, 70), "fern": (90, 150, 60),
        "water": (50, 90, 200), "moss_carpet": (90, 120, 40), "large_fern": (90, 150, 60), "decorated_pot": (150, 88, 62)}
GADGET = {"Vanish": (255, 120, 200), "Mover": (80, 200, 255), "Launch": (255, 220, 60), "Portal": (190, 110, 255), "Gate": (255, 90, 60),
          "LowGravity": (140, 255, 200), "Timed": (255, 255, 255)}


def base(data):
    return data.split("[")[0]


def props(data):
    if "[" not in data:
        return {}
    out = {}
    for kv in data[data.index("[") + 1:-1].split(","):
        if "=" in kv:
            k, v = kv.split("=", 1)
            out[k] = v
    return out


def texture_candidates(n):
    """Texture names to try for a block's top and side."""
    c = []
    if n.startswith("waxed_"):
        n = n[6:]
    for suf, rep in (("_stairs", ""), ("_slab", ""), ("_wall", ""), ("_fence_gate", ""), ("_fence", ""), ("_pressure_plate", ""),
                     ("_button", ""), ("_carpet", "_wool"), ("_pane", "")):
        if n.endswith(suf):
            m = n[: -len(suf)] + rep
            c += [m, m + "s", m + "_planks", m + "_block", m.replace("brick", "bricks"), m.replace("tile", "tiles")]
            if m.startswith("smooth_"):
                c += [m[7:] + "_top", m[7:] + "_block_bottom", m[7:]]
            if m in ("moss", "pale_moss"):
                c.append(m + "_block")
            if m == "white" or m.endswith("_stained_glass"):
                c.append(m)
    if n.endswith("_log") or n.endswith("_wood") or n.endswith("_stem"):
        c += [n + "_top", n.replace("_wood", "_log"), n]
    if n.startswith("smooth_"):
        c += [n[7:] + "_top", n[7:] + "_block_bottom", n[7:]]
    c += [n, n + "_top", n + "_side", n + "_front", n + "s", n + "_block", n + "_on", n + "_still", n + "_planks"]
    if n == "iron_chain" or n == "chain":
        c.append("chain")
    return c


def build_colors(jar):
    names = set()
    for f in DATA.glob("*.json"):
        d = json.loads(f.read_text())
        names.update(base(b[3]) for b in d["blocks"])
        for g in d["gadgets"]:
            if g["block"]:
                names.add(base(g["block"]))
    old = json.loads(COLORS.read_text()) if COLORS.exists() else {}
    with zipfile.ZipFile(jar) as z:
        files = set(z.namelist())
        for n in sorted(names):
            if n in TINT:
                old[n] = list(TINT[n])
                continue
            for t in texture_candidates(n):
                p = f"assets/minecraft/textures/block/{t}.png"
                if p in files:
                    im = Image.open(io.BytesIO(z.read(p))).convert("RGBA")
                    im = im.crop((0, 0, im.width, min(im.height, im.width)))
                    px = [q for q in (im.get_flattened_data() if hasattr(im, 'get_flattened_data') else im.getdata()) if q[3] > 40]
                    if px:
                        old[n] = [sum(q[i] for q in px) // len(px) for i in range(3)]
                    break
            else:
                print("no texture for", n)
    COLORS.write_text(json.dumps(old, indent=0, sort_keys=True))
    print("colours", len(old), "->", COLORS)


COLOR = json.loads(COLORS.read_text()) if COLORS.exists() else {}


def colour(n):
    if n in COLOR:
        return tuple(COLOR[n])
    for k, v in (("leaves", (80, 140, 50)), ("log", (100, 80, 50)), ("planks", (160, 130, 80)), ("stone", (125, 125, 125)), ("wool", (220, 220, 220)),
                 ("glass", (200, 220, 230)), ("terracotta", (150, 90, 70)), ("concrete", (180, 180, 180)), ("deepslate", (70, 70, 75))):
        if k in n:
            return v
    return (150, 150, 150)


PASS = ("air", "light", "short_grass", "tall_grass", "fern", "torch", "wall_torch", "redstone_wire", "string")


def shape(data):
    """Boxes (x1, y1, z1, x2, y2, z2 in the block) to draw for a block, like the plugin's BlockShape (simplified)."""
    n, p = base(data), props(data)
    if n in PASS or n.endswith("_sign") or n.endswith("_banner") or n.endswith("_button") or n.endswith("_pressure_plate"):
        return []
    if n in ("water", "lava"):
        return [(0, 0, 0, 1, 0.875, 1)]
    if n.endswith("_slab"):
        t = p.get("type", "bottom")
        return [(0, 0.5, 0, 1, 1, 1)] if t == "top" else [(0, 0, 0, 1, 1, 1)] if t == "double" else [(0, 0, 0, 1, 0.5, 1)]
    if n.endswith("_stairs"):
        top = p.get("half", "bottom") == "top"
        b = (0, 0.5, 0, 1, 1, 1) if top else (0, 0, 0, 1, 0.5, 1)
        y1, y2 = (0, 0.5) if top else (0.5, 1)
        s = {"north": (0, y1, 0, 1, y2, 0.5), "south": (0, y1, 0.5, 1, y2, 1), "east": (0.5, y1, 0, 1, y2, 1), "west": (0, y1, 0, 0.5, y2, 1)}[p.get("facing", "north")]
        return [b, s]
    if n.endswith("_carpet") or n == "moss_carpet":
        return [(0, 0, 0, 1, 0.07, 1)]
    if n == "lily_pad":
        return [(0.05, 0, 0.05, 0.95, 0.06, 0.95)]
    if n.endswith("_fence") or n.endswith("_wall") or n.endswith("_pane") or n == "iron_bars":
        w = 0.25 if n.endswith("_wall") else 0.125 if n.endswith("_fence") else 0.06
        h = 1.0
        out = [(0.5 - w, 0, 0.5 - w, 0.5 + w, h, 0.5 + w)]
        for k, b in (("north", (0.5 - w * 0.8, 0, 0, 0.5 + w * 0.8, h * 0.9, 0.5)), ("south", (0.5 - w * 0.8, 0, 0.5, 0.5 + w * 0.8, h * 0.9, 1)),
                     ("west", (0, 0, 0.5 - w * 0.8, 0.5, h * 0.9, 0.5 + w * 0.8)), ("east", (0.5, 0, 0.5 - w * 0.8, 1, h * 0.9, 0.5 + w * 0.8))):
            if p.get(k, "false") not in ("false", "none"):
                out.append(b)
        return out
    if n.endswith("_trapdoor"):
        if p.get("open") == "true":
            return [{"north": (0, 0, 0.81, 1, 1, 1), "south": (0, 0, 0, 1, 1, 0.19), "east": (0, 0, 0, 0.19, 1, 1), "west": (0.81, 0, 0, 1, 1, 1)}[p.get("facing", "north")]]
        return [(0, 0.81, 0, 1, 1, 1)] if p.get("half") == "top" else [(0, 0, 0, 1, 0.19, 1)]
    if n == "ladder":
        return [{"north": (0, 0, 0.85, 1, 1, 1), "south": (0, 0, 0, 1, 1, 0.15), "east": (0, 0, 0, 0.15, 1, 1), "west": (0.85, 0, 0, 1, 1, 1)}[p.get("facing", "north")]]
    if n in ("lantern", "soul_lantern"):
        return [(0.31, 0.06, 0.31, 0.69, 0.6, 0.69)] if p.get("hanging") == "true" else [(0.31, 0, 0.31, 0.69, 0.55, 0.69)]
    if n in ("chain", "iron_chain", "end_rod", "lightning_rod"):
        return [(0.44, 0, 0.44, 0.56, 1, 0.56)]
    if n.endswith("_flower") or n in ("dandelion", "poppy", "allium", "cornflower", "oxeye_daisy", "azure_bluet", "lily_of_the_valley", "pink_petals") or n.endswith("_tulip") or n.endswith("_sapling"):
        return [(0.3, 0, 0.3, 0.7, 0.5, 0.7)]
    if n in ("flower_pot",) or n.startswith("potted_"):
        return [(0.31, 0, 0.31, 0.69, 0.4, 0.69)]
    if n == "vine" or n == "glow_lichen":
        return [(0.45, 0, 0.45, 0.55, 1, 0.55)]
    if n == "bell":
        return [(0.25, 0.25, 0.25, 0.75, 0.8, 0.75)]
    if n == "decorated_pot":
        return [(0.1, 0, 0.1, 0.9, 0.95, 0.9)]
    if n == "campfire":
        return [(0, 0, 0, 1, 0.45, 1)]
    return [(0, 0, 0, 1, 1, 1)]


class Iso:
    """A view from above at an angle: x right-down, z left-down, y up (a 2:1 dimetric look), turned by az degrees."""

    def __init__(self, s, az=35, el=32):
        self.s = s
        self.a = math.radians(az)
        self.e = math.radians(el)

    def p(self, x, y, z):
        ca, sa = math.cos(self.a), math.sin(self.a)
        u = x * ca - z * sa
        v = x * sa + z * ca
        return (u * self.s, (v * math.sin(self.e) - y * math.cos(self.e)) * self.s)

    def depth(self, x, y, z):
        ca, sa = math.cos(self.a), math.sin(self.a)
        v = x * sa + z * ca
        return v * math.cos(self.e) + y * math.sin(self.e)


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c)


def render_iso(d, s, az, el, size=None):
    blocks = d["blocks"]
    occ = {}
    for x, y, z, data in blocks:
        occ[(x, y, z)] = data
    # gadget blocks drawn as their own block (they are light blocks in the world)
    extra = {}
    for g in d["gadgets"]:
        if g["type"] == "Vanish" or g["type"] == "Gate":
            for c in g["cells"]:
                extra[tuple(c)] = g["block"]
        if g["type"] == "Mover" and g["shape"]:
            for c in g["shape"]:
                extra[tuple(c)] = g["block"]
    for k, v in extra.items():
        occ[k] = v
    iso = Iso(s, az, el)
    faces = []
    full = {k for k, v in occ.items() if shape(v) == [(0, 0, 0, 1, 1, 1)] and "glass" not in v and "leaves" not in v}
    ca, sa = math.cos(math.radians(az)), math.sin(math.radians(az))
    # which side faces are seen: the camera is on the +v side, above; faces whose normal points to +v show
    sides = []
    for nx, nz, name in ((1, 0, "e"), (-1, 0, "w"), (0, 1, "s"), (0, -1, "n")):
        v = nx * sa + nz * ca
        if v > 0:
            sides.append((nx, nz, name))
    light = {"e": 0.62, "w": 0.78, "s": 0.84, "n": 0.7}
    for (x, y, z), data in occ.items():
        n = base(data)
        if n in ("air", "light"):
            continue
        col = colour(n)
        for b in shape(data):
            x1, y1, z1, x2, y2, z2 = x + b[0], y + b[1], z + b[2], x + b[3], y + b[4], z + b[5]
            isfull = b == (0, 0, 0, 1, 1, 1) and (x, y, z) in full
            if not (isfull and (x, y + 1, z) in full):
                pts = [iso.p(x1, y2, z1), iso.p(x2, y2, z1), iso.p(x2, y2, z2), iso.p(x1, y2, z2)]
                faces.append((iso.depth((x1 + x2) / 2, y2, (z1 + z2) / 2), pts, shade(col, 1.0)))
            for nx, nz, name in sides:
                if isfull and (x + nx, y, z + nz) in full:
                    continue
                if nx == 1:
                    q = [(x2, y1, z1), (x2, y1, z2), (x2, y2, z2), (x2, y2, z1)]
                elif nx == -1:
                    q = [(x1, y1, z1), (x1, y1, z2), (x1, y2, z2), (x1, y2, z1)]
                elif nz == 1:
                    q = [(x1, y1, z2), (x2, y1, z2), (x2, y2, z2), (x1, y2, z2)]
                else:
                    q = [(x1, y1, z1), (x2, y1, z1), (x2, y2, z1), (x1, y2, z1)]
                cx = sum(t[0] for t in q) / 4
                cy = sum(t[1] for t in q) / 4
                cz = sum(t[2] for t in q) / 4
                faces.append((iso.depth(cx, cy, cz) - 0.02, [iso.p(*t) for t in q], shade(col, light[name])))
    faces.sort(key=lambda f: f[0])
    xs = [p[0] for f in faces for p in f[1]]
    ys = [p[1] for f in faces for p in f[1]]
    pad = 40
    ox, oy = -min(xs) + pad, -min(ys) + pad + 30
    W, H = int(max(xs) - min(xs) + 2 * pad), int(max(ys) - min(ys) + 2 * pad + 30)
    im = Image.new("RGB", (W, H), (34, 40, 52))
    g = ImageDraw.Draw(im)
    # sky gradient
    for yy in range(H):
        t = yy / H
        g.line([(0, yy), (W, yy)], fill=(int(120 + 60 * t), int(170 + 40 * t), int(220 + 20 * t)))
    for _, pts, c in faces:
        g.polygon([(px + ox, py + oy) for px, py in pts], fill=c, outline=shade(c, 0.86))
    return im, iso, (ox, oy)


def centre(cells):
    xs = sum(c[0] + 0.5 for c in cells) / len(cells)
    zs = sum(c[2] + 0.5 for c in cells) / len(cells)
    ys = max(c[1] for c in cells) + 1.1
    return xs, ys, zs


def font(px):
    try:
        return ImageFont.truetype(str(FONT), px)
    except OSError:
        return ImageFont.load_default()


def overlay(im, d, iso, o):
    g = ImageDraw.Draw(im, "RGBA")
    ox, oy = o
    P = lambda x, y, z: (iso.p(x, y, z)[0] + ox, iso.p(x, y, z)[1] + oy)
    pts = []
    for st in d["route"]:
        a, b = centre(st["from"]), centre(st["to"])
        col = (255, 60, 60, 230) if not st["ok"] else (255, 255, 255, 170) if st["gadget"] is None else (255, 220, 60, 230)
        g.line([P(*a), P(*b)], fill=col, width=3 if not st["ok"] else 2)
    for gd in d["gadgets"]:
        col = GADGET.get(gd["type"], (255, 255, 255)) + (230,)
        if gd["box"]:
            x1, y1, z1, x2, y2, z2 = gd["box"]
            ring = [P(x1, y1, z1), P(x2, y1, z1), P(x2, y1, z2), P(x1, y1, z2)]
            g.polygon(ring, outline=col, width=3)
        for c in gd["cells"][:400]:
            x, y, z = c
            g.polygon([P(x, y + 1, z), P(x + 1, y + 1, z), P(x + 1, y + 1, z + 1), P(x, y + 1, z + 1)], outline=col, width=1)
        if gd["target"]:
            tx, ty, tz = gd["target"]
            g.ellipse([P(tx, ty, tz)[0] - 7, P(tx, ty, tz)[1] - 7, P(tx, ty, tz)[0] + 7, P(tx, ty, tz)[1] + 7], outline=col, width=3)
    f = font(22)
    for i, c in enumerate(d["checkpoints"]):
        x, y = P(*c)
        g.ellipse([x - 13, y - 13, x + 13, y + 13], fill=(30, 200, 90, 235), outline=(255, 255, 255, 255), width=2)
        g.text((x, y), str(i + 1), font=f, fill=(255, 255, 255, 255), anchor="mm")
    for key, col, txt in (("start", (60, 140, 255, 240), "S"), ("finish", (255, 200, 40, 240), "F")):
        x, y = P(*d[key])
        g.ellipse([x - 15, y - 15, x + 15, y + 15], fill=col, outline=(255, 255, 255, 255), width=2)
        g.text((x, y), txt, font=f, fill=(20, 20, 20, 255), anchor="mm")


def plan(d, s=3):
    top = {}
    for x, y, z, data in d["blocks"]:
        if base(data) in ("air", "light"):
            continue
        if (x, z) not in top or y > top[(x, z)][0]:
            top[(x, z)] = (y, base(data))
    xs = [k[0] for k in top]
    zs = [k[1] for k in top]
    ys = [v[0] for v in top.values()]
    x0, z0 = min(xs), min(zs)
    W, H = (max(xs) - x0 + 1) * s, (max(zs) - z0 + 1) * s
    im = Image.new("RGB", (W, H), (30, 34, 44))
    g = ImageDraw.Draw(im)
    lo, hi = min(ys), max(ys)
    for (x, z), (y, n) in top.items():
        k = 0.55 + 0.6 * (y - lo) / max(1, hi - lo)
        g.rectangle([(x - x0) * s, (z - z0) * s, (x - x0 + 1) * s - 1, (z - z0 + 1) * s - 1], fill=shade(colour(n), k))
    for st in d["route"]:
        a, b = centre(st["from"]), centre(st["to"])
        g.line([((a[0] - x0) * s, (a[2] - z0) * s), ((b[0] - x0) * s, (b[2] - z0) * s)], fill=(255, 255, 255) if st["ok"] else (255, 60, 60), width=1)
    for i, c in enumerate(d["checkpoints"]):
        cx, cz = (c[0] - x0) * s, (c[2] - z0) * s
        g.ellipse([cx - 4, cz - 4, cx + 4, cz + 4], fill=(30, 200, 90))
    return im


def side(d, s=4):
    """Looking along +z: x across, y up (the nearest block of each column drawn)."""
    best = {}
    for x, y, z, data in d["blocks"]:
        n = base(data)
        if n in ("air", "light"):
            continue
        if (x, y) not in best or z < best[(x, y)][0]:
            best[(x, y)] = (z, n)
    xs = [k[0] for k in best]
    ys = [k[1] for k in best]
    x0, y1 = min(xs), max(ys)
    W, H = (max(xs) - x0 + 1) * s, (y1 - min(ys) + 1) * s
    im = Image.new("RGB", (W, H), (150, 190, 230))
    g = ImageDraw.Draw(im)
    zs = [v[0] for v in best.values()]
    zlo, zhi = min(zs), max(zs)
    for (x, y), (z, n) in best.items():
        k = 1.05 - 0.5 * (z - zlo) / max(1, zhi - zlo)
        g.rectangle([(x - x0) * s, (y1 - y) * s, (x - x0 + 1) * s - 1, (y1 - y + 1) * s - 1], fill=shade(colour(n), k))
    for i, c in enumerate(d["checkpoints"]):
        cx, cy = (c[0] - x0) * s, (y1 - c[1] + 1) * s
        g.ellipse([cx - 4, cy - 4, cx + 4, cy + 4], fill=(30, 200, 90))
    return im


def main():
    args = sys.argv[1:]
    if args[:1] == ["--colors"]:
        build_colors(args[1])
        return
    az = 35
    if args[:1] == ["--az"]:
        az = float(args[1])
        args = args[2:]
    files = [Path(a) for a in args] or sorted(DATA.glob("*.json"))
    OUT.mkdir(parents=True, exist_ok=True)
    for f in files:
        d = json.loads(f.read_text())
        im, iso, o = render_iso(d, 9, az, 32)
        overlay(im, d, iso, o)
        pl = plan(d, 4)
        sd = side(d, 4)
        # the big view, with the plan and the side view under it
        W = max(im.width, pl.width + sd.width + 30)
        H = im.height + max(pl.height, sd.height) + 70
        sheet = Image.new("RGB", (W, H), (24, 27, 34))
        sheet.paste(im, (0, 0))
        sheet.paste(pl, (10, im.height + 50))
        sheet.paste(sd, (pl.width + 30, im.height + 50))
        g = ImageDraw.Draw(sheet)
        fails = sum(1 for st in d["route"] if not st["ok"])
        g.text((16, 10), f"{d['name']}  ·  체크포인트 {len(d['checkpoints'])}  ·  블록 {len(d['blocks'])}  ·  이동 {len(d['route'])}"
               + (f"  ·  안 되는 점프 {fails}" if fails else ""), font=font(30), fill=(255, 255, 255))
        g.text((16, im.height + 14), "위에서 (높을수록 밝게)  ·  옆에서", font=font(22), fill=(220, 220, 220))
        max_w = 3000
        if sheet.width > max_w:
            sheet = sheet.resize((max_w, int(sheet.height * max_w / sheet.width)), Image.LANCZOS)
        out = OUT / f"parkour_{f.stem}.png"
        sheet.save(out)
        print("preview", out, sheet.size)


if __name__ == "__main__":
    main()
