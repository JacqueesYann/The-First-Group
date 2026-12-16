package com.xuejitai.entity;

import com.baomidou.mybatisplus.annotation.TableName;

/** 学生：classId 为空表示「无班级归属」（删除班级后保留学生与成绩） */
@TableName("t_student")
public class Student {
    private Long id;
    private String studentNo;
    private String name;
    private Long classId;
    private String formerClass;
    /** 入学年份，如 2023 */
    private String enrollYear;
    /** 专业 */
    private String major;
    /** enrolled / suspended / withdrawn / graduated */
    private String status;
    /** 最近一次学籍状态变更时间 */
    private String statusUpdatedAt;
    /** 归属教师工号 */
    private String ownerNo;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getStudentNo() { return studentNo; }
    public void setStudentNo(String studentNo) { this.studentNo = studentNo; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Long getClassId() { return classId; }
    public void setClassId(Long classId) { this.classId = classId; }
    public String getFormerClass() { return formerClass; }
    public void setFormerClass(String formerClass) { this.formerClass = formerClass; }
    public String getEnrollYear() { return enrollYear; }
    public void setEnrollYear(String enrollYear) { this.enrollYear = enrollYear; }
    public String getMajor() { return major; }
    public void setMajor(String major) { this.major = major; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getStatusUpdatedAt() { return statusUpdatedAt; }
    public void setStatusUpdatedAt(String statusUpdatedAt) { this.statusUpdatedAt = statusUpdatedAt; }
    public String getOwnerNo() { return ownerNo; }
    public void setOwnerNo(String ownerNo) { this.ownerNo = ownerNo; }
}
