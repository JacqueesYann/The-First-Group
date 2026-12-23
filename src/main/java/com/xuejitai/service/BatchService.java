package com.xuejitai.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.ScoreUtil;
import com.xuejitai.common.Stats;
import com.xuejitai.dto.GradeItem;
import com.xuejitai.dto.SaveGradesRequest;
import com.xuejitai.entity.Batch;
import com.xuejitai.entity.Clazz;
import com.xuejitai.entity.Course;
import com.xuejitai.entity.Grade;
import com.xuejitai.entity.GradeReview;
import com.xuejitai.entity.Student;
import com.xuejitai.entity.User;
import com.xuejitai.mapper.BatchMapper;
import com.xuejitai.mapper.GradeMapper;
import com.xuejitai.mapper.SemesterMapper;
import com.xuejitai.entity.Semester;
import com.xuejitai.mapper.StudentMapper;
import com.xuejitai.mapper.UserMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 批次（课程 × 班级）与成绩。
 *
 * 这里集中了全部成绩相关的业务红线：
 *  - 已确认批次只读（改分、移出成员都拒绝）
 *  - 保存要带版本号，落后即拒绝覆盖（并发冲突）
 *  - 非法值逐条点名，不合法的输入不会写库
 *  - 阶段性保存不等于公布，只有 confirm 才改 status
 *  - 已确认批次加成员 → 自动退回草稿
 */
@Service
public class BatchService {
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate approvalDb;

    @org.springframework.beans.factory.annotation.Autowired
    private GradeHistory history;
    private final BatchMapper batchMapper;
    private final GradeMapper gradeMapper;
    private final StudentMapper studentMapper;
    private final CourseService courseService;
    private final ClassService classService;
    private final ChangeService changeService;
    private final UserMapper userMapper;
    private final SemesterMapper semesterMapper;
    private final com.xuejitai.mapper.GradeReviewMapper gradeReviewMapper;

    public BatchService(BatchMapper batchMapper, GradeMapper gradeMapper, StudentMapper studentMapper,
                        CourseService courseService, ClassService classService, ChangeService changeService,
                        UserMapper userMapper, SemesterMapper semesterMapper,
                        com.xuejitai.mapper.GradeReviewMapper gradeReviewMapper) {
        this.semesterMapper = semesterMapper;
        this.batchMapper = batchMapper;
        this.gradeMapper = gradeMapper;
        this.studentMapper = studentMapper;
        this.courseService = courseService;
        this.classService = classService;
        this.changeService = changeService;
        this.userMapper = userMapper;
        this.gradeReviewMapper = gradeReviewMapper;
    }

    public Batch requireBatch(String code, String klass) {
        Course course = courseService.requireCourse(code);
        QueryWrapper<Batch> query = new QueryWrapper<Batch>().eq("course_id", course.getId());
        if (klass.matches("id-[0-9]{1,19}")) {
            try {
                query.eq("id", Long.parseLong(klass.substring(3)));
            } catch (NumberFormatException ex) {
                throw ApiException.badRequest("批次编号无效");
            }
        } else {
            query.eq("class_id", classService.requireClass(klass).getId())
                    .eq("semester_id", semesterId(null));
        }
        Batch batch = batchMapper.selectOne(query);
        if (batch == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "课程批次不存在");
        }
        return batch;
    }

    @Transactional(readOnly = true)
    public Object history(String code, String klass, Integer revision) {
        Batch batch = requireBatch(code, klass);
        if (revision == null) return history.versions(batch.getId());
        return history.compare(batch, revision, gradesOf(batch.getId()));
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String,Object> restore(String code, String klass, int revision, Integer version) {
        Batch batch = requireBatch(code, klass);
        checkVersion(batch, version);
        if (!"draft".equals(batch.getStatus())) {
            throw ApiException.forbidden("CONFIRMED_LOCKED", "只能恢复草稿批次");
        }
        Map<String,Object> comparison = history.compare(batch, revision, gradesOf(batch.getId()));
        if (!Boolean.TRUE.equals(comparison.get("compatible"))) {
            throw ApiException.conflict("ROSTER_CHANGED", "学生名单已变动，无法整批恢复");
        }
        List<GradeItem> items = new ArrayList<>();
        for (Map<String,Object> row : (List<Map<String,Object>>)comparison.get("changes")) {
            GradeItem item = new GradeItem();
            item.setNo((String)row.get("no"));
            Number score = (Number)row.get("previous");
            item.setScore(score == null ? null : score.doubleValue());
            item.setRemark((String)row.get("previousRemark"));
            items.add(item);
        }
        if (items.isEmpty()) throw ApiException.badRequest("当前成绩与历史版本一致");
        SaveGradesRequest request = new SaveGradesRequest();
        request.setVersion(version);
        request.setGrades(items);
        String reason = "恢复历史版本 v" + revision;
        Map<String,Object> result = saveGrades(code, klass, request, reason);
        changeService.log(code, code + " × " + batch.getClassName(), reason, "v" + version,
                "v" + (version + 1), "恢复 " + items.size() + " 名学生的成绩或备注", "sky", "batch");
        return result;
    }

    public Map<String, Object> detail(String code, String klass) {
        Course course = courseService.requireCourse(code);
        Batch batch = requireBatch(code, klass);
        List<Grade> grades = gradesOf(batch.getId());

        List<Map<String, Object>> members = new ArrayList<Map<String, Object>>();
        for (Grade g : grades) {
            members.add(ApiResponse.map("no", g.getStudentNo(), "name", g.getStudentName(),
                    "klass", batch.getClassName()));
        }

        return ApiResponse.map(
                "course", ApiResponse.map("code", course.getCode(), "name", course.getName(),
                        "teacher", teacherName(course)),
                "batch", Stats.batchView(batch, grades),
                "grades", Stats.gradeViews(grades),
                "members", members,
                "unassigned", classService.unassigned(),
                "changes", changeService.recent(code, 6));
    }

    @Transactional
    public Map<String, Object> saveGrades(String code, String klass, SaveGradesRequest req) {
        return saveGrades(code, klass, req, "阶段性保存时更正");
    }

    /** reason 写入每条改分的变更记录，用来区分手工保存与 CSV 导入 */
    @Transactional
    public Map<String, Object> saveGrades(String code, String klass, SaveGradesRequest req, String reason) {
        Batch batch = requireBatch(code, klass);
        if ("confirmed".equals(batch.getStatus())) {
            throw ApiException.forbidden("CONFIRMED_LOCKED", "该批次已最终确认，成绩只读；如需修改请先退回草稿");
        }
        checkVersion(batch, req.getVersion());
        if (req.getGrades() == null) {
            throw ApiException.badRequest("缺少成绩列表");
        }

        Map<String, Grade> existing = new LinkedHashMap<String, Grade>();
        for (Grade g : gradesOf(batch.getId())) {
            existing.put(g.getStudentNo(), g);
        }

        List<Map<String, Object>> offenders = new ArrayList<Map<String, Object>>();
        List<Map<String, Object>> applied = new ArrayList<Map<String, Object>>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (GradeItem item : req.getGrades()) {
            if (item == null) {
                throw ApiException.badRequest("成绩条目不能为空");
            }
            String no = item.getNo() == null ? "" : item.getNo().trim();
            if (no.isEmpty() || !seen.add(no)) {
                throw ApiException.badRequest(no.isEmpty() ? "学号不能为空" : "学号重复：" + no);
            }
            Grade grade = existing.get(no);
            if (grade == null) {
                throw ApiException.badRequest("学生 " + no + " 不在本批次中");
            }
            Double raw = item.getScore();
            if (raw != null && (raw != Math.rint(raw) || raw < 0 || raw > 100)) {
                offenders.add(ApiResponse.map("no", no, "name", grade.getStudentName(),
                        "value", String.valueOf(raw), "reason", "请输入 0–100 的整数"));
                continue;
            }
            // 三列 CSV 和旧客户端不传备注，只有显式传空字符串才清空。
            String oldRemark = grade.getRemark() == null ? "" : grade.getRemark();
            String rawRemark = item.getRemark() == null ? oldRemark : item.getRemark().trim();
            if (rawRemark.length() > 200) {
                offenders.add(ApiResponse.map("no", no, "name", grade.getStudentName(),
                        "value", rawRemark, "reason", "备注不能超过 200 个字"));
                continue;
            }
            Integer next = raw == null ? null : raw.intValue();
            Integer old = grade.getScore();
            boolean scoreChanged = (old == null && next != null) || (old != null && !old.equals(next));
            boolean remarkChanged = !rawRemark.equals(oldRemark);
            if (scoreChanged || remarkChanged) {
                applied.add(ApiResponse.map("no", no, "name", grade.getStudentName(),
                        "from", old, "to", next,
                        "remarkFrom", oldRemark, "remarkTo", rawRemark,
                        "scoreChanged", scoreChanged, "remarkChanged", remarkChanged,
                        "gradeId", grade.getId()));
            }
            if (scoreChanged) grade.setScore(next);
            if (remarkChanged) grade.setRemark(rawRemark);
        }
        if (!offenders.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SCORE",
                    "有 " + offenders.size() + " 处非法值，请修正后再保存", ApiResponse.map("offenders", offenders));
        }

        int revision = batch.getVersion();
        batch.setSavedAt(ScoreUtil.nowShort());
        persist(batch);
        if (!applied.isEmpty()) history.capture(batch.getId(), revision);
        for (Map<String, Object> item : applied) {
            // score 可能被清空（清空即未录入），updateById 会忽略 null，因此用 UpdateWrapper.set(...)
            UpdateWrapper<Grade> uw = new UpdateWrapper<Grade>().eq("id", item.get("gradeId"));
            boolean scoreChanged = Boolean.TRUE.equals(item.get("scoreChanged"));
            boolean remarkChanged = Boolean.TRUE.equals(item.get("remarkChanged"));
            if (scoreChanged) {
                uw.set("score", item.get("to"));
                changeService.log(code, item.get("no") + " " + item.get("name"),
                        "成绩 " + text(item.get("from")) + " → " + text(item.get("to")),
                        text(item.get("from")), text(item.get("to")),
                        reason, "rose", "score");
            }
            if (remarkChanged) {
                uw.set("remark", item.get("remarkTo"));
                changeService.log(code, item.get("no") + " " + item.get("name"),
                        "录入备注：" + text(item.get("remarkTo")),
                        text(item.get("remarkFrom")), text(item.get("remarkTo")),
                        "阶段性保存时补充", "sky", "score");
            }
            gradeMapper.update(null, uw);
        }

        List<Grade> after = gradesOf(batch.getId());
        return ApiResponse.map(
                "batch", Stats.batchView(batch, after),
                "grades", Stats.gradeViews(after),
                "changed", applied.size());
    }

    @Transactional
    public Map<String, Object> confirm(String code, String klass, Integer version) {
        Batch batch = requireBatch(code, klass);
        if ("confirmed".equals(batch.getStatus())) {
            return ApiResponse.map("batch", Stats.batchView(batch, gradesOf(batch.getId())));
        }
        // Opt-in review. Once submitted, each new version needs an independent approval.
        approvalDb.queryForObject("select id from t_batch where id=? for update",Long.class,batch.getId());
        Integer submitted=approvalDb.queryForObject("select count(*) from t_request where kind='publish' and batch_id=?",Integer.class,batch.getId());
        if (submitted>0 && approvalDb.queryForObject("select count(*) from t_request where kind='publish' and batch_id=? and revision=? and state='approved'",
                Integer.class,batch.getId(),batch.getVersion())==0)
            throw ApiException.conflict("REVIEW_REQUIRED","本批次已启用审核，当前版本需先通过审批");
        checkVersion(batch, version);

        List<Grade> grades = gradesOf(batch.getId());
        if (grades.isEmpty()) {
            throw ApiException.badRequest("EMPTY_BATCH", "请先向批次加入成员");
        }
        List<Map<String, Object>> offenders = new ArrayList<Map<String, Object>>();
        for (Grade g : grades) {
            String judge = ScoreUtil.judge(g.getScore());
            if ("missing".equals(judge) || "invalid".equals(judge)) {
                offenders.add(ApiResponse.map("no", g.getStudentNo(), "name", g.getStudentName(),
                        "reason", "missing".equals(judge) ? "未录入" : "非法值"));
            }
        }
        if (!offenders.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INCOMPLETE",
                    "无法最终确认：" + offenders.size() + " 名学生需要先修正",
                    ApiResponse.map("offenders", offenders));
        }

        batch.setStatus("confirmed");
        batch.setConfirmedAt(ScoreUtil.now());
        persist(batch);

        // 复核闭环：教师核准的申请在本批次重新确认后自动完成，学生端可见更正后的成绩
        String owner = courseService.requireCourse(code).getTeacherNo();
        List<GradeReview> approved = gradeReviewMapper.selectList(
                new QueryWrapper<GradeReview>().eq("batch_id", batch.getId()).eq("status", "approved"));
        for (GradeReview review : approved) {
            review.setStatus("completed");
            review.setHandledAt(ScoreUtil.now());
            gradeReviewMapper.updateById(review);
            changeService.logForCourse(code, owner, review.getStudentNo() + " " + review.getStudentName(),
                    "复核更正成绩已重新公布", String.valueOf(review.getNewScore()), "已公布",
                    "复核申请随批次重新确认完成", "mint", "review");
        }

        changeService.log(code, code + " × " + klass, "批次状态 草稿 → 已确认", "草稿", "已确认",
                "全班成绩均合法，最终确认并公布", "mint", "batch");
        return ApiResponse.map("batch", Stats.batchView(batch, grades));
    }

    /**
     * 已确认批次退回草稿，之后才能修改成绩。
     * 退回后公布随之撤销：学生端重新显示为「待公布」。
     */
    @Transactional
    public Map<String, Object> reopen(String code, String klass, Integer version) {
        Batch batch = requireBatch(code, klass);
        if (!"confirmed".equals(batch.getStatus())) {
            throw ApiException.badRequest("只有已确认的批次才能退回草稿");
        }
        checkVersion(batch, version);

        batch.setStatus("draft");
        batch.setConfirmedAt(null);   // 响应用的是这个对象，必须同步清空，否则返回的 confirmedAt 仍是旧值
        persist(batch);
        // confirmed_at 置空必须用 UpdateWrapper.set，updateById 会忽略 null
        batchMapper.update(null, new UpdateWrapper<Batch>()
                .eq("id", batch.getId()).set("confirmed_at", null));
        changeService.log(code, code + " × " + klass, "批次状态 已确认 → 草稿", "已确认", "草稿",
                "教师退回草稿以更正成绩，公布已撤销", "amber", "batch");
        return ApiResponse.map("batch", Stats.batchView(batch, gradesOf(batch.getId())));
    }

    @Transactional
    public Map<String, Object> addMembers(String code, String klass, List<String> nos) {
        Batch batch = requireBatch(code, klass);
        if (nos == null || nos.isEmpty()) {
            throw ApiException.badRequest("请选择要加入的学生");
        }
        List<Grade> existing = gradesOf(batch.getId());
        Map<String, Grade> index = new LinkedHashMap<String, Grade>();
        for (Grade g : existing) {
            index.put(g.getStudentNo(), g);
        }

        List<String> added = new ArrayList<String>();
        for (String no : nos) {
            if (index.containsKey(no)) {
                continue;
            }
            classService.requireVisibleStudent(no);
            Student s = classService.requireStudent(no);
            Grade g = new Grade();
            g.setBatchId(batch.getId());
            g.setStudentNo(s.getStudentNo());
            g.setStudentName(s.getName());
            g.setScore(null);
            gradeMapper.insert(g);
            index.put(s.getStudentNo(), g);
            added.add(s.getName());
        }
        if (added.isEmpty()) {
            throw ApiException.badRequest("所选学生都已在批次中");
        }

        String previous = batch.getStatus();
        if ("confirmed".equals(previous) || "empty".equals(previous)) {
            batch.setStatus("draft");
            batch.setConfirmedAt(null);
            changeService.log(code, code + " × " + klass, "批次状态 " + statusText(previous) + " → 草稿",
                    statusText(previous), "草稿",
                    "已加入 " + added.size() + " 名成员", "amber", "batch");
        }
        changeService.log(code, code + " × " + klass, "加入成员 " + added.size() + " 人",
                "—", added.size() + " 人", "按班加入课程成员", "sky", "batch");
        persist(batch);

        return ApiResponse.map("batch", Stats.batchView(batch, gradesOf(batch.getId())),
                "added", added.size());
    }

    /**
     * 为课程开设一个班级批次，并把该班当前学生全部加入（成绩为未录入）。
     * 班级没有学生时批次状态为 empty，之后加成员会自动转为草稿。
     */
    @Transactional
    public Map<String, Object> createBatch(String code, String klass, Long classId, String term) {
        Course course = courseService.requireCourse(code);
        Clazz clazz = classId == null ? classService.requireClass(klass) : classService.requireClassById(classId);
        String semester = semesterId(term);
        if (batchMapper.selectCount(new QueryWrapper<Batch>()
                .eq("course_id", course.getId()).eq("class_id", clazz.getId()).eq("semester_id", semester)) > 0) {
            throw ApiException.conflict("BATCH_EXISTS", course.getCode() + " × " + clazz.getName() + " 批次已存在");
        }
        List<Student> students = studentMapper.selectList(new QueryWrapper<Student>()
                .eq("class_id", clazz.getId()).orderByAsc("student_no"));

        Batch batch = new Batch();
        batch.setCourseId(course.getId());
        batch.setClassId(clazz.getId());
        batch.setClassName(clazz.getName());
        batch.setSemesterId(semester);
        batch.setStatus(students.isEmpty() ? "empty" : "draft");
        batch.setVersion(0);
        try {
            batchMapper.insert(batch);
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw ApiException.conflict("BATCH_EXISTS", "该学期班级批次已存在");
        }
        for (Student s : students) {
            Grade g = new Grade();
            g.setBatchId(batch.getId());
            g.setStudentNo(s.getStudentNo());
            g.setStudentName(s.getName());
            gradeMapper.insert(g);
        }
        changeService.log(course.getCode(), course.getCode() + " × " + clazz.getName(), "开设批次",
                "—", students.size() + " 人", "按班级当前名单生成", "sky", "batch");
        return ApiResponse.map("batch", Stats.batchView(batch, gradesOf(batch.getId())));
    }

    /**
     * 删除批次：只允许删除未确认且一个成绩都没录入的批次，避免误删已有成绩。
     * 有成绩时先清空或保留，不提供级联删除。
     */
    @Transactional
    public Map<String, Object> deleteBatch(String code, String klass) {
        Batch batch = requireBatch(code, klass);
        if ("confirmed".equals(batch.getStatus())) {
            throw ApiException.forbidden("CONFIRMED_LOCKED", "已确认批次不能删除；如需调整请先退回草稿");
        }
        long entered = gradeMapper.selectCount(new QueryWrapper<Grade>()
                .eq("batch_id", batch.getId()).isNotNull("score"));
        if (entered > 0) {
            throw ApiException.conflict("BATCH_HAS_SCORES", "该批次已录入 " + entered + " 个成绩，不能删除");
        }
        int members = gradeMapper.delete(new QueryWrapper<Grade>().eq("batch_id", batch.getId()));
        int rows = batchMapper.delete(new QueryWrapper<Batch>()
                .eq("id", batch.getId()).eq("version", batch.getVersion() == null ? 0 : batch.getVersion()));
        if (rows == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT", "批次已被他人修改，请刷新后重试");
        }
        String courseCode = courseService.requireCourse(code).getCode();
        changeService.log(courseCode, courseCode + " × " + batch.getClassName(), "删除批次",
                members + " 人", "已删除", "批次未录入任何成绩", "rose", "batch");
        return ApiResponse.map("deleted", true, "klass", batch.getClassName(), "members", members);
    }

    @Transactional
    public Map<String, Object> removeMember(String code, String klass, String no) {
        Batch batch = requireBatch(code, klass);
        if ("confirmed".equals(batch.getStatus())) {
            throw ApiException.forbidden("CONFIRMED_LOCKED",
                    "已确认批次不能移出成员；如需调整请先退回草稿");
        }
        Grade grade = gradeMapper.selectOne(new QueryWrapper<Grade>()
                .eq("batch_id", batch.getId()).eq("student_no", no));
        if (grade == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "该学生不在本批次中");
        }
        gradeMapper.deleteById(grade.getId());
        List<Grade> remaining = gradesOf(batch.getId());
        if (remaining.isEmpty()) {
            batch.setStatus("empty");
        }
        changeService.log(code, no + " " + grade.getStudentName(), "移出课程成员", "在批次中", "已移出",
                "教师手动移出（草稿批次）", "rose", "batch");
        persist(batch);
        return ApiResponse.map("batch", Stats.batchView(batch, remaining));
    }

    private String semesterId(String term) {
        Semester semester = term == null || term.isEmpty()
                ? semesterMapper.selectOne(new QueryWrapper<Semester>().eq("is_current", 1))
                : semesterMapper.selectById(term);
        if (semester == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "学期不存在");
        }
        return semester.getId();
    }

    /* ---------------- 内部 ---------------- */

    List<Grade> gradesOf(Long batchId) {
        return gradeMapper.selectList(new QueryWrapper<Grade>()
                .eq("batch_id", batchId).orderByAsc("student_no"));
    }

    /**
     * 写回批次并把版本号 +1，带 {@code WHERE version = 读取时的版本} 条件（乐观锁）。
     * 版本检查与写回之间若有别的请求抢先提交，这里更新 0 行并抛 409，
     * 整个事务回滚，本次已写的成绩也不会落库，避免并发时后写覆盖先写。
     */
    private void persist(Batch batch) {
        int expected = batch.getVersion() == null ? 0 : batch.getVersion();
        batch.setVersion(expected + 1);
        int rows = batchMapper.update(null, new UpdateWrapper<Batch>()
                .eq("id", batch.getId()).eq("version", expected)
                .set("version", expected + 1).set("status", batch.getStatus())
                .set("saved_at", batch.getSavedAt()).set("confirmed_at", batch.getConfirmedAt()));
        if (rows == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                    "批次已被他人修改，请刷新后重试", ApiResponse.map("clientVersion", expected));
        }
    }

    void checkVersion(Batch batch, Integer version) {
        if (version == null) {
            throw ApiException.badRequest("缺少批次版本号");
        }
        int server = batch.getVersion() == null ? 0 : batch.getVersion();
        if (server != version) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                    "批次版本冲突：服务器版本 v" + server + "，你提交的是 v" + version,
                    ApiResponse.map("serverVersion", server, "clientVersion", version));
        }
    }

    private String teacherName(Course course) {
        User u = userMapper.selectOne(new QueryWrapper<User>().eq("username", course.getTeacherNo()));
        return u == null ? course.getTeacherNo() : u.getDisplayName();
    }

    private String statusText(String status) {
        if ("confirmed".equals(status)) {
            return "已确认";
        }
        if ("empty".equals(status)) {
            return "暂无学生";
        }
        return "草稿";
    }

    private String text(Object v) {
        return v == null ? "未录入" : String.valueOf(v);
    }

    /** 供学生端复用：某批次下某学生的成绩 */
    public Integer scoreOf(Batch batch, String studentNo) {
        Grade g = gradeMapper.selectOne(new QueryWrapper<Grade>()
                .eq("batch_id", batch.getId()).eq("student_no", studentNo));
        return g == null ? null : g.getScore();
    }
}
