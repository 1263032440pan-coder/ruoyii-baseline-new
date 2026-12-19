package com.szh.common.utils.sign;

/**
 * AES 密钥生成工具
 * 用于生成配置加密所需的 Base64 编码密钥
 *
 * @author admin
 */
public class AesKeyGenerator {
    public static void main(String[] args) {
        System.out.println("=".repeat(80));
        System.out.println("AES 密钥生成工具");
        System.out.println("=".repeat(80));
        System.out.println();

        // 生成新密钥
        String key = AesUtils.generateKey();
        System.out.println("生成的 AES-256 密钥（Base64 编码）：");
        System.out.println(key);
        System.out.println();

        System.out.println("请将此密钥配置到 application.yml 或环境变量中：");
        System.out.println("方式1 - application.yml：");
        System.out.println("  config:");
        System.out.println("    aes-key: " + key);
        System.out.println();

        System.out.println("方式2 - 环境变量（推荐用于生产环境）：");
        System.out.println("  export CONFIG_AES_KEY=" + key);
        System.out.println();

        // 测试加解密
        String testPlaintext = "Admin123";
        System.out.println("=".repeat(80));
        System.out.println("测试加解密");
        System.out.println("=".repeat(80));
        System.out.println("原始明文：" + testPlaintext);

        try {
            String encrypted = AesUtils.encrypt(testPlaintext, key);
            System.out.println("加密结果：" + encrypted);

            String decrypted = AesUtils.decrypt(encrypted, key);
            System.out.println("解密结果：" + decrypted);

            System.out.println();
            System.out.println("加解密测试：" + (testPlaintext.equals(decrypted) ? "成功 ✓" : "失败 ✗"));
        } catch (Exception e) {
            System.err.println("加解密测试失败：" + e.getMessage());
            e.printStackTrace();
        }

        System.out.println();
        System.out.println("=".repeat(80));
        System.out.println("注意事项");
        System.out.println("=".repeat(80));
        System.out.println("1. 请妥善保管此密钥，丢失后将无法解密已加密的配置");
        System.out.println("2. 生产环境建议使用环境变量或配置中心管理密钥");
        System.out.println("3. 不要将密钥提交到版本控制系统");
        System.out.println("4. 定期更换密钥以提高安全性");
    }
}
