package com.xuejitai.common;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 分数判定与时间格式：全项目唯一口径，前端不重复实现 */
public final class ScoreUtil {

    public static final int PASS_LINE = 60;

    private static final DateTimeFormatter FULL = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private ScoreUtil() {
    }

    /** missing 留空 / invalid 非 0-100 整数 / fail 低于及格线 / pass 及格 */
    public static String judge(Integer score) {
        if (score == null) {
            return "missing";
        }
        if (score < 0 || score > 100) {
            return "invalid";
        }
        return score < PASS_LINE ? "fail" : "pass";
    }

    public static boolean isValid(Integer score) {
        return score != null && score >= 0 && score <= 100;
    }

    public static String now() {
        return LocalDateTime.now().format(FULL);
    }

    public static String nowShort() {
        return LocalDateTime.now().format(SHORT);
    }
}
