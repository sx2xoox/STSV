package dev.stsv.economy.secret.jesa;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The weekly house's small table (jesa.yml sequel.small-table): 1열 and the rows the family's circumstance speaks of are
 * owed, the rest may stay empty; what is wrong is still wrong.
 */
class SmallTableTest {

    static final Table.Rules RULES = JesaGiilTest.RULES;

    /** Only the given rows of the family's own right table. */
    static Map<Integer, String> rows(Variant v, Set<Integer> keep) {
        Map<Integer, String> out = new TreeMap<>();
        for (Map.Entry<Integer, String> e : v.sample(RULES).entrySet()) if (keep.contains(Table.row(e.getKey()))) out.put(e.getKey(), e.getValue());
        return out;
    }

    @Test
    void everyFamilysSmallTableIsShort() {
        assertTrue(JesaGiilTest.yml().getBoolean("sequel.small-table"), "on in the shipped file");
        for (Variant v : JesaGiilTest.variants()) {
            if (!v.usable(RULES, id -> true)) continue;
            Set<Integer> need = v.rows();
            assertTrue(need.contains(0), v.id());
            assertTrue(need.size() <= 2, v.id() + ": 1열 and at most one more row: " + need);
            Map<Integer, String> small = rows(v, need);
            assertTrue(small.size() <= 7, v.id() + ": a few dishes: " + small);
            assertTrue(v.small(v.judge(small, RULES)).ok(), v.id() + " accepts its small table " + small);
            assertFalse(v.judge(small, RULES).ok(), v.id() + ": the full five-row table would still owe the other rows");
        }
    }

    @Test
    void whatIsWrongStaysWrong() {
        Variant v = JesaGiilTest.variants().stream().filter(x -> x.id().equals("no-fish")).findFirst().orElseThrow();
        assertEquals(Set.of(0, 1), v.rows());
        Map<Integer, String> small = rows(v, v.rows());
        assertTrue(v.small(v.judge(small, RULES)).ok());
        Map<Integer, String> bad = new TreeMap<>(small);
        bad.put(Table.slot(4, Table.MID), "economy:kimchi");   // a taboo anywhere
        assertFalse(v.small(v.judge(bad, RULES)).ok());
        Map<Integer, String> empty = new TreeMap<>();
        assertFalse(v.small(v.judge(empty, RULES)).ok(), "an empty table is not a table");
    }
}
