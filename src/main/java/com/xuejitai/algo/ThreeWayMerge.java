package com.xuejitai.algo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 服务端权威三方合并决策（base / local / server），以向量时钟和 CellCrdt 表达因果与并发。
 * <p>
 * 客户端保存遇到版本冲突时，把「打开时的原始快照 original」和「本地未保存编辑」交给服务端，
 * 服务端读取最新成绩后产出合并方案：
 * <ul>
 *   <li>可自动重放的编辑进入 retained / retainedRemarks（仅当服务端未改该单元格）；</li>
 *   <li>真正并发或身份已变的单元格进入 decisions，附带 CRDT 确定性裁决建议 crdtWinner；</li>
 *   <li>前端只做交互预览，最终保存仍经服务端版本号条件更新与审计。</li>
 * </ul>
 * 与前端原 review.js 的 reconcile 返回结构兼容，但决策权威在服务端。
 */
public final class ThreeWayMerge {

    private ThreeWayMerge() {
    }

    public static final class Result {
        public final Map<String, String> retained = new LinkedHashMap<String, String>();
        public final Map<String, String> retainedRemarks = new LinkedHashMap<String, String>();
        public final List<Map<String, Object>> decisions = new ArrayList<Map<String, Object>>();
        public int autoMerged;
        public int conflicts;

        Result(int autoMerged, int conflicts) {
            this.autoMerged = autoMerged;
            this.conflicts = conflicts;
        }
    }

    private static String norm(Object v) {
        if (v == null) return "";
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? "" : s;
    }

    private static String val(Map<?, ?> row, String field) {
        if (row == null) return "";
        Object v = row.get(field);
        return v == null ? "" : String.valueOf(v);
    }

    private static VectorClock clock(String actor, int times) {
        VectorClock vc = new VectorClock();
        for (int i = 0; i < times; i++) vc.increment(actor);
        return vc;
    }

    /**
     * @param original    客户端打开批次时的成绩快照（含 no/name/score/remark）
     * @param localScores 本地未保存分数编辑，学号 -> 输入值
     * @param localRemarks 本地未保存备注编辑，学号 -> 输入值
     * @param latest      服务端最新成绩行
     * @param locked      服务端批次是否已确认公布
     */
    public static Result reconcile(List<Map<String, Object>> original,
                                   Map<String, String> localScores,
                                   Map<String, String> localRemarks,
                                   List<Map<String, Object>> latest,
                                   boolean locked) {
        Map<String, Map<String, Object>> base = new LinkedHashMap<String, Map<String, Object>>();
        for (Map<String, Object> row : original) base.put(val(row, "no"), row);
        Map<String, Map<String, Object>> current = new LinkedHashMap<String, Map<String, Object>>();
        for (Map<String, Object> row : latest) current.put(val(row, "no"), row);

        Result result = new Result(0, 0);
        int auto = 0;
        auto += reconcileField(base, current, localScores, locked, "score", result.retained, result.decisions);
        auto += reconcileField(base, current, localRemarks, locked, "remark", result.retainedRemarks, result.decisions);
        result.autoMerged = auto;
        result.conflicts = result.decisions.size();
        return result;
    }

    /** 单字段三方合并；返回自动合并数量 */
    private static int reconcileField(Map<String, Map<String, Object>> base,
                                      Map<String, Map<String, Object>> current,
                                      Map<String, String> edits,
                                      boolean locked,
                                      String field,
                                      Map<String, String> retained,
                                      List<Map<String, Object>> decisions) {
        int auto = 0;
        for (Map.Entry<String, String> e : edits.entrySet()) {
            String no = e.getKey();
            String local = norm(e.getValue());
            Map<String, Object> old = base.get(no);
            Map<String, Object> remote = current.get(no);
            String reason = "";
            if (remote == null) reason = "已移出";
            else if (old != null && !val(old, "name").equals(val(remote, "name"))) reason = "姓名变更";
            else if (locked) reason = "已公布";

            String before = val(old, field);
            String server = val(remote, field);
            if (reason.isEmpty() && local.equals(server)) continue;

            // 向量时钟：local 在 base 上递增客户端计数；server 若改过该字段则再递增服务端计数。
            // 服务端未改该字段时 localCell 严格支配 serverCell -> 可自动重放；
            // 双方都改过则并发，进入 decisions 并给出 CellCrdt 确定性裁决建议。
            CellCrdt.Cell localCell = new CellCrdt.Cell(no, field, local, clock("client", 2), "client", 0);
            CellCrdt.Cell serverCell = new CellCrdt.Cell(no, field, server,
                    server.equals(before) ? clock("client", 1) : clock("client", 1).merge(clock("server", 1)),
                    "server", 0);

            if (reason.isEmpty() && localCell.clock.dominates(serverCell.clock)) {
                retained.put(no, e.getValue());
                auto++;
                continue;
            }
            Map<String, Object> d = CellCrdt.ApiView.of(
                    "field", field, "no", no, "name", old == null ? "" : val(old, "name"),
                    "before", before, "local", local, "server", server, "reason", reason, "choice", "");
            if (reason.isEmpty() && !local.equals(server) && localCell.clock.concurrentWith(serverCell.clock)) {
                d.put("crdtWinner", CellCrdt.merge(localCell, serverCell).value);
            }
            decisions.add(d);
        }
        return auto;
    }
}
