package com.xuejitai.entity;

import com.baomidou.mybatisplus.annotation.TableName;

/** 课程：code 全局唯一，任课教师用工号关联 t_user */
@TableName("t_course")
public class Course {
    private Long id;
    private String code;
    private String name;
    private String tone;
    private String teacherNo;
    private Integer credits;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getTone() { return tone; }
    public void setTone(String tone) { this.tone = tone; }
    public String getTeacherNo() { return teacherNo; }
    public void setTeacherNo(String teacherNo) { this.teacherNo = teacherNo; }
    public Integer getCredits() { return credits; }
    public void setCredits(Integer credits) { this.credits = credits; }
}
