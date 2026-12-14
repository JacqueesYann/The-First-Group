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
        Map<String, Object> view = ApiResponse.map(
                "id", String.valueOf(b.getId()),
                "classId", String.valueOf(b.getClassId()),
                "semesterId", b.getSemesterId(),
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
        view.putAll(distribution(grades));
        return view;
    }

    /** 0 不及格(<60)，1..4 为 60-69 / 70-79 / 80-89 / 90-100；100 分归入最后一段 */
    private static int bandOf(int score) {
        if (score < 60) {
            return 0;
        }
        return Math.min(4, (score - 60) / 10 + 1);
    }

    /** 平均 / 最高 / 最低与分数段分布；只统计合法成绩，未录入与非法值不计入，全部未录入时三项为 null */
    public static Map<String, Object> distribution(List<Grade> grades) {
        int sum = 0;
        int count = 0;
        Integer max = null;
        Integer min = null;
        int[] bands = new int[5];
        for (Grade g : grades) {
            if (!"pass".equals(ScoreUtil.judge(g.getScore())) && !"fail".equals(ScoreUtil.judge(g.getScore()))) {
                continue;
            }
            int s = g.getScore();
            sum += s;
            count++;
            max = max == null || s > max ? s : max;
            min = min == null || s < min ? s : min;
            bands[bandOf(s)]++;
        }
        return ApiResponse.map(
                "avg", count == 0 ? null : Math.round(sum * 10f / count) / 10.0,
                "max", max,
                "min", min,
                "bands", ApiResponse.map(
                        "fail", bands[0],
                        "60-69", bands[1],
                        "70-79", bands[2],
                        "80-89", bands[3],
                        "90-100", bands[4]));
    }

    public static Map<String, Object> gradeView(Grade g) {
        return ApiResponse.map(
                "no", g.getStudentNo(),
                "name", g.getStudentName(),
                "score", g.getScore(),
                "remark", g.getRemark() == null ? "" : g.getRemark(),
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
