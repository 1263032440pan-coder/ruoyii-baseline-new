# 06. Phase 6（v1.1 扩展性实战大考 & 私服发版）：增量接入短信与邮箱渠道

> **执行前置必读**：开始本阶段前，必须已阅读 [00-全局上下文与架构红线.md](00-全局上下文与架构红线.md)，且 v1.0（Phase 1 ~ Phase 5）已全部验收闭环。

---

## 一、阶段定位与开闭原则（OCP）考核铁律

- **工作目录**：`g:\java\multi-auth-spring-boot-starter`（及可选在宿主开启配置验证）。
- **核心目标**：
  1. 对 v1.0 搭建的「策略注册表 + 抽象模板方法 + 横切切面 + 极简 SPI」架构发起**实战盲测大考**——增量接入 **短信验证码渠道（`sms`）** 与 **邮箱验证码渠道（`email`）**；
  2. 通过考核后补齐开源级 `README.md` 接入文档，执行 `mvn deploy` 正式发布至公司 Nexus 私服。
- **开闭原则（OCP）大考硬指标（一票否决线）**：
  - 接入 `sms` 和 `email` 全过程中，以下既有文件必须保持 **0 行代码修改**：
    1. 核心编排引擎：`MultiAuthService.java`、`AuthChannelRegistry.java`；
    2. 5 大切面基础设施：`AuthRateLimitAspect`、`ReplayProtectionInterceptor`、`RedisAuthStateStore`、`MultiAuthHttpExecutor`、`MultiAuthController`、`MultiAuthExceptionHandler`；
    3. 已有渠道适配器：`PasswordAuthAdapter.java`、`WechatMpAdapter.java`；
    4. 下游宿主适配层：`RuoyiAuthUserResolver`、`RuoyiAuthTokenIssuer`、`BareUserResolver`、`sys_user_auth` 表结构！
  - *注：若接入过程中发现任何不得不改 `MultiAuthService` 或宿主 SPI 的地方，说明顶层抽象存在耦合漏点，必须先检讨并重塑抽象模板层，直至满足“新增 1 个渠道 = 仅新增 1 个 Adapter 子类 + 配置段”。*

---

## 二、详细开发任务清单

### 任务 1：增量落地短信验证码渠道（`channel/sms` 包）

1. **可选依赖声明**（`multi-auth-spring-boot-autoconfigure/pom.xml`）：
   - 若集成 `SMS4J`（如 `org.dromara.sms4j:sms4j-provider` 或适配包），**必须标 `<optional>true</optional>`**，且引入后立即跑一遍 `maven-enforcer-plugin` 确认未带入 `javax.*`、具体日志实现或 `hutool` 污染！（若三方全量包传递依赖过重不满足零冲突门禁，优先保持 `SmsSender` 纯净 SPI + 内置轻量实现，把具体云厂商 SDK 留作可选桥接）。
2. **`MockSmsSender implements SmsSender`（默认开发态兜底）**：
   - 装配条件：`@ConditionalOnMissingBean(SmsSender.class)` + `@ConditionalOnProperty(prefix = "multi-auth.channels.sms", name = "mock-enabled", havingValue = "true", matchIfMissing = false)`（仅显式开启 `mock-enabled: true` 时注册，绝不在生产环境静默吞短信！）；
   - 通过 `slf4j-api` 打印醒目的开发联调验证码日志（生产环境宿主只需提供一个实现 `SmsSender` 的 `@Component` 调阿里云/SMS4J 即可无缝接管）。
3. **`SmsAuthAdapter extends AbstractChallengeChannelAdapter`**：
   - `channel()` 返回 `"sms"`；
   - 手机号格式基础校验 → 直接复用父类 `AbstractChallengeChannelAdapter` 的验证码生成、`AuthStateStore` 存储与 Lua 一次性原子核销（含输错 5 次销毁）→ 发码委派 `SmsSender#send(appKey, phone, code, scene)` → 核验成功后产出 `AuthIdentity(channel="sms", principalId=phone, phone=phone)`；
   - 自动继承切面 1（60s 冷却 + 单手机号日上限 + IP 限流）、切面 2（防重放与并发注册短锁）及切面 3（自动注册 / 显式注册 / `pendingToken` 绑定）。

---

### 任务 2：增量落地邮箱验证码渠道（`channel/email` 包）

1. **可选依赖声明**（`multi-auth-spring-boot-autoconfigure/pom.xml`）：
   - 引入 Spring Boot 3.2 官方原生 `org.springframework.boot:spring-boot-starter-mail`，严格标记 **`<optional>true</optional>`**（底层为 `jakarta.mail`，100% 符合 Enforcer 门禁）。
2. **`EmailAuthAdapter extends AbstractChallengeChannelAdapter`**：
   - `channel()` 返回 `"email"`；
   - 装配条件：`@ConditionalOnClass(name = "org.springframework.mail.javamail.JavaMailSender")` + `@ConditionalOnBean(JavaMailSender.class)`（只有当宿主引入了 `spring-boot-starter-mail` 并配置了 `spring.mail.*` 时才自动激活，对不需要邮件登录的宿主 0 负担！）；
   - 发码方法使用 `JavaMailSender` 发送验证码邮件（支持配置邮件标题与正文模板 `{code}` / `{ttlMinutes}`）；
   - 核验成功后产出 `AuthIdentity(channel="email", principalId=emailLowerCase, email=emailLowerCase)`。

---

### 任务 3：配置元数据补充、扩展指引与私服发版

1. **在 `MultiAuthProperties.ChannelsProperties` 中增量补充 `sms` 与 `email` 配置属性类**（保持既有配置项 100% 向后兼容）。
2. **编写仓库根目录 `g:\java\multi-auth-spring-boot-starter\README.md`**：
   - 包含：组件定位与职责边界、Maven 引入坐标、5 分钟最小接入示例（2 个必选 SPI）、全量 `multi-auth.*` YAML 配置参考、已内置 4 大渠道（`password` / `wechat-mp` / `sms` / `email`）启用说明、以及如何用 30 行代码扩展新渠道（如微信小程序 `code2Session`、企业微信、钉钉、飞书）。
3. **发布至公司 Nexus 私服**：
   - 执行 `mvn clean deploy` 推送至 `company-maven-snapshots`（或确认版本号后发布至 `company-maven-releases`）。

---

## 三、OCP 大考审查与发版验收命令

```powershell
# 1. 运行全量测试与 Enforcer 零冲突门禁（确保新增 mail 等可选依赖未破坏任何红线）
Set-Location "g:\java\multi-auth-spring-boot-starter"; & "C:\apache-maven-3.9.9\bin\mvn.cmd" -s D:/env/maven/settings.xml clean test install

# 2. 【OCP 扩展性大考硬核验】检查核心编排与 5 大切面是否真正做到 0 行修改（输出必须为空！）
Set-Location "g:\java\multi-auth-spring-boot-starter"; git diff HEAD -- "multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/core/*" "multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/security/*" "multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/state/*" "multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/http/*" "multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/web/*"

# 3. 发布至公司 Nexus 私服
Set-Location "g:\java\multi-auth-spring-boot-starter"; & "C:\apache-maven-3.9.9\bin\mvn.cmd" -s D:/env/maven/settings.xml clean deploy
```

### 硬性通过清单
- [ ] 短信渠道单测全绿：发码 → 60s 内重复发码被切面 1 拦截 → 输错 5 次作废 → 正确验证码登录/自动注册/`pendingToken` 绑定全通；
- [ ] 邮箱渠道单测全绿（Mock `JavaMailSender` 断言邮件正文包含生成的验证码，核验后成功签发宿主 Token；未配 `JavaMailSender` 时自动静默不报错）；
- [ ] `enforcer:enforce` 与 `starter` 模块 `dependency:tree` 复查 100% 纯净（未强拉 `spring-boot-starter-mail` 给不需要的宿主）；
- [ ] **OCP 变更集审查通过**：`MultiAuthService`、5 大切面、宿主 `AuthUserResolver`/`AuthTokenIssuer` 均为 **0 行修改**；
- [ ] `mvn deploy` 成功上传至 `https://36.150.215.20:18081/repository/maven-snapshots/`（或 `releases`）。

---

## 四、关联 RTM 追踪项（验收后更新 [00-全局上下文与架构红线.md](00-全局上下文与架构红线.md)）

- 最终收官完成项：`REQ-CHAN-04`、`REQ-CHAN-05`、`REQ-VER-02`、`REQ-VER-03`（全量 29 项 RTM 需求 100% 交付闭环）。
