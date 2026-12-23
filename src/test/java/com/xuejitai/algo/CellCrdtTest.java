package com.xuejitai.algo;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CellCrdtTest {

    private static CellCrdt.Cell cell(String no, String field, String value, String actor, int clock, long wall) {
        VectorClock vc = new VectorClock();
        vc.increment(actor);
        for (int i = 1; i < clock; i++) vc.increment(actor);
        return new CellCrdt.Cell(no, field, value, vc, actor, wall);
    }

    @Test
    void causalSuccessorWinsRegardlessOfArgumentOrder() {
        CellCrdt.Cell a = cell("20230101", "score", "70", "T0012", 1, 100);
        VectorClock later = new VectorClock(a.clock);
        later.increment("T0012");
        CellCrdt.Cell b = new CellCrdt.Cell("20230101", "score", "85", later, "T0012", 200);
        assertEquals("85", CellCrdt.merge(a, b).value);
        assertEquals("85", CellCrdt.merge(b, a).value);
        assertFalse(CellCrdt.isConflict(a, b));
    }

    @Test
    void concurrentDifferentValuesAreDeterministicAndCommutative() {
        CellCrdt.Cell a = cell("20230101", "score", "70", "T0012", 1, 100);
        CellCrdt.Cell b = cell("20230101", "score", "90", "T0099", 1, 50);
        assertTrue(CellCrdt.isConflict(a, b));
        assertEquals(CellCrdt.merge(a, b).value, CellCrdt.merge(b, a).value);
    }

    @Test
    void concurrentSameValueDeduplicates() {
        CellCrdt.Cell a = cell("20230101", "score", "80", "T0012", 1, 100);
        CellCrdt.Cell b = cell("20230101", "score", "80", "T0099", 1, 50);
        assertFalse(CellCrdt.isConflict(a, b));
    }

    @Test
    void convergenceUnderAllPermutations() {
        CellCrdt.Cell a = cell("20230101", "score", "70", "T0012", 2, 100);
        CellCrdt.Cell b = cell("20230101", "score", "90", "T0099", 2, 200);
        CellCrdt.Cell c = cell("20230101", "score", "65", "T0055", 1, 150);
        Map<String, CellCrdt.Cell> all = new LinkedHashMap<String, CellCrdt.Cell>();
        all.put(CellCrdt.key("20230101", "score"), a);
        List<CellCrdt.Cell> variants = Arrays.asList(a, b, c);
        String expected = null;
        for (int i = 0; i < variants.size(); i++) {
            for (int j = 0; j < variants.size(); j++) {
                for (int k = 0; k < variants.size(); k++) {
                    if (i == j || j == k || i == k) continue;
                    Map<String, CellCrdt.Cell> m = new LinkedHashMap<String, CellCrdt.Cell>();
                    m.put(CellCrdt.key("20230101", "score"), variants.get(i));
                    m = CellCrdt.mergeAll(m, Collections.singletonMap(CellCrdt.key("20230101", "score"), variants.get(j)));
                    m = CellCrdt.mergeAll(m, Collections.singletonMap(CellCrdt.key("20230101", "score"), variants.get(k)));
                    String v = m.get(CellCrdt.key("20230101", "score")).value;
                    if (expected == null) expected = v;
                    else assertEquals(expected, v, "CRDT 收敛性被破坏");
                }
            }
        }
    }

    @Test
    void independentCellsMergeWithoutConflict() {
        Map<String, CellCrdt.Cell> left = new LinkedHashMap<String, CellCrdt.Cell>();
        Map<String, CellCrdt.Cell> right = new LinkedHashMap<String, CellCrdt.Cell>();
        left.put(CellCrdt.key("20230101", "score"), cell("20230101", "score", "88", "T0012", 1, 100));
        right.put(CellCrdt.key("20230102", "score"), cell("20230102", "score", "76", "T0099", 1, 110));
        Map<String, CellCrdt.Cell> merged = CellCrdt.mergeAll(left, right);
        assertEquals(2, merged.size());
        assertEquals("88", merged.get(CellCrdt.key("20230101", "score")).value);
        assertEquals("76", merged.get(CellCrdt.key("20230102", "score")).value);
    }

    @Test
    void vectorClockDominanceAndConcurrency() {
        VectorClock a = new VectorClock();
        a.increment("x");
        VectorClock b = new VectorClock(a);
        b.increment("y");
        assertTrue(b.dominates(a));
        assertFalse(a.dominates(b));
        assertTrue(a.merge(b).sameAs(b));
        VectorClock c = new VectorClock();
        c.increment("z");
        assertTrue(a.concurrentWith(c));
    }
}
