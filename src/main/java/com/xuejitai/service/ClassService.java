package com.xuejitai.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.ScoreUtil;
import com.xuejitai.config.AuthContext;
import com.xuejitai.config.PasswordHasher;
import com.xuejitai.dto.EnrollmentRequest;
import com.xuejitai.entity.Batch;
import com.xuejitai.entity.Grade;
import com.xuejitai.entity.Clazz;
import com.xuejitai.entity.StatusChange;
import com.xuejitai.entity.Student;
import com.xuejitai.entity.User;
import com.xuejitai.mapper.BatchMapper;
import com.xuejitai.mapper.ClazzMapper;
import com.xuejitai.mapper.GradeMapper;
import com.xuejitai.mapper.StatusChangeMapper;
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
 * 班级与学生。
 * 关键语义：学生转班只改当前归属；删除班级只删班级关系，学生与成绩都不删。
 */
@Service
public class ClassService {

    private static final String[] TONES = {"primary", "lavender", "peach", "mint", "sky", "rose"};

    /** 学籍状态：投影层只认这四个值，前端下拉与后端校验共用同一套口径 */
    private static final Map<String, String> STATUS_LABELS = new LinkedHashMap<String, String>();
    private static final Map<String, String> CHANGE_LABELS = new LinkedHashMap<String, String>();

    static {
        STATUS_LABELS.put("enrolled", "在读");
        STATUS_LABELS.put("suspended", "休学");
        STATUS_LABELS.put("withdrawn", "退学");
        STATUS_LABELS.put("graduated", "毕业");
        CHANGE_LABELS.put("enroll", "入学注册");
        CHANGE_LABELS.put("profile", "档案更正");
        CHANGE_LABELS.put("major", "专业调整");
        CHANGE_LABELS.put("status", "学籍状态");
        CHANGE_LABELS.put("transfer", "转班");
        CHANGE_LABELS.put("class", "班级归属");
    }

    private final ClazzMapper clazzMapper;
    private final StudentMapper studentMapper;
    private final UserMapper userMapper;
    private final BatchMapper batchMapper;
    private final ChangeService changeService;
    private final PasswordHasher passwordHasher;
    private final GradeMapper gradeMapper;
    private final StatusChangeMapper statusChangeMapper;

    public ClassService(ClazzMapper clazzMapper, StudentMapper studentMapper, UserMapper userMapper,
                        BatchMapper batchMapper, ChangeService changeService, PasswordHasher passwordHasher,
                        GradeMapper gradeMapper, StatusChangeMapper statusChangeMapper) {
        this.clazzMapper = clazzMapper;
        this.studentMapper = studentMapper;
        this.userMapper = userMapper;
        this.batchMapper = batchMapper;
        this.changeService = changeService;
        this.passwordHasher = passwordHasher;
        this.gradeMapper = gradeMapper;
        this.statusChangeMapper = statusChangeMapper;
    }

    public Map<String, Object> list() {
        List<Clazz> classes = clazzMapper.selectList(new QueryWrapper<Clazz>().orderByAsc("id"));
        List<Student> students = studentMapper.selectList(new QueryWrapper<Student>().orderByAsc("student_no"));

        Map<Long, Integer> counts = new LinkedHashMap<Long, Integer>();
        List<Map<String, Object>> unassigned = new ArrayList<Map<String, Object>>();
        for (Student s : students) {
            if (s.getClassId() == null) {
                unassigned.add(ApiResponse.map("no", s.getStudentNo(), "name", s.getName(),
                        "formerClass", s.getFormerClass(), "enrollYear", s.getEnrollYear(),
                        "major", s.getMajor(), "status", s.getStatus(),
                        "statusLabel", statusLabel(s.getStatus())));
            } else {
                Integer c = counts.get(s.getClassId());
                counts.put(s.getClassId(), c == null ? 1 : c + 1);
            }
        }

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (Clazz c : classes) {
            Integer count = counts.get(c.getId());
            rows.add(ApiResponse.map("id", c.getId(), "name", c.getName(), "tone", c.getTone(),
                    "studentCount", count == null ? 0 : count));
        }
        int assigned = 0;
        for (Integer c : counts.values()) {
            assigned += c;
        }
        // 与前端口径一致：学生总数 = 各班级人数之和；无班级归属的人单独列出，不混进总数
        return ApiResponse.map("classes", rows, "totalStudents", assigned, "unassigned", unassigned);
    }

    public Map<String, Object> roster(String klass) {
        Clazz c = requireClass(klass);
        List<Student> rows = studentMapper.selectList(
                new QueryWrapper<Student>().eq("class_id", c.getId()).orderByAsc("student_no"));
        // 账号状态一次查出，不再每个学生查一次 t_user（N+1）
        Map<String, String> statuses = accountStatuses(rows);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Student s : rows) {
            out.add(studentView(s, c.getName(), statuses));
        }
        return ApiResponse.map("klass", c.getName(), "students", out);
    }

    public List<Map<String, Object>> unassigned() {
        List<Student> rows = studentMapper.selectList(
                new QueryWrapper<Student>().isNull("class_id").orderByAsc("student_no"));
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Student s : rows) {
            out.add(ApiResponse.map("no", s.getStudentNo(), "name", s.getName(),
                    "formerClass", s.getFormerClass(), "enrollYear", s.getEnrollYear(),
                    "major", s.getMajor(), "status", s.getStatus(),
                    "statusLabel", statusLabel(s.getStatus())));
        }
        return out;
    }

    @Transactional
    public Map<String, Object> create(String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty()) {
            throw ApiException.badRequest("班级名称必填");
        }
        if (clazzMapper.selectCount(new QueryWrapper<Clazz>().eq("name", clean)) > 0) {
            throw ApiException.conflict("CLASS_EXISTS", "班级「" + clean + "」已存在");
        }
        Clazz c = new Clazz();
        c.setName(clean);
        c.setTone(TONES[(int) (clazzMapper.selectCount(null) % TONES.length)]);
        clazzMapper.insert(c);
        return ApiResponse.map("id", c.getId(), "name", c.getName(), "tone", c.getTone(), "studentCount", 0);
    }

    @Transactional
    public Map<String, Object> rename(String klass, String newName) {
        Clazz c = requireClass(klass);
        String clean = newName == null ? "" : newName.trim();
        if (clean.isEmpty()) {
            throw ApiException.badRequest("班级名称必填");
        }
        if (!clean.equals(c.getName())
                && clazzMapper.selectCount(new QueryWrapper<Clazz>().eq("name", clean)) > 0) {
            throw ApiException.conflict("CLASS_EXISTS", "班级「" + clean + "」已存在");
        }
        String old = c.getName();
        c.setName(clean);
        clazzMapper.updateById(c);
        // 批次里的班级名是快照，跟着改；成员与成绩不变
        Batch patch = new Batch();
        patch.setClassName(clean);
        batchMapper.update(patch, new UpdateWrapper<Batch>().eq("class_id", c.getId()));
        return ApiResponse.map("name", clean, "previous", old);
    }

    /**
     * 删除班级：只删班级关系。
     * 学生 class_id 置空（保留学号姓名与成绩），批次保留（class_id 置空、class_name 快照仍在）。
     */
    @Transactional
    public Map<String, Object> delete(String klass) {
        Clazz c = requireClass(klass);
        List<Student> students = studentMapper.selectList(
                new QueryWrapper<Student>().eq("class_id", c.getId()).orderByAsc("student_no"));
        int batchCount = batchMapper.selectCount(new QueryWrapper<Batch>().eq("class_id", c.getId())).intValue();

        // 一次 UPDATE 完成，不再逐个学生更新。
        // 注意：MyBatis-Plus 的 updateById 会忽略 null 字段，置空必须用 UpdateWrapper.set(...)
        studentMapper.update(null, new UpdateWrapper<Student>()
                .eq("class_id", c.getId())
                .set("class_id", null)
                .set("former_class", c.getName()));
        batchMapper.update(null, new UpdateWrapper<Batch>()
                .eq("class_id", c.getId())
                .set("class_id", null));

        // 一条汇总记录代替「每人一条」：删一个 50 人的班不再刷出 50 条变更
        StringBuilder who = new StringBuilder();
        for (int i = 0; i < students.size() && i < 8; i++) {
            who.append(i == 0 ? "" : "、").append(students.get(i).getName());
        }
        if (students.size() > 8) {
            who.append(" 等");
        }
        changeService.log(null, "班级 " + c.getName(),
                "删除班级，" + students.size() + " 名学生转为无班级归属", c.getName(), "已删除",
                "学生与成绩保留，批次保留" + (students.isEmpty() ? "" : "；涉及：" + who), "amber", "batch");
        // 学籍轨迹按学生逐个留痕（与全局汇总记录并行，互不替代）
        for (Student s : students) {
            logStatusChange(s, "class", c.getName(), "无班级归属",
                    "删除班级 " + c.getName() + "，学生与成绩保留");
        }

        clazzMapper.deleteById(c.getId());
        return ApiResponse.map("movedStudents", students.size(), "keptBatches", batchCount);
    }

    @Transactional
    public Map<String, Object> addStudent(String klass, String no, String name) {
        Clazz c = requireClass(klass);
        String cleanNo = no == null ? "" : no.trim();
        String cleanName = name == null ? "" : name.trim();
        if (cleanNo.isEmpty() || cleanName.isEmpty()) {
            throw ApiException.badRequest("学号与姓名都必填");
        }
        if (!cleanNo.matches("\\d{6,12}")) {
            throw ApiException.badRequest("学号应为 6–12 位数字");
        }
        if (studentMapper.selectCount(new QueryWrapper<Student>().eq("student_no", cleanNo)) > 0) {
            throw ApiException.conflict("STUDENT_NO_EXISTS", "学号 " + cleanNo + " 已存在，不能重复创建学生");
        }
        Student s = new Student();
        s.setStudentNo(cleanNo);
        s.setName(cleanName);
        s.setClassId(c.getId());
        // 学籍档案随入学自动建档：入学年份取学号前 4 位，专业由班级名推断
        s.setEnrollYear(cleanNo.substring(0, 4));
        s.setMajor(majorOfClass(c.getName()));
        s.setStatus("enrolled");
        s.setStatusUpdatedAt(ScoreUtil.now());
        studentMapper.insert(s);

        // 学号即登录名，账号同步创建
        User u = new User();
        u.setUsername(cleanNo);
        u.setPassword(passwordHasher.hash(AuthService.INITIAL_PASSWORD));
        u.setRole("student");
        u.setDisplayName(cleanName);
        u.setStatus("active");
        u.setMustChangePassword(1);
        userMapper.insert(u);

        logStatusChange(s, "enroll", null, statusLabel(s.getStatus()), "新生入学注册");
        return studentView(s, c.getName());
    }

    @Transactional
    public Map<String, Object> renameStudent(String no, String name) {
        Student s = requireStudent(no);
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty()) {
            throw ApiException.badRequest("姓名必填");
        }
        s.setName(clean);
        studentMapper.updateById(s);
        User u = userMapper.selectOne(new QueryWrapper<User>().eq("username", no));
        if (u != null) {
            u.setDisplayName(clean);
            userMapper.updateById(u);
        }
        // 成绩表里冗余了学生姓名，必须同步，否则批次与学生端仍显示旧名字
        gradeMapper.update(null, new UpdateWrapper<Grade>()
                .eq("student_no", no).set("student_name", clean));
        return ApiResponse.map("no", no, "name", clean);
    }

    /** 转班：只改当前归属，历史课程成员关系与成绩不变 */
    @Transactional
    public Map<String, Object> transfer(String no, String toClass) {
        Student s = requireStudent(no);
        Clazz target = requireClass(toClass);
        if (s.getClassId() != null && s.getClassId().equals(target.getId())) {
            throw ApiException.badRequest("学生已在该班级");
        }
        String from = s.getClassId() == null ? "无班级归属"
                : clazzMapper.selectById(s.getClassId()).getName();
        s.setClassId(target.getId());
        studentMapper.updateById(s);
        studentMapper.update(null, new UpdateWrapper<Student>()
                .eq("id", s.getId())
                .set("former_class", null));
        changeService.log(null, no + " " + s.getName(),
                "班级归属 " + from + " → " + target.getName(), from, target.getName(),
                "转班只改当前归属，历史课程与成绩不变", "sky", "batch");
        logStatusChange(s, "transfer", from, target.getName(),
                "转班只改当前归属，历史课程与成绩不变");
        return ApiResponse.map("no", no, "from", from, "to", target.getName());
    }

    /**
     * 编辑学籍档案：入学年份、专业、学籍状态。
     * 有字段变化才写库与留痕；原因必填，便于事后追溯。
     */
    @Transactional
    public Map<String, Object> updateEnrollment(String no, EnrollmentRequest req) {
        Student s = requireStudent(no);
        if (req == null) {
            throw ApiException.badRequest("请求体不能为空");
        }
        String before = "入学年份=" + nullToEmpty(s.getEnrollYear())
                + "；专业=" + nullToEmpty(s.getMajor())
                + "；学籍=" + statusLabel(s.getStatus());

        String enrollYear = req.getEnrollYear() == null ? s.getEnrollYear() : req.getEnrollYear().trim();
        String major = req.getMajor() == null ? s.getMajor() : req.getMajor().trim();
        String status = req.getStatus() == null ? s.getStatus() : req.getStatus().trim();
        String reason = req.getReason() == null ? "" : req.getReason().trim();

        if (enrollYear != null && !enrollYear.isEmpty() && !enrollYear.matches("\\d{4}")) {
            throw ApiException.badRequest("入学年份应为 4 位数字");
        }
        if (major != null && major.isEmpty()) {
            throw ApiException.badRequest("专业不能为空");
        }
        if (status != null && !STATUS_LABELS.containsKey(status)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STATUS", "学籍状态取值非法");
        }

        boolean yearChanged = enrollYear != null && !enrollYear.equals(nullToEmpty(s.getEnrollYear()));
        boolean majorChanged = major != null && !major.equals(nullToEmpty(s.getMajor()));
        boolean statusChanged = status != null && !status.equals(nullToEmpty(s.getStatus()));
        if (!yearChanged && !majorChanged && !statusChanged) {
            throw ApiException.badRequest("学籍信息没有变化，无需保存");
        }
        if (reason.isEmpty()) {
            throw ApiException.badRequest("学籍异动必须填写原因");
        }

        int changed = 0;
        if (yearChanged) {
            logStatusChange(s, "profile", s.getEnrollYear(), enrollYear, reason);
            s.setEnrollYear(enrollYear);
            changed++;
        }
        if (majorChanged) {
            logStatusChange(s, "major", s.getMajor(), major, reason);
            s.setMajor(major);
            changed++;
        }
        if (statusChanged) {
            logStatusChange(s, "status", statusLabel(s.getStatus()), statusLabel(status), reason);
            s.setStatus(status);
            s.setStatusUpdatedAt(ScoreUtil.now());
            changed++;
        }
        studentMapper.updateById(s);

        String after = "入学年份=" + nullToEmpty(s.getEnrollYear())
                + "；专业=" + nullToEmpty(s.getMajor())
                + "；学籍=" + statusLabel(s.getStatus());
        changeService.log(null, no + " " + s.getName(), "学籍信息变更 " + changed + " 项",
                before, after, reason, "amber", "enrollment");

        return ApiResponse.map("no", no, "changed", changed, "status", s.getStatus(),
                "statusLabel", statusLabel(s.getStatus()), "major", s.getMajor(),
                "enrollYear", s.getEnrollYear());
    }

    /** 学籍异动流水：studentNo 为空则返回全部，按时间倒序 */
    public List<Map<String, Object>> statusChanges(String studentNo, int limit) {
        QueryWrapper<StatusChange> qw = new QueryWrapper<StatusChange>();
        if (studentNo != null && !studentNo.trim().isEmpty()) {
            qw.eq("student_no", studentNo.trim());
        }
        int size = Math.max(1, Math.min(limit, 200));
        qw.orderByDesc("created_at").orderByDesc("id").last("limit " + size);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (StatusChange c : statusChangeMapper.selectList(qw)) {
            out.add(ApiResponse.map(
                    "id", c.getId(),
                    "no", c.getStudentNo(),
                    "name", c.getStudentName(),
                    "type", c.getChangeType(),
                    "typeLabel", changeLabel(c.getChangeType()),
                    "from", c.getFromValue(),
                    "to", c.getToValue(),
                    "reason", c.getReason(),
                    "who", c.getOperator(),
                    "time", c.getCreatedAt()));
        }
        return out;
    }

    /* ---------------- 内部 ---------------- */

    /** 单个学生（新建后返回）：只有一个，直接按学号查账号 */
    private Map<String, Object> studentView(Student s, String klass) {
        return studentView(s, klass, accountStatuses(java.util.Collections.singletonList(s)));
    }

    private Map<String, Object> studentView(Student s, String klass, Map<String, String> statuses) {
        String account = statuses.get(s.getStudentNo());
        return ApiResponse.map("no", s.getStudentNo(), "name", s.getName(),
                "klass", klass, "accountStatus", account == null ? "none" : account,
                "unassigned", s.getClassId() == null,
                "enrollYear", s.getEnrollYear(), "major", s.getMajor(),
                "status", s.getStatus(), "statusLabel", statusLabel(s.getStatus()),
                "statusUpdatedAt", s.getStatusUpdatedAt());
    }

    /** 一次查询取回一批学生的账号状态：学号 → status；没有账号的学号不在结果里 */
    private Map<String, String> accountStatuses(List<Student> students) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (students.isEmpty()) {
            return out;
        }
        List<String> nos = new ArrayList<String>();
        for (Student s : students) {
            nos.add(s.getStudentNo());
        }
        for (User u : userMapper.selectList(new QueryWrapper<User>().in("username", nos))) {
            out.put(u.getUsername(), u.getStatus());
        }
        return out;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String statusLabel(String status) {
        String label = STATUS_LABELS.get(status);
        return label == null || label.isEmpty() ? "在读" : label;
    }

    private static String changeLabel(String type) {
        String label = CHANGE_LABELS.get(type);
        return label == null || label.isEmpty() ? "学籍异动" : label;
    }

    private static String majorOfClass(String klass) {
        if (klass == null) return "未划分专业";
        if (klass.startsWith("软件工程")) return "软件工程";
        if (klass.startsWith("数据科学")) return "数据科学与技术";
        return "计算机科学与技术";
    }

    /** 所有学籍轨迹统一从此处写入：只插入，不更新不删除 */
    private void logStatusChange(Student s, String type, String from, String to, String reason) {
        StatusChange row = new StatusChange();
        row.setStudentNo(s.getStudentNo());
        row.setStudentName(s.getName());
        row.setChangeType(type);
        row.setFromValue(from);
        row.setToValue(to);
        row.setReason(reason);
        row.setOperator(AuthContext.displayName() == null ? "系统" : AuthContext.displayName());
        row.setCreatedAt(ScoreUtil.now());
        statusChangeMapper.insert(row);
    }

    public Clazz requireClass(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw ApiException.badRequest("班级名称不能为空");
        }
        Clazz c = clazzMapper.selectOne(new QueryWrapper<Clazz>().eq("name", name.trim()));
        if (c == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "班级不存在或已被删除");
        }
        return c;
    }

    public Student requireStudent(String no) {
        Student s = studentMapper.selectOne(new QueryWrapper<Student>().eq("student_no", no));
        if (s == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "学生不存在");
        }
        return s;
    }
}
