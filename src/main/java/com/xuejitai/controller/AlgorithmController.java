package com.xuejitai.controller;

import com.xuejitai.algo.AcademicRisk;
import com.xuejitai.algo.AdvancedStats;
import com.xuejitai.algo.Allocation;
import com.xuejitai.algo.CellCrdt;
import com.xuejitai.algo.CsvCleaner;
import com.xuejitai.algo.VectorClock;
import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.Guards;
import com.xuejitai.common.ScoreUtil;
import com.xuejitai.config.AuthContext;
import com.xuejitai.service.BatchService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static com.xuejitai.common.ApiResponse.map;

/**
 * 算法能力接口：把五个算法方向落到真实数据与可复测输入上。
 * 所有接口均为只读计算或纯算法求解，不改动业务数据，权限按角色隔离。
 */
@RestController
@RequestMapping("/api/algo")
public class AlgorithmController {
    private final JdbcTemplate db;
    private final BatchService batches;

    public AlgorithmController(JdbcTemplate db, BatchService batches) {
        this.db = db;
        this.batches = batches;
    }

    /** 方向 2：批次成绩统计升级（并列排名、分位数、标准差、Z-score、动态等级） */
    @GetMapping("/stats")
    public ApiResponse stats(@RequestParam String code, @RequestParam String klass) {
        Guards.teacher();
        Map<String, Object> detail = batches.detail(code, klass);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> grades = (List<Map<String, Object>>) detail.get("grades");
        List<Integer> valid = new ArrayList<Integer>();
        List<String> nos = new ArrayList<String>();
        for (Map<String, Object> g : grades) {
            Object s = g.get("score");
            if (s instanceof Number && ScoreUtil.isValid(((Number) s).intValue())) {
                valid.add(((Number) s).intValue());
                nos.add(String.valueOf(g.get("no")));
            }
        }
        Map<String, Object> moments = AdvancedStats.moments(valid);
        List<Integer> comp = AdvancedStats.ranks(valid, "competition");
        List<Integer> dense = AdvancedStats.ranks(valid, "dense");
        List<Double> z = AdvancedStats.zScores(valid);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        double mean = moments.containsKey("mean") ? ((Number) moments.get("mean")).doubleValue() : 0;
        double std = moments.containsKey("stdDev") ? ((Number) moments.get("stdDev")).doubleValue() : 0;
        for (int i = 0; i < valid.size(); i++) {
            rows.add(map("no", nos.get(i), "score", valid.get(i),
                    "competitionRank", comp.get(i), "denseRank", dense.get(i),
                    "zScore", z.get(i), "dynamicGrade", AdvancedStats.dynamicGrade(valid.get(i), mean, std)));
        }
        return ApiResponse.ok(map("moments", moments, "rows", rows));
    }

    /** 方向 1：单元格级 CRDT 合并（接收带向量时钟的单元格版本，返回收敛结果与冲突） */
    @PostMapping("/cell-merge")
    public ApiResponse cellMerge(@RequestBody Map<String, Object> body) {
        Guards.teacher();
        List<CellCrdt.Cell> left = parseCells(body.get("left"));
        List<CellCrdt.Cell> right = parseCells(body.get("right"));
        Map<String, CellCrdt.Cell> a = new LinkedHashMap<String, CellCrdt.Cell>();
        Map<String, CellCrdt.Cell> b = new LinkedHashMap<String, CellCrdt.Cell>();
        for (CellCrdt.Cell c : left) a.put(CellCrdt.key(c.no, c.field), c);
        for (CellCrdt.Cell c : right) b.put(CellCrdt.key(c.no, c.field), c);
        Map<String, CellCrdt.Cell> merged = CellCrdt.mergeAll(a, b);
        List<Map<String, Object>> conflicts = new ArrayList<Map<String, Object>>();
        for (String key : a.keySet()) {
            CellCrdt.Cell x = a.get(key), y = b.get(key);
            if (CellCrdt.isConflict(x, y)) {
                conflicts.add(map("no", x.no, "field", x.field, "left", x.value, "right", y.value));
            }
        }
        List<Map<String, Object>> values = new ArrayList<Map<String, Object>>();
        for (CellCrdt.Cell c : merged.values()) values.add(c.toMap());
        return ApiResponse.ok(map("merged", values, "conflicts", conflicts));
    }

    private List<CellCrdt.Cell> parseCells(Object raw) {
        List<CellCrdt.Cell> out = new ArrayList<CellCrdt.Cell>();
        if (!(raw instanceof List)) return out;
        for (Object item : (List<?>) raw) {
            if (!(item instanceof Map)) continue;
            Map<?, ?> m = (Map<?, ?>) item;
            String no = String.valueOf(m.get("no"));
            String field = Objects.toString(m.get("field"), "score");
            if (!"score".equals(field) && !"remark".equals(field)) {
                throw ApiException.badRequest("单元格字段仅支持 score 或 remark");
            }
            String value = m.get("value") == null ? null : String.valueOf(m.get("value"));
            String actor = Objects.toString(m.get("actor"), "unknown");
            VectorClock vc = new VectorClock();
            Object clock = m.get("clock");
            if (clock instanceof Map) {
                for (Map.Entry<?, ?> e : ((Map<?, ?>) clock).entrySet()) {
                    int n = e.getValue() instanceof Number ? ((Number) e.getValue()).intValue() : 0;
                    for (int i = 0; i < n; i++) vc.increment(String.valueOf(e.getKey()));
                }
            }
            long wall = m.get("wallClock") instanceof Number ? ((Number) m.get("wallClock")).longValue() : 0;
            out.add(new CellCrdt.Cell(no, field, value, vc, actor, wall));
        }
        return out;
    }

    /** 方向 3：CSV 智能建议（模糊列映射、近似姓名建议、IQR 离群提示，只读不改写） */
    @PostMapping("/csv-analyze")
    public ApiResponse csvAnalyze(@RequestBody Map<String, Object> body) {
        Guards.teacher();
        Object rawRows = body.get("rows");
        if (!(rawRows instanceof List) || ((List<?>) rawRows).isEmpty()) {
            throw ApiException.badRequest("请提供 CSV 行数据");
        }
        List<?> rows = (List<?>) rawRows;
        List<String> header = new ArrayList<String>();
        Object first = rows.get(0);
        if (first instanceof List) {
            for (Object h : (List<?>) first) header.add(String.valueOf(h));
        }
        Map<String, Object> columns = CsvCleaner.detectColumns(header);
        List<Integer> scores = new ArrayList<Integer>();
        List<String> nos = new ArrayList<String>();
        for (int i = 1; i < rows.size(); i++) {
            Object row = rows.get(i);
            if (!(row instanceof List)) continue;
            List<?> cols = (List<?>) row;
            int scoreIdx = ((Number) columns.get("成绩")).intValue();
            int noIdx = ((Number) columns.get("学号")).intValue();
            nos.add(scoreIdx >= 0 && scoreIdx < cols.size() && noIdx >= 0 && noIdx < cols.size()
                    ? String.valueOf(cols.get(noIdx)) : "");
            String raw = scoreIdx >= 0 && scoreIdx < cols.size() ? String.valueOf(cols.get(scoreIdx)).trim() : "";
            scores.add(raw.matches("[0-9]{1,3}") && Integer.parseInt(raw) <= 100 ? Integer.parseInt(raw) : null);
        }
        return ApiResponse.ok(map("columns", columns, "outliers", CsvCleaner.outlierScores(scores, nos)));
    }

    /** 方向 4：学业风险趋势（基于本人/本班各学期已公布成绩，规则统计模型） */
    @GetMapping("/risk")
    public ApiResponse risk() {
        String user = AuthContext.username();
        boolean student = "student".equals(AuthContext.role());
        if (!student) Guards.teacher();
        String sql = "select b.semester_id,avg(g.score*1.0) as avg_score,"
                + "sum(case when g.score<60 then 1 else 0 end) as failed,count(*) as total"
                + " from t_grade g join t_batch b on b.id=g.batch_id join t_course c on c.id=b.course_id"
                + " where b.status='confirmed' and g.score is not null and "
                + (student ? "g.student_no=?" : "c.teacher_no=?")
                + " group by b.semester_id order by b.semester_id asc";
        List<Map<String, Object>> rows = db.queryForList(sql, user);
        List<Double> averages = new ArrayList<Double>();
        int failed = 0, total = 0;
        for (Map<String, Object> r : rows) {
            averages.add(((Number) r.get("avg_score")).doubleValue());
            failed += ((Number) r.get("failed")).intValue();
            total += ((Number) r.get("total")).intValue();
        }
        return ApiResponse.ok(map("assessment", AcademicRisk.assess(averages, failed, total), "terms", rows));
    }

    /** 方向 5：约束求解（区间图最小资源数 + 回溯图着色排课） */
    @PostMapping("/schedule")
    public ApiResponse schedule(@RequestBody Map<String, Object> body) {
        Guards.teacher();
        Object raw = body.get("intervals");
        if (!(raw instanceof List)) throw ApiException.badRequest("请提供时间区间");
        List<int[]> intervals = new ArrayList<int[]>();
        for (Object item : (List<?>) raw) {
            if (!(item instanceof List) || ((List<?>) item).size() != 2) continue;
            List<?> iv = (List<?>) item;
            intervals.add(new int[]{((Number) iv.get(0)).intValue(), ((Number) iv.get(1)).intValue()});
        }
        int rooms = Allocation.minRooms(intervals);
        boolean[][] conflict = new boolean[intervals.size()][intervals.size()];
        for (int i = 0; i < intervals.size(); i++) {
            for (int j = i + 1; j < intervals.size(); j++) {
                boolean overlap = intervals.get(i)[0] < intervals.get(j)[1]
                        && intervals.get(j)[0] < intervals.get(i)[1];
                conflict[i][j] = conflict[j][i] = overlap;
            }
        }
        int[] slots = Allocation.solveSchedule(conflict, Math.max(1, rooms));
        return ApiResponse.ok(map("minRooms", rooms,
                "slots", slots == null ? Arrays.asList() : toList(slots)));
    }

    private List<Integer> toList(int[] arr) {
        List<Integer> out = new ArrayList<Integer>(arr.length);
        for (int v : arr) out.add(v);
        return out;
    }
}
