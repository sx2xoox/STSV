"""
능력자 대전 effect sprites (the stage engine: plugin dev.stsv.core.minigame.ability.kit.stage). Greyscale + alpha pictures
on flat or crossed planes, one item each (stsv:ability_fx_sp_<name>), tinted at runtime: every sprite is three layers
drawn one over the other in ONE model,

    tintindex 2  edge   the widest, the ability's dark colour      (custom_model_data colors[1])
    tintindex 0  body   the ability's colour                       (dyed_color)
    tintindex 1  core   the narrowest, nearly white                (custom_model_data colors[0])

so a single item display shows a bright core inside its colour inside a dark rim. The bands are crisp on purpose (a
drawn, cel-shaded look that survives Minecraft's nearest-pixel scaling, and little half-transparent area, which the
game does not sort).

Shapes (S = 16 model units = one block at display scale 1, centred on the pivot 8, 8, 8):
    flat    a quad in the model's x-y plane (seen from north and south)
    fold    the same folded down its middle into a shallow scoop (the slash crescents)
    cross   two quads through the y axis (x-y and y-z planes): long things along +y (beams, bolts, shards)
    cube    a solid box (rubble), one tint

Writes content/stsv/models/ability_fx_sp_*.bbmodel and content/stsv/items/minigame_ability_fx.yml.

    python3 -I tools/assetgen/ability_sprites.py                 # models + items
    python3 -I tools/assetgen/ability_sprites.py --sheet out.png # also a picture of every sprite (fire colours)
"""

import base64
import io
import json
import math
import sys
import uuid
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
MODELS = ROOT / "content/stsv/models"
ITEMS = ROOT / "content/stsv/items/minigame_ability_fx.yml"
PREFIX = "ability_fx_sp_"

# ------------------------------------------------------------------------------------------------
# Fields: every sprite is an intensity picture 0..1 (1 = hottest), cut into the three layers
# ------------------------------------------------------------------------------------------------


def grid(n, m=None):
    """x to the right, y up, both -1..1 at the picture's edges (pixel centres)."""
    m = m or n
    xs = (np.arange(n) + 0.5) / n * 2 - 1
    ys = 1 - (np.arange(m) + 0.5) / m * 2
    return np.meshgrid(xs, ys)


def sstep(a, b, x):
    t = np.clip((x - a) / (b - a + 1e-9), 0, 1)
    return t * t * (3 - 2 * t)


def noise(n, m, cells, seed, wrap_x=False):
    """Smooth value noise 0..1, cells across the picture."""
    rng = np.random.default_rng(seed)
    g = rng.random((cells + 2, cells + 2))
    if wrap_x:
        g[:, cells] = g[:, 0]
        g[:, cells + 1] = g[:, 1]
    xs = (np.arange(n) + 0.5) / n * cells
    ys = (np.arange(m) + 0.5) / m * cells
    x0, y0 = np.floor(xs).astype(int), np.floor(ys).astype(int)
    fx, fy = xs - x0, ys - y0
    fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
    a = g[np.ix_(y0, x0)] * (1 - fx) + g[np.ix_(y0, x0 + 1)] * fx
    b = g[np.ix_(y0 + 1, x0)] * (1 - fx) + g[np.ix_(y0 + 1, x0 + 1)] * fx
    return a * (1 - fy[:, None]) + b * fy[:, None]


def fbm(n, m, cells, seed, octaves=3):
    out, amp, tot = np.zeros((m, n)), 1.0, 0.0
    for o in range(octaves):
        out += noise(n, m, cells * 2 ** o, seed + o * 17) * amp
        tot += amp
        amp *= 0.5
    return out / tot


def seg_dist(x, y, ax, ay, bx, by):
    """Distance to a segment, and how far along it (0..1)."""
    dx, dy = bx - ax, by - ay
    t = np.clip(((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy + 1e-12), 0, 1)
    return np.hypot(x - ax - t * dx, y - ay - t * dy), t


def f_crescent(n=64, thin=1.0):
    """A slash: a crescent with a sharp outer rim, hottest behind its leading tip (right), torn to a thin tail (left).
    thin below 1: the same arc worn down to its rim (the frame a slash dies in)."""
    x, y = grid(n)
    r, th = np.hypot(x, y), np.arctan2(y, x)
    cx, cy, ri, ro = -0.2 * thin, -0.34 * thin, 0.84 + 0.115 * (1 - thin), 0.96
    cp = np.cos(th) * cx + np.sin(th) * cy
    rin = cp + np.sqrt(np.maximum(cp * cp - (cx * cx + cy * cy) + ri * ri, 0))     # the inner circle along this ray
    thick = np.maximum(ro - rin, 1e-3)
    d = (ro - r) / thick                                                           # 0 at the rim .. 1 at the inner side
    band = (d >= 0) & (d <= 1) & (ro - rin > 0.015)
    u = np.clip((np.degrees(th) % 360 - 5) / 215, 0, 1)                            # 0 head .. 1 tail
    heat = np.clip(1 - d, 0, 1) ** 1.25 * (1 - 0.55 * u ** 1.5)
    tear = noise(n, n, 16, 5) * sstep(0.3, 1.0, np.clip(d, 0, 1)) * sstep(0.25, 0.9, u)
    if thin < 1:
        tear = np.maximum(tear, noise(n, n, 20, 6) * 0.9 * sstep(0.1, 0.8, u + 0.25))
    return np.where(band, np.clip(heat * (0.9 + 0.1 * noise(n, n, 9, 3)) - tear * 0.6, 0, 1), 0)


def f_ring(n=64, r0=0.86, w=0.075):
    x, y = grid(n)
    r = np.hypot(x, y)
    return np.clip(1 - np.abs(r - r0) / w, 0, 1) ** 0.9


def f_shock(n=64):
    """A shock wave: a hard outer front, streaked and feathered inwards."""
    x, y = grid(n)
    r, th = np.hypot(x, y), np.arctan2(y, x)
    k = ((th / (2 * np.pi) + 0.5) * 40).astype(int) % 40
    spoke = np.random.default_rng(11).random(40)[k]
    depth = 0.16 + 0.26 * spoke
    d = (0.95 - r) / depth
    return np.where((d >= 0) & (d <= 1), np.clip(1 - d, 0, 1) ** 1.4, 0)


def f_flare(n=64):
    """A star burst: four long thin rays, four short ones, a hot heart."""
    x, y = grid(n)
    r = np.hypot(x, y)

    def ray(a, b, length, width):
        return np.clip(1 - np.abs(b) / (width * np.clip(1 - np.abs(a) / length, 0, 1) + 1e-4), 0, 1) * (np.abs(a) < length)

    long = np.maximum(ray(x, y, 0.98, 0.11), ray(y, x, 0.98, 0.11))
    dx, dy = (x + y) / math.sqrt(2), (x - y) / math.sqrt(2)
    short = np.maximum(ray(dx, dy, 0.55, 0.09), ray(dy, dx, 0.55, 0.09))
    heart = np.clip(1 - r / 0.34, 0, 1) ** 0.7
    return np.clip(np.maximum(np.maximum(long, short * 0.85), heart), 0, 1)


def f_glow(n=32):
    x, y = grid(n)
    r = np.hypot(x, y)
    return np.clip(1 - r / 0.97, 0, 1) ** 1.25


def f_shell(n=64):
    """A sphere seen from anywhere (camera-facing): a bright rim, a faint body, a glint."""
    x, y = grid(n)
    r = np.hypot(x, y)
    rim = np.clip(1 - np.abs(r - 0.88) / 0.085, 0, 1)
    glint = np.clip(1 - np.hypot(x + 0.4, y - 0.44) / 0.17, 0, 1)
    return np.clip(np.maximum(rim, glint), 0, 1), (r < 0.88) * (0.16 + 0.3 * r ** 4)


def f_dome(n=64):
    """Half a shell standing on its base line."""
    x, y = grid(n)
    yy = (y + 1) / 2 * 1.02                    # 0 at the bottom .. about 1 at the top
    r = np.hypot(x, yy)
    rim = np.clip(1 - np.abs(r - 0.9) / 0.08, 0, 1)
    base = np.clip(1 - yy / 0.09, 0, 1) * (np.abs(x) < 0.9)
    return np.clip(np.maximum(rim, base), 0, 1), (r < 0.9) * (0.16 + 0.3 * r ** 4)


def f_beam(n=32, m=64):
    """A beam along y: a hot line, steady, a little fibrous; both ends closed to a point."""
    x, y = grid(n, m)
    fib = 0.88 + 0.12 * noise(n, m, 6, 21)[:, :1].repeat(n, 1) * 0 + 0.12 * (noise(n, m, 10, 22) - 0.5)
    ends = np.clip((1 - np.abs(y)) / 0.1, 0, 1) ** 0.6
    return np.clip((1 - np.abs(x) / (0.82 * ends + 1e-4)), 0, 1) ** 1.1 * fib * (ends > 0)


def f_pillar(n=48, m=64):
    """A pillar erupting: wide and hot at the foot, torn into tongues at the top."""
    x, y = grid(n, m)
    h = (y + 1) / 2
    col = (np.arange(n) * 9 // n)
    top = 0.62 + 0.38 * np.random.default_rng(31).random(9)[col][None, :].repeat(m, 0)
    width = 0.9 - 0.25 * h
    prof = np.clip(1 - np.abs(x) / width, 0, 1) ** 0.75
    up = np.clip((top - h) / 0.45, 0, 1) ** 0.8
    streak = 0.75 + 0.25 * noise(n, m, 12, 33)[:1, :].repeat(m, 0)
    return np.clip(prof * up * streak * (0.55 + 0.45 * (1 - h)), 0, 1)


def f_bolt(n=32, m=64, seed=41):
    """A lightning segment bottom to top: a jagged channel, one or two forks."""
    x, y = grid(n, m)
    rng = np.random.default_rng(seed)
    pts = [(0.0, -1.0)]
    k = 7
    for i in range(1, k):
        pts.append((float(rng.uniform(-0.5, 0.5)), -1 + 2 * i / k))
    pts.append((0.0, 1.0))
    d = np.full(x.shape, 9.0)
    for a, b in zip(pts, pts[1:]):
        d = np.minimum(d, seg_dist(x, y, a[0], a[1], b[0], b[1])[0])
    main = np.clip(1 - d / 0.2, 0, 1) ** 0.8
    fork = np.zeros(x.shape)
    for j in (2, 4):
        a = pts[j]
        b = (a[0] + float(rng.choice([-1, 1])) * 0.55, a[1] + 0.42)
        dd, t = seg_dist(x, y, a[0], a[1], b[0], b[1])
        fork = np.maximum(fork, np.clip(1 - dd / (0.13 * (1 - 0.7 * t)), 0, 1) * 0.7)
    return np.clip(np.maximum(main, fork), 0, 1)


def f_shard(n=32, m=64):
    """A crystal splinter, point up: a kite with a light and a dark facet."""
    x, y = grid(n, m)
    h = (y + 1) / 2
    half = np.where(h < 0.3, h / 0.3, (1 - h) / 0.7) * 0.8
    inside = np.abs(x) < half
    facet = np.where(x < 0, 0.95, 0.55) - 0.25 * (1 - h)
    ridge = np.clip(1 - np.abs(x) / 0.1, 0, 1) * 0.3
    return np.where(inside, np.clip(facet + ridge, 0.3, 1), 0)


def f_lance(n=32, m=64):
    """A thrust: a long needle of light, point up, widest a third of the way."""
    x, y = grid(n, m)
    h = (y + 1) / 2
    half = np.where(h < 0.25, (h / 0.25) ** 0.7, ((1 - h) / 0.75) ** 1.3) * 0.7
    return np.clip(1 - np.abs(x) / (half + 1e-4), 0, 1) ** 1.2 * (half > 0.01)


def f_streak(n=16, m=64):
    """A spark's streak: head at the top, a tail thinning away below."""
    x, y = grid(n, m)
    h = (y + 1) / 2
    half = h ** 1.6 * 0.85 * np.clip((1 - h) / 0.08, 0, 1) ** 0.5
    return np.clip(1 - np.abs(x) / (half + 1e-4), 0, 1) * h ** 0.6 * (half > 0.02)


def f_flame(n=32, m=64):
    """A tongue of fire: a teardrop leaning and licking to a point."""
    x, y = grid(n, m)
    h = (y + 1) / 2
    lean = 0.22 * np.sin(h * 3.3) * h
    half = np.where(h < 0.28, np.sqrt(np.clip(h / 0.28, 0, 1)), np.clip((1 - h) / 0.72, 0, 1) ** 1.25) * 0.78
    wob = 1 + 0.2 * (noise(n, m, 7, 51) - 0.5)
    v = np.clip(1 - np.abs(x - lean) / (half * wob + 1e-4), 0, 1)
    return np.clip(v ** 0.8 * (1 - 0.45 * h), 0, 1) * (half > 0.01)


def f_smoke(n=48):
    """A puff: a lumpy cloud (camera-facing), lit from above."""
    x, y = grid(n)
    v = np.zeros(x.shape)
    for cx, cy, rr in ((0, -0.08, 0.7), (-0.45, 0.05, 0.46), (0.42, 0.12, 0.5), (0.02, 0.42, 0.48), (-0.28, -0.4, 0.42), (0.34, -0.36, 0.4)):
        v = np.maximum(v, np.clip(1 - np.hypot(x - cx, y - cy) / rr, 0, 1) ** 0.4)
    return np.clip(v * (0.45 + 0.35 * fbm(n, n, 4, 61) + 0.3 * (y + 1) / 2), 0, 1) * (v > 0.3)


def f_crack(n=64):
    """Cracks running out from a blow on the floor."""
    x, y = grid(n)
    rng = np.random.default_rng(71)
    v = np.zeros(x.shape)
    for i in range(7):
        a = 2 * np.pi * i / 7 + rng.uniform(-0.25, 0.25)
        px, py, w = 0.0, 0.0, 0.085
        steps = 4
        for s in range(steps):
            a += rng.uniform(-0.5, 0.5)
            ln = rng.uniform(0.2, 0.3)
            qx, qy = px + np.cos(a) * ln, py + np.sin(a) * ln
            d, t = seg_dist(x, y, px, py, qx, qy)
            w0, w1 = w * (1 - s / steps), w * (1 - (s + 1) / steps)
            v = np.maximum(v, np.clip(1 - d / (w0 + (w1 - w0) * t + 0.012), 0, 1))
            px, py = qx, qy
    hub = np.clip(1 - np.hypot(x, y) / 0.2, 0, 1)
    return np.clip(np.maximum(v, hub), 0, 1)


def f_scorch(n=48):
    """A burn left on the floor: a ragged blot."""
    x, y = grid(n)
    r = np.hypot(x, y)
    edge = 0.62 + 0.3 * fbm(n, n, 6, 81)
    return np.clip((edge - r) / 0.3, 0, 1) ** 0.8 * 0.85


def f_swirl(n=64):
    """A turning wind: three spiral arms round an open eye."""
    x, y = grid(n)
    r, th = np.hypot(x, y), np.arctan2(y, x)
    v = np.zeros(x.shape)
    for k in range(3):
        a = (th + k * 2 * np.pi / 3 - (r - 0.3) * 3.2) % (2 * np.pi)
        along = a / (2 * np.pi)                                 # 0 head .. 1 tail, per arm
        arm = np.clip(1 - np.abs(r - (0.42 + 0.5 * along)) / (0.11 * (1 - along) + 0.02), 0, 1)
        v = np.maximum(v, arm * (1 - along) ** 0.7 * (along < 0.72))
    return np.clip(v * (r < 0.98), 0, 1)


def f_star(n=64):
    """A five-pointed star, hot in the middle."""
    x, y = grid(n)
    r, th = np.hypot(x, y), np.arctan2(x, y)
    w = 2 * np.pi / 5
    a = np.abs((th + w / 2) % w - w / 2)                         # angle from the nearest point's axis
    ro, rn = 0.96, 0.4
    # the edge from a point (ro, 0) to the next notch (rn, w / 2), as a radius along this angle
    px, py, qx, qy = ro, 0.0, rn * np.cos(w / 2), rn * np.sin(w / 2)
    rad = (px * qy - py * qx) / (np.cos(a) * (qy - py) - np.sin(a) * (qx - px))
    return np.where(r < rad, np.clip(1.08 - r / rad * 0.75, 0, 1), 0)


def f_spike(n=32, m=64):
    """A burst line / speed line: a thin wedge, hot at the wide end."""
    x, y = grid(n, m)
    h = (y + 1) / 2
    half = (1 - h) ** 0.9 * 0.5 * np.clip(h / 0.06, 0, 1)
    return np.clip(1 - np.abs(x) / (half + 1e-4), 0, 1) * (1 - 0.5 * h) * (half > 0.02)


def f_cube(n=16):
    x, y = grid(n)
    e = np.maximum(np.abs(x), np.abs(y))
    return 0.72 + 0.28 * sstep(0.55, 0.9, e) - 0.22 * (e > 0.9) + 0.06 * (noise(n, n, 4, 91) - 0.5)


# name: (field, shape, (edge from, body from, core from), camera-facing hint, what it is)
SPRITES = {
    "crescent": (f_crescent, "fold", (0.04, 0.2, 0.62), "베기 궤적 (머리가 오른쪽 위, 꼬리가 왼쪽)"),
    "crescent_thin": (lambda: f_crescent(thin=0.5), "fold", (0.06, 0.24, 0.7), "베기 궤적이 스러지는 프레임"),
    "ring": (f_ring, "flat", (0.08, 0.3, 0.78), "얇은 고리"),
    "shock": (f_shock, "flat", (0.05, 0.25, 0.7), "충격파 고리 (안쪽이 갈라짐)"),
    "flare": (f_flare, "flat", (0.06, 0.22, 0.6), "별빛 섬광"),
    "glow": (f_glow, "flat", (0.1, 0.3, 0.62), "둥근 빛 (카메라를 봄)"),
    "shell": (f_shell, "flat", (0.2, 0.36, 0.8), "구 껍질 (카메라를 봄)"),
    "dome": (f_dome, "flat", (0.2, 0.36, 0.8), "반구 (세로로 카메라를 봄)"),
    "beam": (f_beam, "cross", (0.08, 0.3, 0.68), "광선 (y축)"),
    "pillar": (f_pillar, "cross4", (0.06, 0.22, 0.6), "솟는 기둥 (y축)"),
    "bolt_a": (lambda: f_bolt(seed=41), "cross", (0.1, 0.34, 0.72), "번개 마디 a (y축)"),
    "bolt_b": (lambda: f_bolt(seed=47), "cross", (0.1, 0.34, 0.72), "번개 마디 b (y축)"),
    "shard": (f_shard, "cross", (0.05, 0.4, 0.8), "수정 파편 (끝이 +y)"),
    "lance": (f_lance, "cross", (0.06, 0.26, 0.62), "찌르기 빛줄기 (끝이 +y)"),
    "streak": (f_streak, "cross", (0.08, 0.3, 0.66), "불티 줄기 (머리가 +y)"),
    "spike": (f_spike, "cross", (0.08, 0.3, 0.7), "터지는 가시 (뿌리가 -y)"),
    "flame": (f_flame, "cross", (0.06, 0.26, 0.6), "불꽃 혀 (끝이 +y)"),
    "smoke": (f_smoke, "flat", (0.1, 0.5, 0.74), "연기 뭉치 (카메라를 봄)"),
    "crack": (f_crack, "flat", (0.08, 0.3, 0.75), "바닥 균열"),
    "scorch": (f_scorch, "flat", (0.08, 0.4, 0.8), "그을음 자국"),
    "swirl": (f_swirl, "flat", (0.06, 0.26, 0.68), "소용돌이 바람"),
    "star": (f_star, "flat", (0.05, 0.3, 0.72), "별"),
    "cube": (f_cube, "cube", None, "돌 조각 (한 가지 색)"),
}

# ------------------------------------------------------------------------------------------------
# Layers and models
# ------------------------------------------------------------------------------------------------


def layers(field, cuts):
    """The three pictures (edge, body, core) of a field: white with a little shading, crisp alpha bands. A field may
    come with a veil (alpha 0..1 of a thin see-through wash in the body colour: a shell's inside)."""
    veil = None
    if isinstance(field, tuple):
        field, veil = field
    e0, b0, c0 = cuts
    out = []
    for lo, soft, alpha, lum0 in ((e0, 0.05, 0.92, 0.82), (b0, 0.06, 1.0, 0.8), (c0, 0.08, 1.0, 0.94)):
        a = sstep(lo, lo + soft, field) * alpha
        lum = np.clip(lum0 + (1 - lum0) * sstep(lo, min(1.0, lo + 0.45), field), 0, 1)
        img = np.zeros(field.shape + (4,), dtype=np.uint8)
        img[..., :3] = (lum * 255).round().astype(np.uint8)[..., None]
        img[..., 3] = (a * 255).round().astype(np.uint8)
        if veil is not None and len(out) == 1:
            va = (veil * 255).round().astype(np.uint8)
            wash = va > img[..., 3]
            img[..., 3] = np.where(wash, va, img[..., 3])
            img[..., :3] = np.where(wash[..., None], 235, img[..., :3])
        img[img[..., 3] < 30] = 0                  # under the game's alpha cut-off: nothing at all
        out.append(img)
    return out


def png(img):
    buf = io.BytesIO()
    Image.fromarray(img, "RGBA").save(buf, "PNG", optimize=True)
    return buf.getvalue()


def uid(*parts):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, "stsv/" + "/".join(str(p) for p in parts)))


EPS = 0.04   # how far apart the layers of a plane sit (model units): no flicker, no visible gap
# layer -> (texture, tintindex), drawn in this order (back to front from either side)
ORDER = ((0, 2), (1, 0), (2, 1))


def planes(shape):
    """The planes of a shape as (axis the plane is thin along, turn about y in degrees)."""
    return {"flat": [("z", 0)], "cross": [("z", 0), ("x", 0)], "cross4": [("z", 0), ("x", 0), ("z", 45), ("x", 45)]}[shape]


def model(name, shape, images):
    els = []
    if shape == "cube":
        f = {k: {"uv": [0, 0, 16, 16], "texture": 0, "tint": 0} for k in ("north", "east", "south", "west", "up", "down")}
        els.append(("cube", [0, 0, 0], [16, 16, 16], [0, 0, 0], f))
    elif shape == "fold":
        # a flat picture folded down its middle (each half turned 22.5 degrees about the upright axis): a slash's
        # crescent as a shallow scoop, so it never shows as a mere line, whichever side it is seen from
        for li, (tex, tint) in enumerate(ORDER):
            e = EPS * (li + 1)
            for half, (x0, x1, u0, u1, turn) in enumerate(((0, 8, 16, 8, -22.5), (8, 16, 8, 0, 22.5))):
                f = {"north": {"uv": [u1, 0, u0, 16], "texture": tex, "tint": tint},
                     "south": {"uv": [u0, 0, u1, 16], "texture": tex, "tint": tint}}
                els.append((f"h{half}_l{li}", [x0, 0, 8 - e], [x1, 16, 8 + e], [0, turn, 0], f))
    else:
        for pi, (axis, turn) in enumerate(planes(shape)):
            for li, (tex, tint) in enumerate(ORDER):
                e = EPS * (li + 1) + (0.01 if pi % 2 else 0)
                if axis == "z":
                    a, b = [0, 0, 8 - e], [16, 16, 8 + e]
                    f = {"north": {"uv": [0, 0, 16, 16], "texture": tex, "tint": tint},
                         "south": {"uv": [16, 0, 0, 16], "texture": tex, "tint": tint}}
                else:
                    a, b = [8 - e, 0, 0], [8 + e, 16, 16]
                    f = {"east": {"uv": [0, 0, 16, 16], "texture": tex, "tint": tint},
                         "west": {"uv": [16, 0, 0, 16], "texture": tex, "tint": tint}}
                els.append((f"p{pi}_l{li}", a, b, [0, turn, 0], f))
    elements, textures = [], []
    for nm, a, b, rot, faces in els:
        elements.append({"name": nm, "box_uv": False, "rescale": False, "locked": False, "render_order": "default",
                         "allow_mirror_modeling": True, "from": a, "to": b, "autouv": 0, "color": 0, "shade": False,
                         "rotation": rot, "origin": [8, 8, 8], "faces": faces, "type": "cube", "uuid": uid(name, nm)})
    for i, img in enumerate(images):
        h, w = img.shape[:2]
        textures.append({"path": "", "name": f"{name}_{i}.png", "folder": "item", "namespace": "", "id": str(i), "width": w,
                         "height": h, "uv_width": 16, "uv_height": 16, "particle": i == 0, "render_mode": "default",
                         "render_sides": "auto", "frame_time": 1, "frame_order_type": "loop", "frame_order": "",
                         "frame_interpolate": False, "visible": True, "internal": True, "saved": False, "uuid": uid(name, "t", i),
                         "relative_path": "", "source": "data:image/png;base64," + base64.b64encode(png(img)).decode()})
    ident = {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]}
    return {"meta": {"format_version": "4.10", "model_format": "java_block", "box_uv": False}, "name": name, "parent": "",
            "ambientocclusion": False, "front_gui_light": True, "visible_box": [1, 1, 0], "variable_placeholders": "",
            "variable_placeholder_buttons": [], "unhandled_root_fields": {}, "resolution": {"width": 16, "height": 16},
            "elements": elements, "outliner": [e["uuid"] for e in elements], "textures": textures,
            "display": {"fixed": ident, "gui": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]}}}


def build():
    out = {}
    for key, (fn, shape, cuts, _) in SPRITES.items():
        field = fn()
        if shape == "cube":
            lum = np.clip(field, 0, 1)
            img = np.zeros(field.shape + (4,), dtype=np.uint8)
            img[..., :3] = (lum * 255).round().astype(np.uint8)[..., None]
            img[..., 3] = 255
            images = [img]
        else:
            images = layers(field, cuts)
        out[key] = (shape, images)
    return out


def write(built):
    lines = ["# 능력자 대전 이펙트 스프라이트 (스테이지 엔진). tools/assetgen/ability_sprites.py 가 만듦: 직접 고치지 말 것.",
             "# 아무에게도 주지 않음: 게임이 아이템 디스플레이로만 씀. tint: dye = 염색 색 (dyed_color) 과",
             "# custom_model_data 색 두 개 (밝은 심, 어두운 테) 로 능력마다 물들임.", ""]
    for key, (shape, images) in built.items():
        name = PREFIX + key
        (MODELS / f"{name}.bbmodel").write_text(json.dumps(model(name, shape, images), ensure_ascii=False), encoding="utf-8")
        lines += [f"{name}:", "  material: leather_horse_armor", f"  name: <gray>이펙트 · {SPRITES[key][3]}", f"  model: {name}",
                  "  tint: dye", "  max-stack: 1"]
    ITEMS.write_text("\n".join(lines) + "\n", encoding="utf-8")


def sheet(built, path, pal=((0xFF, 0xF1, 0xC4), (0xFF, 0x7A, 0x2F), (0x6B, 0x14, 0x0A))):
    cell, cols = 136, 6
    keys = list(built)
    rows = (len(keys) + cols - 1) // cols
    im = Image.new("RGBA", (cols * cell, rows * cell), (34, 37, 44, 255))
    for i, key in enumerate(keys):
        shape, images = built[key]
        tile = Image.new("RGBA", (128, 128), (0, 0, 0, 0))
        if shape == "cube":
            a = images[0].astype(float)
            a[..., :3] *= np.array(pal[1]) / 255
            tile = Image.fromarray(a.astype(np.uint8), "RGBA").resize((96, 96), Image.NEAREST)
        else:
            for tex, tint in ORDER:
                a = images[tex].astype(float)
                a[..., :3] *= np.array(pal[{2: 2, 0: 1, 1: 0}[tint]]) / 255
                layer = Image.fromarray(a.astype(np.uint8), "RGBA")
                w, h = layer.size
                k = 128 // max(w, h)
                layer = layer.resize((w * k, h * k), Image.NEAREST)
                full = Image.new("RGBA", (128, 128), (0, 0, 0, 0))
                full.paste(layer, ((128 - w * k) // 2, (128 - h * k) // 2))
                tile = Image.alpha_composite(tile, full)
        im.alpha_composite(tile, ((i % cols) * cell + 4, (i // cols) * cell + 4))
    im.save(path)


if __name__ == "__main__":
    b = build()
    write(b)
    if "--sheet" in sys.argv:
        sheet(b, sys.argv[sys.argv.index("--sheet") + 1])
    print(f"{len(b)} sprites -> {MODELS}")
