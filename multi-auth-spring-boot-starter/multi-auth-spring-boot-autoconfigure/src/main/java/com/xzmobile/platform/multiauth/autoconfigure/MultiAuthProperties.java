package com.xzmobile.platform.multiauth.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Configuration properties for multi-channel authentication under prefix {@code multi-auth}.
 */
@ConfigurationProperties(prefix = "multi-auth")
public class MultiAuthProperties {

    /**
     * Master switch to enable or disable multi-auth auto-configuration.
     */
    private boolean enabled = true;

    /**
     * Whether to automatically register a new host user on first login when no existing user is found.
     * When false, returns a one-time pendingToken for binding or profile completion.
     */
    private boolean autoRegister = true;

    private WebProperties web = new WebProperties();
    private SecurityProperties security = new SecurityProperties();
    private HttpProperties http = new HttpProperties();
    private ChannelsProperties channels = new ChannelsProperties();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isAutoRegister() {
        return autoRegister;
    }

    public void setAutoRegister(boolean autoRegister) {
        this.autoRegister = autoRegister;
    }

    public WebProperties getWeb() {
        return web;
    }

    public void setWeb(WebProperties web) {
        this.web = web != null ? web : new WebProperties();
    }

    public SecurityProperties getSecurity() {
        return security;
    }

    public void setSecurity(SecurityProperties security) {
        this.security = security != null ? security : new SecurityProperties();
    }

    public HttpProperties getHttp() {
        return http;
    }

    public void setHttp(HttpProperties http) {
        this.http = http != null ? http : new HttpProperties();
    }

    public ChannelsProperties getChannels() {
        return channels;
    }

    public void setChannels(ChannelsProperties channels) {
        this.channels = channels != null ? channels : new ChannelsProperties();
    }

    /**
     * Web endpoint properties for out-of-the-box authentication routes.
     */
    public static class WebProperties {

        /**
         * Whether to expose built-in /auth/** REST endpoints by default.
         */
        private boolean enabled = true;

        /**
         * Base request path prefix for built-in authentication endpoints.
         */
        private String basePath = "/auth";

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getBasePath() {
            return basePath;
        }

        public void setBasePath(String basePath) {
            this.basePath = basePath;
        }
    }

    /**
     * Security, rate-limit, replay protection, and state TTL properties.
     */
    public static class SecurityProperties {

        /**
         * Key namespace prefix used for all Redis state keys.
         */
        private String keyPrefix = "multi_auth:";

        /**
         * Time-to-live in seconds for challenge verification codes.
         */
        private long codeTtlSeconds = 300;

        /**
         * Length of numeric challenge verification codes.
         */
        private int codeLength = 6;

        /**
         * Maximum consecutive failed attempts before a challenge code is invalidated.
         */
        private int maxVerifyAttempts = 5;

        /**
         * Cooldown interval in seconds between challenge sends for the same channel and target.
         */
        private long cooldownSeconds = 60;

        /**
         * Maximum challenge sends per target per day.
         */
        private int dailyLimitPerTarget = 10;

        /**
         * Maximum challenge sends per client IP per day.
         */
        private int dailyLimitPerIp = 50;

        /**
         * Time-to-live in seconds for OAuth2 one-time CSRF state tokens.
         */
        private long oauthStateTtlSeconds = 300;

        /**
         * Time-to-live in seconds for pending registration/binding tokens.
         */
        private long pendingTokenTtlSeconds = 300;

        /**
         * Time-to-live in seconds for distributed concurrent registration short locks.
         */
        private long registerLockTtlSeconds = 10;

        /**
         * Whether X-Timestamp / X-Nonce anti-replay protection is enabled.
         */
        private boolean replayEnabled = true;

        /**
         * Allowed clock skew / replay time window in seconds.
         */
        private long replayWindowSeconds = 60;

        /**
         * Time-to-live in seconds for consumed anti-replay nonces.
         */
        private long nonceTtlSeconds = 120;

        public String getKeyPrefix() {
            return keyPrefix;
        }

        public void setKeyPrefix(String keyPrefix) {
            this.keyPrefix = keyPrefix;
        }

        public long getCodeTtlSeconds() {
            return codeTtlSeconds;
        }

        public void setCodeTtlSeconds(long codeTtlSeconds) {
            this.codeTtlSeconds = codeTtlSeconds;
        }

        public int getCodeLength() {
            return codeLength;
        }

        public void setCodeLength(int codeLength) {
            this.codeLength = codeLength;
        }

        public int getMaxVerifyAttempts() {
            return maxVerifyAttempts;
        }

        public void setMaxVerifyAttempts(int maxVerifyAttempts) {
            this.maxVerifyAttempts = maxVerifyAttempts;
        }

        public long getCooldownSeconds() {
            return cooldownSeconds;
        }

        public void setCooldownSeconds(long cooldownSeconds) {
            this.cooldownSeconds = cooldownSeconds;
        }

        public int getDailyLimitPerTarget() {
            return dailyLimitPerTarget;
        }

        public void setDailyLimitPerTarget(int dailyLimitPerTarget) {
            this.dailyLimitPerTarget = dailyLimitPerTarget;
        }

        public int getDailyLimitPerIp() {
            return dailyLimitPerIp;
        }

        public void setDailyLimitPerIp(int dailyLimitPerIp) {
            this.dailyLimitPerIp = dailyLimitPerIp;
        }

        public long getOauthStateTtlSeconds() {
            return oauthStateTtlSeconds;
        }

        public void setOauthStateTtlSeconds(long oauthStateTtlSeconds) {
            this.oauthStateTtlSeconds = oauthStateTtlSeconds;
        }

        public long getPendingTokenTtlSeconds() {
            return pendingTokenTtlSeconds;
        }

        public void setPendingTokenTtlSeconds(long pendingTokenTtlSeconds) {
            this.pendingTokenTtlSeconds = pendingTokenTtlSeconds;
        }

        public long getRegisterLockTtlSeconds() {
            return registerLockTtlSeconds;
        }

        public void setRegisterLockTtlSeconds(long registerLockTtlSeconds) {
            this.registerLockTtlSeconds = registerLockTtlSeconds;
        }

        public boolean isReplayEnabled() {
            return replayEnabled;
        }

        public void setReplayEnabled(boolean replayEnabled) {
            this.replayEnabled = replayEnabled;
        }

        public long getReplayWindowSeconds() {
            return replayWindowSeconds;
        }

        public void setReplayWindowSeconds(long replayWindowSeconds) {
            this.replayWindowSeconds = replayWindowSeconds;
        }

        public long getNonceTtlSeconds() {
            return nonceTtlSeconds;
        }

        public void setNonceTtlSeconds(long nonceTtlSeconds) {
            this.nonceTtlSeconds = nonceTtlSeconds;
        }
    }

    /**
     * Outbound HTTP client timeout properties.
     */
    public static class HttpProperties {

        /**
         * Connection timeout in milliseconds for outbound third-party auth HTTP requests.
         */
        private int connectTimeoutMs = 5000;

        /**
         * Read timeout in milliseconds for outbound third-party auth HTTP requests.
         */
        private int readTimeoutMs = 10000;

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
        }
    }

    /**
     * Multi-appKey channel configurations.
     */
    public static class ChannelsProperties {

        /**
         * Username/password channel configurations keyed by appKey.
         */
        private Map<String, PasswordChannelProperties> password = new LinkedHashMap<>();

        /**
         * WeChat MP / test account OAuth2 channel configurations keyed by appKey.
         */
        private Map<String, WechatMpChannelProperties> wechatMp = new LinkedHashMap<>();

        /**
         * SMS verification code channel configuration.
         */
        private SmsProperties sms = new SmsProperties();

        /**
         * Email verification code channel configuration.
         */
        private EmailProperties email = new EmailProperties();

        public Map<String, PasswordChannelProperties> getPassword() {
            return password;
        }

        public void setPassword(Map<String, PasswordChannelProperties> password) {
            this.password = password != null ? password : new LinkedHashMap<>();
        }

        public Map<String, WechatMpChannelProperties> getWechatMp() {
            return wechatMp;
        }

        public void setWechatMp(Map<String, WechatMpChannelProperties> wechatMp) {
            this.wechatMp = wechatMp != null ? wechatMp : new LinkedHashMap<>();
        }

        public SmsProperties getSms() {
            return sms;
        }

        public void setSms(SmsProperties sms) {
            this.sms = sms != null ? sms : new SmsProperties();
        }

        public EmailProperties getEmail() {
            return email;
        }

        public void setEmail(EmailProperties email) {
            this.email = email != null ? email : new EmailProperties();
        }
    }

    /**
     * Configuration for a single password channel appKey instance.
     */
    public static class PasswordChannelProperties {

        /**
         * Whether this password channel instance is enabled.
         */
        private boolean enabled = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }

    /**
     * Configuration for a single WeChat MP OAuth2 channel appKey instance.
     */
    public static class WechatMpChannelProperties {

        /**
         * Whether this WeChat MP channel instance is enabled.
         */
        private boolean enabled = false;

        /**
         * WeChat Official Account or Test Account AppID.
         */
        private String appId;

        /**
         * WeChat Official Account or Test Account AppSecret.
         */
        private String appSecret;

        /**
         * Default OAuth2 callback redirect URI.
         */
        private String redirectUri;

        /**
         * OAuth2 authorization scope (snsapi_userinfo or snsapi_base).
         */
        private String scope = "snsapi_userinfo";

        /**
         * Allowed redirect hosts when an explicit redirectUri is supplied per request.
         */
        private List<String> allowedRedirectHosts = new ArrayList<>();

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getAppId() {
            return appId;
        }

        public void setAppId(String appId) {
            this.appId = appId;
        }

        public String getAppSecret() {
            return appSecret;
        }

        public void setAppSecret(String appSecret) {
            this.appSecret = appSecret;
        }

        public String getRedirectUri() {
            return redirectUri;
        }

        public void setRedirectUri(String redirectUri) {
            this.redirectUri = redirectUri;
        }

        public String getScope() {
            return scope;
        }

        public void setScope(String scope) {
            this.scope = scope;
        }

        public List<String> getAllowedRedirectHosts() {
            return allowedRedirectHosts;
        }

        public void setAllowedRedirectHosts(List<String> allowedRedirectHosts) {
            this.allowedRedirectHosts = allowedRedirectHosts != null ? allowedRedirectHosts : new ArrayList<>();
        }
    }

    public static class SmsProperties {

        /**
         * Whether the SMS challenge channel is enabled globally.
         */
        private boolean enabled = true;

        /**
         * Built-in SMS provider route (cmcc-mas, aliyun, http, mock).
         */
        private String provider;

        /**
         * Whether the built-in SLF4J {@code MockSmsSender} is activated when no custom {@code SmsSender} bean exists.
         */
        private boolean mockEnabled = false;

        /**
         * Default SMS signature name passed or logged by sender implementations.
         */
        private String signName;

        /**
         * Default SMS template code passed or logged by sender implementations.
         */
        private String templateCode;

        /**
         * Global CMCC Cloud MAS SMS configuration.
         */
        private CmccMasSmsProperties cmccMas = new CmccMasSmsProperties();

        /**
         * Global Aliyun SendSms configuration.
         */
        private AliyunSmsProperties aliyun = new AliyunSmsProperties();

        /**
         * Global generic HTTP template SMS configuration.
         */
        private HttpSmsProperties http = new HttpSmsProperties();

        /**
         * Optional per-appKey SMS channel overrides.
         */
        private Map<String, SmsChannelProperties> apps = new LinkedHashMap<>();

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }

        public boolean isMockEnabled() {
            return mockEnabled;
        }

        public void setMockEnabled(boolean mockEnabled) {
            this.mockEnabled = mockEnabled;
        }

        public String getSignName() {
            return signName;
        }

        public void setSignName(String signName) {
            this.signName = signName;
        }

        public String getTemplateCode() {
            return templateCode;
        }

        public void setTemplateCode(String templateCode) {
            this.templateCode = templateCode;
        }

        public CmccMasSmsProperties getCmccMas() {
            return cmccMas;
        }

        public void setCmccMas(CmccMasSmsProperties cmccMas) {
            this.cmccMas = cmccMas != null ? cmccMas : new CmccMasSmsProperties();
        }

        public AliyunSmsProperties getAliyun() {
            return aliyun;
        }

        public void setAliyun(AliyunSmsProperties aliyun) {
            this.aliyun = aliyun != null ? aliyun : new AliyunSmsProperties();
        }

        public HttpSmsProperties getHttp() {
            return http;
        }

        public void setHttp(HttpSmsProperties http) {
            this.http = http != null ? http : new HttpSmsProperties();
        }

        public Map<String, SmsChannelProperties> getApps() {
            return apps;
        }

        public void setApps(Map<String, SmsChannelProperties> apps) {
            this.apps = apps != null ? apps : new LinkedHashMap<>();
        }
    }

    public static class SmsChannelProperties {

        /**
         * Whether this appKey entry for the SMS channel is enabled.
         */
        private boolean enabled = true;

        /**
         * Optional appKey-specific SMS provider override (cmcc-mas, aliyun, http, mock).
         */
        private String provider;

        /**
         * Optional appKey-specific SMS signature name.
         */
        private String signName;

        /**
         * Optional appKey-specific SMS template code.
         */
        private String templateCode;

        /**
         * Optional appKey-specific CMCC Cloud MAS overrides.
         */
        private CmccMasSmsProperties cmccMas;

        /**
         * Optional appKey-specific Aliyun SMS overrides.
         */
        private AliyunSmsProperties aliyun;

        /**
         * Optional appKey-specific HTTP template SMS overrides.
         */
        private HttpSmsProperties http;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }

        public String getSignName() {
            return signName;
        }

        public void setSignName(String signName) {
            this.signName = signName;
        }

        public String getTemplateCode() {
            return templateCode;
        }

        public void setTemplateCode(String templateCode) {
            this.templateCode = templateCode;
        }

        public CmccMasSmsProperties getCmccMas() {
            return cmccMas;
        }

        public void setCmccMas(CmccMasSmsProperties cmccMas) {
            this.cmccMas = cmccMas;
        }

        public AliyunSmsProperties getAliyun() {
            return aliyun;
        }

        public void setAliyun(AliyunSmsProperties aliyun) {
            this.aliyun = aliyun;
        }

        public HttpSmsProperties getHttp() {
            return http;
        }

        public void setHttp(HttpSmsProperties http) {
            this.http = http;
        }
    }

    /**
     * Submission mode for China Mobile Cloud MAS SMS gateway.
     */
    public enum CmccMasMode {
        TEMPLATE,
        NORMAL
    }

    /**
     * Configuration properties for China Mobile Cloud MAS ({@code cmcc-mas}) SMS provider.
     */
    public static class CmccMasSmsProperties {

        /**
         * CMCC Cloud MAS HTTP JSON endpoint (tmpsubmit or norsubmit).
         */
        private String endpoint;

        /**
         * Enterprise name registered in CMCC Cloud MAS.
         */
        private String ecName;

        /**
         * Interface account username (apId).
         */
        private String apId;

        /**
         * Interface secret key used for MD5 mac signing.
         */
        private String secretKey;

        /**
         * Signature code assigned by CMCC Cloud MAS.
         */
        private String sign;

        /**
         * Template ID for tmpsubmit mode.
         */
        private String templateId;

        /**
         * Content template for norsubmit mode supporting {code}, {ttlMinutes}, and {scene}.
         */
        private String contentTemplate;

        /**
         * Optional extension serial number (defaults to empty string).
         */
        private String addSerial;

        /**
         * Submission mode (TEMPLATE or NORMAL).
         */
        private CmccMasMode mode;

        public String getEndpoint() {
            return endpoint;
        }

        public void setEndpoint(String endpoint) {
            this.endpoint = endpoint;
        }

        public String getEcName() {
            return ecName;
        }

        public void setEcName(String ecName) {
            this.ecName = ecName;
        }

        public String getApId() {
            return apId;
        }

        public void setApId(String apId) {
            this.apId = apId;
        }

        public String getSecretKey() {
            return secretKey;
        }

        public void setSecretKey(String secretKey) {
            this.secretKey = secretKey;
        }

        public String getSign() {
            return sign;
        }

        public void setSign(String sign) {
            this.sign = sign;
        }

        public String getTemplateId() {
            return templateId;
        }

        public void setTemplateId(String templateId) {
            this.templateId = templateId;
        }

        public String getContentTemplate() {
            return contentTemplate;
        }

        public void setContentTemplate(String contentTemplate) {
            this.contentTemplate = contentTemplate;
        }

        public String getAddSerial() {
            return addSerial;
        }

        public void setAddSerial(String addSerial) {
            this.addSerial = addSerial;
        }

        public CmccMasMode getMode() {
            return mode;
        }

        public void setMode(CmccMasMode mode) {
            this.mode = mode;
        }
    }

    /**
     * Configuration properties for Aliyun Dysmsapi ({@code aliyun}) SMS provider.
     */
    public static class AliyunSmsProperties {

        /**
         * Aliyun Dysmsapi endpoint.
         */
        private String endpoint;

        /**
         * Aliyun AccessKey ID.
         */
        private String accessKeyId;

        /**
         * Aliyun AccessKey Secret.
         */
        private String accessKeySecret;

        /**
         * Aliyun SMS signature name.
         */
        private String signName;

        /**
         * Aliyun SMS template code.
         */
        private String templateCode;

        /**
         * Template parameter key for the verification code (defaults to "code").
         */
        private String codeParamName;

        /**
         * Optional template parameter key for TTL minutes.
         */
        private String ttlParamName;

        public String getEndpoint() {
            return endpoint;
        }

        public void setEndpoint(String endpoint) {
            this.endpoint = endpoint;
        }

        public String getAccessKeyId() {
            return accessKeyId;
        }

        public void setAccessKeyId(String accessKeyId) {
            this.accessKeyId = accessKeyId;
        }

        public String getAccessKeySecret() {
            return accessKeySecret;
        }

        public void setAccessKeySecret(String accessKeySecret) {
            this.accessKeySecret = accessKeySecret;
        }

        public String getSignName() {
            return signName;
        }

        public void setSignName(String signName) {
            this.signName = signName;
        }

        public String getTemplateCode() {
            return templateCode;
        }

        public void setTemplateCode(String templateCode) {
            this.templateCode = templateCode;
        }

        public String getCodeParamName() {
            return codeParamName;
        }

        public void setCodeParamName(String codeParamName) {
            this.codeParamName = codeParamName;
        }

        public String getTtlParamName() {
            return ttlParamName;
        }

        public void setTtlParamName(String ttlParamName) {
            this.ttlParamName = ttlParamName;
        }
    }

    /**
     * Configuration properties for generic HTTP template ({@code http}) SMS providers
     * such as Spug, APISpace, Juhe, or internal SMS gateways.
     */
    public static class HttpSmsProperties {

        /**
         * Whether HTTP template SMS sending is explicitly enabled.
         */
        private boolean enabled = false;

        /**
         * Target HTTP URL template supporting placeholders such as {phone}, {code}, {scene}.
         */
        private String url;

        /**
         * HTTP method (POST or GET).
         */
        private String method;

        /**
         * Content-Type header for POST requests (e.g. application/json or application/x-www-form-urlencoded).
         */
        private String contentType;

        /**
         * Custom HTTP request headers supporting placeholder substitution.
         */
        private Map<String, String> headers = new LinkedHashMap<>();

        /**
         * Request body template for POST requests.
         */
        private String bodyTemplate;

        /**
         * Optional dot-separated JSON path used to assert vendor business success.
         */
        private String successJsonPath;

        /**
         * Expected string value at {@code successJsonPath} when asserting vendor business success.
         */
        private String successExpectedValue;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        public String getMethod() {
            return method;
        }

        public void setMethod(String method) {
            this.method = method;
        }

        public String getContentType() {
            return contentType;
        }

        public void setContentType(String contentType) {
            this.contentType = contentType;
        }

        public Map<String, String> getHeaders() {
            return headers;
        }

        public void setHeaders(Map<String, String> headers) {
            this.headers = headers != null ? headers : new LinkedHashMap<>();
        }

        public String getBodyTemplate() {
            return bodyTemplate;
        }

        public void setBodyTemplate(String bodyTemplate) {
            this.bodyTemplate = bodyTemplate;
        }

        public String getSuccessJsonPath() {
            return successJsonPath;
        }

        public void setSuccessJsonPath(String successJsonPath) {
            this.successJsonPath = successJsonPath;
        }

        public String getSuccessExpectedValue() {
            return successExpectedValue;
        }

        public void setSuccessExpectedValue(String successExpectedValue) {
            this.successExpectedValue = successExpectedValue;
        }
    }

    public static class EmailProperties {

        /**
         * Whether the Email challenge channel is enabled globally.
         */
        private boolean enabled = true;

        /**
         * Default sender email address used for {@code SimpleMailMessage.setFrom}.
         */
        private String from;

        /**
         * Default email subject for verification code messages.
         */
        private String subject = "登录验证码";

        /**
         * Default email body template supporting {@code {code}} and {@code {ttlMinutes}} placeholders.
         */
        private String contentTemplate = "您的登录验证码是：{code}，{ttlMinutes} 分钟内有效。如非本人操作请忽略。";

        /**
         * Optional per-appKey email channel overrides.
         */
        private Map<String, EmailChannelProperties> apps = new LinkedHashMap<>();

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getFrom() {
            return from;
        }

        public void setFrom(String from) {
            this.from = from;
        }

        public String getSubject() {
            return subject;
        }

        public void setSubject(String subject) {
            this.subject = subject;
        }

        public String getContentTemplate() {
            return contentTemplate;
        }

        public void setContentTemplate(String contentTemplate) {
            this.contentTemplate = contentTemplate;
        }

        public Map<String, EmailChannelProperties> getApps() {
            return apps;
        }

        public void setApps(Map<String, EmailChannelProperties> apps) {
            this.apps = apps != null ? apps : new LinkedHashMap<>();
        }
    }

    public static class EmailChannelProperties {

        /**
         * Whether this appKey entry for the Email channel is enabled.
         */
        private boolean enabled = true;

        /**
         * Optional appKey-specific sender email address.
         */
        private String from;

        /**
         * Optional appKey-specific email subject.
         */
        private String subject;

        /**
         * Optional appKey-specific email body template.
         */
        private String contentTemplate;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getFrom() {
            return from;
        }

        public void setFrom(String from) {
            this.from = from;
        }

        public String getSubject() {
            return subject;
        }

        public void setSubject(String subject) {
            this.subject = subject;
        }

        public String getContentTemplate() {
            return contentTemplate;
        }

        public void setContentTemplate(String contentTemplate) {
            this.contentTemplate = contentTemplate;
        }
    }
}
