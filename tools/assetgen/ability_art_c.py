"""
능력자 대전 icons, worker C's share (농부 대지술사 중력술사 수호자 광부): 16 x 16 vanilla-style item sprites like
ability_art.py's ICONS (a literal pixel grid each, painted by ability_art._grid), picked up by ability_art.py.
"""

# defined before the import below, so ability_art (which imports this module) finds it whichever is imported first
ICONS = {}

from ability_art import _grid  # noqa: E402


def icon_farmer(c):
    """A sickle: a steel crescent with a bright inner edge on a short wooden handle, a green vine wound round it."""
    return _grid([
        "................",
        "....oooooo......",
        "..oolllllmmo....",
        ".olee.....emdo..",
        ".oo.......emdo..",
        "..........emdo..",
        "..........emdo..",
        ".........emdo...",
        "........emdo....",
        "......xXXo......",
        ".....xXXo.......",
        "....acbgG.......",
        ".Ggacb..........",
        "..avb...........",
        ".acbG...........",
        ".bb.............",
    ], {"o": "#2c3a24", "l": "#dfe6ea", "m": "#a9b4bc", "d": "#6c7880", "e": "#ffffff",
        "x": "#4f3519", "X": "#8a6436", "a": "#6b4a26", "c": "#a37a46", "b": "#3c2810",
        "g": "#7cb342", "G": "#b5e07a", "v": "#4f8a2a"})


def icon_earth(c):
    """Three stone pillars bursting out of a clod of earth, amber light in the cracks of the tallest."""
    return _grid([
        ".......oo.......",
        "......ohdo......",
        "......ohdo......",
        ".....ohmddo.....",
        ".....ohmado.....",
        ".o...ohamdo...o.",
        "oho..ohmado..oho",
        "ohdo.ohmado.ohdo",
        "ohdo.ohAmdo.ohdo",
        "ohdo.ohmado.ohdo",
        "ohdo.ohmmdo.ohdo",
        "ohdooohmmdooohdo",
        "oGgGGgGGgGGgGGgo",
        "odmdmmdmmdmmdmdo",
        ".oddmdddadddmdo.",
        "..oooooooooooo..",
    ], {"o": "#3e2b1a", "d": "#6b4c2e", "m": "#a0784a", "h": "#d9b07a", "a": "#ff9b2e", "A": "#ffd27a",
        "g": "#5b8f2c", "G": "#8fcf4f"})


def icon_gravity(c):
    """A violet gravity orb lit from the top left, a dark-edged ring tilted round it, motes drawn in."""
    return _grid([
        "................",
        "..............m.",
        "................",
        ".m...oooooo.....",
        "....o344222o....",
        "...o34422222orrr",
        "...o33222222o..R",
        "..ro32222221o.Rk",
        ".r.o22222211oRk.",
        "R..o22222111Rk..",
        "kR.o2222111Rk...",
        ".kRRo2211RRk....",
        "..kkRRRRRkk.....",
        "....kkkkk....m..",
        "..m.............",
        "................",
    ], {"o": "#2a1450", "1": "#4a2785", "2": "#7e57c2", "3": "#a684e8", "4": "#f1eaff",
        "R": "#d7c4ff", "r": "#8c6fd1", "k": "#2a1450", "m": "#b9a0f0"})


def icon_guardian(c):
    """A heater shield: steel rim, blue field lit on the left, a white cross and a gold boss."""
    return _grid([
        "................",
        "..oooooooooooo..",
        "..oSSSSSSSSSSo..",
        "..oSBBBwWbbbto..",
        "..oSBBBwWbbbto..",
        "..oSwwwGgwwWto..",
        "..oSWWWghWWWto..",
        "..oSBBBwWbbnto..",
        "..oSBBBwWbbnto..",
        "...oSBBwWbnto...",
        "...oSBBwWbnto...",
        "....oSBwWnto....",
        ".....oSwWto.....",
        "......oSto......",
        ".......oo.......",
        "................",
    ], {"o": "#1d3a63", "S": "#c9d3df", "t": "#6d7888", "B": "#5c9ded", "b": "#3a78c8", "n": "#2a5a9e",
        "w": "#f2f6ff", "W": "#c3cfe0", "G": "#ffe7a0", "g": "#cf9a30", "h": "#9a6f1c"})


def icon_miner(c):
    """A miner's pick: a curved steel head honed bright at both points, on a handle with a tan leather grip."""
    return _grid([
        "................",
        "................",
        "......ooooo.....",
        "....oollllmmoo..",
        "...ow.oooommmdo.",
        "...o.....XHmmdo.",
        "........XHh.mdo.",
        ".......acb..mdo.",
        "......acb...mdo.",
        ".....acb....mwo.",
        "....tTu......o..",
        "...tTu..........",
        "..tTu...........",
        ".acb............",
        ".bb.............",
        "................",
    ], {"o": "#2b2e36", "l": "#e6ebf0", "m": "#a8b0bd", "d": "#6a7280", "w": "#ffffff",
        "X": "#5a5e68", "H": "#8b909b", "h": "#c4c9d2",
        "a": "#6b4a26", "c": "#a37a46", "b": "#3c2810", "t": "#7a6548", "T": "#c4ad8a", "u": "#5a4a33"})


ICONS.update({"farmer": icon_farmer, "earth": icon_earth, "gravity": icon_gravity, "guardian": icon_guardian, "miner": icon_miner})
