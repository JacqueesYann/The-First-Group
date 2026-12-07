package com.xuejitai.dto;

import java.util.List;

public class SaveGradesRequest {
    private Integer version;
    private List<GradeItem> grades;

    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public List<GradeItem> getGrades() { return grades; }
    public void setGrades(List<GradeItem> grades) { this.grades = grades; }
}
