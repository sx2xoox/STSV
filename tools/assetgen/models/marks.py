"""
Painted detail for the factory's display models (models/factory_line.py, factory_pallets.py): what used to be its own
little box (a label, a tape line, a drawer front, the caps of a crate of bottles) painted onto the box it sits on, so
the model stays inside the render budget (docs/ART_STYLE.md, 렌더 예산) and keeps the look.

    marks(Rule("side", y=(0.3, 0.7), x=(0.1, 0.5), paint=("paper", 2)), Rule("up", x=(0.4, 0.6), paint=("clay", 4)))

A rule's ranges are fractions of the box along that axis (0 = its low end, 1 = its high end); (a, b, n) splits the
axis in n equal cells and takes a .. b of each cell (a row of bottle caps, drawer fronts). The first rule that holds
for a texel paints it; none, and the paint's own pattern shows.
"""

SIDES = ("north", "south", "east", "west")


def _f(c, q):
    span = c.hi[q] - c.lo[q]
    return 0.5 if span <= 1e-6 else (c.p[q] - c.lo[q]) / span


class Rule:
    def __init__(self, faces, paint, x=None, y=None, z=None):
        self.faces = SIDES if faces == "side" else (("up",) if faces == "up" else (None if faces == "all" else tuple(faces)))
        if hasattr(paint, "ramp"):          # a Paint: its ramp and step
            paint = (paint.ramp, paint.base)
        self.paint, self.r = paint, (x, y, z)

    def holds(self, c):
        if self.faces is not None and c.face not in self.faces:
            return False
        for q, r in enumerate(self.r):
            if r is None:
                continue
            f = _f(c, q)
            if len(r) == 3:
                f = (f * r[2]) % 1.0
            if not (r[0] <= f < r[1]):
                return False
        return True


def marks(*rules):
    def decal(c):
        for r in rules:
            if r.holds(c):
                return r.paint
        return None
    return decal
