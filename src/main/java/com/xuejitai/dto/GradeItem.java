package com.xuejitai.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

/**
 * 一条成绩输入。score 用 Double 接收，才能区分「88」「88.5」「101」并返回 INVALID_SCORE，
 * 而不是让 Jackson 直接抛反序列化错误。
 */
public class GradeItem {
    @NotBlank @Size(max = 20)
    private String no;
    private Double score;
    @Size(max = 200)
    private String remark;

    public String getNo() { return no; }
    public void setNo(String no) { this.no = no; }
    public Double getScore() { return score; }
    public void setScore(Double score) { this.score = score; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
}
