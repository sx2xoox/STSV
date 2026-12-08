package dev.stsv.economy.staff;

import java.util.UUID;

/**
 * One factory worker (README "회사 · 공장" 직원): a face (one of the staff skins) with a name and three stats, each 0 ~ 1:
 * 속도 (the line's steps come sooner), 꼼꼼함 (more batches hit green) and 행운 (now and then a pallet comes out 명품).
 * Kept in stsv_eco_driver (the table of the old 기사, whose rows became workers in 3.173.0). Mutable: the module saves it.
 */
public final class Worker {

    long id;
    final UUID owner;
    String name;
    final String type;
    final String skin;
    double speed, care, luck;
    final long created;

    public Worker(long id, UUID owner, String name, String type, String skin, double speed, double care, double luck, long created) {
        this.id = id;
        this.owner = owner;
        this.name = name;
        this.type = type;
        this.skin = skin;
        this.speed = speed;
        this.care = care;
        this.luck = luck;
        this.created = created;
    }

    public long id() { return id; }
    public UUID owner() { return owner; }
    public String name() { return name; }
    public String type() { return type; }
    public String skin() { return skin; }
    public double speed() { return speed; }
    public double care() { return care; }
    public double luck() { return luck; }
    public long created() { return created; }

    /** {속도, 꼼꼼함, 행운}. */
    public double[] stats() {
        return new double[]{speed, care, luck};
    }

    /** What the worker brings to a line all told (the shift takes the best first). */
    public double sum() {
        return speed + care + luck;
    }
}
