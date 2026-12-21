package com.xuejitai.dto;

/** 学生提交复核申请：按批次定位已公布成绩。 */
public class ReviewSubmitRequest {
    private String batchId;
    private String reason;

    public String getBatchId() { return batchId; }
    public void setBatchId(String batchId) { this.batchId = batchId; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}
