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
}
