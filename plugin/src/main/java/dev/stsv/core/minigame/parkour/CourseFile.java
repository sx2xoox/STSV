package dev.stsv.core.minigame.parkour;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A course an admin built by hand, as content data (contents/&lt;pack&gt;/parkour/&lt;id&gt;.yml, written by the
 * registration tool, {@code /관리자 점프맵 등록}): its start, checkpoints, finish, fall height and gadgets, in world
 * coordinates of the minigame world. Gadgets as the code-built courses have them, so whatever the tool places the
 * game runs the same way. Places as "x y z" (a block) or "x y z yaw" (a spot), boxes as "x1 y1 z1 x2 y2 z2". Uses only
 * the YAML classes (unit-tested).
 */
public final class CourseFile {

    private CourseFile() {}

    public static Course read(String id, YamlConfiguration y) {
        if (!y.contains("start")) throw new IllegalArgumentException("start 이 없음");
        if (!y.contains("finish")) throw new IllegalArgumentException("finish 가 없음");
        Spot start = spot(y.getString("start"));
        Box pad = y.contains("start-pad") ? box(y.getString("start-pad")) : new Box(start.x() - 1.5, start.y() - 0.3, start.z() - 1.5, start.x() + 1.5,
                start.y() + 2.5, start.z() + 1.5);
        List<Course.Checkpoint> cps = new ArrayList<>();
        for (String s : y.getStringList("checkpoints")) {
            Spot p = spot(s);
            cps.add(new Course.Checkpoint(p, around(p)));
        }
        Spot fin = spot(y.getString("finish"));
        List<Gadget> gadgets = new ArrayList<>();
        List<?> raw = y.getList("gadgets", List.of());
        int k = 0;
        for (Object o : raw) {
            k++;
            if (!(o instanceof Map<?, ?> m)) continue;
            gadgets.add(gadget(m, "g" + k));
        }
        Blocks none = new Blocks();
        return new Course(id, y.getString("name", id), y.getString("subtitle", ""), Math.clamp(y.getInt("stars", 3), 1, 5), 0, 0, start, pad, cps,
                around(fin), fin, y.getDouble("kill-y", start.y() - 20), List.of(), gadgets, none, List.of(), List.of(), List.of(), y.getLong("time", 6000), y.getDouble("fall-drop", 0));
    }

    /** The box a checkpoint (or the finish) counts in: three blocks wide round its spot, two and a half high. */
    static Box around(Spot p) {
        return new Box(Math.floor(p.x()) - 1, p.y() - 0.3, Math.floor(p.z()) - 1, Math.floor(p.x()) + 2, p.y() + 2.5, Math.floor(p.z()) + 2);
    }

    private static Gadget gadget(Map<?, ?> m, String fallbackId) {
        String type = String.valueOf(m.get("type"));
        String id = m.get("id") == null ? fallbackId : String.valueOf(m.get("id"));
        return switch (type) {
            case "vanish" -> new Gadget.Vanish(id, cells(m.get("cells")), str(m, "block", "white_wool"), num(m, "delay", 20));
            case "mover" -> new Gadget.Mover(id, cell(str(m, "origin", "0 0 0")), cells(m.get("shape")), cells(m.get("path")), str(m, "block", "yellow_concrete"),
                    num(m, "step", 6), num(m, "pause", 30));
            case "launch" -> {
                double[] v = nums(str(m, "velocity", "0 1 0"), 3);
                yield new Gadget.Launch(id, box(str(m, "box", "0 0 0 1 1 1")), v[0], v[1], v[2]);
            }
            case "portal" -> new Gadget.Portal(id, box(str(m, "box", "0 0 0 1 1 1")), spot(str(m, "target", "0 0 0 0")),
                    Boolean.parseBoolean(String.valueOf(m.get("keep-speed"))));
            case "gate" -> new Gadget.Gate(id, cells(m.get("cells")), str(m, "block", "iron_bars"), box(str(m, "trigger", "0 0 0 1 1 1")),
                    num(m, "delay", 40), num(m, "open", 100));
            case "lowgravity" -> new Gadget.LowGravity(id, box(str(m, "box", "0 0 0 1 1 1")), num(m, "jump", 2));
            case "timed" -> new Gadget.Timed(id, num(m, "from", 0), num(m, "seconds", 30));
            default -> throw new IllegalArgumentException("모르는 장치: " + type + " (vanish, mover, launch, portal, gate, lowgravity, timed)");
        };
    }

    public static YamlConfiguration write(Course c) {
        YamlConfiguration y = new YamlConfiguration();
        y.set("name", c.name());
        y.set("subtitle", c.subtitle());
        y.set("stars", c.stars());
        y.set("start", spot(c.start()));
        y.set("start-pad", box(c.startPad()));
        List<String> cps = new ArrayList<>();
        for (Course.Checkpoint k : c.checkpoints()) cps.add(spot(k.spot()));
        y.set("checkpoints", cps);
        y.set("finish", spot(c.finishSpot()));
        y.set("kill-y", c.killY());
        y.set("time", c.time());
        if (c.fallDrop() > 0) y.set("fall-drop", c.fallDrop());
        List<Map<String, Object>> gs = new ArrayList<>();
        for (Gadget g : c.gadgets()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", g.id());
            switch (g) {
                case Gadget.Vanish v -> {
                    m.put("type", "vanish");
                    m.put("block", v.block());
                    m.put("delay", v.delayTicks());
                    m.put("cells", strings(v.blocks()));
                }
                case Gadget.Mover v -> {
                    m.put("type", "mover");
                    m.put("block", v.block());
                    m.put("origin", v.origin().toString());
                    m.put("shape", strings(v.shape()));
                    m.put("path", strings(v.path()));
                    m.put("step", v.stepTicks());
                    m.put("pause", v.pauseTicks());
                }
                case Gadget.Launch v -> {
                    m.put("type", "launch");
                    m.put("box", box(v.trigger()));
                    m.put("velocity", v.vx() + " " + v.vy() + " " + v.vz());
                }
                case Gadget.Portal v -> {
                    m.put("type", "portal");
                    m.put("box", box(v.trigger()));
                    m.put("target", spot(v.target()));
                    m.put("keep-speed", v.keepSpeed());
                }
                case Gadget.Gate v -> {
                    m.put("type", "gate");
                    m.put("block", v.block());
                    m.put("cells", strings(v.blocks()));
                    m.put("trigger", box(v.trigger()));
                    m.put("delay", v.delayTicks());
                    m.put("open", v.openTicks());
                }
                case Gadget.LowGravity v -> {
                    m.put("type", "lowgravity");
                    m.put("box", box(v.zone()));
                    m.put("jump", v.jumpBoost());
                }
                case Gadget.Timed v -> {
                    m.put("type", "timed");
                    m.put("from", v.from());
                    m.put("seconds", v.seconds());
                }
            }
            gs.add(m);
        }
        y.set("gadgets", gs);
        return y;
    }

    // ------------------------------------------------------------------------------------------

    static String spot(Spot s) {
        return r(s.x()) + " " + r(s.y()) + " " + r(s.z()) + " " + r(s.yaw());
    }

    static String box(Box b) {
        return r(b.x1()) + " " + r(b.y1()) + " " + r(b.z1()) + " " + r(b.x2()) + " " + r(b.y2()) + " " + r(b.z2());
    }

    private static String r(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(Math.round(v * 1000) / 1000.0);
    }

    static Spot spot(String s) {
        double[] v = nums(s, 3);
        String[] p = s.trim().split("\\s+");
        float yaw = p.length > 3 ? Float.parseFloat(p[3]) : 0;
        return new Spot(v[0], v[1], v[2], yaw);
    }

    static Box box(String s) {
        double[] v = nums(s, 6);
        return new Box(v[0], v[1], v[2], v[3], v[4], v[5]);
    }

    static Cell cell(String s) {
        double[] v = nums(s, 3);
        return new Cell((int) Math.floor(v[0]), (int) Math.floor(v[1]), (int) Math.floor(v[2]));
    }

    private static double[] nums(String s, int n) {
        if (s == null) throw new IllegalArgumentException("값이 없음");
        String[] p = s.trim().split("\\s+");
        if (p.length < n) throw new IllegalArgumentException("숫자 " + n + "개가 필요: " + s);
        double[] out = new double[n];
        for (int i = 0; i < n; i++) out[i] = Double.parseDouble(p[i]);
        return out;
    }

    private static List<Cell> cells(Object o) {
        List<Cell> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object x : l) out.add(cell(String.valueOf(x)));
        return out;
    }

    private static List<String> strings(List<Cell> cells) {
        List<String> out = new ArrayList<>();
        for (Cell c : cells) out.add(c.toString());
        return out;
    }

    private static String str(Map<?, ?> m, String k, String def) {
        Object v = m.get(k);
        return v == null ? def : String.valueOf(v);
    }

    private static int num(Map<?, ?> m, String k, int def) {
        Object v = m.get(k);
        if (v instanceof Number n) return n.intValue();
        if (v == null) return def;
        return Integer.parseInt(String.valueOf(v).trim());
    }

    /** Is a section a course file (it has a start and a finish)? */
    static boolean looksLike(ConfigurationSection s) {
        return s.contains("start") && s.contains("finish");
    }
}
