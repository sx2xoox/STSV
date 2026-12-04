"""Inventory icons of the Brisbane furniture: the three groups' icons together (build.py, the preview sheets)."""

import furniture_icons_brisbane_room as _room
import furniture_icons_brisbane_veranda as _veranda
import furniture_icons_brisbane_yard as _yard

ICONS = {**_veranda.ICONS, **_yard.ICONS, **_room.ICONS}
