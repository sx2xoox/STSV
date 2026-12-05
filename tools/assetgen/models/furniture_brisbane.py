"""
Brisbane furniture (content/stsv/items/furniture_brisbane_*.yml): thirty pieces of a Queenslander house in Brisbane,
in three groups of ten: the veranda (furniture_brisbane_veranda), the backyard (furniture_brisbane_yard) and the
rooms inside (furniture_brisbane_room). Each group's module builds its pieces; this one gathers them for build.py
and the preview sheets (python3 furniture_preview.py --set brisbane). REAL (the real thing's size) is optional.
"""

from models import furniture_brisbane_room as _room
from models import furniture_brisbane_veranda as _veranda
from models import furniture_brisbane_yard as _yard

PIECES = {**_veranda.PIECES, **_yard.PIECES, **_room.PIECES}
ALL = {k: v[0] for k, v in PIECES.items()}
SIZES = {k: v[1] for k, v in PIECES.items()}
REAL = {**getattr(_veranda, "REAL", {}), **getattr(_yard, "REAL", {}), **getattr(_room, "REAL", {})}
# spinning parts (fan blades): name -> (builder, piece, position); their own models, not pieces
PARTS = {**getattr(_veranda, "PARTS", {}), **getattr(_yard, "PARTS", {}), **getattr(_room, "PARTS", {})}
