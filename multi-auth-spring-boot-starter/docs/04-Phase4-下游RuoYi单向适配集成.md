# 04. Phase 4（v1.0）：作为下游调用方单向适配接入 `ruoyi-springboot3`

> **执行前置必读**：开始本阶段前，必须已阅读 [00-全局上下文与架构红线.md](00-全局上下文与架构红线.md)，且 `multi-auth-spring-boot-starter:1.0.0-SNAPSHOT` 已在 Phase 3 通过测试并 `mvn install` 到本地仓库。

---

## 一、阶段定位与严格边界

- **工作目录**：`g:\java\ruoyi-springboot3`（Git 远端 `ruoyi-springboot3-pyc.git`，根包名 `com.szh`）。
- **核心目标**：将 `ruoyi-springboot3` 视为**普通下游使用方**引入已定型的 `multi-auth-spring-boot-starter`，在宿主侧单向实现 3 个标准 SPI + 1 个事件监听器 + `AjaxResult` 薄层 Controller，并一并收口远程版 RuoYi 现有的 **7 处登录/会话/安全耦合隐患**，完成微信开发者工具真实扫码联调。
- **严禁越界红线（核心铁律）**：
  1. **严禁为了迁就 RuoYi 回头修改污染 `g:\java\multi-auth-spring-boot-starter` 的通用接口或引入业务专属字段**（仅当发现纯通用协议 Bug 时才允许修 Starter）；
  2. **100% 保留原后台 `/login` RSA + 图形验证码主链路不破坏**，新能力旁路挂载在 `/auth/**`；
  3. **严禁提交未跟踪的 `application-local*.yml`、`docs/`、`logs/` 或任何真实微信 `appID`/`appsecret`、数据库密码**；
  4. 若本机 `46004` 端口已有用户在 IDEA 中运行的 `com.szh.Application` 进程，重启验证前先提示或确认，勿静默误杀用户调试会话。

---

## 二、详细开发任务清单

### 任务 1：引入 Starter 依赖与配置参数

1. 在根 `pom.xml` `<dependencyManagement>` 或 `admin/pom.xml`（及实现 SPI 所在的 `framework/pom.xml`）引入：
   ```xml
   <dependency>
       <groupId>com.xzmobile.platform</groupId>
       <artifactId>multi-auth-spring-boot-starter</artifactId>
       <version>1.0.0-SNAPSHOT</version>
   </dependency>
   ```
2. 在 `admin/src/main/resources/application.yml` 增加安全默认骨架（关闭内置裸 JSON Controller，改用宿主 `AjaxResult` 包装层；密钥全部走环境变量占位符）：
   ```yaml
   multi-auth:
     enabled: true
     auto-register: true
     web:
       enabled: false          # 关闭内置 Controller，由 com.szh.web.controller.business.MultiAuthController 包装返回 AjaxResult
     channels:
       password:
         default:
           enabled: true
       wechat-mp:
         default:
           enabled: true
           app-id: ${WX_MP_APP_ID:}
           app-secret: ${WX_MP_APP_SECRET:}
           redirect-uri: ${WX_MP_REDIRECT_URI:http://127.0.0.1:46298/auth/callback/wechat-mp}
   ```
   本地真实测试号凭证仅写入未跟踪的 `admin/src/main/resources/application-local.yml` 或本地环境变量。

---

### 任务 2：Flyway 数据库扩展表迁移（不改 `sys_user` 原表结构）

新建 `admin/src/main/resources/db/migration/V1.0.1__multi_auth.sql`：

1. **新建第三方/多渠道身份绑定表 `sys_user_auth`**：
   - 字段：`auth_id`（主键自增）、`user_id`（关联 `sys_user.user_id`）、`channel`（如 `wechat-mp`/`sms`/`email`）、`app_key`（默认 `'default'`）、`open_id`（渠道主体唯一标识）、`union_id`、`nickname`、`avatar`、`raw_json`、`bind_time`、`create_time`、`update_time`；
   - 索引：唯一索引 `uk_channel_app_open (channel, app_key, open_id)`（防并发重复绑定兜底）、普通索引 `idx_user_id (user_id)`、`idx_union_id (channel, union_id)`。
2. **应对 `SysUser#getDeptId() @NotNull` 约束**：
   - 由于 `V1.0.0__init.sql` 仅保留少量初始部门，在 `V1.0.1__multi_auth.sql` 中幂等插入（`INSERT IGNORE`）一个默认“外部注册用户归属部门”（如 `dept_id = 200`）及普通外部角色（无后台敏感菜单与 `/doc.html` 权限），并在宿主自定义配置中支持配置默认 `defaultDeptId` 与 `defaultRoleIds`。
3. **`sys_logininfor` 登录日志扩展**：
   - 增加可空字段 `login_channel varchar(32) default 'password' comment '登录渠道'`。
4. 在 `system` 模块新增对应的 `SysUserAuth` 实体、`SysUserAuthMapper` 及 `SysUserAuthMapper.xml`。

---

### 任务 3：单向实现 Starter 标准 SPI 与事件监听（`framework` 模块）

1. **`RuoyiAuthUserResolver implements AuthUserResolver<SysUser>`**：
   - `findUser(identity, context)`：
     - `password` 渠道按 `username` 查 `sys_user`；
     - 三方/挑战渠道先查 `sys_user_auth (channel, appKey, principalId)`（若未命中且 `unionId` 非空，可按同开放平台 `unionId` 查找并自动补齐当前 `appKey` 绑定行），再加载对应 `SysUser`；
   - `registerUser(identity, payload, context)`（`@Transactional`）：
     - 自动生成不冲突合规 `userName`（限长 `<= 30`，如 `wx_` + 截断摘要），赋予默认 `deptId` 与默认普通角色；
     - 免密渠道注册时：`password` 置空或写入不可逆随机占位符，`pwdUpdateDate` 保持为 `null` 并在 `remark` 或 `sys_user_auth` 标识为免密来源（配合任务 5 跳过强改密弹窗）；
     - 写入 `sys_user` + `sys_user_role` + `sys_user_auth`（捕获 `DuplicateKeyException` 回查幂等兜底）。
   - `bindUser(pendingIdentity, payload, context)`（`@Transactional`）：
     - 将已核验老账号的 `userId` 与 `pendingIdentity` 写入 `sys_user_auth`。
2. **`RuoyiAuthTokenIssuer implements AuthTokenIssuer<SysUser, String>`**：
   - 调用免密装载方法校验账号停用/删除状态并构造完整 `LoginUser`（含 `roles` 与 `permissions`，确保 `LoginUser#getAuthorities()` 能正确映射 `ROLE_*`）；
   - 调用 `tokenService.createToken(loginUser)` 生成原生 RuoYi JWT，异步记录 `sys_logininfor`（带 `login_channel`），返回 `token`。
3. **`RuoyiPasswordAuthenticator implements PasswordAuthenticator<SysUser>`**：
   - 支持按配置兼容可选 RSA 解密（复用 `RsaKeyService`）+ `SysPasswordService` 错误次数锁定与 `BCrypt` 比对，校验失败抛 `MultiAuthException(INVALID_CREDENTIALS, ...)`。
4. **`RuoyiMultiAuthEventListener`**：
   - 使用标准 `@EventListener` 监听 Starter 发布的 `MultiAuthOutboundHttpEvent`，转换为 `SysThirdApiLog` 调用宿主现有的 `ThirdApiLogRecorder` 异步落库。

---

### 任务 4：新增宿主薄层 Controller（`admin` 模块）

新建 `admin/src/main/java/com/szh/web/controller/business/MultiAuthController.java`（映射 `/auth`）：
- 注入 `MultiAuthService<SysUser, String>`；
- 将 `/auth/oauth/url`、`/auth/challenge/send`、`/auth/login`、`/auth/register`、`/auth/bind`、`/auth/callback/{channel}` 返回结果统一包装为宿主标准 `AjaxResult`；
- 按请求上下文 `clientType` 控制是否写入 `Authorization` Cookie（**仅 PC 管理后台显式需要时写 Cookie，H5/小程序/三方渠道一律只通过 JSON 返回 `token`，防同域串号**）；
- 局部或委托宿主全局异常处理器将 `MultiAuthException` 转为 `AjaxResult.error(code, message)`。

---

### 任务 5：集中收口远程版 RuoYi 现有 7 处安全与会话耦合点

逐文件精准修改并回归验证：

1. **修复在线用户列表崩溃 Bug**（`framework/.../web/service/RsaKeyService.java`）：
   - 将 `RSA_KEY_PREFIX = CacheConstants.LOGIN_TOKEN_KEY + "rsa:"` 修改为独立前缀 **`"login_rsa:"`**，彻底隔离 `SysUserOnlineController#list` 对 `login_tokens:*` 的 `LoginUser` 反序列化扫描。
2. **放行 `/auth/**` 并收紧接口文档权限**（`framework/.../config/SecurityConfig.java` & `admin/.../core/config/SwaggerConfig.java`）：
   - `SecurityConfig`：在匿名白名单中加入 `"/auth/**"`；将 `"/doc.html", "/swagger-ui.html", "/v3/api-docs/**"` 从 `.authenticated()` 收紧为 **`.hasAnyRole("admin", "yw")`**（已核实 `LoginUser#getAuthorities()` 会将 `user.getRoles()` 映射为 `"ROLE_" + roleKey`，请同时确保超级管理员 `admin` 角色 `role_key='admin'` 正常放行）；
   - `SwaggerConfig`：在 `GLOBAL_AUTH_EXCLUDED_PATH_PREFIXES` 中加入 `"/auth/"`（认证前接口免填全局 Authorization 请求头）。
3. **抽离免密装载与放行免密强改密提示**（`UserDetailsServiceImpl.java` & `SysLoginController.java`）：
   - `UserDetailsServiceImpl`：抽出不触发 `passwordService.validate(user)` 的 `loadLoginUserWithoutPassword(SysUser user)` 公共方法（仍保留停用 `DELETED`/`DISABLE` 状态校验与权限加载）；
   - `SysLoginController#getInfo`：当用户密码为空或属于三方免密注册且从未设密时，跳过 `initPasswordIsModify(user.getPwdUpdateDate())` 和 `passwordIsExpiration` 弹窗提示。
4. **Cookie 清理与 `?token=` 收窄**（`LogoutSuccessHandlerImpl.java` & `TokenService.java`）：
   - `LogoutSuccessHandlerImpl`：退出登录删 Redis 会话的同时，写回 `Max-Age=0, Path="/"` 的同名 `Authorization` Cookie 清除浏览器残留；
   - `TokenService#getToken`：排除 `/auth/**` 路径下的 Cookie / `?token=` 提取，且仅在明确允许的资源下载场景才读取 Query `?token=`。
5. *（说明：第 7 点「独立 C 端物理隔离」若当前业务全走同一用户体系暂不建 `app_user` 表，按 `clientType` 保留 `AuthUserResolver` 扩展分支即可。）*

---

## 三、本阶段验收命令与实测清单

```powershell
# 1. 全量编译打包校验
Set-Location "g:\java\ruoyi-springboot3"; & "C:\apache-maven-3.9.9\bin\mvn.cmd" -s D:/env/maven/settings.xml clean package -DskipTests
```

### 逐项实测验收清单
- [ ] **原链路零破坏回归**：调 `/login/publicKey` + 原 `/login`（`admin` 账号 RSA 加密登录）100% 正常；
- [ ] **RSA 在线监控 Bug 修复验证**：请求 `/login/publicKey` 后 **60 秒内**立刻请求 `/monitor/online/list`，正常返回 `200` 在线用户列表，不再抛类型转换异常；
- [ ] **接口文档权限隔离验证**：用后台 `admin` Token 访问 `/panyuchi/v3/api-docs` 返回 `200`；用微信新注册的普通外部角色用户 Token 访问 `/panyuchi/doc.html` 或 `/panyuchi/v3/api-docs` 返回 **`403 Forbidden`**；
- [ ] **免密 `getInfo` 验证**：新注册微信用户携带 JWT 调 `/getInfo` 正常返回用户信息，且 `isDefaultModifyPwd == false`、`isPasswordExpired == false`；
- [ ] **微信开发者工具真机联调（`127.0.0.1:46298`）**：
  - 打开微信开发者工具「公众号网页项目」，请求获取微信测试号授权 URL → 跳转授权回调 → 真实换出测试号 `openid` 自动建号写入 `sys_user` + `sys_user_auth` 并返回有效 RuoYi JWT；
  - 检查数据库 `sys_third_api_log`（外呼日志已脱敏 `secret`）与 `sys_logininfor`（`login_channel = 'wechat-mp'`）记录完整；
- [ ] **确认 Starter 仓库零污染**：在 `g:\java\multi-auth-spring-boot-starter` 执行 `git status` / `git diff` 确认未混入任何 RuoYi 耦合代码。

---

## 四、关联 RTM 追踪项（验收后更新 [00-全局上下文与架构红线.md](00-全局上下文与架构红线.md)）

- 完成项：`REQ-CHAN-03`、`REQ-RY-01`、`REQ-RY-02`、`REQ-RY-03`、`REQ-RY-04`、`REQ-RY-05`、`REQ-RY-06`。
