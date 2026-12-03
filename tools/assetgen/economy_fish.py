"""
Fishing (economy server): the 104 fish (98 for the rod, 6 떼물고기 only a boat's net brings up from a school), their 16x16 icons, the fish icon font and the content files
made from this one table.

    FISH: id -> (name, habitat, rarity 0..3, min cm, max cm, base price, shape, main colour, second colour, extra)

shape: f fish, l long (eels, catfish, needle fish), p flat or round (flatfish, rays, sunfish, turtles),
c crab / shrimp, q octopus / squid / jellyfish. extra: a few marks (stripes, spots, bill, whisker, lure,
glow, shark, when=night|dawn|dusk|rain|thunder|fullmoon). habitat "fresh" / "salt" = any water of that kind; "school" = a
떼물고기 (no water of its own: the rod never catches it, only a boat's net in a 어군, fish.yml schools).

Writes: icons (ICONS, into economy_icons), economy/content/economy/fish.yml, items/fish.yml, the fish part
of shop.yml (between markers), the codex titles and the fish icon font (economy:fishicon) used in the
catch title.
"""

import json
from pathlib import Path

from PIL import Image

from stsv_assets import palette as P
from stsv_assets.color import rgb_to_oklch
from stsv_assets.pixelart import Canvas

E = "economy:"
RARITY = [  # id, name, colour
    ("common", "흔함", "#ffffff"),
    ("uncommon", "보통", "#55ff55"),
    ("rare", "희귀", "#5aa8ff"),
    ("legend", "전설", "#ffaa00"),
]
HABITATS = {  # id: (name, codex title id, title text)
    "sea": ("바다", "angler_sea", "[바다 낚시꾼]"),
    "deep": ("깊은 바다", "angler_deep", "[심해 사냥꾼]"),
    "warm": ("따뜻한 바다", "angler_warm", "[산호초 탐험가]"),
    "cold": ("차가운 바다", "angler_cold", "[북해의 어부]"),
    "river": ("강", "angler_river", "[강태공의 제자]"),
    "coldriver": ("차가운 강·호수", "angler_coldriver", "[얼음낚시 달인]"),
    "swamp": ("늪", "angler_swamp", "[늪지 사냥꾼]"),
    "mangrove": ("맹그로브", "angler_mangrove", "[갯벌 탐험가]"),
    "jungle": ("정글", "angler_jungle", "[밀림의 낚시꾼]"),
    "cave": ("동굴 지하수", "angler_cave", "[심연의 낚시꾼]"),
    "mushroom": ("버섯 섬", "angler_mushroom", "[포자의 낚시꾼]"),
    "special": ("시간·날씨", "angler_special", "[때를 아는 자]"),
    "school": ("어선", "angler_school", "[선단의 어부]"),
}

FISH = {
    # 바다
    "mackerel": ("고등어", "sea", 0, 25, 45, 10, "f", "#3f6f8a", "#c9d6dc", "stripes"),
    "horse_mackerel": ("전갱이", "sea", 0, 15, 35, 10, "f", "#7f97a3", "#dfe6e8", ""),
    "sardine": ("정어리", "sea", 0, 12, 25, 10, "f", "#4c6f95", "#e0e8ee", "spots"),
    "saury": ("꽁치", "sea", 0, 25, 40, 10, "l", "#3a5f86", "#d8e2ea", "bill"),
    "rockfish": ("우럭", "sea", 1, 20, 45, 28, "f", "#4a4a44", "#8a8678", "spots"),
    "flatfish": ("광어", "sea", 1, 30, 80, 36, "p", "#7a6a50", "#e8e0d0", "spots"),
    "greenling": ("노래미", "sea", 1, 20, 40, 22, "f", "#7a5a3a", "#c8a878", ""),
    "filefish": ("쥐치", "sea", 1, 15, 30, 24, "f", "#a8a070", "#e6e0b8", ""),
    "red_seabream": ("참돔", "sea", 2, 30, 90, 120, "f", "#e0707a", "#f6d0d0", "spots"),
    "yellowtail": ("방어", "sea", 2, 50, 100, 120, "f", "#4a6aa0", "#e8eef4", "stripe1"),
    "hairtail": ("갈치", "sea", 2, 60, 150, 106, "l", "#d6dde4", "#ffffff", ""),
    "bluefin_tuna": ("참다랑어", "sea", 3, 120, 300, 750, "f", "#243a66", "#c8d2dc", ""),
    # 깊은 바다
    "cod": ("대구", "deep", 0, 40, 90, 10, "f", "#8a7a5a", "#e6dcc6", "whisker"),
    "pollack": ("명태", "deep", 0, 30, 60, 10, "f", "#7a7c6a", "#dcdcd0", ""),
    "monkfish": ("아귀", "deep", 1, 40, 100, 42, "p", "#5a4636", "#8a7258", "lure"),
    "black_rockfish": ("볼락", "deep", 1, 15, 30, 24, "f", "#8a5a4a", "#d0a090", ""),
    "skate": ("홍어", "deep", 1, 50, 120, 46, "p", "#8a6a5a", "#e8d8d0", "ray"),
    "croaker": ("민어", "deep", 2, 50, 110, 180, "f", "#9a8a6a", "#ece4d0", ""),
    "octopus": ("문어", "deep", 2, 40, 150, 166, "q", "#b0563a", "#e8a080", ""),
    "giant_squid": ("대왕오징어", "deep", 2, 200, 600, 240, "q", "#c86a5a", "#f0c0b0", "squid"),
    "marlin": ("청새치", "deep", 3, 180, 400, 1560, "f", "#2a3a7a", "#d8e0ee", "bill"),
    "lantern_angler": ("초롱아귀", "deep", 3, 20, 60, 1440, "p", "#2a2a3a", "#7ae0ff", "lure glow"),
    # 따뜻한 바다 (복어는 손질대 재료라 더함: 98종)
    "damselfish": ("자리돔", "warm", 0, 8, 18, 10, "f", "#4a5a7a", "#a0b0c8", ""),
    "clownfish": ("흰동가리", "warm", 0, 6, 12, 12, "f", "#ff7a20", "#ffffff", "bands"),
    "pufferfish": ("복어", "warm", 0, 10, 30, 12, "p", "#d8b84a", "#f4ecd0", "spots"),
    "butterflyfish": ("나비고기", "warm", 1, 10, 20, 24, "p", "#ffd84a", "#ffffff", "bands"),
    "tang": ("쥐돔", "warm", 1, 15, 35, 28, "p", "#2a5ad8", "#ffd84a", ""),
    "lionfish": ("쏠배감펭", "warm", 1, 20, 38, 40, "f", "#c84a3a", "#f6e6d6", "bands"),
    "mahi_mahi": ("만새기", "warm", 2, 60, 150, 150, "f", "#2aa86a", "#f0d84a", "spots"),
    "sunfish": ("개복치", "warm", 2, 100, 300, 226, "p", "#9aa4ae", "#dfe4e8", ""),
    "yellowfin_tuna": ("황다랑어", "warm", 2, 80, 200, 196, "f", "#2a4a7a", "#f0d040", "stripe1"),
    "sailfish": ("돛새치", "warm", 3, 150, 340, 1500, "f", "#1a3a8a", "#8ac0ff", "bill sail"),
    "whale_shark": ("고래상어", "warm", 3, 500, 1200, 1800, "f", "#3a4a5a", "#e8ecf0", "shark spots"),
    # 차가운 바다 (연어는 바닐라 연어: 손질대 재료라 흔함)
    "herring": ("청어", "cold", 0, 20, 40, 10, "f", "#4a6a8a", "#e0e8f0", ""),
    "sandfish": ("도루묵", "cold", 0, 15, 26, 10, "f", "#8a8270", "#e8e2d0", ""),
    "salmon": ("연어", "cold", 0, 50, 100, 10, "f", "#7a8a9a", "#f09a7a", ""),
    "atka_mackerel": ("임연수어", "cold", 1, 30, 50, 24, "f", "#6a6a4a", "#d8d0a8", "bands"),
    "sand_lance": ("양미리", "cold", 1, 10, 20, 18, "l", "#8aa0a8", "#e8f0f2", ""),
    "snow_crab": ("대게", "cold", 2, 20, 40, 180, "c", "#c86a3a", "#f0d0a0", ""),
    "king_crab": ("킹크랩", "cold", 2, 40, 90, 240, "c", "#b03a2a", "#f0a080", "spots"),
    "greenland_shark": ("그린란드상어", "cold", 3, 250, 600, 1650, "f", "#4a5058", "#9aa0a8", "shark"),
    # 강
    "pale_chub": ("피라미", "river", 0, 8, 15, 6, "f", "#8a9aa8", "#e8eef2", "stripe1"),
    "crucian_carp": ("붕어", "river", 0, 10, 35, 10, "f", "#8a7a4a", "#d8c890", ""),
    "carp": ("잉어", "river", 1, 30, 90, 30, "f", "#9a7a3a", "#e0c070", "whisker"),
    "catfish": ("메기", "river", 1, 30, 100, 34, "l", "#4a4a40", "#a8a490", "whisker"),
    "bitterling": ("납자루", "river", 1, 5, 10, 18, "f", "#7a8aa0", "#f0a0a0", ""),
    "mandarin_fish": ("쏘가리", "river", 2, 20, 50, 136, "f", "#a89a5a", "#e8dca0", "spots"),
    "kkeokji": ("꺽지", "river", 2, 10, 20, 90, "f", "#5a6a4a", "#c0c890", "bands"),
    "bagrid_catfish": ("동자개", "river", 2, 15, 30, 84, "l", "#a08a3a", "#e8d890", "whisker"),
    "sturgeon": ("철갑상어", "river", 3, 100, 300, 900, "l", "#5a6470", "#c8ccd0", "plates"),
    "dragon_carp": ("용잉어", "river", 3, 90, 140, 1350, "f", "#e8b020", "#fff0a0", "whisker glow"),
    # 차가운 강·호수
    "smelt": ("빙어", "coldriver", 0, 7, 15, 6, "f", "#b0c8d8", "#f4fafc", ""),
    "lenok": ("열목어", "coldriver", 1, 30, 70, 36, "f", "#7a6a5a", "#e0b0a0", "spots"),
    "dace": ("황어", "coldriver", 1, 25, 45, 24, "f", "#8a8a5a", "#f0a040", "stripe1"),
    "masu_salmon": ("산천어", "coldriver", 2, 20, 40, 114, "f", "#6a7a6a", "#e8c0c8", "spots"),
    "trout": ("송어", "coldriver", 2, 30, 70, 120, "f", "#6a8a6a", "#f0b8a0", "spots"),
    "char": ("곤들매기", "coldriver", 2, 30, 70, 144, "f", "#5a6a7a", "#f08a60", "spots"),
    "taimen": ("타이멘", "coldriver", 3, 100, 200, 1560, "f", "#6a3a2a", "#d88a6a", "spots"),
    # 늪
    "loach": ("미꾸라지", "swamp", 0, 8, 18, 6, "l", "#7a6a4a", "#c8b890", "whisker"),
    "paradise_fish": ("버들붕어", "swamp", 0, 6, 12, 10, "f", "#6a7a5a", "#c8d0a0", "bands"),
    "snakehead": ("가물치", "swamp", 1, 40, 90, 40, "l", "#3a3a2a", "#8a8a6a", "spots"),
    "swamp_eel": ("드렁허리", "swamp", 1, 30, 60, 28, "l", "#7a5a2a", "#d0a860", ""),
    "softshell_turtle": ("자라", "swamp", 2, 15, 40, 166, "p", "#5a6a3a", "#d8d0a0", "turtle"),
    "eel": ("뱀장어", "swamp", 2, 40, 100, 150, "l", "#3a4a3a", "#c0c8a0", ""),
    "giant_snakehead": ("거대 가물치", "swamp", 3, 100, 180, 1440, "l", "#2a2a1a", "#6a6a4a", "spots"),
    # 맹그로브
    "goby": ("망둥어", "mangrove", 0, 8, 20, 10, "f", "#8a8060", "#d8d0b0", "spots"),
    "mudskipper": ("짱뚱어", "mangrove", 1, 10, 20, 28, "f", "#6a6a5a", "#8ad0ff", "spots"),
    "mullet": ("숭어", "mangrove", 1, 30, 70, 24, "f", "#7a8a9a", "#e8eef2", ""),
    "mud_crab": ("머드크랩", "mangrove", 2, 15, 25, 144, "c", "#4a5a3a", "#b0a070", ""),
    "barramundi": ("바라문디", "mangrove", 2, 60, 150, 166, "f", "#8a9aa0", "#e8eef0", ""),
    "king_mudskipper": ("왕짱뚱어", "mangrove", 3, 30, 50, 1260, "f", "#5a5a4a", "#5ad0ff", "spots glow"),
    # 정글
    "guppy": ("구피", "jungle", 0, 3, 6, 10, "f", "#ff8a4a", "#6ac0ff", ""),
    "neon_tetra": ("네온테트라", "jungle", 0, 3, 4, 12, "f", "#2a8aff", "#ff3a3a", "stripe1"),
    "tilapia": ("틸라피아", "jungle", 1, 20, 45, 22, "f", "#8a8a7a", "#d8d8c8", "bands"),
    "angelfish": ("엔젤피시", "jungle", 1, 10, 20, 36, "p", "#e8e0c8", "#3a3a3a", "bands"),
    "piranha": ("피라냐", "jungle", 2, 20, 35, 136, "f", "#7a8a9a", "#e84a3a", ""),
    "discus": ("디스커스", "jungle", 2, 15, 25, 180, "p", "#e86a3a", "#4aa0e0", "bands"),
    "arowana": ("아로와나", "jungle", 3, 60, 120, 1680, "l", "#d8b040", "#f8e8a0", "whisker"),
    "arapaima": ("피라루쿠", "jungle", 3, 200, 450, 1800, "l", "#5a5a4a", "#c84a3a", "spots"),
    # 동굴 지하수
    "cavefish": ("장님물고기", "cave", 0, 6, 12, 10, "f", "#e8d0d0", "#ffffff", "blind"),
    "cave_shrimp": ("동굴 새우", "cave", 0, 4, 8, 10, "c", "#e8c8c0", "#ffffff", "shrimp"),
    "cave_crayfish": ("동굴 가재", "cave", 1, 8, 15, 30, "c", "#c8d8e0", "#ffffff", "shrimp"),
    "moss_minnow": ("이끼 피라미", "cave", 1, 8, 15, 24, "f", "#5a8a3a", "#b8e070", "spots"),
    "crystal_trout": ("수정 송어", "cave", 2, 25, 50, 210, "f", "#a0e0ff", "#f0ffff", "glow"),
    "glow_jellyfish": ("발광 해파리", "cave", 2, 10, 30, 196, "q", "#7ae8ff", "#e0ffff", "jelly glow"),
    "abyssfish": ("심연어", "cave", 3, 80, 160, 1740, "l", "#1a1a2a", "#a050ff", "glow"),
    "petal_carp": ("꽃잎 잉어", "cave", 3, 40, 80, 1500, "f", "#f0a0c8", "#ffffff", "spots"),
    # 버섯 섬
    "spore_goby": ("포자 망둥어", "mushroom", 1, 10, 20, 46, "f", "#9a6a8a", "#d8b8c8", "spots"),
    "mushroom_puffer": ("버섯 복어", "mushroom", 2, 15, 30, 210, "p", "#c83a3a", "#f0e0d0", "spots"),
    "mycelium_ray": ("균사 가오리", "mushroom", 3, 80, 160, 1560, "p", "#8a7a8a", "#d0c0d0", "ray"),
    # 시간·날씨 (fresh / salt = 어느 민물 / 바다에서나)
    "sweetfish": ("은어", "fresh", 1, 15, 30, 30, "f", "#a8b8a0", "#eef4e8", "when=night"),
    "pike_conger": ("갯장어", "salt", 1, 60, 150, 36, "l", "#6a6a5a", "#d8d0c0", "when=night"),
    "golden_crucian": ("황금 붕어", "fresh", 2, 20, 40, 180, "f", "#f0c030", "#fff4b0", "when=dawn glow"),
    "sunset_bream": ("노을 도미", "salt", 2, 30, 70, 166, "f", "#f07a4a", "#ffd0a0", "when=dusk"),
    "rainbow_trout": ("무지개송어", "fresh", 2, 30, 70, 150, "f", "#6a8a7a", "#f08ab0", "when=rain stripe1"),
    "moonlight_ray": ("달빛 가오리", "salt", 3, 80, 200, 1440, "p", "#5a6ab0", "#e0e8ff", "when=night ray glow"),
    "thunder_catfish": ("천둥 메기", "fresh", 3, 100, 250, 1560, "l", "#4a4a60", "#f0e04a", "when=thunder whisker"),
    "moon_goldfish": ("달 금붕어", "fresh", 3, 15, 40, 1500, "f", "#f8e0a0", "#ffffff", "when=fullmoon glow"),
    # 떼물고기 (2026-11 어군 조업): 배의 그물이 어군에서만 올림, 낚싯대로는 안 잡힘. 항구에서 멀수록 비싼 것 (fish.yml schools.bands)
    "anchovy": ("멸치", "school", 0, 5, 15, 6, "f", "#6f8ea8", "#e6eef4", "stripe1"),
    "squid": ("오징어", "school", 0, 20, 40, 12, "q", "#c89a7a", "#f2dccb", "squid"),
    "spanish_mackerel": ("삼치", "school", 1, 50, 100, 22, "f", "#4a6a8a", "#d8e2ea", "spots"),
    "flying_fish": ("날치", "school", 1, 20, 35, 28, "f", "#2f5a8a", "#e0e8f0", "sail"),
    "skipjack": ("가다랑어", "school", 1, 40, 80, 40, "f", "#2a3448", "#c8d0da", "stripes"),
    "school_tuna": ("참치", "school", 2, 80, 180, 90, "f", "#26365a", "#d0d8e2", "stripe1"),
}
COLOUR_GROUPS = {  # 낚시대회 색깔 종목 (fish.yml colors / color): the main colour of each fish's picture

 "red": "red_seabream octopus giant_squid black_rockfish clownfish lionfish snow_crab king_crab taimen guppy discus petal_carp mushroom_puffer sunset_bream salmon",
 "yellow": "filefish pufferfish butterflyfish dragon_carp arowana golden_crucian moon_goldfish carp bagrid_catfish mandarin_fish yellowfin_tuna",
 "blue": "mackerel sardine saury yellowtail bluefin_tuna marlin damselfish tang sailfish herring neon_tetra moonlight_ray glow_jellyfish crystal_trout whale_shark spanish_mackerel flying_fish school_tuna",
 "silver": "horse_mackerel hairtail sunfish sand_lance pale_chub smelt mullet barramundi sweetfish cavefish cave_shrimp cave_crayfish angelfish piranha sturgeon greenland_shark bitterling char pollack tilapia anchovy",
 "brown": "flatfish greenling cod monkfish skate croaker sandfish atka_mackerel crucian_carp lenok dace loach swamp_eel goby spore_goby mycelium_ray squid",
 "green": "mahi_mahi kkeokji masu_salmon trout paradise_fish softshell_turtle eel mud_crab moss_minnow rainbow_trout",
 "dark": "rockfish lantern_angler catfish snakehead giant_snakehead abyssfish arapaima thunder_catfish mudskipper king_mudskipper pike_conger skipjack",
}
COLOUR = {f: g for g, s in COLOUR_GROUPS.items() for f in s.split()}
COLOUR_NAMES = {"red": "붉은", "yellow": "노란", "blue": "푸른", "silver": "은빛", "brown": "갈색", "green": "초록", "dark": "검은"}

VANILLA = {"cod": "minecraft:cod", "salmon": "minecraft:salmon", "pufferfish": "minecraft:pufferfish"}
FINDS = {"red_seabream", "bluefin_tuna", "sturgeon"}   # items of the jobs step (finds, 손질대 inputs): their icons stay


def q_for(base):
    """A sell line's q from its base price: the one ladder shop.yml uses for every line (BalanceTest R10)."""
    for limit, q in ((3, 128), (6, 64), (15, 32), (50, 16), (150, 8), (500, 4), (1000, 2)):
        if base < limit:
            return q
    return 1


def extra(fid):
    return set(FISH[fid][9].split())


def when(fid):
    for e in extra(fid):
        if e.startswith("when="):
            return e[5:]
    return None


def group(fid):
    """Codex group: the habitat, or "special" for the time and weather fish."""
    return "special" if when(fid) else FISH[fid][1]


# ------------------------------------------------------------------------------------------------
# Icons
# ------------------------------------------------------------------------------------------------

def mat(hexcol, lift=0.0):
    """A palette material made from a colour (its lightness in the middle of the ramp)."""
    name = f"hx_{hexcol[1:]}_{int(lift * 100)}"
    if name not in P.MATERIALS:
        rgb = tuple(int(hexcol[i:i + 2], 16) for i in (1, 3, 5))
        L, C, h = rgb_to_oklch(rgb)
        P.MATERIALS[name] = (h, C / 1.5, min(0.9, max(0.3, L + lift)), 0.34, 5, False)
    return name


def _fish(c, fid, a, b, x):
    """Standard fish lying corner to corner like vanilla cod: tail top right, head bottom left."""
    stout = 3.6 if "sail" not in x else 3.0
    c.poly([(9.5, 6.5), (14.6, 1.0), (15, 5.2), (12.6, 7.2), (14.8, 10.2), (11, 8.8)], a, 0, normal=(0.35, 0.1, 1), lo=1, hi=3)
    if "sail" in x:
        c.poly([(4, 10), (6, 2.5), (11, 3), (8, 7)], a, 1, normal=(-0.2, -0.7, 0.7), lo=1, hi=3)
    else:
        c.poly([(4.5, 8.5), (7.5, 4), (9.5, 4.5), (6, 9)], a, 1, normal=(-0.3, -0.7, 0.6), lo=1, hi=3)
    c.tube([(3.4, 12.4), (6.6, 9.2), (10.4, 5.4)], [2.2, stout, 2.1], b, 2, flat=0.9, lo=1, hi=4)
    c.tube([(2.9, 11.7), (6.0, 8.5), (9.8, 4.8)], [1.4, 2.4, 1.3], a, 3, flat=0.9, lo=1, hi=4)
    c.poly([(6, 12.6), (8.5, 14.5), (9.4, 12.4)], a, 1, normal=(0.4, 0.6, 0.7), lo=1, hi=2)
    if "bill" in x:
        c.line(0, 15, 3, 12, a, 1, z=4)
    if "stripes" in x:
        c.dots([(5, 8), (6, 7), (7, 6), (8, 5), (6, 9), (8, 7)], a, 1, z=4)
    if "stripe1" in x:
        c.line(4, 11, 10, 5, b, 4, z=4)
    if "bands" in x:
        for (x0, y0) in ((4, 9), (7, 6)):
            c.line(x0, y0, x0 + 3, y0 + 3, "snow", 2, z=4)
    if "spots" in x:
        c.dots([(5, 8), (8, 6), (7, 9), (9, 7)], a, 1, z=4)
    if "shark" in x:
        c.poly([(6, 7), (8, 2), (9, 6)], a, 4, normal=(0, -0.6, 0.8), lo=1, hi=2)
    if "whisker" in x:
        c.dots([(1, 13), (2, 14)], a, 1, z=5)
    if "blind" not in x:
        c.put(3, 11, "roe", 0).put(4, 10, "snow", 2)


def _long(c, fid, a, b, x):
    c.poly([(12, 4), (15, 0.6), (14.6, 3.6), (13.4, 5.2)], a, 0, normal=(0.4, -0.2, 1), lo=1, hi=3)
    c.tube([(1.8, 14.0), (4.2, 11.6), (8, 7.8), (12.4, 3.6)], [0.9, 1.9, 2.1, 1.0], b, 1, flat=0.95, lo=1, hi=4)
    c.tube([(1.4, 13.4), (3.8, 11.0), (7.6, 7.2), (12.0, 3.0)], [0.6, 1.2, 1.4, 0.6], a, 2, flat=0.95, lo=1, hi=4)
    if "plates" in x:
        c.dots([(3, 10), (5, 8), (7, 6), (9, 4), (11, 2)], "pearl", 3)
    if "spots" in x:
        c.dots([(5, 9), (8, 6), (10, 4)], a, 1, z=4)
    if "whisker" in x:
        c.dots([(0, 13), (1, 15)], a, 1, z=5)
    if "bill" in x:
        c.line(0, 15, 1, 14, a, 1, z=5)
    c.put(3, 12, "roe", 0)


def _flat(c, fid, a, b, x):
    if "ray" in x:
        c.poly([(1, 7), (8, 1), (15, 7), (8, 12)], a, 1, normal=(-0.3, -0.5, 0.9), lo=1, hi=4)
        c.line(8, 12, 12, 15, a, 1, z=2)
        c.dots([(6, 6), (10, 6)], b, 3, z=3)
        return
    if "turtle" in x:
        c.ellipse(8, 8.5, 5.6, 5.0, a, 1, lo=1, hi=4, gloss=0.7)
        c.ellipse(8, 2.6, 1.6, 1.6, b, 0, lo=1, hi=3)
        for (px, py) in ((2.5, 5), (13.5, 5), (3, 12.5), (13, 12.5)):
            c.ellipse(px, py, 1.4, 1.2, b, 0, lo=1, hi=3)
        c.dots([(6, 7), (10, 7), (8, 10)], b, 2, z=3)
        return
    if "lure" in x:   # anglers: big round head, a light on a stalk
        c.ellipse(7.5, 9.5, 5.6, 4.6, a, 1, lo=1, hi=4, gloss=0.6)
        c.poly([(12, 9), (15.4, 6.5), (15.4, 12.5)], a, 0, normal=(0.4, 0, 1), lo=1, hi=3)
        c.line(5, 5, 6, 2, a, 1, z=2)
        c.put(7, 1, b, 4).put(6, 1, b, 3).put(7, 2, b, 3)
        c.line(3, 11, 8, 11, "snow", 3, z=3)
        c.put(5, 8, "roe", 0)
        return
    # round fish seen from the side: tall body, small tail
    c.poly([(11.5, 8), (15.4, 4.5), (15.4, 11.5)], a, 0, normal=(0.4, 0, 1), lo=1, hi=3)
    c.ellipse(7.5, 8, 5.4, 5.8 if "bands" in x or fid in ("sunfish", "discus", "angelfish", "tang") else 4.4, b, 1, lo=1, hi=4, gloss=0.75)
    c.ellipse(7, 6.6, 4.2, 3.0, a, 2, lo=1, hi=4, gloss=0.75)
    if "bands" in x:
        c.line(6, 3, 6, 13, a, 1, z=3)
        c.line(9, 3, 9, 13, a, 1, z=3)
    if "spots" in x:
        c.dots([(5, 9), (8, 10), (10, 7), (7, 5)], a, 1, z=3)
    c.put(3, 7, "roe", 0).put(4, 6, "snow", 2)


def _crab(c, fid, a, b, x):
    if "shrimp" in x:
        c.tube([(3, 4), (7, 7.5), (9.5, 11), (12.5, 13)], [1.4, 2.4, 2.0, 1.0], a, 1, flat=0.8, lo=1, hi=4)
        for k in range(3):
            c.line(6 + k * 2, 9 + k, 4 + k * 2, 13 + k // 2, a, 1, z=0)
        c.line(3, 4, 0, 1, a, 1, z=2)
        c.line(4, 3, 3, 0, a, 1, z=2)
        if fid == "cave_crayfish":
            c.ellipse(2.5, 7, 1.6, 1.2, a, 2, lo=1, hi=3)
            c.ellipse(6.5, 2.5, 1.6, 1.2, a, 2, lo=1, hi=3)
        c.put(4, 5, "roe", 0)
        return
    for k in range(3):
        c.line(3 - k, 9 + k * 2, 0, 9 + k * 2 + 2, a, 1, z=0)
        c.line(12 + k, 9 + k * 2, 15, 9 + k * 2 + 2, a, 1, z=0)
    c.ellipse(8, 9.5, 5.4, 3.8, a, 1, lo=1, hi=4, gloss=0.7)
    c.ellipse(8, 10.6, 3.6, 2.0, b, 2, lo=1, hi=3)
    for (cx, cy) in ((3, 4.5), (13, 4.5)):
        c.ellipse(cx, cy, 2.2, 1.8, a, 2, lo=1, hi=4, gloss=0.7)
    if "spots" in x:
        c.dots([(6, 8), (10, 8), (8, 7)], b, 3, z=3)
    c.put(6, 7, "roe", 0).put(10, 7, "roe", 0)


def _squid(c, fid, a, b, x):
    if "jelly" in x:
        c.ellipse(8, 5.5, 5.4, 4.2, a, 2, lo=1, hi=4, gloss=0.6, dome=1.2)
        for k in range(5):
            xx = 4 + k * 2
            c.line(xx, 9, xx + (1 if k % 2 else -1), 15, b, 2, z=1)
        return
    if "squid" in x:
        c.poly([(5, 1), (11, 1), (8, -1.5)], a, 2, normal=(0, -0.6, 0.8), lo=1, hi=3)
        c.tube([(8, 1.5), (8, 6.5)], [3.0, 3.2], a, 2, flat=0.8, lo=1, hi=4)
        for k in range(5):
            xx = 4.5 + k * 1.75
            c.line(int(xx), 9, int(xx + (k - 2) * 0.6), 15, a, 1, z=1)
        c.put(6, 6, "roe", 0).put(10, 6, "roe", 0)
        return
    c.ellipse(8, 5.2, 5.0, 4.4, a, 2, lo=1, hi=4, gloss=0.7)
    for k in range(6):
        xx = 3 + k * 2
        c.line(xx, 9, xx + (k - 2.5) * 0.8, 14.5, a, 1, z=1)
    c.dots([(5, 4), (11, 4), (8, 2)], b, 3, z=3)
    c.put(6, 7, "roe", 0).put(10, 7, "roe", 0)


DRAW = {"f": _fish, "l": _long, "p": _flat, "c": _crab, "q": _squid}


def icon(fid):
    name, hab, rar, lo, hi, price, shape, c1, c2, x = FISH[fid]
    ex = set(x.split())
    c = Canvas()
    a, b = mat(c1), mat(c2)
    # one dark outline in the fish's own hue for every part: a pale belly's own darkest step is about
    # slot grey, so the lower edge of the fish would vanish in the inventory
    ink = (mat(c1, -0.45), 0)
    for m in (a, b, "snow", "pearl"):
        c.ink[m] = ink
    DRAW[shape](c, fid, a, b, ex)
    im = c.render()
    if "glow" in ex:   # a faint pale rim of light around glowing fish
        px = im.load()
        out = Image.new("RGBA", im.size, (0, 0, 0, 0))
        for y in range(16):
            for xx in range(16):
                if px[xx, y][3] == 0 and any(0 <= xx + dx < 16 and 0 <= y + dy < 16 and px[xx + dx, y + dy][3] > 0
                                              for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                    r, g, b2 = (int(c2[i:i + 2], 16) for i in (1, 3, 5))
                    out.putpixel((xx, y), (r, g, b2, 110))
        out.alpha_composite(im)
        im = out
    return im


def picture(fid):
    """The fish's icon: hand-drawn in fish_art.py for species the templates cannot give, else the template."""
    import fish_art
    art = fish_art.ICONS.get(fid)
    return art() if art else icon(fid)


ICONS = {fid: (lambda f=fid: picture(f)) for fid in FISH if fid not in VANILLA and fid not in FINDS}


def all_icons():
    """Every fish's picture: the finds keep their goods icons, the vanilla three are drawn here too (for the title font)."""
    import economy_goods as GO
    return {fid: (GO.ICONS[fid]() if fid in FINDS else picture(fid)) for fid in FISH}


def _hex(h, a=255):
    return (int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16), a)


def icon_font(assets: Path, icons):
    """economy:fishicon: every fish icon as a glyph (16 px shown at 8, so 32 GUI px in a title)."""
    ids = list(FISH)
    cols = 16
    rows = (len(ids) + cols - 1) // cols
    sheet = Image.new("RGBA", (cols * 16, rows * 16), (0, 0, 0, 0))
    chars = []
    for r in range(rows):
        row = ""
        for c in range(cols):
            k = r * cols + c
            if k < len(ids):
                sheet.alpha_composite(icons[ids[k]], (c * 16, r * 16))
                row += chr(0xE000 + k)
            else:
                row += "\u0000"
        chars.append(row)
    sheet.save(assets / "economy/textures/font/fishicon.png")
    font = {"providers": [{"type": "bitmap", "file": "economy:font/fishicon.png", "ascent": 7, "height": 8, "chars": chars}]}
    (assets / "economy/font/fishicon.json").write_text(json.dumps(font, ensure_ascii=True))


# ------------------------------------------------------------------------------------------------
# Content files
# ------------------------------------------------------------------------------------------------

# fish.yml trap / pen (통발, 가두리: TrapSpec in the plugin; the parity model reads them too): written as they are
TRAP_LINES = [
    "# 통발 (economy:fish_trap): 물속(물 한 칸 이상)에 놓는 가구. minutes 분마다 그 물의 흔함·보통 물고기를 하나씩 모음 (전설은 없고 희귀는",
    "# 드물게). storage 만큼 차면 멈추니 자주 비워 줘야 함 (우클릭으로 꺼내기). 어부는 jobs.yml trap-speed 만큼 빨리 돌고, trap-uncommon ·",
    "# trap-rare 만큼 더 좋은 것을 낚음. 자기 땅이나 야생에만 놓을 수 있고, 한 청크에 통발·가두리를 합쳐 per-chunk 개까지.",
    "# 놓인 동안 따로 돌지 않음: 우클릭·회수할 때 지난 시간만큼 한꺼번에 셈 (storage 를 넘지 않으니 오래 비워 둬도 계산은 짧음).",
    "trap:",
    "  minutes: 15          # 한 마리 모으는 시간 (어부 Lv1 약 11분 · Lv30 7.5분)",
    "  storage: 24          # 안에 쌓이는 수. 가득 차면 멈춤 (어부 Lv30 약 3시간 · 다른 직업 6시간: 밤새 놓아 두면 가득)",
    "  uncommon: 0.25       # 보통 물고기 비율 (어부는 trap-uncommon 을 더함). 나머지는 흔함",
    "  rare: 0.003          # 희귀 확률 (어부는 trap-rare 를 더함)",
    "  per-chunk: 8         # 한 청크에 놓을 수 있는 통발·가두리 수",
    "# 가두리 (economy:fish_pen): 물속에 놓는 큰 어장. 잡은 물고기(흔함·보통, 한 종류)를 seed 마리 이상 넣고 생선 사료를 넣어 두면",
    "# minutes 분마다 growth 비율(적어도 한 마리)만큼 불어남 (capacity 까지, 한 번에 사료 하나). 사료가 없으면 멈춤.",
    "# 우클릭(빈손): keep 마리를 남기고 꺼냄 · 웅크리고 우클릭: 전부 꺼냄 (다른 물고기로 바꿀 때). 물고기·사료를 들고 우클릭: 넣기",
    "pen:",
    "  minutes: 60          # 한 번 불어나는 시간 (어부는 trap-speed 만큼 빨리)",
    "  capacity: 32         # 들어가는 물고기 수",
    "  feed: 16             # 넣어 둘 수 있는 사료 수",
    "  growth: 0.25         # 한 번에 늘어나는 비율 (16마리 -> 20마리)",
    "  keep: 16             # 꺼낼 때 남기는 수 (번식용)",
    "  seed: 2              # 처음 넣을 때 필요한 수",
    "  per-chunk: 2         # 한 청크에 놓을 수 있는 가두리 수 (통발과 합쳐서도 trap.per-chunk 까지)",
]

# fish.yml net (원양 조업: NetSpec in the plugin): written as they are
NET_LINES = [
    "# 어획 상자 (3.66.0 의 원양 조업): 3.67.0 부터 그물은 상자가 아니라 물고기 낱마리를 올립니다 (코어 content/stsv/vehicle_tools.yml 의 net).",
    "# 아래는 이미 어창에 들어 있는 상자를 항구 하역장에서 팔 수 있게 남겨 둔 값입니다 (그 상자를 올린 배의 어창에서만, 웅크리고 어창 우클릭).",
    "# 새 상자는 더 나오지 않으니, 상자가 다 팔린 뒤에는 이 묶음을 지워도 됩니다.",
    "net:",
    "  zones:               # from: 가장 가까운 항구에서 이만큼(블록) 떨어진 곳부터 · value: 위판 값 (G, 상자 하나) · weight: 어창에서의 무게",
    "    coast: { name: \"연안\", from: 0, item: economy:catch_coast, value: 100, weight: 10 }",
    "    near: { name: \"근해\", from: 600, item: economy:catch_near, value: 160, weight: 10 }",
    "    far: { name: \"원양\", from: 2000, item: economy:catch_far, value: 220, weight: 10 }",
    "  boats:               # 그 배의 그물이 닿는 가장 먼 바다 (코어 탈것 아이템 id)",
    "    stsv:fishing_boat: coast",
    "    stsv:coastal_boat: near",
    "    stsv:trawler: far",
    "  crew-bonus: 0.08     # 같이 탄 사람 한 명마다 상자가 이만큼 더 올라옴 (그물을 같이 걷음: 5명이면 +40%)",
    "  crew-max: 5          # 여기까지만 셈",
]


# fish.yml schools (어군 조업: SchoolSpec / SchoolModule in the plugin): written as they are
SCHOOL_LINES = [
    "# 어군 조업 (README \"어군 조업\"): 바다 위에 물고기 떼(어군)가 생기고, 그물(배의 고물)이 떼 안(radius 칸)에서 내려가 있으면",
    "# 그물이 걷힐 때마다 그 떼의 떼물고기(아래 habitat: school, 낚싯대로는 안 잡힘)를 한 번에 여러 마리 어창에 올림. 떼는 남은 양이 줄다가",
    "# 다 잡으면 흩어지고 다른 곳에 새로 생김. 떼 밖에서는 예전 그물(그 물의 흔함·보통 한 마리)대로. 그물을 걷는 때(평균 net.seconds)와",
    "# 한 자리 몫(net.spot, 48칸 안)은 코어 content/stsv/vehicle_tools.yml 그대로. 떼는 저장되지 않음 (재시작하면 새로 생김).",
    "schools:",
    "  enabled: true",
    "  max-per-world: 8          # 한 월드에 동시에 있는 떼의 최대",
    "  spawn-every: 30           # 이만큼(초)마다 한 월드에 떼 하나를 만들어 봄 (최대보다 적을 때)",
    "  lifetime: 1500            # 떼가 남아 있는 시간 (초). 지나면 저절로 흩어짐",
    "  radius: 8                 # 떼의 반지름 (칸): 그물이 이 안에 있으면 떼에서 잡힘",
    "  spawn-distance: [48, 144] # 배에 탄 사람에게서 이만큼 떨어진 곳에 생김 (불러와 있는 청크에서만: 청크를 불러오지 않음)",
    "  harbour-distance: [64, 400]   # 또는 사람이 있는 항구 하역장에서 이만큼",
    "  apart: 64                 # 다른 떼, 10분 안에 다 잡혀 흩어진 떼와 이만큼은 떨어져 생김 (그 자리는 그물의 한 자리 몫이 다 찼음)",
    "  biomes: [ocean]           # 떼가 생기는 바이옴 (이름에 이 글자가 들어가는 것: ocean = 모든 바다). 큰 강도 넣으려면 river",
    "  see-day: 64               # 떼(물이 끓고 물고기가 튀고 갈매기가 돎)가 보이는 거리 (낮, 칸)",
    "  see-night: 32             # 밤",
    "  xp-value: 100             # 그물로 떼에서 잡은 값(기준가 G) 이만큼마다 어부 경험치 = 통발 물고기 한 마리 (jobs.yml fisher xp trap)",
    "  sizes: { small: \"작은 떼\", medium: \"보통 떼\", big: \"큰 떼\" }",
    "  size-cuts: [4000, 8000]   # 떼에 남은 값(기준가 × 마릿수, G)이 이만큼 아래면 작은 떼 · 보통 떼, 그 위는 큰 떼",
    "  board-range: 2000         # 항구 어황판이 알려 주는 떼 (그 항구에서 이만큼 안)",
    "  board-lines: 6            # 어황판에 적는 떼 수 (가까운 것부터)",
    "  compass: [\"북쪽\", \"북동쪽\", \"동쪽\", \"남동쪽\", \"남쪽\", \"남서쪽\", \"서쪽\", \"북서쪽\"]",
    "  # 가장 가까운 항구 하역장에서의 거리로 나뉜 바다 (from 칸부터): 멀수록 큰 떼(value: 새 떼에 든 값, 기준가 G), 비싼 떼물고기",
    "  # (fish: 뽑힐 비율), 그물 한 번에 더 (bonus: 배의 haul × bonus). 그 월드에 항구가 없으면 첫 바다",
    "  bands:",
    "    near: { name: \"앞바다\", from: 0, bonus: 1.0, value: [2000, 4000], fish: { anchovy: 6, squid: 3, spanish_mackerel: 1 } }",
    "    mid: { name: \"먼바다\", from: 400, bonus: 1.2, value: [5000, 9000], fish: { squid: 3, spanish_mackerel: 3, flying_fish: 3, skipjack: 1 } }",
    "    far: { name: \"원양\", from: 1200, bonus: 1.4, value: [8000, 14000], fish: { flying_fish: 2, skipjack: 5, school_tuna: 3 } }",
    "  # 배마다 (코어 탈것 아이템 id). detect: 어군 탐지기 거리 (0 = 없음, 눈으로만) · show: direction 방향만 · distance 방향과 거리 ·",
    "  # full 방향 · 거리 · 떼 크기 · 어종 (떼 위에서는 모두 남은 양까지) · haul: 그물 한 번에 떼에서 올리는 값 (기준가 G, × 바다의 bonus,",
    "  # 그 떼물고기 값으로 마릿수를 셈, 한 번에 64마리까지). 수입 셈은 README \"어군 조업\": 쉬지 않고 떼를 찾아 털면 기준가로",
    "  # 통통배 시간당 약 3.2만 G (어부 Lv20 낚싯대 한 시간과 같음) · 연안 어선 약 8만 · 트롤 어선 약 15.6만",
    "  boats:",
    "    stsv:raft: { detect: 0, haul: 120 }",
    "    stsv:rowboat: { detect: 0, haul: 200 }",
    "    stsv:fishing_boat: { detect: 150, show: direction, haul: 400 }",
    "    stsv:coastal_boat: { detect: 300, show: distance, haul: 540 }",
    "    stsv:trawler: { detect: 500, show: full, haul: 600 }",
]

def write_content(pack: Path, icons):
    rar_ids = [r[0] for r in RARITY]
    out = ["# 낚시. 바닐라처럼 찌가 물에 잠길 때 우클릭하면 낚아 올림 (늦으면 놓침). 무엇이 걸릴지는 아래 물고기 중에서:",
           "# 그 물(서식지)과 때(시간·날씨)에 사는 것, 등급은 아래 확률로.",
           "# 희귀·전설이 걸릴 확률은 jobs.yml 어부의 finds.chance (직업이 아니면 outsider), 그중 전설이 legend-share.",
           "# 낚은 물고기에는 크기가 없음 (모두 겹쳐지고 값도 같음). size 는 낚시대회에서만 쓰는 글자 크기 (대어·작은 고기·무게 합계 종목).",
           "# color 는 낚시대회 색깔 종목의 색 묶음 (아래 colors).",
           "# 물고기 그림·이 파일은 tools/assetgen/economy_fish.py 가 만듭니다.",
           "",
           "legend-share: 0.05     # 희귀·전설 입질 중 전설 비율",
           "pearl: 0.15            # 바다에서 희귀가 걸렸을 때 진주가 나올 확률",
           "pearl-river: 0.15      # 강(차가운 강·얼어붙은 강 포함)에서 희귀가 걸렸을 때 진주(민물 진주)가 나올 확률. 늪·정글·동굴 물은 없음",
           "# 입질까지 기다리는 시간은 바닐라 그대로 (5~30초, 미끼(Lure) 한 단계마다 5초 덜, 그다음 물고기가 찌까지 1~4초).",
           "# 어부는 jobs.yml 어부 bite 만큼 기다리는 시간이 줄어듦.",
           ""] + TRAP_LINES + [""] + NET_LINES + [""] + SCHOOL_LINES + [
           "",
           "rarities:"]
    for (rid, name, colour) in RARITY:
        out.append(f'  {rid}: {{ name: "{name}", color: "{colour}" }}')
    out += ["", "# 낚시대회 색깔 종목: 물고기 그림의 주된 색으로 묶음 (모든 물고기에 color 가 하나씩)", "colors:"]
    for cid, cname in COLOUR_NAMES.items():
        out.append(f'  {cid}: "{cname}"')
    out += ["", "# 도감 묶음: 다 잡으면 칭호", "groups:"]
    for gid, (name, tid, _) in HABITATS.items():
        out.append(f'  {gid}: {{ name: "{name}", title: economy:{tid} }}')
    out += ["", "# habitat: sea, deep, warm, cold, river, coldriver, swamp, mangrove, jungle, cave, mushroom, fresh (민물 어디나), salt (바다 어디나),",
            "#   school (떼물고기: 배의 그물이 어군에서만 올림, 낚싯대 · 통발 · 가두리로는 안 됨)",
            "# when: night, dawn, dusk, rain, thunder, fullmoon",
            "species:"]
    for fid, (name, hab, rar, lo, hi, price, shape, c1, c2, x) in FISH.items():
        parts = [f'name: "{name}"', f"habitat: {hab}", f"rarity: {rar_ids[rar]}", f"size: [{lo}, {hi}]", f"price: {price}", f"shape: {shape}"]
        if fid in VANILLA:
            parts.append(f"item: {VANILLA[fid]}")
        w = when(fid)
        if w:
            parts.append(f"when: {w}")
        parts.append(f"color: {COLOUR[fid]}")
        out.append(f"  {fid}: {{ {', '.join(parts)} }}")
    (pack / "fish.yml").write_text("\n".join(out) + "\n", encoding="utf-8")

    items = ["# 낚시로 잡는 물고기 (fish.yml). 참돔·참다랑어·철갑상어는 items/jobs.yml, 대구·연어·복어는 바닐라.", ""]
    for fid, (name, hab, rar, lo, hi, price, shape, c1, c2, x) in FISH.items():
        if fid in VANILLA or fid in FINDS:
            continue
        hname = HABITATS[group(fid)][0] if group(fid) in HABITATS else hab
        items += [f"{fid}:", "  material: paper", f'  name: "<{RARITY[rar][2]}>{name}"',
                  f'  lore: ["<gray>{hname} · {RARITY[rar][1]}"]', f"  texture: {fid}", ""]
    (pack / "items" / "fish.yml").write_text("\n".join(items).rstrip() + "\n", encoding="utf-8")

    shop = (pack / "shop.yml").read_text(encoding="utf-8")
    # the 수산물 category of the 판매 side (sell.fish.items)
    start, end = "      # ── 낚시 (fish.yml, economy_fish.py 가 씀)\n", "      # ── 낚시 끝\n"
    lines = [start]
    for fid, (name, hab, rar, lo, hi, price, shape, c1, c2, x) in FISH.items():
        if fid in VANILLA or fid in FINDS:
            continue
        q = q_for(price)
        lines.append(f"      economy:{fid}: {{ base: {price}, q: {q}, job: fisher }}   # {name}\n")
    lines.append(end)
    block = "".join(lines)
    if start not in shop:
        raise ValueError("shop.yml: the 낚시 markers are missing from sell.fish.items")
    shop = shop[:shop.index(start)] + block + shop[shop.index(end) + len(end):]
    (pack / "shop.yml").write_text(shop, encoding="utf-8")

    titles = (pack / "titles" / "titles.yml").read_text(encoding="utf-8")
    marker = "# ── 도감 (economy_fish.py 가 씀)\n"
    tail = ""
    if marker in titles:
        rest = titles[titles.index(marker) + len(marker):]
        nxt = rest.find("\n#")   # the next part of titles.yml (a comment line after the codex block) stays as it is
        tail = rest[nxt + 1:] if nxt >= 0 else ""
        titles = titles[:titles.index(marker)]
    titles += marker
    for gid, (name, tid, text) in HABITATS.items():
        titles += f'{tid}:\n  name: "<#7fd8ff>{text}"\n  description: "도감: {name} 물고기를 모두 잡음"\n  category: codex\n'
    titles += 'master_angler:\n  name: "<gradient:#7fd8ff:#ffd36a><b>[강태공]</b></gradient>"\n  description: "도감: 물고기를 모두 잡음"\n  category: codex\n'
    (pack / "titles" / "titles.yml").write_text(titles + tail, encoding="utf-8")


def sheet(path, icons, cols=14, scale=4):
    from PIL import ImageDraw, ImageFont
    font = ImageFont.truetype("/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc", 13)
    ids = list(FISH)
    cw, ch = 16 * scale + 22, 16 * scale + 22
    rows = (len(ids) + cols - 1) // cols
    out = Image.new("RGBA", (cols * cw + 10, rows * ch + 10), (46, 48, 56, 255))
    d = ImageDraw.Draw(out)
    for k, fid in enumerate(ids):
        x, y = 5 + (k % cols) * cw, 5 + (k // cols) * ch
        d.rectangle([x, y, x + 16 * scale, y + 16 * scale], fill=(139, 139, 139, 255))
        out.alpha_composite(icons[fid].resize((16 * scale, 16 * scale), Image.NEAREST), (x, y))
        d.text((x, y + 16 * scale + 2), FISH[fid][0], fill=_hex(RARITY[FISH[fid][2]][2])[:3], font=font)
    out.save(path)
