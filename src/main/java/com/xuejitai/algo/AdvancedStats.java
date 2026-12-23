package com.xuejitai.algo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 成绩统计与排名算法升级：
 * <ul>
 *   <li>三种并列排名口径：competition(1,1,3)、dense(1,1,2)、fractional(1.5,1.5,3)</li>
 *   <li>线性插值分位数 P25/P50/P75 与四分位距 IQR</li>
 *   <li>样本方差、标准差、偏度（三阶标准化矩）</li>
 *   <li>Z-score 标准化分</li>
 *   <li>Welford 在线增量统计：O(1) 追加与更新，用于实时统计而不必全表重算</li>
 * </ul>
 * 仅统计合法成绩（0–100 整数），与 ScoreUtil 口径一致。
 */
public final class AdvancedStats {

    private AdvancedStats() {
    }

    /** 并列排名：相同分数同名次，后续名次按 mode 计算 */
    public static List<Integer> ranks(List<Integer> scores, String mode) {
        int n = scores.size();
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Integer.compare(scores.get(b), scores.get(a)));
        Integer[] rank = new Integer[n];
        int i = 0;
        int distinct = 0;
        while (i < n) {
            int j = i;
            while (j < n && scores.get(order[j]).equals(scores.get(order[i]))) j++;
            int count = j - i;
            distinct++;
            int rankValue;
            if ("dense".equals(mode)) {
                rankValue = distinct;
            } else if ("fractional".equals(mode)) {
                rankValue = i + 1 + (count - 1) / 2;
            } else {
                rankValue = i + 1; // competition: 1,1,3
            }
            for (int k = i; k < j; k++) rank[order[k]] = rankValue;
            i = j;
        }
        List<Integer> out = new ArrayList<Integer>(n);
        for (int k = 0; k < n; k++) out.add(rank[k]);
        return out;
    }

    /** 线性插值分位数，p ∈ [0,100]；输入需已升序 */
    public static double percentile(List<Double> sorted, double p) {
        if (sorted.isEmpty()) return Double.NaN;
        if (p <= 0) return sorted.get(0);
        if (p >= 100) return sorted.get(sorted.size() - 1);
        double pos = (sorted.size() - 1) * p / 100.0;
        int lo = (int) Math.floor(pos);
        int hi = (int) Math.ceil(pos);
        double frac = pos - lo;
        return sorted.get(lo) * (1 - frac) + sorted.get(hi) * frac;
    }

    public static Map<String, Object> moments(List<Integer> scores) {
        List<Double> sorted = new ArrayList<Double>();
        for (Integer s : scores) sorted.add(s.doubleValue());
        Collections.sort(sorted);
        int n = sorted.size();
        if (n == 0) return Collections.emptyMap();
        double mean = 0;
        for (double v : sorted) mean += v;
        mean /= n;
        double m2 = 0, m3 = 0;
        for (double v : sorted) {
            double d = v - mean;
            m2 += d * d;
            m3 += d * d * d;
        }
        double variance = n > 1 ? m2 / (n - 1) : 0.0;      // 样本方差
        double std = Math.sqrt(variance);
        double skew = (std == 0 || n < 3) ? 0.0 : (m3 / n) / Math.pow(Math.sqrt(m2 / n), 3);
        double p25 = percentile(sorted, 25);
        double p50 = percentile(sorted, 50);
        double p75 = percentile(sorted, 75);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("count", n);
        out.put("mean", round(mean, 2));
        out.put("variance", round(variance, 2));
        out.put("stdDev", round(std, 2));
        out.put("skewness", round(skew, 3));
        out.put("p25", round(p25, 2));
        out.put("median", round(p50, 2));
        out.put("p75", round(p75, 2));
        out.put("iqr", round(p75 - p25, 2));
        return out;
    }

    /** Z-score：标准差为 0 时返回 0，避免除零 */
    public static List<Double> zScores(List<Integer> scores) {
        Map<String, Object> m = moments(scores);
        double mean = m.containsKey("mean") ? ((Number) m.get("mean")).doubleValue() : 0;
        double std = m.containsKey("stdDev") ? ((Number) m.get("stdDev")).doubleValue() : 0;
        List<Double> out = new ArrayList<Double>(scores.size());
        for (Integer s : scores) {
            out.add(std == 0 ? 0.0 : round((s - mean) / std, 3));
        }
        return out;
    }

    /** 基于均分 ± σ 的动态等级划分，避免固定分数线在难度差异大的课程中失真 */
    public static String dynamicGrade(int score, double mean, double std) {
        if (std <= 0) return score >= mean ? "高于均分" : "低于均分";
        double z = (score - mean) / std;
        if (z >= 1.0) return "A";
        if (z >= 0.0) return "B";
        if (z >= -1.0) return "C";
        return "D";
    }

    private static double round(double v, int digits) {
        double scale = Math.pow(10, digits);
        return Math.round(v * scale) / scale;
    }

    /**
     * Welford 在线增量统计：均值和方差可 O(1) 追加，避免每次保存后重扫全班。
     * 支持撤销上一次追加（用于教师改分：先 remove 旧分再 add 新分）。
     */
    public static final class Incremental {
        private int count;
        private double mean;
        private double m2;

        public void add(double x) {
            count++;
            double delta = x - mean;
            mean += delta / count;
            m2 += delta * (x - mean);
        }

        /** 撤销一次追加：Welford 逆向公式，O(1) 更新均值与 M2 */
        public boolean remove(double x) {
            if (count == 0) return false;
            double oldMean = mean;
            double oldM2 = m2;
            count--;
            if (count == 0) {
                mean = 0;
                m2 = 0;
            } else {
                mean = (mean * (count + 1) - x) / count;
                m2 = oldM2 - (x - oldMean) * (x - mean);
                if (m2 < 0) m2 = 0;
            }
            return true;
        }

        public int count() {
            return count;
        }

        public double mean() {
            return count == 0 ? Double.NaN : mean;
        }

        public double variance() {
            return count < 2 ? 0.0 : m2 / (count - 1);
        }

        public double stdDev() {
            return Math.sqrt(variance());
        }
    }
}
