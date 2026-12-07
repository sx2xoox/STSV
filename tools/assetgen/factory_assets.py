"""
5세대 공장 assets: writes only the factory's models (models/factory_vehicles.py: its vehicles, models/factory_line.py: the
line's stations and office, shown by FactoryLayout props) into economy/content/economy/models.
economy_models.ALL has them too, so a full economy_build.py writes the same files.

    python3 tools/assetgen/factory_assets.py            # models
    python3 tools/assetgen/factory_assets.py [names] --render   # + a three-angle picture of each in tools/assetgen/build/ (needs: cd render && npm install)
"""

import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).parent
sys.path.insert(0, str(HERE))
REPO = HERE.parent.parent
PACK = REPO / "economy" / "content" / "economy"
BUILD = HERE / "build"


def main():
    from models import factory_vehicles as F
    from models import factory_line as FL
    from models import factory_pallets as FP
    BUILD.mkdir(parents=True, exist_ok=True)
    only = [a for a in sys.argv[1:] if not a.startswith("--")]
    for name, fn in {**F.ALL, **FL.ALL, **FP.ALL}.items():
        if only and name not in only:
            continue
        preview = BUILD / f"eco_{name}.preview.json"
        fn().write(PACK / "models" / f"{name}.bbmodel", preview)
        if "--render" in sys.argv:
            subprocess.run(["node", str(HERE / "render" / "render.mjs"), str(preview), str(BUILD / f"{name}.png")], check=True)
    print(f"models  {len(F.ALL) + len(FL.ALL) + len(FP.ALL)}")


if __name__ == "__main__":
    main()
