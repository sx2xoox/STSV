"""
5세대 대형 트럭 (models/vehicles_truck5.py): writes only these models (the heads with their cabs, the trailers with their
parts, the wheels, the beacon, the heads in every tuning shop paint) and their inventory icons (vehicle_icons_truck5.py)
into the core pack, and renders preview sheets.

    python3 truck5_assets.py                       # content/stsv/models/<id>.bbmodel + textures/<icon>.png
    python3 truck5_assets.py --preview <dir>       # + preview sheets <dir>/truck5_*.png (needs: cd render && npm install)
    python3 truck5_assets.py --preview-only <dir>  # the sheets only (nothing written to the pack)
    python3 truck5_assets.py --faces               # every model's faces (about what the pack sends: lod.seen_faces)

The full build (build.py) includes them too. The numbers the plugin needs (wheels, fifth wheel, kingpin, parts):
docs/admin/truck5_models.md.
"""

import copy
import json
import math
import subprocess
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from models import vehicles_truck5 as T5      # noqa: E402
from models import vehicle_paints as VPaint    # noqa: E402
import vehicle_icons_truck5 as ICONS           # noqa: E402

REPO = HERE.parent.parent
CONTENT = REPO / "content" / "stsv"
RENDER = HERE / "render" / "render.mjs"
FONT = "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc"

KO = {"hangang": "한강모터스", "baekdu": "백두중공업", "eunha": "은하트럭", "taeyang": "태양자동차", "baram": "바람기계",
      "cargo_flat": "일반 카고 · 평판+방수포", "cargo_container": "일반 카고 · 컨테이너", "cold_box": "냉장 · 냉동 박스",
      "cold_wing": "냉장 · 윙바디", "vault_armor": "금고 · 장갑 박스", "vault_cash": "금고 · 현금 수송",
      "tank_round": "위험물 · 원통 탱크", "tank_iso": "위험물 · ISO 탱크"}


def models():
    """{name: model} of everything this writes: the truck5 models and the heads' paints."""
    out = {n: fn for n, fn in T5.ALL.items()}
    out.update({n: fn for n, fn in VPaint.ALL.items() if n.startswith("truck5_")})
    return out


def write(build):
    build.mkdir(parents=True, exist_ok=True)
    for name, fn in models().items():
        m = fn()
        m.write(CONTENT / "models" / f"{name}.bbmodel", build / f"{name}.preview.json")
    print(f"models  {len(models())} (truck5)")
    for name, fn in ICONS.ICONS.items():
        fn().save(CONTENT / "textures" / f"{name}_icon.png")
    print(f"icons   {len(ICONS.ICONS)} (truck5)")


def faces():
    sys.path.insert(0, str(HERE))
    from stsv_assets import lod
    for name, fn in T5.ALL.items():
        m = fn()
        bb = m.to_bbmodel()
        print(f"{name:36s} elements {len(m.elements):4d}  faces {lod.faces_of(bb):5d}  seen {lod.seen_faces(bb):5d}")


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
        _PREVIEW[name] = T5.ALL[name]().to_preview()
    return _PREVIEW[name]


def body(name, ox, post=None):
    d = _preview(name)
    s = T5.SCALE
    return d["textures"], _xf(d["elements"], lambda p: [(p[0] - 8) * s + ox[0], (p[1] - 8) * s + ox[1], (p[2] - 8) * s + ox[2]], post)


def part(name, at, ox, rot=None, post=None):
    """An unscaled part (a wheel, the beacon), its (8, 8, 8) at drawn `at` (relative to ox)."""
    d = _preview(name)
    ax, ay, az = at[0] + ox[0], at[1] + ox[1], at[2] + ox[2]
    els = _xf(d["elements"], lambda p: [p[0] - 8 + ax, p[1] - 8 + ay, p[2] - 8 + az])
    if rot:
        for e in els:
            e["post"] = [[rot[0], rot[1], [ax, ay, az]]] + e.get("post", [])
    if post:
        for e in els:
            e["post"] = e.get("post", []) + copy.deepcopy(post)
    return d["textures"], els


def head(brand, ox, steer=0):
    B = T5.HEAD[brand]
    tex, els = {}, []
    for n in (f"truck5_{brand}", f"truck5_{brand}_cab"):
        t, e = body(n, ox)
        tex.update(t)
        els += e
    wheels = [("wheel_truck5", (s * T5.FW_X, T5.WR, B["fa"]), True) for s in (-1, 1)]
    wheels += [("wheel_truck5_dual", (s * T5.RW_X, T5.WR, a), False) for a in B["ra"] for s in (-1, 1)]
    for w, at, st in wheels:
        t, e = part(w, at, ox, ("y", steer) if st and steer else None)
        tex.update(t)
        els += e
    return tex, els


def trailer(kind, ox, yaw=0, pivot=None, open_wing=0, tilt=0):
    """A trailer with its wheels and parts at offset ox (its origin); yaw about `pivot` (the kingpin, drawn)."""
    post = [["y", yaw, list(pivot)]] if yaw else None
    tex, els = {}, []
    t, e = body(f"truck5_box_{kind}", ox, post)
    tex.update(t)
    els += e
    for p in T5._TPARTS.get(kind, ()):
        name = f"truck5_box_{kind}_{p}"
        pp = None
        if p.startswith("wing") and open_wing:
            s = -1 if p == "wing_l" else 1
            pp = [["z", s * open_wing, [ox[0], ox[1] + T5.WING_Y, ox[2]]]]
        if p == "tank" and tilt:
            T = T5.TANK_ROUND if kind == "tank_round" else T5.TANK_ISO
            pp = [["x", tilt, [ox[0], ox[1] + T["cy"], ox[2] + (T["z0"] + T["z1"]) / 2]]]
        t, e = body(name, ox, (pp or []) + (post or []) or None)
        tex.update(t)
        els += e
    for a in T5.T_AXLES:
        for s in (-1, 1):
            t, e = part("wheel_truck5_dual", (s * T5.RW_X, T5.WR, a), ox, post=post)
            tex.update(t)
            els += e
    for at in BEACONS.get(kind, ()):
        t, e = part("truck5_beacon", at, ox, post=post)
        tex.update(t)
        els += e
    return tex, els


# where the beacons stand (drawn, trailer origin)
BEACONS = {"vault_armor": [(0, T5.DECK1 + 40 + 1, -T5.TRL + 6 + 7)],
           "vault_cash": [(-13, T5.DECK1 + 36 + 2, -T5.TRL + 30 + 6), (13, T5.DECK1 + 36 + 2, -T5.TRL + 30 + 6)]}


def combo(brand, kind, ox, angle=0):
    """A head with a trailer coupled: the trailer's kingpin on the head's fifth wheel, bent by `angle`."""
    B = T5.HEAD[brand]
    tex, els = head(brand, ox)
    toz = B["fw"] - T5.KINGPIN_Z
    kp = (ox[0], ox[1] + T5.FIFTH_Y, ox[2] + B["fw"])
    t, e = trailer(kind, (ox[0], ox[1], ox[2] + toz), yaw=angle, pivot=kp)
    tex.update(t)
    els += e
    return tex, els


def render(data, out_png, work):
    work.mkdir(parents=True, exist_ok=True)
    src = work / (out_png.stem + ".json")
    src.write_text(json.dumps(data))
    subprocess.run(["node", str(RENDER), str(src), str(out_png)], check=True, capture_output=True)
    return Image.open(out_png).convert("RGB")


def _ref():
    from furniture_preview import _ref_models
    return _ref_models()


VIEWS = [("옆 (왼쪽)", -90, 3), ("앞 왼쪽 3/4", -35, 18), ("뒤 오른쪽 3/4", 145, 22), ("위", -20, 70)]


def sheet(rows, out, work, title, cw=420, ch=300, k=1.0, radius=None):
    """rows: [(label, tex, els, (cx, cy, cz), radius)] -> one sheet, each row in VIEWS."""
    player, block = _ref()
    tex = {**player["textures"], **block["textures"]}
    els, views, labels = [], [], []
    for r, (label, t, e, c, rad) in enumerate(rows):
        tex.update(t)
        els += e
        # a standing player beside each for scale
        els += _xf(player["elements"], lambda p, c=c, rad=rad: [p[0] + c[0] - 36, p[1], p[2] + c[2] + rad * 0.55])
        for col, (vl, az, el) in enumerate(VIEWS):
            views.append({"x": col * cw, "y": r * ch, "w": cw, "h": ch, "az": az, "el": el, "k": 3.3 * k,
                          "radius": rad, "fov": 24, "far": 9000, "center": list(c)})
            labels.append((col * cw, r, f"{label} · {vl}" if col == 0 else vl))
    W = cw * len(VIEWS)
    im = render({"textures": tex, "elements": els, "grid": False, "size": [W, len(rows) * ch], "views": views}, out, work)
    head_h, top = 28, 44
    out_im = Image.new("RGB", (W, top + len(rows) * (ch + head_h)), (27, 29, 34))
    d = ImageDraw.Draw(out_im)
    font = ImageFont.truetype(FONT, 20)
    small = ImageFont.truetype(FONT, 15)
    d.text((12, 10), title, font=font, fill=(236, 232, 222))
    for r in range(len(rows)):
        y = top + r * (ch + head_h)
        out_im.paste(im.crop((0, r * ch, W, (r + 1) * ch)), (0, y + head_h))
    for (x, r, text) in labels:
        y = top + r * (ch + head_h)
        d.rectangle((x, y, x + cw - 2, y + head_h - 2), fill=(40, 43, 52))
        d.text((x + 8, y + 5), text, font=small, fill=(245, 242, 232))
    out_im.save(out, optimize=True)
    print(f"sheet   {out}")


def preview(outdir):
    outdir = Path(outdir)
    work = outdir / "t5work"
    # heads alone
    rows = []
    for i, b in enumerate(T5.BRANDS):
        ox = (i * 2000, 0, i * 2000)
        t, e = head(b, ox, steer=0)
        rows.append((KO[b], t, e, (ox[0], 28, ox[2]), 62))
    sheet(rows, outdir / "truck5_heads.png", work, "5세대 트럭 헤드 5종 (바퀴 · 오륜 · 캡 따로) · 사람 1.8칸")
    # trailers alone (two sheets of four)
    for n, kinds in enumerate((T5.TRAILERS[:4], T5.TRAILERS[4:])):
        rows = []
        for i, kind in enumerate(kinds):
            ox = (i * 3000, 0, i * 3000)
            t, e = trailer(kind, ox)
            rows.append((KO[kind], t, e, (ox[0], 34, ox[2]), 98))
        sheet(rows, outdir / f"truck5_trailers_{n + 1}.png", work, "5세대 트레일러 (같은 틀: 킹핀 · 받침 다리 · 3축)")
    # combos coupled
    rows = []
    for i, (b, kind, ang) in enumerate((("hangang", "cold_box", 0), ("baekdu", "vault_armor", 0), ("taeyang", "tank_round", 0),
                                        ("eunha", "cold_wing", 0), ("baram", "cargo_container", 0))):
        ox = (i * 4000, 0, i * 4000)
        t, e = combo(b, kind, ox, ang)
        fwz = T5.HEAD[b]["fw"]
        cz = (T5.HEAD[b]["front"] + fwz - T5.KINGPIN_Z + T5.TRL) / 2
        rows.append((f"{KO[b]} + {KO[kind]}", t, e, (ox[0], 34, ox[2] + cz), 132))
    sheet(rows, outdir / "truck5_combos.png", work, "헤드 + 트레일러 연결 (킹핀이 오륜 위)", cw=480, ch=300)
    # details: a bent combo, the wing body open, the tank tilted, the coupling close up
    rows = []
    t, e = combo("baram", "cargo_flat", (0, 0, 0), 30)
    rows.append(("바람기계 + 평판, 30° 꺾임", t, e, (0, 30, 60), 130))
    t, e = trailer("cold_wing", (4000, 0, 4000), open_wing=67.5)
    rows.append(("윙바디 날개 열림 (67.5°)", t, e, (4000, 40, 4000), 98))
    t, e = combo("eunha", "tank_iso", (8000, 0, 8000), -20)
    rows.append(("은하트럭 + ISO 탱크, -20° 꺾임", t, e, (8000, 30, 8060), 130))
    sheet(rows, outdir / "truck5_details.png", work, "꺾임 · 움직이는 부분", cw=480, ch=300)
    closeups(outdir / "truck5_heads_close.png", work)
    icon_sheet(outdir / "truck5_icons.png")


def icon_sheet(out):
    """The 13 icons at 8x and at their real size (x2) on the inventory slot's grey."""
    names = list(ICONS.ICONS)
    cell = 150
    im = Image.new("RGB", (cell * 7, 60 + 2 * (cell + 40)), (27, 29, 34))
    d = ImageDraw.Draw(im)
    font = ImageFont.truetype(FONT, 14)
    d.text((12, 12), "인벤토리 아이콘 13 (16px: 8배 · 실제 2배)", font=ImageFont.truetype(FONT, 18), fill=(236, 232, 222))
    for k, n in enumerate(names):
        x, y = (k % 7) * cell + 10, 50 + (k // 7) * (cell + 40)
        icon = ICONS.ICONS[n]()
        bg = Image.new("RGBA", (128, 128), (139, 139, 139, 255))
        bg.alpha_composite(icon.resize((128, 128), Image.NEAREST))
        im.paste(bg.convert("RGB"), (x, y))
        slot = Image.new("RGBA", (36, 36), (139, 139, 139, 255))
        slot.alpha_composite(icon.resize((32, 32), Image.NEAREST), (2, 2))
        im.paste(slot.convert("RGB"), (x + 92, y + 132))
        d.text((x, y + 134), n.replace("truck5_", "").replace("cargo_kit_", "kit "), font=font, fill=(230, 230, 230))
    im.save(out)
    print(f"sheet   {out}")


def closeups(out, work):
    """Each head large from its 3/4 front (left), with a player for scale: one sheet."""
    player, _ = _ref()
    tex = dict(player["textures"])
    els, views = [], []
    cw, ch = 800, 560
    for i, b in enumerate(T5.BRANDS):
        ox = (i * 2000, 0, i * 2000)
        t, e = head(b, ox, steer=12)
        tex.update(t)
        els += e
        els += _xf(player["elements"], lambda p, ox=ox: [p[0] + ox[0] - 40, p[1], p[2] + ox[2] + 30])
        views.append({"x": (i % 2) * cw, "y": (i // 2) * ch, "w": cw, "h": ch, "az": -32, "el": 14, "k": 3.7, "radius": 60,
                      "fov": 24, "far": 9000, "center": [ox[0] - 2, 32, ox[2] - 6]})
    # the sixth cell: the 태양 from its rear right (the stacks, the chassis, the fifth wheel)
    views.append({"x": cw, "y": 2 * ch, "w": cw, "h": ch, "az": 140, "el": 22, "k": 3.7, "radius": 60, "fov": 24, "far": 9000,
                  "center": [3 * 2000, 28, 3 * 2000 + 10]})
    im = render({"textures": tex, "elements": els, "grid": False, "size": [2 * cw, 3 * ch], "views": views}, out, work)
    d = ImageDraw.Draw(im)
    font = ImageFont.truetype(FONT, 22)
    for i, b in enumerate(T5.BRANDS):
        d.text(((i % 2) * cw + 12, (i // 2) * ch + 10), KO[b] + " · 앞 왼쪽 3/4", font=font, fill=(240, 236, 226))
    d.text((cw + 12, 2 * ch + 10), "태양자동차 · 뒤 오른쪽 3/4", font=font, fill=(240, 236, 226))
    im.save(out)
    print(f"sheet   {out}")


def close(name, out, work, kind="head", views=None):
    """One head or trailer large from four sides (for working on a model)."""
    if kind == "head":
        t, e = head(name, (0, 0, 0), steer=0)
        c, r = (0, 30, 0), 60
    elif kind == "trailer":
        t, e = trailer(name, (0, 0, 0))
        c, r = (0, 34, 0), 96
    else:
        b, kd = name
        t, e = combo(b, kd, (0, 0, 0), 0)
        c, r = (0, 34, 60), 130
    views = views or [(-35, 16), (145, 20), (-90, 2), (30, 40)]
    vs = [{"x": (i % 2) * 800, "y": (i // 2) * 500, "w": 800, "h": 500, "az": az, "el": el, "k": 4.2, "radius": r, "fov": 24,
           "far": 9000, "center": list(c)} for i, (az, el) in enumerate(views)]
    render({"textures": t, "elements": e, "grid": False, "size": [1600, 1000], "views": vs}, Path(out), work)
    print(f"close   {out}")


if __name__ == "__main__":
    args = sys.argv[1:]
    if args[:1] == ["--faces"]:
        faces()
    elif args[:1] == ["--close"]:
        what = args[1]
        out = Path(args[2])
        if "+" in what:
            close(tuple(what.split("+")), out, out.parent / "t5work", "combo")
        else:
            close(what, out, out.parent / "t5work", "head" if what in T5.BRANDS else "trailer")
    elif args[:1] == ["--closeups"]:
        closeups(Path(args[1]), Path(args[1]).parent / "t5work")
    elif args[:1] == ["--icons"]:
        icon_sheet(Path(args[1]))
    elif args[:1] == ["--preview-only"]:
        preview(args[1])
    else:
        write(HERE / "build")
        if args[:1] == ["--preview"]:
            preview(args[1])
