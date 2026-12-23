package com.xuejitai.service;

import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.config.AuthContext;
import com.xuejitai.entity.Batch;
import com.xuejitai.entity.Grade;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class GradeHistory {
    private final JdbcTemplate db;

    public GradeHistory(JdbcTemplate db) {
        this.db = db;
    }

    // Call after claiming the batch version and before changing any grade, inside the same transaction.
    public void capture(Long batchId, int revision) {
        db.update("insert into t_grade_snapshot(batch_id,revision,grade_id,student_no,student_name,old_score,old_remark,saved_by) " +
                "select batch_id,?,id,student_no,student_name,score,remark,? from t_grade where batch_id=?",
                revision, AuthContext.username(), batchId);
    }

    public List<Map<String,Object>> versions(Long batchId) {
        return db.queryForList("select revision,max(saved_by) as saved_by,max(saved_on) as saved_on " +
                "from t_grade_snapshot where batch_id=? group by revision order by revision desc", batchId);
    }

    public Map<String,Object> compare(Batch batch, int revision, List<Grade> roster) {
        List<Map<String,Object>> past = db.queryForList("select grade_id,student_no,student_name,old_score,old_remark " +
                "from t_grade_snapshot where batch_id=? and revision=? order by student_no", batch.getId(), revision);
        if (past.isEmpty()) throw ApiException.notFound("找不到该批次的历史版本");
        Map<Long,Grade> byId = new HashMap<>();
        for (Grade grade : roster) byId.put(grade.getId(), grade);
        List<Map<String,Object>> changes = new ArrayList<>();
        boolean compatible = roster.size() == past.size();
        for (Map<String,Object> old : past) {
            Grade current = byId.get(((Number)old.get("grade_id")).longValue());
            if (current == null || !current.getStudentNo().equals(old.get("student_no"))
                    || !current.getStudentName().equals(old.get("student_name"))) {
                compatible = false;
                continue;
            }
            String remark = Objects.toString(old.get("old_remark"), "");
            String now = Objects.toString(current.getRemark(), "");
            if (!Objects.equals(current.getScore(), old.get("old_score")) || !remark.equals(now)) {
                changes.add(ApiResponse.map("no", current.getStudentNo(), "name", current.getStudentName(),
                        "current", current.getScore(), "previous", old.get("old_score"),
                        "remark", now, "previousRemark", remark));
            }
        }
        return ApiResponse.map("version", batch.getVersion(), "compatible", compatible, "changes", changes);
    }
}
