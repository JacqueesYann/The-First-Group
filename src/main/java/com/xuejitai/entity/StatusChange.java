package com.xuejitai.entity;

import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 学籍异动记录：只增不改。
 * 与 t_change 并行：t_change 是全局动态，t_status_change 可按学号完整追溯学籍轨迹。
 */
@TableName("t_status_change")
public class StatusChange {
    private Long id;
    private String studentNo;
    private String studentName;
    private String changeType;
    private String fromValue;
    private String toValue;
    private String reason;
    private String operator;
    private String createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getStudentNo() { return studentNo; }
    public void setStudentNo(String studentNo) { this.studentNo = studentNo; }
    public String getStudentName() { return studentName; }
    public void setStudentName(String studentName) { this.studentName = studentName; }
    public String getChangeType() { return changeType; }
    public void setChangeType(String changeType) { this.changeType = changeType; }
    public String getFromValue() { return fromValue; }
    public void setFromValue(String fromValue) { this.fromValue = fromValue; }
    public String getToValue() { return toValue; }
    public void setToValue(String toValue) { this.toValue = toValue; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getOperator() { return operator; }
    public void setOperator(String operator) { this.operator = operator; }
    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
}
