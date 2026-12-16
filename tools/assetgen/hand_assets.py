"""
일꾼 assets (economy hands.yml): writes only the 일꾼's own files, so nothing else is rebuilt.

    models    models/hands.py: 갱도 입구, 곳간 · 어창 · 광차 0..4; models/hand_gear.py: 숙소, 모자 · 도구 · 손 물건, 낚시 자리 소품,
              범위 말뚝, 계약서                                         -> economy/content/economy/models
    menus     the backgrounds of the 일꾼's six menus (menus/hands.yml), drawn from their layouts (economy_gui); the
              /직원 chooser's two big pictures are the 공장 설계도 (economy:factory_blueprint) and the 허수아비 (stsv:scarecrow_icon)
                                                                              -> assets/economy/textures/gui

economy_models.ALL has the models too, so a full economy build writes the same files.

    python3 tools/assetgen/hand_assets.py                     # all
    python3 tools/assetgen/hand_assets.py granary_2 --render  # + a three-angle picture in tools/assetgen/build/
"""

import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).parent
sys.path.insert(0, str(HERE))
REPO = HERE.parent.parent
PACK = REPO / "economy" / "content" / "economy"
BUILD = HERE / "build"
MENUS = ("staff_choose", "hands", "hand_dorm", "hand_worker_farm", "hand_worker_fish", "hand_worker_mine", "hand_filter", "hand_zones",
         "hand_granary", "hand_tank", "hand_ore_cart", "mythic_shop")


def models(only, render):
    from models import hands as H, hand_gear as G
    BUILD.mkdir(parents=True, exist_ok=True)
    n = 0
    for name, fn in {**H.ALL, **G.ALL}.items():
        if only and name not in only:
            continue
        preview = BUILD / f"eco_{name}.preview.json"
        fn().write(PACK / "models" / f"{name}.bbmodel", preview)
        n += 1
        if render:
            subprocess.run(["node", str(HERE / "render" / "render.mjs"), str(preview), str(BUILD / f"{name}.png")], check=True)
    print(f"models  {n}")


# ------------------------------------------------------------------------------------------------ menu backgrounds

def menus():
    import economy_gui
    specs = economy_gui.menus(PACK)
    out = PACK / "assets" / "economy" / "textures" / "gui"
    for key in MENUS:
        economy_gui.background(specs[key]).save(out / f"{key}.png")
    print(f"menus   {len(MENUS)}")


def main():
    only = [a for a in sys.argv[1:] if not a.startswith("--")]
    models(only, "--render" in sys.argv)
    if not only:
        menus()


if __name__ == "__main__":
    main()
