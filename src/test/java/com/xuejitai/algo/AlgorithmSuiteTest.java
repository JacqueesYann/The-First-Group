package com.xuejitai.algo;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AlgorithmSuiteTest {

    @Test
    void threeRankingModesOnTies() {
        List<Integer> scores = Arrays.asList(90, 80, 80, 70);
        assertEquals(Arrays.asList(1, 2, 2, 4), AdvancedStats.ranks(scores, "competition"));
        assertEquals(Arrays.asList(1, 2, 2, 3), AdvancedStats.ranks(scores, "dense"));
        assertEquals(Arrays.asList(1, 2, 2, 4), AdvancedStats.ranks(scores, "fractional"));
        assertEquals(Arrays.asList(1, 2, 3, 3), AdvancedStats.ranks(Arrays.asList(90, 80, 70, 70), "fractional"));
    }

    @Test
    void momentsAndPercentilesAndZScores() {
        List<Integer> scores = Arrays.asList(60, 70, 80, 90, 100);
        Map<String, Object> m = AdvancedStats.moments(scores);
        assertEquals(80.0, m.get("mean"));
        assertEquals(80.0, m.get("median"));
        assertEquals(70.0, m.get("p25"));
        assertEquals(90.0, m.get("p75"));
        assertEquals(20.0, m.get("iqr"));
        assertEquals(15.81, m.get("stdDev"));
        assertEquals(0.0, AdvancedStats.moments(Collections.<Integer>emptyList()).size(), 0);
        List<Double> z = AdvancedStats.zScores(scores);
        assertEquals(-1.265, z.get(0), 0.01);
        assertTrue(AdvancedStats.moments(Arrays.asList(50, 50)).get("stdDev").equals(0.0));
    }

    @Test
    void incrementalMatchesBatchComputation() {
        List<Integer> data = Arrays.asList(72, 88, 65, 91, 54, 77, 83);
        AdvancedStats.Incremental inc = new AdvancedStats.Incremental();
        for (int s : data) inc.add(s);
        Map<String, Object> batch = AdvancedStats.moments(data);
        assertEquals(((Number) batch.get("mean")).doubleValue(), inc.mean(), 0.01);
        assertEquals(((Number) batch.get("variance")).doubleValue(), inc.variance(), 0.01);
        // 撤销再追加（教师改分场景）
        inc.remove(54);
        inc.add(94);
        List<Integer> changed = new ArrayList<Integer>(data);
        changed.remove(Integer.valueOf(54));
        changed.add(94);
        Map<String, Object> expected = AdvancedStats.moments(changed);
        assertEquals(((Number) expected.get("mean")).doubleValue(), inc.mean(), 0.01);
        assertEquals(((Number) expected.get("variance")).doubleValue(), inc.variance(), 0.01);
    }

    @Test
    void dynamicGradeUsesMeanAndStd() {
        assertEquals("A", AdvancedStats.dynamicGrade(95, 80, 10));
        assertEquals("B", AdvancedStats.dynamicGrade(85, 80, 10));
        assertEquals("C", AdvancedStats.dynamicGrade(75, 80, 10));
        assertEquals("D", AdvancedStats.dynamicGrade(60, 80, 10));
    }

    @Test
    void csvCleanerFuzzyColumnsAndNames() {
        assertEquals(1, CsvCleaner.editDistance("abcdef", "abcde"));
        assertEquals(1, CsvCleaner.editDistance("王建国", "王建园"));
        Map<String, Object> cols = CsvCleaner.detectColumns(Arrays.asList("Student ID", "姓名", "Score"));
        assertEquals(0, cols.get("学号"));
        assertEquals(1, cols.get("姓名"));
        assertEquals(2, cols.get("成绩"));
        assertEquals("王建国", CsvCleaner.suggestName("王建园", Arrays.asList("王建国", "李小明")));
        assertEquals("王建园", CsvCleaner.suggestName("王建园", Arrays.asList("王建园", "王建国")));
    }

    @Test
    void csvCleanerDetectsOutlierScores() {
        List<Integer> scores = Arrays.asList(85, 86, 84, 87, 85, 86, 20, 85, 84, 86);
        List<String> nos = new ArrayList<String>();
        for (int i = 0; i < scores.size(); i++) nos.add("2023010" + i);
        List<Map<String, Object>> outliers = CsvCleaner.outlierScores(scores, nos);
        assertEquals(1, outliers.size());
        assertEquals("20230106", outliers.get(0).get("no"));
        assertEquals(20, outliers.get(0).get("score"));
    }

    @Test
    void academicRiskReactsToTrendAndFailures() {
        Map<String, Object> good = AcademicRisk.assess(Arrays.asList(88.0, 90.0, 92.0), 0, 30);
        Map<String, Object> bad = AcademicRisk.assess(Arrays.asList(80.0, 65.0, 48.0), 4, 12);
        assertEquals("low", good.get("level"));
        assertEquals("high", bad.get("level"));
        assertTrue(((Number) bad.get("risk")).doubleValue() > ((Number) good.get("risk")).doubleValue());
        assertTrue(AcademicRisk.slope(Arrays.asList(80.0, 65.0, 48.0)) < -10);
    }

    @Test
    void auditBurstDetection() {
        List<AcademicRisk.ChangeEvent> events = new ArrayList<AcademicRisk.ChangeEvent>();
        for (int i = 0; i < 6; i++) events.add(new AcademicRisk.ChangeEvent(1000 + i * 100, "T0012", i % 2 == 0));
        events.add(new AcademicRisk.ChangeEvent(999999, "T0012", false));
        List<Map<String, Object>> alerts = AcademicRisk.detectBursts(events, 1000, 5, 10);
        assertEquals(1, alerts.size());
        assertEquals(6, alerts.get(0).get("events"));
    }

    @Test
    void galeShapleyStableMatchingWithCapacity() {
        Map<String, List<String>> studentPrefs = new LinkedHashMap<String, List<String>>();
        studentPrefs.put("s1", Arrays.asList("A", "B"));
        studentPrefs.put("s2", Arrays.asList("A", "B"));
        studentPrefs.put("s3", Arrays.asList("A", "B"));
        Map<String, List<String>> coursePrefs = new LinkedHashMap<String, List<String>>();
        coursePrefs.put("A", Arrays.asList("s3", "s2", "s1"));
        coursePrefs.put("B", Arrays.asList("s1", "s2", "s3"));
        Map<String, Integer> capacity = new LinkedHashMap<String, Integer>();
        capacity.put("A", 1);
        capacity.put("B", 2);
        Map<String, List<String>> result = Allocation.galeShapley(studentPrefs, coursePrefs, capacity);
        assertEquals(Collections.singletonList("s3"), result.get("A"));
        assertEquals(2, result.get("B").size());
        assertTrue(result.get("B").contains("s1"));
    }

    @Test
    void intervalGraphColoringAndBacktracking() {
        List<int[]> intervals = Arrays.asList(new int[]{1, 4}, new int[]{2, 5}, new int[]{6, 8}, new int[]{3, 7});
        assertEquals(3, Allocation.minRooms(intervals));
        boolean[][] conflict = new boolean[][]{
                {false, true, false},
                {true, false, true},
                {false, true, false}
        };
        int[] slots = Allocation.solveSchedule(conflict, 2);
        assertNotNull(slots);
        assertEquals(slots[0], slots[2]);
        assertNotEquals(slots[0], slots[1]);
        assertNull(Allocation.solveSchedule(new boolean[][]{{false, true}, {true, false}}, 1));
    }
}
