package com.xuejitai.dto;

import javax.validation.constraints.Size;
import javax.validation.constraints.Positive;

public class BatchRequest {
    @Size(max = 50)
    private String klass;
    @Positive
    private Long classId;
    @Size(max = 16)
    private String semesterId;

    public Long getClassId() { return classId; }
    public void setClassId(Long classId) { this.classId = classId; }
    public String getSemesterId() { return semesterId; }
    public void setSemesterId(String semesterId) { this.semesterId = semesterId; }

    public String getKlass() { return klass; }
    public void setKlass(String klass) { this.klass = klass; }
}
