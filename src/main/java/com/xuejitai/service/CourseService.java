package com.xuejitai.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.Stats;
import com.xuejitai.config.AuthContext;
import com.xuejitai.entity.Batch;
import com.xuejitai.entity.Course;
import com.xuejitai.entity.Grade;
import com.xuejitai.mapper.BatchMapper;
import com.xuejitai.mapper.CourseMapper;
import com.xuejitai.mapper.GradeMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 课程与批次统计。课程列表、首页概览、课程级统计都走这里，保证口径一致。 */
@Service
public class CourseService {

    private final CourseMapper courseMapper;
    private final BatchMapper batchMapper;
    private final GradeMapper gradeMapper;
    private final ChangeService changeService;

    public CourseService(CourseMapper courseMapper, BatchMapper batchMapper, GradeMapper gradeMapper,
                         ChangeService changeService) {
        this.courseMapper = courseMapper;
        this.batchMapper = batchMapper;
        this.gradeMapper = gradeMapper;
        this.changeService = changeService;
    }

    public List<Map<String, Object>> list() {
        List<Course> courses = courseMapper.selectList(new QueryWrapper<Course>().eq("teacher_no", AuthContext.username()).orderByAsc("code"));
        List<Batch> batches = courses.isEmpty() ? java.util.Collections.emptyList() : batchMapper.selectList(new QueryWrapper<Batch>()
                .in("course_id", courses.stream().map(Course::getId).collect(java.util.stream.Collectors.toList())).orderByAsc("class_id").orderByAsc("class_name"));
        Map<Long, List<Grade>> gradesByBatch = gradesByBatchIds(batches);

        Map<Long, List<Batch>> batchesByCourse = new LinkedHashMap<Long, List<Batch>>();
        for (Batch b : batches) {
            List<Batch> list = batchesByCourse.get(b.getCourseId());
            if (list == null) {
                batchesByCourse.put(b.getCourseId(), list = new ArrayList<Batch>());
            }
            list.add(b);
        }

        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Course c : courses) {
            out.add(courseView(c, batchesByCourse.get(c.getId()), gradesByBatch));
        }
        return out;
    }

    public Map<String, Object> detail(String code) {
        Course c = requireCourse(code);
        List<Batch> batches = batchMapper.selectList(
                new QueryWrapper<Batch>().eq("course_id", c.getId()).orderByAsc("class_id").orderByAsc("class_name"));
        // 只取本课程批次的成绩，不再加载全库成绩
        Map<Long, List<Grade>> gradesByBatch = gradesByBatchIds(batches);
        return ApiResponse.map("code", c.getCode(), "name", c.getName(),
                "tone", c.getTone(), "teacher", AuthContext.displayName(),
                "batches", batchViews(batches, gradesByBatch));
    }

    @Transactional
    public Map<String, Object> create(String code, String name) {
        String cleanCode = code == null ? "" : code.trim().toUpperCase();
        String cleanName = name == null ? "" : name.trim();
        if (cleanCode.isEmpty() || cleanName.isEmpty()) {
            throw ApiException.badRequest("课程代码与名称都必填");
        }
        if (cleanName.length() > 80) {
            throw ApiException.badRequest("课程名称不能超过 80 个字");
        }
        if (!cleanCode.matches("[A-Z]{2,4}\\d{2,4}")) {
            throw ApiException.badRequest("课程代码格式如 CS105（2–4 位字母 + 2–4 位数字）");
        }
        if (courseMapper.selectCount(new QueryWrapper<Course>().eq("code", cleanCode)) > 0) {
            throw ApiException.conflict("COURSE_CODE_EXISTS", "课程代码 " + cleanCode + " 已存在");
        }
        Course c = new Course();
        c.setCode(cleanCode);
        c.setName(cleanName);
        c.setTone("sky");
        c.setTeacherNo(com.xuejitai.config.AuthContext.username());
        try {
            courseMapper.insert(c);
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw ApiException.conflict("COURSE_CODE_EXISTS", "课程代码已存在");
        }
        return ApiResponse.map("code", c.getCode(), "name", c.getName(), "tone", c.getTone(),
                "teacher", AuthContext.displayName(), "batches", new ArrayList<Object>());
    }

    /** 只改名称；课程代码是各处引用的键（变更记录、学生历史学期），不允许修改 */
    @Transactional
    public Map<String, Object> rename(String code, String name) {
        Course c = requireCourse(code);
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) {
            throw ApiException.badRequest("课程名称不能为空");
        }
        if (cleanName.length() > 80) {
            throw ApiException.badRequest("课程名称不能超过 80 个字");
        }
        String old = c.getName();
        if (!cleanName.equals(old)) {
            courseMapper.update(null, new UpdateWrapper<Course>().eq("id", c.getId()).set("name", cleanName));
            changeService.log(c.getCode(), "课程 " + c.getCode(), "课程名称 " + old + " → " + cleanName,
                    old, cleanName, "历史学期的课程名保持原样", "sky", "batch");
        }
        return ApiResponse.map("code", c.getCode(), "name", cleanName);
    }

    /** 只能删除没有任何批次的课程；有批次时须先逐个删除（批次有成绩时不允许删除） */
    @Transactional
    public Map<String, Object> delete(String code) {
        Course c = requireCourse(code);
        long batches = batchMapper.selectCount(new QueryWrapper<Batch>().eq("course_id", c.getId()));
        if (batches > 0) {
            throw ApiException.conflict("COURSE_HAS_BATCHES", "课程下还有 " + batches + " 个批次，不能删除");
        }
        courseMapper.deleteById(c.getId());
        changeService.log(c.getCode(), "课程 " + c.getCode(), "删除课程 " + c.getName(),
                c.getName(), "已删除", "课程下没有批次", "rose", "batch");
        return ApiResponse.map("deleted", true, "code", c.getCode());
    }

    /**
     * 课程 + 批次 + 成绩明细，一次返回。
     * 前端原型把成绩放在批次里渲染，这里按同样的嵌套给出，避免前端为每个批次多打一次请求。
     */
    public List<Map<String, Object>> listWithGrades() {
        List<Course> courses = courseMapper.selectList(new QueryWrapper<Course>().eq("teacher_no", AuthContext.username()).orderByAsc("code"));
        List<Batch> batches = batchMapper.selectList(
                new QueryWrapper<Batch>().orderByAsc("course_id").orderByAsc("class_id").orderByAsc("class_name"));
        Map<Long, List<Grade>> gradesByBatch = gradesByBatchIds(batches);

        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Course c : courses) {
            List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
            for (Batch b : batches) {
                if (!c.getId().equals(b.getCourseId())) {
                    continue;
                }
                List<Grade> gs = gradesByBatch.get(b.getId());
                if (gs == null) {
                    gs = new ArrayList<Grade>();
                }
                gs.sort((x, y) -> x.getStudentNo().compareTo(y.getStudentNo()));
                Map<String, Object> view = Stats.batchView(b, gs);
                List<Map<String, Object>> gradeRows = new ArrayList<Map<String, Object>>();
                for (Grade g : gs) {
                    gradeRows.add(ApiResponse.map("no", g.getStudentNo(), "name", g.getStudentName(),
                            "score", g.getScore(), "remark", g.getRemark() == null ? "" : g.getRemark()));
                }
                view.put("grades", gradeRows);
                rows.add(view);
            }
            out.add(ApiResponse.map("code", c.getCode(), "name", c.getName(), "tone", c.getTone(),
                    "teacher", AuthContext.displayName(), "batches", rows));
        }
        return out;
    }

    /** 课程级统计：未录入独立一列，0 分单独计数但计入不及格 */
    public List<Map<String, Object>> stats(String code) {
        Course c = requireCourse(code);
        List<Batch> batches = batchMapper.selectList(
                new QueryWrapper<Batch>().eq("course_id", c.getId()).orderByAsc("class_id").orderByAsc("class_name"));
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        Map<Long, List<Grade>> gradesByBatch = gradesByBatchIds(batches);
        for (Batch b : batches) {
            List<Grade> grades = gradesByBatch.getOrDefault(b.getId(), java.util.Collections.emptyList());
            int zero = 0;
            for (Grade g : grades) {
                if (g.getScore() != null && g.getScore() == 0) {
                    zero++;
                }
            }
            Map<String, Object> view = Stats.batchView(b, grades);
            view.put("zero", zero);
            out.add(view);
        }
        return out;
    }

    /* ---------------- 内部 ---------------- */

    /** 只查给定批次的成绩并按批次分组；没有批次时不发 SQL。原先三处各写一遍全表加载 + 分组。 */
    private Map<Long, List<Grade>> gradesByBatchIds(List<Batch> batches) {
        Map<Long, List<Grade>> out = new LinkedHashMap<Long, List<Grade>>();
        if (batches == null || batches.isEmpty()) {
            return out;
        }
        List<Long> ids = new ArrayList<Long>();
        for (Batch b : batches) {
            ids.add(b.getId());
        }
        for (Grade g : gradeMapper.selectList(new QueryWrapper<Grade>().in("batch_id", ids))) {
            List<Grade> list = out.get(g.getBatchId());
            if (list == null) {
                out.put(g.getBatchId(), list = new ArrayList<Grade>());
            }
            list.add(g);
        }
        return out;
    }

    private List<Map<String, Object>> batchViews(List<Batch> batches, Map<Long, List<Grade>> gradesByBatch) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Batch b : batches) {
            List<Grade> grades = gradesByBatch.get(b.getId());
            out.add(Stats.batchView(b, grades == null ? new ArrayList<Grade>() : grades));
        }
        return out;
    }

    private Map<String, Object> courseView(Course c, List<Batch> batches, Map<Long, List<Grade>> gradesByBatch) {
        return ApiResponse.map(
                "code", c.getCode(),
                "name", c.getName(),
                "tone", c.getTone(),
                "teacher", AuthContext.displayName(),
                "batches", batchViews(batches == null ? new ArrayList<Batch>() : batches, gradesByBatch));
    }

    public Course requireCourse(String code) {
        if (code == null || code.trim().isEmpty()) {
            throw ApiException.badRequest("课程代码不能为空");
        }
        Course c = courseMapper.selectOne(new QueryWrapper<Course>().eq("code", code.trim().toUpperCase()));
        if (c == null || !c.getTeacherNo().equals(AuthContext.username()) || !("teacher".equals(AuthContext.role()) || com.xuejitai.common.Guards.isAdmin())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "课程不存在");
        }
        return c;
    }
}
