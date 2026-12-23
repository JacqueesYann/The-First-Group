package com.xuejitai.dto;

/** 教师处理复核申请：通过时 newScore 必填，驳回时只需回复。 */
public class ReviewDecisionRequest {
    private Integer newScore;
    private String reply;

    public Integer getNewScore() { return newScore; }
    public void setNewScore(java.math.BigDecimal newScore) {
        this.newScore = newScore == null ? null : newScore.intValueExact();
    }
    public String getReply() { return reply; }
    public void setReply(String reply) { this.reply = reply; }
}
