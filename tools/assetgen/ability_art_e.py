"""
능력자 대전 icons, worker E's share: 16 x 16 vanilla-style item sprites, each a literal pixel grid (see ability_art._grid),
outlined in the darkest shade of its own colour and lit from the top left: 유성술사 meteor, 천검 skyblade, 불사조 phoenix,
용소환사 dragon, 환영술사 illusion. Picked up by ability_art.py (ICONS).
"""

# filled at the bottom; defined first so that ability_art importing this module back half-way finds it
ICONS = {}

from ability_art import _grid  # noqa: E402


def icon_meteor(c):
    """A pink star streaking down to the lower left, its tail burning out behind it, two small stars in the night."""
    rows = [
        "..o...........cc",
        ".oWo.........cbc",
        "..o.........cbbc",
        "...........cbab.",
        "..........cbaab.",
        ".....o...cbaabc.",
        ".....o..cbaaab..",
        "....oPocbaaab...",
        "...oPSPaaaab....",
        ".ooPSWSPaab.....",
        "oPPSWWWSPPo.....",
        ".ooPSWSPoo......",
        "...oPSPo.....s..",
        "....oPo.....sWs.",
        ".....o.......s..",
        ".....o..........",
    ]
    pal = {"o": "#a3164a", "P": "#ff6f91", "S": "#ffc2d1", "W": "#ffffff", "s": "#ffd3de",
           "a": "#ff6f91", "b": "#d6436c", "c": "#8a1538"}
    return _grid(rows, pal)


def icon_skyblade(c):
    """A long sword of light on the slant, a gold guard, a blue grip."""
    rows = [
        ".............ooo",
        "............oHWo",
        "...........oHWbo",
        "..........oHWbo.",
        ".........oHWbo..",
        "........oHWbo...",
        "...oo..oHWbo....",
        "...oYooHWbo.....",
        "....oYHWbo......",
        ".....oYYo.......",
        "....ohoYYo......",
        "...oho.oYgo.....",
        "..oho...ogo.....",
        ".oho.....o......",
        "oPo.............",
        "oo..............",
    ]
    pal = {"o": "#1f4f86", "H": "#ffffff", "W": "#d6ecff", "b": "#90caf9", "Y": "#ffd54a", "g": "#c79a1e",
           "h": "#3d7cc9", "P": "#ffd54a"}
    return _grid(rows, pal)


def icon_phoenix(c):
    """A phoenix rising: wings of flame raised high, a bright head, a burning forked tail."""
    rows = [
        "o..............o",
        "oo............oo",
        "oYo....oo....oyo",
        "oYyo..oYYo..oyro",
        "oYyOo.oYeo.oOyro",
        ".oYyOooOOooOyro.",
        ".oYyyOOOOOOyyro.",
        "..oYyyOOOOyyro..",
        "...ooyyOOyyoo...",
        ".....ooOOoo.....",
        "......oYOo......",
        ".....oYyOro.....",
        "....oYyoOyro....",
        "....oyo.oOro....",
        "...oyo...oro....",
        "...oo.....oo....",
    ]
    pal = {"o": "#7a1f0e", "r": "#d84a26", "O": "#ff6a2b", "y": "#ffb347", "Y": "#ffe7a1", "e": "#7a1f0e"}
    return _grid(rows, pal)


def icon_dragon(c):
    """A green dragon's head in profile facing left, jaws open on a burst of fire, bone horns swept back."""
    rows = [
        "...........ko...",
        "..........kBo.ko",
        ".........kBo.kBo",
        ".......ookBookBo",
        ".....ooHGGGGkBo.",
        "...ooHGGGGeGGGo.",
        ".ooHGGGGGGGGGGo.",
        "oHGGGGGGGGGGGGo.",
        "oDDoTDTDooDGGGo.",
        ".oYYYyyyyYoGGGo.",
        "YYyyyyyYooGGGGo.",
        ".YY..ooHGGGGGDo.",
        ".....oTDTGGGGo..",
        "......oDDDDDDo..",
        ".......oooooo...",
        "................",
    ]
    pal = {"o": "#173f1c", "H": "#7ccf6f", "G": "#43a047", "D": "#2b6e30", "e": "#ffd54a", "T": "#f4f1e0",
           "B": "#e8e0c2", "k": "#8a8062", "Y": "#ffe7a1", "y": "#ff8a2b"}
    return _grid(rows, pal)


def icon_illusion(c):
    """A lilac figure standing in front, two dimmer copies of it a step behind on either side, a sparkle."""
    rows = [
        ".............s..",
        "..gggg......sWs.",
        ".gQqqqg.gggg.s..",
        ".gqqqqggQqqqg...",
        ".gqqqoooogqqg...",
        "..ggoLPPPoqg....",
        ".ggqoPPPPogggg..",
        "gQqqoPPPDoqqqqg.",
        "gqqoooPPoooqqqg.",
        "gqoLPPPPPPDoqqg.",
        "gqoPPPPPPPDoqqg.",
        "gqoPPPPPPDDoqqg.",
        "gqoPPPPPPDDoqg..",
        ".goPPPPPDDDog...",
        "..oPPPPDDDDo....",
        "..oooooooooo....",
    ]
    pal = {"o": "#6a3a80", "L": "#f6e3fa", "P": "#ce93d8", "D": "#a565b8",
           "g": "#5a3a74", "q": "#8a5cb0", "Q": "#a77cc8", "s": "#ecd2f2", "W": "#ffffff"}
    return _grid(rows, pal)


ICONS.update({"meteor": icon_meteor, "skyblade": icon_skyblade, "phoenix": icon_phoenix, "dragon": icon_dragon, "illusion": icon_illusion})
