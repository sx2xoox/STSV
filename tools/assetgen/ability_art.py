"""
능력자 대전's pictures (minigame · ability battle, plugin dev.stsv.core.minigame.ability), and only these:

  * content/stsv/textures/ability_icon_<id>.png   each ability's icon (16 x 16 pixel art, vanilla item style), an item of
                                                  items/minigame_ability.yml: the reveal's reel and the practice picker
  * assets/stsv/font/ability/<id>.json            each ability's card for the title: the icon at 2x in a frame of its
                                                  colour, character U+E000 (BattleArt.CARD)
  * assets/stsv/font/ability_ui.json              the title banners: 전투 시작! 승리! 탈락 궁극기! 능력 공개, the reel's frame
  * content/stsv/textures/ability_fx_*.png        effect sprites shown by item displays: the red ground warning
                                                  (Telegraph.DECAL), the time-stop clock face
  * content/stsv/items/minigame_ability.yml       the items (icons, effect sprites, weapons) — regenerated
  * --weapons: the weapon models (models/ability_weapons.py) into content/stsv/models

    python3 tools/assetgen/ability_art.py [--weapons] [--preview]
    python3 tools/assetgen/toys_preview.py docs/previews/ability_weapons.png --module ability_weapons

Adding an ability: draw its icon in ICONS (a function returning a 16 x 16 RGBA image, usually _grid(rows, palette); an ability without one gets a
plain badge with the first letter of its name in its colour, so nothing is ever missing), its weapon in
models/ability_weapons.py, then run this. The ability's id, name, colour and weapon model are read from its file
(content/stsv/abilities/<id>.yml); AbilityContentTest checks that everything is there.
"""

import json
import math
import sys
from pathlib import Path

import yaml

sys.path.insert(0, str(Path(__file__).resolve().parent))   # python3 -I keeps the script's folder off the path: the modules below live here
from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
REPO = HERE.parent.parent
CONTENT = REPO / "content" / "stsv"
ASSETS = CONTENT / "assets" / "stsv"
TEXTURES = CONTENT / "textures"
FONT = HERE / "fonts" / "Sunflower-Medium.ttf"
INK = (18, 14, 22, 255)


def _hex(h, a=255):
    return (int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16), a)


def _mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3)) + (255,)


def outline(im, colour=INK):
    """A one-pixel dark outline round everything drawn (as the game's item icons have)."""
    a = im.split()[3].point(lambda v: 255 if v > 40 else 0)
    grown = a.filter(ImageFilter.MaxFilter(3))
    out = Image.new("RGBA", im.size, (0, 0, 0, 0))
    out.paste(Image.new("RGBA", im.size, colour), (0, 0), grown)
    out.alpha_composite(im)
    return out


def _grid(rows, pal):
    """A 16 x 16 icon from a literal pixel grid: 16 strings of 16 chars, '.' transparent, pal maps char -> "#rrggbb"."""
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), "an icon is 16 rows of 16 pixels"
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != ".":
                px[x, y] = _hex(pal[ch])
    return im


# ================================================================================================
# The icons (16 x 16, vanilla item style: a literal pixel grid per icon, see _grid)
# ================================================================================================

def icon_pyro(c):
    """A tongue of fire: red outside, orange, a yellow-white heart, two sparks."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for (scale, col) in ((1.0, _hex("#c8290e")), (0.78, _hex("#ff7a2f")), (0.55, _hex("#ffc44d")), (0.32, _hex("#fff3c4"))):
        pts = []
        for i in range(48):
            t = i / 48 * math.pi * 2
            r = 11 * scale * (1 + 0.18 * math.sin(3 * t))
            x = 16 + r * math.sin(t) * 0.9
            y = 19 + r * math.cos(t) * 0.75
            if math.cos(t) < 0:                         # the top: drawn up into a point, a little bent
                y -= (1 - math.cos(t + math.pi)) * 0 + (-math.cos(t)) * 9 * scale
                x += (-math.cos(t)) * 2.5 * scale
            pts.append((x, y))
        d.polygon(pts, fill=col)
    for (x, y) in ((7, 9), (25, 12), (23, 5)):
        d.rectangle([x, y, x + 1, y + 1], fill=_hex("#ffe7a1"))
    return outline(im)


def icon_blink(c):
    """A violet rift spiral with a cyan arrow flying out of it."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for i in range(220):
        t = i / 220
        a = t * math.pi * 5
        r = 1.5 + t * 11
        x, y = 13 + r * math.cos(a), 17 + r * math.sin(a) * 0.85
        col = _mix(_hex("#35136a"), _hex("#d6bcff"), t)
        d.ellipse([x - 1.6, y - 1.6, x + 1.6, y + 1.6], fill=col)
    d.ellipse([10, 14, 16, 20], fill=_hex("#0d0618"))
    d.line([(15, 17), (28, 6)], fill=_hex("#7ff3ff"), width=3)
    d.polygon([(29, 4), (22, 6), (27, 11)], fill=_hex("#d4fdff"))
    return outline(im)


def icon_chrono(c):
    """An hourglass in a gold frame, sand running, a clock tick mark ring behind it."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for k in range(12):
        a = k / 12 * math.pi * 2
        x, y = 16 + 13 * math.cos(a), 16 + 13 * math.sin(a)
        d.rectangle([x - 0.8, y - 0.8, x + 0.8, y + 0.8], fill=_hex("#ffc94a") if k % 3 == 0 else _hex("#9c6d1f"))
    gold, dark = _hex("#e0ab3c"), _hex("#6a4714")
    d.rectangle([8, 4, 24, 7], fill=gold)
    d.rectangle([8, 25, 24, 28], fill=gold)
    d.rectangle([9, 7, 10, 25], fill=dark)
    d.rectangle([22, 7, 23, 25], fill=dark)
    glass = _hex("#f6eed8", 230)
    d.polygon([(11, 8), (21, 8), (17, 16), (21, 24), (11, 24), (15, 16)], fill=glass)
    sand = _hex("#f2c453")
    d.polygon([(13, 10), (19, 10), (16, 15)], fill=sand)
    d.polygon([(12, 24), (20, 24), (16, 19)], fill=sand)
    d.line([(16, 15), (16, 22)], fill=sand, width=1)
    return outline(im)


def icon_clone(c):
    """Two figures, one solid cyan glass, one a white mirror image a step behind."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)

    def figure(ox, body, light):
        d.ellipse([ox + 3, 4, ox + 11, 12], fill=body)
        d.rounded_rectangle([ox + 1, 13, ox + 13, 26], 3, fill=body)
        d.rectangle([ox + 3, 26, ox + 6, 30], fill=body)
        d.rectangle([ox + 8, 26, ox + 11, 30], fill=body)
        d.line([(ox + 4, 15), (ox + 4, 23)], fill=light, width=1)
    figure(15, _hex("#c7d3dd", 200), _hex("#ffffff"))
    figure(4, _hex("#4fd1e8"), _hex("#e6fdff"))
    for (x, y) in ((27, 4), (29, 9), (2, 3)):
        d.rectangle([x, y, x, y], fill=_hex("#ffffff"))
    return outline(im)


ICONS = {"pyro": icon_pyro, "blink": icon_blink, "chrono": icon_chrono, "clone": icon_clone}

# the rest of the roster, one module per worker (ability_art_a .. _e: each defines ICONS like above)
import importlib as _il
for _g in "abcde":
    try:
        ICONS.update(_il.import_module("ability_art_" + _g).ICONS)
    except ModuleNotFoundError:
        pass


def icon_badge(colour, name):
    """An ability without its own icon yet: a round badge of its colour with the first letter of its name."""
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.ellipse([2, 2, 29, 29], fill=_hex(colour))
    d.ellipse([5, 5, 26, 26], fill=_mix(_hex(colour), (255, 255, 255), 0.25))
    f = ImageFont.truetype(str(FONT), 18)
    box = f.getbbox(name[0])
    d.text((16 - (box[0] + box[2]) / 2, 15 - (box[1] + box[3]) / 2), name[0], font=f, fill=INK)
    return outline(im)


# ================================================================================================
# The cards (the title's picture of an ability) and the banners
# ================================================================================================

def card(icon, colour):
    """The icon at 2x on a dark tile framed in the ability's colour, with corner studs: 76 x 76."""
    s = 76
    im = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    col = _hex(colour)
    d.rounded_rectangle([0, 0, s - 1, s - 1], 10, fill=INK)
    d.rounded_rectangle([2, 2, s - 3, s - 3], 9, fill=col)
    d.rounded_rectangle([5, 5, s - 6, s - 6], 7, fill=_mix(col, (16, 14, 22), 0.78))
    for y in range(6, s - 6):
        t = (y - 6) / (s - 12)
        d.line([(6, y), (s - 7, y)], fill=_mix(_mix(col, (16, 14, 22), 0.62), (16, 14, 22), t * 0.6))
    for (x, y) in ((5, 5), (s - 9, 5), (5, s - 9), (s - 9, s - 9)):
        d.rectangle([x, y, x + 3, y + 3], fill=_mix(col, (255, 255, 255), 0.5))
    big = icon.resize((64, 64), Image.NEAREST)
    im.alpha_composite(big, (6, 6))
    return im


def banners():
    import circuit_art as CA
    return {
        "fight": CA.big_text("전투 시작!", 110, (255, 236, 170), (255, 110, 50)),
        "victory": CA.big_text("승리!", 140, (255, 250, 190), (255, 175, 30)),
        "out": CA.big_text("탈락", 130, (210, 210, 220), (110, 110, 130)),
        "ult": CA.big_text("궁극기!", 120, (255, 220, 255), (190, 80, 255)),
        "reveal": CA.big_text("능력 공개", 110, (210, 250, 255), (80, 170, 255)),
    }


def frame():
    """The reel's window: an empty gold frame the card sits in (shown round the spinning cards)."""
    s = 84
    im = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([0, 0, s - 1, s - 1], 12, outline=INK, width=4)
    d.rounded_rectangle([3, 3, s - 4, s - 4], 10, outline=_hex("#ffd56e"), width=3)
    for (x, y) in ((s // 2 - 4, 0), (s // 2 - 4, s - 8)):
        d.polygon([(x, y), (x + 8, y), (x + 4, y + 7)] if y == 0 else [(x, y + 8), (x + 8, y + 8), (x + 4, y + 1)], fill=_hex("#ffd56e"))
    return im


UI = {"fight": 0xE001, "victory": 0xE002, "out": 0xE003, "ult": 0xE004, "reveal": 0xE005, "frame": 0xE006}


# ================================================================================================
# Effect sprites (item displays)
# ================================================================================================

def fx_warn():
    """The ground warning: a red ring with a darker red fill fading in to the middle, hatching, see-through."""
    s = 64
    im = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    px = im.load()
    for y in range(s):
        for x in range(s):
            r = math.hypot(x + 0.5 - s / 2, y + 0.5 - s / 2) / (s / 2)
            if r > 1:
                continue
            if r > 0.9:
                px[x, y] = (255, 70, 50, 235)
            elif r > 0.84:
                px[x, y] = (120, 10, 10, 200)
            else:
                stripe = ((x + y) // 4) % 2 == 0
                a = int(60 + 70 * r) + (25 if stripe else 0)
                px[x, y] = (255, 40, 30, a)
    return im


def fx_clock():
    """The time-stop clock face: a gold ring, twelve marks, Roman-ish ticks, two hands, see-through middle."""
    s = 64
    im = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.ellipse([1, 1, s - 2, s - 2], outline=(255, 201, 74, 240), width=3)
    d.ellipse([6, 6, s - 7, s - 7], outline=(255, 226, 143, 160), width=1)
    d.ellipse([8, 8, s - 9, s - 9], fill=(255, 220, 140, 48))
    for k in range(12):
        a = k / 12 * math.pi * 2
        r0, r1 = (20, 27) if k % 3 == 0 else (23, 27)
        d.line([(32 + r0 * math.cos(a), 32 + r0 * math.sin(a)), (32 + r1 * math.cos(a), 32 + r1 * math.sin(a))],
               fill=(255, 240, 200, 230), width=2 if k % 3 == 0 else 1)
    d.line([(32, 32), (32, 12)], fill=(255, 201, 74, 240), width=3)
    d.line([(32, 32), (45, 40)], fill=(255, 201, 74, 240), width=2)
    d.ellipse([29, 29, 35, 35], fill=(255, 246, 216, 255))
    return im


FX = {"ability_fx_warn": fx_warn, "ability_fx_clock": fx_clock}


# ================================================================================================
# Writing
# ================================================================================================

def abilities():
    out = {}
    for f in sorted((CONTENT / "abilities").glob("*.yml")):
        y = yaml.safe_load(f.read_text())
        out[f.stem] = y
    return out


def write(weapons=False):
    TEXTURES.mkdir(parents=True, exist_ok=True)
    folder = ASSETS / "textures" / "font" / "ability"
    folder.mkdir(parents=True, exist_ok=True)
    (ASSETS / "font" / "ability").mkdir(parents=True, exist_ok=True)
    items = {}
    specs = abilities()
    for aid, y in specs.items():
        fn = ICONS.get(aid)
        icon = fn(y["color"]) if fn else icon_badge(y["color"], y["name"])
        icon.save(TEXTURES / f"ability_icon_{aid}.png")
        card(icon, y["color"]).save(folder / f"card_{aid}.png")
        font = {"providers": [{"type": "bitmap", "file": f"stsv:font/ability/card_{aid}.png", "ascent": 14, "height": 28, "chars": [""]}]}
        (ASSETS / "font" / "ability" / f"{aid}.json").write_text(json.dumps(font, ensure_ascii=True, indent=1) + "\n")
        items[f"ability_icon_{aid}"] = {"material": "paper", "name": f"<{y['color']}>{y['name']}", "texture": f"ability_icon_{aid}", "max-stack": 1}
        w = y.get("weapon", {})
        items[w["model"]] = {"material": "paper", "name": f"<{y['color']}>{w['name']}", "model": w["model"], "max-stack": 1}
    providers = []
    for name, im in {**banners(), "frame": frame()}.items():
        if name != "frame":
            h = 60
            im = im.resize((max(1, int(im.width * h / im.height)), h), Image.LANCZOS)
        im.save(folder / f"ui_{name}.png")
        providers.append({"type": "bitmap", "file": f"stsv:font/ability/ui_{name}.png", "ascent": 12 if name != "frame" else 16,
                          "height": 16 if name != "frame" else 32, "chars": [chr(UI[name])]})
    (ASSETS / "font" / "ability_ui.json").write_text(json.dumps({"providers": providers}, ensure_ascii=True, indent=1) + "\n")
    for name, fn in FX.items():
        fn().save(TEXTURES / f"{name}.png")
        items[name] = {"material": "paper", "name": "<gray>" + name, "texture": name, "max-stack": 1}
    head = ("# 능력자 대전의 아이템 (그림 · 무기). tools/assetgen/ability_art.py 가 만듦: 직접 고치지 말 것.\n"
            "# 아무에게도 주지 않음: 게임이 item_model stsv:<id> 로만 씀 (/관리자 지급 으로 볼 수는 있음).\n"
            "# 아이콘 = 공개 릴 · 연습장 고르기, ability_fx_* = 효과 그림 (아이템 디스플레이), 무기 = 경기 중 손에 드는 것\n\n")
    (CONTENT / "items" / "minigame_ability.yml").write_text(head + yaml.safe_dump(items, allow_unicode=True, sort_keys=False, width=200))
    print(f"ability art: {len(specs)} icons and cards, {len(providers)} banners, {len(FX)} effect sprites, {len(items)} items")
    if weapons:
        from models import ability_weapons as AW
        build = HERE / "build"
        build.mkdir(exist_ok=True)
        for name, fn in AW.ALL.items():
            m = fn()
            m.write(CONTENT / "models" / f"{name}.bbmodel", build / f"{name}.preview.json")
            print(f"model   {name}: {len(m.elements)} elements")


def preview(out):
    """Every icon, card and banner on one dark sheet."""
    specs = abilities()
    pics = []
    for aid, y in specs.items():
        icon = Image.open(TEXTURES / f"ability_icon_{aid}.png")
        pics.append((y["name"], icon.resize((128, 128), Image.NEAREST), card(icon, y["color"]).resize((152, 152), Image.NEAREST)))
    W = max(900, 40 + len(pics) * 330)
    sheet = Image.new("RGB", (W, 640), (27, 29, 34))
    f = ImageFont.truetype("/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc", 20)
    d = ImageDraw.Draw(sheet)
    for i, (name, icon, cd) in enumerate(pics):
        x = 20 + i * 330
        sheet.paste(icon, (x, 40), icon)
        sheet.paste(cd, (x + 150, 28), cd)
        d.text((x, 200), name, font=f, fill=(235, 235, 240))
    x = 20
    for name, im in banners().items():
        im = im.resize((max(1, int(im.width * 90 / im.height)), 90), Image.LANCZOS)
        if x + im.width > W:
            break
        sheet.paste(im, (x, 260), im)
        x += im.width + 20
    for i, (name, fn) in enumerate(FX.items()):
        im = fn().resize((200, 200), Image.NEAREST)
        bg = Image.new("RGB", (200, 200), (96, 140, 70))
        bg.paste(im, (0, 0), im)
        sheet.paste(bg, (20 + i * 230, 400))
    sheet.save(out, optimize=True)
    print("sheet", out)


if __name__ == "__main__":
    write(weapons="--weapons" in sys.argv)
    if "--preview" in sys.argv:
        preview(REPO / "docs" / "previews" / "ability_art.png")
