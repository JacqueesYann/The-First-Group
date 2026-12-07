package com.xuejitai.common;

import com.xuejitai.entity.Grade;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class StatsTest {

    private static Grade g(Integer score) {
        Grade grade = new Grade();
        grade.setScore(score);
        return grade;
    }

    @SuppressWarnings("unchecked")
    @Test
    void boundariesFallIntoTheRightBands() {
        Map<String, Object> d = Stats.distribution(Arrays.asList(
                g(0), g(59), g(60), g(69), g(70), g(79), g(80), g(89), g(90), g(100)));
        Map<String, Object> bands = (Map<String, Object>) d.get("bands");
        assertEquals(2, bands.get("fail"));
        assertEquals(2, bands.get("60-69"));
        assertEquals(2, bands.get("70-79"));
        assertEquals(2, bands.get("80-89"));
        assertEquals(2, bands.get("90-100"));
        assertEquals(69.6, d.get("avg"));
        assertEquals(100, d.get("max"));
        assertEquals(0, d.get("min"));
    }

    @Test
    void missingAndInvalidScoresAreExcluded() {
        Map<String, Object> d = Stats.distribution(Arrays.asList(g(null), g(101), g(-1)));
        assertNull(d.get("avg"));
        assertNull(d.get("max"));
        assertNull(d.get("min"));
    }

    @Test
    void averageIsRoundedToOneDecimal() {
        assertEquals(80.5, Stats.distribution(Arrays.asList(g(80), g(81))).get("avg"));
        assertEquals(80.7, Stats.distribution(Arrays.asList(g(80), g(81), g(81))).get("avg"));
        assertEquals(80.0, Stats.distribution(Arrays.asList(g(80))).get("avg"));
    }

    @Test
    void emptyListIsSafe() {
        assertNull(Stats.distribution(new ArrayList<Grade>()).get("avg"));
    }
}
