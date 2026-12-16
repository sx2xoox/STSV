"""
신화 강화 assets: writes only the 강화대 · 망치 · 각인대 models, so nothing else is rebuilt.

    models    models/mythic.py: 강화대, 망치, 각인대  -> economy/content/economy/models
              (the 주괴, the 결계석 and the 결계 round the 주괴 are 2D: mythic_ingot_art.py, mythic_ward_stone_art.py,
              mythic_ward_art.py)

economy_models.ALL has the models too, so a full economy build writes the same files.

    python3 tools/assetgen/mythic_assets.py                     # all
    python3 tools/assetgen/mythic_assets.py enhance_bench --render  # + a three-angle picture in tools/assetgen/build/
"""

import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).parent
sys.path.insert(0, str(HERE))
REPO = HERE.parent.parent
PACK = REPO / "economy" / "content" / "economy"
BUILD = HERE / "build"


def models(only, render):
    from models import mythic as H
    BUILD.mkdir(parents=True, exist_ok=True)
    n = 0
    for name, fn in H.ALL.items():
        if only and name not in only:
            continue
        preview = BUILD / f"eco_{name}.preview.json"
        fn().write(PACK / "models" / f"{name}.bbmodel", preview)
        n += 1
        if render:
            subprocess.run(["node", str(HERE / "render" / "render.mjs"), str(preview), str(BUILD / f"{name}.png")], check=True)
    print(f"models  {n}")


def main():
    only = [a for a in sys.argv[1:] if not a.startswith("--")]
    models(only, "--render" in sys.argv)


if __name__ == "__main__":
    main()
