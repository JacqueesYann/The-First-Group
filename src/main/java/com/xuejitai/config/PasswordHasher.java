package com.xuejitai.config;

import org.springframework.stereotype.Component;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 口令哈希：PBKDF2-HMAC-SHA256 + 随机盐（JDK 自带，无新增依赖）。
 * <p>
 * 存储格式：{@code pbkdf2$迭代次数$盐(Base64)$哈希(Base64)}。
 * <p>
 * 兼容旧数据：库里若是明文（不以 {@code pbkdf2$} 开头），仍可按明文比对通过，
 * 登录成功后由 {@link #isLegacy(String)} 判断并升级为哈希。
 */
@Component
public class PasswordHasher {

    private static final String PREFIX = "pbkdf2$";
    private static final int ITERATIONS = 120_000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;

    private final SecureRandom random = new SecureRandom();

    /** 生成 10 位数字初始口令，避免使用统一弱口令。 */
    public String randomPassword() {
        StringBuilder sb = new StringBuilder(10);
        for (int i = 0; i < 10; i++) sb.append(random.nextInt(10));
        return sb.toString();
    }

    public String hash(String raw) {
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        byte[] key = derive(raw, salt, ITERATIONS);
        return PREFIX + ITERATIONS + "$" + enc(salt) + "$" + enc(key);
    }

    public boolean matches(String raw, String stored) {
        if (raw == null || stored == null) {
            return false;
        }
        if (isLegacy(stored)) {
            return MessageDigest.isEqual(raw.getBytes(StandardCharsets.UTF_8), stored.getBytes(StandardCharsets.UTF_8));
        }
        String[] parts = stored.split("\\$");
        if (parts.length != 4) {
            return false;
        }
        try {
            int iterations = Integer.parseInt(parts[1]);
            byte[] salt = Base64.getDecoder().decode(parts[2]);
            byte[] expected = Base64.getDecoder().decode(parts[3]);
            return MessageDigest.isEqual(expected, derive(raw, salt, iterations));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** 是否仍是旧的明文口令，需要升级 */
    public boolean isLegacy(String stored) {
        return stored != null && !stored.startsWith(PREFIX);
    }

    private byte[] derive(String raw, byte[] salt, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(raw.toCharArray(), salt, iterations, KEY_BITS);
            try {
                return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            } finally {
                spec.clearPassword();
            }
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("口令哈希失败", e);
        }
    }

    private String enc(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }
}
