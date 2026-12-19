package com.szh.system.service.impl;

import com.szh.common.annotation.DataSource;
import com.szh.common.constant.CacheConstants;
import com.szh.common.constant.UserConstants;
import com.szh.common.core.redis.RedisCache;
import com.szh.common.core.text.Convert;
import com.szh.common.enums.DataSourceType;
import com.szh.common.exception.ServiceException;
import com.szh.common.utils.StringUtils;
import com.szh.common.utils.sign.AesUtils;
import com.szh.system.domain.SysConfig;
import com.szh.system.mapper.SysConfigMapper;
import com.szh.system.service.ISysConfigService;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 参数配置 服务层实现
 *
 * @author admin
 */
@Service
public class SysConfigServiceImpl implements ISysConfigService {
    private static final Logger log = LoggerFactory.getLogger(SysConfigServiceImpl.class);

    @Autowired
    private SysConfigMapper configMapper;

    @Autowired
    private RedisCache redisCache;

    /**
     * AES 加密密钥（从配置文件读取）
     */
    @Value("${config.aes-key:}")
    private String aesKey;

    /**
     * 是否启用配置加密
     */
    @Value("${config.encryption-enabled:true}")
    private boolean encryptionEnabled;

    /**
     * 需要加密的配置键白名单
     */
    private static final Set<String> ENCRYPTED_CONFIG_KEYS = new HashSet<>(Arrays.asList(
            "sys.user.initPassword"  // 用户默认密码
            // 可以继续添加其他敏感配置，如：
            // "sys.database.password",
            // "sys.redis.password",
            // "sys.smtp.password"
    ));

    /**
     * 项目启动时，初始化参数到缓存
     */
    @PostConstruct
    public void init() {
        loadingConfigCache();
    }

    /**
     * 查询参数配置信息
     *
     * @param configId 参数配置ID
     * @return 参数配置信息
     */
    @Override
    @DataSource(DataSourceType.MASTER)
    public SysConfig selectConfigById(Long configId) {
        SysConfig config = new SysConfig();
        config.setConfigId(configId);
        return configMapper.selectConfig(config);
    }

    /**
     * 根据键名查询参数配置信息
     *
     * @param configKey 参数key
     * @return 参数键值（自动解密）
     */
    @Override
    public String selectConfigByKey(String configKey) {
        String configValue = Convert.toStr(redisCache.getCacheObject(getCacheKey(configKey)));
        if (StringUtils.isNotEmpty(configValue)) {
            // 从缓存读取，需要解密
            return decryptIfNeeded(configKey, configValue);
        }
        SysConfig config = new SysConfig();
        config.setConfigKey(configKey);
        SysConfig retConfig = configMapper.selectConfig(config);
        if (StringUtils.isNotNull(retConfig)) {
            String value = retConfig.getConfigValue();
            // 存入缓存时保持加密状态
            redisCache.setCacheObject(getCacheKey(configKey), value);
            // 返回时解密
            return decryptIfNeeded(configKey, value);
        }
        return StringUtils.EMPTY;
    }

    /**
     * 获取验证码开关
     *
     * @return true开启，false关闭
     */
    @Override
    public boolean selectCaptchaEnabled() {
        String captchaEnabled = selectConfigByKey("sys.account.captchaEnabled");
        if (StringUtils.isEmpty(captchaEnabled)) {
            return true;
        }
        return Convert.toBool(captchaEnabled);
    }

    /**
     * 查询参数配置列表
     *
     * @param config 参数配置信息
     * @return 参数配置集合
     */
    @Override
    public List<SysConfig> selectConfigList(SysConfig config) {
        return configMapper.selectConfigList(config);
    }

    /**
     * 新增参数配置
     *
     * @param config 参数配置信息
     * @return 结果
     */
    @Override
    public int insertConfig(SysConfig config) {
        // 敏感配置自动加密
        encryptIfNeeded(config);

        int row = configMapper.insertConfig(config);
        if (row > 0) {
            redisCache.setCacheObject(getCacheKey(config.getConfigKey()), config.getConfigValue());
        }
        return row;
    }

    /**
     * 修改参数配置
     *
     * @param config 参数配置信息
     * @return 结果
     */
    @Override
    public int updateConfig(SysConfig config) {
        SysConfig temp = configMapper.selectConfigById(config.getConfigId());
        if (!StringUtils.equals(temp.getConfigKey(), config.getConfigKey())) {
            redisCache.deleteObject(getCacheKey(temp.getConfigKey()));
        }

        // 敏感配置自动加密
        encryptIfNeeded(config);

        int row = configMapper.updateConfig(config);
        if (row > 0) {
            redisCache.setCacheObject(getCacheKey(config.getConfigKey()), config.getConfigValue());
        }
        return row;
    }

    /**
     * 批量删除参数信息
     *
     * @param configIds 需要删除的参数ID
     */
    @Override
    public void deleteConfigByIds(Long[] configIds) {
        for (Long configId : configIds) {
            SysConfig config = selectConfigById(configId);
            if (StringUtils.equals(UserConstants.YES, config.getConfigType())) {
                throw new ServiceException(String.format("内置参数【%1$s】不能删除 ", config.getConfigKey()));
            }
            configMapper.deleteConfigById(configId);
            redisCache.deleteObject(getCacheKey(config.getConfigKey()));
        }
    }

    /**
     * 加载参数缓存数据
     */
    @Override
    public void loadingConfigCache() {
        List<SysConfig> configsList = configMapper.selectConfigList(new SysConfig());
        for (SysConfig config : configsList) {
            redisCache.setCacheObject(getCacheKey(config.getConfigKey()), config.getConfigValue());
        }
    }

    /**
     * 清空参数缓存数据
     */
    @Override
    public void clearConfigCache() {
        Collection<String> keys = redisCache.keys(CacheConstants.SYS_CONFIG_KEY + "*");
        redisCache.deleteObject(keys);
    }

    /**
     * 重置参数缓存数据
     */
    @Override
    public void resetConfigCache() {
        clearConfigCache();
        loadingConfigCache();
    }

    /**
     * 校验参数键名是否唯一
     *
     * @param config 参数配置信息
     * @return 结果
     */
    @Override
    public boolean checkConfigKeyUnique(SysConfig config) {
        Long configId = StringUtils.isNull(config.getConfigId()) ? -1L : config.getConfigId();
        SysConfig info = configMapper.checkConfigKeyUnique(config.getConfigKey());
        if (StringUtils.isNotNull(info) && info.getConfigId().longValue() != configId.longValue()) {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    /**
     * 设置cache key
     *
     * @param configKey 参数键
     * @return 缓存键key
     */
    private String getCacheKey(String configKey) {
        return CacheConstants.SYS_CONFIG_KEY + configKey;
    }

    /**
     * 判断配置项是否需要加密
     *
     * @param configKey 配置键
     * @return true 需要加密，false 不需要加密
     */
    @Override
    public boolean isEncryptedConfig(String configKey) {
        return encryptionEnabled && ENCRYPTED_CONFIG_KEYS.contains(configKey);
    }

    /**
     * 加密配置值（如果需要）
     *
     * @param config 配置对象
     */
    private void encryptIfNeeded(SysConfig config) {
        if (!isEncryptedConfig(config.getConfigKey())) {
            return;
        }

        String value = config.getConfigValue();
        if (StringUtils.isEmpty(value) || AesUtils.isEncrypted(value)) {
            return;
        }

        if (StringUtils.isEmpty(aesKey)) {
            log.warn("AES 密钥未配置，无法加密配置项：{}", config.getConfigKey());
            return;
        }

        try {
            String encrypted = AesUtils.encrypt(value, aesKey);
            config.setConfigValue(encrypted);
            log.info("配置项已加密：{}", config.getConfigKey());
        } catch (Exception e) {
            log.error("加密配置项失败：{}", config.getConfigKey(), e);
            throw new ServiceException("加密配置失败");
        }
    }

    /**
     * 解密配置值（如果需要）
     *
     * @param configKey   配置键
     * @param configValue 配置值
     * @return 解密后的值
     */
    private String decryptIfNeeded(String configKey, String configValue) {
        if (!isEncryptedConfig(configKey)) {
            return configValue;
        }

        if (StringUtils.isEmpty(configValue) || !AesUtils.isEncrypted(configValue)) {
            // 未加密的值直接返回（向下兼容）
            return configValue;
        }

        if (StringUtils.isEmpty(aesKey)) {
            log.error("AES 密钥未配置，无法解密配置项：{}", configKey);
            throw new ServiceException("解密配置失败：密钥未配置");
        }

        try {
            return AesUtils.decrypt(configValue, aesKey);
        } catch (Exception e) {
            log.error("解密配置项失败：{}", configKey, e);
            throw new ServiceException("解密配置失败，请检查密钥是否正确");
        }
    }

    /**
     * 加密数据库中的明文配置（用于数据迁移）
     *
     * @return 加密的配置数量
     */
    @Override
    public int encryptPlaintextConfigs() {
        if (!encryptionEnabled) {
            log.warn("配置加密未启用，跳过迁移");
            return 0;
        }

        if (StringUtils.isEmpty(aesKey)) {
            throw new ServiceException("AES 密钥未配置，无法进行迁移");
        }

        int count = 0;
        for (String configKey : ENCRYPTED_CONFIG_KEYS) {
            SysConfig config = new SysConfig();
            config.setConfigKey(configKey);
            SysConfig existingConfig = configMapper.selectConfig(config);

            if (existingConfig == null) {
                log.warn("配置项不存在：{}", configKey);
                continue;
            }

            String value = existingConfig.getConfigValue();
            if (StringUtils.isEmpty(value)) {
                log.warn("配置项值为空：{}", configKey);
                continue;
            }

            if (AesUtils.isEncrypted(value)) {
                log.info("配置项已加密，跳过：{}", configKey);
                continue;
            }

            try {
                String encrypted = AesUtils.encrypt(value, aesKey);
                existingConfig.setConfigValue(encrypted);
                configMapper.updateConfig(existingConfig);

                // 更新缓存
                redisCache.setCacheObject(getCacheKey(configKey), encrypted);

                count++;
                log.info("成功加密配置项：{}", configKey);
            } catch (Exception e) {
                log.error("加密配置项失败：{}", configKey, e);
            }
        }

        log.info("配置迁移完成，共加密 {} 个配置项", count);
        return count;
    }
}
