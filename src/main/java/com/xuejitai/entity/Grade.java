package com.xuejitai.entity;

import com.baomidou.mybatisplus.annotation.TableName;

/** 成绩明细：score == null 表示未录入；0 是合法分数 */
@TableName("t_grade")
public class Grade {
    private Long id;
    private Long batchId;
    private String studentNo;
    private String studentName;
    private Integer score;
    private String remark;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getBatchId() { return batchId; }
    public void setBatchId(Long batchId) { this.batchId = batchId; }
    public String getStudentNo() { return studentNo; }
    public void setStudentNo(String studentNo) { this.studentNo = studentNo; }
    public String getStudentName() { return studentName; }
    public void setStudentName(String studentName) { this.studentName = studentName; }
    public Integer getScore() { return score; }
    public void setScore(Integer score) { this.score = score; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
}
