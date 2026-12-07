package com.xuejitai.common;

import com.xuejitai.entity.Batch;
import com.xuejitai.entity.Grade;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 成绩判定与批次统计口径：未录入与不及格分开计数，0 分是合法成绩。 */
class ScoreRulesTest {

    @Test
    void judgeCoversAllBoundaries() {
        assertEquals("missing", ScoreUtil.judge(null));
        assertEquals("invalid", ScoreUtil.judge(-1));
        assertEquals("fail", ScoreUtil.judge(0));
        assertEquals("fail", ScoreUtil.judge(59));
        assertEquals("pass", ScoreUtil.judge(60));
        assertEquals("pass", ScoreUtil.judge(100));
        assertEquals("invalid", ScoreUtil.judge(101));
    }

    @Test
    void batchViewCountsMissingAndFailSeparately() {
        List<Grade> grades = new ArrayList<Grade>();
        grades.add(grade("1", null));   // 未录入
        grades.add(grade("2", 0));      // 0 分：已录入，且不及格
        grades.add(grade("3", 59));     // 不及格
        grades.add(grade("4", 60));     // 及格
        grades.add(grade("5", 100));    // 及格

        Batch batch = new Batch();
        batch.setClassName("测试班");
        batch.setStatus("draft");
        batch.setVersion(3);

        Map<String, Object> view = Stats.batchView(batch, grades);
        assertEquals(5, view.get("total"));
        assertEquals(4, view.get("entered"));
        assertEquals(1, view.get("missing"));
        assertEquals(2, view.get("fail"));
        assertEquals(80, view.get("pct"));
        assertEquals(3, view.get("version"));
    }

    @Test
    void emptyBatchHasZeroPercent() {
        Batch batch = new Batch();
        batch.setClassName("空班");
        batch.setStatus("empty");
        Map<String, Object> view = Stats.batchView(batch, new ArrayList<Grade>());
        assertEquals(0, view.get("total"));
        assertEquals(0, view.get("pct"));
        assertEquals(0, view.get("version"));
    }

    private Grade grade(String no, Integer score) {
        Grade g = new Grade();
        g.setStudentNo(no);
        g.setStudentName("学生" + no);
        g.setScore(score);
        return g;
    }
}
