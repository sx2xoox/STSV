package dev.stsv.core.vehicle;

import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * A 5th-generation semi truck's {@code vehicle.semi:} section (content/stsv/items/vehicles_truck5.yml; docs/plans/5세대_최종안.md
 * 4장): the head (트랙터) tows one semi-trailer on its fifth wheel, and which trailer that is belongs to the vehicle, not
 * the item (터미널 정비 칸: {@link VehicleModule#setTrailer}). Every kind of trailer it can take is listed here with its
 * own model, wheels, bed and moving parts; the vehicle is drawn and driven with the one it has ({@link TrainSpec#withKind}).
 * The cab is drawn as a part of its own that sways on the chassis ({@link SemiSway}, {@link SemiView}). Pure (unit-tested).
 *
 * <pre>
 * semi:
 *   cab: { model: truck5_hangang_cab, pivot: [0, 0.5625, 1.0625] }   # its own sway about the back of its floor
 *   fifth-wheel: [0, 1.1875, 0.1875]  # the kingpin's place, forward from the head's rear axle (train.rear-axle)
 *   default: cargo_flat               # the trailer a new vehicle has
 *   sway: { cab: 1.0, trailer: 1.0 }  # how much the cab and the trailer's body sway (0 = still)
 *   trailers:                         # kind -> a train.trailers entry without hitch / fifth-wheel, plus:
 *     cold_wing:
 *       name: "냉장 윙바디"
 *       group: cold                   # general · cold · vault · hazard: the contracts it can carry
 *       parts:                        # its moving parts, drawn with its body
 *         - { model: truck5_box_cold_wing_wing_r, role: wing, side: right, at: [0, 4.0, 0], turn: 67.5 }
 * </pre>
 *
 * Roles: {@code tarp} (flutters about x at {@code at} with the speed), {@code wing} (swings open about the roof ridge at
 * {@code at} by {@code turn} degrees while unloading), {@code beacon} (a lamp of its own size at {@code at}, spinning
 * about y while the engine runs), {@code tank} (rocks about x at {@code at}: the liquid's slosh), {@code steam} (no
 * model: a puff of cold air at {@code at} now and then).
 *
 * @param kind     the kind this vehicle has now (one of kinds)
 * @param fallback the kind a new vehicle has
 */
public record SemiSpec(String kind, String fallback, Map<String, Kind> kinds, NamespacedKey cab, VehicleSpec.Vec cabPivot,
                       double cabSway, double trailerSway) {

    /** The contract groups a trailer can be of (the economy's 계약 분류: 일반 카고 · 냉장 · 금고 · 위험물). */
    public static final List<String> GROUPS = List.of("general", "cold", "vault", "hazard");

    public enum Role { TARP, WING, BEACON, TANK, STEAM }

    /**
     * A moving part of a trailer. at: its pivot (tarp, wing, tank), where it sits (beacon) or where the puff comes out
     * (steam) [right, up, forward] from the trailer's origin; side: a wing's side (+1 right, -1 left); turn: a wing's
     * opening (degrees). model: null for steam.
     */
    public record Part(NamespacedKey model, Role role, VehicleSpec.Vec at, int side, double turn) {}

    /** A kind of trailer: its id, its name for people, its group, the unit itself and its moving parts. */
    public record Kind(String id, String name, String group, TrainSpec.Trailer trailer, List<Part> parts) {
        public boolean has(Role r) {
            for (Part p : parts) if (p.role() == r) return true;
            return false;
        }
    }

    /** The kind this vehicle has. */
    public Kind current() {
        Kind k = kinds.get(kind);
        return k != null ? k : kinds.get(fallback);
    }

    /** The same with another kind (unknown kinds: this one). */
    public SemiSpec with(String other) {
        if (other == null || !kinds.containsKey(other) || other.equals(kind)) return this;
        return new SemiSpec(other, fallback, kinds, cab, cabPivot, cabSway, trailerSway);
    }

    /** The kinds of one group, in the file's order. */
    public List<Kind> ofGroup(String group) {
        List<Kind> out = new ArrayList<>();
        for (Kind k : kinds.values()) if (k.group().equals(group)) out.add(k);
        return out;
    }

    /** Every model a semi shows besides the head's body and wheels: the cab, every trailer kind's body, wheel and parts. */
    public List<NamespacedKey> models() {
        List<NamespacedKey> out = new ArrayList<>();
        if (cab != null) out.add(cab);
        for (Kind k : kinds.values()) {
            out.add(k.trailer().model());
            out.add(k.trailer().unit().wheelModel());
            if (k.trailer().cargo() != null) out.addAll(k.trailer().cargo().stages());
            for (Part p : k.parts()) if (p.model() != null) out.add(p.model());
        }
        return out;
    }

    /** The most a wing opens, the most a tarp flutters, a tank rocks (degrees). */
    public static final double MAX_WING = 120, MAX_PARTS = 8;

    /**
     * Reads {@code vehicle.semi}: every trailer kind as a unit hanging on the head's fifth wheel ({@code fifth-wheel}, from
     * the head's rear axle).
     */
    static SemiSpec parse(ConfigurationSection s, float scale, String ns, Predicate<String> exists, double rearAxle) {
        if (!s.contains("fifth-wheel")) throw new IllegalArgumentException("vehicle.semi.fifth-wheel 이 없음 (뒤 구동축에서 오륜까지 [오른쪽, 위, 앞])");
        List<Double> fw = s.getDoubleList("fifth-wheel");
        if (fw.size() != 3) throw new IllegalArgumentException("vehicle.semi.fifth-wheel 은 [오른쪽, 위, 앞] (블록)");
        VehicleSpec.Vec hitch = new VehicleSpec.Vec(fw.get(0), fw.get(1), fw.get(2) + rearAxle);
        ConfigurationSection ts = s.getConfigurationSection("trailers");
        if (ts == null || ts.getKeys(false).isEmpty()) throw new IllegalArgumentException("vehicle.semi.trailers 가 비어 있음");
        Map<String, Kind> kinds = new LinkedHashMap<>();
        for (String id : ts.getKeys(false)) {
            if (!id.matches("[a-z0-9_]{1,32}")) throw new IllegalArgumentException("vehicle.semi.trailers: 종류 id 는 a-z 0-9 _ (" + id + ")");
            ConfigurationSection k = ts.getConfigurationSection(id);
            if (k == null) throw new IllegalArgumentException("vehicle.semi.trailers." + id + " 형식 오류");
            if (k.contains("hitch") || k.contains("fifth-wheel"))
                throw new IllegalArgumentException("vehicle.semi.trailers." + id + ": 연결점은 semi.fifth-wheel 하나 (트레일러마다 쓰지 않음)");
            String group = k.getString("group", "general").toLowerCase(Locale.ROOT);
            if (!GROUPS.contains(group)) throw new IllegalArgumentException("vehicle.semi.trailers." + id + ".group 은 " + GROUPS);
            String name = k.getString("name", id);
            TrainSpec.Trailer tr = TrainSpec.trailer(k, scale, ns, exists, 1, rearAxle, hitch);
            List<Part> parts = new ArrayList<>();
            for (Map<?, ?> m : k.getMapList("parts")) parts.add(part(TrainSpec.section(m), ns, exists, "vehicle.semi.trailers." + id + ".parts"));
            if (parts.size() > MAX_PARTS) throw new IllegalArgumentException("vehicle.semi.trailers." + id + ".parts 는 " + (int) MAX_PARTS + "개까지");
            kinds.put(id, new Kind(id, name, group, tr, List.copyOf(parts)));
        }
        String fallback = s.getString("default", kinds.keySet().iterator().next());
        if (!kinds.containsKey(fallback)) throw new IllegalArgumentException("vehicle.semi.default 가 trailers 에 없음: " + fallback);
        NamespacedKey cab = null;
        VehicleSpec.Vec pivot = new VehicleSpec.Vec(0, 0, 0);
        if (s.isConfigurationSection("cab")) {
            ConfigurationSection c = s.getConfigurationSection("cab");
            cab = TrainSpec.model(c.getString("model"), "vehicle.semi.cab.model", ns, exists);
            pivot = TrainSpec.vec(c, "pivot", "vehicle.semi.cab.pivot");
        }
        double cabSway = s.getDouble("sway.cab", 1), trailerSway = s.getDouble("sway.trailer", 1);
        if (cabSway < 0 || cabSway > 3 || trailerSway < 0 || trailerSway > 3) throw new IllegalArgumentException("vehicle.semi.sway 는 0 ~ 3 (배수)");
        return new SemiSpec(fallback, fallback, java.util.Collections.unmodifiableMap(kinds), cab, pivot, cabSway, trailerSway);
    }

    private static Part part(ConfigurationSection p, String ns, Predicate<String> exists, String what) {
        Role role;
        try {
            role = Role.valueOf(p.getString("role", "").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(what + ".role 은 tarp · wing · beacon · tank · steam");
        }
        NamespacedKey model = role == Role.STEAM ? null : TrainSpec.model(p.getString("model"), what + ".model", ns, exists);
        String side = p.getString("side", "right");
        if (!side.equals("right") && !side.equals("left")) throw new IllegalArgumentException(what + ".side 는 right 또는 left");
        double turn = p.getDouble("turn", role == Role.WING ? 67.5 : 0);
        if (turn < 0 || turn > MAX_WING) throw new IllegalArgumentException(what + ".turn 은 0 ~ " + (int) MAX_WING + " (도)");
        return new Part(model, role, TrainSpec.vec(p, "at", what + ".at"), side.equals("right") ? 1 : -1, turn);
    }
}
