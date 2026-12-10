package com.xuejitai.dto;

/** 编辑学籍档案：只提交需要修改的字段，未提交的字段保持原值 */
public class EnrollmentRequest {
    private String enrollYear;
    private String major;
    private String status;
    private String reason;

    public String getEnrollYear() { return enrollYear; }
    public void setEnrollYear(String enrollYear) { this.enrollYear = enrollYear; }
    public String getMajor() { return major; }
    public void setMajor(String major) { this.major = major; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}
