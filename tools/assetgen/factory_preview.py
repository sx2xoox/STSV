"""
Preview of a 공장 (economy: FactoryLayout) as the plugin builds it, drawn from the layout itself, cut open (no roof, no
front walls) so the line inside shows:

    cd economy && ./gradlew test --tests '*FactoryTest*'   # writes economy/build/factory_<stage>.json (and _big from 4단계)
    python3 tools/assetgen/factory_preview.py [stage] [out.png]   # tools/assetgen/build/factory_<stage>_preview.png

Blocks are plain-coloured cubes (dock_preview's colours and shapes); the line's pieces are the pack's own models
(models/factory_line.py) placed as FactoryBuilder places them: FIXED, scale 4, raised a block, turned 180 + yaw.
"""

import json
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).parent
sys.path.insert(0, str(HERE))

import dock_preview as D  # noqa: E402

REPO = HERE.parent.parent
BUILD = HERE / "build"

MORE = {
    "barrier": None, "iron_bars": (110, 112, 116), "light_gray_stained_glass_pane": (170, 178, 184), "glass_pane": (176, 214, 226),
    "iron_block": (216, 216, 216), "iron_trapdoor": (190, 190, 190), "polished_blackstone": (53, 49, 57), "smoker": (90, 86, 80),
    "oak_trapdoor": (162, 131, 79), "bricks": (150, 80, 60), "campfire": (240, 150, 40), "cauldron": (70, 70, 75), "oak_slab": (162, 131, 79),
    "spruce_slab": (115, 85, 49), "barrel": (140, 100, 60), "lightning_rod": (200, 120, 80), "chain": (60, 64, 74), "ladder": (150, 115, 70),
    "light_blue_stained_glass": (120, 170, 220), "smooth_quartz": (235, 230, 225), "polished_diorite": (200, 200, 200),
    "polished_andesite_wall": (154, 156, 157), "stone_brick_wall": (118, 117, 118),
}


def main(stage, out):
    import models.factory_line as FL
    data = json.loads((REPO / "economy" / "build" / f"factory_{stage}.json").read_text())
    textures = {k: D._tex(v, edge=True) for k, v in {**D.COLOURS, **{k: v for k, v in MORE.items() if v}}.items()}
    els = []
    for x, y, z, block in data["blocks"]:
        name = block.split(":")[1].split("[")[0]
        if name == "barrier" or name not in textures:
            continue
        if y >= 6 or (z <= 12 and y >= 1 and x >= -12 and x <= 11 and z >= 12):   # cut open: no roof, no 1동 front wall
            continue
        els += D.shape(name, x, y, z, 0)
    for prop in data["props"]:
        x, y, z, model, yaw = prop[:5]
        k = prop[5] if len(prop) > 5 else 4      # the display's scale (4 = real size)
        pv = FL.ALL[model]().to_preview()
        textures.update(pv["textures"])
        ex, ey, ez = -x * 16, y * 16, z * 16
        fn = lambda p, k=k: [ex + (p[0] - 8) * k, ey + (p[1] - 8) * k + 4 * k, ez + (p[2] - 8) * k]
        for e in pv["elements"]:
            e = json.loads(json.dumps(e))
            a, b = fn(e["from"]), fn(e["to"])
            e["from"], e["to"] = [min(a[i], b[i]) for i in range(3)], [max(a[i], b[i]) for i in range(3)]
            if e.get("rotation"):
                e["rotation"][2] = fn(e["rotation"][2])
            e["post"] = [["y", 180 + yaw, [ex, ey, ez]]]
            els.append(e)
    W, H = 1400, 900
    views = [
        {"x": 0, "y": 0, "w": W, "h": H, "az": 20, "el": 40, "k": 1.25, "radius": 26 * 16, "fov": 40, "far": 30000, "center": [0, 2 * 16, 20 * 16]},
        {"x": W, "y": 0, "w": W, "h": H, "az": -25, "el": 30, "k": 1.2, "radius": 9 * 16, "fov": 40, "far": 30000, "center": [5 * 16, 1.5 * 16, 20 * 16]},
    ]
    if str(stage).endswith("_big"):   # the grown lot (4 x 3 chunks): the whole of it, and the 물류 창고
        views = [
            {"x": 0, "y": 0, "w": W, "h": H, "az": 20, "el": 45, "k": 1.25, "radius": 40 * 16, "fov": 40, "far": 40000, "center": [-8 * 16, 2 * 16, 24 * 16]},
            {"x": W, "y": 0, "w": W, "h": H, "az": 10, "el": 35, "k": 1.2, "radius": 20 * 16, "fov": 40, "far": 40000, "center": [-8 * 16, 1.5 * 16, 38 * 16]},
        ]
    BUILD.mkdir(exist_ok=True)
    src = BUILD / f"factory_{stage}.preview.json"
    src.write_text(json.dumps({"textures": textures, "elements": els, "grid": False, "views": views, "size": [W * 2, H]}))
    subprocess.run(["node", str(HERE / "render" / "render.mjs"), str(src), str(out)], check=True)
    print("factory", out)


if __name__ == "__main__":
    st = sys.argv[1] if len(sys.argv) > 1 else "3"   # a stage, or e.g. 4_big (the grown lot)
    main(st, Path(sys.argv[2]) if len(sys.argv) > 2 else BUILD / f"factory_{st}_preview.png")
