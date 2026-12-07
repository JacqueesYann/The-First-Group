package com.xuejitai.common;

import com.xuejitai.entity.Batch;
import com.xuejitai.entity.Grade;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 批次统计口径（全项目唯一实现）：
 * 未录入（score = null）与不及格（合法且 < 60，含 0 分）分开计数，互不抵扣。
 */
public final class Stats {

    private Stats() {
    }

    public static Map<String, Object> batchView(Batch b, List<Grade> grades) {
        int total = grades.size();
        int missing = 0;
        int fail = 0;
        int invalid = 0;
        for (Grade g : grades) {
            String judge = ScoreUtil.judge(g.getScore());
            if ("missing".equals(judge)) {
                missing++;
            } else if ("invalid".equals(judge)) {
                invalid++;
            } else if ("fail".equals(judge)) {
                fail++;
            }
        }
        int entered = total - missing;
        int pct = total == 0 ? 0 : Math.round(entered * 100f / total);
        return ApiResponse.map(
                "klass", b.getClassName(),
                "status", b.getStatus(),
                "version", b.getVersion() == null ? 0 : b.getVersion(),
                "total", total,
                "entered", entered,
                "missing", missing,
                "fail", fail,
                "invalid", invalid,
                "pct", pct,
                "savedAt", b.getSavedAt(),
                "confirmedAt", b.getConfirmedAt());
    }

    public static Map<String, Object> gradeView(Grade g) {
        return ApiResponse.map(
                "no", g.getStudentNo(),
                "name", g.getStudentName(),
                "score", g.getScore(),
                "judge", ScoreUtil.judge(g.getScore()));
    }

    public static List<Map<String, Object>> gradeViews(List<Grade> grades) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Grade g : grades) {
            out.add(gradeView(g));
        }
        return out;
    }
}
