# 01. Phase 1（v1.0）：独立 Starter 工程骨架、零冲突门禁与顶层契约

> **执行前置必读**：开始本阶段前，必须已完整阅读 [00-全局上下文与架构红线.md](00-全局上下文与架构红线.md)。

---

## 一、阶段定位与严格边界

- **工作目录**：新建独立仓库 `g:\java\multi-auth-spring-boot-starter`（初始化独立 Git 仓库，配置 `.gitignore`）。
- **核心目标**：搭建对齐公司私服规范的多模块 Spring Boot 3.2.0 Starter 工程，配齐 `maven-enforcer-plugin` 编译期零冲突硬门禁，完成**切面 0（自动装配与配置元数据）**、通用领域模型、标准异常、极简 SPI 接口、**顶层策略接口与两大抽象模板骨架**，并在 `src/test` 搭好微型假宿主试车场。
- **严禁越界红线**：
  1. **全程禁止考虑或触碰 `ruoyi-springboot3`**，包内不得出现任何特定业务系统的表名、部门、角色、`AjaxResult` 等概念；
  2. 本阶段**不写** Redis Lua 脚本与拦截器细节（归 Phase 2），**不写**账号密码/微信/短信/邮箱的具体业务实现（密码与微信归 Phase 3，短信与邮箱留给 Phase 6 盲测）；
  3. **必须提前把 `AbstractChallengeChannelAdapter` 挑战类抽象骨架定义到位**，避免 v1.0 接口过度偏向密码/OAuth 导致 Phase 6 接短信时返工。

---

## 二、详细开发任务清单

### 任务 1：创建多模块 Maven 工程与编译期零冲突门禁

1. **目录与模块划分**：
   - 根 POM `g:\java\multi-auth-spring-boot-starter\pom.xml`：
     - `groupId`: `com.xzmobile.platform`
     - `artifactId`: `multi-auth-parent`
     - `version`: `1.0.0-SNAPSHOT`
     - `packaging`: `pom`
     - `<modules>`：`multi-auth-spring-boot-autoconfigure`、`multi-auth-spring-boot-starter`
   - **归档开发文档**：将 `g:\java\ruoyi-springboot3\docs\multi-auth-dev-plan\` 下的全套文档同步复制一份至 `g:\java\multi-auth-spring-boot-starter\docs\` 随包版本管理。
2. **父 POM 锁定与私服发布配置**（完全对齐 `company-logging-parent`）：
   - `<properties>`：`java.version=17`，`spring-boot.version=3.2.0`，UTF-8 编码，`maven-compiler-plugin` 开启 `<release>17</release>` 与 `<parameters>true</parameters>`。
   - `<dependencyManagement>`：导入 `org.springframework.boot:spring-boot-dependencies:3.2.0` (`type=pom, scope=import`)，并声明内部子模块版本。
   - `<distributionManagement>`：
     - `company-maven-releases` → `https://36.150.215.20:18081/repository/maven-releases/`
     - `company-maven-snapshots` → `https://36.150.215.20:18081/repository/maven-snapshots/`
   - **严禁在任何子模块绑定 `spring-boot-maven-plugin:repackage`**（Starter 必须是标准普通库 JAR，绝不能打成可执行 fat jar）。
3. **配置 `maven-enforcer-plugin` 硬门禁**（绑定到 `validate` 阶段）：
   - 引入规则扩展 `org.codehaus.mojo:extra-enforcer-rules`；
   - `bannedDependencies`（`<searchTransitive>true</searchTransitive>`，作用于 `compile` / `runtime` 传递作用域，排除 `test` 作用域）：
     - 封杀旧版非 Jakarta 命名空间：`javax.servlet:*`、`javax.validation:*`、`javax.mail:*`、`javax.annotation:*`、`javax.persistence:*`；
     - 封杀具体日志实现与桥接冲突源：`ch.qos.logback:*`、`org.apache.logging.log4j:log4j-core`、`org.apache.logging.log4j:log4j-to-slf4j`、`commons-logging:commons-logging`；
     - 封杀易冲突杂牌工具库：`cn.hutool:*`、`com.alibaba.fastjson2:*`、`com.alibaba:fastjson`、`com.google.guava:guava`；
   - `enforceBytecodeVersion`：`<maxJdkVersion>17</maxJdkVersion>`；
   - `dependencyConvergence`：强制传递依赖版本收敛。
4. **严格控制两个子模块的依赖表**：
   - `multi-auth-spring-boot-starter/pom.xml`：**只允许包含 2 个依赖**——`multi-auth-spring-boot-autoconfigure` 与 `org.springframework.boot:spring-boot-starter`。
   - `multi-auth-spring-boot-autoconfigure/pom.xml`：
     - 常规编译依赖仅保留：`spring-boot`、`spring-boot-autoconfigure`、`slf4j-api`、`jackson-databind`；
     - 其余能力模块全部标记 **`<optional>true</optional>`**：`spring-boot-starter-web`（或 `spring-webmvc` + `jakarta.servlet-api`）、`spring-boot-starter-data-redis`、`spring-boot-starter-aop`（或 `aspectjweaver`）、`spring-boot-configuration-processor`；
     - 测试依赖标记 **`<scope>test</scope>`**：`spring-boot-starter-test`、`spring-boot-starter-web`、`spring-boot-starter-data-redis`、`spring-boot-starter-aop`。

---

### 任务 2：定义标准异常、核心领域模型与极简 SPI

根包名统一使用 `com.xzmobile.platform.multiauth`：

1. **`exception` 包**：
   - `AuthErrorCode`（标准错误码枚举）：`CHANNEL_NOT_SUPPORTED`、`CHANNEL_DISABLED`、`INVALID_CREDENTIALS`、`CHALLENGE_EXPIRED_OR_INVALID`、`CHALLENGE_ATTEMPTS_EXCEEDED`、`RATE_LIMITED`、`REPLAY_REJECTED`、`INVALID_OAUTH_STATE`、`PENDING_TOKEN_EXPIRED`、`CONCURRENT_AUTH_LOCKED`、`THIRD_PARTY_API_ERROR`、`UNSUPPORTED_OPERATION`、`BAD_REQUEST`；
   - `MultiAuthException extends RuntimeException`：持有 `AuthErrorCode errorCode`（或 `String code`）与 `int httpStatus`，不耦合任何外部响应包装类。
2. **`model` 包（纯通用 POJO / Record，绝不绑死单一渠道或业务表字段）**：
   - `AuthIdentity`：`channel`、`appKey`、`principalId`（统一主体唯一标识：密码为用户名、微信为 `openId`、短信为手机号、邮箱为邮箱地址）、`openId`、`unionId`、`phone`、`email`、`username`、`nickname`、`avatar`、`Map<String, Object> rawAttributes`；
   - `AuthContext`：`clientIp`、`userAgent`、`clientType`（如 `pc` / `h5` / `miniapp` / `app`）、`Map<String, String> headers`、`Map<String, Object> attributes`；
   - 通用请求与响应模型：
     - `AuthLoginRequest`：`channel`、`appKey`（默认 `"default"`）、`scene`、`principal`（用户名/手机号/邮箱）、`credential`（密码/验证码/授权 `code`）、`state`、`Map<String, Object> extras`；
     - `AuthRegisterPayload`：`channel`、`appKey`、`pendingToken`（可选）、`principal`、`credential`、`nickname`、`avatar`、`Map<String, Object> profile`（允许任意宿主透传自定义扩展注册属性，包内不感知具体键名）；
     - `AuthBindPayload`：`pendingToken`（必填，首次三方登录拿到的过渡票据）、`bindChannel`（如通过密码或验证码证明老账号归属）、`principal`、`credential`、`Map<String, Object> extras`；
     - `ChallengeSendRequest`：`channel`、`appKey`、`target`（手机号/邮箱）、`scene`（如 `login` / `register` / `bind`）；
     - `OAuthAuthorizeRequest` / `OAuthAuthorizeUrlResponse`：`authorizeUrl`、`state`；
     - `AuthResult<T>`：`status`（`AUTHENTICATED` / `NEED_BIND_OR_PROFILE`）、`T token`（宿主签发的正式业务 Token）、`String pendingToken`（`status=NEED_BIND_OR_PROFILE` 时返回的一次性 5 分钟票据）、`Long pendingExpiresIn`、`String channel`。
3. **`spi` 包（严格收敛）**：
   - `AuthUserResolver<U>`：`findUser`、`registerUser`、`default bindUser`；
   - `AuthTokenIssuer<U, T>`：`T issue(U user, AuthIdentity identity, AuthContext context)`；
   - `PasswordAuthenticator<U>`：`U authenticate(String username, String rawPassword, AuthContext context)`（可选提供 `default void validateForRegister(...)` 或由 `registerUser` 处理密码哈希）；
   - `SmsSender`：`void send(String appKey, String phone, String code, String scene)`；
   - **`state` 包接口预定义**：定义 `AuthStateStore` 接口（声明验证码保存/原子核销、OAuth `state` 保存/原子核销、`pendingToken` 保存/原子消费、Nonce 防重放标记、分布式短锁加锁/解锁方法签名，具体 Redis 实现在 Phase 2 完成，本阶段可先提供一个最简内存桩或空实现供上下文启动测试）。

---

### 任务 3：顶层策略接口与两大抽象模板骨架（`channel` 包）

1. **`AuthChannelAdapter`（顶层策略接口）**：
   - `String channel()`（如 `"password"`、`"wechat-mp"`、`"sms"`、`"email"`）；
   - `default boolean supportsAppKey(String appKey)`；
   - `default OAuthAuthorizeUrlResponse buildAuthorizeUrl(OAuthAuthorizeRequest request, AuthContext context)`（默认抛 `UNSUPPORTED_OPERATION`）；
   - `default void sendChallenge(ChallengeSendRequest request, AuthContext context)`（默认抛 `UNSUPPORTED_OPERATION`）；
   - `AuthIdentity authenticate(AuthLoginRequest request, AuthContext context)`（核心身份核验模板入口）。
2. **`AbstractOAuthChannelAdapter`（OAuth2 / 三方授权模板父类）**：
   - 固化模板流程：生成随机 `state` 写入 `AuthStateStore` → 委派子类拼装第三方 `authorizeUrl`；回调认证时先向 `AuthStateStore` **一次性原子核销 `state`**（校验失败直接抛 `INVALID_OAUTH_STATE`）→ 委派子类 `exchangeIdentity(request, statePayload, context)` 换取 `AuthIdentity`。
3. **`AbstractChallengeChannelAdapter`（短信/邮箱等异步挑战类模板父类 — Phase 1 预置定位）**：
   - 固化模板流程：发码时生成指定位数随机数字验证码 → 写入 `AuthStateStore` → 委派子类 `doSendChallenge(appKey, target, code, scene)`；认证核验时先调 `AuthStateStore` **原子校验并一次性销毁验证码**（含超限作废）→ 委派子类构建标准 `AuthIdentity`。

---

### 任务 4：切面 0 自动装配骨架与 `src/test` 试车场

1. **`autoconfigure` 包**：
   - `MultiAuthProperties`（`@ConfigurationProperties(prefix = "multi-auth")`）：完整映射全局开关、`autoRegister`（默认 `true`）、`WebProperties`（**`enabled` 默认 `true`**，`basePath` 默认 `"/auth"`）、`SecurityProperties`（`keyPrefix = "multi_auth:"`、TTL、冷却与频控阈值、防重放开关）、`HttpProperties`（连接/读取超时）、`ChannelsProperties`（支持按 `Map<String, ...>` 多 `appKey` 配置 `password`、`wechatMp`，并为后续渠道留好干净扩展结构）；
   - `MultiAuthAutoConfiguration`（`@AutoConfiguration` + `@EnableConfigurationProperties(MultiAuthProperties.class)` + `@ConditionalOnProperty(prefix = "multi-auth", name = "enabled", havingValue = "true", matchIfMissing = true)`）；
   - 注册 `src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`；
   - **严禁在 `src/main/resources` 下创建任何 `application.yml` 或日志配置文件**。
2. **`src/test` 微型假宿主与装配测试**：
   - 创建 `TestHostApplication`（`@SpringBootApplication`）、内存版 `InMemoryUserResolver`、`DummyTokenIssuer`；
   - 编写 `MultiAuthAutoConfigurationTest`（基于 `ApplicationContextRunner`）：
     - 验证默认配置下 `MultiAuthProperties` 各项默认值生效（尤其断言 `web.enabled == true`、`autoRegister == true`、`security.keyPrefix == "multi_auth:"`）；
     - 验证 `multi-auth.enabled=false` 时自动配置整体静默退出；
     - 验证宿主提供自定义 `@Bean AuthStateStore` 时默认 Bean 自动退让（`@ConditionalOnMissingBean`）。

---

## 三、本阶段验收命令与通过标准

在 PowerShell 5.1 中执行以下命令，必须全部一次性通过：

```powershell
# 1. 编译、Enforcer 零冲突门禁校验、单元测试与本地安装
Set-Location "g:\java\multi-auth-spring-boot-starter"; & "C:\apache-maven-3.9.9\bin\mvn.cmd" -s D:/env/maven/settings.xml clean test install

# 2. 检查对外 starter 模块的传递依赖树（必须仅含 autoconfigure 与 spring-boot-starter）
Set-Location "g:\java\multi-auth-spring-boot-starter"; & "C:\apache-maven-3.9.9\bin\mvn.cmd" -s D:/env/maven/settings.xml -pl multi-auth-spring-boot-starter dependency:tree
```

### 硬性通过清单
- [ ] `enforcer:enforce` 0 告警通过（无 `javax.*`、无具体日志实现传递、字节码 `<= 17`、依赖收敛）；
- [ ] `multi-auth-spring-boot-starter` 的 `dependency:tree` 仅传递 `multi-auth-spring-boot-autoconfigure` 与 `spring-boot-starter`；
- [ ] `target/classes/META-INF/spring-configuration-metadata.json` 已由注解处理器自动生成；
- [ ] 检查打包产出的 `multi-auth-spring-boot-autoconfigure-1.0.0-SNAPSHOT.jar`：无 `BOOT-INF/`（非 fat jar）、无 `application.yml`、无 `TestHostApplication.class`；
- [ ] `ApplicationContextRunner` 全部条件装配单测全绿。

---

## 四、关联 RTM 追踪项（验收后更新 [00-全局上下文与架构红线.md](00-全局上下文与架构红线.md)）

- 完成项：`REQ-ARCH-01`、`REQ-ARCH-05`；
- 阶段性推进（待后续宿主联调最终闭环）：`REQ-ARCH-02`（编译门禁已就绪）、`REQ-ARCH-03`（零 DB SPI 契约已就绪）、`REQ-ARCH-06`（`src/test` 基座已就绪）、`REQ-ARCH-07`（依赖树门禁已就绪）。
