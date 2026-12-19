package com.szh.common.utils.sign;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * RSA 加密解密工具类
 * 用于前端密码加密传输
 *
 * @author admin
 */
public class RsaUtils {
    private static final Logger log = LoggerFactory.getLogger(RsaUtils.class);

    /**
     * RSA 密钥长度，建议 2048 位
     */
    private static final int KEY_SIZE = 2048;

    /**
     * 加密算法
     */
    private static final String ALGORITHM = "RSA";

    /**
     * 生成密钥对
     *
     * @return KeyPair 包含公钥和私钥
     */
    public static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator keyPairGen = KeyPairGenerator.getInstance(ALGORITHM);
            keyPairGen.initialize(KEY_SIZE);
            return keyPairGen.generateKeyPair();
        } catch (Exception e) {
            log.error("生成 RSA 密钥对失败", e);
            throw new RuntimeException("生成 RSA 密钥对失败", e);
        }
    }

    /**
     * 获取公钥字符串（Base64 编码）
     */
    public static String getPublicKeyString(KeyPair keyPair) {
        PublicKey publicKey = keyPair.getPublic();
        return Base64.getEncoder().encodeToString(publicKey.getEncoded());
    }

    /**
     * 获取私钥字符串（Base64 编码）
     */
    public static String getPrivateKeyString(KeyPair keyPair) {
        PrivateKey privateKey = keyPair.getPrivate();
        return Base64.getEncoder().encodeToString(privateKey.getEncoded());
    }

    /**
     * 从 Base64 字符串恢复公钥
     */
    public static PublicKey getPublicKeyFromString(String publicKeyString) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(publicKeyString);
            X509EncodedKeySpec spec = new X509EncodedKeySpec(keyBytes);
            KeyFactory keyFactory = KeyFactory.getInstance(ALGORITHM);
            return keyFactory.generatePublic(spec);
        } catch (Exception e) {
            log.error("恢复公钥失败", e);
            throw new RuntimeException("恢复公钥失败", e);
        }
    }

    /**
     * 从 Base64 字符串恢复私钥
     */
    public static PrivateKey getPrivateKeyFromString(String privateKeyString) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(privateKeyString);
            PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(keyBytes);
            KeyFactory keyFactory = KeyFactory.getInstance(ALGORITHM);
            return keyFactory.generatePrivate(spec);
        } catch (Exception e) {
            log.error("恢复私钥失败", e);
            throw new RuntimeException("恢复私钥失败", e);
        }
    }

    /**
     * 公钥加密
     *
     * @param data      明文数据
     * @param publicKey 公钥
     * @return 加密后的 Base64 字符串
     */
    public static String encryptByPublicKey(String data, PublicKey publicKey) {
        try {
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, publicKey);
            byte[] dataBytes = data.getBytes(StandardCharsets.UTF_8);
            byte[] encryptedData = cipher.doFinal(dataBytes);
            return Base64.getEncoder().encodeToString(encryptedData);
        } catch (Exception e) {
            log.error("RSA 公钥加密失败", e);
            throw new RuntimeException("RSA 公钥加密失败", e);
        }
    }

    /**
     * 私钥解密
     *
     * @param encryptedData 加密后的 Base64 字符串
     * @param privateKey    私钥
     * @return 解密后的明文
     */
    public static String decryptByPrivateKey(String encryptedData, PrivateKey privateKey) {
        try {
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, privateKey);
            byte[] dataBytes = Base64.getDecoder().decode(encryptedData);
            byte[] decryptedData = cipher.doFinal(dataBytes);
            return new String(decryptedData, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("RSA 私钥解密失败", e);
            throw new RuntimeException("RSA 私钥解密失败", e);
        }
    }

    /**
     * 私钥解密（便捷方法）
     *
     * @param encryptedData      加密后的 Base64 字符串
     * @param privateKeyString   私钥 Base64 字符串
     * @return 解密后的明文
     */
    public static String decryptByPrivateKey(String encryptedData, String privateKeyString) {
        PrivateKey privateKey = getPrivateKeyFromString(privateKeyString);
        return decryptByPrivateKey(encryptedData, privateKey);
    }
}
