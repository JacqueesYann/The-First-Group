package com.xuejitai.algo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 基于历史时序的学业预警与审计异常检测：
 * <ul>
 *   <li>最小二乘线性趋势斜率：衡量学生成绩随学期的变化方向与速度</li>
 *   <li>加权风险评分：综合最近均分、不及格率、下降斜率，输出 0–100 风险分与等级（规则/统计模型，待试点验证）</li>
 *   <li>审计异常检测：对改分/复核事件按 (时间, 分数) 做滑动窗口，识别短时间大批量改分与跨及格线集中变化</li>
 * </ul>
 * 所有结论都是可解释的统计假设，不声称机器学习预测准确率。
 */
public final class AcademicRisk {

    private AcademicRisk() {
    }

    /** 最小二乘斜率：x 为等距学期序号（0,1,2…），y 为分数 */
    public static double slope(List<Double> ys) {
        int n = ys.size();
        if (n < 2) return 0.0;
        double sumX = 0, sumY = 0, sumXY = 0, sumXX = 0;
        for (int i = 0; i < n; i++) {
            sumX += i;
            sumY += ys.get(i);
            sumXY += i * ys.get(i);
            sumXX += i * i;
        }
        double denom = n * sumXX - sumX * sumX;
        return denom == 0 ? 0.0 : (n * sumXY - sumX * sumY) / denom;
    }

    /**
     * 风险评分：均分越低、不及格占比越高、下降越快，分数越高。
     * 返回 risk(0-100) 与 level(low/medium/high)。
     */
    public static Map<String, Object> assess(List<Double> termAverages, int failCount, int totalCount) {
        double avg = 0;
        for (double v : termAverages) avg += v;
        avg = termAverages.isEmpty() ? 0 : avg / termAverages.size();
        double trend = slope(termAverages); // 负值表示下降
        double failRate = totalCount == 0 ? 0 : failCount * 1.0 / totalCount;

        double score = 0;
        score += Math.max(0, 75 - avg) * 0.8;     // 均分低于 75 开始计分
        score += failRate * 45;                   // 不及格率
        score += Math.max(0, -trend) * 2.8;       // 下滑趋势
        score = Math.min(100, Math.max(0, Math.round(score * 10) / 10.0));
        String level = score >= 60 ? "high" : score >= 30 ? "medium" : "low";
        return CellCrdt.ApiView.of(
                "risk", score, "level", level, "trendSlope", Math.round(trend * 100) / 100.0,
                "average", Math.round(avg * 10) / 10.0, "failRate", Math.round(failRate * 100) / 100.0,
                "basis", "规则统计模型：均分+不及格率+线性下滑趋势，待试点校验");
    }

    /** 一次审计变更事件 */
    public static final class ChangeEvent {
        public final long time;
        public final String actor;
        public final boolean crossingPassLine;

        public ChangeEvent(long time, String actor, boolean crossingPassLine) {
            this.time = time;
            this.actor = actor;
            this.crossingPassLine = crossingPassLine;
        }
    }

    /**
     * 滑动窗口异常检测：窗口内事件数 >= threshold 或跨及格线变化 >= crossingThreshold 时标记异常。
     * 返回按时间排序的告警摘要。
     */
    public static List<Map<String, Object>> detectBursts(List<ChangeEvent> events,
                                                         long windowMillis, int threshold, int crossingThreshold) {
        List<ChangeEvent> sorted = new ArrayList<ChangeEvent>(events);
        Collections.sort(sorted, (a, b) -> Long.compare(a.time, b.time));
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        int left = 0;
        for (int right = 0; right < sorted.size(); right++) {
            while (sorted.get(right).time - sorted.get(left).time > windowMillis) left++;
            int count = right - left + 1;
            int crossings = 0;
            Map<String, Integer> actors = new LinkedHashMap<String, Integer>();
            for (int i = left; i <= right; i++) {
                ChangeEvent e = sorted.get(i);
                if (e.crossingPassLine) crossings++;
                actors.put(e.actor, actors.containsKey(e.actor) ? actors.get(e.actor) + 1 : 1);
            }
            if (count >= threshold || crossings >= crossingThreshold) {
                // 同一窗口起点只保留一条告警，但随右边界推进更新为窗口峰值
                Map<String, Object> alert = CellCrdt.ApiView.of("windowStart", sorted.get(left).time,
                        "windowEnd", sorted.get(right).time, "events", count,
                        "crossings", crossings, "actors", actors.size(),
                        "reason", count >= threshold ? "短时间大批量改分" : "跨及格线集中变化");
                if (!out.isEmpty() && ((Number) out.get(out.size() - 1).get("windowStart")).longValue() == sorted.get(left).time) {
                    out.set(out.size() - 1, alert);
                } else {
                    out.add(alert);
                }
            }
        }
        return out;
    }
}
