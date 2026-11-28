package dev.stsv.core.minigame.parkour;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Writes a course as JSON for tools/parkour_preview.py (plugin/build/parkour/&lt;id&gt;.json). */
final class CourseJson {

    private CourseJson() {}

    static Path dir() {
        return Path.of("build", "parkour");
    }

    private static String cell(Cell c) {
        return "[" + c.x() + "," + c.y() + "," + c.z() + "]";
    }

    private static String box(Box b) {
        return "[" + b.x1() + "," + b.y1() + "," + b.z1() + "," + b.x2() + "," + b.y2() + "," + b.z2() + "]";
    }

    private static String q(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    static void write(Course c, List<JumpCheck.Result> results, String file) throws IOException {
        StringBuilder o = new StringBuilder("{");
        o.append("\"id\":").append(q(c.id())).append(",\"name\":").append(q(c.name())).append(",\"killY\":").append(c.killY());
        o.append(",\"blocks\":[");
        List<String> bl = new ArrayList<>();
        c.blocks().forEach((x, y, z, d) -> bl.add("[" + x + "," + y + "," + z + "," + q(d.replace("minecraft:", "")) + "]"));
        o.append(String.join(",", bl)).append("]");
        o.append(",\"start\":[").append(c.start().x()).append(",").append(c.start().y()).append(",").append(c.start().z()).append("]");
        o.append(",\"finish\":[").append(c.finishSpot().x()).append(",").append(c.finishSpot().y()).append(",").append(c.finishSpot().z()).append("]");
        o.append(",\"checkpoints\":[");
        List<String> cps = new ArrayList<>();
        for (Course.Checkpoint k : c.checkpoints()) cps.add("[" + k.spot().x() + "," + k.spot().y() + "," + k.spot().z() + "]");
        o.append(String.join(",", cps)).append("]");
        o.append(",\"route\":[");
        List<String> rs = new ArrayList<>();
        for (int i = 0; i < c.route().size(); i++) {
            Course.Step s = c.route().get(i);
            JumpCheck.Result r = results == null ? null : results.get(i);
            List<String> a = new ArrayList<>(), b = new ArrayList<>();
            for (Cell x : s.from().cells()) a.add(cell(x));
            for (Cell x : s.to().cells()) b.add(cell(x));
            rs.add("{\"from\":[" + String.join(",", a) + "],\"to\":[" + String.join(",", b) + "],\"gadget\":" + (s.gadget() == null ? "null" : q(s.gadget()))
                    + ",\"ok\":" + (r == null || r.ok()) + ",\"len\":" + (r == null ? 1 : r.leniency()) + "}");
        }
        o.append(String.join(",", rs)).append("]");
        o.append(",\"gadgets\":[");
        List<String> gs = new ArrayList<>();
        for (Gadget g : c.gadgets()) {
            List<String> cs = new ArrayList<>();
            for (Cell x : g.cells()) cs.add(cell(x));
            String bx = switch (g) {
                case Gadget.Launch l -> box(l.trigger());
                case Gadget.Portal p -> box(p.trigger());
                case Gadget.Gate t -> box(t.trigger());
                case Gadget.LowGravity z -> box(z.zone());
                default -> "null";
            };
            String block = switch (g) {
                case Gadget.Vanish v -> v.block();
                case Gadget.Mover m -> m.block();
                case Gadget.Gate t -> t.block();
                default -> "";
            };
            String target = g instanceof Gadget.Portal p ? "[" + p.target().x() + "," + p.target().y() + "," + p.target().z() + "]" : "null";
            String shape = "null";
            if (g instanceof Gadget.Mover m) {
                List<String> sh = new ArrayList<>();
                for (Cell x : m.blocksAt(m.at(m.pauseTicks() + (long) m.stepTicks() * (m.positions().size() / 2)))) sh.add(cell(x));
                shape = "[" + String.join(",", sh) + "]";
            }
            gs.add("{\"type\":" + q(g.getClass().getSimpleName()) + ",\"id\":" + q(g.id()) + ",\"cells\":[" + String.join(",", cs) + "],\"box\":" + bx
                    + ",\"block\":" + q(block.replace("minecraft:", "")) + ",\"target\":" + target + ",\"shape\":" + shape + "}");
        }
        o.append(String.join(",", gs)).append("]");
        o.append(",\"labels\":[");
        List<String> ls = new ArrayList<>();
        for (Course.Label l : c.labels()) ls.add("[" + l.x() + "," + l.y() + "," + l.z() + "," + q(l.text()) + "]");
        o.append(String.join(",", ls)).append("]");
        o.append(",\"props\":[");
        List<String> ps = new ArrayList<>();
        for (Course.Prop p : c.props()) ps.add("[" + p.x() + "," + p.y() + "," + p.z() + "," + q(p.model()) + "," + q(p.fallback()) + "]");
        o.append(String.join(",", ps)).append("]");
        o.append("}");
        Files.createDirectories(dir());
        Files.writeString(dir().resolve(file + ".json"), o.toString(), StandardCharsets.UTF_8);
    }
}
