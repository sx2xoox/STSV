package dev.stsv.economy.accessory;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 장신구 분해: what an accessory turns into (accessories.yml dismantle.*), whether a new one is dismantled on the spot (자동 분해),
 * and the player's 자동 분해 setting as it is stored. Pure (unit-tested); AccessoryModule does the items, the screen and the log.
 */
public final class Dismantle {

    private Dismantle() {}

    /** What dismantling gives: 장신구 조각 and 단련석. */
    public record Yield(int fragments, int stones) {
        public static final Yield NONE = new Yield(0, 0);

        public Yield plus(Yield o) {
            return new Yield(fragments + o.fragments, stones + o.stones);
        }
    }

    /** Where a new accessory comes from: only drops and boxes (장신구 상자 · 용궁 상자) are ever dismantled automatically. */
    public enum Source { DROP, BOX, OTHER }

    /** One accessory: its grade's fragments, and half (stones-back, rounded down) of the stones its enhance steps cost. */
    public static Yield of(AccessorySpec spec, Accessory a) {
        AccessorySpec.Grade g = spec.grades().get(a.grade);
        if (g == null) return Yield.NONE;
        return new Yield(spec.dismantleFragments(g), spec.dismantleStones(g, a.enhance));
    }

    public static Yield total(AccessorySpec spec, Collection<Accessory> all) {
        Yield y = Yield.NONE;
        for (Accessory a : all) y = y.plus(of(spec, a));
        return y;
    }

    /** Any of them worth the second click (A · S, or +6 and up)? */
    public static boolean needsConfirm(AccessorySpec spec, Collection<Accessory> all) {
        for (Accessory a : all) {
            AccessorySpec.Grade g = spec.grades().get(a.grade);
            if (g != null && spec.dismantleConfirm(g, a.enhance)) return true;
        }
        return false;
    }

    /** A new accessory is dismantled at once: it came from a drop or a box, its grade's toggle is on, and it is not locked. */
    public static boolean auto(Source source, Accessory a, Set<String> on) {
        return source != Source.OTHER && a != null && !a.locked && on.contains(a.grade);
    }

    /** The stored setting ("common,fine") as grade ids. */
    public static Set<String> parse(String stored) {
        Set<String> out = new LinkedHashSet<>();
        if (stored != null) for (String s : stored.split(",")) if (!s.isBlank()) out.add(s.trim());
        return out;
    }

    public static String encode(Set<String> on) {
        return String.join(",", on);
    }
}
