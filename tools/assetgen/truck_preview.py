"""
Preview sheet of the five 대형 카고 트럭 (economy items/factory.yml cargo_truck*, models/factory_vehicles.py; needs: cd render
&& npm install, or a global playwright):

    python3 truck_preview.py [out.png] [stage]     # stage: the load drawn on the bed (0 .. 4, default 2)

Each truck as the plugin shows it (vehicle_preview's helpers): body at body-scale 4, its wheels, its load, the two
seated players, a standing player for scale; four views a row.
"""

import sys
import types
from pathlib import Path

import yaml
from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).parent
sys.path.insert(0, str(HERE))
import vehicle_preview as VP              # noqa: E402
from models import vehicles as V          # noqa: E402
from models import vehicles_road as R     # noqa: E402
from models import factory_vehicles as F  # noqa: E402
from models import vehicles_buses as B    # noqa: E402

REPO = HERE.parent.parent
ITEMS = REPO / "economy/content/economy/items/factory.yml"
ORDER = list(F.STYLES)


def items():
    return yaml.safe_load(ITEMS.read_text())


VP.items = items
class _All(dict):
    def __getitem__(self, k):
        return super().__getitem__(k.split("/")[-1] if "/" in k else k)


VP.V = types.SimpleNamespace(ALL=_All({**V.ALL, **R.ALL, **B.ALL, **F.ALL}))

_part = VP.part


def _scaled_part(name, at, ox, rot=None, pivot=None):
    """A load stage is shown at 4 (its model's own fixed transform): grown about its attachment point."""
    t, e = _part(name, at, ox, rot, pivot)
    if "cargo_truck_load" not in name:
        return t, e
    ax, ay, az = at[0] * 16 + ox[0], at[1] * 16, -at[2] * 16 + ox[2]
    return t, VP._xf(e, lambda p: [(p[0] - ax) * 4 + ax, (p[1] - ay) * 4 + ay, (p[2] - az) * 4 + az])


VP.part = _scaled_part

VIEWS = [("앞 왼쪽", -38, 18, 1.0), ("뒤 오른쪽", 142, 22, 1.0), ("옆", -90, 4, 1.05), ("뒤 위", 160, 48, 1.0)]


def main(out, stage):
    ko = {k: v["name"].split("· ")[-1] if "· " in v["name"] else "흰색 캡오버" for k, v in items().items()}
    player, _ = VP._ref_models()
    textures = {**player["textures"], "ref_rider": VP._solid((222, 152, 60)), "ref_passenger": VP._solid((120, 160, 120))}
    elements, views, labels = [], [], []
    cw, ch, head = 480, 300, 30
    for r, vid in enumerate(ORDER):
        ox = (r * 2400, 0, 0)
        t, e, spec = VP.vehicle(vid, ox, cargo=stage or None, steer=15)
        textures.update(t)
        elements += e
        L, W, H = spec["size"]
        elements += VP._xf(player["elements"], lambda p: [p[0] + ox[0] - W * 8 - 14, p[1], p[2] + ox[2] + 10])
        for c, (label, az, el, kk) in enumerate(VIEWS):
            views.append({"x": c * cw, "y": r * ch, "w": cw, "h": ch, "az": az, "el": el, "k": 2.9 * kk,
                          "radius": L * 8 * 1.05, "fov": 26, "far": 8000, "center": [ox[0], H * 7, 0]})
            labels.append((c * cw, r * (ch + head), cw, f"{ko[vid]} · {label}" if c == 0 else label))
    data = {"textures": textures, "elements": elements, "grid": False, "size": [cw * 4, len(ORDER) * ch], "views": views}
    im = VP.render(data, "trucks")
    font = ImageFont.truetype(VP.FONT, 18)
    sheet = Image.new("RGB", (cw * 4, len(ORDER) * (ch + head)), (27, 29, 34))
    d = ImageDraw.Draw(sheet)
    for r in range(len(ORDER)):
        for c in range(4):
            x, y = c * cw, r * ch
            sheet.paste(im.crop((x, y, x + cw, y + ch)), (x, r * (ch + head) + head))
    for (x, y, w, text) in labels:
        d.rectangle((x, y, x + w - 2, y + head - 2), fill=(40, 43, 52))
        d.text((x + 8, y + 4), text, font=font, fill=(245, 242, 232))
    sheet.save(out, optimize=True)
    print(f"sheet {out}")


def fronts(out):
    """The five faces close up: straight on, and from the front left."""
    player, _ = VP._ref_models()
    textures, elements, views, labels = {}, [], [], []
    cw, ch = 480, 360
    for r, vid in enumerate(ORDER):
        ox = (r * 2400, 0, 0)
        t, e, spec = VP.vehicle(vid, ox, cargo=None, riders=False, steer=0)
        textures.update(t)
        elements += e
        L, W, H = spec["size"]
        for c, (az, el) in enumerate(((0, 6), (-35, 14))):
            views.append({"x": r * cw, "y": c * ch, "w": cw, "h": ch, "az": az, "el": el, "k": 2.9, "radius": 52,
                          "fov": 26, "far": 8000, "center": [ox[0], 28, -L * 8 + 20]})
    im = VP.render({"textures": textures, "elements": elements, "grid": False, "size": [cw * 5, ch * 2], "views": views}, "fronts")
    im.save(out)
    print(f"fronts {out}")


if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "--front":
        fronts(Path(sys.argv[2]))
        sys.exit()
    main(Path(sys.argv[1]) if len(sys.argv) > 1 else REPO / "docs/previews/cargo_trucks.png", int(sys.argv[2]) if len(sys.argv) > 2 else 2)
