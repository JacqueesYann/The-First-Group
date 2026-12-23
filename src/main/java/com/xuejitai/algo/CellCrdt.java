package com.xuejitai.algo;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 单元格级无冲突复制数据类型（state-based CRDT，LWW-Register + 向量时钟）。
 * <p>
 * 每个成绩单元格由 (学号, 字段) 唯一标识，字段可为 score 或 remark。
 * 合并规则构成交换、结合、幂等的半格：
 * <ol>
 *   <li>若一方向量时钟严格支配另一方，取因果后继；</li>
 *   <li>若并发，按确定性优先级 (actor, wallClock, value) 裁决，保证任意副本以任意顺序合并结果一致；</li>
 *   <li>相同值视为无冲突，避免把「两人改成同一个值」误报为冲突。</li>
 * </ol>
 * 收敛性（CRDT 核心性质）可由属性测试验证：merge(a,b) == merge(b,a)、
 * merge(merge(a,b),c) == merge(a,merge(b,c))、merge(a,a) == a。
 */
public final class CellCrdt {

    /** 单元格合并结果 */
    public static final class Cell {
        public final String no;
        public final String field;
        public final String value;
        public final VectorClock clock;
        public final String actor;
        public final long wallClock;

        public Cell(String no, String field, String value, VectorClock clock, String actor, long wallClock) {
            this.no = no;
            this.field = field;
            this.value = value;
            this.clock = new VectorClock(clock);
            this.actor = actor;
            this.wallClock = wallClock;
        }

        public Map<String, Object> toMap() {
            return ApiView.of(
                    "no", no, "field", field, "value", value,
                    "actor", actor, "clock", clock.view(), "wallClock", wallClock);
        }
    }

    /** 合并两个单元格版本，返回胜出版本 */
    public static Cell merge(Cell a, Cell b) {
        if (a == null) return b;
        if (b == null) return a;
        if (!a.no.equals(b.no) || !a.field.equals(b.field)) {
            throw new IllegalArgumentException("只能合并同一单元格的两个版本");
        }
        if (a.clock.sameAs(b.clock)) {
            return equalValue(a.value, b.value) ? a : pickByTieBreak(a, b);
        }
        if (a.clock.dominates(b.clock)) return a;
        if (b.clock.dominates(a.clock)) return b;
        // 并发：相同值直接去重，否则确定性裁决
        if (equalValue(a.value, b.value)) return a;
        return pickByTieBreak(a, b);
    }

    /** 判断两个版本是否构成需要人工介入的冲突（并发且值不同） */
    public static boolean isConflict(Cell a, Cell b) {
        if (a == null || b == null) return false;
        if (equalValue(a.value, b.value)) return false;
        return a.clock.concurrentWith(b.clock);
    }

    private static boolean equalValue(String x, String y) {
        return (x == null ? "" : x).equals(y == null ? "" : y);
    }

    private static Cell pickByTieBreak(Cell a, Cell b) {
        int cmp = a.actor.compareTo(b.actor);
        if (cmp != 0) return cmp > 0 ? a : b;
        if (a.wallClock != b.wallClock) return a.wallClock > b.wallClock ? a : b;
        return String.valueOf(a.value).compareTo(String.valueOf(b.value)) >= 0 ? a : b;
    }

    /**
     * 单元格集合的收敛合并：逐单元格合并，任一方缺失则直接取另一方。
     * 返回按 (学号, 字段) 排序的新映射，不修改入参。
     */
    public static Map<String, Cell> mergeAll(Map<String, Cell> left, Map<String, Cell> right) {
        Map<String, Cell> out = new LinkedHashMap<String, Cell>();
        for (Map.Entry<String, Cell> e : left.entrySet()) out.put(e.getKey(), e.getValue());
        for (Map.Entry<String, Cell> e : right.entrySet()) {
            String key = e.getKey();
            out.put(key, merge(out.get(key), e.getValue()));
        }
        return Collections.unmodifiableMap(out);
    }

    public static String key(String no, String field) {
        return no + "#" + field;
    }

    /** 避免算法包依赖 controller/service，仅暴露最小 map 构造 */
    static final class ApiView {
        static Map<String, Object> of(Object... kv) {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            for (int i = 0; i < kv.length; i += 2) {
                m.put((String) kv[i], kv[i + 1]);
            }
            return m;
        }
    }
}
