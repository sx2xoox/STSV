package dev.stsv.economy.job;

import org.bukkit.event.inventory.InventoryAction;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Who runs a machine lane after a click, and where a shift-clicked item goes, without a server. */
class MachineLaneRulesTest {

    private static final BiPredicate<String, String> LOGS = (tag, item) -> tag.equals("logs") && item.endsWith("_log");

    private static final List<MachineSpec.Recipe> RECIPES = List.of(
            new MachineSpec.Recipe(0, Map.of("a:ore", 2), "a:gem", 1, 10, 0, false),
            new MachineSpec.Recipe(1, Map.of("a:ore", 1, "a:coal", 1), "a:ingot", 1, 10, 0, false),
            new MachineSpec.Recipe(2, Map.of("#logs", 4), "a:plank", 1, 10, 0, false),
            new MachineSpec.Recipe(3, Map.of("a:gem", 3, "a:gold", 1), "a:ring", 1, 10, 2, false));

    @Test
    void puttingSomethingInMakesTheOperatorTakingOutDoesNot() {
        assertTrue(MachineModule.becomesOperator(InventoryAction.PLACE_ALL, true));
        assertTrue(MachineModule.becomesOperator(InventoryAction.PLACE_ONE, true));
        assertTrue(MachineModule.becomesOperator(InventoryAction.SWAP_WITH_CURSOR, true));
        assertTrue(MachineModule.becomesOperator(InventoryAction.HOTBAR_SWAP, true));
        assertFalse(MachineModule.becomesOperator(InventoryAction.PICKUP_ALL, false));
        assertFalse(MachineModule.becomesOperator(InventoryAction.PICKUP_HALF, false));
        assertFalse(MachineModule.becomesOperator(InventoryAction.MOVE_TO_OTHER_INVENTORY, false));
        assertFalse(MachineModule.becomesOperator(InventoryAction.DROP_ALL_SLOT, false));
        assertFalse(MachineModule.becomesOperator(InventoryAction.HOTBAR_SWAP, false), "number key onto an empty hotbar slot: taking out");
        assertFalse(MachineModule.becomesOperator(InventoryAction.PICKUP_ALL, true), "picking up never puts anything in");
    }

    @Test
    void shiftInPrefersLanesThatUseTheItem() {
        int fixedUses = MachineModule.shiftRank(RECIPES, 0, 1, Set.of(), "a:coal", LOGS);
        int autoGoesWith = MachineModule.shiftRank(RECIPES, 0, -1, Set.of("a:ore"), "a:coal", LOGS);
        int autoEmpty = MachineModule.shiftRank(RECIPES, 0, -1, Set.of(), "a:coal", LOGS);
        int autoOther = MachineModule.shiftRank(RECIPES, 0, -1, Set.of("oak_log"), "a:coal", LOGS);
        int fixedOther = MachineModule.shiftRank(RECIPES, 0, 0, Set.of(), "a:coal", LOGS);
        assertEquals(List.of(0, 1, 2, 3, 4), List.of(fixedUses, autoGoesWith, autoEmpty, autoOther, fixedOther));
    }

    @Test
    void tagsAndTiersCount() {
        assertEquals(0, MachineModule.shiftRank(RECIPES, 0, 2, Set.of(), "birch_log", LOGS), "fixed on planks: any log");
        assertEquals(1, MachineModule.shiftRank(RECIPES, 0, -1, Set.of("oak_log"), "birch_log", LOGS));
        // gold goes with gems only in a recipe opened at 2강
        assertEquals(3, MachineModule.shiftRank(RECIPES, 0, -1, Set.of("a:gem"), "a:gold", LOGS));
        assertEquals(1, MachineModule.shiftRank(RECIPES, 2, -1, Set.of("a:gem"), "a:gold", LOGS));
    }

    @Test
    void lanesOfOneRankKeepTheirOrder() {
        assertEquals(List.of(2, 0, 3, 1), MachineModule.shiftOrder(new int[]{2, 4, 0, 2}));
        assertEquals(List.of(0, 1, 2), MachineModule.shiftOrder(new int[]{2, 2, 2}));
    }
}
