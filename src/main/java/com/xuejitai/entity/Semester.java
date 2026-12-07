package com.xuejitai.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** 学期：id 为主键字符串（如 2026-1） */
@TableName("t_semester")
public class Semester {
    @TableId
    private String id;
    private String label;
    /** 列名 academic_year：year 在 H2/MySQL 都是保留字，字段名也避开它 */
    private String academicYear;
    private String term;
    private Integer isCurrent;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    public String getAcademicYear() { return academicYear; }
    public void setAcademicYear(String academicYear) { this.academicYear = academicYear; }
    public String getTerm() { return term; }
    public void setTerm(String term) { this.term = term; }
    public Integer getIsCurrent() { return isCurrent; }
    public void setIsCurrent(Integer isCurrent) { this.isCurrent = isCurrent; }
}
