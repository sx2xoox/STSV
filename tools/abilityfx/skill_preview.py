"""
Draws a skill's look (Vfx skill shapes) from what a SkillScene recorded: one animated GIF per scene and a contact
sheet, from a wide third-person camera behind and to the right of the caster (or the camera the scene names).

    cd plugin && ./gradlew test --tests '*SkillFxToolkitTest'          # writes plugin/build/skillfx/<name>.json
    python3 -I tools/abilityfx/skill_preview.py plugin/build/skillfx <out dir> [--only prefix] [--sheet file.png]

It replays particles roughly as the client does (see basic_preview.py; trails fly straight to their target in their
duration and vanish, flung particles keep their velocity), over a floor grid with a grey caster and brown dummies.
The sheet has one row per scene: frames 1, 3, 6, 10, 16 and 24 ticks after its first cast. Only Pillow is needed.
"""

import json
import math
import random
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from basic_preview import KINDS, cross, dot, figure, lerp, norm, rgb, scale, sub  # noqa: E402

from PIL import Image, ImageChops, ImageDraw, ImageFilter  # noqa: E402

W, H = 640, 360
FOV = math.radians(70)
FOCAL = (H / 2) / math.tan(FOV / 2)
TPS = 20

# kind: (life range, colour or None (event colour), half-size, gravity, friction, glow only, drift up)
SKILL_KINDS = dict(KINDS)
SKILL_KINDS.update({
    "large_smoke": ((14, 28), (52, 52, 56), 0.35, -0.004, 0.96, True, 0),
    "explosion": ((6, 10), (235, 230, 222), 0.9, 0, 1, True, 0),
    "sonic_boom": ((12, 16), (90, 200, 220), 1.4, 0, 1, True, 0),
    "soul": ((20, 30), (150, 230, 255), 0.12, -0.003, 0.96, False, 0),
    "totem": ((30, 50), (190, 230, 80), 0.06, 0.01, 0.9, False, 0),
    "campfire_smoke": ((60, 100), (170, 170, 170), 0.45, -0.003, 1, True, 0),
    "white_smoke": ((10, 20), (240, 240, 240), 0.25, -0.003, 0.96, True, 0),
    "dust_plume": ((8, 14), (160, 150, 130), 0.18, 0, 0.9, True, 0),
})


class P:
    __slots__ = ("pos", "vel", "born", "life", "c1", "c2", "size", "grav", "fric", "glow", "kind", "target")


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


def spawn_events(events, rnd):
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
            p.target = None
            out.setdefault(t, []).append(p)
            continue
        if k == "trail":
            p = P()
            p.kind, p.born, p.pos = k, t, base
            p.target = (e["tx"], e["ty"], e["tz"])
            p.vel = (0, 0, 0)
            shade = 0.875 + rnd.random() * 0.25
            p.c1 = p.c2 = scale(rgb(e["c"]), shade)
            p.size, p.life, p.grav, p.fric, p.glow = 0.1, max(1, e["d"]), 0, 1, False
            out.setdefault(t, []).append(p)
            continue
        life, col, size, grav, fric, glow, _ = SKILL_KINDS.get(k, SKILL_KINDS["crit"])
        n = max(1, e.get("n", 1))
        sp, v = e.get("sp", 0), e.get("v", 0)
        for _ in range(n):
            p = P()
            p.kind, p.born, p.target = k, t, None
            p.pos = tuple(base[i] + rnd.gauss(0, 1) * sp for i in range(3))
            if k == "crumb":
                p.vel = (rnd.gauss(0, 1) * 0.08, 0.12 + rnd.random() * 0.12, rnd.gauss(0, 1) * 0.08)
                p.c1 = p.c2 = scale((92, 98, 88), 0.7 + rnd.random() * 0.5)
            else:
                if "vx" in e:
                    p.vel = (e["vx"], e["vy"], e["vz"])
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


def background(cam, data):
    img = Image.new("RGB", (W, H))
    d = ImageDraw.Draw(img)
    for yy in range(H):
        d.line([(0, yy), (W, yy)], fill=lerp((22, 26, 38), (50, 56, 68), yy / H))
    floor = [cam.project(c) for c in [(-14, 0, -10), (14, 0, -10), (14, 0, 22), (-14, 0, 22)]]
    floor = [(q[0], q[1]) for q in floor if q]
    if len(floor) >= 3:
        d.polygon(floor, fill=(42, 48, 45))
    for i in range(-14, 15):
        seg(cam, d, (i, 0, -10), (i, 0, 22), (60, 68, 62))
    for j in range(-10, 23):
        seg(cam, d, (-14, 0, j), (14, 0, j), (60, 68, 62))
    people = [(tuple(c), (150, 150, 155)) for c in [data.get("caster", [0, 0, 0])]]
    people += [(tuple(c), (150, 120, 100)) for c in data.get("dummies", [])]
    people.sort(key=lambda pc: -dot(sub(pc[0], cam.eye), cam.f))
    for at, shade in people:
        figure(cam, d, at, 1, shade)
    return img


def render(data, rnd):
    c = data.get("camera")
    cam = Camera(tuple(c[:3]), tuple(c[3:])) if c else Camera((-5.8, 4.6, -5.2), (0.4, 1.5, 4.6))
    bg = background(cam, data)
    born = spawn_events(data["events"], rnd)
    last = data.get("ticks", 40)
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
            if p.target is not None:
                left = p.life - age
                f = 1.0 / max(1, left)
                p.pos = tuple(p.pos[i] + (p.target[i] - p.pos[i]) * f for i in range(3))
                continue
            p.pos = (p.pos[0] + p.vel[0], p.pos[1] + p.vel[1], p.pos[2] + p.vel[2])
            p.vel = (p.vel[0] * p.fric, (p.vel[1] - p.grav) * p.fric, p.vel[2] * p.fric)
            if p.kind == "crumb" and p.pos[1] < 0.02:
                p.pos, p.vel = (p.pos[0], 0.02, p.pos[2]), (0, 0, 0)
        alive = keep
        drawn.sort(key=lambda d: -d[0])
        for z, (x, y, _), p, age in drawn:
            k = age / max(1, p.life)
            col = lerp(p.c1, p.c2, k)
            r = max(0.8, p.size * FOCAL / z)
            if p.glow:
                fade = 1 - k
                if p.kind == "sweep":
                    sd.arc([x - r * 1.4, y - r * 0.7, x + r * 1.4, y + r * 0.9], 200, 340, fill=scale(col, fade), width=max(2, int(r * 0.35)))
                elif p.kind == "sonic_boom":
                    rr = r * (0.4 + k)
                    sd.ellipse([x - rr, y - rr, x + rr, y + rr], outline=scale(col, fade), width=max(2, int(r * 0.2)))
                else:
                    a = {"flash": 0.3, "large_smoke": 0.45, "campfire_smoke": 0.25, "explosion": 0.6}.get(p.kind, 0.5)
                    sd.ellipse([x - r, y - r, x + r, y + r], fill=scale(col, a * fade))
                continue
            if p.kind in ("crit", "magic_crit", "firework", "spark"):
                vx, vy = p.vel[0], p.vel[1]
                ld.line([(x, y), (x - vx * FOCAL / z * 1.5, y + vy * FOCAL / z * 1.5)], fill=col, width=max(1, int(r)))
            if p.kind == "crumb":
                ld.rectangle([x - r, y - r, x + r, y + r], fill=col)
                md.rectangle([x - r, y - r, x + r, y + r], fill=255)
                continue
            ld.ellipse([x - r, y - r, x + r, y + r], fill=col)
            md.ellipse([x - r, y - r, x + r, y + r], fill=255)
        frame = Image.composite(layer, bg, mask)
        glow = layer.filter(ImageFilter.GaussianBlur(5))
        frame = ImageChops.add(frame, ImageChops.multiply(glow, Image.new("RGB", (W, H), (200, 200, 200))))
        frame = ImageChops.add(frame, soft.filter(ImageFilter.GaussianBlur(4)))
        hd = ImageDraw.Draw(frame)
        hd.text((10, 8), f"{data.get('title') or data['name']}   tick {t}", fill=(235, 235, 235))
        b = data.get("budget") or 0
        hd.text((10, H - 20), f"worst tick: {data['worst']} particles" + (f" (cap {b})" if b else ""), fill=(170, 170, 170))
        frames.append(frame)
    return frames


def main():
    args = sys.argv[1:]
    only, sheet_path = None, None
    if "--only" in args:
        i = args.index("--only")
        only = args[i + 1]
        del args[i:i + 2]
    if "--sheet" in args:
        i = args.index("--sheet")
        sheet_path = Path(args[i + 1])
        del args[i:i + 2]
    src = Path(args[0] if args else "plugin/build/skillfx")
    out = Path(args[1] if len(args) > 1 else "build/skillfx-preview")
    out.mkdir(parents=True, exist_ok=True)
    files = sorted(f for f in src.glob("*.json") if only is None or f.stem.startswith(only))
    rows = []
    for f in files:
        data = json.loads(f.read_text())
        frames = render(data, random.Random(7))
        frames[0].save(out / f"{f.stem}.gif", save_all=True, append_images=frames[1:], duration=1000 // TPS, loop=0)
        first = min(data.get("casts") or [0])
        picks = [min(first + d, len(frames) - 1) for d in (1, 3, 6, 10, 16, 24)]
        rows.append((f.stem, [frames[p] for p in picks]))
        print(f"{f.stem}: {len(frames)} frames, worst {data['worst']}")
    if not rows:
        return
    cw, ch = 320, 180
    sheet = Image.new("RGB", (cw * 6, ch * len(rows)), (0, 0, 0))
    for i, (name, fr) in enumerate(rows):
        for j, im in enumerate(fr):
            sheet.paste(im.resize((cw, ch), Image.LANCZOS), (j * cw, i * ch))
    sheet.save(sheet_path or out / "contact_sheet.png")


if __name__ == "__main__":
    main()
