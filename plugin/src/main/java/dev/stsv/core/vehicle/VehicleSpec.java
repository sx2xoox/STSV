package dev.stsv.core.vehicle;

import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * A custom item's {@code vehicle:} section (content items/*.yml, see content/stsv/items/vehicles.yml): how it drives,
 * how big it is, where its wheels, seats, light bar and load go. Positions are {@link Vec} [right, up, forward] in blocks
 * from the vehicle's ground centre. Pure (unit-tested).
 *
 * @param bodyScale    the body model's display scale (bodies are drawn at half size: 2)
 * @param speed        top speed forward, blocks per second (the server caps it: vehicles.max-speed)
 * @param reverseSpeed top speed backward
 * @param acceleration blocks/s² while W is held
 * @param brake        blocks/s² while braking (S while going forward, W while reversing, both)
 * @param coast        blocks/s² lost with no key held
 * @param turnRate     degrees per second at turnSpeed or faster; slower turns less, standing still not at all
 * @param stepHeight   ledges it drives up without stopping (1 = a block; slabs and stairs are smooth)
 * @param length       collision size [length, width, height] (blocks)
 * @param clickHeight  how high its click boxes reach (below a seated rider's eyes, so they do not block the view)
 * @param seats        the first is the driver's
 * @param lights       the roof light bar (Ctrl = siren on / off), or null
 * @param horn         the horn (space), or null
 * @param cargo        a storage bed (the truck, the hand cart), or null
 * @param engine       its driving sound, or null (silent)
 * @param pull         pulled by a player on foot instead of driven (the hand cart: no seats), or null
 * @param extras       two-wheelers' lean, spinning parts (a pedal crank), all-terrain ({@link Extras#NONE}: none of them)
 * @param train        towed units behind it (articulated: the ox cart, the power tiller, the tractor), or null; then
 *                     {@code cargo} is all their beds together ({@link TrainSpec#cargo})
 * @param water        floats and moves on water only (the fishing boat, {@link BoatPhysics}), or null
 * @param generation   its rung on the 탈것 세대 사다리 ({@code generation:} 1 ~ 5; 0 = none: event, special and fun vehicles).
 *                     The economy server's 기사 drive 4th-generation land vehicles (and later 5th)
 */
public record VehicleSpec(
        float bodyScale,
        double speed, double reverseSpeed, double acceleration, double brake, double coast,
        double turnRate, double turnSpeed, double stepHeight,
        double length, double width, double height, double clickHeight,
        NamespacedKey wheelModel, double wheelRadius, List<Wheel> wheels,
        List<Vec> seats,
        Lights lights, Horn horn, Cargo cargo, Engine engine, Pull pull, Extras extras, TrainSpec train, Water water, int generation
) {

    /** Without a generation (0). */
    public VehicleSpec(float bodyScale, double speed, double reverseSpeed, double acceleration, double brake, double coast,
                       double turnRate, double turnSpeed, double stepHeight, double length, double width, double height, double clickHeight,
                       NamespacedKey wheelModel, double wheelRadius, List<Wheel> wheels, List<Vec> seats,
                       Lights lights, Horn horn, Cargo cargo, Engine engine, Pull pull, Extras extras, TrainSpec train, Water water) {
        this(bodyScale, speed, reverseSpeed, acceleration, brake, coast, turnRate, turnSpeed, stepHeight, length, width, height, clickHeight,
                wheelModel, wheelRadius, wheels, seats, lights, horn, cargo, engine, pull, extras, train, water, 0);
    }

    /** Without extras (no lean, no spinning parts, slowed on rough ground like a car), without towed units, a land vehicle. */
    public VehicleSpec(float bodyScale, double speed, double reverseSpeed, double acceleration, double brake, double coast,
                       double turnRate, double turnSpeed, double stepHeight, double length, double width, double height, double clickHeight,
                       NamespacedKey wheelModel, double wheelRadius, List<Wheel> wheels, List<Vec> seats,
                       Lights lights, Horn horn, Cargo cargo, Engine engine, Pull pull) {
        this(bodyScale, speed, reverseSpeed, acceleration, brake, coast, turnRate, turnSpeed, stepHeight, length, width, height, clickHeight,
                wheelModel, wheelRadius, wheels, seats, lights, horn, cargo, engine, pull, Extras.NONE, null, null);
    }

    /** Without towed units, a land vehicle. */
    public VehicleSpec(float bodyScale, double speed, double reverseSpeed, double acceleration, double brake, double coast,
                       double turnRate, double turnSpeed, double stepHeight, double length, double width, double height, double clickHeight,
                       NamespacedKey wheelModel, double wheelRadius, List<Wheel> wheels, List<Vec> seats,
                       Lights lights, Horn horn, Cargo cargo, Engine engine, Pull pull, Extras extras) {
        this(bodyScale, speed, reverseSpeed, acceleration, brake, coast, turnRate, turnSpeed, stepHeight, length, width, height, clickHeight,
                wheelModel, wheelRadius, wheels, seats, lights, horn, cargo, engine, pull, extras, null, null);
    }

    /** A land vehicle (no {@code water:} section). */
    public VehicleSpec(float bodyScale, double speed, double reverseSpeed, double acceleration, double brake, double coast,
                       double turnRate, double turnSpeed, double stepHeight, double length, double width, double height, double clickHeight,
                       NamespacedKey wheelModel, double wheelRadius, List<Wheel> wheels, List<Vec> seats,
                       Lights lights, Horn horn, Cargo cargo, Engine engine, Pull pull, Extras extras, TrainSpec train) {
        this(bodyScale, speed, reverseSpeed, acceleration, brake, coast, turnRate, turnSpeed, stepHeight, length, width, height, clickHeight,
                wheelModel, wheelRadius, wheels, seats, lights, horn, cargo, engine, pull, extras, train, null);
    }

    /**
     * What some vehicles have besides the usual (content/stsv/items/vehicles_road.yml).
     *
     * @param lean       degrees the body (with its wheels, load and spinning parts) leans into a full turn at turn-speed or
     *                   faster (a bicycle, a motorbike); 0 = it stays upright
     * @param spinners   parts that turn with the wheels (a bicycle's pedal crank)
     * @param allTerrain not slowed on rough ground (sand, gravel, snow, mud) or soul sand ({@link VehiclePhysics#slowdown})
     * @param overCap    its own top speed holds even over the server's (vehicles.max-speed): the sports car
     * @param drift      it drifts ({@link Drift}), or null
     * @param dress      its moving parts and name plates ({@link Dress})
     * @param fun        what a 특별 탈것 does besides driving ({@link FunSpec}: bouncing, hovering, bucking ...), or null
     * @param oriented   its collision footprint is one box turned with it (a train's towed unit: {@link VehiclePhysics#footprint}),
     *                   not a row of axis-aligned squares
     * @param work       a working machine, not a hauling vehicle ({@code work: true}: the 굴착 차량): it has a generation and a
     *                   hold a dock buys from, but the economy server's 직원 do not take it on a run
     * @param worldTravel it goes along when its owner, at its wheel, travels between the build and the wild world
     *                   ({@code world-travel: true}; WorldsModule#travel)
     */
    public record Extras(double lean, List<Spinner> spinners, boolean allTerrain, boolean overCap, Drift drift, Dress dress, FunSpec fun,
                         boolean oriented, boolean work, boolean worldTravel) {
        public static final Extras NONE = new Extras(0, List.of(), false, false, null, Dress.NONE, null);
        /** A towed unit's: nothing but the turned collision box. */
        public static final Extras TOWED = new Extras(0, List.of(), false, false, null, Dress.NONE, null, true);

        public Extras(double lean, List<Spinner> spinners, boolean allTerrain, boolean overCap, Drift drift, Dress dress, FunSpec fun,
                      boolean oriented) {
            this(lean, spinners, allTerrain, overCap, drift, dress, fun, oriented, false, false);
        }

        public Extras(double lean, List<Spinner> spinners, boolean allTerrain, boolean overCap, Drift drift, Dress dress, FunSpec fun) {
            this(lean, spinners, allTerrain, overCap, drift, dress, fun, false);
        }

        public Extras(double lean, List<Spinner> spinners, boolean allTerrain, boolean overCap, Drift drift, Dress dress) {
            this(lean, spinners, allTerrain, overCap, drift, dress, null);
        }

        public Extras(double lean, List<Spinner> spinners, boolean allTerrain, boolean overCap, Drift drift) {
            this(lean, spinners, allTerrain, overCap, drift, Dress.NONE);
        }

        public Extras(double lean, List<Spinner> spinners, boolean allTerrain) {
            this(lean, spinners, allTerrain, false, null);
        }

        public Extras(double lean, List<Spinner> spinners, boolean allTerrain, boolean overCap) {
            this(lean, spinners, allTerrain, overCap, null);
        }
    }

    /**
     * Drifting ({@code drift:} in the item file; {@link VehiclePhysics#step}): with Ctrl (the sprint key) held while
     * steering at minSpeed or faster, the nose turns {@code turn} times as fast and swings up to {@code angle} degrees
     * off the way the car goes, {@code build} degrees a second; let go it comes back {@code recover} degrees a second.
     * Sliding at the full angle costs {@code drag} blocks/s of speed every second.
     */
    public record Drift(double angle, double minSpeed, double build, double recover, double turn, double drag) {}

    /**
     * What a car wears besides its body ({@code movers:} and {@code plates:} in the item file, drawn by
     * {@link VehicleDress}).
     */
    public record Dress(List<Mover> movers, List<Plate> plates) {
        public static final Dress NONE = new Dress(List.of(), List.of());
    }

    /** What moves a part: someone getting in or out, the speed, braking, the engine running. */
    public enum Channel { NONE, DOOR, SPEED, BRAKE, ENGINE }

    /**
     * A moving part: a model drawn in the body's own space (it lies on the body at rest), turned about a hinge and
     * slid as its triggers come on.
     *
     * @param hinge     a point of the axis it turns about [right, up, forward] (blocks)
     * @param axis      the axis' direction [right, up, forward]; the turn follows the right hand rule in the display's
     *                  frame (its +x is the vehicle's left)
     * @param turn      degrees it is turned when {@code when} is fully on
     * @param slide     how far it is moved when {@code slideWhen} is fully on [right, up, forward] (blocks)
     * @param seats     door: the seats whose riders open it (empty: every seat)
     * @param from      speed: the share of the top speed at which it is fully out (it starts at half of that)
     * @param ticks     ticks from rest to fully on
     */
    public record Mover(NamespacedKey model, Vec hinge, Vec axis, double turn, Channel when, Vec slide, Channel slideWhen,
                        List<Integer> seats, double from, int ticks) {}

    /**
     * A plate with the owner's name on it.
     *
     * @param at     the middle of the plate on the body's face [right, up, forward] (blocks)
     * @param back   it faces backwards (the tail's plate)
     * @param width  the plate's room (blocks): a long name is written smaller to fit
     * @param height the height of the writing (blocks)
     */
    public record Plate(Vec at, boolean back, double width, double height) {}

    /** The fastest a vehicle that goes over the server's top speed may be set (blocks/s). */
    public static final double OVER_CAP_MAX = 20;

    /** The top speed the server lets this vehicle reach: the server's cap, or its own speed when it goes over it. */
    public double cap(double serverCap) {
        return extras.overCap() ? Math.max(serverCap, speed) : serverCap;
    }

    /**
     * A part turned about its own x axis (across the vehicle) as the wheels roll: ratio turns for every wheel turn
     * (0.5 = a pedal crank geared 2:1). Drawn like a wheel: its axle at model (8, 8, 8).
     */
    public record Spinner(NamespacedKey model, Vec at, double ratio) {}

    /**
     * A boat ({@code water:} in the item file, see {@link BoatPhysics}): it floats with its keel {@code draft} blocks under
     * the water's surface, can only be pushed at {@code nudge} blocks/s when aground (off a shallow beach), rocks on the
     * waves by {@code rock} (1 = gently, 0 = still) and puffs smoke from its exhaust stack (null = none) while driven.
     * Its "wheels" are its propeller (spun about the length, not the width).
     */
    public record Water(double draft, double nudge, double rock, Vec exhaust) {}

    /** A point on the vehicle: right, up, forward (blocks) from its ground centre. */
    public record Vec(double right, double up, double forward) {}

    public record Wheel(Vec at, boolean steer) {}

    /** dark: the light bar switched off; flash: the looks shown in turn while the siren is on. */
    public record Lights(NamespacedKey dark, List<NamespacedKey> flash, Vec at) {}

    /**
     * The horn (space, held: {@link VehicleSounds}). sound: the resource pack's hold clip (sounds while space is down, stopped
     * on release), release: its short tail played on release (null = none); volume 1 = heard about 16 blocks away (1.5 =
     * 24). Without the pack's sounds (config vehicles.horn.custom-sound: false) the vanilla sound key plays instead, once
     * per press: `times` times (빵 / 빵빵), `gap` ticks apart, at this pitch.
     */
    public record Horn(String sound, String release, float volume, String vanilla, float pitch, int times, int gap) {}

    /**
     * The driving sound: a resource pack sound of one segment (segmentTicks long at pitch 1, see tools/assetgen/sounds.py),
     * re-played back to back while someone drives. Pitch from idlePitch (standing) to topPitch (top speed), loudness from
     * idleVolume (0 = silent while standing) to volume (at most 1: heard 16 blocks away).
     */
    public record Engine(String sound, float volume, float idleVolume, float idlePitch, float topPitch, int segmentTicks) {}

    /**
     * A storage bed: pages of 45 slots (a chest page, its bottom row the page buttons). In the item file as
     * {@code slots} (whole rows of 9: 27 = a small chest, 180 = 4 pages) or {@code pages}. A last page that is not
     * full shows its missing slots locked (a one-page bed of fewer rows opens as a smaller chest: {@link CargoPages#viewSize}).
     *
     * @param pages  pages of 45 slots it is shown in (the last one may be part full)
     * @param behind clicks this far forward or further back open it (blocks, the bed's front edge)
     * @param stages load models by how full it is (see {@link CargoStages}); none for a closed box
     * @param slots  how many slots it holds
     * @param payload  the most weight it carries (kg-like units: README "적재 무게"; the weights come from a content plugin,
     *                 {@link VehicleModule#cargoWeight}); in the item file {@code cargo.payload} (a train: {@code vehicle.payload},
     *                 the whole train), else {@link #defaultPayload}
     * @param accepts  the name of the filter that says what it takes ({@code cargo.accepts: minerals}: the 굴착 차량's hold
     *                 takes ore and blocks only; {@link VehicleModule#cargoFilter}), or null: anything
     */
    public record Cargo(int pages, double behind, Vec at, List<NamespacedKey> stages, int slots, double payload, String accepts) {
        public static final int PAGE = 45;

        /** A bed that takes anything. */
        public Cargo(int pages, double behind, Vec at, List<NamespacedKey> stages, int slots, double payload) {
            this(pages, behind, at, stages, slots, payload, null);
        }

        /** The most pages a bed may have (810 slots: the 탑차's 720 and some room). */
        public static final int MAX_PAGES = 18;
        /** Slots come in whole rows. */
        public static final int ROW = 9;

        /** A bed of whole pages. */
        public Cargo(int pages, double behind, Vec at, List<NamespacedKey> stages) {
            this(pages, behind, at, stages, pages * PAGE);
        }

        /** A bed with the payload its slots give ({@link #defaultPayload}). */
        public Cargo(int pages, double behind, Vec at, List<NamespacedKey> stages, int slots) {
            this(pages, behind, at, stages, slots, defaultPayload(slots));
        }

        /** The payload of a bed whose file gives none: 2 per slot (a 450-slot truck about 900). */
        public static double defaultPayload(int slots) {
            return Math.max(1, slots * 2.0);
        }

        /** The same bed carrying this much. */
        public Cargo withPayload(double payload) {
            return new Cargo(pages, behind, at, stages, slots, payload, accepts);
        }

        /** The same bed taking only what the named filter lets in ({@link VehicleModule#cargoFilter}; null = anything). */
        public Cargo withAccepts(String accepts) {
            return new Cargo(pages, behind, at, stages, slots, payload, accepts);
        }
    }

    /**
     * Pulled on foot (the hand cart, see {@link CartPull}): nobody rides it; a player takes its handles and it follows
     * them like a trailer, turning about its wheels.
     *
     * @param hitch    where the puller stands: this far forward of the cart's centre (its axle), blocks
     * @param slowdown the share of walking speed the puller loses (0.3 = 30 % slower); sprinting adds nothing to it
     * @param release  the puller lets go once they are this far from where its handles are (the cart stuck behind)
     * @param restTilt degrees it tips forward onto its handles when nobody holds them (0 = it stays level)
     * @param roll     a quiet rolling sound while it moves, or null
     */
    public record Pull(double hitch, double slowdown, double release, double restTilt, Roll roll) {}

    /** A sound played every {@code every} blocks the cart rolls (a vanilla or pack sound key). */
    public record Roll(String sound, float volume, float pitch, double every) {}

    /** Collision boxes (squares) along the length: as many as cover it, each this share of the width. */
    static final double SQUARE = 0.9;

    /**
     * Reads a vehicle section.
     *
     * @param namespace   the pack's namespace (model names without one are its .bbmodels: "ns:model/name")
     * @param modelExists whether the pack has models/&lt;name&gt;.bbmodel (a full "ns:id" model is not checked)
     */
    public static VehicleSpec parse(ConfigurationSection v, String namespace, Predicate<String> modelExists) {
        Pull pull = v.isConfigurationSection("pull") ? pull(v.getConfigurationSection("pull")) : null;
        Water water = v.isConfigurationSection("water") ? water(v.getConfigurationSection("water")) : null;
        if (water != null && pull != null) throw new IllegalArgumentException("vehicle.water: 배(water)는 끄는 탈것(pull)일 수 없음");
        // a pulled cart is not driven: its driving numbers only matter for rolling to a stop (defaults: a walk)
        boolean driven = pull == null;
        double speed = driven ? positive(v, "speed") : v.getDouble("speed", 4.3);
        double reverse = driven ? positive(v, "reverse-speed") : v.getDouble("reverse-speed", 2);
        List<Double> size = v.getDoubleList("size");
        if (size.size() != 3 || size.stream().anyMatch(d -> d <= 0)) throw new IllegalArgumentException("vehicle.size 는 [길이, 너비, 높이] (블록)");
        double wheelRadius = positive(v, "wheel-radius");
        List<Wheel> wheels = new ArrayList<>();
        for (Map<?, ?> m : v.getMapList("wheels")) {
            ConfigurationSection w = section(m);
            wheels.add(new Wheel(vec(w, "at", "vehicle.wheels.at"), w.getBoolean("steer")));
        }
        // a vehicle without wheels (a pogo stick, a broom) needs no wheel model
        NamespacedKey wheel = wheels.isEmpty() && v.getString("wheel") == null ? null : model(v.getString("wheel"), "vehicle.wheel", namespace, modelExists);
        List<Vec> seats = new ArrayList<>();
        for (Map<?, ?> m : v.getMapList("seats")) seats.add(vec(section(m), "at", "vehicle.seats.at"));
        if (seats.isEmpty() && driven) throw new IllegalArgumentException("vehicle.seats 가 비어 있음 (첫 자리가 운전석)");
        if (!seats.isEmpty() && !driven) throw new IllegalArgumentException("vehicle.seats: 끄는 탈것(pull)에는 자리가 없음 (비워 두세요)");

        Lights lights = null;
        if (v.isConfigurationSection("lights")) {
            ConfigurationSection l = v.getConfigurationSection("lights");
            List<NamespacedKey> flash = new ArrayList<>();
            for (String f : l.getStringList("flash")) flash.add(model(f, "vehicle.lights.flash", namespace, modelExists));
            if (flash.isEmpty()) throw new IllegalArgumentException("vehicle.lights.flash 가 비어 있음");
            lights = new Lights(model(l.getString("dark"), "vehicle.lights.dark", namespace, modelExists), List.copyOf(flash),
                    vec(l, "at", "vehicle.lights.at"));
        }
        Horn horn = null;
        if (v.isConfigurationSection("horn")) {
            String sound = soundKey(v.getString("horn.sound"), "vehicle.horn.sound", true);
            String release = soundKey(v.getString("horn.release"), "vehicle.horn.release", false);
            String vanilla = soundKey(v.getString("horn.vanilla", "block.note_block.didgeridoo"), "vehicle.horn.vanilla", true);
            int times = v.getInt("horn.times", 1);
            if (times < 1 || times > 4) throw new IllegalArgumentException("vehicle.horn.times 는 1 ~ 4");
            horn = new Horn(sound, release, (float) v.getDouble("horn.volume", 1.5), vanilla, (float) v.getDouble("horn.pitch", 1.0), times,
                    Math.clamp(v.getInt("horn.gap", 4), 1, 20));
        }
        Engine engine = null;
        if (v.isConfigurationSection("engine")) {
            ConfigurationSection e = v.getConfigurationSection("engine");
            float volume = (float) e.getDouble("volume", 0.4), idleVolume = (float) e.getDouble("idle-volume", 0);
            if (volume <= 0 || volume > 1 || idleVolume < 0 || idleVolume > volume)
                throw new IllegalArgumentException("vehicle.engine: 0 <= idle-volume <= volume <= 1");
            float idlePitch = (float) e.getDouble("idle-pitch", 0.7), topPitch = (float) e.getDouble("top-pitch", 1.4);
            if (idlePitch < VehicleSounds.MIN_PITCH || topPitch > VehicleSounds.MAX_PITCH || idlePitch > topPitch)
                throw new IllegalArgumentException("vehicle.engine: 0.5 <= idle-pitch <= top-pitch <= 2");
            int segment = e.getInt("segment-ticks", 10);
            if (segment < 4 || segment > 100) throw new IllegalArgumentException("vehicle.engine.segment-ticks 는 4 ~ 100");
            engine = new Engine(soundKey(e.getString("sound"), "vehicle.engine.sound", true), volume, idleVolume, idlePitch, topPitch, segment);
        }
        Cargo cargo = null;
        if (v.isConfigurationSection("cargo")) {
            ConfigurationSection c = v.getConfigurationSection("cargo");
            int slots;
            if (c.contains("slots")) {
                slots = c.getInt("slots");
                if (slots < Cargo.ROW || slots > Cargo.PAGE * Cargo.MAX_PAGES || slots % Cargo.ROW != 0)
                    throw new IllegalArgumentException("vehicle.cargo.slots 는 9 의 배수, 9 ~ " + Cargo.PAGE * Cargo.MAX_PAGES + " (한 쪽 45칸)");
            } else {
                int pages = c.getInt("pages", 1);
                if (pages < 1 || pages > Cargo.MAX_PAGES) throw new IllegalArgumentException("vehicle.cargo.pages 는 1 ~ " + Cargo.MAX_PAGES);
                slots = pages * Cargo.PAGE;
            }
            List<NamespacedKey> stages = new ArrayList<>();
            for (String s : c.getStringList("stages")) stages.add(model(s, "vehicle.cargo.stages", namespace, modelExists));
            cargo = new Cargo(CargoPages.pages(slots), c.getDouble("behind", 0), vec(c, "at", "vehicle.cargo.at"), List.copyOf(stages), slots);
            if (c.contains("payload")) cargo = cargo.withPayload(payload(c.getDouble("payload"), "vehicle.cargo.payload"));
            if (c.contains("accepts")) {
                String accepts = c.getString("accepts", "").trim().toLowerCase(java.util.Locale.ROOT);
                if (!accepts.matches("[a-z0-9_]{1,32}")) throw new IllegalArgumentException("vehicle.cargo.accepts 는 a-z 0-9 _ (걸러 싣기의 이름)");
                cargo = cargo.withAccepts(accepts);
            }
        }
        TrainSpec train = null;
        if (v.isConfigurationSection("train")) {
            if (!driven) throw new IllegalArgumentException("vehicle.train: 끄는 탈것(pull)에는 트레일러를 달 수 없음");
            if (cargo != null) throw new IllegalArgumentException("vehicle.cargo: 트레일러가 있으면 짐칸은 트레일러마다 (train.trailers.cargo)");
            train = TrainSpec.parse(v, namespace, modelExists);
            cargo = train.cargo();
            if (water != null) throw new IllegalArgumentException("vehicle.train: 배(water)에는 트레일러를 달 수 없음");
        }
        // the whole vehicle's payload (a train: all its trailers together); over cargo.payload
        if (v.contains("payload")) {
            if (cargo == null) throw new IllegalArgumentException("vehicle.payload: 짐칸이 없는 탈것");
            cargo = cargo.withPayload(payload(v.getDouble("payload"), "vehicle.payload"));
        }
        double bodyScale = v.getDouble("body-scale", 1);
        if (bodyScale <= 0 || bodyScale > 4) throw new IllegalArgumentException("vehicle.body-scale 은 0 초과 4 이하");
        double step = v.getDouble("step-height", 1.0);
        if (step < 0 || step > 1.5) throw new IllegalArgumentException("vehicle.step-height 는 0 ~ 1.5");
        double lean = v.getDouble("lean", 0);
        if (lean < 0 || lean > 25) throw new IllegalArgumentException("vehicle.lean 은 0 ~ 25 (도)");
        List<Spinner> spinners = new ArrayList<>();
        for (Map<?, ?> m : v.getMapList("spinners")) {
            ConfigurationSection sp = section(m);
            double ratio = sp.getDouble("ratio", 1);
            if (ratio <= 0 || ratio > 4) throw new IllegalArgumentException("vehicle.spinners.ratio 는 0 초과 4 이하 (바퀴 한 바퀴에 몇 바퀴)");
            spinners.add(new Spinner(model(sp.getString("model"), "vehicle.spinners.model", namespace, modelExists),
                    vec(sp, "at", "vehicle.spinners.at"), ratio));
        }
        boolean overCap = v.getBoolean("over-cap");
        if (overCap && speed > OVER_CAP_MAX) throw new IllegalArgumentException("vehicle.over-cap 인 탈것의 speed 는 " + OVER_CAP_MAX + " 이하");
        Drift drift = null;
        if (v.isConfigurationSection("drift")) {
            ConfigurationSection d = v.getConfigurationSection("drift");
            drift = new Drift(d.getDouble("angle", 30), d.getDouble("min-speed", 5), d.getDouble("build", 90), d.getDouble("recover", 140),
                    d.getDouble("turn", 1.4), d.getDouble("drag", 1.5));
            if (drift.angle() <= 0 || drift.angle() > 60) throw new IllegalArgumentException("vehicle.drift.angle 은 0 초과 60 이하 (도)");
            if (drift.minSpeed() < 1) throw new IllegalArgumentException("vehicle.drift.min-speed 는 1 이상 (블록/초)");
            if (drift.build() <= 0 || drift.recover() <= 0) throw new IllegalArgumentException("vehicle.drift.build · recover 는 0보다 커야 함 (도/초)");
            if (drift.turn() < 1 || drift.turn() > 3) throw new IllegalArgumentException("vehicle.drift.turn 은 1 ~ 3 (방향 트는 빠르기의 배수)");
            if (drift.drag() < 0 || drift.drag() > 10) throw new IllegalArgumentException("vehicle.drift.drag 는 0 ~ 10 (블록/초²)");
        }
        int generation = v.getInt("generation", 0);
        if (generation < 0 || generation > 5) throw new IllegalArgumentException("vehicle.generation 은 0 ~ 5 (0 = 세대 없음)");
        Dress dress = dress(v, namespace, modelExists);
        // 특별 탈것 (vehicles_fun.yml): absent for every other vehicle
        FunSpec fun = v.isConfigurationSection("fun") ? FunSpec.parse(v.getConfigurationSection("fun"), namespace, modelExists) : null;
        if (fun != null) {
            if (!driven || train != null) throw new IllegalArgumentException("vehicle.fun: 끄는 탈것 · 트레일러 탈것에는 없음");
            if (fun.usesSpace() && horn != null) throw new IllegalArgumentException("vehicle.fun: 스페이스를 쓰는 탈것(hop · ollie · hover · toot)에는 경적(horn)이 없음");
            if (water != null && (fun.amphibious() != null || fun.airborne() || fun.buck() != null || fun.ollie() != null || fun.stand() != null
                    || fun.tip() != null || fun.crash() != null))
                throw new IllegalArgumentException("vehicle.fun: 배(water)는 toss · heel · toot · roll · trail 만");
            if (fun.stand() != null && seats.size() != 1) throw new IllegalArgumentException("vehicle.fun.stand: 서서 타는 탈것은 1인승");
            if (fun.amphibious() != null && fun.amphibious().landSpeed() > positive(v, "speed"))
                throw new IllegalArgumentException("vehicle.fun.amphibious.land-speed 는 speed (물 위 속도) 이하");
        }
        boolean work = v.getBoolean("work"), worldTravel = v.getBoolean("world-travel");
        Extras extras = lean == 0 && spinners.isEmpty() && !v.getBoolean("all-terrain") && !overCap && drift == null && dress == Dress.NONE && fun == null
                && !work && !worldTravel ? Extras.NONE
                : new Extras(lean, List.copyOf(spinners), v.getBoolean("all-terrain"), overCap, drift, dress, fun, false, work, worldTravel);
        return new VehicleSpec((float) bodyScale, speed, reverse,
                driven ? positive(v, "acceleration") : v.getDouble("acceleration", 3), driven ? positive(v, "brake") : v.getDouble("brake", 8),
                v.getDouble("coast", driven ? 2.0 : 8.0), driven ? positive(v, "turn-rate") : v.getDouble("turn-rate", 90),
                driven ? positive(v, "turn-speed") : v.getDouble("turn-speed", 1), step,
                size.get(0), size.get(1), size.get(2), v.getDouble("click-height", Math.min(1.2, size.get(2))),
                wheel, wheelRadius, List.copyOf(wheels), List.copyOf(seats), lights, horn, cargo, engine, pull, extras, train, water, generation);
    }

    private static Water water(ConfigurationSection w) {
        double draft = w.getDouble("draft", 0.375);
        if (draft < 0.05 || draft > 1) throw new IllegalArgumentException("vehicle.water.draft 는 0.05 ~ 1 (블록, 물 위에서 용골이 잠기는 깊이)");
        double nudge = w.getDouble("nudge-speed", 1.0);
        if (nudge < 0 || nudge > 3) throw new IllegalArgumentException("vehicle.water.nudge-speed 는 0 ~ 3 (블록/초)");
        double rock = w.getDouble("rock", 1.0);
        if (rock < 0 || rock > 3) throw new IllegalArgumentException("vehicle.water.rock 은 0 ~ 3 (0 = 흔들리지 않음)");
        Vec exhaust = w.contains("exhaust") ? vec(w, "exhaust", "vehicle.water.exhaust") : null;
        return new Water(draft, nudge, rock, exhaust);
    }

    /** What it does as a 특별 탈것 ({@link FunSpec}), or null for every other vehicle. */
    public FunSpec fun() {
        return extras.fun();
    }

    /** A working machine ({@code work: true}): never handed to a 직원 for a run. */
    public boolean work() {
        return extras.work();
    }

    /** Floats on water (a boat). */
    public boolean floats() {
        return water != null;
    }

    private static double payload(double d, String what) {
        if (!(d > 0) || d > 100_000) throw new IllegalArgumentException(what + " 는 0 초과 100000 이하 (적재 무게)");
        return d;
    }

    private static Pull pull(ConfigurationSection p) {
        double hitch = p.getDouble("hitch", 0);
        if (hitch < 0.5 || hitch > 4) throw new IllegalArgumentException("vehicle.pull.hitch 는 0.5 ~ 4 (블록, 가운데에서 끄는 사람까지)");
        double slow = p.getDouble("slowdown", 0.3);
        if (slow < 0 || slow > 0.9) throw new IllegalArgumentException("vehicle.pull.slowdown 은 0 ~ 0.9 (0.3 = 30% 느리게)");
        double release = p.getDouble("release-distance", 4);
        if (release < 1.5 || release > 16) throw new IllegalArgumentException("vehicle.pull.release-distance 는 1.5 ~ 16 (블록)");
        double tilt = p.getDouble("rest-tilt", 0);
        if (tilt < 0 || tilt > 45) throw new IllegalArgumentException("vehicle.pull.rest-tilt 는 0 ~ 45 (도)");
        Roll roll = null;
        if (p.isConfigurationSection("sound")) {
            ConfigurationSection r = p.getConfigurationSection("sound");
            float volume = (float) r.getDouble("volume", 0.15), pitch = (float) r.getDouble("pitch", 1);
            double every = r.getDouble("every", 1.5);
            if (volume <= 0 || volume > 1) throw new IllegalArgumentException("vehicle.pull.sound.volume 은 0 초과 1 이하");
            if (pitch < VehicleSounds.MIN_PITCH || pitch > VehicleSounds.MAX_PITCH) throw new IllegalArgumentException("vehicle.pull.sound.pitch 는 0.5 ~ 2");
            if (every < 0.5 || every > 8) throw new IllegalArgumentException("vehicle.pull.sound.every 는 0.5 ~ 8 (블록)");
            roll = new Roll(soundKey(r.getString("key"), "vehicle.pull.sound.key", true), volume, pitch, every);
        }
        return new Pull(hitch, slow, release, tilt, roll);
    }

    /** Pulled on foot (no seats, no driver). */
    public boolean pulled() {
        return pull != null;
    }

    /** The point the cart tips about: its axle (the wheels' middle, at their hub height). */
    public Vec axle() {
        double f = 0;
        for (Wheel w : wheels) f += w.at().forward();
        return new Vec(0, wheelRadius, wheels.isEmpty() ? 0 : f / wheels.size());
    }

    /** A sound event key ("ns:path" or a vanilla "path"), checked; null when absent and not required. */
    private static String soundKey(String key, String what, boolean required) {
        if (key == null || key.isBlank()) {
            if (required) throw new IllegalArgumentException(what + " 가 없음");
            return null;
        }
        String k = key.trim();
        if (NamespacedKey.fromString(k) == null) throw new IllegalArgumentException(what + ": 잘못된 소리 이름 " + k);
        return k;
    }

    private static double positive(ConfigurationSection v, String key) {
        if (!v.contains(key)) throw new IllegalArgumentException("vehicle." + key + " 가 없음");
        double d = v.getDouble(key);
        if (!(d > 0)) throw new IllegalArgumentException("vehicle." + key + " 는 0보다 커야 함");
        return d;
    }

    private static Channel channel(String name, String what) {
        if (name == null || name.isBlank()) return Channel.NONE;
        try {
            return Channel.valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(what + " 는 door · speed · brake · engine 중 하나");
        }
    }

    private static Dress dress(ConfigurationSection v, String namespace, Predicate<String> modelExists) {
        List<Mover> movers = new ArrayList<>();
        for (Map<?, ?> map : v.getMapList("movers")) {
            ConfigurationSection s = section(map);
            Channel when = channel(s.getString("when"), "vehicle.movers.when");
            Channel slideWhen = s.contains("slide-when") ? channel(s.getString("slide-when"), "vehicle.movers.slide-when") : when;
            Vec zero = new Vec(0, 0, 0);
            boolean turns = s.contains("turn");
            Vec slide = s.contains("slide") ? vec(s, "slide", "vehicle.movers.slide") : zero;
            if (!turns && !s.contains("slide")) throw new IllegalArgumentException("vehicle.movers: turn 이나 slide 가 있어야 함");
            Vec axis = turns ? vec(s, "axis", "vehicle.movers.axis") : new Vec(1, 0, 0);
            if (axis.right() == 0 && axis.up() == 0 && axis.forward() == 0) throw new IllegalArgumentException("vehicle.movers.axis 는 0 이 아니어야 함");
            double turn = s.getDouble("turn", 0);
            if (Math.abs(turn) > 180) throw new IllegalArgumentException("vehicle.movers.turn 은 -180 ~ 180 (도)");
            double from = s.getDouble("from", 0.6);
            if (from <= 0 || from > 1) throw new IllegalArgumentException("vehicle.movers.from 은 0 초과 1 이하 (최고 속도의 비율)");
            int ticks = s.getInt("ticks", 8);
            if (ticks < 1 || ticks > 100) throw new IllegalArgumentException("vehicle.movers.ticks 는 1 ~ 100");
            if (turns && when == Channel.NONE) throw new IllegalArgumentException("vehicle.movers.when 이 없음 (door · speed · brake · engine)");
            movers.add(new Mover(model(s.getString("model"), "vehicle.movers.model", namespace, modelExists),
                    turns ? vec(s, "hinge", "vehicle.movers.hinge") : zero, axis, turn, turns ? when : Channel.NONE, slide,
                    s.contains("slide") ? slideWhen : Channel.NONE, List.copyOf(s.getIntegerList("seats")), from, ticks));
        }
        List<Plate> plates = new ArrayList<>();
        for (Map<?, ?> map : v.getMapList("plates")) {
            ConfigurationSection s = section(map);
            double width = s.getDouble("width", 0.7), height = s.getDouble("height", 0.14);
            if (width < 0.2 || width > 3) throw new IllegalArgumentException("vehicle.plates.width 는 0.2 ~ 3 (블록)");
            if (height < 0.05 || height > 0.5) throw new IllegalArgumentException("vehicle.plates.height 는 0.05 ~ 0.5 (블록)");
            plates.add(new Plate(vec(s, "at", "vehicle.plates.at"), s.getBoolean("back"), width, height));
        }
        if (movers.size() > 8) throw new IllegalArgumentException("vehicle.movers 는 8개까지");
        if (plates.size() > 2) throw new IllegalArgumentException("vehicle.plates 는 2개까지");
        return movers.isEmpty() && plates.isEmpty() ? Dress.NONE : new Dress(List.copyOf(movers), List.copyOf(plates));
    }

    private static NamespacedKey model(String name, String what, String namespace, Predicate<String> modelExists) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException(what + " 모델이 없음");
        if (name.contains(":")) {
            NamespacedKey k = NamespacedKey.fromString(name);
            if (k == null) throw new IllegalArgumentException(what + ": 잘못된 모델 id " + name);
            return k;
        }
        if (!modelExists.test(name)) throw new IllegalArgumentException(what + ": models/" + name + ".bbmodel 이 없음");
        return new NamespacedKey(namespace, "model/" + name);
    }

    private static Vec vec(ConfigurationSection s, String key, String what) {
        List<Double> l = s.getDoubleList(key);
        if (l.size() != 3) throw new IllegalArgumentException(what + " 는 [오른쪽, 위, 앞] (블록)");
        return new Vec(l.get(0), l.get(1), l.get(2));
    }

    private static ConfigurationSection section(Map<?, ?> map) {
        return new YamlConfiguration().createSection("entry", map);
    }

    /** Every model the vehicle shows besides its body (light bar looks, load stages, spinning parts), for the render budget. */
    public List<NamespacedKey> partModels() {
        List<NamespacedKey> out = new ArrayList<>();
        for (Spinner sp : extras.spinners()) out.add(sp.model());
        for (Mover mv : extras.dress().movers()) out.add(mv.model());
        if (lights != null) {
            out.add(lights.dark());
            out.addAll(lights.flash());
        }
        if (fun() != null && fun().part() != null) out.add(fun().part().model());
        if (cargo != null) out.addAll(cargo.stages());
        if (train != null) out.addAll(train.models());
        return out;
    }

    /** A 5th-generation semi truck's trailer kinds ({@link SemiSpec}), or null. */
    public SemiSpec semi() {
        return train == null ? null : train.semi();
    }

    /**
     * A semi truck with this kind of trailer on (its bed that trailer's, its payload the head's: {@link TrainSpec#withKind});
     * anything else, or a kind it does not know, as it is.
     */
    public VehicleSpec withTrailer(String kind) {
        if (train == null || train.semi() == null) return this;
        TrainSpec t = train.withKind(kind);
        if (t == train) return this;
        Cargo c = t.cargo();
        if (c != null && cargo != null) c = c.withPayload(cargo.payload());
        return new VehicleSpec(bodyScale, speed, reverseSpeed, acceleration, brake, coast, turnRate, turnSpeed, stepHeight, length, width, height,
                clickHeight, wheelModel, wheelRadius, wheels, seats, lights, horn, c, engine, pull, extras, t, water, generation);
    }

    /** How many collision squares cover the length, and how wide each is (blocks). */
    public int squares() {
        return Math.max(1, (int) Math.ceil(length / (width * SQUARE) - 1e-9));
    }

    public double squareSize() {
        return width * SQUARE;
    }

    /** The forward offset of collision square i (0 = the rearmost). */
    public double squareOffset(int i) {
        int n = squares();
        if (n == 1) return 0;
        double reach = length / 2 - squareSize() / 2;
        return -reach + 2 * reach * i / (n - 1);
    }
}
