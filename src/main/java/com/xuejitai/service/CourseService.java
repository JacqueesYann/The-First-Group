package com.xuejitai.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.Stats;
import com.xuejitai.entity.Batch;
import com.xuejitai.entity.Course;
import com.xuejitai.entity.Grade;
import com.xuejitai.entity.User;
import com.xuejitai.mapper.BatchMapper;
import com.xuejitai.mapper.CourseMapper;
import com.xuejitai.mapper.GradeMapper;
import com.xuejitai.mapper.UserMapper;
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
    private final UserMapper userMapper;
    private final ClassService classService;

    public CourseService(CourseMapper courseMapper, BatchMapper batchMapper, GradeMapper gradeMapper,
                         UserMapper userMapper, ClassService classService) {
        this.courseMapper = courseMapper;
        this.batchMapper = batchMapper;
        this.gradeMapper = gradeMapper;
        this.userMapper = userMapper;
        this.classService = classService;
    }

    public List<Map<String, Object>> list() {
        List<Course> courses = courseMapper.selectList(new QueryWrapper<Course>().orderByAsc("code"));
        List<Batch> batches = batchMapper.selectList(new QueryWrapper<Batch>().orderByAsc("class_id").orderByAsc("class_name"));
        List<Grade> grades = gradeMapper.selectList(null);

        Map<Long, List<Grade>> gradesByBatch = new LinkedHashMap<Long, List<Grade>>();
        for (Grade g : grades) {
            List<Grade> list = gradesByBatch.get(g.getBatchId());
            if (list == null) {
                gradesByBatch.put(g.getBatchId(), list = new ArrayList<Grade>());
            }
            list.add(g);
        }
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
        List<Grade> grades = gradeMapper.selectList(null);
        Map<Long, List<Grade>> gradesByBatch = new LinkedHashMap<Long, List<Grade>>();
        for (Grade g : grades) {
            List<Grade> list = gradesByBatch.get(g.getBatchId());
            if (list == null) {
                gradesByBatch.put(g.getBatchId(), list = new ArrayList<Grade>());
            }
            list.add(g);
        }
        return ApiResponse.map("code", c.getCode(), "name", c.getName(),
                "tone", c.getTone(), "teacher", teacherName(c.getTeacherNo()),
                "batches", batchViews(batches, gradesByBatch));
    }

    @Transactional
    public Map<String, Object> create(String code, String name) {
        String cleanCode = code == null ? "" : code.trim().toUpperCase();
        String cleanName = name == null ? "" : name.trim();
        if (cleanCode.isEmpty() || cleanName.isEmpty()) {
            throw ApiException.badRequest("课程代码与名称都必填");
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
        courseMapper.insert(c);
        return ApiResponse.map("code", c.getCode(), "name", c.getName(), "tone", c.getTone(),
                "teacher", teacherName(c.getTeacherNo()), "batches", new ArrayList<Object>());
    }

    /**
     * 课程 + 批次 + 成绩明细，一次返回。
     * 前端原型把成绩放在批次里渲染，这里按同样的嵌套给出，避免前端为每个批次多打一次请求。
     */
    public List<Map<String, Object>> listWithGrades() {
        List<Course> courses = courseMapper.selectList(new QueryWrapper<Course>().orderByAsc("code"));
        List<Batch> batches = batchMapper.selectList(
                new QueryWrapper<Batch>().orderByAsc("course_id").orderByAsc("class_id").orderByAsc("class_name"));
        List<Grade> grades = gradeMapper.selectList(null);

        Map<Long, List<Grade>> gradesByBatch = new LinkedHashMap<Long, List<Grade>>();
        for (Grade g : grades) {
            List<Grade> list = gradesByBatch.get(g.getBatchId());
            if (list == null) {
                gradesByBatch.put(g.getBatchId(), list = new ArrayList<Grade>());
            }
            list.add(g);
        }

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
                            "score", g.getScore()));
                }
                view.put("grades", gradeRows);
                rows.add(view);
            }
            out.add(ApiResponse.map("code", c.getCode(), "name", c.getName(), "tone", c.getTone(),
                    "teacher", teacherName(c.getTeacherNo()), "batches", rows));
        }
        return out;
    }

    /** 课程级统计：未录入独立一列，0 分单独计数但计入不及格 */
    public List<Map<String, Object>> stats(String code) {
        Course c = requireCourse(code);
        List<Batch> batches = batchMapper.selectList(
                new QueryWrapper<Batch>().eq("course_id", c.getId()).orderByAsc("class_id").orderByAsc("class_name"));
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Batch b : batches) {
            List<Grade> grades = gradeMapper.selectList(new QueryWrapper<Grade>().eq("batch_id", b.getId()));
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
                "teacher", teacherName(c.getTeacherNo()),
                "batches", batchViews(batches == null ? new ArrayList<Batch>() : batches, gradesByBatch));
    }

    private String teacherName(String teacherNo) {
        if (teacherNo == null) {
            return "";
        }
        User u = userMapper.selectOne(new QueryWrapper<User>().eq("username", teacherNo));
        return u == null ? teacherNo : u.getDisplayName();
    }

    public Course requireCourse(String code) {
        if (code == null || code.trim().isEmpty()) {
            throw ApiException.badRequest("课程代码不能为空");
        }
        Course c = courseMapper.selectOne(new QueryWrapper<Course>().eq("code", code.trim().toUpperCase()));
        if (c == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "课程不存在");
        }
        return c;
    }
}
