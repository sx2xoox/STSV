"""
Art review sheet (EM 2026-12-16): one model as
    A  the old model
    B  the same form with the new texture (bake.LIGHT off: no contact shadow, no key)
    C  B with the new light (bake.LIGHT as it ships)
each in game light (a furniture display's entity light, render.mjs "lighting": "entity") and as texture only ("flat").

    python3 tools/assetgen/art_review.py <model> <old.preview.json> <out.png> [--title 이름]

The new model comes from models/mythic.py or models/hand_gear.py ALL (sources()). The old one is a preview JSON
saved before the change (tools/assetgen/build/eco_<model>.preview.json from an earlier bake).
"""

import json
import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).parent
sys.path.insert(0, str(HERE))
FONT = HERE / "fonts" / "Sunflower-Medium.ttf"
COLUMNS = [("A  기존 모델", "old", None), ("B  기존 형태 + 새 텍스처", "new", {"contact": 0.0, "key": 0.0}),
           ("C  B + 새 조명", "new", {})]
ROWS = [("게임 조명", "entity"), ("텍스처만", "flat")]
BG = "#5a5f6b"          # a mid grey: a dark page makes every colour look brighter than it is


def sources():
    from models import hand_gear, mythic
    return {**mythic.ALL, **hand_gear.ALL}


def bake(name, light):
    """The new model's preview with bake.LIGHT changed by `light` for this bake only."""
    from stsv_assets import bake as B
    keep = dict(B.LIGHT)
    B.LIGHT.update(light)
    try:
        out = Path(tempfile.mkdtemp()) / f"{name}.preview.json"
        sources()[name]().write(Path(tempfile.mkdtemp()) / f"{name}.bbmodel", out)
        return json.loads(out.read_text())
    finally:
        B.LIGHT.clear()
        B.LIGHT.update(keep)


def render(preview, lighting, out):
    d = dict(preview)
    d.update({"lighting": lighting, "background": BG, "size": [900, 640],
              "views": [{"x": 0, "y": 0, "w": 600, "h": 640, "az": 38, "el": 28, "k": 2.9},
                        {"x": 600, "y": 0, "w": 300, "h": 320, "az": 215, "el": 26, "k": 3.0},
                        {"x": 600, "y": 320, "w": 300, "h": 320, "az": 112, "el": 55, "k": 3.0}]})
    src = Path(tempfile.mkdtemp()) / "p.json"
    src.write_text(json.dumps(d))
    subprocess.run(["node", str(HERE / "render" / "render.mjs"), str(src), str(out)], check=True, capture_output=True)
    return Image.open(out).convert("RGB")


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    name, old_path, out = args[0], Path(args[1]), Path(args[2])
    title = sys.argv[sys.argv.index("--title") + 1] if "--title" in sys.argv else name
    old = json.loads(old_path.read_text())
    tmp = Path(tempfile.mkdtemp())
    previews = [old if kind == "old" else bake(name, light) for (_, kind, light) in COLUMNS]
    W, H = 900, 640
    LW, TH, HH = 140, 70, 52
    sheet = Image.new("RGB", (LW + len(COLUMNS) * W, TH + HH + len(ROWS) * H), "#2b2e35")
    d = ImageDraw.Draw(sheet)
    big, mid = ImageFont.truetype(str(FONT), 40), ImageFont.truetype(str(FONT), 30)
    d.text((24, 16), f"{title}  A / B / C", font=big, fill="#f2f2f2")
    for k, (label, _, _) in enumerate(COLUMNS):
        d.text((LW + k * W + 20, TH + 10), label, font=mid, fill="#ffd27a" if k else "#e6e6e6")
    for r, (label, lighting) in enumerate(ROWS):
        y = TH + HH + r * H
        d.text((18, y + H // 2 - 20), label, font=mid, fill="#e6e6e6")
        for k, pv in enumerate(previews):
            sheet.paste(render(pv, lighting, tmp / f"{r}_{k}.png"), (LW + k * W, y))
    sheet.save(out)
    print("review  " + str(out))


if __name__ == "__main__":
    main()
