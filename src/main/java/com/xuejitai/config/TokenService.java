package com.xuejitai.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 无状态 token：payload = username|role|过期时间戳，签名用 HMAC-SHA256。
 * 不落库、不做会话表——与本项目「不做会话管理」的范围一致。
 */
@Service
public class TokenService {

    @Value("${xjt.auth.secret}")
    private String secret;

    @Value("${xjt.auth.ttl-hours:12}")
    private int ttlHours;

    private static final String DEMO_SECRET = "xuejitai-demo-secret-2026";
    private static final Logger log = LoggerFactory.getLogger(TokenService.class);

    @Value("${xjt.auth.require-secret:false}")
    private boolean requireSecret;

    @PostConstruct
    void checkSecret() {
        if (!DEMO_SECRET.equals(secret)) {
            return;
        }
        if (requireSecret) {
            throw new IllegalStateException("prod 环境禁止使用演示用 token 密钥，请设置环境变量 XJT_AUTH_SECRET");
        }
        log.warn("正在使用演示用 token 密钥，生产环境请设置环境变量 XJT_AUTH_SECRET");
    }

    public String issue(String username, String role) {
        long expireAt = System.currentTimeMillis() + ttlHours * 3600_000L;
        String payload = username + "|" + role + "|" + expireAt;
        String body = encode(payload.getBytes(StandardCharsets.UTF_8));
        return body + "." + encode(sign(body));
    }

    /**
     * @return 校验通过时返回 payload 三段；失败返回 null
     */
    public String[] verify(String token) {
        if (token == null || token.indexOf('.') < 0) {
            return null;
        }
        String[] parts = token.split("\\.");
        if (parts.length != 2) {
            return null;
        }
        String expected = encode(sign(parts[0]));
        if (!constantTimeEquals(expected, parts[1])) {
            return null;
        }
        String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
        String[] fields = payload.split("\\|");
        if (fields.length != 3) {
            return null;
        }
        try {
            if (Long.parseLong(fields[2]) < System.currentTimeMillis()) {
                return null;
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return fields;
    }

    private byte[] sign(String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(body.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("token 签名失败", e);
        }
    }

    private String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) {
            return false;
        }
        int diff = 0;
        for (int i = 0; i < a.length(); i++) {
            diff |= a.charAt(i) ^ b.charAt(i);
        }
        return diff == 0;
    }
}
