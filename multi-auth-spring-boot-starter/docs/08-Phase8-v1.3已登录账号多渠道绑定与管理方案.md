# 08. Phase 8（v1.3）：已登录账号多渠道绑定、解绑与首次设密方案

> **前置必读**：实施本方案前请先阅读 [00-全局上下文与架构红线.md](00-全局上下文与架构红线.md) 与 [07-Phase7-v1.2短信多厂商零代码接入方案.md](07-Phase7-v1.2短信多厂商零代码接入方案.md)。
> **核心定位**：在 **100% 遵守开闭原则（OCP）、100% 数据库/ORM/安全框架解耦、既有核心 0 破坏性变更** 的前提下，将“已登录用户查看已绑定渠道、补充绑定新渠道（短信/邮箱/微信及未来任意扩展渠道）、免密注册账号首次设置登录密码、安全解绑渠道（防自锁死）”的 **80% 通用编排与安全护栏下沉至 `multi-auth-spring-boot-starter`**；下游任意 Spring Boot 3.2+ 项目仅需编写 **~35 行纯本表存取胶水代码** 即可平滑接入。

---

## 一、背景与业务痛点

### 1. 现状缺口分析
在 v1.0 ~ v1.2 中，Starter 已完备覆盖 **未登录态** 的多渠道认证与自动/显式注册（`POST /auth/login`、`POST /auth/register`、以及 `auto-register=false` 时凭短期 `pendingToken` 触发的 `POST /auth/bind`）。但在 **用户已登录进入系统后（个人中心 / 账号安全页）**，仍存在以下普遍痛点：

1. **单渠道注册后无法自助扩充登录方式**：
   - 用户首次通过 **微信公众号扫码** 或 **短信验证码** 免密自动注册登录后，系统自动生成账号（如 `wx_a1b2c3d4e5f6`，`password = ""`），但后续无法在个人中心补充绑定手机号、邮箱或其他三方渠道来实现“同一账号、多端多方式互通登录”。
2. **宿主原生个人资料接口缺乏核身与绑定映射**：
   - 以 `ruoyi-springboot3` 为例，`PUT /system/user/profile` 仅直接修改 `sys_user.phonenumber` / `email` 字段，既不校验短信/邮箱验证码，也不写入多渠道映射表（如 `sys_user_auth`），无法用于 `multi-auth` 渠道登录。
3. **免密注册账号无法首次设密**：
   - 免密注册用户的 `password` 为空串，而常规宿主“修改密码”接口（如 `PUT /system/user/profile/updatePwd`）强制要求校验 `oldPassword`，导致免密用户无法在个人中心首次开启“账号密码登录”。
4. **缺乏通用防抢号与防自锁死保护**：
   - 若各业务项目各自手写绑号/解绑接口，极易遗漏“登录验证码与绑号验证码跨场景串用”、“并发抢绑同一手机号/微信号”、“把他人已绑渠道覆盖抢走”、“解绑最后一个登录方式导致账号永久锁死”等高危安全漏洞。

### 2. 建设目标
- **高内聚复用**：直接复用 Starter 已注册的全部 `AuthChannelAdapter`（`password`、`wechat-mp`、`sms`、`email` 以及未来新增的企业微信、钉钉、飞书等），**未来每新增一种登录渠道，自动获得“已登录绑定/解绑”能力，0 重复开发**。
- **彻底解耦数据库与鉴权框架**：Starter **0 SQL、0 JDBC/MyBatis/JPA 依赖、不限定用户表结构、不限定主键类型（`Long` / `String` / `UUID` 均可）、不绑死 Spring Security / Sa-Token / Shiro**。
- **按需渐进激活**：未实现新绑定 SPI 的存量项目升级到 v1.3 后 **0 新增 Bean、0 接口暴露、100% 静默退避**。
- **双模式 Web 接入**：同时支持 **模式 A（纯净 Spring Boot 3 项目零 Controller 开箱即用）** 与 **模式 B（RuoYi 等自定义统一响应体 `AjaxResult` 项目 ~15 行薄转发）**。

---

## 二、架构红线、职责切分与开闭原则（OCP）

### 1. 架构红线与 OCP 零侵入承诺
- **既有类 0 破坏性修改**：
  - `MultiAuthOperations`、`MultiAuthService`、5 大横切面（`security/*`、`state/*`、`http/*`）、全部既有 `AuthChannelAdapter`（`PasswordAuthAdapter`、`WechatMpAuthAdapter`、`SmsAuthAdapter`、`EmailAuthAdapter`）以及既有必选 SPI（`AuthUserResolver`、`AuthTokenIssuer`、`PasswordAuthenticator`）**保持 0 行破坏性修改**。
  - `multi-auth-spring-boot-starter` 模块依赖树保持严格纯净（0 新增三方依赖，Maven Enforcer 三大门禁 100% 通过）。
- **全部增量独立分包**：
  - 新增已登录账号渠道管理编排独立收敛在 `com.xzmobile.platform.multiauth.account` 包与可选自动配置类 `MultiAuthAccountAutoConfiguration` 中。

### 2. Starter 与下游宿主的职责边界（80% vs 20%）

```mermaid
flowchart LR
    subgraph Host["下游任意 Spring Boot 3 项目（20% 薄胶水，~35 行）"]
        H1["当前登录态提取（JWT / Session / Sa-Token -> currentUser）"]
        H2["AuthAccountBindingStore SPI（本库渠道映射表 CRUD + 可选同步主表字段）"]
    end

    subgraph Starter["multi-auth-spring-boot-starter（80% 核心编排与 5 大安全护栏）"]
        S1["1. scene=bind 强制场景隔离（防登录码跨场景串用）"]
        S2["2. 复用 AuthChannelRegistry 全渠道凭证验真 / 密码强度校验"]
        S3["3. 复用 AuthStateStore Redis 分布式并发锁（防并发抢绑）"]
        S4["4. 复用 AuthUserResolver.findUser 防抢号检测（409）与本人重绑幂等"]
        S5["5. 防自锁死解绑护栏（400 CANNOT_UNBIND_LAST_CHANNEL）与统一账号脱敏"]
    end

    H1 -->|"调用 MultiAuthAccountOperations"| S1
    S1 --> S2 --> S3 --> S4 --> S5
    S4 <-->|"isSameUser / saveBinding"| H2
    S5 <-->|"findBindings / removeBinding"| H2
```

| 维度 | Starter 内聚负责（80% 通用能力） | 下游宿主项目负责（20% 胶水代码） |
| :--- | :--- | :--- |
| **渠道发码与 OAuth 授权链接** | 直接复用既有 `MultiAuthOperations.sendChallenge`（带 `@AuthRateLimit` 防刷，`scene="bind"`）与 `authorizeUrl` | 0 代码 |
| **全渠道核身验真** | 自动路由 `SmsAuthAdapter` / `EmailAuthAdapter` / `WechatMpAuthAdapter` / `PasswordAuthAdapter` 校验验证码、OAuth `code/state` 或密码复杂度 | 0 代码 |
| **并发控制与防抢号** | Redis/内存分布式锁 `tryAcquireRegisterLock` + `findUser` 跨账号冲突拦截（HTTP 409）+ 同账号幂等处理 | 仅提供 1 行 `isSameUser(U a, U b)` 主键比对 |
| **防自锁死与隐私脱敏** | 统计有效登录方式总数、计算 `removable` 状态、拦截最后 1 个渠道解绑（HTTP 400）、内置 `PrincipalMasker` 统一脱敏 | 0 代码 |
| **会话提取与持久化落库** | 不碰 `SecurityContext`、不写任何 SQL | 从自身框架取 `currentUser`；对自有表执行 `SELECT` / `INSERT` / `DELETE`（及可选刷新缓存会话） |

---

## 三、Starter 增量代码目录与核心契约设计

### 1. 增量文件清单
```text
multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/
├── account/
│   ├── MultiAuthAccountOperations.java          # 【新增】已登录账号多渠道查询/绑定/解绑门面接口
│   ├── MultiAuthAccountService.java             # 【新增】核心编排实现（5 大内置安全护栏）
│   └── PrincipalMasker.java                     # 【新增】手机号/邮箱/OpenID/用户名统一隐私脱敏工具
├── autoconfigure/
│   └── MultiAuthAccountAutoConfiguration.java   # 【新增】@ConditionalOnBean(AuthAccountBindingStore.class) 按需装配
├── exception/
│   └── AuthErrorCode.java                       # 【纯增量】补充 IDENTITY_ALREADY_BOUND(409) 与 CANNOT_UNBIND_LAST_CHANNEL(400)
├── model/
│   ├── AuthAccountBindRequest.java              # 【新增】已登录绑定请求 DTO
│   ├── AuthAccountUnbindRequest.java            # 【新增】已登录解绑请求 DTO
│   └── AuthChannelBinding.java                  # 【新增】已绑定渠道视图模型（含脱敏标识与 removable 布尔值）
├── spi/
│   ├── AuthAccountBindingStore.java             # 【新增-可选 SPI】数据库无关的账号渠道持久化契约
│   └── CurrentAuthUserProvider.java             # 【新增-可选 SPI】Web 开箱模式下提取当前已登录用户 U
└── web/
    └── MultiAuthAccountController.java          # 【新增-可选入口】仅在 web.enabled=true 且存在 CurrentAuthUserProvider 时激活
```
并在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 末尾注册 `MultiAuthAccountAutoConfiguration`。

---

### 2. 错误码增量扩展（`AuthErrorCode`）

在既有 13 个枚举常量之后纯增量追加 2 个语义化错误码（既有枚举名称、顺序与 HTTP 状态码不变）：

```java
IDENTITY_ALREADY_BOUND("IDENTITY_ALREADY_BOUND", 409, "Authentication identity is already bound to another account"),
CANNOT_UNBIND_LAST_CHANNEL("CANNOT_UNBIND_LAST_CHANNEL", 400, "Cannot unbind the last remaining login channel");
```

---

### 3. 数据模型契约（`model/`）

#### （1）`AuthChannelBinding`（已绑定渠道脱敏视图）
```java
package com.xzmobile.platform.multiauth.model;

import java.time.Instant;

/**
 * View model representing a single authentication channel bound to an account.
 * Raw openId / phone / email is never exposed directly; {@code maskedPrincipal} is safe for UI display.
 */
public class AuthChannelBinding {

    /** 渠道标识，如 "password", "sms", "email", "wechat-mp" */
    private String channel;

    /** 应用标识，默认 "default" */
    private String appKey = AuthLoginRequest.DEFAULT_APP_KEY;

    /** 脱敏后的展示标识，如 "138****8000"、"a***@example.com"、"o6_b****x9z" 或用户名 */
    private String maskedPrincipal;

    /** 三方昵称（可选，如微信昵称） */
    private String nickname;

    /** 三方头像 URL（可选） */
    private String avatar;

    /** 绑定时间（可选） */
    private Instant boundAt;

    /**
     * 是否允许前端解绑（由 Starter 自动计算）：
     * - 当用户仅剩最后 1 种可用登录方式时固定为 false；
     * - "password" 渠道固定为 false（密码不支持“解绑置空”，仅支持修改密码）。
     */
    private boolean removable;

    // 标准构造器、Builder、Getter / Setter 略
}
```

#### （2）`AuthAccountBindRequest`（已登录绑定请求）
```java
package com.xzmobile.platform.multiauth.model;

import org.springframework.util.StringUtils;

/**
 * Request payload for binding an additional login channel (or setting an initial password)
 * on an already-authenticated user account.
 */
public class AuthAccountBindRequest {

    /** 目标绑定渠道，如 "sms"、"email"、"wechat-mp"、"password" */
    private String channel;

    /** 目标应用标识，为空时回退为 "default" */
    private String appKey = AuthLoginRequest.DEFAULT_APP_KEY;

    /**
     * 渠道主体标识：
     * - sms: 手机号
     * - email: 邮箱地址
     * - password: 登录用户名（为空时可由宿主默认采用当前用户的既有用户名；也支持将自动生成的 wx_xxx 改为自定义用户名）
     * - wechat-mp 等 OAuth2 渠道: 无需传（由 code 换取 openId）
     */
    private String principal;

    /**
     * 凭证或挑战验证码：
     * - sms / email: 6 位验证码（对应 scene = "bind"）
     * - password: 新密码明文或 RSA 密文
     */
    private String credential;

    /** OAuth2 回调授权码（wechat-mp 等渠道必填） */
    private String oauthCode;

    /** OAuth2 防 CSRF state（wechat-mp 等渠道必填） */
    private String state;

    public String resolvedAppKey() {
        return StringUtils.hasText(appKey) ? appKey.trim() : AuthLoginRequest.DEFAULT_APP_KEY;
    }

    // Getter / Setter 略
}
```

#### （3）`AuthAccountUnbindRequest`（已登录解绑请求）
```java
package com.xzmobile.platform.multiauth.model;

import org.springframework.util.StringUtils;

public class AuthAccountUnbindRequest {

    private String channel;
    private String appKey = AuthLoginRequest.DEFAULT_APP_KEY;

    public String resolvedAppKey() {
        return StringUtils.hasText(appKey) ? appKey.trim() : AuthLoginRequest.DEFAULT_APP_KEY;
    }

    // Getter / Setter 略
}
```

---

### 4. 可选 SPI 契约（`spi/`，100% 数据库与框架无关）

#### （1）`AuthAccountBindingStore<U>`（核心持久化 SPI，4 个极简方法）
```java
package com.xzmobile.platform.multiauth.spi;

import com.xzmobile.platform.multiauth.model.AuthChannelBinding;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;

import java.util.List;

/**
 * Optional host SPI for managing multi-channel bindings of an already-authenticated user {@code <U>}.
 * Completely decoupled from SQL, ORM (MyBatis/JPA), table schema, and primary-key type (Long/String/UUID).
 *
 * @param <U> host user domain type
 */
public interface AuthAccountBindingStore<U> {

    /**
     * 判断两个宿主用户对象是否代表同一个业务账号（彻底解耦 Long userId / String id / UUID 主键差异）。
     */
    boolean isSameUser(U userA, U userB);

    /**
     * 查询当前用户已生效的全部登录渠道列表。
     * <p>
     * 约定：若当前用户已设置可用登录密码（非免密空密码状态），返回列表中应包含一条
     * {@code channel = "password", appKey = "default"} 的条目，以便 Starter 准确执行“防自锁死”计数
     * 并向前端完整展示当前账号具备的全部登录能力。
     * 返回条目中的 {@code maskedPrincipal} 若未脱敏（或只填了原始标识），Starter 会在出口统一兜底脱敏，
     * 但建议宿主直接调用 {@code PrincipalMasker.mask(channel, rawPrincipal)} 构造，避免原始 openId 外泄。
     */
    List<AuthChannelBinding> findBindings(U currentUser, AuthContext context);

    /**
     * 将已通过 Starter 核身验真且通过并发防抢号检查的渠道身份持久化绑定至 {@code currentUser}。
     *
     * @param currentUser       当前已登录的宿主用户
     * @param verifiedIdentity  已验真的标准化渠道身份
     * @param rawCredential     仅当 {@code channel = "password"}（免密用户首次设密）时传入已通过复杂度校验的明文密码
     *                          （宿主负责使用自身 PasswordEncoder / BCrypt 哈希落库）；其余渠道恒为 {@code null}
     * @param context           请求上下文
     * @return 绑定后的渠道视图（Starter 会自动补齐脱敏与 removable 计算）
     */
    AuthChannelBinding saveBinding(
            U currentUser,
            AuthIdentity verifiedIdentity,
            String rawCredential,
            AuthContext context);

    /**
     * 解除 {@code currentUser} 指定 {@code (channel, appKey)} 的绑定关系。
     * Starter 在调用本方法前已完成“禁止解绑 password 渠道”与“禁止解绑最后 1 种可用登录方式”校验。
     */
    void removeBinding(U currentUser, String channel, String appKey, AuthContext context);
}
```

#### （2）`CurrentAuthUserProvider<U>`（仅模式 A 开箱 Controller 需要的单方法 SPI）
```java
package com.xzmobile.platform.multiauth.spi;

import com.xzmobile.platform.multiauth.model.AuthContext;

/**
 * Optional SPI used only by {@code MultiAuthAccountController} (when {@code multi-auth.web.enabled=true})
 * to resolve the currently authenticated user {@code <U>} from the host security framework
 * (Spring Security, Sa-Token, Shiro, custom JWT filter, etc.).
 */
@FunctionalInterface
public interface CurrentAuthUserProvider<U> {

    /**
     * 返回当前请求对应的已登录用户；若未登录应抛出 {@code MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, ...)}
     * 或宿主自身的未认证异常。
     */
    U requireCurrentUser(AuthContext context);
}
```

---

### 5. 编排门面契约（`account/MultiAuthAccountOperations<U>`）

```java
package com.xzmobile.platform.multiauth.account;

import com.xzmobile.platform.multiauth.model.AuthAccountBindRequest;
import com.xzmobile.platform.multiauth.model.AuthAccountUnbindRequest;
import com.xzmobile.platform.multiauth.model.AuthChannelBinding;
import com.xzmobile.platform.multiauth.model.AuthContext;

import java.util.List;

/**
 * Unified account-level multi-channel binding management facade for authenticated users.
 *
 * @param <U> host user type
 */
public interface MultiAuthAccountOperations<U> {

    /**
     * 查询当前用户已绑定的全部登录方式（自动完成隐私脱敏与 removable 可解绑标识计算）。
     */
    List<AuthChannelBinding> listBindings(U currentUser, AuthContext context);

    /**
     * 为当前已登录用户绑定新登录渠道，或为免密注册用户首次设置登录密码。
     */
    AuthChannelBinding bindChannel(U currentUser, AuthAccountBindRequest request, AuthContext context);

    /**
     * 安全解绑当前用户的指定三方/验证码渠道（内置防自锁死保护）。
     */
    void unbindChannel(U currentUser, AuthAccountUnbindRequest request, AuthContext context);
}
```

---

## 四、Starter 核心编排流程与 5 大内置安全护栏

### 1. 已登录补充绑定全链路时序图

```mermaid
sequenceDiagram
    autonumber
    actor User as 已登录用户（个人中心）
    participant HostCtrl as 宿主 Controller / MultiAuthAccountController
    participant Ops as MultiAuthOperations（既有）
    participant AccSvc as MultiAuthAccountService
    participant Adapter as AuthChannelAdapter（sms/email/wechat-mp/password）
    participant State as AuthStateStore（Redis/InMemory）
    participant Resolver as AuthUserResolver（既有）
    participant Store as AuthAccountBindingStore（新增 SPI）

    opt 挑战类渠道（sms / email）先发绑号验证码
        User->>Ops: POST /auth/challenge/send (channel="sms", scene="bind", target="138...")
        Ops->>State: @AuthRateLimit 防刷校验 + 写入挑战码 Key(sms:bind:138...)
    end
    opt OAuth2 渠道（wechat-mp）先取授权跳转 URL
        User->>Ops: GET /auth/oauth/url?channel=wechat-mp
        Ops->>State: 生成一次性 state 并返回微信授权 URL
    end

    User->>HostCtrl: 提交绑定请求 AuthAccountBindRequest
    HostCtrl->>AccSvc: bindChannel(currentUser, request, context)
    AccSvc->>Adapter: 核身验真（强制 scene="bind" 调 authenticate，或 password 调 prepareForRegister）
    Adapter-->>AccSvc: 返回已验真 AuthIdentity
    AccSvc->>State: tryAcquireRegisterLock(channel, principalId, lockTtl)
    State-->>AccSvc: 获得分布式锁 lockToken
    AccSvc->>Resolver: findUser(verifiedIdentity, context)
    alt 已被其他账号绑定 (!isSameUser)
        AccSvc-->>User: 释放锁并抛 409 IDENTITY_ALREADY_BOUND（防抢号）
    else 已绑定在当前账号名下 (isSameUser)
        alt channel == "password" 且已存在 password 绑定
            AccSvc-->>User: 释放锁并抛 409 IDENTITY_ALREADY_BOUND（严禁免旧密覆盖已有密码）
        else 三方/验证码渠道本人重复绑定或免密账号首次设密
            AccSvc->>Store: saveBinding(currentUser, verifiedIdentity, rawCredentialIfPassword, context)
            AccSvc-->>User: 释放锁并返回脱敏后的 AuthChannelBinding
        end
    else 尚未被任何账号绑定
        AccSvc->>Store: saveBinding(currentUser, verifiedIdentity, rawCredentialIfPassword, context)
        AccSvc-->>User: 释放锁并返回脱敏后的 AuthChannelBinding
    end
```

---

### 2. 五大内置安全护栏实施细则

#### 护栏 1：`scene = "bind"` 挑战码场景强制隔离（杜绝跨场景重放）
- 前端在个人中心触发“发送绑定短信/邮箱验证码”时，直接复用 Starter 既有 `MultiAuthOperations.sendChallenge`，传入 `scene = "bind"`，天然继承切面 1 的冷却时间、单目标日限额与单 IP 日限额（`@AuthRateLimit`）。
- 在 `MultiAuthAccountService.bindChannel` 内部构造 `AuthLoginRequest` 委托 `adapter.authenticate(verifyRequest, safeContext)` 时，**强制硬编码写入 `verifyRequest.setScene("bind")`**（忽略外部请求伪造的 `scene`），确保攻击者无法拿 `scene = "login"` 或 `scene = "register"` 的验证码来调绑号接口。

#### 护栏 2：全渠道验真与“免密账号首次设密防覆盖”保护
- **常规挑战类与 OAuth2 类渠道（`channel != "password"`）**：
  - 将 `AuthAccountBindRequest` 映射为 `AuthLoginRequest`（`channel`、`resolvedAppKey`、`scene = "bind"`、`principal`、`credential`、`oauthCode`、`state`），调用 `adapter.authenticate(verifyRequest, safeContext)` 得到已验真的 `AuthIdentity`。
- **密码渠道首次设密（`channel == "password"`）**：
  - **前置防覆盖检查**：先调用 `bindingStore.findBindings(currentUser, safeContext)` 检查当前用户是否已经拥有 `channel = "password"` 的绑定条目。**若已存在，立即抛出 `MultiAuthException(AuthErrorCode.IDENTITY_ALREADY_BOUND, "Password is already set for current account; please use password change flow")`**——从根源杜绝会话劫持者绕过旧密码校验直接覆盖已有登录密码！
  - **密码强度与可选解密复用**：构造 `AuthRegisterPayload` 调用 `PasswordAuthAdapter.prepareForRegister(payload, safeContext)`，直接复用宿主已实现的 `PasswordAuthenticator.validateForRegister`（如 RuoYi 的 RSA 私钥解密 + `PasswordStrengthUtils` 复杂度校验）。
  - 若宿主 `PasswordAuthenticator` 在 `safeContext` 中放入了解密后的明文属性（约定支持通过标准常量 `AuthContext.ATTR_DECRYPTED_CREDENTIAL = "multi_auth.decrypted_password"` 读取，若无则取 `request.getCredential()`），将其作为 `rawCredential` 传给 `bindingStore.saveBinding(...)` 由宿主执行 BCrypt 哈希落库，随后立即从 `safeContext` 中清除该敏感属性。

#### 护栏 3：复用 `AuthStateStore` 分布式并发锁（防并发抢绑）
- 获取 `verifiedIdentity` 后，复用 `properties.getSecurity().getRegisterLockTtlSeconds()`，调用：
  ```java
  String lockToken = stateStore.tryAcquireRegisterLock(
          identity.getChannel(), identity.getPrincipalId(), lockTtl)
          .orElseThrow(() -> new MultiAuthException(
                  AuthErrorCode.CONCURRENT_AUTH_LOCKED,
                  "Concurrent channel binding in progress, please retry"));
  ```
- 在 `try ... finally` 块中确保 `stateStore.releaseRegisterLock(identity.getChannel(), identity.getPrincipalId(), lockToken)` 100% 释放。

#### 护栏 4：防抢号跨账号冲突检测（409）与本人重绑幂等
- 在分布式锁保护区内，调用既有 `userResolver.findUser(identity, safeContext)`：
  - **若 `existingUser.isPresent()` 且 `!bindingStore.isSameUser(currentUser, existingUser.get())`**：
    - 说明该手机号、邮箱、微信号（含同 `unionId` 关联）或自定义用户名已被系统中**另一个独立账号**占用，严禁静默抢绑，立即抛出 `MultiAuthException(AuthErrorCode.IDENTITY_ALREADY_BOUND, ...)`（HTTP 409）。
  - **若 `existingUser.isEmpty()` 或 `bindingStore.isSameUser(currentUser, existingUser.get())`**：
    - 安全调用 `bindingStore.saveBinding(currentUser, identity, rawCredential, safeContext)`（本人重复绑定三方渠道时可幂等刷新三方昵称/头像并返回脱敏结果）。

#### 护栏 5：防“自锁死”解绑护栏与统一隐私脱敏（`PrincipalMasker`）
- **不可解绑 `password` 渠道**：`unbindChannel` 若收到 `channel = "password"`，直接抛出 `MultiAuthException(AuthErrorCode.UNSUPPORTED_OPERATION, "Password channel cannot be unbound")`。
- **保留至少 1 种可用登录方式**：
  - 调用 `List<AuthChannelBinding> bindings = bindingStore.findBindings(currentUser, safeContext)`；
  - 匹配目标 `(channel, resolvedAppKey)`：若当前用户本来就未绑定该渠道，直接幂等返回；
  - 计算剔除目标渠道后剩余的可用登录方式数量 `remainingCount`：若 `remainingCount < 1`，立即抛出 `MultiAuthException(AuthErrorCode.CANNOT_UNBIND_LAST_CHANNEL, "Cannot unbind the last remaining login channel")`（HTTP 400）。
  - 推论验证：
    - 仅微信免密注册（无密码、仅 1 条 `wechat-mp`）：总数 = 1 → `wechat-mp.removable = false`，后端拒绝解绑；
    - 微信免密注册后，补充绑定了短信（无密码、`wechat-mp` + `sms` 共 2 条）或首次设置了密码（`password` + `wechat-mp` 共 2 条）：总数 = 2 → `wechat-mp.removable = true`，允许安全解绑微信！
- **`PrincipalMasker` 统一脱敏规则**：
  - 手机号（11 位数字）：保留前 3 后 4，中间脱敏为 `138****8000`；
  - 邮箱（含 `@`）：`@` 前保留首字符 + `***`，如 `a***@example.com`；
  - 三方 `openId` / 其他长标识：长度 `> 7` 时保留前 3 后 3 中间 `****`（如 `o6_****x9z`），长度 `<= 7` 时保留首字符 + `****`；
  - `password` 渠道用户名：原样展示用户名（如 `admin`），不暴露密码哈希。

---

### 3. 自动装配与按需激活机制（`MultiAuthAccountAutoConfiguration`）

```java
@AutoConfiguration(after = MultiAuthAutoConfiguration.class)
@ConditionalOnProperty(prefix = "multi-auth", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnBean(AuthAccountBindingStore.class)
public class MultiAuthAccountAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(MultiAuthAccountOperations.class)
    public <U> MultiAuthAccountOperations<U> multiAuthAccountOperations(
            AuthChannelRegistry channelRegistry,
            AuthUserResolver<U> userResolver,
            AuthAccountBindingStore<U> bindingStore,
            AuthStateStore stateStore,
            MultiAuthProperties properties) {
        return new MultiAuthAccountService<>(
                channelRegistry, userResolver, bindingStore, stateStore, properties);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnProperty(prefix = "multi-auth.web", name = "enabled", havingValue = "true", matchIfMissing = true)
    @ConditionalOnBean(CurrentAuthUserProvider.class)
    static class AccountWebConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public <U> MultiAuthAccountController<U> multiAuthAccountController(
                MultiAuthAccountOperations<U> accountOperations,
                CurrentAuthUserProvider<U> currentUserProvider) {
            return new MultiAuthAccountController<>(accountOperations, currentUserProvider);
        }
    }
}
```
- **零侵入退避保证**：任何未声明 `AuthAccountBindingStore` Bean 的项目，`MultiAuthAccountAutoConfiguration` 整体跳过，0 新增 Bean；即便声明了 `AuthAccountBindingStore`，若项目关闭了 `multi-auth.web.enabled=false`（如 RuoYi）或未声明 `CurrentAuthUserProvider`，内置 `MultiAuthAccountController` 也不会注册，绝不绕过宿主权限拦截器。

---

## 五、下游项目接入指南（双模式对比，可迁移任意 Spring Boot 3 项目）

### 模式 A：任意纯净 Spring Boot 3.2+ 项目（0 行 Controller 代码）

适用场景：新建微服务、标准 Spring Security / Sa-Token 项目，直接使用 `multi-auth.web.enabled: true`。

1. **提供 5 行 `CurrentAuthUserProvider` Bean**：
   ```java
   @Bean
   public CurrentAuthUserProvider<AppUser> currentAuthUserProvider(UserRepository repo) {
       return context -> Optional.ofNullable(SecurityContextHolder.getContext().getAuthentication())
               .filter(Authentication::isAuthenticated)
               .flatMap(auth -> repo.findByUsername(auth.getName()))
               .orElseThrow(() -> new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, "请先登录"));
   }
   ```
2. **实现 ~35 行 `AuthAccountBindingStore<AppUser>` Bean**（对自有的 `user_auth_binding` 表做增删查）。
3. **自动获得 3 个标准 REST 端点**（需在宿主安全配置中确保 `${multi-auth.web.base-path:/auth}/account/**` 要求已认证访问，而非匿名放行）：
   - `GET /auth/account/bindings`：查询当前用户已绑定的全部渠道列表；
   - `POST /auth/account/bind`：绑定新渠道（短信/邮箱/微信等）或免密用户首次设密；
   - `DELETE /auth/account/bindings/{channel}?appKey=default`：解绑指定渠道。

---

### 模式 B：`ruoyi-springboot3` 接入方案（复用既有 JWT 鉴权与 `AjaxResult`）

RuoYi 采用 `multi-auth.web.enabled: false` + 统一 `AjaxResult` 响应结构，且 `/system/user/profile/**` 已天然处于 RuoYi `JwtAuthenticationTokenFilter` 登录态保护之下（匿名访问自动返回 401，无需改 `SecurityConfig` 白名单）。

#### 1. 宿主侧代码增量概览
| 层次 | 文件 | 变更说明 |
| :--- | :--- | :--- |
| **Mapper 层** | `SysUserAuthMapper.java` + `SysUserAuthMapper.xml` | 增量新增 1 个按 `(userId, channel, appKey)` 物理删除方法 `deleteByUserIdAndChannel` |
| **SPI 实现层** | `RuoyiAuthAccountBindingStore.java`（新增） | 实现 `AuthAccountBindingStore<SysUser>` 4 个方法（~60 行）：联动 `sys_user_auth` 与 `sys_user` |
| **Controller 层** | `SysProfileController.java` | 在 `/system/user/profile` 下新增 3 个薄转发端点（~25 行），绑定密码/手机/邮箱后同步刷新 `TokenService` 中的 `LoginUser` 缓存 |
| **前端个人中心** | `src/views/system/user/profile/index.vue` + `authBindings.vue`（新增子组件） | 在“个人中心”新增 **“登录方式绑定”** Tab（展示微信/短信/邮箱/密码绑定状态、弹窗发码绑号、微信授权绑定回调、解绑按钮按 `removable` 自动禁用） |

#### 2. `RuoyiAuthAccountBindingStore` 核心联动逻辑要点
- `isSameUser(SysUser a, SysUser b)`：
  - `return a != null && b != null && Objects.equals(a.getUserId(), b.getUserId());`
- `findBindings(SysUser currentUser, AuthContext context)`：
  1. 从数据库加载最新的 `SysUser fresh = userService.selectUserById(currentUser.getUserId())`；
  2. 若 `StringUtils.isNotEmpty(fresh.getPassword())`（非空串，说明已设置可用密码），加入一条 `AuthChannelBinding(channel="password", appKey="default", maskedPrincipal=fresh.getUserName(), boundAt=fresh.getPwdUpdateDate())`；
  3. 查询 `userAuthMapper.selectListByUserId(currentUser.getUserId())`，映射为 `AuthChannelBinding` 列表（调用 `PrincipalMasker.mask(row.getChannel(), row.getOpenId())`）。
- `saveBinding(SysUser currentUser, AuthIdentity identity, String rawCredential, AuthContext context)`（`@Transactional`）：
  - **当 `channel == "password"`（免密用户首次设密）**：
    - 若请求传入了与原自动生成账号（如 `wx_xxx`）不同的新 `username`，校验 `userService.checkUserNameUnique` 通过后一并更新 `user_name`；
    - 使用 `SecurityUtils.encryptPassword(rawCredential)` 生成 BCrypt 哈希并更新 `sys_user.password` 与 `pwd_update_date = new Date()`。
  - **当 `channel != "password"`（绑定 `sms` / `email` / `wechat-mp` 等）**：
    - 幂等写入或更新 `sys_user_auth`（`(channel, app_key, open_id)` 唯一键）；
    - 若绑定的是 `sms` 且 `sys_user.phonenumber` 为空（或需同步更新），同步更新 `sys_user.phonenumber`（先检查 `checkPhoneUnique`）；`email` 同理。
- `removeBinding(SysUser currentUser, String channel, String appKey, AuthContext context)`（`@Transactional`）：
  - 调用 `userAuthMapper.deleteByUserIdAndChannel(currentUser.getUserId(), channel, appKey)`。

#### 3. RuoYi 个人中心 REST 接口约定
| HTTP 方法 & 路径 | 用途 | 核心行为 |
| :--- | :--- | :--- |
| `GET /system/user/profile/auth-bindings` | 获取当前登录用户的全部登录渠道列表 | 调 `accountOperations.listBindings(loginUser.getUser(), ctx)` 返回 `AjaxResult.success(list)` |
| `POST /system/user/profile/auth-bindings` | 绑定新渠道（短信/邮箱/微信）或首次设密 | 调 `accountOperations.bindChannel(...)` → 重新读取最新 `SysUser` 刷新 `tokenService.setLoginUser(loginUser)` → 返回 `AjaxResult.success(binding)` |
| `DELETE /system/user/profile/auth-bindings/{channel}` | 解绑指定渠道（可选 `?appKey=default`） | 调 `accountOperations.unbindChannel(...)` → 返回 `AjaxResult.success()` |

> **复用既有公开端点说明**：个人中心绑定手机号/邮箱前的“获取验证码”直接调用已有的 `POST /auth/challenge/send`（传 `{"channel":"sms","scene":"bind","target":"138..."}`）；绑定微信前的“获取微信授权地址”直接调用已有的 `GET /auth/oauth/url?channel=wechat-mp&redirectUri=...`（回调跳回个人中心或统一回调页带 `?mode=bind` 触发 `POST /system/user/profile/auth-bindings`），**0 重复造轮子**。

---

## 六、测试矩阵与 Windows PowerShell 5.1 验收命令

### 1. Starter 自动化测试矩阵（目标新增 >= 10 个核心用例）

1. **`Phase8AccountBindingTest`（核心编排与 5 大安全护栏测试）**：
   - `shouldListMaskedBindingsAndComputeRemovableFlag`：验证单渠道账号 `removable=false`，双渠道账号三方渠道 `removable=true` 且 `password` 渠道恒为 `removable=false`，手机号/邮箱/OpenID 脱敏符合预期；
   - `shouldBindSmsAndEmailWithBindSceneChallenge`：发送 `scene="bind"` 挑战码后成功绑定手机号与邮箱；
   - `shouldRejectLoginSceneCodeWhenBinding`：拿着 `scene="login"` 发送的验证码调用 `bindChannel` 必须被拒绝（`CHALLENGE_EXPIRED_OR_INVALID`）；
   - `shouldRejectBindingWhenIdentityAlreadyBoundToAnotherUser`：用户 B 尝试绑定用户 A 已绑定的手机号/微信号，必须抛出 `AuthErrorCode.IDENTITY_ALREADY_BOUND`（HTTP 409），且用户 A 原绑定不受影响；
   - `shouldBeIdempotentWhenRebindingOwnIdentity`：用户 A 重复绑定已属于自己的渠道身份，幂等成功返回；
   - `shouldAllowInitialPasswordSetupForPasswordlessUserAndRejectOverwrite`：免密用户首次绑定 `password` 成功落库；已有密码的用户再次调用 `bindChannel(channel="password")` 必须抛 409 拒绝覆盖；
   - `shouldBlockUnbindingLastRemainingChannel`：仅剩 1 种登录方式时调用 `unbindChannel` 必须抛 `CANNOT_UNBIND_LAST_CHANNEL`（HTTP 400）；绑定第 2 种方式后解绑第 1 种方式成功；
   - `shouldRejectUnbindingPasswordChannel`：尝试解绑 `password` 渠道抛 `UNSUPPORTED_OPERATION`；
   - `shouldProtectConcurrentBindingWithDistributedLock`：并发抢锁失败时快速失败返回 `CONCURRENT_AUTH_LOCKED`（HTTP 409）。
2. **`Phase8AccountConditionsTest`（条件装配与静默退避测试）**：
   - 未注册 `AuthAccountBindingStore` Bean 时：`MultiAuthAccountOperations` 与 `MultiAuthAccountController` 均不存在（100% 静默退避）；
   - 注册 `AuthAccountBindingStore` 但 `multi-auth.web.enabled=false` 时：仅注册 `MultiAuthAccountOperations`，不暴露 `MultiAuthAccountController`；
   - 同时注册 `AuthAccountBindingStore` + `CurrentAuthUserProvider` 且 `web.enabled=true` 时：`MultiAuthAccountController` 正常工作。

### 2. Windows PowerShell 5.1 验收命令

```powershell
# 1. Starter 全量编译、单测与 Enforcer 门禁检查（禁用 &&，使用 ; 串联并校验退出码）
Set-Location "G:\java\multi-auth-spring-boot-starter"
& "C:\apache-maven-3.9.9\bin\mvn.cmd" -s D:/env/maven/settings.xml clean test install
if ($LASTEXITCODE -ne 0) { throw "Maven test/install failed: $LASTEXITCODE" }

# 2. 核验 starter 模块依赖树零污染（0 Hutool、0 ORM、0 第三方重型 SDK）
& "C:\apache-maven-3.9.9\bin\mvn.cmd" -s D:/env/maven/settings.xml dependency:tree -pl multi-auth-spring-boot-starter

# 3. 核验 OCP 纪律：既有核心编排、切面与渠道适配器 0 破坏性修改
git diff HEAD -- multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/core/ `
                 multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/security/ `
                 multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/state/ `
                 multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/channel/password/ `
                 multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/channel/wechat/ `
                 multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/channel/email/
```
