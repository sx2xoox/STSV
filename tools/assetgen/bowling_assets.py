"""
볼링 (models/bowling.py): writes only its models (the pin, four balls, the ball return, the pinsetter's masking unit, the
sweep) and its four icons (bowling_icons.py) into the core pack, and renders the preview sheets.

    python3 bowling_assets.py                       # content/stsv/models/<id>.bbmodel + textures/<icon>_icon.png
    python3 bowling_assets.py --preview <dir>       # + the sheets <dir>/bowling_models.png, <dir>/bowling_icons.png
                                                    #   (needs: cd render && npm install)
    python3 bowling_assets.py --preview-only <dir>  # the sheets only (nothing written to the pack)
    python3 bowling_assets.py --faces               # the models' elements, faces, turned and glowing boxes, bounds
    python3 bowling_assets.py --check               # the validator: sizes, pivots, budgets, rotation angles (exit 1 on a problem)

The full build (build.py) includes them too. The numbers the plugin needs: docs/admin/bowling_models.md.
"""

import base64
import io
import json
import math
import subprocess
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from models import bowling as BW             # noqa: E402
import bowling_icons as ICONS                # noqa: E402

REPO = HERE.parent.parent
CONTENT = REPO / "content" / "stsv"
RENDER = HERE / "render" / "render.mjs"
FONT = "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc"
BUDGET = 300               # faces of "그 밖의 3D 모델" (RenderBudget; the pack's FaceReducer sends fewer still)

KO = {"bowling": "볼링", "bowling_spin_left": "왼쪽 회전", "bowling_spin_straight": "직구", "bowling_spin_right": "오른쪽 회전"}
# what each model has to measure, in blocks: (x, y, z) size with a tolerance, and where the pivot sits in y
# ("base": its lowest point, "centre": its middle)
EXPECT = {"bowling_pin": ((0.42, 1.0, 0.42), "base"),
          **{f"bowling_ball_{c}": ((0.84, 0.84, 0.84), "centre") for c in BW.BALLS},
          "bowling_ball_return": ((0.875, 1.0625, 2.625), "base"),
          "bowling_pinsetter": ((5.0, 1.5, 1.0), "base"),
          "bowling_sweep": ((4.875, 0.75, 0.25), "base")}
TURNED = {"bowling_pin", "bowling_ball_return"}   # the models with turned boxes (PackPipelineTest.ROTATED); none glows (GLOWING)


def _built():
    return {name: fn() for name, fn in BW.ALL.items()}


def write(build):
    build.mkdir(parents=True, exist_ok=True)
    for name, m in _built().items():
        m.write(CONTENT / "models" / f"{name}.bbmodel", build / f"{name}.preview.json")
    print(f"models  {len(BW.ALL)} (bowling)")
    for name, fn in ICONS.ICONS.items():
        fn().save(CONTENT / "textures" / f"{name}_icon.png")
    print(f"icons   {len(ICONS.ICONS)} (bowling)")


def _stats(m):
    from stsv_assets import lod
    bb = m.to_bbmodel()
    shown = m.display["fixed"]["scale"][0]
    lo = [min(e["from"][i] for e in m.elements) for i in range(3)]
    hi = [max(e["to"][i] for e in m.elements) for i in range(3)]
    # blocks from the pivot, as an ItemDisplay (FIXED) shows it
    lo, hi = [(v - 8) * shown / 16 for v in lo], [(v - 8) * shown / 16 for v in hi]
    return {"elements": len(m.elements), "faces": lod.faces_of(bb), "seen": lod.seen_faces(bb),
            "turned": sum(1 for e in m.elements if e.get("rotation")), "glowing": sum(1 for e in m.elements if e.get("glow")),
            "angles": sorted({e["rotation"][1] for e in m.elements if e.get("rotation")}), "lo": lo, "hi": hi, "shown": shown,
            "atlas": [(t["width"], t["height"]) for t in bb["textures"]]}


def faces():
    for name, m in _built().items():
        s = _stats(m)
        print(f"{name:22s} elements {s['elements']:3d}  faces {s['faces']:4d}  seen {s['seen']:4d}  turned {s['turned']:2d} "
              f"{s['angles'] or ''}  glowing {s['glowing']}  fixed scale {s['shown']}  atlas {s['atlas']}\n"
              f"{'':22s} blocks from the pivot {[round(v, 3) for v in s['lo']]} .. {[round(v, 3) for v in s['hi']]}")


def check():
    """The validator: every model passes the modelling checks (model.validate), measures what the plugin expects, has its
    pivot where the doc says, stays in the face budget, turns boxes only by vanilla's angles and only where listed,
    and nothing glows; the icons are 16 x 16 with a see-through background."""
    bad = []
    for name, m in _built().items():
        for p in m.validate():
            bad.append(f"{name}: {p}")
        s = _stats(m)
        (want, pivot) = EXPECT[name]
        size = [s["hi"][i] - s["lo"][i] for i in range(3)]
        for i, ax in enumerate("xyz"):
            if abs(size[i] - want[i]) > 0.04:
                bad.append(f"{name}: {ax} size {size[i]:.3f} blocks, expected {want[i]}")
        if pivot == "base" and abs(s["lo"][1]) > 1e-6:
            bad.append(f"{name}: the pivot is not on its base (lowest point y {s['lo'][1]:.3f})")
        if pivot == "centre" and any(abs(s["lo"][i] + s["hi"][i]) > 1e-6 for i in range(3)):
            bad.append(f"{name}: the pivot is not its centre")
        if any(abs(s["lo"][i] + s["hi"][i]) > 1e-6 for i in (0, 2)) and name != "bowling_pinsetter":
            bad.append(f"{name}: not centred on its pivot in x / z")
        if s["seen"] > BUDGET:
            bad.append(f"{name}: {s['seen']} faces > budget {BUDGET}")
        if (s["turned"] > 0) != (name in TURNED):
            bad.append(f"{name}: turned boxes {s['turned']} (listed: {name in TURNED})")
        if any(a not in (-45, -22.5, 22.5, 45) for a in s["angles"]):
            bad.append(f"{name}: angles {s['angles']}")
        if s["glowing"]:
            bad.append(f"{name}: glows")
        for e in m.elements:
            if min(e["from"]) < -16 or max(e["to"]) > 32:
                bad.append(f"{name}: {e['name']} outside -16..32")
    for name, fn in ICONS.ICONS.items():
        im = fn()
        if im.size != (16, 16) or im.mode != "RGBA" or im.getpixel((0, 0))[3] != 0:
            bad.append(f"{name}_icon: not a 16 x 16 cut-out")
    for b in bad:
        print("FAIL   ", b)
    print(f"check   {len(BW.ALL)} models, {len(ICONS.ICONS)} icons: {'ok' if not bad else str(len(bad)) + ' problems'}")
    return not bad


# ================================================================================================
# Preview
# ================================================================================================

def _mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]


def _rot(axis, deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    if axis == "x":
        return [[1, 0, 0, 0], [0, c, -s, 0], [0, s, c, 0], [0, 0, 0, 1]]
    if axis == "y":
        return [[c, 0, s, 0], [0, 1, 0, 0], [-s, 0, c, 0], [0, 0, 0, 1]]
    return [[c, -s, 0, 0], [s, c, 0, 0], [0, 0, 1, 0], [0, 0, 0, 1]]


def _solid(rgb):
    im = Image.new("RGBA", (16, 16), (*rgb, 255))
    b = io.BytesIO()
    im.save(b, "PNG")
    return "data:image/png;base64," + base64.b64encode(b.getvalue()).decode()


class Scene:
    """Models placed in the world (px): the pivot at `at`, shown at the model's fixed scale, turned by `turns`
    ([(axis, degrees)] about the pivot, in order)."""

    def __init__(self):
        self.models = _built()
        self.data = {n: m.to_preview() for n, m in self.models.items()}
        self.textures, self.elements = {}, []

    def add(self, name, at=(0, 0, 0), turns=()):
        s = self.models[name].display["fixed"]["scale"][0]
        M = [[s, 0, 0, -8 * s], [0, s, 0, -8 * s], [0, 0, s, -8 * s], [0, 0, 0, 1]]
        for (axis, deg) in turns:
            M = _mul(_rot(axis, deg), M)
        M = _mul([[1, 0, 0, at[0]], [0, 1, 0, at[1]], [0, 0, 1, at[2]], [0, 0, 0, 1]], M)
        flat = [v for row in M for v in row]
        self.textures.update(self.data[name]["textures"])
        for e in self.data[name]["elements"]:
            e = dict(e)
            e["matrix"] = flat
            self.elements.append(e)

    def slab(self, lo, hi, rgb, name):
        """A plain floor / wall box."""
        self.textures[name] = _solid(rgb)
        self.elements.append({"from": list(lo), "to": list(hi), "glow": False, "shade": True, "rotation": None,
                              "faces": {f: {"uv": [0, 0, 16, 16], "texture": name} for f in ("north", "south", "east", "west", "up", "down")}})


SPACING = 12.8             # px between neighbouring pins in the preview's rack (0.8 block: 12 in to a 15 in pin)


def rack(sc, at):
    """Ten pins in the triangle, the head pin at `at`, the rows going back towards +z."""
    for row in range(4):
        for i in range(row + 1):
            sc.add("bowling_pin", (at[0] + (i - row / 2) * SPACING, at[1], at[2] + row * SPACING * math.sqrt(3) / 2))


def render(data, out_png, work):
    work.mkdir(parents=True, exist_ok=True)
    src = work / (out_png.stem + ".json")
    src.write_text(json.dumps(data))
    subprocess.run(["node", str(RENDER), str(src), str(out_png)], check=True, capture_output=True)
    return Image.open(out_png).convert("RGB")


def sheet(out, work):
    """bowling_models.png: the pin standing and lying, the rack of ten from the bowler's side and from above, the four
    balls, the ball return, the masking unit over a rack with the sweep down."""
    sc = Scene()
    LANE, DARK = (214, 178, 120), (58, 60, 68)
    G = 2000                                                     # the scenes stand far apart
    cells = []                                                   # (label, az, el, centre, radius, k, fov, (col, row, colspan))

    # --- A: one pin standing, one lying (as it rests: on its belly and head), one lying seen end on
    A = (0, 0, 0)
    sc.slab((A[0] - 60, -1, A[2] - 40), (A[0] + 60, 0, A[2] + 40), LANE, "lane")
    sc.add("bowling_pin", (A[0] + 20, 0, A[2]))
    tilt = math.degrees(math.atan2((BW.PIN_BELLY - 4.0) / 2, 20 / 2))
    lie = BW.PIN_BELLY / 2 - 0.9
    sc.add("bowling_pin", (A[0] + 8, lie, A[2] + 2), [("z", -90 - tilt)])
    sc.add("bowling_pin", (A[0] - 16, lie, A[2] - 12), [("x", 90 + tilt), ("y", 25)])
    sc.add("bowling_pin", (A[0] - 24, lie, A[2] + 12), [("x", -90 - tilt), ("y", -20)])
    cells += [("핀: 서 있음 · 누움 (옆)", 0, 8, (A[0], 7, A[2]), 27, 3.4, 24, (0, 0, 1)),
              ("핀: 위에서 (누워 미끄러질 때)", 0, 68, (A[0], 3, A[2]), 27, 3.4, 24, (1, 0, 1)),
              ("핀 가까이 (3/4)", -32, 20, (A[0] + 20, 8, A[2]), 12.5, 3.4, 24, (2, 0, 1))]

    # --- B: the rack of ten on the lane, the masking unit over it, the sweep down behind the head pin's row
    Bz = G
    sc.slab((-48, -1, Bz - 120), (48, 0, Bz + 56), LANE, "lane")
    sc.slab((-56, -1, Bz - 120), (-48, 3, Bz + 56), DARK, "dark")
    sc.slab((48, -1, Bz - 120), (56, 3, Bz + 56), DARK, "dark")
    rack(sc, (0, 0, Bz))
    sc.add("bowling_pinsetter", (0, 24, Bz - 14))
    cells += [("핀 10개 삼각형: 볼러 쪽에서 (마스킹 유닛 아래)", 0, 9, (0, 20, Bz + 10), 50, 3.0, 24, (0, 1, 2)),
              ("위에서", 0, 82, (0, 0, Bz + 13), 33, 3.4, 24, (2, 1, 1))]

    # --- C: the four balls, the holes towards the camera, and from the other side
    C = (G, 0, 0)
    sc.slab((C[0] - 40, -1, C[2] - 30), (C[0] + 40, 0, C[2] + 30), LANE, "lane")
    r = 0.42 * 16
    for i, c in enumerate(BW.BALLS):
        sc.add(f"bowling_ball_{c}", (C[0] + (i - 1.5) * 17, r, C[2]))
    C2 = (G, 0, G)
    sc.slab((C2[0] - 40, -1, C2[2] - 30), (C2[0] + 40, 0, C2[2] + 30), LANE, "lane")
    for i, c in enumerate(BW.BALLS):
        sc.add(f"bowling_ball_{c}", (C2[0] + (i - 1.5) * 17, r, C2[2]), [("x", 70 + 40 * i), ("y", 25 * i)])
    sc.add("bowling_pin", (C2[0] + 44, 0, C2[2]))
    cells += [("공 4색 (지름 0.84): 손가락 구멍 쪽", 0, 24, (C[0], 6, C[2]), 26, 3.2, 24, (0, 2, 2)),
              ("구르는 중 (돌린 모습) · 핀과 크기 비교", 155, 16, (C2[0] + 8, 7, C2[2]), 40, 3.2, 24, (2, 2, 1))]

    # --- D: the ball return
    D = (2 * G, 0, 0)
    sc.slab((D[0] - 50, -1, D[2] - 60), (D[0] + 50, 0, D[2] + 60), LANE, "lane")
    sc.add("bowling_ball_return", D)
    sc.add("bowling_ball_red", (D[0] + 22, r, D[2] + 20))
    sc.add("bowling_pin", (D[0] + 22, 0, D[2] - 4))
    cells += [("볼 리턴 (2.6 × 0.9 × 1.06) · 공 · 핀과 크기 비교", 122, 22, (D[0] + 6, 8, D[2]), 31, 3.0, 24, (0, 3, 2)),
              ("볼 리턴: 후드 쪽", -55, 32, (D[0], 8, D[2]), 30, 3.2, 24, (2, 3, 1))]

    # --- E: the masking unit and the sweep alone
    E = (2 * G, 0, G)
    sc.add("bowling_pinsetter", (E[0], 0, E[2]))
    sc.add("bowling_sweep", (E[0], 0, E[2] - 44))
    cells += [("마스킹 유닛 bowling_pinsetter (5 × 1.5 × 1) · 스위프 bowling_sweep (5 × 0.375, 팔 0.75)", -22, 20, (E[0], 8, E[2] - 14), 62, 2.9, 24, (0, 4, 3))]

    cw, ch = 560, 400
    views = [{"x": col * cw, "y": row * ch, "w": cw * span, "h": ch, "az": az, "el": el, "k": k, "radius": rad, "fov": fov,
              "far": 900, "center": list(c)} for (_, az, el, c, rad, k, fov, (col, row, span)) in cells]
    rows = max(c[7][1] for c in cells) + 1
    im = render({"textures": sc.textures, "elements": sc.elements, "grid": False, "size": [3 * cw, rows * ch], "views": views},
                Path(out), work)
    d = ImageDraw.Draw(im)
    font = ImageFont.truetype(FONT, 20)
    for cell in cells:
        col, row, _ = cell[7]
        d.text((col * cw + 12, row * ch + 8), cell[0], font=font, fill=(240, 236, 226))
    im.save(out, optimize=True)
    print(f"sheet   {out}")


def icon_sheet(out):
    """The four icons at 8x and at their real size (x2) on the inventory slot's grey and on the hotbar's dark."""
    names = list(ICONS.ICONS)
    cell = 170
    im = Image.new("RGB", (cell * len(names) + 10, 60 + 128 + 60), (27, 29, 34))
    d = ImageDraw.Draw(im)
    font = ImageFont.truetype(FONT, 14)
    d.text((12, 12), "볼링 아이콘 4 (16px: 8배 · 실제 2배, 인벤토리 칸 · 핫바)", font=ImageFont.truetype(FONT, 18), fill=(236, 232, 222))
    for k, n in enumerate(names):
        x, y = k * cell + 10, 50
        icon = ICONS.ICONS[n]()
        bg = Image.new("RGBA", (128, 128), (139, 139, 139, 255))
        bg.alpha_composite(icon.resize((128, 128), Image.NEAREST))
        im.paste(bg.convert("RGB"), (x, y))
        for j, grey in enumerate(((139, 139, 139), (40, 40, 44))):
            slot = Image.new("RGBA", (36, 36), (*grey, 255))
            slot.alpha_composite(icon.resize((32, 32), Image.NEAREST), (2, 2))
            im.paste(slot.convert("RGB"), (x + 52 + j * 40, y + 134))
        d.text((x, y + 134), KO.get(n, n)[:6], font=font, fill=(230, 230, 230))
        d.text((x, y + 172), f"{n}_icon", font=ImageFont.truetype(FONT, 11), fill=(170, 170, 170))
    im.save(out)
    print(f"sheet   {out}")


def preview(outdir):
    outdir = Path(outdir)
    outdir.mkdir(parents=True, exist_ok=True)
    sheet(outdir / "bowling_models.png", HERE / "build" / "bowlingwork")
    icon_sheet(outdir / "bowling_icons.png")


if __name__ == "__main__":
    args = sys.argv[1:]
    if args[:1] == ["--faces"]:
        faces()
    elif args[:1] == ["--check"]:
        sys.exit(0 if check() else 1)
    elif args[:1] == ["--icons"]:
        icon_sheet(Path(args[1]))
    elif args[:1] == ["--preview-only"]:
        preview(args[1])
    else:
        write(HERE / "build")
        if args[:1] == ["--preview"]:
            preview(args[1])
