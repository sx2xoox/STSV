"""
장기알의 한자 (楚 漢 車 包 馬 象 士 卒 兵): master glyph pictures for models/minigame_extra.py.

The pictures in fonts/janggi_hanja/<name>.png are greyscale coverage masks (white = ink), each cropped to its glyph,
about 256 px on the long side. They were rendered once from Noto Serif KR Black (SIL Open Font License 1.1, see
fonts/janggi_hanja/LICENSE-noto-serif-kr.txt; the font itself is not shipped). The models shrink a master to the
piece's own size and clean it into crisp pixel art (models/minigame_extra.glyph_mask).

Re-render (needs the font's WOFF files, e.g. the npm package @fontsource/noto-serif-kr's files/ folder):

    python3 janggi_hanja.py <folder with noto-serif-kr-*-900-normal.woff and 900.css>
"""

import re
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
OUT = HERE / "fonts" / "janggi_hanja"
GLYPHS = {"chu": "楚", "han": "漢", "cha": "車", "po": "包", "ma": "馬", "sang": "象", "sa": "士", "jol": "卒", "byeong": "兵"}
MASTER = 256


def _font_file(folder, css, ch):
    for name, rng in re.findall(r"src: url\(\./files/(noto-serif-kr-\d+)-900-normal\.woff2\).*?unicode-range: ([^;]+);", css, re.S):
        for part in rng.split(","):
            part = part.strip()[2:]
            a, b = part.split("-") if "-" in part else (part, part)
            if int(a, 16) <= ord(ch) <= int(b, 16):
                return folder / "files" / f"{name}-900-normal.woff"
    raise SystemExit(f"no font file covers {ch}")


def render(folder):
    folder = Path(folder)
    css = (folder / "900.css").read_text()
    OUT.mkdir(parents=True, exist_ok=True)
    for name, ch in GLYPHS.items():
        f = ImageFont.truetype(str(_font_file(folder, css, ch)), 2048)
        big = Image.new("L", (2600, 3400), 0)
        ImageDraw.Draw(big).text((100, 0), ch, font=f, fill=255)
        big = big.crop(big.getbbox())
        s = MASTER / max(big.size)
        big.resize((round(big.width * s), round(big.height * s)), Image.BOX).save(OUT / f"{name}.png")
        print("glyph", name, ch)


if __name__ == "__main__":
    render(sys.argv[1])
