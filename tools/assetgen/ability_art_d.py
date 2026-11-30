"""
능력자 대전 icons, worker D's share (the mind-game abilities): 16 x 16 vanilla-style item sprites, each a literal pixel
grid (see ability_art._grid), outlined in the darkest shade of its own colour and lit from the top left. The curse's
icon is also the mark that floats over a cursed foe's head in the game (an item display of stsv:ability_icon_curse),
and the disguise's is the mask its wand throws, so both must read at a glance and small.
"""

# filled at the bottom; defined first so that ability_art importing this module back half-way finds it
ICONS = {}

from ability_art import _grid  # noqa: E402


def icon_gambler(c):
    """A white die turned to show three faces, rose pips: one on top, two on the lit side, three on the shaded side."""
    rows = [
        "................",
        ".......oo.......",
        ".....ooHWoo.....",
        "...ooHWppWWoo...",
        ".ooHWWWppWWWWoo.",
        "oLLWWWWWWWWWWRRo",
        "oLLLLWWWWWWRRRRo",
        "oLqLLLLWWRRRRqRo",
        "oLLLLLLLRRRRRRRo",
        "oLLLLLLLRRRqRRRo",
        "oLLLLLLLRRRRRRRo",
        "oLLLLLqLRqRRRRRo",
        ".ooLLLLLRRRRRoo.",
        "...ooLLLRRRoo...",
        ".....ooLRoo.....",
        ".......oo.......",
    ]
    pal = {"o": "#7a3b4f", "H": "#ffffff", "W": "#fbf4f6", "L": "#eadde2", "R": "#c9b2bb",
           "p": "#e94e77", "q": "#b8204f"}
    return _grid(rows, pal)


def icon_disguise(c):
    """A grinning white mask: happy closed eyes, a wide grin, rosy cheeks."""
    rows = [
        "................",
        ".....oooooo.....",
        "...ooHHWWWWoo...",
        "..oHWWWWWWWwwo..",
        ".oHWWWWWWWWwwso.",
        ".oWWWWWWWWwwwso.",
        ".oWWeeWWWweewso.",
        ".oWeWWeWWewweso.",
        ".oWkkWWWWwwkkso.",
        ".oWWeeeeeeeewso.",
        ".owWWemmmmewsso.",
        "..owwWeeeewsso..",
        "..owwwwwwwwsso..",
        "...owwwwwwsso...",
        "....oossssoo....",
        "................",
    ]
    pal = {"o": "#6b6b6b", "H": "#ffffff", "W": "#f7f4ee", "w": "#e2ddd3", "s": "#bdb6aa",
           "e": "#3a3a40", "m": "#8c2a3c", "k": "#f78aa6"}
    return _grid(rows, pal)


def icon_curse(c):
    """A violet almond eye, wide open, a silver needle through it on the slant: the curse's mark."""
    rows = [
        "...............M",
        "..............NM",
        ".............NM.",
        "....oooooooNM...",
        "..oowwVVVVNMoo..",
        ".owwwVHVVNMsso..",
        "owwwwVVpNMwwsso.",
        "owwwwVVNMVwssso.",
        ".owwwVNMVVsssso.",
        "..oosNMVVVssoo..",
        "....NMoooooo....",
        "...NM...........",
        "..NM............",
        ".NM.............",
        "m...............",
        "................",
    ]
    pal = {"o": "#4a0d5c", "w": "#f3e6f7", "s": "#d4b8de", "V": "#b04cc8", "H": "#ffffff", "p": "#2a0636",
           "N": "#eef3f7", "M": "#6f7c89", "m": "#a9b6c2"}
    return _grid(rows, pal)


def icon_mirror(c):
    """A round hand mirror held up on the slant: a silver rim, cool glass with two bright streaks, a short handle."""
    rows = [
        "........ooooo...",
        "......ooFFFFFoo.",
        ".....oFFGGWggffo",
        ".....oFGGWggggfo",
        ".....oFGWggWggfo",
        ".....oFWggWggdfo",
        ".....oFggWggddfo",
        ".....oFggggdddfo",
        ".....oFfggdddffo",
        "......oofffffoo.",
        ".....Ff.ooooo...",
        "....hk..........",
        "...hk...........",
        "..hk............",
        ".hk.............",
        "ok..............",
    ]
    pal = {"o": "#47525e", "F": "#e6edf0", "f": "#98a6b3", "G": "#d6ecf7", "g": "#8fb8d0", "d": "#5f88a3",
           "W": "#ffffff", "h": "#b8c4ce", "k": "#6f7c89"}
    return _grid(rows, pal)


def icon_vampire(c):
    """A crimson bat, wings spread, red eyes and white fangs, before a pale blood moon."""
    rows = [
        ".....mmmmmm.....",
        "...mmPPPPPPmm...",
        "..mPPPPPPPPpPm..",
        "..mPPPoPPoPpPm..",
        ".o.mPPoRRopPm.o.",
        ".oo.mmoERoEmm.oo",
        ".oLooDRRRRRoooDo",
        "oLLLoRRFRFRRoDDo",
        "oLRRRRRRRRRRRRDo",
        "oRRooRRRRRRDooDo",
        "oRo..oRRRRDo..oo",
        "oo....oRRDo....o",
        "o......oDo......",
        ".......oo.......",
        "................",
        "................",
    ]
    pal = {"o": "#4a070c", "L": "#e04848", "R": "#b71c1c", "D": "#7f1010", "E": "#ffd54a", "F": "#ffffff",
           "m": "#c9a0a0", "P": "#f3e4e4", "p": "#e2c4c4"}
    return _grid(rows, pal)


ICONS.update({"gambler": icon_gambler, "disguise": icon_disguise, "curse": icon_curse, "mirror": icon_mirror, "vampire": icon_vampire})
