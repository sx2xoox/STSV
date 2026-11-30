"""
Draws the stage engine's scenes (the ability battle's display-entity effects) as GIFs and contact sheets.

    cd plugin && ./gradlew test --tests '*BasicFxPreviewTest' --tests '*StageLooksTest'   # writes plugin/build/stagefx/*.json
    python3 -I tools/abilityfx/stage_preview.py plugin/build/stagefx <out dir> [--only prefix,prefix] [--client-jar client.jar]

Each scene is what a real StagePlayer told a recording surface (spawns, keyframes with their interpolation time, moves,
removals). tools/assetgen/render/stage.mjs replays it as the client would (three.js in the preinstalled Chromium:
PLAYWRIGHT_BROWSERS_PATH=/opt/pw-browsers NODE_PATH=/opt/node22/lib/node_modules), with the sprite models' real textures
(build/stagefx/models.json, converted by the test exactly as the pack builder converts them). Block displays get vanilla
textures when --client-jar names a Minecraft client jar (read only: its textures/block/*.png), else flat colours.

Out: <out>/<scene>.gif (real time: 2 frames a tick), <out>/<scene>.png (key frames, --cols a row, --picks 1,2,3 to choose
the ticks after the first spawn), and with --sheet NAME a
sheet <out>/NAME.png of all the scenes drawn (one row each). Only Pillow is needed besides node.
"""

import json
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
RENDER = HERE.parent / "assetgen" / "render" / "stage.mjs"
SUB = 2


def arg(name, default=None):
    if name in sys.argv:
        i = sys.argv.index(name)
        v = sys.argv[i + 1]
        del sys.argv[i:i + 2]
        return v
    return default


def main():
    only, jar, sheet = arg("--only"), arg("--client-jar"), arg("--sheet")
    size = arg("--size", "640x360")
    cols, keep = int(arg("--cols", "4")), arg("--keep-frames", None)
    picks_arg = arg("--picks")
    scenes, out = Path(sys.argv[1]), Path(sys.argv[2])
    out.mkdir(parents=True, exist_ok=True)
    frames = out / "frames"
    cmd = ["node", str(RENDER), str(scenes), str(scenes / "models.json"), str(frames), "--sub", str(SUB), "--size", size]
    if only:
        cmd += ["--only", only]
    if jar and Path(jar).exists():
        blocks = out / "blocks"
        blocks.mkdir(exist_ok=True)
        with zipfile.ZipFile(jar) as z:
            for n in z.namelist():
                if n.startswith("assets/minecraft/textures/block/") and n.endswith(".png"):
                    (blocks / Path(n).name).write_bytes(z.read(n))
        cmd += ["--blocks", str(blocks)]
    env = dict(os.environ)
    env.setdefault("PLAYWRIGHT_BROWSERS_PATH", "/opt/pw-browsers")
    env.setdefault("NODE_PATH", "/opt/node22/lib/node_modules")
    subprocess.run(cmd, check=True, env=env)
    rows = []
    for f in sorted(scenes.glob("*.json")):
        if f.name == "models.json" or (only and not any(f.name.startswith(p) for p in only.split(","))):
            continue
        sc = json.loads(f.read_text())
        d = frames / sc["name"]
        files = sorted(d.glob("*.png"))
        if not files:
            continue
        imgs = [Image.open(p).convert("RGB") for p in files]
        # real time: a tick is 50 ms, two frames a tick; a GIF counts in hundredths, so 20 and 30 ms alternate
        pal = [im.quantize(colors=192, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE) for im in imgs]
        pal[0].save(out / f"{sc['name']}.gif", save_all=True, append_images=pal[1:], duration=[20 if i % 2 == 0 else 30 for i in range(len(pal))],
                    loop=0, disposal=1)
        # key frames: the ticks where something starts, then every few ticks
        starts = sorted({e["t"] for e in sc["events"] if e["op"] == "spawn"})
        first = starts[0] if starts else 0
        picks = [first + int(k) for k in picks_arg.split(",")] if picks_arg else sc.get("sheet") or [first + k for k in (1, 2, 3, 4, 6, 8, 11, 15)]
        picks = [t for t in picks if t * SUB < len(imgs)]
        w, h = imgs[0].size
        tw, th = w * 3 // 4, h * 3 // 4
        n_rows = (len(picks) + cols - 1) // cols
        row = Image.new("RGB", (tw * cols, (th + 14) * n_rows), (20, 22, 27))
        dr = ImageDraw.Draw(row)
        for i, t in enumerate(picks):
            x, y = (i % cols) * tw, (i // cols) * (th + 14)
            row.paste(imgs[t * SUB].resize((tw, th), Image.LANCZOS), (x, y + 14))
            dr.text((x + 4, y + 2), f"{sc['name']}  t+{t - first}", fill=(210, 214, 222))
        row.save(out / f"{sc['name']}.png")
        rows.append(row)
        print(f"{sc['name']}: {len(imgs)} frames, peak {sc.get('peak')} displays, {sc.get('spawned')} spawned, {sc.get('packets')} packets")
    if sheet and rows:
        W = max(r.width for r in rows)
        im = Image.new("RGB", (W, sum(r.height for r in rows)), (20, 22, 27))
        y = 0
        for r in rows:
            im.paste(r, (0, y))
            y += r.height
        im.save(out / f"{sheet}.png")
        print("sheet", out / f"{sheet}.png")
    if not keep:
        shutil.rmtree(frames, ignore_errors=True)


if __name__ == "__main__":
    main()
