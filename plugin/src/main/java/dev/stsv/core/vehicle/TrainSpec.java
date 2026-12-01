package dev.stsv.core.vehicle;

import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * An articulated vehicle's {@code vehicle.train:} section (content/stsv/items/vehicles_farm.yml: 소달구지, 경운기, 트랙터):
 * the driven unit (the vehicle's own size, wheels, seats, horn, engine: the ox, the tiller, the tractor) and one or more
 * towed units behind it in a chain, each on its own wheels, holding the cargo. Pure (unit-tested); {@link TrainPhysics}
 * moves it, {@link TrainView} draws it.
 *
 * <pre>
 * train:
 *   jackknife: 55            # the largest angle between two units (degrees)
 *   slow-from: 0.6           # steering that would bend it past this share of it is eased in so it closes on the limit
 *   reverse-limit: 40        # backing up stops here (a jolt) instead of dragging the trailer sideways (default: jackknife;
 *                            keep it below the full-lock steady angle, TrainPhysics#steadyAngle, so it can steer out)
 *   rear-axle: -0.9          # where the driven unit turns (forward of its centre; default: its wheels that do not steer)
 *   ground: { farmland: 0.6, path: 0.9, dirt: 0.85, grass: 0.95 }   # top speed share on that ground (loose ground -
 *                            sand, gravel, snow, mud - is every vehicle's ROUGH: VehiclePhysics, all-terrain: true skips it)
 *   trailers:                # in order: the first hangs on the driven unit, every next one on the one before it
 *     - model: ox_cart_cart  # its body (.bbmodel), body-scale like the vehicle's
 *       hitch: [0, 1.0, 0.6] # where it hangs: a point on the unit in front of it ([right, up, forward], that unit's frame)
 *       # fifth-wheel: [0, 1.2, 0.3]   # instead of hitch: the same point, forward from that unit's rear axle (a semi's)
 *       tongue: 2.6          # from its axle (the middle of its wheels) forward to that point (blocks, up to 12)
 *       size: [2.3, 1.5, 1.2]
 *       # overhang: [8.5, 2]  # its body's front and rear ends from the point its model, wheels and load are given from
 *                            (without: the box is centred there); wheels on more than one axle turn about their middle
 *       step-height: 1.0     # its own (a semi's: 0.5 - 0.6)
 *       wheel: wheel_oxcart
 *       wheel-radius: 0.5625
 *       wheels: [ { at: [-0.8, 0.5625, 0] }, { at: [0.8, 0.5625, 0] } ]
 *       cargo: { slots: 270, at: [0, 0.75, 0], stages: [...] }   # its own bed (45 .. 540 slots)
 *   animal: ...              # a draft animal drawn as the driven unit (see {@link Animal})
 *   parts: ...               # spinning parts of the driven unit (see {@link Part})
 * seats:                     # (the vehicle's own) unit: 0 = the driven unit (default), 1 = the first trailer, ...
 *   - { at: [-0.3, 0.9, 0.7], unit: 1 }
 * </pre>
 *
 * <p>The beds of all trailers are one storage of {@link #slots} slots (the vehicle's {@link VehicleSpec#cargo}): trailer 1
 * holds its first pages, trailer 2 the next ones, and so on ({@link #firstPage}, {@link #unitOfPage}). Each trailer shows its
 * own load by how full its own pages are. A train may hold more than one bed's 540 slots: the limit is per trailer.
 *
 * @param jackknife degrees two units may stand at, at most
 * @param slowFrom  steering that bends the train further slows from this share of the limit on (0 .. 1)
 * @param trailers  the towed units, front to back
 * @param seatUnits per seat of the vehicle: the unit it is on (0 = the driven one)
 * @param ground    the top speed's share on each kind of ground (missing = 1)
 * @param animal    the draft animal's moving parts, or null
 * @param parts     spinning parts of the driven unit
 * @param reach     how far from the driven unit's centre the whole train may reach (blocks; for chunk loading)
 * @param rearAxle  where the driven unit turns: its rear axle, forward of its centre (blocks; {@link VehiclePhysics#trainTurn})
 * @param reverseLimit backing up stops at this angle (degrees, at most jackknife)
 * @param semi     a 5th-generation semi truck's trailer kinds ({@code vehicle.semi}, {@link SemiSpec}): its one trailer is
 *                 the kind it has now ({@link #withKind}); null for every other train
 */
public record TrainSpec(double jackknife, double slowFrom, List<Trailer> trailers, List<Integer> seatUnits, Map<Surface, Double> ground,
                        Animal animal, List<Part> parts, double reach, double rearAxle, double reverseLimit, SemiSpec semi) {

    /** Not a semi (every train but the 5th-generation trucks). */
    public TrainSpec(double jackknife, double slowFrom, List<Trailer> trailers, List<Integer> seatUnits, Map<Surface, Double> ground,
                     Animal animal, List<Part> parts, double reach, double rearAxle, double reverseLimit) {
        this(jackknife, slowFrom, trailers, seatUnits, ground, animal, parts, reach, rearAxle, reverseLimit, null);
    }

    /** The driven unit turning about its centre, backing up to the jack-knife limit (the layout before rear-axle). */
    public TrainSpec(double jackknife, double slowFrom, List<Trailer> trailers, List<Integer> seatUnits, Map<Surface, Double> ground,
                     Animal animal, List<Part> parts, double reach) {
        this(jackknife, slowFrom, trailers, seatUnits, ground, animal, parts, reach, 0, jackknife);
    }

    /** Kinds of ground the train cares about (see {@link TrainPhysics.Ground}). */
    public enum Surface { OTHER, FARMLAND, PATH, DIRT, GRASS }

    /** Without a {@code ground:} section: what a wheeled cart feels on rough ground. */
    public static final Map<Surface, Double> DEFAULT_GROUND = Map.of(Surface.FARMLAND, 0.6, Surface.PATH, 0.9, Surface.DIRT, 0.85,
            Surface.GRASS, 0.95);

    /**
     * One towed unit. unit: its collision box and wheels as a vehicle of their own (no seats, never driven), used for its
     * moves; its state's place is the box's centre. axle: where it turns, its (effective) axle, forward of that centre
     * (the mean of its wheels: one axle or a tandem's middle); the tongue reaches from there to its hitch. origin: where
     * its model (and the config's wheels, load) are drawn from, forward of the centre. Both 0 for a unit whose box is
     * centred on its one axle (every unit without {@code overhang:}).
     */
    public record Trailer(NamespacedKey model, float bodyScale, VehicleSpec.Vec hitch, double tongue, VehicleSpec unit,
                          VehicleSpec.Cargo cargo, double axle, double origin) {

        public Trailer(NamespacedKey model, float bodyScale, VehicleSpec.Vec hitch, double tongue, VehicleSpec unit, VehicleSpec.Cargo cargo) {
            this(model, bodyScale, hitch, tongue, unit, cargo, 0, 0);
        }

        /** Forward of the box centre to the end of its tongue (its kingpin: where it hangs on the unit in front). */
        public double front() {
            return axle + tongue;
        }
    }

    /**
     * A draft animal's moving parts. Its legs swing back and forth by {@code swing} degrees as it walks (one full step
     * every {@code stride} blocks, each leg at its own {@code phase} of it: a walk), its head bobs up and down by
     * {@code bob} blocks twice a stride. It walks as far as the vehicle moves (see {@link Gait}). steps: a hoof sound every
     * so many blocks, or null.
     */
    public record Animal(double stride, double swing, List<Leg> legs, NamespacedKey head, VehicleSpec.Vec headAt, double bob,
                         VehicleSpec.Roll steps) {}

    /** A leg model swung about its top (the model's (8, 8, 8)), at its hip, phase 0 .. 1 of the stride. */
    public record Leg(NamespacedKey model, VehicleSpec.Vec at, double phase) {}

    /**
     * A part of the driven unit that turns about its own (8, 8, 8): axis x (across) or z (along). Spin ENGINE: while
     * someone drives, idle degrees a tick standing, top at top speed (a flywheel); ROLL: rolls like a wheel of this
     * radius (a tractor's big rear wheels).
     */
    public record Part(NamespacedKey model, VehicleSpec.Vec at, char axis, Spin spin, double idle, double top, double radius) {}

    public enum Spin { ENGINE, ROLL }

    /** Reads {@code vehicle.train} (v: the vehicle section). */
    public static TrainSpec parse(ConfigurationSection v, String namespace, Predicate<String> modelExists) {
        ConfigurationSection t = v.getConfigurationSection("train");
        if (t == null) throw new IllegalArgumentException("vehicle.train 이 없음");
        double jack = t.getDouble("jackknife", 55);
        if (jack < 10 || jack > 89) throw new IllegalArgumentException("vehicle.train.jackknife 는 10 ~ 89 (도)");
        double slow = t.getDouble("slow-from", 0.6);
        if (slow < 0 || slow >= 1) throw new IllegalArgumentException("vehicle.train.slow-from 은 0 이상 1 미만");
        double reverseLimit = t.getDouble("reverse-limit", jack);
        if (reverseLimit < 10 || reverseLimit > jack) throw new IllegalArgumentException("vehicle.train.reverse-limit 는 10 ~ jackknife (도)");
        // the driven unit turns about its rear axle (a car's back wheels; the tiller's hitch: it bends there). Default: its
        // wheels that do not steer, else its centre
        double rearAxle = t.contains("rear-axle") ? t.getDouble("rear-axle") : rearWheels(v);
        double halfLength = v.getDoubleList("size").isEmpty() ? 4 : v.getDoubleList("size").getFirst() / 2;
        if (Math.abs(rearAxle) > halfLength + 1e-9) throw new IllegalArgumentException("vehicle.train.rear-axle 는 끄는 쪽 안 (앞뒤 ±길이/2)");
        List<Trailer> trailers = new ArrayList<>();
        float scale = (float) v.getDouble("body-scale", 1);
        SemiSpec semi = null;
        if (v.isConfigurationSection("semi")) {
            // a semi truck: its one trailer is whichever kind it has (SemiSpec), the default one to start with
            if (!t.getMapList("trailers").isEmpty()) throw new IllegalArgumentException("vehicle.semi: 트레일러는 semi.trailers 에만 (train.trailers 는 비워 둠)");
            semi = SemiSpec.parse(v.getConfigurationSection("semi"), scale, namespace, modelExists, rearAxle);
            trailers.add(semi.current().trailer());
        }
        for (Map<?, ?> m : t.getMapList("trailers")) {
            double frontAxle = trailers.isEmpty() ? rearAxle : trailers.getLast().axle();
            trailers.add(trailer(section(m), scale, namespace, modelExists, trailers.size() + 1, frontAxle, null));
        }
        if (trailers.isEmpty()) throw new IllegalArgumentException("vehicle.train.trailers 가 비어 있음");
        if (trailers.size() > 4) throw new IllegalArgumentException("vehicle.train.trailers 는 4개까지");

        List<Integer> seatUnits = new ArrayList<>();
        for (Map<?, ?> m : v.getMapList("seats")) {
            int u = section(m).getInt("unit", 0);
            if (u < 0 || u > trailers.size()) throw new IllegalArgumentException("vehicle.seats.unit 은 0 ~ " + trailers.size() + " (0 = 끄는 쪽)");
            seatUnits.add(u);
        }

        Map<Surface, Double> ground = new EnumMap<>(Surface.class);
        if (t.isConfigurationSection("ground")) {
            ConfigurationSection g = t.getConfigurationSection("ground");
            for (String k : g.getKeys(false)) {
                Surface s;
                try {
                    s = Surface.valueOf(k.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("vehicle.train.ground: 모르는 땅 " + k + " (farmland, path, dirt, grass)");
                }
                double f = g.getDouble(k);
                if (f < 0.2 || f > 1) throw new IllegalArgumentException("vehicle.train.ground." + k + " 는 0.2 ~ 1");
                ground.put(s, f);
            }
        } else {
            ground.putAll(DEFAULT_GROUND);
        }

        Animal animal = t.isConfigurationSection("animal") ? animal(t.getConfigurationSection("animal"), namespace, modelExists) : null;
        List<Part> parts = new ArrayList<>();
        for (Map<?, ?> m : t.getMapList("parts")) parts.add(part(section(m), namespace, modelExists));

        double reach = reach(trailers);
        if (semi != null) for (SemiSpec.Kind k : semi.kinds().values()) reach = Math.max(reach, reach(List.of(k.trailer())));
        return new TrainSpec(jack, slow, List.copyOf(trailers), List.copyOf(seatUnits), Map.copyOf(ground), animal, List.copyOf(parts), reach,
                rearAxle, reverseLimit, semi);
    }

    /** The farthest a unit reaches behind the driven one: every hitch and tongue in a line, plus the last unit's half length. */
    static double reach(List<Trailer> trailers) {
        double reach = 0;
        for (Trailer tr : trailers) reach += Math.abs(tr.hitch().forward()) + tr.tongue() + Math.abs(tr.axle());
        Trailer last = trailers.getLast();
        return reach + Math.hypot(last.unit().length(), last.unit().width()) / 2 + 1;
    }

    /**
     * A semi truck with another kind of trailer on its fifth wheel (SemiSpec: one of its kinds); anything else, or a kind it
     * does not know, as it is. Its reach stays the longest of its kinds' (the chunks it needs do not change with it).
     */
    public TrainSpec withKind(String kind) {
        if (semi == null || kind == null || !semi.kinds().containsKey(kind) || kind.equals(semi.kind())) return this;
        return new TrainSpec(jackknife, slowFrom, List.of(semi.kinds().get(kind).trailer()), seatUnits, ground, animal, parts, reach, rearAxle,
                reverseLimit, semi.with(kind));
    }

    /** The middle of the driven unit's wheels that do not steer (forward of its centre); 0 when all steer or it has none. */
    private static double rearWheels(ConfigurationSection v) {
        double sum = 0;
        int n = 0;
        for (Map<?, ?> m : v.getMapList("wheels")) {
            ConfigurationSection w = section(m);
            if (w.getBoolean("steer")) continue;
            List<Double> at = w.getDoubleList("at");
            if (at.size() != 3) continue;
            sum += at.get(2);
            n++;
        }
        return n == 0 ? 0 : sum / n;
    }

    /** The longest tongue (blocks): a semi-trailer's kingpin is far ahead of its axles. */
    public static final double MAX_TONGUE = 12;

    /**
     * frontAxle: the axle of the unit it hangs on, forward of that unit's centre (the driven unit's rear axle, a trailer's
     * axle): {@code fifth-wheel:} is measured from there.
     */
    static Trailer trailer(ConfigurationSection s, float scale, String ns, Predicate<String> exists, int n, double frontAxle, VehicleSpec.Vec fixed) {
        String what = fixed != null ? "vehicle.semi.trailers." + s.getName() : "vehicle.train.trailers[" + n + "]";
        NamespacedKey model = model(s.getString("model"), what + ".model", ns, exists);
        VehicleSpec.Vec hitch;
        if (fixed != null) {
            hitch = fixed;   // a semi's kinds all hang on the head's fifth wheel (SemiSpec)
        } else if (s.contains("fifth-wheel")) {
            if (s.contains("hitch")) throw new IllegalArgumentException(what + ": hitch 와 fifth-wheel 중 하나만");
            VehicleSpec.Vec fw = vec(s, "fifth-wheel", what + ".fifth-wheel");
            hitch = new VehicleSpec.Vec(fw.right(), fw.up(), fw.forward() + frontAxle);
        } else {
            hitch = vec(s, "hitch", what + ".hitch");
        }
        double tongue = s.getDouble("tongue", 0);
        if (tongue < 0.5 || tongue > MAX_TONGUE)
            throw new IllegalArgumentException(what + ".tongue 는 0.5 ~ " + (int) MAX_TONGUE + " (블록, 바퀴 축에서 연결점까지)");
        if (n > 1 && hitch.forward() - frontAxle > 1.5) throw new IllegalArgumentException(what + ".hitch: 앞 트레일러의 바퀴 축 근처나 그 뒤쪽");
        List<Double> size = s.getDoubleList("size");
        if (size.size() != 3 || size.stream().anyMatch(d -> d <= 0)) throw new IllegalArgumentException(what + ".size 는 [길이, 너비, 높이] (블록)");
        // the body's ends from the point its model, wheels and load are given from (overhang: [front, rear]); without it
        // the box is centred there
        double length = size.get(0), origin = 0;
        if (s.contains("overhang")) {
            List<Double> o = s.getDoubleList("overhang");
            if (o.size() != 2 || o.get(0) < 0 || o.get(1) < 0 || o.get(0) + o.get(1) <= 0.5)
                throw new IllegalArgumentException(what + ".overhang 는 [앞, 뒤] (블록, 기준점에서 몸체 앞끝·뒤끝까지)");
            length = o.get(0) + o.get(1);
            origin = (o.get(1) - o.get(0)) / 2;   // the box's centre is (front - rear) / 2 ahead of the point
        }
        double radius = s.getDouble("wheel-radius", 0);
        if (radius <= 0) throw new IllegalArgumentException(what + ".wheel-radius 는 0보다 커야 함");
        NamespacedKey wheel = model(s.getString("wheel"), what + ".wheel", ns, exists);
        List<VehicleSpec.Wheel> wheels = new ArrayList<>();
        double axle = 0;
        for (Map<?, ?> m : s.getMapList("wheels")) {
            VehicleSpec.Vec at = vec(section(m), "at", what + ".wheels.at");
            wheels.add(new VehicleSpec.Wheel(new VehicleSpec.Vec(at.right(), at.up(), at.forward() + origin), false));
            axle += at.forward() + origin;
        }
        if (wheels.isEmpty()) throw new IllegalArgumentException(what + ".wheels 가 비어 있음");
        axle /= wheels.size();   // more than one axle: it turns about their middle
        if (Math.abs(axle) > length / 2) throw new IllegalArgumentException(what + ".wheels: 바퀴 축이 몸체 밖");
        double step = s.getDouble("step-height", 1.0);
        if (step < 0 || step > 1.5) throw new IllegalArgumentException(what + ".step-height 는 0 ~ 1.5");
        VehicleSpec.Cargo cargo = null;
        if (s.isConfigurationSection("cargo")) {
            ConfigurationSection c = s.getConfigurationSection("cargo");
            int slots = c.getInt("slots");
            if (slots < VehicleSpec.Cargo.PAGE || slots > VehicleSpec.Cargo.PAGE * VehicleSpec.Cargo.MAX_PAGES || slots % VehicleSpec.Cargo.PAGE != 0)
                throw new IllegalArgumentException(what + ".cargo.slots 는 45 의 배수, 45 ~ " + VehicleSpec.Cargo.PAGE * VehicleSpec.Cargo.MAX_PAGES);
            List<NamespacedKey> stages = new ArrayList<>();
            for (String st : c.getStringList("stages")) stages.add(model(st, what + ".cargo.stages", ns, exists));
            VehicleSpec.Vec at = vec(c, "at", what + ".cargo.at");
            cargo = new VehicleSpec.Cargo(slots / VehicleSpec.Cargo.PAGE, 0, new VehicleSpec.Vec(at.right(), at.up(), at.forward() + origin), List.copyOf(stages));
        }
        // the unit as a vehicle of its own: rolls to a stop like a pulled cart, never driven; its footprint one turned box
        VehicleSpec unit = new VehicleSpec(scale, 1, 1, 1, 8, 8, 90, 1, step, length, size.get(1), size.get(2),
                s.getDouble("click-height", Math.min(1.2, size.get(2))), wheel, radius, List.copyOf(wheels), List.of(), null, null, cargo, null, null,
                VehicleSpec.Extras.TOWED);
        return new Trailer(model, (float) s.getDouble("body-scale", scale), hitch, tongue, unit, cargo, axle, origin);
    }

    private static Animal animal(ConfigurationSection a, String ns, Predicate<String> exists) {
        double stride = a.getDouble("stride", 1.6);
        if (stride < 0.3 || stride > 6) throw new IllegalArgumentException("vehicle.train.animal.stride 는 0.3 ~ 6 (블록)");
        double swing = a.getDouble("swing", 25);
        if (swing < 0 || swing > 60) throw new IllegalArgumentException("vehicle.train.animal.swing 은 0 ~ 60 (도)");
        List<Leg> legs = new ArrayList<>();
        for (Map<?, ?> m : a.getMapList("legs")) {
            ConfigurationSection l = section(m);
            double phase = l.getDouble("phase", 0);
            if (phase < 0 || phase >= 1) throw new IllegalArgumentException("vehicle.train.animal.legs.phase 는 0 이상 1 미만");
            legs.add(new Leg(model(l.getString("model"), "vehicle.train.animal.legs.model", ns, exists), vec(l, "at", "vehicle.train.animal.legs.at"), phase));
        }
        NamespacedKey head = null;
        VehicleSpec.Vec headAt = null;
        double bob = 0;
        if (a.isConfigurationSection("head")) {
            ConfigurationSection h = a.getConfigurationSection("head");
            head = model(h.getString("model"), "vehicle.train.animal.head.model", ns, exists);
            headAt = vec(h, "at", "vehicle.train.animal.head.at");
            bob = h.getDouble("bob", 0.04);
            if (bob < 0 || bob > 0.3) throw new IllegalArgumentException("vehicle.train.animal.head.bob 은 0 ~ 0.3 (블록)");
        }
        VehicleSpec.Roll steps = null;
        if (a.isConfigurationSection("steps")) {
            ConfigurationSection r = a.getConfigurationSection("steps");
            String key = r.getString("key");
            if (key == null || NamespacedKey.fromString(key.trim()) == null) throw new IllegalArgumentException("vehicle.train.animal.steps.key 가 없음");
            steps = new VehicleSpec.Roll(key.trim(), (float) Math.clamp(r.getDouble("volume", 0.25), 0.01, 1),
                    (float) Math.clamp(r.getDouble("pitch", 1), VehicleSounds.MIN_PITCH, VehicleSounds.MAX_PITCH), Math.clamp(r.getDouble("every", 0.8), 0.3, 8));
        }
        return new Animal(stride, swing, List.copyOf(legs), head, headAt, bob, steps);
    }

    private static Part part(ConfigurationSection p, String ns, Predicate<String> exists) {
        String axis = p.getString("axis", "x");
        if (!axis.equals("x") && !axis.equals("z")) throw new IllegalArgumentException("vehicle.train.parts.axis 는 x 또는 z");
        Spin spin;
        try {
            spin = Spin.valueOf(p.getString("spin", "engine").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("vehicle.train.parts.spin 은 engine 또는 roll");
        }
        double idle = p.getDouble("idle", 20), top = p.getDouble("top", 45), radius = p.getDouble("radius", 0.5);
        if (idle < 0 || top < idle || top > 80) throw new IllegalArgumentException("vehicle.train.parts: 0 <= idle <= top <= 80 (도/틱)");
        if (radius <= 0) throw new IllegalArgumentException("vehicle.train.parts.radius 는 0보다 커야 함");
        return new Part(model(p.getString("model"), "vehicle.train.parts.model", ns, exists), vec(p, "at", "vehicle.train.parts.at"),
                axis.charAt(0), spin, idle, top, radius);
    }

    // ------------------------------------------------------------------------------------------
    // The beds of all trailers as one storage
    // ------------------------------------------------------------------------------------------

    /** All trailers' beds together, as the vehicle's storage (its pages, no load model of its own). */
    public VehicleSpec.Cargo cargo() {
        int pages = 0;
        for (Trailer t : trailers) if (t.cargo() != null) pages += t.cargo().pages();
        return pages == 0 ? null : new VehicleSpec.Cargo(pages, 0, new VehicleSpec.Vec(0, 0, 0), List.of());
    }

    /** Every slot of every trailer. */
    public int slots() {
        int n = 0;
        for (Trailer t : trailers) if (t.cargo() != null) n += t.cargo().slots();
        return n;
    }

    /** The first page of a unit's bed (unit 1 = the first trailer) in the storage; -1 if it has none. */
    public int firstPage(int unit) {
        if (unit < 1 || unit > trailers.size() || trailers.get(unit - 1).cargo() == null) return -1;
        int p = 0;
        for (int i = 0; i < unit - 1; i++) if (trailers.get(i).cargo() != null) p += trailers.get(i).cargo().pages();
        return p;
    }

    /** The unit whose bed shows this page (pages past the last bed: the last one with a bed). */
    public int unitOfPage(int page) {
        int p = 0, last = -1;
        for (int i = 0; i < trailers.size(); i++) {
            VehicleSpec.Cargo c = trailers.get(i).cargo();
            if (c == null) continue;
            last = i + 1;
            if (page < p + c.pages()) return i + 1;
            p += c.pages();
        }
        return last;
    }

    /** How many slots of a unit's bed hold something (storage: all beds, null = empty slots). */
    public int used(Object[] storage, int unit) {
        int first = firstPage(unit);
        if (first < 0 || storage == null) return 0;
        int from = first * VehicleSpec.Cargo.PAGE, to = Math.min(storage.length, from + trailers.get(unit - 1).cargo().slots());
        int n = 0;
        for (int i = from; i < to; i++) if (storage[i] != null) n++;
        return n;
    }

    /** The load model a unit's bed shows now (null = none): by how full its own pages are ({@link CargoStages}). */
    public NamespacedKey stage(Object[] storage, int unit) {
        return stage(storage, unit, null, 0);
    }

    /**
     * The load model a unit's bed shows now (null = none): the fuller of its own slots and its own weight over its part of
     * the train's payload (the payload is the whole train's, {@link #unitPayload}); slotWeight null = nothing weighs.
     *
     * @param slotWeight what a slot of the storage weighs
     * @param payload    the whole train's payload (0 = no limit: slots only)
     */
    public NamespacedKey stage(Object[] storage, int unit, java.util.function.IntToDoubleFunction slotWeight, double payload) {
        if (unit < 1 || unit > trailers.size()) return null;
        VehicleSpec.Cargo c = trailers.get(unit - 1).cargo();
        if (c == null || c.stages().isEmpty()) return null;
        double weight = slotWeight == null ? 0 : weight(storage, unit, slotWeight);
        int s = CargoStages.stage(used(storage, unit), c.slots(), weight, unitPayload(unit, payload), c.stages().size());
        return s <= 0 ? null : c.stages().get(s - 1);
    }

    /** What a unit's own bed weighs (the filled slots of its pages). */
    public double weight(Object[] storage, int unit, java.util.function.IntToDoubleFunction slotWeight) {
        int first = firstPage(unit);
        if (first < 0 || storage == null) return 0;
        int from = first * VehicleSpec.Cargo.PAGE, to = Math.min(storage.length, from + trailers.get(unit - 1).cargo().slots());
        double sum = 0;
        for (int i = from; i < to; i++) if (storage[i] != null) sum += Math.max(0, slotWeight.applyAsDouble(i));
        return sum;
    }

    /** A unit's part of the train's payload: by its share of all the slots (0 = it has no bed, or no limit). */
    public double unitPayload(int unit, double payload) {
        int all = slots();
        if (firstPage(unit) < 0 || all <= 0 || !(payload > 0)) return 0;
        return payload * trailers.get(unit - 1).cargo().slots() / all;
    }

    /** The unit a seat is on. */
    public int seatUnit(int seat) {
        return seat >= 0 && seat < seatUnits.size() ? seatUnits.get(seat) : 0;
    }

    /** The top speed's share on this ground. */
    public double ground(Surface s) {
        return s == null ? 1 : ground.getOrDefault(s, 1.0);
    }

    /** Every model the train shows besides the driven unit's body and wheels. */
    public List<NamespacedKey> models() {
        List<NamespacedKey> out = new ArrayList<>();
        for (Trailer t : trailers) {
            out.add(t.model());
            out.add(t.unit().wheelModel());
            if (t.cargo() != null) out.addAll(t.cargo().stages());
        }
        if (semi != null) for (NamespacedKey k : semi.models()) if (!out.contains(k)) out.add(k);
        if (animal != null) {
            for (Leg l : animal.legs()) out.add(l.model());
            if (animal.head() != null) out.add(animal.head());
        }
        for (Part p : parts) out.add(p.model());
        return out;
    }

    // ------------------------------------------------------------------------------------------

    static NamespacedKey model(String name, String what, String namespace, Predicate<String> modelExists) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException(what + " 모델이 없음");
        if (name.contains(":")) {
            NamespacedKey k = NamespacedKey.fromString(name);
            if (k == null) throw new IllegalArgumentException(what + ": 잘못된 모델 id " + name);
            return k;
        }
        if (!modelExists.test(name)) throw new IllegalArgumentException(what + ": models/" + name + ".bbmodel 이 없음");
        return new NamespacedKey(namespace, "model/" + name);
    }

    static VehicleSpec.Vec vec(ConfigurationSection s, String key, String what) {
        List<Double> l = s.getDoubleList(key);
        if (l.size() != 3) throw new IllegalArgumentException(what + " 는 [오른쪽, 위, 앞] (블록)");
        return new VehicleSpec.Vec(l.get(0), l.get(1), l.get(2));
    }

    static ConfigurationSection section(Map<?, ?> map) {
        return new YamlConfiguration().createSection("entry", map);
    }
}
