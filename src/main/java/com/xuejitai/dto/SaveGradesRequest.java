package com.xuejitai.dto;

import javax.validation.constraints.NotNull;
import javax.validation.constraints.PositiveOrZero;
import javax.validation.constraints.Size;
import javax.validation.Valid;

import java.util.List;

public class SaveGradesRequest {
    @NotNull @PositiveOrZero
    private Integer version;
    @NotNull @Size(max = 5000) @Valid
    private List<@NotNull GradeItem> grades;

    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public List<GradeItem> getGrades() { return grades; }
    public void setGrades(List<GradeItem> grades) { this.grades = grades; }
}
