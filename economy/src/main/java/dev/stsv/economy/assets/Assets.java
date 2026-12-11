package dev.stsv.economy.assets;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 관리자 자산, the model: what one player has, by category (money, items in each place, containers in the world), each
 * item line with its value. Pure (unit-tested): the lines carry the server's item only as an opaque object for the
 * read-only screen.
 *
 * <p>Value rules: an item is worth its shop.yml sell base price × count (the same reference price the 관리자 성적 job split
 * uses); an item the shop does not buy counts as a number of items only ("값 없음"). What is inside a shulker box, a bundle or
 * an accessory bag counts too, one level deep (a box inside a box inside a box: the inner box counts, its contents not).
 * Money (balance, cheques, escrow) is at face value.
 */
public final class Assets {

    private Assets() {}

    /** The categories, in screen order. money = no items to show (a number). */
    public enum Category {
        BALANCE("잔고", "GOLD_INGOT", true),
        ESCROW("묶인 돈", "CLOCK", true),
        CHEQUE("발행 수표", "PAPER", true),
        STOCK("주식", "EMERALD", true),
        LAND("땅 · 금고", "GRASS_BLOCK", true),
        CHIPS("화투 칩", "SUNFLOWER", true),
        INVENTORY("인벤토리", "PLAYER_HEAD", false),
        ENDER("엔더 상자", "ENDER_CHEST", false),
        KEPT("맡겨 둔 인벤토리", "BOOK", false),
        ACCESSORY("장신구 (착용)", "AMETHYST_SHARD", false),
        BAG("장신구 가방", "BUNDLE", false),
        MAIL("우편함", "WRITABLE_BOOK", false),
        MARKET("거래소 등록", "OAK_SIGN", false),
        AUCTION("경매 출품", "BELL", false),
        MACHINE("직업 기계", "BLAST_FURNACE", false),
        TRAP("통발 · 가두리", "COD", false),
        VEHICLE("탈것 짐칸 · 지게", "MINECART", false),
        COMPANY("회사", "PISTON", false),
        LAND_BOX("내 땅의 보관함", "CHEST", false),
        WILD_BOX("땅 밖 보관함 (직접 놓은 것)", "BARREL", false);

        public final String ko;
        public final String icon;
        public final boolean money;

        Category(String ko, String icon, boolean money) {
            this.ko = ko;
            this.icon = icon;
            this.money = money;
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Category of(String id) {
            for (Category c : values()) if (c.id().equals(id)) return c;
            return null;
        }
    }

    /**
     * One item stack (or money line). unit = value of one (0 = the shop does not buy it); extra = money on top (a cheque's face
     * value); inside = what it holds (a shulker box, bundle, bag). item = the server's ItemStack for the screen (may be null).
     */
    public record Line(String key, String name, int count, double unit, long extra, List<Line> inside, Object item) {
        public Line {
            inside = inside == null ? List.of() : inside;
        }

        public static Line money(String name, long amount) {
            return new Line("money", name, 0, 0, amount, List.of(), null);
        }

        /** Its own value (count × unit + extra), without what is inside. */
        public long own() {
            return Math.round(count * unit) + extra;
        }

        public long value() {
            long v = own();
            for (Line l : inside) v += l.value();
            return v;
        }

        public int items() {
            int n = count;
            for (Line l : inside) n += l.items();
            return n;
        }

        /** Items (here and inside) the shop gives no price for. */
        public int unpriced() {
            int n = unit <= 0 && extra <= 0 ? count : 0;
            for (Line l : inside) n += l.unpriced();
            return n;
        }

        public Line withItem(Object it) {
            return new Line(key, name, count, unit, extra, inside, it);
        }
    }

    /** A container in the world as last seen. */
    public record Box(String world, int x, int y, int z, String kind, boolean wild, long value, int items, int unpriced, long seen,
                      List<Line> lines) {
        public String where() {
            return world + " " + x + ", " + y + ", " + z;
        }
    }

    /**
     * One category of one player. checked = when it was read (ms; for containers the oldest sighting), note = how it was
     * read ("저장 파일", "마지막 저장 기준"...) or why it is missing.
     */
    public record Part(Category category, long value, int items, int unpriced, List<Line> lines, List<Box> boxes, long checked, String note) {
        public static Part of(Category c, List<Line> lines, long checked, String note) {
            long v = 0;
            int n = 0, u = 0;
            for (Line l : lines) {
                v += l.value();
                n += l.items();
                u += l.unpriced();
            }
            return new Part(c, v, n, u, lines, List.of(), checked, note);
        }

        public static Part boxes(Category c, List<Box> boxes, long now, String note) {
            long v = 0;
            int n = 0, u = 0;
            long oldest = boxes.isEmpty() ? now : Long.MAX_VALUE;
            List<Line> lines = new ArrayList<>();
            for (Box b : boxes) {
                v += b.value();
                n += b.items();
                u += b.unpriced();
                oldest = Math.min(oldest, b.seen());
                if (b.lines() != null) lines.addAll(b.lines());
            }
            return new Part(c, v, n, u, lines, boxes, oldest, note);
        }
    }

    /** One player's assets. */
    public record Sheet(UUID player, String name, long at, Map<Category, Part> parts, boolean online) {
        public long total() {
            long t = 0;
            for (Part p : parts.values()) t += p.value();
            return t;
        }

        public int items() {
            int n = 0;
            for (Part p : parts.values()) n += p.items();
            return n;
        }

        public long value(Category c) {
            Part p = parts.get(c);
            return p == null ? 0 : p.value();
        }

        /** The per-category values (every category, 0 when none). */
        public Map<Category, Long> values() {
            Map<Category, Long> out = new EnumMap<>(Category.class);
            for (Category c : Category.values()) out.put(c, value(c));
            return out;
        }
    }

    public static Sheet sheet(UUID player, String name, long at, Collection<Part> parts, boolean online) {
        Map<Category, Part> m = new EnumMap<>(Category.class);
        for (Part p : parts) m.merge(p.category(), p, Assets::join);
        return new Sheet(player, name, at, m, online);
    }

    /** Two parts of one category (machines from two sources...) as one. */
    static Part join(Part a, Part b) {
        List<Line> lines = new ArrayList<>(a.lines());
        lines.addAll(b.lines());
        List<Box> boxes = new ArrayList<>(a.boxes());
        boxes.addAll(b.boxes());
        String note = a.note() == null ? b.note() : b.note() == null || b.note().equals(a.note()) ? a.note() : a.note() + " · " + b.note();
        return new Part(a.category(), a.value() + b.value(), a.items() + b.items(), a.unpriced() + b.unpriced(), lines, boxes,
                Math.min(a.checked(), b.checked()), note);
    }

    /** An item kind summed over lines (and what they hold). */
    public record Top(String key, String name, long count, long value) {}

    /** The item kinds of these lines, inside ones included, by value (then count), at most limit. Money lines left out. */
    public static List<Top> top(Collection<Line> lines, int limit) {
        Map<String, long[]> sum = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        for (Line l : lines) add(l, sum, names);
        List<Top> out = new ArrayList<>();
        sum.forEach((k, v) -> out.add(new Top(k, names.get(k), v[0], v[1])));
        out.sort(Comparator.comparingLong(Top::value).reversed().thenComparing(Comparator.comparingLong(Top::count).reversed()));
        return out.size() > limit ? out.subList(0, limit) : out;
    }

    private static void add(Line l, Map<String, long[]> sum, Map<String, String> names) {
        if (l.count() > 0 && !"money".equals(l.key())) {
            long[] s = sum.computeIfAbsent(l.key(), k -> new long[2]);
            s[0] += l.count();
            s[1] += l.own();
            names.putIfAbsent(l.key(), l.name());
        }
        for (Line in : l.inside()) add(in, sum, names);
    }
}
