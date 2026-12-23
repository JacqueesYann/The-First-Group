package com.xuejitai.algo;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * 向量时钟：为每个参与者维护逻辑计数，用于判断两个版本的因果先后或并发关系。
 * <p>
 * 用于单元格级并发合并：若 a 的时钟支配 b，则 a 是 b 的因果后继；
 * 若两者互支配不了，则判定为并发冲突，需按确定性规则裁决。
 */
public final class VectorClock {
    private final Map<String, Integer> counters = new HashMap<String, Integer>();

    public VectorClock() {
    }

    public VectorClock(VectorClock other) {
        counters.putAll(other.counters);
    }

    /** 参与者本地递增一次，返回递增后的值 */
    public int increment(String actor) {
        int next = get(actor) + 1;
        counters.put(actor, next);
        return next;
    }

    public int get(String actor) {
        Integer value = counters.get(actor);
        return value == null ? 0 : value;
    }

    /** 逐分量取最大值，构成格（join-semilattice）的最小上界 */
    public VectorClock merge(VectorClock other) {
        VectorClock out = new VectorClock(this);
        for (Map.Entry<String, Integer> e : other.counters.entrySet()) {
            if (e.getValue() > out.get(e.getKey())) {
                out.counters.put(e.getKey(), e.getValue());
            }
        }
        return out;
    }

    /** a 支配 b：所有分量 >= b，且至少一个分量 > b */
    public boolean dominates(VectorClock other) {
        boolean strictlyGreater = false;
        for (Map.Entry<String, Integer> e : other.counters.entrySet()) {
            if (get(e.getKey()) < e.getValue()) return false;
            if (get(e.getKey()) > e.getValue()) strictlyGreater = true;
        }
        for (Map.Entry<String, Integer> e : counters.entrySet()) {
            if (e.getValue() > 0 && other.get(e.getKey()) == 0) strictlyGreater = true;
        }
        return strictlyGreater;
    }

    /** 相等（含零分量） */
    public boolean sameAs(VectorClock other) {
        return counters.equals(other.counters);
    }

    /** 并发：互不支配且不相等 */
    public boolean concurrentWith(VectorClock other) {
        return !dominates(other) && !other.dominates(this) && !sameAs(other);
    }

    public Map<String, Integer> view() {
        return Collections.unmodifiableMap(counters);
    }

    @Override
    public String toString() {
        return counters.toString();
    }
}
