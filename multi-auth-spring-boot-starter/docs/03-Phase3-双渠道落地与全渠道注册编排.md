# 03. Phase 3（v1.0）：双渠道落地与全渠道注册编排闭环

> **执行前置必读**：开始本阶段前，必须已阅读 [00-全局上下文与架构红线.md](00-全局上下文与架构红线.md)，且 Phase 2（[02-Phase2-Redis风控底座与横切切面.md](02-Phase2-Redis风控底座与横切切面.md)）全部切面与并发单测已全绿通过。

---

## 一、阶段定位与严格边界

- **工作目录**：`g:\java\multi-auth-spring-boot-starter`（独立 Starter 仓库收官，完成 v1.0 核心能力闭环并 `install` 到本地 Maven 仓库）。
- **核心目标**：实现**切面 3（`AuthChannelRegistry` 策略注册表 + `MultiAuthService` 全渠道认证/注册/绑定编排门面）**，并仅落地 v1.0 首发双渠道——**账号密码（`PasswordAuthAdapter`）** 与 **微信公众号/测试号网页授权（`WechatMpAdapter`）**，在 `src/test` 微型假宿主中端到端跑通全部流程。
- **严禁越界红线**：
  1. **刻意留白短信与邮箱渠道实现**（严禁在本阶段编写 `SmsAuthAdapter` 或 `EmailAuthAdapter`，必须留给 Phase 6 做“核心编排 0 修改”扩展性盲测）；
  2. **全程严禁考虑或触碰 `ruoyi-springboot3`**；
  3. 真实微信测试号 `appID` / `appsecret` 严禁写入代码或测试资源文件（单测用 `MockRestServiceServer`，本地真机试车仅通过环境变量注入）。

---

## 二、详细开发任务清单

### 任务 1：实现策略注册表 `AuthChannelRegistry`（`core` 包）

- 启动时自动注入容器内全部 `List<AuthChannelAdapter>` Bean；
- 提供 `getRequiredAdapter(String channel, String appKey)`：
  - `appKey` 为空时自动回退为 `"default"`；
  - 检查 `MultiAuthProperties` 中对应 `(channel, appKey)` 是否启用（未启用抛 `CHANNEL_DISABLED`），未找到适配器抛 `CHANNEL_NOT_SUPPORTED`；
  - **零 `switch-case` / `if-else` 硬编码渠道名**：后续新增任何渠道只需注册一个 `AuthChannelAdapter` Bean 即可自动接入。

---

### 任务 2：实现统一编排门面 `MultiAuthService`（`core` 包）

串联切面 1 ~ 切面 5 与宿主的 2 个必选核心 SPI（`AuthUserResolver<U>` + `AuthTokenIssuer<U, T>`），完整对外暴露 5 大标准能力：

1. **`OAuthAuthorizeUrlResponse authorizeUrl(OAuthAuthorizeRequest request, AuthContext context)`**：
   - 路由至目标渠道适配器生成带一次性防 CSRF `state` 的第三方授权跳转 URL。
2. **`void sendChallenge(ChallengeSendRequest request, AuthContext context)`**：
   - 挂载 `@AuthRateLimit` 切面 1 注解，路由至目标挑战类适配器执行生成验证码 + 发送（本阶段编排入口一步到位，Phase 6 新增短信/邮箱时无需改动本方法一行代码）。
3. **`AuthResult<T> login(AuthLoginRequest request, AuthContext context)`**（含 OAuth 回调认证）：
   - **Step 1**：路由至对应 `AuthChannelAdapter#authenticate(request, context)` 拿到标准 `AuthIdentity`；
   - **Step 2**：调用宿主 `authUserResolver.findUser(identity, context)`：
     - **分支 A（命中已有用户）**：直接调用 `authTokenIssuer.issue(user, identity, context)` 返回 `AuthResult.authenticated(token)`；
     - **分支 B（未查到用户，且 `autoRegister == true`）**：
       - 获取分布式短锁 `multi_auth:lock:reg:{channel}:{principalId}`（防用户连点或网络重试并发建出两条重复账号；获取失败抛 `CONCURRENT_AUTH_LOCKED`）；
       - 锁内**二次检查（Double-Check）** `authUserResolver.findUser(identity, context)`：若已被前序并发请求建好则直接签发 Token，否则构造默认 `AuthRegisterPayload` 调 `authUserResolver.registerUser(...)` 创建新用户，释放短锁后签发 Token；
     - **分支 C（未查到用户，且 `autoRegister == false`）**：
       - 生成加密安全随机 `pendingToken`（`SecureRandom` URL-safe Base64），将 `AuthIdentity` 存入 `AuthStateStore`（`multi_auth:pending:{pendingToken}`，TTL 默认 300s），返回 `AuthResult.needBindOrProfile(pendingToken, ttl)`，引导前端跳转绑定页或资料补全页。
4. **`AuthResult<T> register(AuthRegisterPayload payload, AuthContext context)`**（任意渠道显式注册 / 补全资料注册）：
   - 支持两种子模式：
     - **子模式 1（携带 `pendingToken` 补全资料注册）**：先向 `AuthStateStore` **一次性原子消费 `pendingToken`** 还原出已核验过的三方/手机 `AuthIdentity`（过期或已被消费抛 `PENDING_TOKEN_EXPIRED`）；
     - **子模式 2（直接凭渠道凭证显式注册，如账号密码注册、或未来验证码直接注册）**：校验目标渠道凭证或构造 `AuthIdentity`；
   - 同样加 `multi_auth:lock:reg:{channel}:{principalId}` 短锁 → 检查用户是否已存在 → 调用 `authUserResolver.registerUser(identity, payload, context)` → 调用 `authTokenIssuer.issue(...)` 返回正式业务 Token。
5. **`AuthResult<T> bind(AuthBindPayload payload, AuthContext context)`**（凭 `pendingToken` 绑定存量老账号）：
   - 先**一次性原子消费 `pendingToken`** 取出待绑定的新渠道 `AuthIdentity`；
   - 若传入了老账号核验渠道（如 `bindChannel = "password"`），先通过对应适配器核验老账号归属凭证；
   - 调用宿主 `authUserResolver.bindUser(pendingIdentity, payload, context)` 建立绑定关系并返回宿主用户 `U`；
   - 调用 `authTokenIssuer.issue(user, pendingIdentity, context)` 签发正式业务 Token。

---

### 任务 3：落地首发渠道 1 — 账号密码适配器 `PasswordAuthAdapter`（`channel/password` 包）

- `channel()` 返回 `"password"`；
- 自动装配条件：`@ConditionalOnBean(PasswordAuthenticator.class)`（当宿主提供了 `PasswordAuthenticator` SPI Bean 时自动激活，未提供时不报错）；
- `authenticate(...)`：校验 `principal`（用户名）与 `credential`（密码）非空，回调宿主 `passwordAuthenticator.authenticate(username, credential, context)` 验证成功后组装返回 `AuthIdentity(channel="password", principalId=username, username=username)`（还可以将已查出的宿主用户放入上下文缓存避免同一请求二次查库）。

---

### 任务 4：落地首发渠道 2 — 微信公众号/测试号网页授权适配器 `WechatMpAdapter`（`channel/wechat` 包）

- `channel()` 返回 `"wechat-mp"`，继承 Phase 1 定义的 `AbstractOAuthChannelAdapter`；
- 基于切面 4 封装的 **`MultiAuthHttpExecutor`** 调用微信官方标准接口（**零三方重型 SDK 依赖**，完全兼容微信公众号正式号与「微信公众平台接口测试号」）：
  1. **生成授权 URL**：
     ```text
     https://open.weixin.qq.com/connect/oauth2/authorize?appid={appId}&redirect_uri={urlEncodedRedirectUri}&response_type=code&scope={scope}&state={state}#wechat_redirect
     ```
     支持从 `MultiAuthProperties.channels.wechatMp.get(appKey)` 读取 `appId`、默认 `redirectUri`（允许前端请求参数在白名单同域下覆盖或直接取服务端配置）、`scope`（默认 `snsapi_userinfo`，支持配 `snsapi_base`）。
  2. **用 `code` 换取 `openid` 与 `access_token`**：
     - `GET https://api.weixin.qq.com/sns/oauth2/access_token?appid={appId}&secret={appSecret}&code={code}&grant_type=authorization_code`
     - 注意：微信服务器有时返回 `Content-Type: text/plain`，解析时使用内部 Jackson `ObjectMapper` 将响应文本反序列化为节点，避免因 `Content-Type` 导致 `RestClient` 报 `UnknownContentTypeException`！
     - 检查返回 JSON 中是否含 `errcode` 且 `errcode != 0`（如 `40029 invalid code`、`40163 code been used`），统一转换为 `MultiAuthException(AuthErrorCode.THIRD_PARTY_API_ERROR, ...)`。
  3. **按需拉取微信用户资料**：
     - 当 `scope` 为 `snsapi_userinfo` 时，继续请求 `GET https://api.weixin.qq.com/sns/userinfo?access_token={accessToken}&openid={openId}&lang=zh_CN`，提取 `nickname`、`headimgurl`、`unionid` 组装进标准 `AuthIdentity`。

---

## 三、本阶段端到端自测与验收标准

在 `src/test` 微型假宿主（`TestHostApplication` + `InMemoryUserResolver` + `DummyTokenIssuer` + `FakePasswordAuthenticator`）中补齐端到端闭环测试：

1. **账号密码全链路测试**：
   - 显式注册 `/auth/register` 创建新账号 → `/auth/login` 正确密码登录拿到 Token → 错误密码返回标准错误码。
2. **微信 OAuth2 全分支闭环测试（`MockRestServiceServer` 模拟微信接口，含 `text/plain` Content-Type 场景）**：
   - 获取授权 URL `/auth/oauth/url?channel=wechat-mp` 拿到 `state` → 回调 `/auth/callback/wechat-mp?code=mock_code&state={state}`：
     - **分支 1**：老用户直接返回 Token；
     - **分支 2**：`auto-register=true` 时新 `openId` 自动建号并返回 Token；**20 个线程并发模拟同一新 `openId` 首次登录**，断言 `InMemoryUserResolver` 中严格只创建了 **1 条**用户记录；
     - **分支 3**：`auto-register=false` 时新 `openId` 返回 `NEED_BIND_OR_PROFILE` + `pendingToken` → 紧接着调 `/auth/bind` 绑定已有密码账号成功拿到同一用户的 Token，且再次复用该 `pendingToken` 立即被拒；
     - **异常分支**：微信返回 `{"errcode":40029,"errmsg":"invalid code"}` 时精准返回标准三方异常 JSON，且出站审计事件中 `appsecret` 与 `code` 已脱敏为 `***`。
3. **打包产物与 Enforcer 复验**：
   ```powershell
   Set-Location "g:\java\multi-auth-spring-boot-starter"; & "C:\apache-maven-3.9.9\bin\mvn.cmd" -s D:/env/maven/settings.xml clean test install
   ```
   确认 `D:\env\maven\company-repository\com\xzmobile\platform\multi-auth-spring-boot-starter\1.0.0-SNAPSHOT\` 下已成功安装最新 JAR 与 POM，自此 **Starter v1.0 正式定型冻结**，进入下游宿主验收阶段！

---

## 四、关联 RTM 追踪项（验收后更新 [00-全局上下文与架构红线.md](00-全局上下文与架构红线.md)）

- 完成项：`REQ-ARCH-06`、`REQ-ASP-05`、`REQ-CHAN-01`、`REQ-CHAN-02`；
- 阶段性推进：`REQ-CHAN-03`（Starter 包内代码与 Mock 联调已完成，Phase 4 配合微信开发者工具完成全栈真机扫码验收）。
