"""
굴착 차량 (models/vehicles_drill.py): writes only its two models (drill_rig, drill_rig_cone) and its four inventory icons
(vehicle_icons_drill.py) into the core pack, and renders the preview sheets.

    python3 drill_assets.py                       # content/stsv/models/<id>.bbmodel + textures/<icon>.png
    python3 drill_assets.py --preview <dir>       # + the sheets <dir>/drill_rig.png, <dir>/drill_icons.png
                                                  #   (needs: cd render && npm install)
    python3 drill_assets.py --preview-only <dir>  # the sheets only (nothing written to the pack)
    python3 drill_assets.py --faces               # the models' elements and faces (about what the pack sends)

The full build (build.py) includes them too. The numbers the plugin needs: docs/admin/drill_models.md.
"""

import copy
import json
import subprocess
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from models import vehicles_drill as D        # noqa: E402
import vehicle_icons_drill as ICONS            # noqa: E402

REPO = HERE.parent.parent
CONTENT = REPO / "content" / "stsv"
RENDER = HERE / "render" / "render.mjs"
FONT = "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc"

KO = {"drill_rig": "굴착 차량", "drill_part_filter": "선별기", "drill_part_press": "압축기", "drill_part_furnace": "용광로"}


def write(build):
    build.mkdir(parents=True, exist_ok=True)
    for name, fn in D.ALL.items():
        fn().write(CONTENT / "models" / f"{name}.bbmodel", build / f"{name}.preview.json")
    print(f"models  {len(D.ALL)} (drill)")
    for name, fn in ICONS.ICONS.items():
        fn().save(CONTENT / "textures" / f"{name}_icon.png")
    print(f"icons   {len(ICONS.ICONS)} (drill)")


def faces():
    from stsv_assets import lod
    for name, fn in D.ALL.items():
        m = fn()
        bb = m.to_bbmodel()
        rot = sum(1 for e in m.elements if e.get("rotation"))
        glow = sum(1 for e in m.elements if e.get("glow"))
        lo = [min(e["from"][i] for e in m.elements) for i in range(3)]
        hi = [max(e["to"][i] for e in m.elements) for i in range(3)]
        print(f"{name:16s} elements {len(m.elements):4d}  faces {lod.faces_of(bb):5d}  seen {lod.seen_faces(bb):5d}  "
              f"rotated {rot}  glowing {glow}  model box {[round(v, 2) for v in lo]} .. {[round(v, 2) for v in hi]}")


# ================================================================================================
# Preview
# ================================================================================================

def _xf(els, fn, post=None):
    out = []
    for e in els:
        e = copy.deepcopy(e)
        a, b = fn(e["from"]), fn(e["to"])
        e["from"], e["to"] = [min(a[i], b[i]) for i in range(3)], [max(a[i], b[i]) for i in range(3)]
        if e.get("rotation"):
            e["rotation"][2] = fn(e["rotation"][2])
        if post:
            e["post"] = copy.deepcopy(post) + e.get("post", [])
        out.append(e)
    return out


_PREVIEW = {}


def _preview(name):
    if name not in _PREVIEW:
        _PREVIEW[name] = D.ALL[name]().to_preview()
    return _PREVIEW[name]


def rig(ox=(0, 0, 0), spin=0.0, driver=True):
    """The body at its real size with the cone on its mount (turned `spin` degrees) and the driver in the seat."""
    d = _preview("drill_rig")
    s = D.SCALE
    tex = dict(d["textures"])
    els = _xf(d["elements"], lambda p: [(p[0] - 8) * s + ox[0], (p[1] - 8) * s + ox[1], (p[2] - 8) * s + ox[2]])
    c = _preview("drill_rig_cone")
    at = [D.CONE_AT[i] + ox[i] for i in range(3)]
    tex.update(c["textures"])
    els += _xf(c["elements"], lambda p: [p[0] - 8 + at[0], p[1] - 8 + at[1], p[2] - 8 + at[2]], [["z", spin, at]] if spin else None)
    if driver:
        from vehicle_preview import sitting, _solid
        tex["ref_rider"] = _solid((222, 152, 60))
        els += sitting([D.SEAT[0] / 16, D.SEAT[1] / 16, -D.SEAT[2] / 16], ox, "ref_rider")
    return tex, els


def render(data, out_png, work):
    work.mkdir(parents=True, exist_ok=True)
    src = work / (out_png.stem + ".json")
    src.write_text(json.dumps(data))
    subprocess.run(["node", str(RENDER), str(src), str(out_png)], check=True, capture_output=True)
    return Image.open(out_png).convert("RGB")


def sheet(out, work, spin=22.5, size=(800, 560)):
    """drill_rig.png: the rig from its front left, its left side, its rear right, close on the cone and the cab, from
    above, and what the driver sees (a second rig without its driver, the camera at the driver's eyes); a standing
    player (1.8 blocks) beside it."""
    from furniture_preview import _ref_models
    player, _ = _ref_models()
    tex, els = rig(spin=spin)
    tex.update(player["textures"])
    els += _xf(player["elements"], lambda p: [p[0] - 38, p[1], p[2] + 52])
    far = (4000, 0, 4000)
    t, e = rig(far, spin=spin, driver=False)
    tex.update(t)
    els += e
    cw, ch = size
    mid = (0, 20, -8)
    eye = (D.SEAT[0], D.SEAT[1] + 16.5, D.SEAT[2] - 1)         # a seated player's eyes
    cells = [("앞 왼쪽 3/4", -35, 16, mid, 62, 3.5, 24), ("옆 (왼쪽)", -90, 3, mid, 62, 3.5, 24),
             ("뒤 오른쪽 3/4", 145, 22, mid, 62, 3.5, 24), ("드릴 · 운전석 가까이", -24, 20, (0, 24, -30), 34, 3.6, 24),
             ("앞 오른쪽 위", 40, 42, mid, 62, 3.5, 24),
             ("운전석 시야 (1인칭, 시야각 70)", 180, 0, (far[0] + eye[0], eye[1], far[2] + eye[2] - 100), 100, 1.0, 70)]
    views = [{"x": (i % 2) * cw, "y": (i // 2) * ch, "w": cw, "h": ch, "az": az, "el": el, "k": k, "radius": r, "fov": fov,
              "far": 9000, "center": list(c)} for i, (_, az, el, c, r, k, fov) in enumerate(cells)]
    rows = (len(cells) + 1) // 2
    im = render({"textures": tex, "elements": els, "grid": False, "size": [2 * cw, rows * ch], "views": views}, Path(out), work)
    d = ImageDraw.Draw(im)
    font = ImageFont.truetype(FONT, 22)
    for i, cell in enumerate(cells):
        d.text(((i % 2) * cw + 12, (i // 2) * ch + 10), ("굴착 차량 · " if i == 0 else "") + cell[0], font=font, fill=(240, 236, 226))
    im.save(out, optimize=True)
    print(f"sheet   {out}")


def icon_sheet(out):
    """The four icons at 8x and at their real size (x2) on the inventory slot's grey."""
    names = list(ICONS.ICONS)
    cell = 150
    im = Image.new("RGB", (cell * len(names) + 10, 60 + cell + 40), (27, 29, 34))
    d = ImageDraw.Draw(im)
    font = ImageFont.truetype(FONT, 14)
    d.text((12, 12), "굴착 차량 아이콘 4 (16px: 8배 · 실제 2배)", font=ImageFont.truetype(FONT, 18), fill=(236, 232, 222))
    for k, n in enumerate(names):
        x, y = k * cell + 10, 50
        icon = ICONS.ICONS[n]()
        bg = Image.new("RGBA", (128, 128), (139, 139, 139, 255))
        bg.alpha_composite(icon.resize((128, 128), Image.NEAREST))
        im.paste(bg.convert("RGB"), (x, y))
        slot = Image.new("RGBA", (36, 36), (139, 139, 139, 255))
        slot.alpha_composite(icon.resize((32, 32), Image.NEAREST), (2, 2))
        im.paste(slot.convert("RGB"), (x + 92, y + 132))
        d.text((x, y + 134), KO.get(n, n), font=font, fill=(230, 230, 230))
    im.save(out)
    print(f"sheet   {out}")


def preview(outdir):
    outdir = Path(outdir)
    sheet(outdir / "drill_rig.png", HERE / "build" / "drillwork")
    icon_sheet(outdir / "drill_icons.png")


if __name__ == "__main__":
    args = sys.argv[1:]
    if args[:1] == ["--faces"]:
        faces()
    elif args[:1] == ["--icons"]:
        icon_sheet(Path(args[1]))
    elif args[:1] == ["--preview-only"]:
        preview(args[1])
    else:
        write(HERE / "build")
        if args[:1] == ["--preview"]:
            preview(args[1])
