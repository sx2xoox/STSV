"""
Draws the basic attack's look (BasicFx) from what BasicFxPreviewTest recorded: one animated GIF per style and one
contact sheet, seen from a third-person camera behind and to the right of the player.

    cd plugin && ./gradlew test --tests '*BasicFxPreviewTest'      # writes plugin/build/basicfx/<style>.json
    python3 -I tools/abilityfx/basic_preview.py plugin/build/basicfx <out dir>

It replays each particle roughly as the client does (dust: a 0.6-1.0 random shade of its colour, a life of
8/(0.2..1.0) ticks times its size, a slow drift; colour-changing dust fades between its two colours; vanilla accents
with their own life, gravity and look), and draws them as splats with a soft additive glow over a floor grid, a grey
player and a dummy. Only Pillow is needed.
"""

import json
import math
import random
import sys
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

W, H = 640, 360
FOV = math.radians(60)
FOCAL = (H / 2) / math.tan(FOV / 2)
TPS = 20
FLOOR_RGB = (92, 98, 88)


def sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def norm(a):
    l = math.sqrt(dot(a, a)) or 1
    return (a[0] / l, a[1] / l, a[2] / l)


class Camera:
    def __init__(self, eye, target):
        self.eye = eye
        self.f = norm(sub(target, eye))
        self.r = norm(cross(self.f, (0, 1, 0)))
        self.u = cross(self.r, self.f)

    def project(self, p):
        d = sub(p, self.eye)
        z = dot(d, self.f)
        if z < 0.1:
            return None
        return (W / 2 + dot(d, self.r) / z * FOCAL, H / 2 - dot(d, self.u) / z * FOCAL, z)


def rgb(c):
    return ((c >> 16) & 255, (c >> 8) & 255, c & 255)


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def scale(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c)


# kind: (life range, colour or None (event colour), half-size, gravity, friction, glow only, drift up)
KINDS = {
    "crit": ((5, 10), (255, 236, 190), 0.07, 0.025, 0.7, False, 0),
    "magic_crit": ((5, 10), (120, 170, 255), 0.07, 0.025, 0.7, False, 0),
    "sweep": ((4, 4), (235, 235, 235), 0.9, 0, 1, True, 0),
    "flash": ((4, 4), (255, 255, 255), 1.0, 0, 1, True, 0),
    "end_rod": ((40, 70), (255, 255, 240), 0.06, 0, 0.91, False, 0),
    "flame": ((8, 20), (255, 170, 60), 0.08, -0.002, 0.96, False, 0),
    "small_flame": ((6, 14), (255, 190, 80), 0.05, -0.002, 0.96, False, 0),
    "soul_flame": ((8, 20), (90, 220, 255), 0.08, -0.002, 0.96, False, 0),
    "snowflake": ((15, 30), (245, 250, 255), 0.06, 0.008, 0.96, False, 0),
    "spark": ((4, 8), (200, 230, 255), 0.05, 0, 0.7, False, 0),
    "cloud": ((8, 20), (230, 230, 230), 0.3, -0.002, 0.96, True, 0),
    "poof": ((6, 14), (220, 220, 220), 0.22, 0, 0.9, True, 0),
    "smoke": ((8, 20), (60, 60, 60), 0.12, -0.003, 0.96, False, 0),
    "portal": ((20, 40), (180, 90, 255), 0.05, 0, 1, False, 0),
    "reverse_portal": ((20, 40), (190, 110, 255), 0.05, 0, 0.96, False, 0),
    "witch": ((8, 16), (190, 70, 220), 0.06, 0, 0.9, False, 0),
    "gust": ((6, 8), (230, 240, 255), 0.55, 0, 1, True, 0),
    "wax_off": ((10, 20), (255, 255, 255), 0.05, 0, 0.9, False, 0),
    "firework": ((10, 20), (255, 255, 255), 0.05, 0.004, 0.96, False, 0),
    "lava": ((16, 30), (255, 120, 30), 0.08, 0.06, 0.99, False, 0),
    "crumb": ((12, 24), FLOOR_RGB, 0.06, 0.04, 0.98, False, 0),
}


class P:
    __slots__ = ("pos", "vel", "born", "life", "c1", "c2", "size", "grav", "fric", "glow", "kind")


def spawn_events(events, rnd):
    """Turns each event into the particles the client would make of it, keyed by the tick they appear."""
    out = {}
    for e in events:
        k = e["k"]
        if k == "sound":
            continue
        t = e["t"]
        base = (e["x"], e["y"], e["z"])
        if k == "dust":
            p = P()
            p.kind, p.born, p.pos = k, t, base
            sp = (rnd.random() + rnd.random() + 1) * 0.15 * 0.4 * 0.1
            d = norm((rnd.uniform(-1, 1), rnd.uniform(-1, 1), rnd.uniform(-1, 1)))
            p.vel = (d[0] * sp, d[1] * sp + 0.01, d[2] * sp)
            shade = rnd.random() * 0.4 + 0.6
            p.c1, p.c2 = scale(rgb(e["c"]), shade), scale(rgb(e["c2"]), shade)
            p.size = 0.1 * (rnd.random() * 0.5 + 0.5) * 2 * 0.75 * e["s"]
            p.life = max(1, int(int(8 / (rnd.random() * 0.8 + 0.2)) * e["s"]))
            p.grav, p.fric, p.glow = 0, 0.96, False
            out.setdefault(t, []).append(p)
            continue
        life, col, size, grav, fric, glow, _ = KINDS.get(k, KINDS["crit"])
        n = max(1, e.get("n", 1))
        sp, v = e.get("sp", 0), e.get("v", 0)
        for _ in range(n):
            p = P()
            p.kind, p.born = k, t
            p.pos = tuple(base[i] + rnd.gauss(0, 1) * sp for i in range(3))
            if k == "crumb":
                p.vel = (rnd.gauss(0, 1) * 0.08, 0.12 + rnd.random() * 0.12, rnd.gauss(0, 1) * 0.08)
                p.c1 = p.c2 = scale(FLOOR_RGB, 0.7 + rnd.random() * 0.5)
            else:
                p.vel = tuple(rnd.gauss(0, 1) * v for _ in range(3))
                c = col if col is not None else rgb(e.get("c", 0xFFFFFF))
                if k == "flash" and e.get("c", 0xFFFFFF) != 0xFFFFFF:
                    c = lerp(rgb(e["c"]), (255, 255, 255), 0.5)
                p.c1 = p.c2 = c
            p.life = rnd.randint(*life)
            p.size, p.grav, p.fric, p.glow = size * (0.8 + rnd.random() * 0.4), grav, fric, glow
            out.setdefault(t, []).append(p)
    return out


def box(cam, draw, lo, hi, fill):
    pts = []
    for x in (lo[0], hi[0]):
        for y in (lo[1], hi[1]):
            for z in (lo[2], hi[2]):
                q = cam.project((x, y, z))
                if q:
                    pts.append((q[0], q[1]))
    if len(pts) < 3:
        return
    pts = sorted(set(pts))

    def turn(o, a, b):
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])

    lower, upper = [], []
    for p in pts:
        while len(lower) >= 2 and turn(lower[-2], lower[-1], p) <= 0:
            lower.pop()
        lower.append(p)
    for p in reversed(pts):
        while len(upper) >= 2 and turn(upper[-2], upper[-1], p) <= 0:
            upper.pop()
        upper.append(p)
    draw.polygon(lower[:-1] + upper[:-1], fill=fill, outline=scale(fill, 0.7))


def figure(cam, draw, at, facing, shade):
    """A blocky person standing at at (feet), facing +z or -z."""
    x, y, z = at
    parts = [
        ((x - 0.25, y, z - 0.12), (x - 0.01, y + 0.75, z + 0.12), 0.85),
        ((x + 0.01, y, z - 0.12), (x + 0.25, y + 0.75, z + 0.12), 0.85),
        ((x - 0.25, y + 0.75, z - 0.13), (x + 0.25, y + 1.45, z + 0.13), 1.0),
        ((x - 0.5, y + 0.8, z - 0.12), (x - 0.26, y + 1.45, z + 0.12), 0.9),
        ((x + 0.26, y + 0.8, z - 0.12), (x + 0.5, y + 1.45, z + 0.12), 0.9),
        ((x - 0.25, y + 1.45, z - 0.25), (x + 0.25, y + 1.95, z + 0.25), 1.1),
    ]
    parts.sort(key=lambda p: -dot(sub(((p[0][0] + p[1][0]) / 2, (p[0][1] + p[1][1]) / 2, (p[0][2] + p[1][2]) / 2), cam.eye), cam.f))
    for lo, hi, k in parts:
        box(cam, draw, lo, hi, scale(shade, k))


def background(cam, victim):
    img = Image.new("RGB", (W, H))
    d = ImageDraw.Draw(img)
    for yy in range(H):
        t = yy / H
        d.line([(0, yy), (W, yy)], fill=lerp((24, 28, 40), (52, 58, 70), t))
    floor = []
    for (gx, gz) in [(-8, -6), (8, -6), (8, 16), (-8, 16)]:
        q = cam.project((gx, 0, gz))
        if q:
            floor.append((q[0], q[1]))
    if len(floor) >= 3:
        d.polygon(floor, fill=(44, 50, 46))
    for i in range(-8, 9):
        seg(cam, d, (i, 0, -6), (i, 0, 16), (62, 70, 64))
    for j in range(-6, 17):
        seg(cam, d, (-8, 0, j), (8, 0, j), (62, 70, 64))
    figure(cam, d, (victim[0], 0, victim[2]), -1, (150, 120, 100))
    figure(cam, d, (0, 0, 0), 1, (150, 150, 155))
    return img


def seg(cam, d, a, b, fill, steps=24):
    pts = []
    for i in range(steps + 1):
        t = i / steps
        q = cam.project(tuple(a[k] + (b[k] - a[k]) * t for k in range(3)))
        if q:
            pts.append((q[0], q[1]))
        elif len(pts) > 1:
            d.line(pts, fill=fill)
            pts = []
    if len(pts) > 1:
        d.line(pts, fill=fill)


def render(data, rnd):
    victim = data["victim"]
    bolt = victim[2] > 5
    # behind the player's right shoulder, far enough to the side that the body does not hide the swing
    cam = Camera((-3.4, 2.6, -2.6), (0.4, 1.0, 4.0)) if bolt else Camera((-3.0, 2.7, -2.2), (0.2, 1.15, 1.5))
    bg = background(cam, victim)
    born = spawn_events(data["events"], rnd)
    last = max([e["t"] for e in data["events"]] + [0]) + 22
    alive, frames = [], []
    for t in range(last + 1):
        alive.extend(born.get(t, []))
        layer = Image.new("RGB", (W, H))
        mask = Image.new("L", (W, H))
        soft = Image.new("RGB", (W, H))
        ld, md, sd = ImageDraw.Draw(layer), ImageDraw.Draw(mask), ImageDraw.Draw(soft)
        keep, drawn = [], []
        for p in alive:
            age = t - p.born
            if age >= p.life:
                continue
            keep.append(p)
            q = cam.project(p.pos)
            if q:
                drawn.append((q[2], q, p, age))
            # the client moves a particle after drawing it this tick
            p.pos = (p.pos[0] + p.vel[0], p.pos[1] + p.vel[1], p.pos[2] + p.vel[2])
            p.vel = (p.vel[0] * p.fric, (p.vel[1] - p.grav) * p.fric, p.vel[2] * p.fric)
            if p.kind == "crumb" and p.pos[1] < 0.02:
                p.pos, p.vel = (p.pos[0], 0.02, p.pos[2]), (0, 0, 0)
        alive = keep
        drawn.sort(key=lambda d: -d[0])
        for z, (x, y, _), p, age in drawn:
            k = age / max(1, p.life)
            c = lerp(p.c1, p.c2, k)
            r = max(0.8, p.size * FOCAL / z)
            if p.glow:
                fade = 1 - k
                if p.kind == "sweep":
                    sd.arc([x - r * 1.4, y - r * 0.7, x + r * 1.4, y + r * 0.9], 200, 340, fill=scale(c, fade), width=max(2, int(r * 0.35)))
                else:
                    sd.ellipse([x - r, y - r, x + r, y + r], fill=scale(c, (0.3 if p.kind == "flash" else 0.5) * fade))
                continue
            if p.kind in ("crit", "magic_crit", "firework", "spark"):
                vx, vy = p.vel[0], p.vel[1]
                ld.line([(x, y), (x - vx * FOCAL / z * 1.5, y + vy * FOCAL / z * 1.5)], fill=c, width=max(1, int(r)))
            if p.kind == "crumb":
                ld.rectangle([x - r, y - r, x + r, y + r], fill=c)
                md.rectangle([x - r, y - r, x + r, y + r], fill=255)
                continue
            ld.ellipse([x - r, y - r, x + r, y + r], fill=c)
            md.ellipse([x - r, y - r, x + r, y + r], fill=255)
        frame = Image.composite(layer, bg, mask)
        glow = layer.filter(ImageFilter.GaussianBlur(5))
        frame = ImageChops.add(frame, ImageChops.multiply(glow, Image.new("RGB", (W, H), (200, 200, 200))))
        frame = ImageChops.add(frame, soft.filter(ImageFilter.GaussianBlur(4)))
        hd = ImageDraw.Draw(frame)
        label = f"{data['style']}  ({data['ability']})   tick {t}"
        if not bolt:
            sw = data.get("swings", [])
            n = sum(1 for s in sw if s <= t)
            if n:
                label += f"   hit {n}" + ("  FINISHER" if n == 3 else "")
        hd.text((10, 8), label, fill=(235, 235, 235))
        hd.text((10, H - 20), f"worst tick: {data['worst']} particles", fill=(170, 170, 170))
        frames.append(frame)
    return frames


def main():
    src = Path(sys.argv[1] if len(sys.argv) > 1 else "plugin/build/basicfx")
    out = Path(sys.argv[2] if len(sys.argv) > 2 else "build/basicfx-preview")
    out.mkdir(parents=True, exist_ok=True)
    order = ["slash", "thrust", "smash", "fist", "flame", "shard", "arrow", "card", "gust", "star", "void", "spirit", "mask", "dragon"]
    files = sorted(src.glob("*.json"), key=lambda p: order.index(p.stem) if p.stem in order else 99)
    rows = []
    for f in files:
        data = json.loads(f.read_text())
        frames = render(data, random.Random(7))
        frames[0].save(out / f"{f.stem}.gif", save_all=True, append_images=frames[1:], duration=1000 // TPS, loop=0)
        if data["victim"][2] > 5:
            picks = [1, 3, 5, 14, 16, 19]
        else:
            picks = [1, 2, 4, 15, 29, 31]
        picks = [min(p, len(frames) - 1) for p in picks]
        for p in picks[-2:]:
            frames[p].save(out / f"{f.stem}_t{p}.png")
        rows.append((f.stem, [frames[p] for p in picks]))
        print(f"{f.stem}: {len(frames)} frames, worst {data['worst']}")
    cw, ch = 320, 180
    sheet = Image.new("RGB", (cw * 6, ch * len(rows)), (0, 0, 0))
    for i, (name, fr) in enumerate(rows):
        for j, im in enumerate(fr):
            sheet.paste(im.resize((cw, ch), Image.LANCZOS), (j * cw, i * ch))
    sheet.save(out / "contact_sheet.png")


if __name__ == "__main__":
    main()
