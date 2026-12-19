# 02. Phase 2（v1.0）：Redis Lua 风控底座与横切安全切面

> **执行前置必读**：开始本阶段前，必须已阅读 [00-全局上下文与架构红线.md](00-全局上下文与架构红线.md)，且 Phase 1（[01-Phase1-Starter工程骨架与顶层契约.md](01-Phase1-Starter工程骨架与顶层契约.md)）已 `mvn clean test install` 全绿通过。

---

## 一、阶段定位与严格边界

- **工作目录**：`g:\java\multi-auth-spring-boot-starter`（仅在独立 Starter 仓库内开发与自测）。
- **核心目标**：基于 `StringRedisTemplate` + Jackson 纯 JSON + Redis Lua 脚本构建无竞争条件的状态存储底座，并一次性落地 **切面 1（防刷限流 AOP）**、**切面 2（防重放与原子状态核销）**、**切面 4（出站 HTTP 脱敏审计与事件发布）**、**切面 5（默认开箱 Web 入口与限域异常处理器）**。
- **严禁越界红线**：
  1. **严禁考虑或修改 `ruoyi-springboot3`**；
  2. **严禁向宿主容器裸注册 `@Bean RestClient`、`@Bean ObjectMapper`、`@Bean RedisTemplate`**；
  3. **严禁注册 `SecurityFilterChain`**，`@RestControllerAdvice` 必须严格锁定 `basePackageClasses = MultiAuthController.class`。

---

## 二、详细开发任务清单

### 任务 1：实现状态存储底座与 3 个核心 Lua 脚本（`state` 包 + `resources/lua/`）

1. **Lua 脚本实现（`src/main/resources/lua/`，确保兼容 Redis 6.x / 7.x，不依赖高版本专属命令）**：
   - `lua/rate_limit.lua`：
     - 一次网络往返原子校验三道阈值：① 冷却锁 Key（`multi_auth:limit:cooldown:{channel}:{target}`）是否存在；② 单目标账号日计数 Key（`multi_auth:limit:daily:{channel}:{target}:{yyyyMMdd}`）是否达到 `dailyLimitPerTarget`；③ 单 IP 窗口计数 Key（`multi_auth:limit:ip:{ip}:{window}`）是否达到阈值；
     - 任一超限立即返回对应拒绝码（不误加其他计数器）；全部通过则原子写入冷却锁（`SET PX`）并 `INCR` 递增日计数与 IP 计数（首次递增时自动设置 `EXPIRE`），返回放行码。
   - `lua/verify_and_consume_code.lua`：
     - 读取 `multi_auth:code:{channel}:{scene}:{target}`（存储结构或 Hash 含 `code` 与 `attempts`）；
     - Key 不存在返回 `EXPIRED`；
     - 若传入验证码不匹配：`attempts + 1`，若达到 `maxVerifyAttempts`（默认 5 次）则立即 `DEL` 销毁该 Key 并返回 `ATTEMPTS_EXCEEDED`，否则保留剩余 `PTTL` 写回并返回 `MISMATCH`；
     - 若传入验证码完全匹配：**当场 `DEL` 一次性原子销毁该 Key** 并返回 `OK`（确保高并发下 20 个相同请求同时到达最多只有 1 个拿到 `OK`）。
   - `lua/consume_state.lua`：
     - 对 `multi_auth:state:{state}` 或 `multi_auth:pending:{pendingToken}` 执行 `local val = redis.call('GET', KEYS[1]); if val then redis.call('DEL', KEYS[1]); end; return val` 原子读取并销毁，彻底防并发重放。
   - （附加小脚本）分布式锁安全释放脚本：`if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) else return 0 end`（绝不误删他人持有的锁）。
2. **`RedisAuthStateStore` 实现**：
   - 仅注入标准 `StringRedisTemplate`，内部维护一个**私有**纯 Jackson `ObjectMapper`（**不加 `@Bean`、绝不开启多态 `@type` 类型写入**），所有 Key 自动拼接 `properties.getSecurity().getKeyPrefix()`（默认 `"multi_auth:"`）；
   - 实现挑战码存储与 Lua 原子核销、OAuth `state` 存储与原子核销、`pendingToken`（暂存 `AuthIdentity` JSON，默认 TTL 300s）存储与原子消费、`Nonce` `SET NX` 防重放标记（`multi_auth:nonce:{nonce}`）、以及并发注册短锁 `tryAcquireRegisterLock` / `releaseRegisterLock`（Key：`multi_auth:lock:reg:{channel}:{principalId}`，`SET NX PX 10000` + 随机 `lockToken`）。
3. **`InMemoryAuthStateStore` 实现**：
   - 基于 `ConcurrentHashMap` + 过期时间戳 + `synchronized`/`compute` 原子操作实现同等语义的内存兜底实现（供无 Redis 轻量单测或 `@ConditionalOnMissingBean` 退化测试使用）。
   - 自动配置规则：存在 `StringRedisTemplate` 时默认装配 `RedisAuthStateStore`（标注 `@ConditionalOnMissingBean(AuthStateStore.class)`）。

---

### 任务 2：实现切面 1 — 防刷限流切面（`security` 包）

1. **`@AuthRateLimit` 注解**：
   - 支持配置或 SpEL/参数提取 `channel`、`target`、`cooldownSeconds`（默认取全局配置 60s）；
2. **`RateLimitGuard` 与 `AuthRateLimitAspect`（`@Aspect`）**：
   - 切点严格限定 `@annotation(authRateLimit)`，**严禁使用 `execution(* com..*.*(..))` 等包扫描表达式**；
   - 从方法参数或 `AuthContext` 提取 `channel`、`target`、`clientIp`，调用 `rate_limit.lua`，被拒时抛出带明确提示（冷却中 / 今日次数已达上限 / IP 请求过频）的 `MultiAuthException(AuthErrorCode.RATE_LIMITED)`；
   - 在 `@ConditionalOnClass(name = "org.aspectj.lang.annotation.Aspect")` 下由自动配置类挂载。

---

### 任务 3：实现切面 2 — 防重放 MVC 拦截器（`security` 包）

1. **`ReplayProtectionInterceptor implements HandlerInterceptor`**：
   - 当 `multi-auth.security.replay-enabled=true` 时生效；
   - 校验请求头 `X-Timestamp`（毫秒时间戳，与服务器当前时间差超过 `replayWindowSeconds` 默认 ±60s 直接抛 `REPLAY_REJECTED`）与 `X-Nonce`（长度校验 + 调用 `AuthStateStore.markNonceIfAbsent(nonce, ttl)`，若已存在则说明抓包重放，直接抛 `REPLAY_REJECTED`）；
   - **关键实战细节（浏览器重定向回调豁免）**：OAuth2 第三方平台（如微信网页授权）通过浏览器 302 `GET` 重定向回调 `/auth/callback/{channel}?code=...&state=...` 时无法携带自定义请求头 `X-Timestamp`/`X-Nonce`，其防重放由 `AbstractOAuthChannelAdapter` 中的**一次性 `state` 原子核销**承担；因此拦截器默认仅拦截写操作（`POST`/`PUT`/`DELETE`）或自动豁免 `/callback/**` 与 `/oauth/url` `GET` 端点。
2. **拦截器限域挂载**：
   - 在 `MultiAuthWebAutoConfiguration`（实现 `WebMvcConfigurer`）中仅将拦截器 `addPathPatterns(basePath + "/**")`，**绝不拦截宿主业务路径**。

---

### 任务 4：实现切面 4 — 出站 HTTP 审计与脱敏事件切面（`http` 包）

1. **`MultiAuthHttpExecutor`（杜绝 Bean 抢占）**：
   - 由 `MultiAuthRestClientAutoConfiguration` 构建，内部**私有持有**基于 `RestClient.builder()` 定制的 `RestClient` 实例（配置 `SimpleClientHttpRequestFactory` 或 JDK `JdkClientHttpRequestFactory` 连接/读取超时，并挂载 `OutboundAuditClientInterceptor`），**严禁向 Spring 容器裸暴露 `@Bean RestClient`**。
2. **`OutboundAuditClientInterceptor implements ClientHttpRequestInterceptor`**：
   - 包装可重复读响应体（确保拦截器读取响应摘要后，下游渠道适配器仍能正常反序列化 JSON，不抛 `Stream closed`）；
   - **敏感字段 100% 脱敏**：对请求 URI Query 参数（如 `secret=...`、`appsecret=...`、`code=...`、`access_token=...`）和响应 JSON 中的敏感键值（如 `"access_token":"..."`、`"refresh_token":"..."`、`"session_key":"..."`）统一正则替换为 `***`；
   - 计算请求耗时 `durationMs`，通过 `slf4j-api` 输出结构化脱敏日志，并通过 Spring `ApplicationEventPublisher` 发布标准事件 **`MultiAuthOutboundHttpEvent`**（包含 `channel`、`method`、`maskedUrl`、`statusCode`、`maskedRequestBody`、`maskedResponseBody`、`durationMs`、`errorMessage`）。

---

### 任务 5：实现切面 5 — 默认开箱 Web 入口与限域异常切面（`web` 包）

1. **`MultiAuthWebAutoConfiguration`**：
   - 条件：`@ConditionalOnWebApplication(type = SERVLET)` + `@ConditionalOnProperty(prefix = "multi-auth.web", name = "enabled", havingValue = "true", matchIfMissing = true)`（**默认开启**）。
2. **`MultiAuthController`（基础路径 `${multi-auth.web.base-path:/auth}`）**：
   - 定义标准 REST 端点（从 `HttpServletRequest` 自动提取真实 `clientIp`、`User-Agent`、`X-Client-Type` 组装 `AuthContext`，委派给核心门面接口——若 `MultiAuthService` 在 Phase 3 才写完整逻辑，本阶段先定义好 `MultiAuthOperations` 接口或门面骨架供 Controller 注入与 Mock 测试）：
     - `GET  /oauth/url`：获取第三方授权跳转 URL；
     - `POST /challenge/send`：发送挑战验证码；
     - `POST /login`：统一登录入口；
     - `POST /register`：统一显式注册入口；
     - `POST /bind`：凭 `pendingToken` 绑定已有账号；
     - `GET|POST /callback/{channel}`：第三方授权统一回调入口。
3. **`MultiAuthExceptionHandler`（严格限域！）**：
   - 必须标注 **`@RestControllerAdvice(basePackageClasses = MultiAuthController.class)`**；
   - 捕获 `MultiAuthException` 及参数校验异常，返回干净标准 JSON（含 `code`、`message`、`timestamp`），绝不触碰宿主任何其他 Controller 的异常。

---

## 三、本阶段自测用例与验收命令

在 `src/test` 中编写完整集成与并发压测用例（连接本机 `127.0.0.1:6379` Redis 测试库，测试前后清理对应 `multi_auth_test:*` Key）：

1. **Redis Lua 与 20 线程高并发压测（`RedisAuthStateStoreConcurrencyTest`）**：
   - 连续输错 5 次验证码后，第 6 次即使输入正确验证码也返回失效；
   - 使用 `CountDownLatch` 启动 **20 个并发线程**同时核销同一个正确验证码：断言**严格只有 1 个线程返回成功**，其余 19 个全部失败；
   - 使用 `CountDownLatch` 启动 **20 个并发线程**同时核销同一个 OAuth `state` 及同一个 `pendingToken`：断言严格只有 1 个线程拿到载荷；
   - 20 线程并发争抢同一 `multi_auth:lock:reg:wechat-mp:openid_001` 短锁：仅 1 个线程获锁成功，且非持锁者无法误释放他人锁。
2. **切面 1 防刷限流测试（`AuthRateLimitAspectTest`）**：
   - 第 1 次调用放行，60s 内第 2 次抛 `RATE_LIMITED`；超过日上限或 IP 阈值抛 `RATE_LIMITED`。
3. **切面 2 防重放与切面 5 限域异常测试（`MultiAuthWebSliceTest`，基于 `MockMvc`）**：
   - 相同 `X-Nonce` 发送第 2 次 `/auth/login` 被拦截返回防重放错误码；过期 `X-Timestamp` 被拒；`GET /auth/callback/wechat-mp` 不带防重放头可正常进入业务层；
   - 在 `src/test` 额外写一个包外的 `DummyHostBusinessController` 故意抛 `RuntimeException`，用 `MockMvc` 验证 **`MultiAuthExceptionHandler` 绝没有越界拦截它**；
   - 在 `src/test` 写一个注入 `@Autowired RestClient` 的测试组件（宿主自建一个 `@Bean RestClient`），验证容器启动**不报 `NoUniqueBeanDefinitionException`**。
4. **切面 4 出站脱敏与事件测试（`MultiAuthHttpExecutorTest`，基于 `MockRestServiceServer`）**：
   - 模拟请求 `https://api.weixin.qq.com/sns/oauth2/access_token?appid=wx123&secret=REAL_SECRET_999&code=CODE_888`，注册测试 `@EventListener` 捕获 `MultiAuthOutboundHttpEvent`，断言事件与日志中完全不包含 `REAL_SECRET_999`、`CODE_888` 及响应中的真实 `access_token`，且下游调用方仍能完整反序列化原始响应 JSON！

### 验收执行命令
```powershell
Set-Location "g:\java\multi-auth-spring-boot-starter"; & "C:\apache-maven-3.9.9\bin\mvn.cmd" -s D:/env/maven/settings.xml clean test install
```

---

## 四、关联 RTM 追踪项（验收后更新 [00-全局上下文与架构红线.md](00-全局上下文与架构红线.md)）

- 完成项：`REQ-ARCH-04`、`REQ-ASP-01`、`REQ-ASP-02`、`REQ-ASP-03`、`REQ-ASP-04`、`REQ-ASP-06`、`REQ-ASP-07`；
- 阶段性推进：`REQ-ASP-05`（分布式短锁底座已就绪，Phase 3 接入编排闭环）、`REQ-ARCH-07`（零 Bean 抢占与限域 Advice 单测已验证）。
