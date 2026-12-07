"""
The 공장 screens' own look (`theme: factory` in a menu's yml, economy/content/economy/menus/factory.yml): a steel
control panel on the factory floor. Brushed blue-grey sheet steel held by rivets, a yellow-and-black hazard edge along
the top, a stencilled plate for each part of the screen, and

    belt: [rows]       those rows are a conveyor belt: dark rubber with rollers under it, its slots are trays on the belt
    lamps: "abc"       those buttons are industrial push buttons (a round cap in the button's `accent` #rrggbb)
    plates: {letter: "글자"}   a small stencilled name plate under that button (Galmuri9, dark on a pale plate)
    hoppers: "M"       those slots are steel hoppers (a funnel mouth: the 투입 screen's feed)
    every other inset / list cell is a recessed steel tray, every other button a raised steel key

Same size as every menu (176 x 114 + 18 rows, no frame), same slot geometry (menu_theme), so the plugin's slots fall
where they are drawn. The player's inventory below is the panel's lower cabinet.
"""

from PIL import Image

from stsv_assets import menu_theme as T

W = T.W

STEEL = (70, 80, 92)
STEEL_L = (96, 108, 122)
STEEL_D = (46, 53, 62)
STEEL_LINE = (62, 71, 82)
EDGE = (14, 16, 19)
RIVET, RIVET_L, RIVET_D = (128, 138, 150), (176, 186, 196), (40, 45, 52)
HAZ_Y, HAZ_K = (236, 186, 40), (28, 28, 30)
TRAY, TRAY_TOP, TRAY_BOTTOM = (36, 41, 48), (20, 23, 27), (104, 114, 128)
RUBBER, RUBBER_L, RUBBER_D = (34, 34, 36), (54, 54, 58), (18, 18, 20)
ROLLER, ROLLER_L = (120, 126, 134), (170, 176, 184)
KEY, KEY_L, KEY_D, KEY_RIM = (88, 98, 112), (132, 142, 156), (54, 61, 71), (20, 22, 26)
PLATE, PLATE_D, PLATE_TEXT = (214, 210, 196), (150, 146, 134), (36, 36, 38)
CABINET, CABINET_L, CABINET_D = (54, 62, 72), (78, 88, 100), (34, 39, 46)


def _r(im, x0, y0, x1, y1, c):
    T._rect(im, x0, y0, x1, y1, c)


def _px(im, x, y, c):
    if 0 <= x < im.width and 0 <= y < im.height:
        im.putpixel((x, y), tuple(c[:3]) + (255,))


def _hex(s, default):
    try:
        s = s.lstrip("#")
        return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))
    except (ValueError, AttributeError, TypeError):
        return default


def _mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def _brushed(im, x0, y0, x1, y1, base, line, seed=0):
    """Sheet steel: the base colour with fine horizontal brush strokes."""
    _r(im, x0, y0, x1, y1, base)
    for y in range(y0, y1):
        k = (y * 7 + seed) % 5
        if k == 0:
            for x in range(x0 + (y * 3) % 6, x1, 9):
                _px(im, x, y, line)
                _px(im, x + 1, y, line)
                _px(im, x + 2, y, line)
        elif k == 3:
            for x in range(x0 + (y * 5) % 11, x1, 13):
                _px(im, x, y, _mix(base, (255, 255, 255), 0.07))


def _rivet(im, x, y):
    _px(im, x, y, RIVET_L)
    _px(im, x + 1, y, RIVET)
    _px(im, x, y + 1, RIVET)
    _px(im, x + 1, y + 1, RIVET_D)


def _hazard(im, x0, y0, x1, y1):
    """Yellow and black diagonal stripes, 4 px wide."""
    for y in range(y0, y1):
        for x in range(x0, x1):
            _px(im, x, y, HAZ_Y if ((x + y) // 4) % 2 == 0 else HAZ_K)


def _tray(im, x, y):
    """A recessed steel tray (an item slot)."""
    T._bevel(im, x, y, 18, 18, TRAY_TOP, TRAY_BOTTOM, fill=TRAY)
    _px(im, x + 2, y + 2, _mix(TRAY, (0, 0, 0), 0.3))


def _hopper(im, x, y):
    """A steel hopper mouth: a slot with a funnel rim (darker inside, a lighter lip all round)."""
    T._bevel(im, x, y, 18, 18, ROLLER_L, RIVET_D, fill=(58, 64, 72))
    T._bevel(im, x + 2, y + 2, 14, 14, RIVET_D, ROLLER, fill=(28, 31, 36))
    for k in range(3):
        _px(im, x + 8 + k - 1, y + 15, (82, 90, 100))


def _key(im, x, y):
    """A raised steel key (a button)."""
    _r(im, x, y, x + 18, y + 18, KEY_RIM)
    T._bevel(im, x + 1, y + 1, 16, 16, KEY_L, KEY_D, fill=KEY)
    for (dx, dy) in ((3, 3), (13, 3), (3, 13), (13, 13)):
        _px(im, x + dx, y + dy, KEY_D)


def _lamp(im, x, y, accent):
    """An industrial push button: a steel bezel with a round coloured cap and its highlight."""
    _r(im, x, y, x + 18, y + 18, KEY_RIM)
    T._bevel(im, x + 1, y + 1, 16, 16, KEY_L, KEY_D, fill=STEEL_D)
    cx, cy = x + 9, y + 9
    lit, dark = _mix(accent, (255, 255, 255), 0.35), _mix(accent, (0, 0, 0), 0.45)
    for dy in range(-6, 7):
        for dx in range(-6, 7):
            d = dx * dx + dy * dy
            if d <= 36:
                c = accent if d < 25 else dark
                if dx + dy < -4 and d < 20:
                    c = lit
                _px(im, cx + dx - 1 if dx <= 0 else cx + dx - 1, cy + dy - 1, c)
    _px(im, cx - 4, cy - 4, (255, 255, 255))


def _plate(im, x, y, w, label):
    """A small stencilled name plate centred under a cell (Galmuri9, dark letters on a pale plate)."""
    tw = T.text_width(label)
    pw = max(w, tw + 6)
    px0 = x + (w - pw) // 2
    _r(im, px0, y, px0 + pw, y + 11, PLATE_D)
    _r(im, px0, y, px0 + pw - 1, y + 10, PLATE)
    T.text(im, px0 + (pw - tw) // 2, y + 1, label, PLATE_TEXT)


def _belt(im, row, cols):
    """A conveyor belt along the row (cols: the first and last used column): a steel frame, round drums at both
    ends, the rubber band with its cleats between the slots, rollers showing under it. Its slots are drawn as
    places on the belt (a faint square), not trays."""
    y = 17 + 18 * row
    c0, c1 = cols
    x0, x1 = 7 + 18 * c0 - 5, 7 + 18 * (c1 + 1) + 5
    _r(im, x0 - 4, y - 1, x1 + 4, y + 20, EDGE)
    _r(im, x0 - 3, y, x1 + 3, y + 19, STEEL_D)
    for x in range(x0, x1, 7):        # rollers under the band
        _r(im, x, y + 17, x + 4, y + 19, ROLLER)
        _px(im, x + 1, y + 17, ROLLER_L)
    _r(im, x0, y + 1, x1, y + 17, RUBBER)
    for x in range(x0, x1, 3):        # the band's texture
        _px(im, x, y + 1, RUBBER_L)
        _px(im, x + 1, y + 16, RUBBER_D)
    for c in range(c0, c1 + 2):       # cleats between the places
        cx = 7 + 18 * c
        _r(im, cx - 1, y + 1, cx + 1, y + 17, RUBBER_L)
        _r(im, cx, y + 2, cx + 1, y + 16, RUBBER_D)
    for cx in (x0 - 2, x1 + 2):       # the drums at both ends
        for dy in range(0, 18):
            for dx in range(-3, 3):
                if (dx + 0.5) ** 2 / 9 + ((dy - 8.5) / 9) ** 2 <= 1:
                    _px(im, cx + dx, y + 1 + dy, ROLLER if dx < 0 else _mix(ROLLER, (0, 0, 0), 0.35))
        _px(im, cx - 1, y + 9, ROLLER_L)


def _place(im, x, y):
    """A place on the belt: a faint painted square where a box sits."""
    for k in range(2, 16, 2):
        for (px, py) in ((x + k, y + 2), (x + k, y + 15), (x + 2, y + k), (x + 15, y + k)):
            _px(im, px, py, RUBBER_L)


def _note(im, row, label):
    """A line of stencilled text centred in an empty row (a hint printed on the panel)."""
    tw = T.text_width(label)
    x = (W - tw) // 2
    y = 17 + 18 * row + 4
    _r(im, x - 4, y - 2, x + tw + 4, y + 11, PLATE_D)
    _r(im, x - 4, y - 2, x + tw + 3, y + 10, PLATE)
    T.text(im, x, y - 1, label, PLATE_TEXT)


def background(menu, art=None):
    rows = menu["rows"]
    H = T.height(rows)
    im = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    _r(im, 0, 0, W, H, EDGE)
    _brushed(im, 1, 1, W - 1, H - 1, STEEL, STEEL_LINE)
    T._bevel(im, 1, 1, W - 2, H - 2, STEEL_L, STEEL_D)
    for (x, y) in ((0, 0), (1, 0), (0, 1)):
        for (fx, fy) in ((x, y), (W - 1 - x, y), (x, H - 1 - y), (W - 1 - x, H - 1 - y)):
            im.putpixel((fx, fy), (0, 0, 0, 0))
    # the hazard edge under the title
    _r(im, 6, 14, W - 6, 17, EDGE)
    _hazard(im, 7, 14, W - 7, 16)
    for (x, y) in ((3, 3), (W - 5, 3), (3, 18 * rows + 19), (W - 5, 18 * rows + 19)):
        _rivet(im, x, y)

    layout = menu["layout"]
    buttons = set(menu.get("buttons", {}) or {})
    inset = set(menu.get("inset", "") or "")
    lst = menu.get("list")
    lamps = set(menu.get("lamps", "") or "")
    hoppers = set(menu.get("hoppers", "") or "")
    plates = menu.get("plates", {}) or {}
    belt_rows = set(menu.get("belt", []) or [])
    for r in sorted(belt_rows):
        used = [c for c, ch in enumerate(layout[r]) if ch in inset or ch == lst]
        if used:
            _belt(im, r, (min(used), max(used)))
    for r, row in enumerate(layout):
        for c, ch in enumerate(row):
            x, y = 7 + 18 * c, 17 + 18 * r
            if r in belt_rows and ((lst and ch == lst) or ch in inset):
                _place(im, x, y)
            elif ch in hoppers:
                _hopper(im, x, y)
            elif (lst and ch == lst) or ch in inset:
                _tray(im, x, y)
            elif ch in lamps:
                b = menu["buttons"].get(ch, {}) or {}
                _lamp(im, x, y, _hex(b.get("accent", "#3fbf5a"), (63, 191, 90)))
            elif ch in buttons:
                _key(im, x, y)
    # name plates under the buttons that have one (once per letter: under its first cell)
    done = set()
    for r, row in enumerate(layout):
        for c, ch in enumerate(row):
            if ch in plates and ch not in done and r + 1 <= rows:
                done.add(ch)
                _plate(im, 7 + 18 * c - 6, 17 + 18 * r + 18, 30, plates[ch])

    for n in menu.get("notes", []) or []:
        _note(im, n["row"], n["text"])

    # the lower cabinet: the player's inventory
    g = 18 * rows + 23
    _r(im, 4, g, W - 4, H - 4, CABINET_D)
    _brushed(im, 5, g + 1, W - 5, H - 5, CABINET, _mix(CABINET, (0, 0, 0), 0.15), seed=3)
    _r(im, 5, g + 1, W - 5, g + 2, CABINET_L)
    inv = 30 + 18 * rows
    for r in range(3):
        for c in range(9):
            _tray(im, 7 + 18 * c, inv + 18 * r)
    for c in range(9):
        _tray(im, 7 + 18 * c, inv + 58)
    for (x, y) in ((6, H - 8), (W - 8, H - 8)):
        _rivet(im, x, y)
    return im


def write_all():
    """Draws every `theme: factory` menu of the economy pack into its background file."""
    from pathlib import Path
    import yaml
    pack = Path(__file__).resolve().parents[2] / "economy" / "content" / "economy"
    out = []
    for f in sorted((pack / "menus").glob("*.yml")):
        for key, spec in (yaml.safe_load(f.read_text(encoding="utf-8")) or {}).items():
            if not isinstance(spec, dict) or spec.get("theme") != "factory":
                continue
            ns, path = spec["background"].split(":", 1)
            dest = pack / "assets" / ns / "textures" / f"{path}.png"
            dest.parent.mkdir(parents=True, exist_ok=True)
            background(spec).save(dest)
            out.append(dest)
    return out


if __name__ == "__main__":
    import sys
    for p in write_all():
        print(p)
    if len(sys.argv) > 1:   # a preview of them side by side, twice as big
        ims = [Image.open(p) for p in write_all()]
        w = sum(i.width for i in ims) + 8 * len(ims)
        h = max(i.height for i in ims)
        sheet = Image.new("RGBA", (w, h), (30, 30, 30, 255))
        x = 0
        for i in ims:
            sheet.paste(i, (x, 0), i)
            x += i.width + 8
        sheet.resize((w * 2, h * 2), Image.NEAREST).save(sys.argv[1])
