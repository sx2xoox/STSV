"""
Boxes that would flicker, moved apart only where they must (models/factory_line.py, factory_pallets.py, factory_vehicles.py).

Two boxes flicker where a face of one lies in the same plane as a face of the other, both facing the same way, and the
two overlap (model.py's check: "겹침 → 깜빡임"). Growing every box by its own hair stops that but also stops the pack's
face reducer from merging touching faces (no two faces touch any more), and the model goes over the render budget. So:
boxes are queued as drawn and, when the model is baked, only a box that would flicker with one drawn before it grows
(0.06 px, more if it still does); a box standing on the floor keeps its bottom on the floor and lifts it instead.

    m = FlickerFree(name, floor=0, ...)   # then m.box(...) and cyl(m, ...) as with a BModel
"""

from stsv_assets.bake import BModel

GAP = 0.06


def _conflict(a, b):
    """Do boxes a and b (each (lo, hi)) share a face plane, facing the same way, over some area?"""
    for k in range(3):
        o = [i for i in range(3) if i != k]
        for side in (0, 1):
            if abs(a[side][k] - b[side][k]) > 1e-6:
                continue
            if all(min(a[1][i], b[1][i]) - max(a[0][i], b[0][i]) > 1e-6 for i in o):
                return True
    return False


class FlickerFree(BModel):
    """A BModel whose boxes are drawn as given, except one that would flicker with a box drawn before it (see above):
    the boxes wait in a queue and are resolved when the model is baked."""

    def __init__(self, name, **kw):
        super().__init__(name, **kw)
        self._queue = []

    def group(self, g):
        self._queue.append(("__group__", g))
        return self

    def box(self, name, frm, to, paint, faces=None, rotation=None, glow=False, shade=True, **_):
        self._queue.append((name, tuple(frm), tuple(to), paint, dict(faces=faces, rotation=rotation, glow=glow, shade=shade)))
        return self

    def bake(self):
        if self._queue:
            q, self._queue = self._queue, []
            floor = self.floor if self.floor is not None else -1e9
            placed = []
            for item in q:
                if item[0] == "__group__":
                    BModel.group(self, item[1])
                    continue
                name, a, b, paint, kw = item
                lo, hi = list(a), list(b)
                if not kw.get("rotation"):
                    thin = min(b[i] - a[i] for i in range(3)) <= 0.5
                    for step in range(1, 6):
                        if not any(_conflict((lo, hi), p) for p in placed):
                            break
                        e = GAP * step + 0.013 * (len(placed) % 7)
                        lo = [a[i] - e for i in range(3)]
                        hi = [b[i] + e for i in range(3)]
                        if thin:   # a pane or a plate: keep its thickness, move it out a little along its thin axis
                            k = min(range(3), key=lambda i: b[i] - a[i])
                            lo[k], hi[k] = a[k] - e, b[k] - e
                        if a[1] <= floor + 1e-6:
                            lo[1] = a[1] + e   # on the floor: lift the bottom, never under it
                    placed.append((lo, hi))
                BModel.box(self, name, tuple(lo), tuple(hi), paint, **kw)
        super().bake()
