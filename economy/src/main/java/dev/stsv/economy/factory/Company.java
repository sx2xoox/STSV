package dev.stsv.economy.factory;

import dev.stsv.economy.hwatu.hall.HallLayout;

import java.util.UUID;

/**
 * A 회사 (README "회사 · 공장"): one per player, of one job, its factory on the owner's land (site: where it stands; null
 * while it is being moved), its 금고 (held money, ESCROW: the daily upkeep is burnt from it) and its line ({@link FactoryWork}).
 */
public final class Company {

    public final UUID owner;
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

    public Company(UUID owner, String name, String job, String color, long created) {
        this.owner = owner;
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
