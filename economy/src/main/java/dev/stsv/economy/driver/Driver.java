package dev.stsv.economy.driver;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One hired driver (stsv_eco_driver): a neighbourhood face (a bus passenger kind and one of its skins) with a name, a grade,
 * three stats rolled in its range (0 ~ 1), its traits, experience, education (+0 ~ +10), how many 연수 and 재교육 it had,
 * the 교본 spent on it (half back when fired) and the run it is on (0 = idle). Mutable: the module changes it and saves it.
 */
public final class Driver {

    long id;
    final UUID owner;
    String name;
    final String type;
    final String skin;
    final String grade;
    double driving, care, luck;
    List<DriverSpec.Pick> traits;
    double xp;
    int edu, refines, retrains, books;
    final long created;
    long run;

    public Driver(long id, UUID owner, String name, String type, String skin, String grade, double driving, double care, double luck,
                  List<DriverSpec.Pick> traits, double xp, int edu, int refines, int retrains, int books, long created, long run) {
        this.id = id;
        this.owner = owner;
        this.name = name;
        this.type = type;
        this.skin = skin;
        this.grade = grade;
        this.driving = driving;
        this.care = care;
        this.luck = luck;
        this.traits = new ArrayList<>(traits);
        this.xp = xp;
        this.edu = edu;
        this.refines = refines;
        this.retrains = retrains;
        this.books = books;
        this.created = created;
        this.run = run;
    }

    public long id() { return id; }
    public UUID owner() { return owner; }
    public String name() { return name; }
    public String type() { return type; }
    public String skin() { return skin; }
    public String grade() { return grade; }
    public double driving() { return driving; }
    public double care() { return care; }
    public double luck() { return luck; }
    public List<DriverSpec.Pick> traits() { return List.copyOf(traits); }
    public double xp() { return xp; }
    public int edu() { return edu; }
    public int refines() { return refines; }
    public int retrains() { return retrains; }
    public int books() { return books; }
    public long created() { return created; }
    public long run() { return run; }

    public boolean busy() {
        return run != 0;
    }

    /** A stat by its name ({@link DriverSpec#STATS}). */
    public double stat(String stat) {
        return switch (stat) {
            case "driving" -> driving;
            case "care" -> care;
            default -> luck;
        };
    }

    void stat(String stat, double v) {
        switch (stat) {
            case "driving" -> driving = v;
            case "care" -> care = v;
            default -> luck = v;
        }
    }

    /** The traits as stored: "racer,~longhaul". */
    public String traitCodes() {
        List<String> out = new ArrayList<>();
        for (DriverSpec.Pick p : traits) out.add(p.code());
        return String.join(",", out);
    }

    public static List<DriverSpec.Pick> traits(String codes) {
        List<DriverSpec.Pick> out = new ArrayList<>();
        if (codes == null || codes.isBlank()) return out;
        for (String s : codes.split(",")) if (!s.isBlank()) out.add(DriverSpec.Pick.of(s.trim()));
        return out;
    }
}
