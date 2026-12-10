package com.xuejitai.entity;

import com.baomidou.mybatisplus.annotation.TableName;

/** 变更记录：只增不改，没有更新与删除接口 */
@TableName("t_change")
public class ChangeLog {
    private Long id;
    private String courseCode;
    private String courseOwner;
    private String target;
    private String changeText;
    private String fromValue;
    private String toValue;
    private String reason;
    private String tone;
    private String kind;
    private String operator;
    private String createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCourseCode() { return courseCode; }
    public void setCourseCode(String courseCode) { this.courseCode = courseCode; }
    public String getCourseOwner() { return courseOwner; }
    public void setCourseOwner(String courseOwner) { this.courseOwner = courseOwner; }
    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }
    public String getChangeText() { return changeText; }
    public void setChangeText(String changeText) { this.changeText = changeText; }
    public String getFromValue() { return fromValue; }
    public void setFromValue(String fromValue) { this.fromValue = fromValue; }
    public String getToValue() { return toValue; }
    public void setToValue(String toValue) { this.toValue = toValue; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getTone() { return tone; }
    public void setTone(String tone) { this.tone = tone; }
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public String getOperator() { return operator; }
    public void setOperator(String operator) { this.operator = operator; }
    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
}
