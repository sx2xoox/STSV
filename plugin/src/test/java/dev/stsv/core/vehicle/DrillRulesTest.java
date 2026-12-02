package dev.stsv.core.vehicle;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static dev.stsv.core.vehicle.DrillRules.Cell;
import static dev.stsv.core.vehicle.DrillRules.Heading;
import static dev.stsv.core.vehicle.DrillRules.Slope;
import static dev.stsv.core.vehicle.DrillRules.Stop;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 굴착 차량 rules ({@link DrillRules}): heading and slope, the face, what stops the drill, an accessory's chain, the hold and the 부품. */
class DrillRulesTest {

    /** Things in a hold: a kind and how many (64 to a stack). */
    record S(String kind, int n) {}

    static final ToolRules.Stacks<S> STACKS = new ToolRules.Stacks<>() {
        @Override
        public boolean similar(S a, S b) {
            return a.kind().equals(b.kind());
        }

        @Override
        public int amount(S t) {
            return t.n();
        }

        @Override
        public int max(S t) {
            return 64;
        }

        @Override
        public S withAmount(S t, int n) {
            return new S(t.kind(), n);
        }
    };

    private static Set<String> cells(List<int[]> face) {
        Set<String> out = new HashSet<>();
        for (int[] b : face) out.add(b[0] + "," + b[1] + "," + b[2]);
        return out;
    }

    // ------------------------------------------------------------------------------------------
    // Which way
    // ------------------------------------------------------------------------------------------

    @Test
    void theHeadingSnapsToACompassPointAndHolds() {
        assertEquals(Heading.SOUTH, Heading.of(0));
        assertEquals(Heading.WEST, Heading.of(90));
        assertEquals(Heading.NORTH, Heading.of(180));
        assertEquals(Heading.EAST, Heading.of(270));
        assertEquals(Heading.SOUTH, Heading.of(359));
        assertEquals(Heading.EAST, Heading.of(-80));
        for (Heading h : Heading.values()) {   // the same way the physics drives
            double[] f = VehiclePhysics.forward(h.yaw());
            assertEquals(h.dx, Math.round(f[0]));
            assertEquals(h.dz, Math.round(f[1]));
        }
        // past the diagonal it still holds for a few degrees, then turns; coming back likewise
        assertEquals(Heading.SOUTH, DrillRules.heading(Heading.SOUTH, 50));
        assertEquals(Heading.WEST, DrillRules.heading(Heading.SOUTH, 56));
        assertEquals(Heading.WEST, DrillRules.heading(Heading.WEST, 40));
        assertEquals(Heading.SOUTH, DrillRules.heading(Heading.WEST, 34));
        assertEquals(Heading.SOUTH, DrillRules.heading(Heading.SOUTH, 310), "across 0 degrees");
        assertEquals(Heading.WEST, DrillRules.heading(null, 60));
    }

    @Test
    void lookingUpOrDownMakesARampWithoutFlicker() {
        assertEquals(Slope.LEVEL, DrillRules.slope(Slope.LEVEL, 0));
        assertEquals(Slope.LEVEL, DrillRules.slope(Slope.LEVEL, -19), "pitch below zero is looking up");
        assertEquals(Slope.UP, DrillRules.slope(Slope.LEVEL, -21));
        assertEquals(Slope.UP, DrillRules.slope(Slope.UP, -13), "stays a ramp until the look is well back");
        assertEquals(Slope.LEVEL, DrillRules.slope(Slope.UP, -11));
        assertEquals(Slope.DOWN, DrillRules.slope(Slope.LEVEL, 21));
        assertEquals(Slope.DOWN, DrillRules.slope(Slope.DOWN, 13));
        assertEquals(Slope.LEVEL, DrillRules.slope(Slope.DOWN, 11));
        assertEquals(Slope.DOWN, DrillRules.slope(Slope.UP, 40), "straight from up to down");
        assertEquals(Slope.UP, DrillRules.slope(Slope.DOWN, -90));
        assertEquals(Slope.LEVEL, DrillRules.slope(null, 5));
        // a look held at the edge does not flicker
        Slope s = Slope.LEVEL;
        int changes = 0;
        for (int i = 0; i < 100; i++) {
            Slope n = DrillRules.slope(s, i % 2 == 0 ? -20.5f : -19.5f);
            if (n != s) changes++;
            s = n;
        }
        assertEquals(1, changes);
    }

    // ------------------------------------------------------------------------------------------
    // The face
    // ------------------------------------------------------------------------------------------

    @Test
    void theFirstLayerIsTheOneWhollyAheadOfTheFront() {
        // facing +z with its front at z = 10.0 (touching a wall): the wall's layer; a little into a layer: the next
        assertEquals(10, DrillRules.firstLayer(0.5, 9.0, Heading.SOUTH, 1.0));
        assertEquals(11, DrillRules.firstLayer(0.5, 9.3, Heading.SOUTH, 1.0));
        assertEquals(10, DrillRules.firstLayer(0.5, 9.02, Heading.SOUTH, 1.0), "a hair in still counts as before it");
        // facing -z with its front at z = 5.0: the block below 5 is layer 4
        assertEquals(4, DrillRules.firstLayer(0.5, 6.0, Heading.NORTH, 1.0));
        assertEquals(3, DrillRules.firstLayer(0.5, 5.7, Heading.NORTH, 1.0));
        assertEquals(10, DrillRules.firstLayer(9.0, 0.5, Heading.EAST, 1.0));
        assertEquals(4, DrillRules.firstLayer(6.0, 0.5, Heading.WEST, 1.0));
        assertEquals(-3, DrillRules.lateral(-2.5, 7, Heading.SOUTH));
        assertEquals(7, DrillRules.lateral(-2.5, 7.9, Heading.EAST));
    }

    @Test
    void theLevelFaceIsThreeByThreeAtEveryHeading() {
        // SOUTH: layer z = 10, across x = 4, floor 64
        assertEquals(Set.of("3,64,10", "4,64,10", "5,64,10", "3,65,10", "4,65,10", "5,65,10", "3,66,10", "4,66,10", "5,66,10"),
                cells(DrillRules.face(Heading.SOUTH, 10, 4, 64, 64, Slope.LEVEL, 3, 3)));
        assertEquals(Set.of("3,64,-2", "4,64,-2", "5,64,-2", "3,65,-2", "4,65,-2", "5,65,-2", "3,66,-2", "4,66,-2", "5,66,-2"),
                cells(DrillRules.face(Heading.NORTH, -2, 4, 64, 64, Slope.LEVEL, 3, 3)));
        assertEquals(Set.of("10,64,3", "10,64,4", "10,64,5", "10,65,3", "10,65,4", "10,65,5", "10,66,3", "10,66,4", "10,66,5"),
                cells(DrillRules.face(Heading.EAST, 10, 4, 64, 64, Slope.LEVEL, 3, 3)));
        assertEquals(Set.of("-7,64,3", "-7,64,4", "-7,64,5", "-7,65,3", "-7,65,4", "-7,65,5", "-7,66,3", "-7,66,4", "-7,66,5"),
                cells(DrillRules.face(Heading.WEST, -7, 4, 64, 64, Slope.LEVEL, 3, 3)));
        assertEquals(9, DrillRules.face(Heading.SOUTH, 10, 4, 64, Slope.LEVEL, 3, 3).size());
        assertEquals(10, DrillRules.face(Heading.SOUTH, 10, 4, 64, Slope.LEVEL, 5, 2).size(), "other shapes");
    }

    @Test
    void aRampsFaceIsShiftedAndLeavesTheStepAndRoomOverTheLowerSteps() {
        for (Heading h : Heading.values()) {
            // up: one higher (the block at the old floor stays: the step), and the row over the layer before it too
            List<int[]> up = DrillRules.face(h, 10, 0, 64, 64, Slope.UP, 3, 3);
            int[] mid = DrillRules.column(h, 10, 0), before = DrillRules.column(h, 10 - h.sign(), 0);
            Set<String> c = cells(up);
            assertFalse(c.contains(mid[0] + ",64," + mid[1]), h + ": the step stays");
            for (int y = 65; y <= 67; y++) assertTrue(c.contains(mid[0] + "," + y + "," + mid[1]), h + " " + y);
            assertTrue(c.contains(before[0] + ",67," + before[1]), h + ": room over the layer before it");
            assertEquals(12, up.size(), h.toString());
            // down: one lower, and up to three over the floor it comes from
            List<int[]> down = DrillRules.face(h, 10, 0, 64, 64, Slope.DOWN, 3, 3);
            c = cells(down);
            for (int y = 63; y <= 66; y++) assertTrue(c.contains(mid[0] + "," + y + "," + mid[1]), h + " " + y);
            assertFalse(c.contains(mid[0] + ",62," + mid[1]), h + ": its new floor stays");
            assertEquals(12, down.size(), h.toString());
            // further down a ramp (the floor two layers back one higher still): five high, and a row more over the layer before
            assertEquals(15 + 3, DrillRules.face(h, 10, 0, 64, 65, Slope.DOWN, 3, 3).size(), h.toString());
            // level again after a descent: still room for a vehicle lying on the higher step behind
            assertEquals(12 + 3, DrillRules.face(h, 10, 0, 64, 65, Slope.LEVEL, 3, 3).size(), h.toString());
        }
    }

    @Test
    void theDrillWorksTheNearestLayerWithRockInIt() {
        DrillWorld w = new DrillWorld().room(-1, 64, 0, 1, 66, 9);   // a tunnel along +z up to z = 9
        // the vehicle's front at z = 8.5: the wall at z = 10 is the first layer wholly ahead with rock
        DrillRules.Plan p = DrillRules.plan(0.5, 64, 7.5, Heading.SOUTH, Slope.LEVEL, 1.0, 3, 3, 3, w);
        assertNotNull(p);
        assertEquals(10, p.layer());
        assertEquals(64, p.floor());
        assertFalse(p.empty());
        assertEquals(9, p.face().size());
        // open country: the nearest layer, marked empty (shown only)
        DrillWorld open = new DrillWorld().room(-3, 64, -3, 3, 70, 30);
        p = DrillRules.plan(0.5, 64, 7.5, Heading.SOUTH, Slope.LEVEL, 1.0, 3, 3, 3, open);
        assertTrue(p.empty());
        assertEquals(9, p.layer());
        // over a hole: nothing
        DrillWorld hole = new DrillWorld().room(-3, 40, -3, 3, 70, 30);
        assertNull(DrillRules.plan(0.5, 64, 7.5, Heading.SOUTH, Slope.LEVEL, 1.0, 3, 3, 3, hole));
        // stairs go on from the last step cut, whether or not the vehicle has climbed it
        DrillWorld stairs = new DrillWorld().room(-1, 64, 0, 1, 66, 9).room(-1, 65, 10, 1, 67, 10);   // z = 10 opened one up
        p = DrillRules.plan(0.5, 64, 8.5, Heading.SOUTH, Slope.UP, 1.0, 3, 3, 3, stairs);
        assertEquals(10, p.layer(), "the row over the layer before it is still to do");
        stairs.set(-1, 67, 9, Cell.AIR).set(0, 67, 9, Cell.AIR).set(1, 67, 9, Cell.AIR);
        p = DrillRules.plan(0.5, 64, 8.5, Heading.SOUTH, Slope.UP, 1.0, 3, 3, 3, stairs);
        assertEquals(11, p.layer());
        assertEquals(65, p.floor());
        assertEquals(66, p.floorAfter());
        assertEquals(3, DrillRules.ahead(0.99, 3.9), "as far as the cone reaches");
        assertEquals(2, DrillRules.ahead(0.99, 0));
    }

    @Test
    void theMiddleColumnGoesLastAndWhole() {
        DrillWorld w = new DrillWorld().room(-1, 64, 0, 1, 66, 9);
        DrillRules.Plan p = DrillRules.plan(0.5, 64, 8.0, Heading.SOUTH, Slope.LEVEL, 1.0, 3, 3, 2, w);
        DrillRules.Work work = DrillRules.work(p, w);
        assertEquals(6, work.first().size());
        assertEquals(3, work.last().size());
        for (int[] b : work.last()) assertArrayEquals(new int[]{0, 10}, new int[]{b[0], b[2]});
        work.first().forEach(w::mine);
        work = DrillRules.work(p, w);
        assertTrue(work.first().isEmpty());
        assertFalse(work.done());
        work.last().forEach(w::mine);
        assertTrue(DrillRules.work(p, w).done());
    }

    // ------------------------------------------------------------------------------------------
    // What stops it
    // ------------------------------------------------------------------------------------------

    private static DrillRules.Plan ahead(DrillWorld w, Slope slope) {
        return DrillRules.plan(0.5, 64, 8.0, Heading.SOUTH, slope, 1.0, 3, 3, 2, w);
    }

    @Test
    void itStopsBeforeLavaWaterFixedBlocksAndCliffs() {
        DrillWorld w = new DrillWorld().room(-1, 64, 0, 1, 66, 9);
        assertEquals(Stop.NONE, DrillRules.check(ahead(w, Slope.LEVEL), w));
        // lava in the face, behind it, above it, beside it
        assertEquals(Stop.LAVA, DrillRules.check(ahead(w, Slope.LEVEL), new DrillWorld().room(-1, 64, 0, 1, 66, 9).set(1, 65, 10, Cell.LAVA)));
        assertEquals(Stop.LAVA, DrillRules.check(ahead(w, Slope.LEVEL), new DrillWorld().room(-1, 64, 0, 1, 66, 9).set(0, 65, 11, Cell.LAVA)));
        assertEquals(Stop.LAVA, DrillRules.check(ahead(w, Slope.LEVEL), new DrillWorld().room(-1, 64, 0, 1, 66, 9).set(0, 67, 10, Cell.LAVA)));
        assertEquals(Stop.LAVA, DrillRules.check(ahead(w, Slope.LEVEL), new DrillWorld().room(-1, 64, 0, 1, 66, 9).set(2, 64, 10, Cell.LAVA)));
        assertEquals(Stop.NONE, DrillRules.check(ahead(w, Slope.LEVEL), new DrillWorld().room(-1, 64, 0, 1, 66, 9).set(0, 65, 12, Cell.LAVA)),
                "two behind: not yet");
        assertEquals(Stop.WATER, DrillRules.check(ahead(w, Slope.LEVEL), new DrillWorld().room(-1, 64, 0, 1, 66, 9).set(0, 66, 11, Cell.WATER)));
        DrillWorld both = new DrillWorld().room(-1, 64, 0, 1, 66, 9).set(-1, 64, 10, Cell.WATER).set(1, 66, 11, Cell.LAVA);
        assertEquals(Stop.LAVA, DrillRules.check(ahead(w, Slope.LEVEL), both), "lava first");
        // a ramp looks where the ramp goes (up from a level tunnel: first the roof of what is already open)
        DrillWorld above = new DrillWorld().room(-1, 64, 0, 1, 66, 9).set(0, 68, 9, Cell.LAVA);
        assertEquals(Stop.NONE, DrillRules.check(ahead(above, Slope.LEVEL), above));
        assertEquals(Stop.LAVA, DrillRules.check(ahead(above, Slope.UP), above));
        // bedrock, a chest
        DrillWorld chest = new DrillWorld().room(-1, 64, 0, 1, 66, 9).set(1, 64, 10, Cell.FIXED);
        assertEquals(Stop.FIXED, DrillRules.check(ahead(chest, Slope.LEVEL), chest));
        assertEquals(Stop.NONE, DrillRules.check(ahead(chest, Slope.UP), chest), "left under the ramp");
        DrillWorld unloaded = new DrillWorld().room(-1, 64, 0, 1, 66, 9).set(0, 65, 10, Cell.UNLOADED);
        assertEquals(Stop.UNLOADED, DrillRules.check(ahead(unloaded, Slope.LEVEL), unloaded));
        // a drop: three blocks is fine, four under most of it is a cliff, one deep crack is not
        DrillWorld drop3 = new DrillWorld().room(-1, 64, 0, 1, 66, 9).room(-1, 61, 10, 1, 63, 10);
        assertEquals(Stop.NONE, DrillRules.check(ahead(drop3, Slope.LEVEL), drop3));
        DrillWorld drop4 = new DrillWorld().room(-1, 64, 0, 1, 66, 9).room(-1, 60, 10, 1, 63, 10);
        assertEquals(Stop.CLIFF, DrillRules.check(ahead(drop4, Slope.LEVEL), drop4));
        DrillWorld crack = new DrillWorld().room(-1, 64, 0, 1, 66, 9).room(1, 40, 10, 1, 63, 10);
        assertEquals(Stop.NONE, DrillRules.check(ahead(crack, Slope.LEVEL), crack));
        DrillWorld cave = new DrillWorld().room(-1, 64, 0, 1, 66, 9).room(-1, 59, 9, 1, 62, 9);   // a cave under where a ramp down would start
        assertEquals(Stop.NONE, DrillRules.check(ahead(cave, Slope.LEVEL), cave), "going level, its roof is left as floor");
        assertEquals(Stop.CLIFF, DrillRules.check(ahead(cave, Slope.DOWN), cave));
    }

    // ------------------------------------------------------------------------------------------
    // An accessory's chain at the wheel
    // ------------------------------------------------------------------------------------------

    @Test
    void aChainedBlockIsBrokenThroughTheDrillOrLeft() {
        assertEquals(DrillRules.Chain.BREAK, DrillRules.chain(Cell.SOLID, false, true, true));
        assertEquals(DrillRules.Chain.LEAVE, DrillRules.chain(Cell.SOLID, false, true, false), "a full hold ends the chain: nothing on the ground");
        assertEquals(DrillRules.Chain.LEAVE, DrillRules.chain(Cell.SOLID, false, false, true), "protected ground, as for the drill's face");
        assertEquals(DrillRules.Chain.LEAVE, DrillRules.chain(Cell.SOLID, true, true, true), "lava or water against it");
        for (Cell c : List.of(Cell.AIR, Cell.FIXED, Cell.WATER, Cell.LAVA, Cell.UNLOADED)) {
            assertEquals(DrillRules.Chain.LEAVE, DrillRules.chain(c, false, true, true), c.toString());
        }
        // against lava or water: any of the six faces, not a corner
        DrillWorld w = new DrillWorld().set(5, 64, 6, Cell.LAVA).set(9, 65, 9, Cell.WATER).set(1, 65, 1, Cell.LAVA);
        assertTrue(DrillRules.wet(w, 5, 64, 5));
        assertTrue(DrillRules.wet(w, 9, 64, 9));
        assertFalse(DrillRules.wet(w, 0, 64, 0), "only a corner touches");
        assertFalse(DrillRules.wet(w, 20, 64, 20));
    }

    // ------------------------------------------------------------------------------------------
    // Pace
    // ------------------------------------------------------------------------------------------

    @Test
    void harderBlocksTakeLonger() {
        assertEquals(1, DrillRules.cost(1.5), "stone");
        assertEquals(1, DrillRules.cost(0.5), "dirt");
        assertEquals(1.5, DrillRules.cost(3.0), "deepslate, ores");
        assertEquals(4, DrillRules.cost(50), "obsidian");
        assertEquals(12.0 / 9, DrillRules.blockTicks(12, 3, 3, 1.5), 1e-9);
        assertEquals(12.0, 9 * DrillRules.blockTicks(12, 3, 3, 1.5), 1e-9, "a layer of stone: layer-ticks");
        assertEquals(48.0, 9 * DrillRules.blockTicks(12, 3, 3, 50), 1e-9);
        assertEquals(63, DrillRules.fill(34, 54, 10, 200), "by slots");
        assertEquals(90, DrillRules.fill(2, 54, 180, 200), "or by weight");
        assertEquals(0, DrillRules.fill(0, 54, 0, 200));
    }

    // ------------------------------------------------------------------------------------------
    // The hold and the 부품
    // ------------------------------------------------------------------------------------------

    @Test
    void aFullHoldStopsTheDrill() {
        S[] bed = new S[3];
        bed[0] = new S("cobblestone", 64);
        bed[1] = new S("cobblestone", 60);
        bed[2] = new S("coal", 64);
        assertTrue(DrillRules.fits(bed, List.of(new S("cobblestone", 4)), s -> 1.0 / 64, 0, 200, STACKS));
        assertFalse(DrillRules.fits(bed, List.of(new S("cobblestone", 5)), s -> 1.0 / 64, 0, 200, STACKS), "no slot for the fifth");
        assertFalse(DrillRules.fits(bed, List.of(new S("raw_iron", 1)), s -> 1.0 / 64, 0, 200, STACKS));
        assertFalse(DrillRules.fits(bed, List.of(new S("cobblestone", 3), new S("cobblestone", 2)), s -> 1.0 / 64, 0, 200, STACKS), "together");
        assertTrue(DrillRules.fits(bed, List.of(), s -> 1.0, 0, 0, STACKS), "nothing dropped: always");
        assertEquals(60, bed[1].n(), "asking changes nothing");
        // the payload too
        S[] empty = new S[54];
        assertTrue(DrillRules.fits(empty, List.of(new S("ore", 4)), s -> 1.0, 196, 200, STACKS));
        assertFalse(DrillRules.fits(empty, List.of(new S("ore", 5)), s -> 1.0, 196, 200, STACKS));
        assertFalse(DrillRules.fits(null, List.of(new S("ore", 1)), s -> 1.0, 0, 200, STACKS));
    }

    @Test
    void theFilterThrowsAwayWhatItWasTold() {
        List<S> drops = List.of(new S("minecraft:cobblestone", 1), new S("minecraft:raw_iron", 2), new S("minecraft:dirt", 1));
        assertEquals(List.of(new S("minecraft:raw_iron", 2)), DrillRules.kept(drops, Set.of("minecraft:cobblestone", "minecraft:dirt"), S::kind));
        assertEquals(drops, DrillRules.kept(drops, Set.of(), S::kind));
        assertEquals(drops, DrillRules.kept(drops, Set.of("minecraft:cobblestone"), s -> null), "what has no kind is never thrown away");
    }

    @Test
    void thePressMakesBlocksOfNine() {
        S[] bed = new S[4];
        bed[0] = new S("minecraft:raw_iron", 64);
        bed[1] = new S("minecraft:raw_iron", 20);   // 84 = 9 blocks + 3
        bed[2] = new S("minecraft:coal", 8);        // not nine yet
        assertTrue(DrillRules.press(bed, S::kind, DrillRules.PRESS, Set.of(), k -> new S(k, 1), STACKS));
        Map<String, Integer> have = count(bed);
        assertEquals(Map.of("minecraft:raw_iron", 3, "minecraft:raw_iron_block", 9, "minecraft:coal", 8), have);
        assertFalse(DrillRules.press(bed, S::kind, DrillRules.PRESS, Set.of(), k -> new S(k, 1), STACKS), "nothing left to press");
        // no place for the block: left as it is (nine of a full stack free no slot)
        S[] tight = {new S("minecraft:diamond", 64), new S("minecraft:stone", 64)};
        assertFalse(DrillRules.press(tight, S::kind, DrillRules.PRESS, Set.of(), k -> new S(k, 1), STACKS));
        assertEquals(64, tight[0].n());
        // exactly nine: the slot they leave takes the block
        S[] nine = {new S("minecraft:diamond", 9), new S("minecraft:stone", 64)};
        assertTrue(DrillRules.press(nine, S::kind, DrillRules.PRESS, Set.of(), k -> new S(k, 1), STACKS));
        assertEquals(Map.of("minecraft:diamond_block", 1, "minecraft:stone", 64), count(nine));
        // with the furnace on its ore is left for it; ingots are pressed
        S[] ore = {new S("minecraft:raw_gold", 30), new S("minecraft:gold_ingot", 18), null};
        assertTrue(DrillRules.press(ore, S::kind, DrillRules.PRESS, DrillRules.SMELT.keySet(), k -> new S(k, 1), STACKS));
        assertEquals(Map.of("minecraft:raw_gold", 30, "minecraft:gold_block", 2), count(ore));
        // custom or marked items (no plain kind) are never pressed
        S[] marked = {new S("minecraft:coal", 64), null};
        assertFalse(DrillRules.press(marked, s -> null, DrillRules.PRESS, Set.of(), k -> new S(k, 1), STACKS));
        for (String k : List.of("raw_iron", "raw_copper", "raw_gold", "coal", "diamond", "emerald", "lapis_lazuli", "redstone", "iron_ingot", "gold_ingot")) {
            assertTrue(DrillRules.PRESS.containsKey("minecraft:" + k), k);
        }
    }

    @Test
    void theFurnaceSmeltsOneAtATime() {
        S[] bed = {new S("minecraft:cobblestone", 64), new S("minecraft:raw_iron", 2), null};
        assertTrue(DrillRules.smelt(bed, S::kind, DrillRules.SMELT, k -> new S(k, 1), STACKS));
        assertEquals(Map.of("minecraft:cobblestone", 64, "minecraft:raw_iron", 1, "minecraft:iron_ingot", 1), count(bed));
        assertTrue(DrillRules.smelt(bed, S::kind, DrillRules.SMELT, k -> new S(k, 1), STACKS));
        assertEquals(Map.of("minecraft:cobblestone", 64, "minecraft:iron_ingot", 2), count(bed));
        assertFalse(DrillRules.smelt(bed, S::kind, DrillRules.SMELT, k -> new S(k, 1), STACKS), "nothing left to smelt");
        // no place for the ingot: the ore stays; another ore that has a place is smelted instead
        S[] tight = {new S("minecraft:raw_iron", 5), new S("minecraft:raw_gold", 3), new S("minecraft:gold_ingot", 10)};
        assertTrue(DrillRules.smelt(tight, S::kind, DrillRules.SMELT, k -> new S(k, 1), STACKS));
        assertEquals(Map.of("minecraft:raw_iron", 5, "minecraft:raw_gold", 2, "minecraft:gold_ingot", 11), count(tight));
        S[] debris = {new S("minecraft:ancient_debris", 1)};
        assertTrue(DrillRules.smelt(debris, S::kind, DrillRules.SMELT, k -> new S(k, 1), STACKS));
        assertEquals(Map.of("minecraft:netherite_scrap", 1), count(debris), "the last one leaves its slot to what it became");
        assertFalse(DrillRules.smelt(null, S::kind, DrillRules.SMELT, k -> new S(k, 1), STACKS));
    }

    private static Map<String, Integer> count(S[] bed) {
        Map<String, Integer> out = new java.util.HashMap<>();
        for (S s : bed) if (s != null) out.merge(s.kind(), s.n(), Integer::sum);
        return out;
    }

    @Test
    void aHoldOfOreTakesMineralsAndBlocksOnly() {
        for (String k : List.of("raw_iron", "iron_ingot", "gold_nugget", "diamond", "emerald", "lapis_lazuli", "redstone", "coal", "quartz",
                "amethyst_shard", "ancient_debris", "netherite_scrap", "copper_ingot", "raw_copper")) {
            assertTrue(DrillRules.mineral("minecraft:" + k), k);
            assertTrue(DrillRules.holdTakes("minecraft:" + k, false), k);
        }
        for (String k : List.of("diamond_pickaxe", "bread", "stick", "bucket", "iron_sword", "ender_pearl", "paper")) {
            assertFalse(DrillRules.holdTakes("minecraft:" + k, false), k);
        }
        // blocks: the caller says which are (a full solid block: Material#isBlock and #isOccluding)
        assertTrue(DrillRules.holdTakes("minecraft:cobblestone", true), "a full block");
        assertTrue(DrillRules.holdTakes("minecraft:gravel", true));
        for (String k : List.of("chest", "torch", "shulker_box", "wheat", "oak_sapling")) {
            assertFalse(DrillRules.holdTakes("minecraft:" + k, false), k + ": no full block, no mineral");
        }
        assertTrue(DrillRules.holdTakes("minecraft:amethyst_shard", false) && DrillRules.holdTakes("minecraft:redstone", false),
                "minerals that are no blocks");
    }

    @Test
    void aSpotNearbyIsTriedNearestFirst() {
        List<int[]> ring = DrillRules.ring(4);
        assertEquals(81, ring.size());
        assertArrayEquals(new int[]{0, 0}, ring.getFirst());
        List<Integer> d = new ArrayList<>();
        for (int[] o : ring) d.add(o[0] * o[0] + o[1] * o[1]);
        assertEquals(d.stream().sorted().toList(), d);
    }
}
