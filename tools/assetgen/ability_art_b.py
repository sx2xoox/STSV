"""
능력자 대전 icons, worker B's share (see ability_art.py): 16 x 16 vanilla-style item sprites, one per ability,
each a literal pixel grid painted by ability_art._grid (outlined in the object's own darkest shade, lit from the top left).

    angler   a barbed steel fish hook on its line, water drops flung off it
    courier  a taped kraft parcel with a label, speed streaks behind it
    wind     a mint tornado narrowing to the ground, white wind streaks in it
    shadow   a scythe of shadow with a glowing violet inner edge on a dark shaft
    builder  a wooden mallet with iron bands, head up on a diagonal handle
"""

# defined before the import below, so ability_art (which imports this module) finds it whichever is imported first
ICONS = {}

from ability_art import _grid  # noqa: E402


def icon_angler(c):
    """A barbed steel fish hook, gold whipping at the top of the shank, its line running off to the top right."""
    return _grid([
        "...............w",
        "..............w.",
        ".....B.......w..",
        ".........gZYg...",
        "...1.....gYgg...",
        "..141....1431...",
        "..1431...1431.B.",
        "..14331..1431.b.",
        "..143221.1431...",
        "..1431.1.1431...",
        "..1431...1431..B",
        "..1431...1421..b",
        "..14311111321...",
        "..14333333221...",
        "...122222221....",
        "....1111111.....",
    ], {"1": "#203c52", "2": "#3f6f8f", "3": "#7fb3d1", "4": "#d6efff", "w": "#e4eaee",
        "g": "#8a6418", "Y": "#cf9a30", "Z": "#ffd86b", "b": "#3fa7d6", "B": "#8fd6f2"})


def icon_courier(c):
    """A kraft parcel seen from above the front left: gold tape over the top and down the front, a red-topped label."""
    return _grid([
        "................",
        "................",
        "......oooooooooo",
        ".....ohhhTThhhho",
        "....ohhhTThhhhdo",
        "...ohhhTThhhhddo",
        "...olllTtllllddo",
        "ss.olmmTtmmmmddo",
        "...olmmTtmmmmddo",
        ".ssolmmTtmrrrddo",
        "...olmmTtmwwwddo",
        "ss.olmmTtmwkwddo",
        "...onnnUunnnnDo.",
        "...ooooooooooo..",
        "................",
        "................",
    ], {"o": "#5a3814", "h": "#e8c48a", "l": "#d1a463", "m": "#b88748", "n": "#9c6f38", "d": "#87592c",
        "D": "#6e4620", "T": "#fff0bd", "t": "#e0b84c", "U": "#d9c27f", "u": "#b8922f",
        "r": "#e53935", "w": "#fbf8f0", "k": "#9a9a9a", "s": "#f2d27a"})


def icon_wind(c):
    """A mint tornado: bands of wind narrowing to a point on the ground, white streaks on their lit side."""
    return _grid([
        "................",
        "...oooooooooo...",
        ".oowwwllllmmmoo.",
        "oddmmmmmmmmmdddo",
        ".ooodmmmmmddooo.",
        "...owwlllmmmo...",
        "...odmmmmmddo...",
        "....oowllmdo....",
        ".....odmmmdo....",
        "......owlmo.....",
        "......odmdo.....",
        ".......wldo.....",
        ".......odo......",
        "......olo.......",
        ".....odo........",
        ".....oo.........",
    ], {"o": "#2f8a69", "d": "#57c49a", "m": "#9be7c4", "l": "#d2f8e6", "w": "#ffffff"})


def icon_shadow(c):
    """A crescent scythe blade of shadow with a glowing violet inner edge, on a long dark shaft."""
    return _grid([
        "................",
        ".....ooooooo....",
        "...oosmmmmmmoo..",
        "..osmmlllllmmXo.",
        ".osmleeeeeeeoXXo",
        ".osle.....acbo..",
        "osle.....acb....",
        "ose.....acb.....",
        "oo.....acb......",
        "......acb.......",
        ".....acb........",
        "....acb.........",
        "...acb..........",
        "..acb...........",
        ".acb............",
        ".bb.............",
    ], {"o": "#1c1430", "s": "#2e2447", "m": "#4a3b75", "l": "#6f5fae", "e": "#c7bcf0",
        "X": "#9a8fc4", "a": "#3b2d55", "c": "#6d5d99", "b": "#1c1430"})


def icon_builder(c):
    """A wooden building mallet, iron bands round both ends of its head, swung up on a diagonal handle."""
    return _grid([
        "......ollo......",
        ".....ommIIo.....",
        "....odmIIllo....",
        ".....oIImmllo...",
        "......odmmmlIo..",
        ".......odmmIIlo.",
        "........odIImlo.",
        "........aoImmo..",
        ".......acbodo...",
        "......acb..o....",
        ".....acb........",
        "....acb.........",
        "...acb..........",
        "..acb...........",
        ".acb............",
        "acb.............",
    ], {"o": "#4f3519", "d": "#8a6436", "m": "#b38b5d", "l": "#dcbc8c", "I": "#7d8290",
        "a": "#6b4a26", "c": "#a37a46", "b": "#3c2810"})


ICONS.update({"angler": icon_angler, "courier": icon_courier, "wind": icon_wind, "shadow": icon_shadow, "builder": icon_builder})
