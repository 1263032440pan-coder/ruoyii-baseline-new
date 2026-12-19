# RuoYi 基线接入 Multi-Auth 后端与接口提供指南

> **适用基线**：标准 `RuoYi-Vue`（Spring Boot 3 + JDK 17+，包路径 `com.ruoyi.*`）。
> **内容范围**：聚焦 **Multi-Auth 与 RuoYi 基线协作架构**、**后端 8 步接入（每步含设计原因）** 以及 **后端对外提供的 9 个 HTTP 接口契约**。

---

## 一、Multi-Auth 与 RuoYi 基线协作架构

```mermaid
flowchart LR
    FE["前端 / 客户端调用方（匿名访问 /auth/** 或携带 Bearer 访问个人中心）"]
    RYC["RuoYi 薄层 Controller（MultiAuthController / SysProfileController）"]
    GEH["RuoYi GlobalExceptionHandler（捕获异常转 AjaxResult）"]
    STARTER["Multi-Auth Starter 核心引擎（编排 / 限流 / 防重放 / 分布式锁 / 渠道适配）"]
    SPI["RuoYi 单向 SPI 实现（Resolver / TokenIssuer / PasswordAuth / BindingStore）"]
    DB["MySQL & Redis（sys_user / sys_user_auth / login_tokens:* / multi_auth:*）"]

    FE -->|"HTTP 请求"| RYC
    RYC -->|"调用 MultiAuthOperations / MultiAuthAccountOperations"| STARTER
    STARTER -->|"抛出 MultiAuthException"| GEH
    GEH -->|"返回 AjaxResult.error"| FE
    STARTER <-->|"SPI 接口回调"| SPI
    SPI <-->|"查表与签发 RuoYi JWT"| DB
    RYC -->|"返回 AjaxResult.success"| FE
```

| 架构组件 | 所属方 | 在协作中的职责 |
| :--- | :--- | :--- |
| **`MultiAuthController` / `SysProfileController`** | RuoYi 宿主 | 接收外部 HTTP 请求，委派 Starter 执行认证/绑定，并将结果统一包装为 RuoYi `AjaxResult` |
| **`GlobalExceptionHandler`** | RuoYi 宿主 | 拦截 `MultiAuthException`，转为带 `code`、`msg`、`errorCode` 的 `AjaxResult.error` |
| **`MultiAuthOperations` / `MultiAuthAccountOperations`** | Multi-Auth Starter | 负责 OAuth2/短信/邮箱/密码四类渠道验真、验证码防刷与原子消码、分布式并发锁、防抢号与防自锁死校验 |
| **单向 SPI 实现（4 个类）** | RuoYi 宿主 | 承接 Starter 回调：`sys_user` / `sys_user_auth` 读写、`UserDetailsServiceImpl` 权限装载与 `TokenService` JWT 签发 |
| **MySQL & Redis** | 共享基础设施 | MySQL 持久化用户与 `sys_user_auth` 绑定映射；Redis 中 `login_tokens:*` 归 RuoYi 会话，`multi_auth:*` 归 Starter 风控状态 |

---

## 二、RuoYi 基线后端接入分步详解（含每一步的设计原因）

### 步骤 1：在 `ruoyi-framework/pom.xml` 引入 Starter 依赖

#### 为什么需要这一步
`multi-auth-spring-boot-starter` 打包时严格排除了日志实现、ORM 框架和具体邮件/Redis 实现库，不会与 RuoYi 基线既有的 MyBatis、Fastjson2、Druid、Spring Security 发生依赖冲突。RuoYi 基线默认已包含 `spring-boot-starter-data-redis`，Starter 会自动启用 Redis + Lua 原子消码、限流与分布式锁；若项目需要开启邮箱验证码登录，再按需补充 `spring-boot-starter-mail` 以满足 `@ConditionalOnClass(JavaMailSender.class)` 激活条件。

#### 操作代码（`ruoyi-framework/pom.xml`）
```xml
<!-- Multi-Auth 核心多渠道认证 Starter -->
<dependency>
    <groupId>com.xzmobile.platform</groupId>
    <artifactId>multi-auth-spring-boot-starter</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>

<!-- 按需：仅在启用 email 邮箱验证码渠道时引入 -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-mail</artifactId>
</dependency>
```

---

### 步骤 2：在业务库执行纯增量建表 SQL（仅新增 `sys_user_auth`）

#### 为什么需要这一步
1. **保持 `sys_user` 原生表结构零侵入**：不在 `sys_user` 上不断追加 `wx_open_id`、`ding_id`、`feishu_id` 等渠道字段，而是通过独立的 `sys_user_auth` 关联表用 `(channel, app_key, open_id)` 唯一索引将任意渠道身份映射到 `sys_user.user_id`，后续扩充新渠道无需再改用户主表；
2. **支持同开放平台跨应用互通（`union_id` 索引）**：例如微信公众号与小程序的 `openid` 不同但 `unionid` 相同，通过 `idx_union_id` 可在多个应用之间自动识别并归并到同一个 `sys_user`；
3. **复用基线既有部门与角色**：不改动 `sys_dept`、`sys_role`、`sys_logininfor` 等任何 RuoYi 原生表，自动注册新用户的默认部门和默认角色直接读取配置中指定的基线已有部门 ID 与普通角色 ID。

#### 建表 SQL
```sql
create table if not exists sys_user_auth
(
    auth_id     bigint(20)   not null auto_increment comment '主键ID',
    user_id     bigint(20)   not null comment '关联 sys_user.user_id',
    channel     varchar(32)  not null comment '认证渠道（wechat-mp/sms/email 等）',
    app_key     varchar(64)  not null default 'default' comment '应用标识',
    open_id     varchar(128) not null comment '渠道主体唯一标识',
    union_id    varchar(128) default null comment '开放平台联合ID',
    nickname    varchar(100) default null comment '渠道昵称',
    avatar      varchar(500) default null comment '渠道头像',
    raw_json    text         comment '渠道原始扩展属性JSON',
    bind_time   datetime     default current_timestamp comment '绑定时间',
    create_time datetime     default current_timestamp comment '创建时间',
    update_time datetime     default current_timestamp on update current_timestamp comment '更新时间',
    primary key (auth_id),
    unique key uk_channel_app_open (channel, app_key, open_id),
    key idx_user_id (user_id),
    key idx_union_id (channel, union_id)
) engine = innodb comment = '多渠道认证身份绑定表';
```

> 同步在 `ruoyi-system` 中创建对应实体 `SysUserAuth` 与 `SysUserAuthMapper`（包含按 `channel+appKey+openId` 查询、按 `channel+unionId` 查询、按 `userId` 查询列表、统计数量、插入、更新资料，以及按 `userId+channel+appKey` 删除解绑方法 `deleteByUserIdAndChannel`）。

---

### 步骤 3：配置 `application.yml`（关闭内置 Web + 隔离 Redis + 启用渠道）

#### 为什么需要这一步
1. **关闭 Starter 内置 Web（`multi-auth.web.enabled: false`）**：Starter 默认注册的 `/auth/**` 控制器直接返回实体对象，不符合 RuoYi 基线的 `AjaxResult` 约定；关闭它后由 RuoYi 自己的控制器包装返回值，同时避免路由冲突；
2. **隔离 Redis 命名空间（`multi-auth.security.key-prefix: "multi_auth:"`）**：RuoYi 基线的「系统监控 → 在线用户」会遍历 `login_tokens:*` 反序列化 `LoginUser`；Starter 将验证码、OAuth `state`、分布式锁等缓存严格限定在 `multi_auth:*` 前缀下，防止污染在线用户列表；
3. **控制首次登录行为（`auto-register`）**：设为 `true` 时首次微信/短信/邮箱登录自动建号并放行登录；设为 `false` 时返回 `NEED_BIND_OR_PROFILE` 与一次性 `pendingToken`，由调用方决定继续调 `/auth/bind` 或 `/auth/register`；
4. **开放重定向白名单（`allowed-redirect-hosts`）**：当获取授权 URL 接口动态传入 `redirectUri` 时校验主机白名单，防止 OAuth 授权跳转接口被利用构造钓鱼链接。

#### 配置示例（`ruoyi-admin/src/main/resources/application.yml`）
```yaml
ruoyi:
  multi-auth:
    default-dept-id: 100        # 复用 RuoYi 基线既有部门 ID（如根部门 100）
    default-role-ids:           # 复用 RuoYi 基线既有普通角色 ID（如普通角色 2）
      - 2

multi-auth:
  enabled: true
  auto-register: true
  web:
    enabled: false              # 关键：关闭 Starter 自带裸 Controller，由 RuoYi 包装 AjaxResult
  security:
    key-prefix: "multi_auth:"   # 与 RuoYi 的 login_tokens:* 严格隔离
    code-ttl-seconds: 300
    cooldown-seconds: 60
  channels:
    password:
      default:
        enabled: true
    wechat-mp:
      default:
        enabled: true
        app-id: "${WECHAT_MP_APP_ID:}"
        app-secret: "${WECHAT_MP_APP_SECRET:}"
        redirect-uri: "http://localhost:80/auth/callback/wechat-mp"
        scope: "snsapi_userinfo"
        allowed-redirect-hosts:
          - "localhost"
          - "127.0.0.1"
    sms:
      enabled: true
      provider: aliyun          # 可选：aliyun | cmcc-mas | http | mock（纯 JDK，无需厂商 SDK）
      aliyun:
        endpoint: "https://dysmsapi.aliyuncs.com"
        access-key-id: "${ALIYUN_SMS_AK:}"
        access-key-secret: "${ALIYUN_SMS_SK:}"
        sign-name: "${ALIYUN_SMS_SIGN:}"
        template-code: "${ALIYUN_SMS_TPL_CODE:}"
    email:
      enabled: true
      from: "${MAIL_USERNAME:}"
      subject: "登录验证码"
      content-template: "您的验证码是：{code}，有效期内请勿泄露给他人。"
```

---

### 步骤 4：调整 `SecurityConfig` 匿名放行与 `GlobalExceptionHandler` 异常映射

#### 为什么需要这一步
1. **放行公共认证入口 `/auth/**`**：未登录用户在请求发送验证码、获取微信授权链接、执行短信/邮箱/微信回调登录时尚未持有 JWT，必须在 RuoYi 基线 `SecurityConfig` 中放行 `/auth/**`；而个人中心渠道管理接口放在 `/system/user/profile/**` 下，天然处于 `anyRequest().authenticated()` 保护之内，**无需额外安全配置即可强制校验登录态**；
2. **补充 `MultiAuthException` 全局异常映射**：关闭 `multi-auth.web.enabled` 后，Starter 内置的异常处理器不会加载；在 RuoYi 基线的 `GlobalExceptionHandler` 中显式捕获 `MultiAuthException`，才能把 `CHALLENGE_EXPIRED_OR_INVALID`、`IDENTITY_ALREADY_BOUND`（409）、`CANNOT_UNBIND_LAST_CHANNEL`（400）等业务错误精确转为 `AjaxResult` 并附带 `errorCode`。

#### 核心代码

1. `com.ruoyi.framework.config.SecurityConfig`（放行白名单中增加 `/auth/**`）：
```java
.authorizeHttpRequests((requests) -> {
    permitAllUrl.getUrls().forEach(url -> requests.requestMatchers(url).permitAll());
    // 原有 /login /register /captchaImage 保持不变，新增放行 /auth/**
    requests.requestMatchers("/login", "/register", "/captchaImage", "/auth/**").permitAll()
            .requestMatchers(HttpMethod.GET, "/", "/*.html", "/**.html", "/**.css", "/**.js", "/profile/**").permitAll()
            .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/swagger-resources/**", "/webjars/**", "/*/api-docs", "/druid/**").permitAll()
            .anyRequest().authenticated();
})
```

2. `com.ruoyi.framework.web.exception.GlobalExceptionHandler`（新增方法）：
```java
@ExceptionHandler(MultiAuthException.class)
public AjaxResult handleMultiAuthException(MultiAuthException e, HttpServletRequest request) {
    log.warn("多渠道认证异常 URI='{}', code={}, message={}",
            request.getRequestURI(), e.getCode(), e.getMessage());
    AjaxResult ajax = AjaxResult.error(e.getHttpStatus(), e.getMessage());
    ajax.put("errorCode", e.getCode());
    return ajax;
}
```

---

### 步骤 5：实现 2 个必选 SPI（`RuoyiAuthUserResolver` 与 `RuoyiAuthTokenIssuer`）

#### 为什么需要这一步
Starter 只负责“把任意渠道的凭据验真并产出一个标准 `AuthIdentity`”，不碰 RuoYi 的用户表与 JWT 工具，必须由这两个必选 SPI 衔接：
1. **查人、自动建号与过渡票据绑定（`RuoyiAuthUserResolver`）**：
   - 查人时：`password` 渠道按 `user_name` 查 `sys_user`；其他渠道查 `sys_user_auth(channel, app_key, open_id)`，若有 `union_id` 再尝试关联同一主体的老用户；
   - 自动建号时：按渠道前缀 + SHA-256 摘要生成不冲突的唯一 `user_name`（如 `wx_xxx` / `sms_xxx`），关联配置中的默认部门与默认角色，同步写 `sys_user_auth`；
   - **免密标记约定**：免密自动注册的账号设 `password = ""` 且 `pwdUpdateDate = null`，并在基线 `SysLoginController.getInfo` 中识别免密账号让 `isDefaultModifyPwd` 与 `isPasswordExpired` 返回 `false`，防止微信/短信新用户刚登录就被系统要求强制修改不存在的初始密码。
2. **免密装载完整权限并签发原生 JWT（`RuoyiAuthTokenIssuer`）**：
   - Starter 已经完成了验证码或三方凭据校验，不能再走基线 `UserDetailsServiceImpl.loadUserByUsername`（该方法会触发密码核验）；
   - 在 `UserDetailsServiceImpl` 中抽离一个 `loadLoginUserWithoutPassword(SysUser)`，**跳过密码校验但保留删除/停用状态检查与完整菜单权限装载**，随后直接调用 RuoYi 原生 `tokenService.createToken(loginUser)` 签发 JWT，并用原生 `AsyncFactory.recordLogininfor` 写入登录日志。

#### 核心代码

1. `UserDetailsServiceImpl.java` 新增免密装载方法：
```java
public LoginUser loadLoginUserWithoutPassword(SysUser user) {
    if (StringUtils.isNull(user)) {
        throw new ServiceException(MessageUtils.message("user.not.exists"));
    } else if (UserStatus.DELETED.getCode().equals(user.getDelFlag())) {
        throw new ServiceException(MessageUtils.message("user.password.delete"));
    } else if (UserStatus.DISABLE.getCode().equals(user.getStatus())) {
        throw new ServiceException(MessageUtils.message("user.blocked"));
    }
    SysUser hydrated = user;
    if (hydrated.getRoles() == null && hydrated.getUserId() != null) {
        SysUser reloaded = userService.selectUserById(hydrated.getUserId());
        if (reloaded != null) {
            hydrated = reloaded;
        }
    }
    return (LoginUser) createLoginUser(hydrated);
}
```

2. `RuoyiAuthTokenIssuer.java`：
```java
@Component
public class RuoyiAuthTokenIssuer implements AuthTokenIssuer<SysUser, String> {

    private final UserDetailsServiceImpl userDetailsService;
    private final TokenService tokenService;
    private final ISysUserService userService;

    public RuoyiAuthTokenIssuer(
            UserDetailsServiceImpl userDetailsService,
            TokenService tokenService,
            ISysUserService userService) {
        this.userDetailsService = userDetailsService;
        this.tokenService = tokenService;
        this.userService = userService;
    }

    @Override
    public String issue(SysUser user, AuthIdentity identity, AuthContext context) {
        LoginUser loginUser;
        try {
            loginUser = userDetailsService.loadLoginUserWithoutPassword(user);
        } catch (ServiceException ex) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, ex.getMessage(), ex);
        }
        String clientIp = context != null && StringUtils.isNotEmpty(context.getClientIp())
                ? context.getClientIp() : IpUtils.getIpAddr();
        userService.updateLoginInfo(loginUser.getUserId(), clientIp, DateUtils.getNowDate());
        AsyncManager.me().execute(AsyncFactory.recordLogininfor(
                loginUser.getUsername(), Constants.LOGIN_SUCCESS, MessageUtils.message("user.login.success")));
        return tokenService.createToken(loginUser);
    }
}
```

3. `SysLoginController.getInfo()` 跳过免密用户初始密码强改提示：
```java
boolean passwordless = isPasswordlessUser(user);
ajax.put("isDefaultModifyPwd", !passwordless && initPasswordIsModify(user.getPwdUpdateDate()));
ajax.put("isPasswordExpired", !passwordless && passwordIsExpiration(user.getPwdUpdateDate()));

private boolean isPasswordlessUser(SysUser user) {
    if (user == null) {
        return false;
    }
    if (StringUtils.isEmpty(user.getPassword())) {
        return true;
    }
    return user.getPwdUpdateDate() == null
            && user.getUserId() != null
            && userAuthMapper.countByUserId(user.getUserId()) > 0;
}
```

---

### 步骤 6：按需实现 `RuoyiPasswordAuthenticator` 与 `RuoyiAuthAccountBindingStore`

#### 为什么需要这一步
1. **密码校验与注册复杂度留在宿主（`RuoyiPasswordAuthenticator`）**：若需要让 `POST /auth/login`（`channel="password"`）、`POST /auth/register` 以及“免密用户首次设密”复用 RuoYi 基线的 `SecurityUtils.matchesPassword` 和长度校验，实现此可选 SPI 即可，Starter 绝不擅自接管密码编码格式；
2. **个人中心绑定管理复用 Starter 安全护栏（`RuoyiAuthAccountBindingStore`）**：RuoYi 基线原有的 `PUT /system/user/profile` 直接更新手机号/邮箱，**没有验证码核身，也不写入 `sys_user_auth`**；基线原有的 `PUT /system/user/profile/updatePwd` 强制要求旧密码，**导致微信/短信免密用户无法首次设置密码**。只需实现 `AuthAccountBindingStore<SysUser>` 的 4 个方法，即可由 Starter 自动完成 `scene="bind"` 场景隔离、防覆盖已有密码、防抢号 409、分布式并发锁与防自锁死解绑；
3. **两个必须注意的底层细节**：
   - 在 `saveBinding` 中同步更新 `sys_user.phonenumber` 或 `email` 时，**必须基于库里查出的完整 `fresh` 对象调用 `userService.updateUserProfile(fresh)`，且若 `fresh.getDeptId() == null` 应兜底置 `0L`**（因为 RuoYi 基线 `SysUserMapper.xml` 判定 `<if test="deptId != null and deptId != 0">`，传半残对象可能导致主表字段被误覆盖）；
   - 在 `removeBinding` 中使用 `AuthStateStore.tryAcquireRegisterLock("__account_unbind__", String.valueOf(userId), ...)` 加用户级分布式锁后再二次检查剩余去重渠道数，防止并发连续解绑把最后一个可用渠道删掉导致账号锁死。

#### `RuoyiPasswordAuthenticator` 参考实现
```java
@Component
public class RuoyiPasswordAuthenticator implements PasswordAuthenticator<SysUser> {

    private final ISysUserService userService;

    public RuoyiPasswordAuthenticator(ISysUserService userService) {
        this.userService = userService;
    }

    @Override
    public SysUser authenticate(String username, String rawPassword, AuthContext context) {
        SysUser user = userService.selectUserByUserName(username);
        if (user == null) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, MessageUtils.message("user.not.exists"));
        }
        if (UserStatus.DELETED.getCode().equals(user.getDelFlag())) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, MessageUtils.message("user.password.delete"));
        }
        if (UserStatus.DISABLE.getCode().equals(user.getStatus())) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, MessageUtils.message("user.blocked"));
        }
        if (StringUtils.isEmpty(user.getPassword())
                || !SecurityUtils.matchesPassword(rawPassword, user.getPassword())) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, MessageUtils.message("user.password.not.match"));
        }
        return user;
    }

    @Override
    public void validateForRegister(String username, String rawPassword, AuthContext context) {
        if (StringUtils.isEmpty(rawPassword)
                || rawPassword.length() < UserConstants.PASSWORD_MIN_LENGTH
                || rawPassword.length() > UserConstants.PASSWORD_MAX_LENGTH) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST,
                    "密码长度必须在" + UserConstants.PASSWORD_MIN_LENGTH + "到" + UserConstants.PASSWORD_MAX_LENGTH + "个字符之间");
        }
    }
}
```

#### `RuoyiAuthAccountBindingStore` 核心结构
```java
@Component
public class RuoyiAuthAccountBindingStore implements AuthAccountBindingStore<SysUser> {

    @Override
    public boolean isSameUser(SysUser userA, SysUser userB) {
        return userA != null && userB != null && Objects.equals(userA.getUserId(), userB.getUserId());
    }

    @Override
    public String resolveDefaultUsername(SysUser currentUser, AuthContext context) {
        SysUser fresh = currentUser != null && currentUser.getUserId() != null
                ? userService.selectUserById(currentUser.getUserId()) : null;
        return fresh != null ? fresh.getUserName() : (currentUser != null ? currentUser.getUserName() : null);
    }

    @Override
    public List<AuthChannelBinding> findBindings(SysUser currentUser, AuthContext context) {
        SysUser fresh = userService.selectUserById(currentUser.getUserId());
        List<AuthChannelBinding> result = new ArrayList<>();
        // 已设密码时显式加入 password 条目，确保接口返回与防锁死计数能感知到密码渠道
        if (StringUtils.isNotEmpty(fresh.getPassword())) {
            result.add(AuthChannelBinding.builder()
                    .channel("password").appKey("default")
                    .maskedPrincipal(fresh.getUserName())
                    .boundAt(fresh.getPwdUpdateDate() != null ? fresh.getPwdUpdateDate().toInstant() : null)
                    .build());
        }
        // 查询 sys_user_auth 列表，通过 PrincipalMasker.mask(...) 脱敏后加入 result
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AuthChannelBinding saveBinding(SysUser currentUser, AuthIdentity verifiedIdentity,
                                          String rawCredential, AuthContext context) {
        // 1. channel="password"：校验 fresh.getPassword() 为空后调用 userService.resetUserPwd(userId, SecurityUtils.encryptPassword(rawCredential))
        // 2. 其他渠道：校验无他人占用 -> 同(userId, channel, appKey)换绑覆盖写入 sys_user_auth -> 同步更新 sys_user 手机/邮箱并校验唯一性
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeBinding(SysUser currentUser, String channel, String appKey, AuthContext context) {
        // 按 userId 获取分布式锁 -> 二次核验去重后剩余可用渠道 >= 1 -> 调用 userAuthMapper.deleteByUserIdAndChannel
    }
}
```

---

### 步骤 7：在 `ruoyi-admin` 新增未登录态薄层入口 `MultiAuthController`（`/auth/**`）

#### 为什么需要这一步
1. **保持原 `/login` 零修改**：管理后台原有的账密 + 图形验证码登录继续走 `SysLoginController`，完全不受影响；
2. **输出格式兼容 RuoYi 规范**：将 `AuthResult` 放入 `AjaxResult.success(result)`，并在认证成功（`AUTHENTICATED`）时把 JWT 放入顶层 `ajax.put(Constants.TOKEN, token)`——这样调用方既能按 RuoYi 惯例直接取顶层 `token`，又能读 `data.status` 处理 `NEED_BIND_OR_PROFILE` 等状态；
3. **构造干净的 `AuthContext`**：透传客户端真实 IP（`IpUtils.getIpAddr(request)`）与 `User-Agent`，同时显式剔除 `cookie` 和 `authorization` 请求头，防止认证请求携带的敏感头进入出站审计上下文。

#### 完整代码（`com.ruoyi.web.controller.system.MultiAuthController`）
```java
@RestController
@RequestMapping("/auth")
public class MultiAuthController {

    private final MultiAuthOperations multiAuthOperations;

    public MultiAuthController(MultiAuthOperations multiAuthOperations) {
        this.multiAuthOperations = multiAuthOperations;
    }

    @GetMapping("/oauth/url")
    public AjaxResult authorizeUrl(
            @RequestParam("channel") String channel,
            @RequestParam(value = "appKey", required = false) String appKey,
            @RequestParam(value = "redirectUri", required = false) String redirectUri,
            @RequestParam(value = "scope", required = false) String scope,
            HttpServletRequest httpRequest) {
        OAuthAuthorizeRequest request = new OAuthAuthorizeRequest();
        request.setChannel(channel);
        if (StringUtils.isNotEmpty(appKey)) {
            request.setAppKey(appKey);
        }
        request.setRedirectUri(redirectUri);
        request.setScope(scope);
        OAuthAuthorizeUrlResponse urlResponse = multiAuthOperations.authorizeUrl(request, buildContext(httpRequest));
        return AjaxResult.success(urlResponse);
    }

    @PostMapping("/challenge/send")
    public AjaxResult sendChallenge(@RequestBody ChallengeSendRequest request, HttpServletRequest httpRequest) {
        multiAuthOperations.sendChallenge(request, buildContext(httpRequest));
        return AjaxResult.success();
    }

    @PostMapping("/login")
    public AjaxResult login(@RequestBody AuthLoginRequest request, HttpServletRequest httpRequest) {
        AuthResult<?> result = multiAuthOperations.login(request, buildContext(httpRequest));
        return wrapAuthResult(result);
    }

    @PostMapping("/register")
    public AjaxResult register(@RequestBody AuthRegisterPayload payload, HttpServletRequest httpRequest) {
        AuthResult<?> result = multiAuthOperations.register(payload, buildContext(httpRequest));
        return wrapAuthResult(result);
    }

    @PostMapping("/bind")
    public AjaxResult bind(@RequestBody AuthBindPayload payload, HttpServletRequest httpRequest) {
        AuthResult<?> result = multiAuthOperations.bind(payload, buildContext(httpRequest));
        return wrapAuthResult(result);
    }

    @RequestMapping(value = "/callback/{channel}", method = {RequestMethod.GET, RequestMethod.POST})
    public AjaxResult callback(
            @PathVariable("channel") String channel,
            @RequestParam(value = "appKey", required = false) String appKey,
            @RequestParam(value = "code", required = false) String code,
            @RequestParam(value = "state", required = false) String state,
            @RequestBody(required = false) AuthLoginRequest bodyRequest,
            HttpServletRequest httpRequest) {
        AuthLoginRequest request = bodyRequest != null ? bodyRequest : new AuthLoginRequest();
        request.setChannel(channel);
        if (StringUtils.isNotEmpty(appKey)) {
            request.setAppKey(appKey);
        }
        if (StringUtils.isEmpty(request.getCredential()) && StringUtils.isNotEmpty(code)) {
            request.setCredential(code);
        }
        if (StringUtils.isEmpty(request.getState()) && StringUtils.isNotEmpty(state)) {
            request.setState(state);
        }
        return wrapAuthResult(multiAuthOperations.login(request, buildContext(httpRequest)));
    }

    private AjaxResult wrapAuthResult(AuthResult<?> result) {
        AjaxResult ajax = AjaxResult.success(result);
        if (result != null && result.getStatus() == AuthResultStatus.AUTHENTICATED && result.getToken() != null) {
            ajax.put(Constants.TOKEN, String.valueOf(result.getToken()));
        }
        return ajax;
    }

    private static AuthContext buildContext(HttpServletRequest request) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (request != null) {
            Enumeration<String> headerNames = request.getHeaderNames();
            while (headerNames != null && headerNames.hasMoreElements()) {
                String name = headerNames.nextElement();
                if (!"cookie".equalsIgnoreCase(name) && !"authorization".equalsIgnoreCase(name)) {
                    headers.put(name, request.getHeader(name));
                }
            }
        }
        return AuthContext.builder()
                .clientIp(request != null ? IpUtils.getIpAddr(request) : "")
                .userAgent(request != null ? request.getHeader("User-Agent") : "")
                .clientType(request != null ? request.getHeader("X-Client-Type") : "")
                .headers(headers)
                .build();
    }
}
```

---

### 步骤 8：在 `SysProfileController` 新增已登录态绑定管理端点

#### 为什么需要这一步
1. **复用个人中心天然登录态保护**：将绑定管理接口放在 `/system/user/profile/auth-bindings/**` 下，直接由 `BaseController.getLoginUser()` 获取可信登录用户，无需再写鉴权逻辑，也绝不信任调用方传入的 `userId`；
2. **及时刷新 `TokenService` Redis 会话缓存**：当用户绑定了手机号、邮箱或首次设置了登录密码后，`sys_user` 表已变化，但 Redis 里的 `LoginUser` 还是旧快照。必须重新查询 `SysUser fresh` 更新 `loginUser.setUser(fresh)` 并调用 `tokenService.setLoginUser(loginUser)`，保证紧接着调用 `/system/user/profile` 或 `/getInfo` 立即读到最新状态。

#### 核心代码（在 `SysProfileController.java` 中追加）
```java
@Autowired
private MultiAuthAccountOperations<SysUser> accountOperations;

@GetMapping("/auth-bindings")
public AjaxResult listAuthBindings(HttpServletRequest httpRequest) {
    LoginUser loginUser = getLoginUser();
    AuthContext ctx = AuthContext.builder().clientIp(IpUtils.getIpAddr(httpRequest)).build();
    return AjaxResult.success(accountOperations.listBindings(loginUser.getUser(), ctx));
}

@Log(title = "多渠道绑定", businessType = BusinessType.UPDATE)
@PostMapping("/auth-bindings")
public AjaxResult bindAuthChannel(@RequestBody AuthAccountBindRequest request, HttpServletRequest httpRequest) {
    LoginUser loginUser = getLoginUser();
    AuthContext ctx = AuthContext.builder().clientIp(IpUtils.getIpAddr(httpRequest)).build();
    AuthChannelBinding binding = accountOperations.bindChannel(loginUser.getUser(), request, ctx);
    SysUser fresh = userService.selectUserById(loginUser.getUserId());
    if (fresh != null) {
        loginUser.setUser(fresh);
        tokenService.setLoginUser(loginUser);
    }
    return AjaxResult.success(binding);
}

@Log(title = "多渠道解绑", businessType = BusinessType.DELETE)
@DeleteMapping("/auth-bindings/{channel}")
public AjaxResult unbindAuthChannel(
        @PathVariable("channel") String channel,
        @RequestParam(value = "appKey", required = false) String appKey,
        HttpServletRequest httpRequest) {
    LoginUser loginUser = getLoginUser();
    AuthAccountUnbindRequest request = new AuthAccountUnbindRequest();
    request.setChannel(channel);
    if (StringUtils.isNotEmpty(appKey)) {
        request.setAppKey(appKey);
    }
    AuthContext ctx = AuthContext.builder().clientIp(IpUtils.getIpAddr(httpRequest)).build();
    accountOperations.unbindChannel(loginUser.getUser(), request, ctx);
    return AjaxResult.success();
}
```

---

## 三、后端向前端提供的接口契约

### 1. 对外接口总览表

| 所属控制器 | HTTP 方法 & 路径 | 鉴权要求 | 用途说明 |
| :--- | :--- | :--- | :--- |
| `MultiAuthController` | `POST /auth/challenge/send` | 匿名放行 | 发送短信（`sms`）或邮箱（`email`）验证码，区分 `scene`（`login` / `bind`） |
| `MultiAuthController` | `POST /auth/login` | 匿名放行 | 多渠道统一登录（`sms` / `email` / `password`） |
| `MultiAuthController` | `GET /auth/oauth/url` | 匿名放行 | 获取第三方 OAuth2 授权跳转地址与一次性 `state` |
| `MultiAuthController` | `GET` / `POST /auth/callback/{channel}` | 匿名放行 | OAuth2 回调凭 `code` + `state` 换取身份并签发 RuoYi Token |
| `MultiAuthController` | `POST /auth/register` | 匿名放行 | 显式注册或凭 `pendingToken` 补全资料建号 |
| `MultiAuthController` | `POST /auth/bind` | 匿名放行 | 当 `auto-register=false` 时，凭 `pendingToken` 绑定已有账号 |
| `SysProfileController` | `GET /system/user/profile/auth-bindings` | 需登录（JWT） | 查询当前账号已绑定的全部渠道（脱敏展示与 `removable` 标识） |
| `SysProfileController` | `POST /system/user/profile/auth-bindings` | 需登录（JWT） | 为当前已登录账号绑定新渠道（短信/邮箱/微信）或首次设置密码 |
| `SysProfileController` | `DELETE /system/user/profile/auth-bindings/{channel}` | 需登录（JWT） | 安全解绑非密码渠道（内置防自锁死保护） |

### 2. 统一错误返回格式与核心 `errorCode` 速查

**统一错误响应体**（由 `GlobalExceptionHandler` 返回）：
```json
{
  "code": 400,
  "msg": "Challenge code expired or invalid",
  "errorCode": "CHALLENGE_EXPIRED_OR_INVALID"
}
```

| `errorCode` | HTTP 状态 `code` | 后端触发原因 |
| :--- | :---: | :--- |
| `CHALLENGE_EXPIRED_OR_INVALID` | `400` | 验证码错误、已过期或发送 `scene` 与提交用途不匹配 |
| `CHALLENGE_ATTEMPTS_EXCEEDED` | `429` | 验证码连续输错达到上限并已自动销毁 |
| `RATE_LIMITED` | `429` | 触发同目标冷却间隔、单目标日上限或单 IP 日上限 |
| `INVALID_OAUTH_STATE` | `400` | OAuth `state` 无效、过期或已被重复消费 |
| `PENDING_TOKEN_EXPIRED` | `400` | `pendingToken` 过期或已使用 |
| `BAD_REQUEST` | `400` | 必填参数缺失、格式不合法或 `redirectUri` 主机不在白名单 |
| `INVALID_CREDENTIALS` | `401` | 密码错误、账号停用/删除或未持有有效登录态 |
| `IDENTITY_ALREADY_BOUND` | `409` | 该手机/邮箱/微信已被其他账号绑定，或已设密用户重复调用首次设密 |
| `CANNOT_UNBIND_LAST_CHANNEL` | `400` | 试图解绑当前账号仅剩的最后一种可用登录方式 |
| `UNSUPPORTED_OPERATION` | `400` | 对不支持 OAuth 的渠道获取授权 URL，或试图解绑 `password` 渠道 |
| `THIRD_PARTY_API_ERROR` | `502` | 微信接口、短信厂商或 SMTP 邮件服务器返回异常 |

---

### 3. A 组接口报文详解：未登录态公共认证（`/auth/**`）

#### （1）发送短信 / 邮箱验证码：`POST /auth/challenge/send`
- **入参 JSON**：
  ```json
  {
    "channel": "sms",
    "appKey": "default",
    "scene": "login",
    "target": "13800138000"
  }
  ```
  - `channel`：`"sms"` 或 `"email"`
  - `scene`：用于登录传 `"login"`；用于已登录账号绑定手机/邮箱传 `"bind"`（两场景严格隔离）
- **出参 `AjaxResult`**：
  ```json
  { "code": 200, "msg": "操作成功" }
  ```

#### （2）多渠道统一登录：`POST /auth/login`
- **入参 JSON**（以短信为例，`email` 与 `password` 结构一致）：
  ```json
  {
    "channel": "sms",
    "appKey": "default",
    "scene": "login",
    "principal": "13800138000",
    "credential": "123456"
  }
  ```
- **出参 `AjaxResult`（认证成功，签发 RuoYi Token）**：
  ```json
  {
    "code": 200,
    "msg": "操作成功",
    "token": "eyJhbGciOiJIUzUxMiJ9...",
    "data": {
      "status": "AUTHENTICATED",
      "channel": "sms",
      "token": "eyJhbGciOiJIUzUxMiJ9..."
    }
  }
  ```
- **出参 `AjaxResult`（仅当 `auto-register=false` 且账号首次登录未绑定时）**：
  ```json
  {
    "code": 200,
    "msg": "操作成功",
    "data": {
      "status": "NEED_BIND_OR_PROFILE",
      "channel": "sms",
      "pendingToken": "pnd_xxxxxxxxxxxxxxxx",
      "expiresInSeconds": 300
    }
  }
  ```

#### （3）获取 OAuth2 授权跳转地址：`GET /auth/oauth/url`
- **Query 参数**：`channel=wechat-mp&appKey=default&redirectUri=<URL编码后的回调地址>`
- **出参 `AjaxResult`**：
  ```json
  {
    "code": 200,
    "msg": "操作成功",
    "data": {
      "channel": "wechat-mp",
      "appKey": "default",
      "state": "st_xxxxxxxxxxxxxxxx",
      "authorizeUrl": "https://open.weixin.qq.com/connect/oauth2/authorize?..."
    }
  }
  ```

#### （4）OAuth2 回调登录：`GET|POST /auth/callback/{channel}`
- **Query 参数**（或等效 JSON Body）：`?code=wx_code_xxx&state=st_xxxxxxxxxxxxxxxx&appKey=default`
- **出参 `AjaxResult`**：与 `POST /auth/login` 完全一致（含顶层 `token` 与 `data.status`）。

#### （5）显式注册 / `pendingToken` 补全建号：`POST /auth/register`
- **入参 JSON**（消费 `pendingToken` 建号，或不传 `pendingToken` 直接传 `channel` 显式注册）：
  ```json
  {
    "pendingToken": "pnd_xxxxxxxxxxxxxxxx",
    "nickname": "新用户昵称",
    "avatar": "https://example.com/avatar.png"
  }
  ```
- **出参 `AjaxResult`**：同 `POST /auth/login`（返回 `AUTHENTICATED` 与顶层 `token`）。

#### （6）凭 `pendingToken` 绑定已有系统账号：`POST /auth/bind`
- **入参 JSON**：
  ```json
  {
    "pendingToken": "pnd_xxxxxxxxxxxxxxxx",
    "bindChannel": "password",
    "principal": "existing_username",
    "credential": "UserPassword123"
  }
  ```
- **出参 `AjaxResult`**：同 `POST /auth/login`（完成绑定并签发顶层 `token`）。

---

### 4. B 组接口报文详解：已登录态个人中心绑定管理（`/system/user/profile/auth-bindings/**`）

> 统一要求在请求头携带 RuoYi 登录令牌 `Authorization: Bearer <token>`。

#### （7）查询当前账号已绑定登录方式：`GET /system/user/profile/auth-bindings`
- **出参 `AjaxResult`**：
  ```json
  {
    "code": 200,
    "msg": "操作成功",
    "data": [
      {
        "channel": "password",
        "appKey": "default",
        "maskedPrincipal": "wx_7f8a9b1c2d3e",
        "boundAt": "2026-12-09T03:00:00Z",
        "removable": false
      },
      {
        "channel": "wechat-mp",
        "appKey": "default",
        "maskedPrincipal": "o6_****L2M",
        "nickname": "微信昵称",
        "avatar": "https://...",
        "boundAt": "2026-12-09T02:50:00Z",
        "removable": true
      }
    ]
  }
  ```
  - `maskedPrincipal`：后端已统一脱敏，不暴露原始 `open_id` 与完整手机号/邮箱；
  - `removable`：后端动态计算的“是否可解绑”标识（`password` 渠道或仅剩最后一个可用登录方式时固定为 `false`）。

#### （8）绑定新渠道 / 免密账号首次设密：`POST /system/user/profile/auth-bindings`
- **绑定短信/邮箱**（需先调 `POST /auth/challenge/send` 且 **`scene` 必须传 `"bind"`**）：
  ```json
  { "channel": "sms", "principal": "13800138000", "credential": "123456" }
  ```
- **绑定微信**（需先调 `GET /auth/oauth/url` 获取授权页并换回 `code` 与 `state`）：
  ```json
  { "channel": "wechat-mp", "oauthCode": "wx_code_xxx", "state": "st_xxxxxxxxxxxxxxxx" }
  ```
- **免密用户首次设密**：
  ```json
  { "channel": "password", "principal": "wx_7f8a9b1c2d3e", "credential": "NewPass!2026" }
  ```
- **出参 `AjaxResult`**：成功时 `data` 返回新增的 `AuthChannelBinding` 脱敏对象；冲突或已设密时返回 `code: 409, errorCode: "IDENTITY_ALREADY_BOUND"`。

#### （9）安全解绑渠道：`DELETE /system/user/profile/auth-bindings/{channel}?appKey=default`
- **出参 `AjaxResult`**：成功返回 `{ "code": 200, "msg": "操作成功" }`；若为当前账号最后一个可用登录方式，拦截返回 `code: 400, errorCode: "CANNOT_UNBIND_LAST_CHANNEL"`。
