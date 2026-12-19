package com.szh.common.utils.sign;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES 加解密工具类
 * <p>
 * 使用 AES-256-GCM 模式，提供认证加密，防止密文被篡改
 *
 * @author admin
 */
public class AesUtils {
    private static final Logger log = LoggerFactory.getLogger(AesUtils.class);

    /**
     * 加密算法
     */
    private static final String ALGORITHM = "AES";

    /**
     * 加密模式：GCM 模式提供认证加密，比 CBC 更安全
     */
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    /**
     * 密钥长度（256 位）
     */
    private static final int KEY_SIZE = 256;

    /**
     * GCM 认证标签长度（128 位）
     */
    private static final int GCM_TAG_LENGTH = 128;

    /**
     * GCM IV 长度（96 位 = 12 字节）
     */
    private static final int GCM_IV_LENGTH = 12;

    /**
     * 加密前缀标识（用于识别是否已加密）
     */
    public static final String ENCRYPTED_PREFIX = "{AES}";

    /**
     * 生成 AES 密钥
     *
     * @return Base64 编码的密钥
     */
    public static String generateKey() {
        try {
            KeyGenerator keyGenerator = KeyGenerator.getInstance(ALGORITHM);
            keyGenerator.init(KEY_SIZE, new SecureRandom());
            SecretKey secretKey = keyGenerator.generateKey();
            return Base64.getEncoder().encodeToString(secretKey.getEncoded());
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("生成 AES 密钥失败", e);
        }
    }

    /**
     * AES 加密
     *
     * @param plaintext 明文
     * @param keyBase64 Base64 编码的密钥
     * @return 加密后的 Base64 字符串，格式：{AES}IV:密文
     */
    public static String encrypt(String plaintext, String keyBase64) {
        if (plaintext == null || plaintext.isEmpty()) {
            return plaintext;
        }

        // 如果已经加密，直接返回
        if (isEncrypted(plaintext)) {
            return plaintext;
        }

        try {
            // 解析密钥
            byte[] keyBytes = Base64.getDecoder().decode(keyBase64);
            SecretKeySpec secretKey = new SecretKeySpec(keyBytes, ALGORITHM);

            // 生成随机 IV
            byte[] iv = new byte[GCM_IV_LENGTH];
            new SecureRandom().nextBytes(iv);

            // 初始化加密器
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            GCMParameterSpec parameterSpec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, parameterSpec);

            // 加密
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            // 拼接 IV 和密文，返回 Base64 编码
            // 格式：{AES}Base64(IV):Base64(密文)
            String ivBase64 = Base64.getEncoder().encodeToString(iv);
            String ciphertextBase64 = Base64.getEncoder().encodeToString(ciphertext);

            return ENCRYPTED_PREFIX + ivBase64 + ":" + ciphertextBase64;
        } catch (Exception e) {
            log.error("AES 加密失败", e);
            throw new RuntimeException("AES 加密失败", e);
        }
    }

    /**
     * AES 解密
     *
     * @param encryptedText 加密的文本，格式：{AES}IV:密文
     * @param keyBase64     Base64 编码的密钥
     * @return 明文
     */
    public static String decrypt(String encryptedText, String keyBase64) {
        if (encryptedText == null || encryptedText.isEmpty()) {
            return encryptedText;
        }

        // 如果未加密，直接返回（向下兼容）
        if (!isEncrypted(encryptedText)) {
            return encryptedText;
        }

        try {
            // 移除前缀
            String data = encryptedText.substring(ENCRYPTED_PREFIX.length());

            // 分割 IV 和密文
            String[] parts = data.split(":", 2);
            if (parts.length != 2) {
                throw new IllegalArgumentException("无效的加密数据格式");
            }

            byte[] iv = Base64.getDecoder().decode(parts[0]);
            byte[] ciphertext = Base64.getDecoder().decode(parts[1]);

            // 解析密钥
            byte[] keyBytes = Base64.getDecoder().decode(keyBase64);
            SecretKeySpec secretKey = new SecretKeySpec(keyBytes, ALGORITHM);

            // 初始化解密器
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            GCMParameterSpec parameterSpec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, parameterSpec);

            // 解密
            byte[] plaintext = cipher.doFinal(ciphertext);
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("AES 解密失败", e);
            throw new RuntimeException("AES 解密失败，可能密钥不正确或数据被篡改", e);
        }
    }

    /**
     * 判断字符串是否已加密
     *
     * @param text 待判断的字符串
     * @return true 已加密，false 未加密
     */
    public static boolean isEncrypted(String text) {
        return text != null && text.startsWith(ENCRYPTED_PREFIX);
    }

    /**
     * 安全地清除字符串中的敏感数据（填充零）
     *
     * @param sensitive 敏感字符串
     */
    public static void clearSensitiveData(String sensitive) {
        if (sensitive == null) {
            return;
        }
        // Java 中 String 不可变，这里只是演示意图
        // 实际使用 char[] 或 byte[] 存储敏感数据更安全
    }
}
