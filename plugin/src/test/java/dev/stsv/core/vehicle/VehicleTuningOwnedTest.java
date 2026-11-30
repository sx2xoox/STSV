package dev.stsv.core.vehicle;

import dev.stsv.core.vehicle.VehicleTuning.Catalogue;
import dev.stsv.core.vehicle.VehicleTuning.Custom;
import dev.stsv.core.vehicle.VehicleTuning.Kind;
import dev.stsv.core.vehicle.VehicleTuning.Option;
import dev.stsv.core.vehicle.VehicleTuning.Owned;
import dev.stsv.core.vehicle.VehicleTuning.Place;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The tuning shop: every option paid for stays paid for, and a player outside a shop is told the way to the nearest. */
class VehicleTuningOwnedTest {

    private static Option o(String id, long price) {
        return new Option(id, id, price, 0xffffff, "flame", 0, 2, 5);
    }

    private static Catalogue catalogue() {
        Map<String, Option> paints = new LinkedHashMap<>(), wheels = new LinkedHashMap<>();
        for (Option x : List.of(o("red", 1000), o("wine", 2000), o("blue", 1500))) paints.put(x.id(), x);
        for (Option x : List.of(o("turbine", 3000), o("mesh", 2500))) wheels.put(x.id(), x);
        return new Catalogue(Map.of(Kind.PAINT, paints, Kind.WHEEL, wheels),
                Map.of("car", Map.of(Kind.PAINT, List.of("red", "wine", "blue"), Kind.WHEEL, List.of("turbine", "mesh"))));
    }

    @Test
    void aRowFromBeforeTheSetsOwnsTheOptionsItWears() {
        // stored before there was a "bought" column: only its look, one option a kind
        Owned owned = Owned.of(Custom.decode("paint=wine;wheel=turbine"), "");
        assertTrue(owned.has(Kind.PAINT, "wine"));
        assertTrue(owned.has(Kind.WHEEL, "turbine"));
        assertFalse(owned.has(Kind.PAINT, "red"));
        // a row with a set keeps it, and the look worn is in it too
        Owned both = Owned.of(Custom.decode("paint=blue"), "paint=red,wine;wheel=mesh");
        assertEquals(Set.of("blue", "red", "wine"), both.by().get(Kind.PAINT));
        assertEquals(Set.of("mesh"), both.by().get(Kind.WHEEL));
        assertTrue(Owned.of(Custom.NONE, "").empty());
    }

    @Test
    void theSetIsWrittenAndReadBack() {
        Owned owned = Owned.NONE.with(Custom.decode("paint=wine")).with(Custom.decode("paint=red;wheel=mesh"));
        assertEquals("paint=red,wine;wheel=mesh", owned.encode());
        assertEquals(owned, Owned.decode(owned.encode()));
        assertEquals(Owned.NONE, Owned.decode(""));
        // what cannot be read is left out, the rest stays
        Owned rough = Owned.decode("paint=red,BAD,;nosuchkind=x;wheel=");
        assertEquals(Set.of("red"), rough.by().get(Kind.PAINT));
        assertNull(rough.by().get(Kind.WHEEL));
    }

    @Test
    void choosingAgainWhatWasPaidForBeforeIsFree() {
        Catalogue c = catalogue();
        // paid for wine, then for red (wears red now): wine is still theirs
        Owned owned = Owned.NONE.with(Custom.decode("paint=wine")).with(Custom.decode("paint=red"));
        Custom paid = Custom.decode("paint=red");
        assertEquals(0, c.price(paid, Custom.decode("paint=wine"), owned), "back to wine: free");
        assertEquals(1500, c.price(paid, Custom.decode("paint=blue"), owned), "blue was never bought");
        assertEquals(3000, c.price(paid, Custom.decode("paint=wine;wheel=turbine"), owned), "only the new wheel");
        // the old rule without the set: wine would be paid for again
        assertEquals(2000, c.price(paid, Custom.decode("paint=wine")));
        assertEquals(0, c.price(paid, Custom.NONE, owned), "back to stock is free");
    }

    @Test
    void theNearestShopByNameDistanceAndWay() {
        List<Place> places = List.of(new Place("튜닝샵 1번", "world", 100, 0), new Place("강남 튜닝샵", "world", 0, -50),
                new Place("지옥 튜닝샵", "world_nether", 1, 1));
        VehicleTuning.Nearest n = VehicleTuning.nearest(places, "world", 0, 0);
        assertEquals("강남 튜닝샵", n.place().name());
        assertEquals(50, n.distance());
        assertEquals("north", n.direction(), "-z is north");
        VehicleTuning.Nearest far = VehicleTuning.nearest(places, "world", 90, 30);
        assertEquals("튜닝샵 1번", far.place().name());
        assertEquals(Math.round(Math.hypot(10, 30)), far.distance());
        assertNull(VehicleTuning.nearest(places, "world_the_end", 0, 0), "no shop in this world");
        assertNull(VehicleTuning.nearest(List.of(), "world", 0, 0));
    }

    @Test
    void eightCompassPoints() {
        assertEquals("north", VehicleTuning.direction(0, -10));
        assertEquals("east", VehicleTuning.direction(10, 0));
        assertEquals("south", VehicleTuning.direction(0, 10));
        assertEquals("west", VehicleTuning.direction(-10, 0));
        assertEquals("northeast", VehicleTuning.direction(10, -10));
        assertEquals("southeast", VehicleTuning.direction(10, 10));
        assertEquals("southwest", VehicleTuning.direction(-10, 10));
        assertEquals("northwest", VehicleTuning.direction(-10, -10));
        assertEquals("north", VehicleTuning.direction(1, -10), "a little off north is still north");
        assertEquals("north", VehicleTuning.direction(-1, -10));
    }
}
