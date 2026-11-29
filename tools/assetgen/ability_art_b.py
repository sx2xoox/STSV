"""
능력자 대전 icons, worker B's share (see ability_art.py): 32 x 32 pixel art, outlined, one per ability.

    angler   a barbed harpoon hook on its line, jerked out of a splash
    courier  a taped parcel flying with speed streaks behind it
    wind     a whirl of mint wind round a feather
    shadow   a scythe blade of shadow with a glowing violet edge, wisps trailing
    builder  a timber wall going up, a mallet over it
"""

import math

# defined before the import below, so ability_art (which imports this module) finds it whichever is imported first
ICONS = {}

from PIL import Image, ImageDraw  # noqa: E402

from ability_art import _hex, _mix, outline  # noqa: E402


def _new():
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    return im, ImageDraw.Draw(im)


def icon_angler(c):
    """A steel harpoon hook with two barbs on a taut white line, water drops flung off it, a splash below."""
    im, d = _new()
    # the splash: a blue crown of water at the bottom
    for (x, y, r) in ((9, 27, 3), (15, 28, 4), (22, 27, 3)):
        d.ellipse([x - r, y - r * 0.6, x + r, y + r * 0.6], fill=_hex("#3fa7d6"))
    d.polygon([(6, 27), (8, 20), (10, 26)], fill=_hex("#8fd6f2"))
    d.polygon([(20, 26), (23, 19), (25, 27)], fill=_hex("#8fd6f2"))
    # the line from the top right
    d.line([(29, 1), (17, 9)], fill=_hex("#e4eaee"), width=1)
    # the shank, the bend and the point
    steel, light = _hex("#5a6d80"), _hex("#dfe9f1")
    d.line([(17, 8), (17, 20)], fill=steel, width=3)
    d.arc([8, 13, 20, 25], 0, 180, fill=steel, width=3)
    d.line([(9, 19), (9, 13)], fill=steel, width=3)
    d.polygon([(7, 14), (9, 8), (12, 14)], fill=light)
    d.polygon([(10, 16), (13, 18), (10, 13)], fill=steel)
    d.line([(16, 9), (16, 18)], fill=light, width=1)
    d.rectangle([15, 6, 19, 8], fill=_hex("#cf9a30"))
    for (x, y) in ((24, 13), (27, 17), (5, 6), (22, 6)):
        d.ellipse([x - 1, y - 1.5, x + 1, y + 1.5], fill=_hex("#8fd6f2"))
    d.point([(9, 9)], fill=_hex("#ffffff"))
    return outline(im)


def icon_courier(c):
    """A kraft parcel with gold tape and a label, tilted as it flies, speed streaks behind."""
    im, d = _new()
    for (y, x0) in ((10, 1), (15, 0), (20, 2)):
        d.line([(x0, y), (x0 + 7, y)], fill=_hex("#f2d27a"), width=2)
    box = Image.new("RGBA", (20, 18), (0, 0, 0, 0))
    b = ImageDraw.Draw(box)
    b.rectangle([0, 0, 19, 17], fill=_hex("#b88748"))
    b.rectangle([0, 0, 19, 4], fill=_hex("#cfa25e"))
    b.line([(0, 4), (19, 4)], fill=_hex("#7d5229"))
    b.rectangle([8, 0, 11, 17], fill=_hex("#e0b84c"))
    b.line([(9, 0), (9, 17)], fill=_hex("#fff0bd"))
    b.rectangle([13, 8, 18, 14], fill=_hex("#fbf8f0"))
    b.rectangle([13, 8, 18, 9], fill=_hex("#e53935"))
    for y in (11, 13):
        b.line([(14, y), (17, y)], fill=_hex("#38383c"))
    b.rectangle([2, 7, 3, 12], fill=_hex("#e53935"))
    b.rectangle([5, 7, 6, 12], fill=_hex("#e53935"))
    box = box.rotate(12, resample=Image.NEAREST, expand=True)
    im.alpha_composite(box, (32 - box.width - 1, (32 - box.height) // 2))
    return outline(im)


def icon_wind(c):
    """A mint tornado: bands of wind narrowing to the ground, white streaks, two leaves caught up in it."""
    im, d = _new()
    shades = ("#2f8a69", "#57c49a", "#9be7c4", "#d2f8e6")
    for k in range(9):
        t = k / 8
        y = 4 + t * 23
        r = 13 - t * 10.5
        cx = 16 + math.sin(t * 3.2) * 2.5
        d.ellipse([cx - r, y - 2.2, cx + r, y + 2.2], fill=_hex(shades[k % 4 if k % 2 else 1]))
        d.arc([cx - r, y - 2.2, cx + r, y + 2.2], 200, 330, fill=_hex("#ffffff"), width=1)
    for (x, y, col) in ((5, 14, "#5faf6a"), (26, 20, "#7cc47a")):
        d.polygon([(x - 2, y), (x, y - 2), (x + 2, y), (x, y + 2)], fill=_hex(col))
    for (x, y) in ((2, 8), (29, 11), (27, 3)):
        d.line([(x, y), (x + 2, y)], fill=_hex("#ffffff"))
    return outline(im)


def icon_shadow(c):
    """A great crescent scythe blade of shadow with a glowing violet inner edge, on a dark shaft trailing smoke."""
    im, d = _new()
    for (x, y, r) in ((6, 27, 2.5), (9, 29, 2), (4, 23, 1.5)):
        d.ellipse([x - r, y - r, x + r, y + r], fill=_hex("#3b2d55", 210))
    d.line([(6, 30), (21, 4)], fill=_hex("#2a1f3d"), width=3)
    d.line([(7, 30), (22, 4)], fill=_hex("#504274"), width=1)
    # the blade: an outer ellipse minus an inner one, kept to the upper left of the shaft's head
    outer, inner = Image.new("L", (32, 32), 0), Image.new("L", (32, 32), 0)
    ImageDraw.Draw(outer).ellipse([1, 2, 41, 28], fill=255)
    ImageDraw.Draw(inner).ellipse([5, 7, 41, 29], fill=255)
    edge = Image.new("L", (32, 32), 0)
    ImageDraw.Draw(edge).ellipse([4, 6, 42, 29], fill=255)
    keep = Image.new("L", (32, 32), 0)
    ImageDraw.Draw(keep).polygon([(0, 0), (22, 0), (22, 6), (0, 18)], fill=255)
    from PIL import ImageChops
    blade = ImageChops.multiply(ImageChops.subtract(outer, inner), keep)
    rim = ImageChops.multiply(ImageChops.subtract(edge, inner), blade)
    im.paste(_hex("#2e2447"), (0, 0), blade)
    im.paste(_hex("#5b4b8a"), (0, 0), ImageChops.subtract(blade, ImageChops.multiply(ImageChops.subtract(outer, edge), blade)))
    im.paste(_hex("#c7bcf0"), (0, 0), rim)
    d.rectangle([19, 2, 23, 6], fill=_hex("#2a1f3d"))
    d.point([(22, 3)], fill=_hex("#f1ecff"))
    return outline(im)


def icon_builder(c):
    """A timber wall half built, posts at the ends, and a mallet swung over it."""
    im, d = _new()
    plank, dark, post = _hex("#b38b5d"), _hex("#7c5a33"), _hex("#e3cc9f")
    for row, y in enumerate((26, 21, 16)):
        x0, x1 = (3, 28) if row < 2 else (3, 17)
        d.rectangle([x0, y - 4, x1, y], fill=plank)
        d.line([(x0, y), (x1, y)], fill=dark)
        for x in range(x0 + 5 + row * 3, x1, 8):
            d.line([(x, y - 4), (x, y)], fill=dark)
    d.rectangle([2, 11, 4, 27], fill=post)
    d.rectangle([27, 16, 29, 27], fill=post)
    # the mallet, head up and tilted, about to come down on the unfinished row
    head = Image.new("RGBA", (14, 8), (0, 0, 0, 0))
    h = ImageDraw.Draw(head)
    h.rectangle([0, 0, 13, 7], fill=_hex("#ccab7c"))
    h.rectangle([2, 0, 3, 7], fill=_hex("#40444f"))
    h.rectangle([10, 0, 11, 7], fill=_hex("#40444f"))
    h.rectangle([0, 1, 0, 6], fill=_hex("#848b9e"))
    h.rectangle([13, 1, 13, 6], fill=_hex("#848b9e"))
    head = head.rotate(-25, resample=Image.NEAREST, expand=True)
    d.line([(26, 13), (19, 3)], fill=_hex("#ab966f"), width=2)
    im.alpha_composite(head, (16, 0))
    for (x, y) in ((19, 13), (22, 11), (24, 14)):
        d.point([(x, y)], fill=_mix(_hex("#e6d3a8"), (255, 255, 255), 0.5))
    return outline(im)


ICONS.update({"angler": icon_angler, "courier": icon_courier, "wind": icon_wind, "shadow": icon_shadow, "builder": icon_builder})
