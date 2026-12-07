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

    private final ChangeLogMapper changeLogMapper;

    public ChangeService(ChangeLogMapper changeLogMapper) {
        this.changeLogMapper = changeLogMapper;
    }

    public void log(String courseCode, String target, String changeText, String from, String to,
                    String reason, String tone, String kind) {
        ChangeLog row = new ChangeLog();
        row.setCourseCode(courseCode);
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
        QueryWrapper<ChangeLog> qw = new QueryWrapper<ChangeLog>();
        if (courseCode != null && !courseCode.isEmpty()) {
            qw.eq("course_code", courseCode);
        }
        qw.orderByDesc("created_at").orderByDesc("id").last("limit " + Math.max(1, limit));
        List<ChangeLog> rows = changeLogMapper.selectList(qw);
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
