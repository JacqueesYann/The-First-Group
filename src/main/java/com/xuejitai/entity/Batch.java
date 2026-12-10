package com.xuejitai.entity;

import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 批次 = 课程 × 班级 × 学期，是录入/保存/确认的最小单位。
 * className 用于展示，classId 持续引用原班级。
 */
@TableName("t_batch")
public class Batch {
    private Long id;
    private Long courseId;
    private Long classId;
    private String semesterId;
    private String className;
    private String status;
    private Integer version;
    private String savedAt;
    private String confirmedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getCourseId() { return courseId; }
    public void setCourseId(Long courseId) { this.courseId = courseId; }
    public Long getClassId() { return classId; }
    public void setClassId(Long classId) { this.classId = classId; }
    public String getSemesterId() { return semesterId; }
    public void setSemesterId(String semesterId) { this.semesterId = semesterId; }
    public String getClassName() { return className; }
    public void setClassName(String className) { this.className = className; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public String getSavedAt() { return savedAt; }
    public void setSavedAt(String savedAt) { this.savedAt = savedAt; }
    public String getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(String confirmedAt) { this.confirmedAt = confirmedAt; }
}
