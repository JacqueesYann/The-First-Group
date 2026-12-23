package com.xuejitai.algo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 选课 / 考场 / 排课约束求解：
 * <ul>
 *   <li>Gale–Shapley 稳定匹配（带容量）：学生按志愿申请课程，课程按容量与偏好录取，
 *       保证不存在「学生更想要且课程也更喜欢该生」的不稳定对</li>
 *   <li>区间图着色（扫描线）：求最少考场/时段数，等于最大同时重叠区间数</li>
 *   <li>回溯 CSP（图着色 + 剪枝）：为存在冲突的考试分配互不冲突的时段</li>
 * </ul>
 * 面向项目已有 t_offering / t_exam / t_elective 的数据形态，可独立验证。
 */
public final class Allocation {

    private Allocation() {
    }

    /** 稳定匹配：studentPrefs 学生->课程优先级列表；coursePrefs 课程->学生优先级列表；capacity 课程容量 */
    public static Map<String, List<String>> galeShapley(Map<String, List<String>> studentPrefs,
                                                          Map<String, List<String>> coursePrefs,
                                                          Map<String, Integer> capacity) {
        Map<String, List<String>> accepted = new LinkedHashMap<String, List<String>>();
        for (String course : capacity.keySet()) accepted.put(course, new ArrayList<String>());
        Map<String, Integer> nextChoice = new HashMap<String, Integer>();
        List<String> freeStudents = new ArrayList<String>(studentPrefs.keySet());
        Collections.sort(freeStudents);

        int guard = 0;
        int maxSteps = studentPrefs.size() * 10 + 100;
        while (!freeStudents.isEmpty() && guard++ < maxSteps) {
            String student = freeStudents.remove(0);
            List<String> prefs = studentPrefs.get(student);
            int idx = nextChoice.containsKey(student) ? nextChoice.get(student) : 0;
            if (prefs == null || idx >= prefs.size()) continue;
            nextChoice.put(student, idx + 1);
            String course = prefs.get(idx);
            if (!capacity.containsKey(course)) {
                freeStudents.add(student);
                continue;
            }
            List<String> held = accepted.get(course);
            List<String> rank = coursePrefs.get(course);
            held.add(student);
            held.sort((a, b) -> Integer.compare(rankIndex(rank, a), rankIndex(rank, b)));
            int cap = capacity.get(course);
            while (held.size() > cap) {
                String rejected = held.remove(held.size() - 1);
                freeStudents.add(rejected);
            }
        }
        return accepted;
    }

    private static int rankIndex(List<String> rank, String item) {
        if (rank == null) return Integer.MAX_VALUE;
        int i = rank.indexOf(item);
        return i < 0 ? Integer.MAX_VALUE : i;
    }

    /** 区间 [start,end) 的最少资源数（扫描线），同时返回最大重叠数 */
    public static int minRooms(List<int[]> intervals) {
        List<int[]> events = new ArrayList<int[]>();
        for (int[] iv : intervals) {
            events.add(new int[]{iv[0], 1});
            events.add(new int[]{iv[1], -1});
        }
        events.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
        int active = 0, peak = 0;
        for (int[] e : events) {
            active += e[1];
            if (active > peak) peak = active;
        }
        return peak;
    }

    /**
     * 回溯 CSP：为任务分配时段，冲突矩阵 conflict[i][j]=true 表示两项不能同时段。
     * 返回每项任务的时段编号（从 0 起）；无解返回 null。
     */
    public static int[] solveSchedule(boolean[][] conflict, int maxSlots) {
        int n = conflict.length;
        int[] assignment = new int[n];
        Arrays.fill(assignment, -1);
        return backtrack(conflict, maxSlots, assignment, 0) ? assignment : null;
    }

    private static boolean backtrack(boolean[][] conflict, int maxSlots, int[] assignment, int idx) {
        if (idx == assignment.length) return true;
        for (int slot = 0; slot < maxSlots; slot++) {
            boolean ok = true;
            for (int prev = 0; prev < idx; prev++) {
                if (assignment[prev] == slot && conflict[idx][prev]) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                assignment[idx] = slot;
                if (backtrack(conflict, maxSlots, assignment, idx + 1)) return true;
                assignment[idx] = -1;
            }
        }
        return false;
    }
}
