package com.xuejitai.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.ScoreUtil;
import com.xuejitai.config.AuthContext;
import com.xuejitai.entity.ChangeLog;
import com.xuejitai.mapper.ChangeLogMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 变更记录：只增不改。
 * 所有会产生业务影响的操作（改分、保存、确认、加/移成员、删班级、转班）都必须经过这里留痕。
 */
@Service
public class ChangeService {

    private static final int MAX_PAGE_SIZE = 200;

    private final ChangeLogMapper changeLogMapper;
    private final com.xuejitai.mapper.CourseMapper courseMapper;

    public ChangeService(ChangeLogMapper changeLogMapper, com.xuejitai.mapper.CourseMapper courseMapper) {
        this.courseMapper = courseMapper;
        this.changeLogMapper = changeLogMapper;
    }

    private QueryWrapper<ChangeLog> visibleChanges() {
        if (!com.xuejitai.common.Guards.isAdmin()) return new QueryWrapper<ChangeLog>().eq("course_owner", AuthContext.username());
        return new QueryWrapper<ChangeLog>().and(q -> q.isNull("course_code")
                .or().eq("course_owner", AuthContext.username()));
    }

    private void requireVisibleCourse(String code) {
        if (courseMapper.selectCount(new QueryWrapper<com.xuejitai.entity.Course>()
                .eq("code", code).eq("teacher_no", AuthContext.username())) == 0) {
            throw new com.xuejitai.common.ApiException(org.springframework.http.HttpStatus.NOT_FOUND,
                    "NOT_FOUND", "课程不存在");
        }
    }

    public void log(String courseCode, String target, String changeText, String from, String to,
                    String reason, String tone, String kind) {
        logForCourse(courseCode, courseCode == null ? null : AuthContext.username(),
                target, changeText, from, to, reason, tone, kind);
    }

    /** 明确指定课程归属人的审计记录（学生提交复核时归属任课教师）。 */
    public void logForCourse(String courseCode, String owner, String target, String changeText,
                             String from, String to, String reason, String tone, String kind) {
        ChangeLog row = new ChangeLog();
        row.setCourseCode(courseCode);
        row.setCourseOwner(owner);
        row.setTarget(target);
        row.setChangeText(changeText);
        row.setFromValue(from);
        row.setToValue(to);
        row.setReason(reason);
        row.setTone(tone);
        row.setKind(kind);
        row.setOperator(AuthContext.displayName() == null ? "系统" : AuthContext.displayName());
        row.setCreatedAt(ScoreUtil.now());
        changeLogMapper.insert(row);
    }

    /** 按课程取最近的记录；courseCode 为空则取全局 */
    public List<Map<String, Object>> recent(String courseCode, int limit) {
        QueryWrapper<ChangeLog> qw = visibleChanges();
        if (notBlank(courseCode)) {
            requireVisibleCourse(courseCode.trim());
            qw.eq("course_code", courseCode);
        }
        int n = Math.min(MAX_PAGE_SIZE, Math.max(1, limit));
        qw.orderByDesc("created_at").orderByDesc("id").last("limit " + n);
        return views(changeLogMapper.selectList(qw));
    }

    /**
     * 分页 + 筛选。时间是 "yyyy-MM-dd HH:mm" 字符串，按字典序比较即按时间比较；
     * to 只给日期时包含当天全部记录。
     */
    public Map<String, Object> page(String courseCode, String kind, String keyword,
                                    String from, String to, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        QueryWrapper<ChangeLog> qw = visibleChanges();
        if (notBlank(courseCode)) {
            requireVisibleCourse(courseCode.trim());
            qw.eq("course_code", courseCode.trim());
        }
        if (notBlank(kind)) {
            qw.eq("kind", kind.trim());
        }
        if (notBlank(keyword)) {
            final String k = keyword.trim();
            qw.and(w -> w.like("target", k).or().like("change_text", k)
                    .or().like("reason", k).or().like("operator", k));
        }
        if (notBlank(from)) {
            qw.ge("created_at", from.trim());
        }
        if (notBlank(to)) {
            String end = to.trim();
            qw.le("created_at", end.length() <= 10 ? end + " 23:59:59" : end);
        }

        long total = changeLogMapper.selectCount(qw);
        qw.orderByDesc("created_at").orderByDesc("id")
                .last("limit " + s + " offset " + (long) (p - 1) * s);
        List<Map<String, Object>> items = views(changeLogMapper.selectList(qw));
        return ApiResponse.map(
                "items", items,
                "total", total,
                "page", p,
                "size", s,
                "pages", (total + s - 1) / s);
    }

    private static boolean notBlank(String v) {
        return v != null && !v.trim().isEmpty();
    }

    private List<Map<String, Object>> views(List<ChangeLog> rows) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (ChangeLog c : rows) {
            out.add(ApiResponse.map(
                    "id", c.getId(),
                    "time", c.getCreatedAt(),
                    "who", c.getOperator(),
                    "target", c.getTarget(),
                    "change", c.getChangeText(),
                    "from", c.getFromValue(),
                    "to", c.getToValue(),
                    "reason", c.getReason(),
                    "tone", c.getTone(),
                    "kind", c.getKind()));
        }
        return out;
    }
}
