# multi-auth-spring-boot-starter

面向 Spring Boot 3.2+（JDK 17）的**无侵入多渠道身份认证基础设施 Starter**。通过「单向 SPI 反转 + 5 大横切切面 + 渠道适配器模板」，将限流防重放、原子一次性状态机、出站审计、并发注册分布式锁、首登自动注册或待绑定票据（`NEED_BIND_OR_PROFILE` / `pendingToken`）等横切能力沉淀进 Starter；宿主业务系统无需引入特定 ORM 或安全框架，即可零冲突接入并按开闭原则（OCP）快速扩展新渠道。

---

## 核心特性

- **零传递污染，纯正单向依赖**：`multi-auth-spring-boot-starter` 仅依赖 `multi-auth-spring-boot-autoconfigure` 与屏蔽了日志实现的 `spring-boot-starter`；不引入 MyBatis、Spring Security、Sa-Token、Hutool、Fastjson 等业务强耦合依赖，可同时服务于 RuoYi、单体 Spring Boot、微服务网关等多种宿主架构。
- **开箱即用 4 大认证渠道（支持 `appKey` 多租户/多实例配置）**：
  - `password`：账号密码登录/注册（委托宿主 `PasswordAuthenticator` SPI）
  - `wechat-mp`：微信公众号 / 测试号 OAuth2 授权登录（兼容 `text/plain` JSON 响应，支持防重放与开放重定向域名白名单）
  - `sms`：短信验证码登录/绑定（基于 `AbstractChallengeChannelAdapter` 模板，内置开发联调用 `MockSmsSender`，生产可无缝替换为 `SmsSender` 自定义实现，如 SMS4J）
  - `email`：邮箱验证码登录/绑定（按需感知 `JavaMailSender`，无 Mail 依赖或 Bean 时静默退避，0 启动报错）
- **5 大横切安全与稳定性切面**：
  1. **Redis + Lua 原子风控与防重放**：挑战码发送冷却时间（`cooldown-seconds`）、单目标日上限、单 IP 日上限、最大试错次数销毁（`max-verify-attempts`）、`X-Timestamp` / `X-Nonce` 请求防重放；无 Redis 时自动降级为内存实现 `InMemoryAuthStateStore`。
  2. **OAuth State 与 Pending Token 状态机**：一次性防 CSRF `state` 原子消费（`consume_state.lua`），首次登录支持全局 `auto-register=true` 分布式锁并发注册，或 `auto-register=false` 返回 `pendingToken` 引导 `/auth/bind`。
  3. **统一出站 HTTP 审计与脱敏**：基于 Spring 6.1 `RestClient` + `MultiAuthHttpExecutor`，自动对 `secret` / `access_token` / `code` 等敏感字段脱敏并发布 `MultiAuthOutboundHttpEvent` 审计事件。
  4. **统一 REST 入口与异常隔离**：`@RestController` 默认暴露 `${multi-auth.web.base-path:/auth}` 端点，`@RestControllerAdvice` 仅作用于认证控制器包并透传 `MultiAuthException`。
  5. **渠道模板抽象与纯增量扩展**：继承 `AbstractOAuthChannelAdapter` 或 `AbstractChallengeChannelAdapter`，配合独立 `@AutoConfiguration` 类注册为 Spring Bean，`AuthChannelRegistry` 自动收集，无需修改 Starter 核心编排与切面代码。

---

## 环境要求与 Maven 坐标

- **JDK**: 17+
- **Spring Boot**: 3.2.x
- **可选中间件 / 依赖**：
  - Redis：接入 `spring-boot-starter-data-redis` 后自动切换为 `RedisAuthStateStore`（Lua 原子脚本）；未接入时自动回退 `InMemoryAuthStateStore`。
  - Email：宿主引入 `spring-boot-starter-mail` 并配置 `spring.mail.*` 生成 `JavaMailSender` Bean 后，自动启用 `email` 渠道。

### Maven 坐标

```xml
<dependency>
    <groupId>com.xzmobile.platform</groupId>
    <artifactId>multi-auth-spring-boot-starter</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

> 若使用公司 Nexus 私服，请在 `pom.xml` 或 Maven `settings.xml` 中配置私服 Snapshot/Release 仓库：
> - Snapshot: `https://36.150.215.20:18081/repository/maven-snapshots/`
> - Release: `https://36.150.215.20:18081/repository/maven-releases/`

---

## 5 分钟快速接入（仅需 2 个必选 SPI Bean）

> 更完整的建表 DDL、事务/并发兜底、RuoYi/Spring Security 集成避坑与前端对接细节，请直接参阅：
> [宿主胶水代码开发手册](docs/接入指南-宿主胶水代码开发手册.md)

Starter 通过反转控制将“用户体系查库/建号/绑定”与“业务 Token 签发（JWT / Sa-Token / Redis Session）”保留在宿主工程中。宿主只需向 Spring 容器注册以下 **2 个必选 Bean**，即可立刻启动：

### 1. 实现 `AuthUserResolver<U>`（必选）

```java
@Component
public class HostAuthUserResolver implements AuthUserResolver<SysUser> {

    @Override
    public Optional<SysUser> findUser(AuthIdentity identity, AuthContext context) {
        // 根据 identity.getChannel() + appKey + principalId / unionId 查询宿主已有用户
        return userService.findByAuthIdentity(identity);
    }

    @Override
    public SysUser registerUser(AuthIdentity identity, AuthRegisterPayload payload, AuthContext context) {
        // auto-register=true 或显式 /auth/register 时被调用（已在 Redis 分布式锁保护下执行）
        return userService.createAndBindUser(identity, payload);
    }

    @Override
    public SysUser bindUser(AuthIdentity identity, AuthBindPayload payload, AuthContext context) {
        // auto-register=false 且前端拿着 pendingToken 调用 /auth/bind 时被调用
        return userService.bindExistingUser(identity, payload);
    }
}
```

### 2. 实现 `AuthTokenIssuer<U, T>`（必选）

```java
@Component
public class HostAuthTokenIssuer implements AuthTokenIssuer<SysUser, LoginTokenVo> {

    @Override
    public LoginTokenVo issue(SysUser user, AuthIdentity identity, AuthContext context) {
        // 使用宿主自身的 JWT / Spring Security / Sa-Token 生成业务登录态并返回
        String jwt = tokenService.createToken(user, context);
        return new LoginTokenVo(jwt);
    }
}
```

### 3. 按需补充渠道 SPI（用到对应渠道时再提供）

- **启用 `password` 渠道**：实现 `PasswordAuthenticator<U>` Bean，负责校验密码与注册密码策略校验。
- **启用 `sms` 渠道（v1.2 支持纯 YAML 零代码接入）**：
  - 零代码内置厂商：只需在 YAML 设置 `multi-auth.channels.sms.provider` 为 `cmcc-mas`（中国移动云MAS）、`aliyun`（阿里云短信 `SendSms` V3 签名）、`http`（Spug / APISpace / 聚合数据 / 自建 HTTP 网关）或 `mock`，无需手写 `SmsSender` Bean（亦支持在 `apps.<appKey>` 下按业务线混用不同厂商）。
  - 宿主接管：若宿主容器自定义注册了 `SmsSender` Bean，将自动拥有最高优先级并接管全部内置发送器。
  - 开发联调：设置 `multi-auth.channels.sms.mock-enabled=true` 或 `provider=mock`，Starter 将自动注入 `MockSmsSender`，把脱敏手机号与验证码输出至 SLF4J 日志。
- **启用 `email` 渠道**：引入 `spring-boot-starter-mail` 并配置 `spring.mail.*` 即可。

### 4. 按需启用已登录账号多渠道绑定与管理（v1.3，可选 SPI）

- 实现 `AuthAccountBindingStore<U>` Bean 后，Starter 自动装配 `MultiAuthAccountOperations<U>`，为已登录账号提供**渠道列表脱敏查询、`scene="bind"` 验证码/OAuth2 绑定、免密账号首次设密（防覆盖）、防抢号冲突检测（409）及防自锁死解绑（400）**能力，100% 解耦数据库与主键类型。
- **模式 A（零 Controller 开箱即用）**：`multi-auth.web.enabled=true` 且额外实现单方法 `CurrentAuthUserProvider<U>` Bean，自动暴露 `/auth/account/bindings`、`/auth/account/bind`、`/auth/account/bindings/{channel}`。
- **模式 B（自定义响应体宿主薄转发）**：`multi-auth.web.enabled=false`，宿主在自有 Controller 直接注入 `MultiAuthAccountOperations<U>` 包装返回值即可；未注册 `AuthAccountBindingStore` 的存量项目完全静默退避。

---

## 完整配置参考（`application.yml`）

```yaml
multi-auth:
  enabled: true                 # 总开关（false 时整套 Starter 自动配置完全退避）
  auto-register: true           # 首次登录未匹配宿主用户时是否自动创建用户；false 时返回 NEED_BIND_OR_PROFILE + pendingToken
  web:
    enabled: true               # 是否注册内置 /auth/** REST 控制器
    base-path: /auth            # 统一认证端点基础路径
  security:
    key-prefix: "multi_auth:"   # Redis Key 命名前缀（多项目共用 Redis 时建议隔离前缀）
    code-ttl-seconds: 300       # 短信/邮箱验证码有效期（秒）
    code-length: 6              # 数字验证码位数（最小 4 位）
    max-verify-attempts: 5      # 验证码连续错误上限，达到后立即销毁验证码并抛出 CHALLENGE_ATTEMPTS_EXCEEDED
    cooldown-seconds: 60        # 同渠道同目标发送冷却间隔（秒）
    daily-limit-per-target: 10  # 单目标（手机号/邮箱）每日发送次数上限
    daily-limit-per-ip: 50      # 单客户端 IP 每日发送次数上限
    oauth-state-ttl-seconds: 300
    pending-token-ttl-seconds: 300
    register-lock-ttl-seconds: 10
    replay-enabled: true        # 是否启用 X-Timestamp / X-Nonce 防重放校验
    replay-window-seconds: 60   # 防重放允许时钟偏移窗口（秒）
    nonce-ttl-seconds: 120
  http:
    connect-timeout-ms: 5000
    read-timeout-ms: 10000
  channels:
    password:
      default:
        enabled: true
    wechat-mp:
      default:
        enabled: false
        app-id: "<YOUR_WECHAT_APP_ID>"
        app-secret: "<YOUR_WECHAT_APP_SECRET>"
        redirect-uri: "https://your-domain.example.com/auth/callback/wechat-mp"
        scope: "snsapi_userinfo"
        allowed-redirect-hosts:
          - "your-domain.example.com"
    sms:
      enabled: true
      provider: cmcc-mas          # 可选：cmcc-mas | aliyun | http | mock（优先级：自定义 SmsSender > 原生 provider > mock）
      mock-enabled: false         # 设为 true 且无自定义/原生 provider 时启用 MockSmsSender 日志输出
      sign-name: "<YOUR_SMS_SIGN>"
      template-code: "<YOUR_SMS_TEMPLATE_CODE>"
      cmcc-mas:                   # 中国移动云MAS（provider=cmcc-mas）
        endpoint: "https://112.35.1.155:1992/sms/tmpsubmit"
        ec-name: "${CMCC_MAS_EC_NAME:}"
        ap-id: "${CMCC_MAS_AP_ID:}"
        secret-key: "${CMCC_MAS_SECRET_KEY:}"
        sign: "${CMCC_MAS_SIGN:}"
        template-id: "${CMCC_MAS_TEMPLATE_ID:}"
        mode: TEMPLATE            # TEMPLATE（tmpsubmit）或 NORMAL（norsubmit）
      aliyun:                     # 阿里云短信 ACS3-HMAC-SHA256（provider=aliyun）
        endpoint: "https://dysmsapi.aliyuncs.com"
        access-key-id: "${ALIYUN_SMS_AK:}"
        access-key-secret: "${ALIYUN_SMS_SK:}"
        sign-name: "${ALIYUN_SMS_SIGN:}"
        template-code: "${ALIYUN_SMS_TPL_CODE:}"
        code-param-name: "code"
      http:                       # 通用 HTTP 模板（provider=http，适用 Spug / APISpace / 聚合数据 / 自建网关）
        enabled: false
        method: POST
        url: "https://push.spug.cc/send/${SPUG_TEMPLATE_CODE:}"
        content-type: application/json
        body-template: '{"name":"登录验证码","code":"{code}","targets":"{phone}"}'
        success-json-path: "code"
        success-expected-value: "200"
      apps:                       # 可选按 appKey 覆写配置或混用不同短信厂商
        default:
          enabled: true
        marketing:
          enabled: true
          provider: http
          http:
            method: POST
            url: "https://eolink.o.apispace.com/sms/send"
            content-type: application/x-www-form-urlencoded
            headers:
              X-APISpace-Token: "${APISPACE_TOKEN:}"
            body-template: "mobile={phone}&param={code},{ttlMinutes}"
            success-json-path: "code"
            success-expected-value: "000000"
    email:
      enabled: true
      from: "noreply@example.com"
      subject: "登录验证码"
      content-template: "您的登录验证码是：{code}，{ttlMinutes} 分钟内有效。如非本人操作请忽略。"
      apps:                     # 可选按 appKey 覆写配置
        default:
          enabled: true
```

---

## 内置 REST 端点与各渠道调用说明

> 当 `multi-auth.security.replay-enabled=true` 时，`POST` 请求（`/challenge/send`、`/login`、`/register`、`/bind`）需携带防重放请求头：
> - `X-Timestamp`: 当前 Unix 毫秒或秒时间戳（与服务端时间差不超过 `replay-window-seconds`）
> - `X-Nonce`: 单次请求唯一随机串

| 端点 | 方法 | 适用场景 | 核心参数 |
| :--- | :--- | :--- | :--- |
| `/auth/oauth/url` | `GET` | 获取 OAuth2 授权跳转链接与防 CSRF `state` | `channel=wechat-mp`, `appKey`, `redirectUri`, `scope` |
| `/auth/callback/{channel}` | `GET` / `POST` | OAuth2 回调换取身份并完成登录 / 待绑定 | `code`, `state`, `appKey` |
| `/auth/challenge/send` | `POST` | 发送短信或邮箱验证码（受限流切片保护） | `{"channel":"sms\|email","target":"...","scene":"login","appKey":"default"}` |
| `/auth/login` | `POST` | 通用登录（支持 `password` / `sms` / `email` 等） | `{"channel":"sms","principal":"13800138000","credential":"123456"}` |
| `/auth/register` | `POST` | 显式注册并直接签发 Token | `{"channel":"password","principal":"alice","credential":"...","nickname":"Alice"}` |
| `/auth/bind` | `POST` | 使用 `pendingToken` 绑定到宿主已有账号 | `{"pendingToken":"...","bindChannel":"password","principal":"alice","credential":"..."}` |

### 典型响应体说明

- **登录/注册/绑定成功**：
  ```json
  {
    "status": "AUTHENTICATED",
    "channel": "sms",
    "token": "<宿主签发的业务 Token 对象>"
  }
  ```
- **需要绑定已有账号或补充资料**（当 `multi-auth.auto-register=false` 且用户首次使用该渠道登录时）：
  ```json
  {
    "status": "NEED_BIND_OR_PROFILE",
    "channel": "sms",
    "pendingToken": "<一次性绑定票据>"
  }
  ```

---

## 扩展新渠道指南（开闭原则：0 修改核心代码）

无论是内部新增“企微 / 钉钉 / 飞书 / 微信小程序”，还是业务项目自定义第三方登录渠道，都只需 **1 个 Adapter Bean**（30 行核心代码），无需改动 `MultiAuthService`、5 大横切切面或宿主 SPI：

```java
@Component
public class WecomOAuthAdapter extends AbstractOAuthChannelAdapter {

    public WecomOAuthAdapter(AuthStateStore stateStore, MultiAuthHttpExecutor httpExecutor, MultiAuthProperties properties) {
        super(stateStore, httpExecutor, properties);
    }

    @Override
    public String channel() {
        return "wecom";
    }

    @Override
    protected String buildRawAuthorizeUrl(String appKey, String redirectUri, String scope, String state) {
        return "https://open.work.weixin.qq.com/wwopen/sso/qrConnect?...&state=" + state;
    }

    @Override
    protected AuthIdentity exchangeCode(String appKey, AuthLoginRequest request, AuthContext context) {
        // 使用 httpExecutor 发起带脱敏审计的出站调用并组装 AuthIdentity
        return AuthIdentity.builder().channel(channel()).appKey(appKey).principalId(userId).build();
    }
}
```

将适配器注册为 Spring Bean 后，`AuthChannelRegistry` 会自动发现并将其纳入统一登录、注册、并发锁、限流防重放与绑定流程。
