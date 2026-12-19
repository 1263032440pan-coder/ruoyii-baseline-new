package com.szh.common.utils.sign;

/**
 * 配置加密 SQL 生成器
 * 用于生成加密后的配置值和对应的 SQL 更新语句
 *
 * @author admin
 */
public class ConfigEncryptionSqlGenerator {
    public static void main(String[] args) {
        System.out.println("=".repeat(80));
        System.out.println("配置加密 SQL 生成器");
        System.out.println("=".repeat(80));
        System.out.println();

        // 生成密钥
        String aesKey = AesUtils.generateKey();
        System.out.println("1. 生成的 AES 密钥（请保存到 application.yml）：");
        System.out.println(aesKey);
        System.out.println();

        // 要加密的配置项
        String[][] configs = {
            {"sys.user.initPassword", "7k#mQx9!vLp2nRw8@Hj", "用户默认密码"}
            // 可以添加更多配置项
        };

        System.out.println("2. 加密后的配置值：");
        System.out.println("-".repeat(80));
        for (String[] config : configs) {
            String configKey = config[0];
            String plainValue = config[1];
            String description = config[2];

            String encryptedValue = AesUtils.encrypt(plainValue, aesKey);

            System.out.println("配置项：" + configKey + " (" + description + ")");
            System.out.println("明文值：" + plainValue);
            System.out.println("密文值：" + encryptedValue);
            System.out.println();
        }

        System.out.println("3. SQL 更新语句：");
        System.out.println("-".repeat(80));
        System.out.println("-- 更新配置为加密值");
        for (String[] config : configs) {
            String configKey = config[0];
            String plainValue = config[1];
            String description = config[2];

            String encryptedValue = AesUtils.encrypt(plainValue, aesKey);

            System.out.println("-- " + description);
            System.out.println("UPDATE sys_config");
            System.out.println("SET config_value = '" + encryptedValue + "'");
            System.out.println("WHERE config_key = '" + configKey + "';");
            System.out.println();
        }

        System.out.println("=".repeat(80));
        System.out.println("配置步骤");
        System.out.println("=".repeat(80));
        System.out.println("1. 在 application.yml 中配置密钥：");
        System.out.println("   config:");
        System.out.println("     encryption-enabled: true");
        System.out.println("     aes-key: " + aesKey);
        System.out.println();
        System.out.println("2. 执行上面的 SQL 更新语句");
        System.out.println();
        System.out.println("3. 启动应用，系统会自动解密配置值");
        System.out.println();
        System.out.println("4. 验证：访问接口查询配置，应该返回明文");
        System.out.println("   GET /system/config/configKey/sys.user.initPassword");
        System.out.println("   返回：" + configs[0][1]);
        System.out.println();
        System.out.println("=".repeat(80));
        System.out.println("注意事项");
        System.out.println("=".repeat(80));
        System.out.println("1. 请妥善保管密钥，丢失后将无法解密");
        System.out.println("2. 密钥和密文必须配套使用（同时生成的才能匹配）");
        System.out.println("3. 不要将密钥提交到版本控制系统");
        System.out.println("4. 生产环境建议使用环境变量配置密钥");
    }
}
