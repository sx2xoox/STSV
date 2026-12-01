package dev.stsv.core.vehicle;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/**
 * How a shown 5th-generation semi truck looks beyond its body and trailer (SemiSpec; docs/plans/5세대_최종안.md 4.0.1): the cab
 * as a part of its own swaying on the chassis, the trailer's body swaying over its wheels, a tank's liquid, a vault
 * trailer's beacons turning, a refrigerated wing body opening its sides while it unloads, a cold box's puffs, a tarp's
 * flutter, and the air brake's hiss when it stops from speed. Only what is drawn moves ({@link SemiSway}); the cab, never
 * the seats, so the driver's view is never shaken. Drawn only while a player is near (the vehicle's feel watches for
 * them). Main thread only.
 */
final class SemiView {

    final SemiSway sway = new SemiSway();
    ItemDisplay cab;
    /** whether the cab was drawn off its rest last time (it is drawn at rest once more when it settles) */
    private boolean posed;
    /** ticks left with the wings open (unloading at a dock), and their opening as drawn (0 .. 1) */
    int wingTicks;
    private double wings;
    /** where the head was last tick (its rise: a step) */
    private double lastY = Double.NaN;
    private long flapPhase;

    /** Degrees a beacon turns a tick while the engine runs; how fast the wings open (share a tick). */
    static final double BEACON_STEP = 18, WING_STEP = 0.04;

    /** The cab part (when the semi has one), drawn like the body in the head's paint. */
    static void spawn(VehicleModule m, LiveVehicle v) {
        SemiSpec semi = v.spec.semi();
        if (semi == null) return;
        if (v.semi == null) v.semi = new SemiView();
        SemiView s = v.semi;
        s.posed = false;
        if (semi.cab() != null) s.cab = m.display(v, VehicleModule.model(m.tuner.part(v, semi.cab())), s.cabPose(v, semi));
    }

    static void remove(LiveVehicle v) {
        if (v.semi == null) return;
        if (v.semi.cab != null) v.semi.cab.remove();
        v.semi.cab = null;
        v.semi.sway.reset();
        v.semi.lastY = Double.NaN;
    }

    static void entities(LiveVehicle v, List<Entity> out) {
        if (v.semi != null && v.semi.cab != null) out.add(v.semi.cab);
    }

    static boolean broken(LiveVehicle v) {
        return v.semi != null && v.semi.cab != null && !v.semi.cab.isValid();
    }

    static void teleport(LiveVehicle v, Location at) {
        if (v.semi != null && v.semi.cab != null) v.semi.cab.teleport(at);
    }

    /**
     * The cab's transformation: the body's (on the chassis springs, VehicleFeelView) turned about the back of the cab's floor
     * by its own pitch and roll, and lifted by its bob. The cab is drawn in the body's coordinates at the body's size.
     */
    private Transformation cabPose(LiveVehicle v, SemiSpec semi) {
        Transformation b = VehicleModule.body(v, v.tiltShown);
        if (sway.cabPitch() == 0 && sway.cabRoll() == 0 && sway.cabBob() == 0) return b;
        Quaternionf q = new Quaternionf().rotateX((float) Math.toRadians(sway.cabPitch())).rotateZ((float) -Math.toRadians(sway.cabRoll()));
        VehicleSpec.Vec p = semi.cabPivot();
        Vector3f pl = new Vector3f((float) -p.right(), (float) p.up(), (float) p.forward());
        Vector3f off = new Vector3f(pl).sub(new Vector3f(pl).rotate(q)).add(0, (float) sway.cabBob(), 0).rotate(b.getLeftRotation());
        return new Transformation(new Vector3f(b.getTranslation()).add(off), new Quaternionf(b.getLeftRotation()).mul(q), b.getScale(),
                b.getRightRotation());
    }

    /**
     * Every tick after the vehicle's own: the springs driven by what the head did this tick, the cab and the trailer drawn on
     * them (every other tick, gliding), the parts moved, the air brake heard.
     *
     * @param turned degrees the head turned this tick (+ = right)
     */
    static void tick(VehicleModule m, LiveVehicle v, float turned, boolean engine, long ticks) {
        SemiSpec semi = v.spec.semi();
        if (semi == null || v.semi == null) return;
        SemiView s = v.semi;
        double dy = Double.isNaN(s.lastY) || !v.st.onGround ? 0 : v.st.y - s.lastY;
        s.lastY = v.st.y;
        boolean watched = v.feel.watched;
        double load = Math.clamp(v.feel.share, 0, 1);
        TrainView t = v.train;
        boolean tank = t != null && t.hasRig(SemiSpec.Role.TANK);
        if (watched) {
            if (s.sway.drive(v.st.speed, turned, dy, load, tank, semi.cabSway(), semi.trailerSway()))
                v.world.playSound(m.at(v), Sound.ENTITY_GENERIC_EXTINGUISH_FIRE, SoundCategory.NEUTRAL, 0.55f, 1.7f);   // 칙
        } else if (!s.sway.settled()) {
            s.sway.reset();
        }
        boolean swinging = s.sway.step(load);
        if (t != null) {
            t.swayPitch = s.sway.bodyPitch();
            t.swayRoll = s.sway.bodyRoll();
        }
        if (Math.floorMod(ticks + v.id, 2) == 0 && watched) {
            if (s.cab != null && (swinging || s.posed || v.feel.posed)) {
                s.cab.setInterpolationDelay(0);
                s.cab.setInterpolationDuration(2);
                s.cab.setTransformation(s.cabPose(v, semi));
                s.posed = swinging || v.feel.posed;
            }
            if (t != null) {
                boolean parts = false;
                // a vault trailer's beacons turn while the engine runs
                if (engine && t.hasRig(SemiSpec.Role.BEACON)) {
                    t.beaconTurn = (t.beaconTurn + BEACON_STEP * 2) % 360;
                    parts = true;
                }
                // a wing body opens while it unloads, and shuts again
                double want = s.wingTicks > 0 ? 1 : 0;
                if (t.hasRig(SemiSpec.Role.WING) && s.wings != want) {
                    s.wings = want > s.wings ? Math.min(want, s.wings + WING_STEP * 2) : Math.max(want, s.wings - WING_STEP * 2);
                    t.wingOpen = ease(s.wings);
                    parts = true;
                }
                if (tank && t.tankRock != s.sway.slosh()) {
                    t.tankRock = s.sway.slosh();
                    parts = true;
                }
                // a tarp flutters with the speed
                if (t.hasRig(SemiSpec.Role.TARP) && (Math.abs(v.st.speed) > 3 || t.tarpFlap != 0)) {
                    s.flapPhase++;
                    double f = Math.abs(v.st.speed) > 3 ? Math.min(1.2, Math.abs(v.st.speed) / 8) * Math.sin(s.flapPhase * 1.3) : 0;
                    t.tarpFlap = f;
                    parts = true;
                }
                t.swayed(m.settingsNow());
                if (parts) t.rigMoved(m.settingsNow(), 2);
            }
        }
        if (s.wingTicks > 0) s.wingTicks--;
        // a cold box's cooler puffs now and then while the engine runs
        if (engine && watched && t != null && Math.floorMod(ticks + v.id, 30) == 0) {
            for (SemiSpec.Part p : semi.current().parts()) {
                if (p.role() != SemiSpec.Role.STEAM || t.units.isEmpty()) continue;
                VehiclePhysics.State u = t.units.getFirst();
                TrainSpec.Trailer tr = v.spec.train().trailers().getFirst();
                double[] c = VehiclePhysics.world(u.x, u.y, u.z, u.yaw, new VehicleSpec.Vec(p.at().right(), p.at().up(), p.at().forward() + tr.origin()));
                v.world.spawnParticle(Particle.CLOUD, c[0], c[1], c[2], 2, 0.15, 0.1, 0.15, 0.01);
            }
        }
    }

    private static double ease(double x) {
        return x * x * (3 - 2 * x);
    }

    /** The wings open for this many ticks (a dock unloading it); a trailer without wings: nothing. */
    static boolean openWings(LiveVehicle v, int ticks) {
        if (v.semi == null || v.train == null || !v.train.hasRig(SemiSpec.Role.WING)) return false;
        v.semi.wingTicks = Math.max(v.semi.wingTicks, ticks);
        v.world.playSound(new Location(v.world, v.st.x, v.st.y, v.st.z), Sound.BLOCK_PISTON_EXTEND, SoundCategory.NEUTRAL, 0.5f, 0.7f);
        return true;
    }

    /** The cab's model in the head's paint (the stock one when that paint has no cab drawn). */
    static NamespacedKey cabModel(VehicleModule m, LiveVehicle v) {
        SemiSpec semi = v.spec.semi();
        return semi == null || semi.cab() == null ? null : m.tuner.part(v, semi.cab());
    }
}
