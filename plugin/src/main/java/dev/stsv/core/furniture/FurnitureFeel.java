package dev.stsv.core.furniture;

import org.bukkit.Material;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * How a piece of furniture feels to handle: its sounds and break particles by what it is made of (inferred from the
 * item's id and name: a 석등 is stone, a 냉장고 metal, a 방석 cloth...), the two-hit break guard, and why a placement
 * was refused. Plain logic, no world access.
 */
public final class FurnitureFeel {

    private FurnitureFeel() {}

    /** What a piece is made of: its place / hit / break sounds and the block its break crumbs look like. */
    enum Kind {
        WOOD("wood", Material.OAK_PLANKS),
        STONE("stone", Material.STONE),
        METAL("metal", Material.IRON_BLOCK),
        CLOTH("wool", Material.WHITE_WOOL),
        GLASS("glass", Material.GLASS);

        /** sound keys (minecraft:block.&lt;group&gt;.place / hit / break): names, so no registry is needed to load this */
        final String place, hit, broken;
        final Material crumbs;

        Kind(String group, Material crumbs) {
            this.place = "minecraft:block." + group + ".place";
            this.hit = "minecraft:block." + group + ".hit";
            this.broken = "minecraft:block." + group + ".break";
            this.crumbs = crumbs;
        }
    }

    /** Words in an item's id or name, checked in this order (the first kind with a match wins; none: wood). */
    private static final List<Map.Entry<Kind, List<String>>> WORDS = List.of(
            Map.entry(Kind.GLASS, List.of("glass", "유리", "쇼케이스", "showcase", "찬장", "aquarium", "어항", "bottle")),
            Map.entry(Kind.METAL, List.of("iron", "metal", "steel", "stove", "fridge", "freezer", "microwave", "kettle",
                    "_tv", "radio", "phone", "machine", "fan", "rebar", "postbox", "ramen", "cooker", "forge", "still",
                    "press", "drumfire", "worklight", "tablet", "sign", "lamp", "철", "냉장", "냉동", "난로",
                    "곤로", "주전자", "양은", "기계", "선풍기", "전화", "라디오", "온수기", "전자레인지", "대장간", "가로등")),
            Map.entry(Kind.STONE, List.of("stone", "rock", "marble", "brick", "cement", "briquette", "pond", "jangdok",
                    "pot", "neko", "tea_set", "sake", "돌", "석등", "대리석", "연탄", "시멘트", "장독", "화분", "도자기")),
            Map.entry(Kind.CLOTH, List.of("tatami", "zabuton", "futon", "noren", "kimono", "sofa", "cushion", "bed",
                    "blanket", "curtain", "rug", "carpet", "cloth", "hanger", "parasol", "wagasa", "chochin", "andon",
                    "shoji", "fusuma", "scroll", "kotatsu", "scarecrow", "방석", "이불", "소파", "쿠션", "침대", "커튼",
                    "깔개", "다다미", "빨랫줄", "고타츠", "허수아비", "우산", "조끼")));

    /** What a piece is made of, from its item id (path) and plain name. */
    static Kind kindOf(String id, String name) {
        String text = ((id == null ? "" : id) + " " + (name == null ? "" : name)).toLowerCase(Locale.ROOT);
        for (Map.Entry<Kind, List<String>> e : WORDS) {
            for (String w : e.getValue()) if (text.contains(w)) return e.getKey();
        }
        return Kind.WOOD;
    }

    // ------------------------------------------------------------------------------------------
    // Breaking: a sneak-hit, or a second hit on the same piece within BREAK_WINDOW ticks
    // ------------------------------------------------------------------------------------------

    /** Ticks a second hit on the same piece may come after the first to break it (about a second). */
    static final long BREAK_WINDOW = 22;

    /** Hits that did not break a piece yet: per player, the piece and the tick. */
    static final class BreakGuard {
        private record Hit(UUID piece, long tick) {}

        private final Map<UUID, Hit> hits = new HashMap<>();

        /** A hit on a piece: true = it breaks now (sneaking, or the second hit in time); false = it only cracks. */
        boolean hit(UUID player, UUID piece, long tick, boolean sneaking) {
            Hit last = hits.remove(player);
            if (sneaking || last != null && last.piece.equals(piece) && tick - last.tick <= BREAK_WINDOW && tick >= last.tick) return true;
            hits.put(player, new Hit(piece, tick));
            return false;
        }

        void forget(UUID player) {
            hits.remove(player);
        }

        void clear() {
            hits.clear();
        }
    }

    // ------------------------------------------------------------------------------------------
    // Placement: why it did not go there
    // ------------------------------------------------------------------------------------------

    /** Why a piece could not go somewhere (null in a plan that fits). */
    public enum Refusal {
        /** above or below the world */
        HEIGHT("furniture.refuse-height"),
        /** a block, another piece or a piece's cell is in the way */
        NO_ROOM("furniture.refuse-room"),
        /** a player, mob, armor stand or vehicle stands where a barrier would go */
        ENTITY("furniture.refuse-entity"),
        /** someone's land, a protected area */
        PROTECTED("furniture.refuse-protected");

        final String message;

        Refusal(String message) {
            this.message = message;
        }
    }

    /**
     * The reason a placement is refused, most telling first: a cell out of the world, a cell taken, someone in the
     * way, then the land (asked last, only when it physically fits). null: it may go there.
     */
    static Refusal refusal(boolean outOfWorld, boolean cellTaken, boolean entityInWay, boolean mayBuild) {
        if (outOfWorld) return Refusal.HEIGHT;
        if (cellTaken) return Refusal.NO_ROOM;
        if (entityInWay) return Refusal.ENTITY;
        if (!mayBuild) return Refusal.PROTECTED;
        return null;
    }
}
