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
    "barrier": None, "light": None, "iron_bars": (110, 112, 116), "light_gray_stained_glass_pane": (170, 178, 184), "glass_pane": (176, 214, 226),
    "iron_block": (216, 216, 216), "iron_trapdoor": (190, 190, 190), "polished_blackstone": (53, 49, 57), "smoker": (90, 86, 80),
    "oak_trapdoor": (162, 131, 79), "bricks": (150, 80, 60), "campfire": (240, 150, 40), "cauldron": (70, 70, 75), "oak_slab": (162, 131, 79),
    "spruce_slab": (115, 85, 49), "barrel": (140, 100, 60), "lightning_rod": (200, 120, 80), "chain": (60, 64, 74), "ladder": (150, 115, 70),
    "light_blue_stained_glass": (120, 170, 220), "smooth_quartz": (235, 230, 225), "polished_diorite": (200, 200, 200),
    "polished_andesite_wall": (154, 156, 157), "stone_brick_wall": (118, 117, 118),
    # DECOR 8: the stages' looks
    "grass_block": (106, 150, 64), "coarse_dirt": (119, 85, 59), "gravel": (131, 127, 126), "packed_mud": (142, 106, 79), "mud": (60, 57, 60),
    "mud_bricks": (137, 104, 79), "cobblestone": (127, 127, 127), "mossy_cobblestone": (110, 118, 94), "cracked_stone_bricks": (112, 111, 112),
    "weathered_cut_copper": (108, 153, 110), "exposed_cut_copper": (154, 121, 101), "oxidized_cut_copper": (80, 154, 132),
    "cut_copper": (191, 106, 80), "oxidized_copper": (82, 162, 132), "daylight_detector": (60, 70, 100), "oak_log": (109, 85, 50),
    "oak_leaves": (60, 130, 40), "stripped_oak_log": (177, 144, 86), "oak_fence": (162, 131, 79), "white_carpet": (233, 236, 236),
    "end_rod": (240, 236, 220), "quartz_pillar": (235, 230, 225), "smooth_quartz_stairs": (235, 230, 225), "smooth_quartz_slab": (235, 230, 225),
    "redstone_lamp": (200, 130, 70), "spruce_stairs": (115, 85, 49), "smooth_stone_slab": (160, 160, 160), "andesite_slab": (136, 136, 137),
    "potted_azalea_bush": (90, 120, 50), "flowering_azalea": (110, 130, 70), "glass_pane": (176, 214, 226),
    "dark_oak_planks": (66, 43, 20), "lime_concrete": (94, 168, 24), "pointed_dripstone": (130, 100, 90), "cobweb": (220, 220, 220),
    "poppy": (200, 30, 30), "dandelion": (240, 210, 40), "azure_bluet": (220, 225, 235), "oxeye_daisy": (235, 235, 220),
    "cornflower": (70, 100, 210), "short_grass": (100, 150, 60), "tall_grass": (100, 150, 60), "fern": (90, 140, 60), "dead_bush": (130, 100, 50),
}
for _d, _c in {"white": (207, 213, 214), "orange": (224, 97, 1), "magenta": (169, 48, 159), "light_blue": (35, 137, 198), "yellow": (241, 175, 21),
               "lime": (94, 168, 24), "pink": (213, 101, 142), "gray": (55, 58, 62), "light_gray": (125, 125, 115), "cyan": (21, 119, 136),
               "purple": (100, 31, 156), "blue": (45, 47, 143), "brown": (96, 59, 31), "green": (73, 91, 36), "red": (142, 33, 33),
               "black": (8, 10, 15)}.items():
    MORE.setdefault(_d + "_concrete", _c)
    MORE.setdefault(_d + "_wool", tuple(min(255, v + 15) for v in _c))
PLANTS = {"poppy", "dandelion", "azure_bluet", "oxeye_daisy", "cornflower", "short_grass", "tall_grass", "fern", "dead_bush", "cobweb",
          "potted_azalea_bush", "end_rod", "pointed_dripstone", "white_carpet", "daylight_detector"}
GLASS = {"light_blue_stained_glass", "glass", "glass_pane", "light_gray_stained_glass_pane"}


def _shape(name, x, y, z):
    if name in PLANTS:
        if name in ("white_carpet", "daylight_detector"):
            return [D._el(e["from"], [e["to"][0], e["from"][1] + 6, e["to"][2]], name) for e in D.shape(name, x, y, z, 0)]
        els = D.shape(name, x, y, z, 0)
        return [D._el([e["from"][0] + 5, e["from"][1], e["from"][2] + 5], [e["to"][0] - 5, e["from"][1] + 10, e["to"][2] - 5], name) for e in els]
    return D.shape(name, x, y, z, 0)


def main(stage, out, inside=True):
    import models.factory_line as FL
    data = json.loads((REPO / "economy" / "build" / f"factory_{stage}.json").read_text())
    textures = {k: D._tex(v, edge=True) for k, v in {**D.COLOURS, **{k: v for k, v in MORE.items() if v}}.items()}
    els = []
    for x, y, z, block in data["blocks"]:
        name = block.split(":")[1].split("[")[0].replace("waxed_", "")
        if name == "barrier" or name not in textures:
            continue
        # cut open (inside): no roof, no hall front wall (DECOR 8: hall x -4 .. 35, z 5 .. 40, walls 6 high)
        if inside and (y >= 7 and -5 <= x <= 36 and 4 <= z <= 41 or z == 5 and y >= 1 and -4 <= x <= 35):
            continue
        els += _shape(name, x, y, z)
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
    if inside:
        views = [
            {"x": 0, "y": 0, "w": W, "h": H, "az": 15, "el": 50, "k": 1.25, "radius": 44 * 16, "fov": 40, "far": 40000, "center": [-6 * 16, 2 * 16, 23 * 16]},
            {"x": W, "y": 0, "w": W, "h": H, "az": -20, "el": 32, "k": 1.2, "radius": 20 * 16, "fov": 40, "far": 40000, "center": [-10 * 16, 1.5 * 16, 24 * 16]},
        ]
    else:
        views = [
            {"x": 0, "y": 0, "w": W, "h": H, "az": 25, "el": 30, "k": 1.25, "radius": 50 * 16, "fov": 40, "far": 40000, "center": [-6 * 16, 3 * 16, 22 * 16]},
            {"x": W, "y": 0, "w": W, "h": H, "az": -150, "el": 30, "k": 1.25, "radius": 50 * 16, "fov": 40, "far": 40000, "center": [-6 * 16, 3 * 16, 22 * 16]},
        ]
    BUILD.mkdir(exist_ok=True)
    src = BUILD / f"factory_{stage}{'' if inside else '_out'}.preview.json"
    src.write_text(json.dumps({"textures": textures, "elements": els, "grid": False, "views": views, "size": [W * 2, H]}))
    subprocess.run(["node", str(HERE / "render" / "render.mjs"), str(src), str(out)], check=True)
    print("factory", out)


if __name__ == "__main__":
    st = sys.argv[1] if len(sys.argv) > 1 else "3"
    inside = "--outside" not in sys.argv
    args = [a for a in sys.argv[2:] if not a.startswith("--")]
    main(st, Path(args[0]) if args else BUILD / f"factory_{st}{'' if inside else '_out'}_preview.png", inside)
