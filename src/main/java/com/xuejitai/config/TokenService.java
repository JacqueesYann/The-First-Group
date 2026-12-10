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
 * 无状态 token：payload = username|role|过期时间戳|token 版本，签名用 HMAC-SHA256。
 * 不做会话表；吊销靠账号上的 token_version——退出登录/改口令时 +1，旧 token 即失效。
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
        if (requireSecret && (secret.trim().isEmpty() || DEMO_SECRET.equals(secret)
                || secret.getBytes(StandardCharsets.UTF_8).length < 32)) {
            throw new IllegalStateException("prod 环境需要用 XJT_AUTH_SECRET 配置至少 32 字节的独立随机密钥");
        }
        if (DEMO_SECRET.equals(secret)) {
            log.warn("正在使用演示用 token 密钥，生产环境请设置环境变量 XJT_AUTH_SECRET");
        }
    }

    /** tokenVersion 取自账号当前值；退出登录或修改口令后账号版本 +1，之前签发的 token 全部失效 */
    public String issue(String username, String role, int tokenVersion) {
        long expireAt = System.currentTimeMillis() + ttlHours * 3600_000L;
        String payload = username + "|" + role + "|" + expireAt + "|" + tokenVersion;
        String body = encode(payload.getBytes(StandardCharsets.UTF_8));
        return body + "." + encode(sign(body));
    }

    /** 旧版 token 只有三段（无版本号），按版本 0 处理，升级后不会把已登录的人全部踢下线 */
    public static int tokenVersionOf(String[] fields) {
        if (fields == null || fields.length < 4) {
            return 0;
        }
        try {
            return Integer.parseInt(fields[3]);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * @return 校验通过时返回 payload 各段（username|role|过期时间[|版本]）；失败返回 null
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
        if (fields.length != 3 && fields.length != 4) {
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
