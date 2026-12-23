package com.xuejitai.algo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CSV 智能解析与数据清洗：
 * <ul>
 *   <li>Levenshtein 编辑距离 + 相似度：用于姓名近似匹配与列名模糊识别</li>
 *   <li>模糊列映射：识别「学号/姓名/成绩」列顺序，容忍别名与前后空格</li>
 *   <li>姓名近似匹配：在名单中查找最相近姓名，给出唯一高置信建议，不自动改写</li>
 *   <li>离群分数检测：基于 IQR（四分位距）标记统计异常但合法的分数，提示复核而非拒绝</li>
 * </ul>
 * 本类只输出「建议」，不绕过 GradeCsvService 的严格校验红线。
 */
public final class CsvCleaner {

    private CsvCleaner() {
    }

    /** Levenshtein 编辑距离，O(m·n) */
    public static int editDistance(String a, String b) {
        String s = a == null ? "" : a;
        String t = b == null ? "" : b;
        int m = s.length(), n = t.length();
        int[] prev = new int[n + 1];
        int[] cur = new int[n + 1];
        for (int j = 0; j <= n; j++) prev[j] = j;
        for (int i = 1; i <= m; i++) {
            cur[0] = i;
            for (int j = 1; j <= n; j++) {
                int cost = s.charAt(i - 1) == t.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(prev[j] + 1, cur[j - 1] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev;
            prev = cur;
            cur = tmp;
        }
        return prev[n];
    }

    public static double similarity(String a, String b) {
        int max = Math.max(a == null ? 0 : a.length(), b == null ? 0 : b.length());
        return max == 0 ? 1.0 : 1.0 - editDistance(a, b) * 1.0 / max;
    }

    private static final Map<String, String[]> ALIASES = new LinkedHashMap<String, String[]>();
    static {
        ALIASES.put("学号", new String[]{"学号", "学生学号", "编号", "studentno", "studentid", "id", "no"});
        ALIASES.put("姓名", new String[]{"姓名", "学生姓名", "名字", "name", "studentname"});
        ALIASES.put("成绩", new String[]{"成绩", "分数", "得分", "score", "grade", "mark"});
    }

    /** 在表头中模糊定位三列位置，返回列索引与置信度；缺列返回 -1 */
    public static Map<String, Object> detectColumns(List<String> header) {
        List<String> norm = new ArrayList<String>();
        for (String h : header) norm.add(h == null ? "" : h.trim().toLowerCase().replaceAll("\\s+", ""));
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        boolean[] used = new boolean[norm.size()];
        double minConfidence = 1.0;
        for (Map.Entry<String, String[]> e : ALIASES.entrySet()) {
            int best = -1;
            double bestScore = -1;
            for (int i = 0; i < norm.size(); i++) {
                if (used[i] || norm.get(i).isEmpty()) continue;
                double s = 0;
                for (String alias : e.getValue()) {
                    double v = similarity(norm.get(i), alias);
                    if (v > s) s = v;
                }
                if (s > bestScore) {
                    bestScore = s;
                    best = i;
                }
            }
            if (best >= 0 && bestScore >= 0.5) {
                used[best] = true;
                result.put(e.getKey(), best);
                minConfidence = Math.min(minConfidence, bestScore);
            } else {
                result.put(e.getKey(), -1);
                minConfidence = 0;
            }
        }
        result.put("confidence", Math.round(minConfidence * 100) / 100.0);
        return result;
    }

    /** 近似姓名建议：返回唯一且高置信（编辑距离<=2 且相似度>=0.6）的候选，否则 null */
    public static String suggestName(String input, List<String> candidates) {
        if (input == null || input.trim().isEmpty() || candidates == null) return null;
        String q = input.trim();
        String best = null;
        int bestDist = Integer.MAX_VALUE;
        int ties = 0;
        for (String c : candidates) {
            if (c == null) continue;
            int d = editDistance(q, c.trim());
            if (d < bestDist) {
                bestDist = d;
                best = c.trim();
                ties = 1;
            } else if (d == bestDist) {
                ties++;
            }
        }
        if (best == null || ties != 1 || bestDist > 2) return null;
        if (similarity(q, best) < 0.6 && !q.equals(best)) return null;
        return best;
    }

    /** IQR 离群检测：返回统计异常但合法（0–100）的分数及原因，供教师复核 */
    public static List<Map<String, Object>> outlierScores(List<Integer> scores, List<String> nos) {
        List<Integer> valid = new ArrayList<Integer>();
        for (Integer s : scores) if (s != null && s >= 0 && s <= 100) valid.add(s);
        List<Double> sorted = new ArrayList<Double>();
        for (Integer s : valid) sorted.add(s.doubleValue());
        Collections.sort(sorted);
        if (sorted.size() < 4) return Collections.emptyList();
        double q1 = AdvancedStats.percentile(sorted, 25);
        double q3 = AdvancedStats.percentile(sorted, 75);
        double iqr = q3 - q1;
        if (iqr <= 0) return Collections.emptyList();
        double low = q1 - 1.5 * iqr;
        double high = q3 + 1.5 * iqr;
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < scores.size(); i++) {
            Integer s = scores.get(i);
            if (s == null || s < 0 || s > 100) continue;
            if (s < low || s > high) {
                out.add(CellCrdt.ApiView.of("no", nos == null || i >= nos.size() ? "" : nos.get(i),
                        "score", s, "reason", s > high ? "高于上界 " + Math.round(high) : "低于下界 " + Math.round(low)));
            }
        }
        return out;
    }
}
