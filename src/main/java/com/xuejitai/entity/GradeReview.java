package com.xuejitai.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** 学生成绩复核申请：pending → approved / rejected，approved 在重新确认后 → completed。 */
@TableName("t_grade_review")
public class GradeReview {
    @TableId
    private Long id;
    private String studentNo;
    private String studentName;
    private String courseCode;
    private String courseName;
    private Long batchId;
    private String klassName;
    private String semesterId;
    private Integer scoreBefore;
    private String reason;
    private String status;
    private Integer newScore;
    private String reply;
    private String handler;
    private String createdAt;
    private String handledAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getStudentNo() { return studentNo; }
    public void setStudentNo(String studentNo) { this.studentNo = studentNo; }
    public String getStudentName() { return studentName; }
    public void setStudentName(String studentName) { this.studentName = studentName; }
    public String getCourseCode() { return courseCode; }
    public void setCourseCode(String courseCode) { this.courseCode = courseCode; }
    public String getCourseName() { return courseName; }
    public void setCourseName(String courseName) { this.courseName = courseName; }
    public Long getBatchId() { return batchId; }
    public void setBatchId(Long batchId) { this.batchId = batchId; }
    public String getKlassName() { return klassName; }
    public void setKlassName(String klassName) { this.klassName = klassName; }
    public String getSemesterId() { return semesterId; }
    public void setSemesterId(String semesterId) { this.semesterId = semesterId; }
    public Integer getScoreBefore() { return scoreBefore; }
    public void setScoreBefore(Integer scoreBefore) { this.scoreBefore = scoreBefore; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getNewScore() { return newScore; }
    public void setNewScore(Integer newScore) { this.newScore = newScore; }
    public String getReply() { return reply; }
    public void setReply(String reply) { this.reply = reply; }
    public String getHandler() { return handler; }
    public void setHandler(String handler) { this.handler = handler; }
    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
    public String getHandledAt() { return handledAt; }
    public void setHandledAt(String handledAt) { this.handledAt = handledAt; }
}
