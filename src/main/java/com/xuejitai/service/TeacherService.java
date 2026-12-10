package com.xuejitai.service;

import com.xuejitai.common.ApiResponse;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 教师首页聚合：KPI、课程批次树、待办、最近变更。数字全部由批次实时聚合，不存冗余统计表。 */
@Service
public class TeacherService {

    private final CourseService courseService;
    private final ChangeService changeService;
    private final ClassService classService;

    public TeacherService(CourseService courseService, ChangeService changeService, ClassService classService) {
        this.courseService = courseService;
        this.changeService = changeService;
        this.classService = classService;
    }

    /** 前端一次性取数：班级+名单、课程+批次+成绩、变更、无归属成员 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> bootstrap() {
        List<Map<String, Object>> classes = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : (List<Map<String, Object>>) classService.list().get("classes")) {
            String name = (String) row.get("name");
            Map<String, Object> roster = classService.roster(name);
            List<Map<String, Object>> students = new ArrayList<Map<String, Object>>();
            for (Map<String, Object> s : (List<Map<String, Object>>) roster.get("students")) {
                students.add(ApiResponse.map("no", s.get("no"), "name", s.get("name"),
                        "klass", s.get("klass"), "accountStatus", s.get("accountStatus"),
                        "enrollYear", s.get("enrollYear"), "major", s.get("major"),
                        "status", s.get("status"), "statusLabel", s.get("statusLabel"),
                        "statusUpdatedAt", s.get("statusUpdatedAt")));
            }
            classes.add(ApiResponse.map("id", String.valueOf(row.get("id")), "name", name, "tone", row.get("tone"),
                    "count", row.get("studentCount"), "students", students));
        }
        return ApiResponse.map(
                "classes", classes,
                "courses", courseService.listWithGrades(),
                "changes", changeService.recent(null, 20),
                "statusChanges", classService.statusChanges(null, 50),
                "unassigned", classService.unassigned());
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> overview() {
        List<Map<String, Object>> courses = courseService.list();

        int batchCount = 0;
        int confirmed = 0;
        int missing = 0;
        int fail = 0;
        List<Map<String, Object>> todos = new ArrayList<Map<String, Object>>();

        for (Map<String, Object> course : courses) {
            String code = (String) course.get("code");
            List<Map<String, Object>> batches = (List<Map<String, Object>>) course.get("batches");
            for (Map<String, Object> batch : batches) {
                batchCount++;
                String status = (String) batch.get("status");
                int bMissing = (Integer) batch.get("missing");
                int bFail = (Integer) batch.get("fail");
                int total = (Integer) batch.get("total");
                missing += bMissing;
                fail += bFail;
                if ("confirmed".equals(status)) {
                    confirmed++;
                } else if ("empty".equals(status)) {
                    todos.add(ApiResponse.map("title", code + " × " + batch.get("klass"),
                            "text", "该班暂无学生，先去加课程成员", "action", "加成员",
                            "course", code, "kind", "empty", "rank", 0));
                } else if (bMissing > 0) {
                    boolean all = bMissing == total;
                    todos.add(ApiResponse.map("title", code + " × " + batch.get("klass"),
                            "text", all ? "全班 " + total + " 人均未录入" : "还有 " + bMissing + " 人未录入",
                            "action", "去录入", "course", code, "kind", "missing",
                            "rank", (all ? 1000 : 0) + bMissing));
                }
            }
        }
        todos.sort((a, b) -> ((Integer) b.get("rank")) - ((Integer) a.get("rank")));
        List<Map<String, Object>> topTodos = todos.size() > 3 ? todos.subList(0, 3) : todos;

        Map<String, Object> kpi = ApiResponse.map(
                "courses", courses.size(),
                "batches", batchCount,
                "confirmed", confirmed,
                "missing", missing,
                "fail", fail);

        return ApiResponse.map("kpi", kpi, "courses", courses, "todos", new ArrayList<Object>(topTodos),
                "changes", changeService.recent(null, 4));
    }
}
