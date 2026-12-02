package dev.stsv.core.vehicle;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 굴착 차량: the shipped vehicle (its real collision box and step height, the real {@link VehiclePhysics}) follows the
 * stairs its drill leaves ({@link DrillRules#plan}), in solid rock: ten blocks up, level, ten blocks down, level, at all
 * four headings. It never gets stuck, and the driver's eyes are never inside a block.
 */
class DrillRampTest {

    private static final Path PACK = Path.of(System.getProperty("stsv.content")).resolve("stsv");

    static VehicleSpec rig() {
        ConfigurationSection s = YamlConfiguration.loadConfiguration(PACK.resolve("items/vehicles_drill.yml").toFile())
                .getConfigurationSection("drill_rig.vehicle");
        assertNotNull(s);
        return VehicleSpec.parse(s, "stsv", m -> true);
    }

    static VehicleToolSpec tools() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(PACK.resolve("vehicle_tools.yml").toFile());
        return VehicleToolSpec.parse(Objects.requireNonNull(y.getConfigurationSection("drill_rig")), "stsv", m -> true);
    }

    /** A seated player's eyes: about this far over their seat. */
    static final double EYE = 1.0;

    /** One drilling vehicle, ticked as VehicleDrill ticks it: the drill's layer, then the physics with forward held. */
    static final class Run {
        final VehicleSpec spec = rig();
        final VehicleToolSpec.Drill drill = tools().tool(1).drill();
        final DrillWorld world = new DrillWorld();
        final VehiclePhysics.State st;
        final DrillRules.Heading heading;
        final double half = spec.squareOffset(spec.squares() - 1) + spec.squareSize() / 2;
        double progress, cap = Double.MAX_VALUE;
        DrillRules.Stop stopped = DrillRules.Stop.NONE;

        Run(DrillRules.Heading heading) {
            this.heading = heading;
            world.room(-2, 64, -2, 2, 66, 2);   // a little room to start in
            st = new VehiclePhysics.State(0.5, 64, 0.5, heading.yaw());
            st.onGround = true;
        }

        void tick(DrillRules.Slope slope) {
            DrillRules.Plan plan = DrillRules.plan(st.x, st.y, st.z, heading, slope, half, drill.width(), drill.height(),
                    DrillRules.ahead(half, drill.reach()), world);
            boolean engaged = plan != null && !plan.empty();
            stopped = engaged ? DrillRules.check(plan, world) : DrillRules.Stop.NONE;
            if (engaged && stopped == DrillRules.Stop.NONE) {
                progress += 1;
                double one = DrillRules.blockTicks(drill.layerTicks(), drill.width(), drill.height(), 1.5);
                DrillRules.Work work = DrillRules.work(plan, world);
                boolean waiting = false;
                for (int[] b : work.first()) {
                    if (progress < one) {
                        waiting = true;
                        break;
                    }
                    progress -= one;
                    world.mine(b);
                }
                if (!waiting && progress >= one * work.last().size()) {
                    progress -= one * work.last().size();
                    work.last().forEach(world::mine);
                }
            }
            VehiclePhysics.step(st, new DriveInput(true, false, false, false, false, false), spec, world, Math.min(4, cap));
            cap = engaged ? drill.pace() : Double.MAX_VALUE;
            // the driver's eyes are in the open
            double[] eye = VehiclePhysics.world(st.x, st.y, st.z, st.yaw, spec.seats().getFirst());
            assertFalse(world.floor((int) Math.floor(eye[0]), (int) Math.floor(eye[1] + EYE), (int) Math.floor(eye[2])),
                    heading + " " + slope + ": eyes in rock at " + st.x + " " + st.y + " " + st.z);
            assertFalse(VehiclePhysics.collides(st.x, st.y, st.z, st.yaw, spec, world), "inside a block");
        }

        double along() {
            return (heading.alongX() ? st.x : st.z) * heading.sign();
        }

        /** Drills on this slope until it has gone `blocks` further; fails when it stops getting anywhere. */
        void go(DrillRules.Slope slope, double blocks) {
            double from = along(), last = from;
            int still = 0;
            for (int t = 0; along() < from + blocks; t++) {
                tick(slope);
                still = along() > last + 1e-4 ? 0 : still + 1;
                last = along();
                assertTrue(still < 200, heading + " " + slope + ": stuck at " + st.x + " " + st.y + " " + st.z + " after " + t + " ticks (" + stopped + ")");
                assertTrue(t < 20 * 120, "too slow");
            }
        }
    }

    @Test
    void theRigFollowsItsOwnStairsUpAndDownAtEveryHeading() {
        for (DrillRules.Heading h : DrillRules.Heading.values()) {
            Run r = new Run(h);
            r.go(DrillRules.Slope.LEVEL, 4);
            assertEquals(64, r.st.y, 1e-6, "level: the floor stays");
            r.go(DrillRules.Slope.UP, 10);
            assertTrue(r.st.y >= 64 + 8 && r.st.y <= 64 + 11, h + ": ten forward, about ten up, not " + (r.st.y - 64));
            double top = r.st.y;
            r.go(DrillRules.Slope.LEVEL, 5);
            assertTrue(r.st.y >= top && r.st.y <= top + 3, h + ": level after the climb (the steps already cut ahead are still climbed)");
            double before = r.st.y;
            r.go(DrillRules.Slope.DOWN, 10);
            assertTrue(r.st.y <= before - 6 && r.st.y >= before - 11, h + ": about ten down, not " + (before - r.st.y));
            r.go(DrillRules.Slope.LEVEL, 6);
            r.go(DrillRules.Slope.UP, 3);
            r.go(DrillRules.Slope.DOWN, 3);   // straight from a climb into a descent
            assertTrue(r.st.onGround || r.st.air < 10, "it stands");
        }
    }

    @Test
    void levelItMinesNineBlocksALayerAndKeepsItsPace() {
        Run r = new Run(DrillRules.Heading.SOUTH);
        r.go(DrillRules.Slope.LEVEL, 3);
        int mined = r.world.mined;
        double z = r.st.z;
        int ticks = 0;
        while (r.st.z < z + 10) {
            r.tick(DrillRules.Slope.LEVEL);
            ticks++;
        }
        assertEquals(9.0, (r.world.mined - mined) / 10.0, 1.0, "a 3x3 face a layer");
        assertEquals(10 * r.drill.layerTicks(), ticks, 20, "a layer every layer-ticks");
    }

    @Test
    void theShippedRigIsSmallEnoughForStairs() {
        VehicleSpec s = rig();
        assertEquals(1, s.squares(), "one square: it turns in its tunnel without catching");
        assertTrue(s.squareSize() < 2.0, "under two blocks: it stands across three layers at most");
        assertTrue(s.height() <= 1.0);
        assertEquals(1.0, s.stepHeight());
        assertTrue(Files.exists(PACK.resolve("models/drill_rig.bbmodel")) && Files.exists(PACK.resolve("models/drill_rig_cone.bbmodel")),
                "the art: content/stsv/models/drill_rig.bbmodel, drill_rig_cone.bbmodel");
    }
}
