package dev.stsv.economy.factory;

import dev.stsv.economy.hwatu.hall.HallLayout;

import java.util.UUID;

/**
 * A 회사 (README "회사 · 공장"): one per player, of one job, its factory on the owner's land (site: where it stands; null
 * while it is being moved), its 금고 (held money, ESCROW: the daily upkeep is burnt from it) and its line ({@link FactoryWork}).
 */
public final class Company {

    /** the company's key (stsv_company.owner): the boss's id, or {@link #secondKey} for a 2번째 공장 */
    public final UUID owner;
    /** who runs it, gets its money and mail (the owner's id, but for a 2번째 공장: more "boss") */
    public UUID boss;
    public String name;
    public final String job;
    /** the company colour (#rrggbb): the banner's lettering */
    public String color;
    public int stage = 1;
    /** where the factory stands; null while it is being moved (the owner holds its blueprint) */
    public HallLayout.Site site;
    public final long created;
    /** when the factory was last built (ms): a move within found.move-free-hours of it is free */
    public long built;
    public long vault;
    /** the upkeep could not be paid: the line stops until the 금고 has it */
    public boolean paused;
    public FactoryWork work = new FactoryWork();
    /** 3단계 2번 라인 (run by the 직원): its pallet only; the stock and the 출하장 are work's */
    public FactoryWork line2 = new FactoryWork();
    /** 5단계 3번 라인 (run by the 직원), as line2 */
    public FactoryWork line3 = new FactoryWork();
    /** 적재 임시 보관: pallets the 직원 finished (pallet id -> count), waiting for the forklift to the 출하장 */
    public final java.util.Map<String, Integer> hold = new java.util.TreeMap<>();
    /** 1번 라인 ④ 적재: finished pallets stacked beside the scale while the line goes on (pallet id -> count) */
    public final java.util.Map<String, Integer> pile = new java.util.TreeMap<>();
    /** the 수출 계약 it took (this week's and any not settled yet) */
    public java.util.List<Contracts.Deal> deals = new java.util.ArrayList<>();
    /** later stages' settings, kept as key=value lines (stsv_company.extra): read by FactoryModule */
    public final java.util.Map<String, String> more = new java.util.TreeMap<>();

    /** deals and more, as stored (one key=value a line). */
    public String extraText() {
        if (line2.busy()) more.put("line2", line2.encode());
        else more.remove("line2");
        if (line3.busy()) more.put("line3", line3.encode());
        else more.remove("line3");
        counts("hold", hold);
        counts("pile", pile);
        StringBuilder b = new StringBuilder("deals=").append(Contracts.encodeDeals(deals));
        for (var e : more.entrySet()) b.append('\n').append(e.getKey()).append('=').append(e.getValue().replace('\n', ' '));
        return b.toString();
    }

    public void readExtra(String s) {
        deals = new java.util.ArrayList<>();
        more.clear();
        if (s == null) return;
        for (String line : s.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String k = line.substring(0, eq), v = line.substring(eq + 1);
            if (k.equals("deals")) deals = Contracts.decodeDeals(v);
            else more.put(k, v);
        }
        line2 = FactoryWork.decode(more.get("line2"));
        line3 = FactoryWork.decode(more.get("line3"));
        readCounts(more.get("hold"), hold);
        readCounts(more.get("pile"), pile);
        String b = more.get("boss");
        if (b != null) {
            try {
                boss = UUID.fromString(b);
            } catch (IllegalArgumentException ignored) {
                boss = owner;
            }
        }
    }

    /** pallet counts into more as "id*n,id*n" (none: the key goes) */
    private void counts(String key, java.util.Map<String, Integer> map) {
        if (map.isEmpty()) {
            more.remove(key);
            return;
        }
        StringBuilder h = new StringBuilder();
        map.forEach((id, n) -> h.append(h.isEmpty() ? "" : ",").append(id).append('*').append(n));
        more.put(key, h.toString());
    }

    private static void readCounts(String h, java.util.Map<String, Integer> map) {
        map.clear();
        if (h == null) return;
        for (String part : h.split(",")) {
            int star = part.lastIndexOf('*');
            if (star <= 0) continue;
            try {
                int n = Integer.parseInt(part.substring(star + 1));
                if (n > 0) map.merge(part.substring(0, star), n, Integer::sum);
            } catch (NumberFormatException ignored) {
                // a broken entry: dropped
            }
        }
    }

    /** Pallets stacked at 1번 라인's ④. */
    public int piled() {
        int n = 0;
        for (int v : pile.values()) n += v;
        return n;
    }

    /** A line's work (1 .. 3). */
    public FactoryWork line(int i) {
        return i == 3 ? line3 : i == 2 ? line2 : work;
    }

    /** Pallets waiting in the 적재 임시 보관. */
    public int held() {
        int n = 0;
        for (int v : hold.values()) n += v;
        return n;
    }

    /** The key of a player's 2번째 공장 (5단계 본사 다음): one more company, run by the same boss. */
    public static UUID secondKey(UUID boss) {
        return UUID.nameUUIDFromBytes(("stsv-factory-2:" + boss).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** Is this a 2번째 공장? */
    public boolean second() {
        return !owner.equals(boss);
    }

    /** Makes this company the 2번째 공장 of its boss. */
    public void runBy(UUID boss) {
        this.boss = boss;
        more.put("boss", boss.toString());
    }

    public Company(UUID owner, String name, String job, String color, long created) {
        this.owner = owner;
        this.boss = owner;
        this.name = name;
        this.job = job;
        this.color = color;
        this.created = created;
    }

    /** As stored: world;x;y;z;facing, or null. */
    public static String siteText(HallLayout.Site s) {
        return s == null ? null : s.world() + ";" + s.x() + ";" + s.y() + ";" + s.z() + ";" + s.facing();
    }

    public static HallLayout.Site parseSite(String s) {
        if (s == null || s.isBlank()) return null;
        String[] v = s.split(";");
        if (v.length != 5) return null;
        try {
            return new HallLayout.Site(v[0], Integer.parseInt(v[1]), Integer.parseInt(v[2]), Integer.parseInt(v[3]), Integer.parseInt(v[4]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** A company name a player may give: 2 to 12 letters, digits or Korean (it is printed on the factory and its pallets). */
    public static boolean validName(String n) {
        return n != null && n.codePointCount(0, n.length()) >= 2 && n.codePointCount(0, n.length()) <= 12
                && n.codePoints().allMatch(Character::isLetterOrDigit);
    }
}
