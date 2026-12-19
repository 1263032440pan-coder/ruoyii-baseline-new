package com.szh.framework.web.service;

import com.szh.common.constant.CacheConstants;
import com.szh.common.core.domain.vo.RsaPublicKeyVO;
import com.szh.common.core.redis.RedisCache;
import com.szh.common.utils.sign.RsaUtils;
import com.szh.common.utils.uuid.IdUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.KeyPair;
import java.util.concurrent.TimeUnit;

/**
 * RSA 密钥管理服务
 * 用于登录密码加密传输
 *
 * @author admin
 */
@Service
public class RsaKeyService {
    private static final Logger log = LoggerFactory.getLogger(RsaKeyService.class);

    @Autowired
    private RedisCache redisCache;

    /**
     * 是否启用 RSA 密码加密传输
     */
    @Value("${login.rsa-enabled:true}")
    private boolean rsaEnabled;

    /**
     * RSA 密钥有效期（秒）
     */
    @Value("${login.rsa-key-ttl:60}")
    private int rsaKeyTtl;

    /**
     * Redis 密钥前缀（独立于 login_tokens:*，避免在线用户监控反序列化冲突）
     */
    private static final String RSA_KEY_PREFIX = "login_rsa:";

    /**
     * 生成 RSA 密钥对并存储到 Redis
     *
     * @return RsaPublicKeyVO
     */
    public RsaPublicKeyVO generateAndStoreKeyPair() {
        // 生成密钥对
        KeyPair keyPair = RsaUtils.generateKeyPair();
        String publicKey = RsaUtils.getPublicKeyString(keyPair);
        String privateKey = RsaUtils.getPrivateKeyString(keyPair);

        // 生成唯一标识
        String uuid = IdUtils.fastSimpleUUID();

        // 存储私钥到 Redis（公钥返回给前端，私钥仅后端持有）
        String redisKey = RSA_KEY_PREFIX + uuid;
        redisCache.setCacheObject(redisKey, privateKey, rsaKeyTtl, TimeUnit.SECONDS);

        log.debug("生成 RSA 密钥对，uuid: {}, 有效期: {} 秒", uuid, rsaKeyTtl);

        // 返回公钥信息
        return new RsaPublicKeyVO(uuid, publicKey, rsaEnabled);
    }

    /**
     * 获取私钥
     *
     * @param uuid 密钥唯一标识
     * @return 私钥 Base64 字符串，不存在返回 null
     */
    public String getPrivateKey(String uuid) {
        if (uuid == null || uuid.trim().isEmpty()) {
            return null;
        }
        String redisKey = RSA_KEY_PREFIX + uuid;
        return redisCache.getCacheObject(redisKey);
    }

    /**
     * 删除私钥（一次性使用）
     *
     * @param uuid 密钥唯一标识
     */
    public void deletePrivateKey(String uuid) {
        if (uuid == null || uuid.trim().isEmpty()) {
            return;
        }
        String redisKey = RSA_KEY_PREFIX + uuid;
        redisCache.deleteObject(redisKey);
        log.debug("删除 RSA 私钥，uuid: {}", uuid);
    }

    /**
     * 是否启用 RSA 加密
     */
    public boolean isRsaEnabled() {
        return rsaEnabled;
    }
}
