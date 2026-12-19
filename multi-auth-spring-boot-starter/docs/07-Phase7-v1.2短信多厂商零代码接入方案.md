# 07. Phase 7（v1.2）：短信多厂商零代码接入方案（纯 JDK 17 原生零 Hutool 路线）

> **前置必读**：实施本方案前请先阅读 [00-全局上下文与架构红线.md](00-全局上下文与架构红线.md)。
> **路线定位（路线 2：极致纯净零外部 SDK）**：**不新增任何 Maven 子模块、不引入 `cn.hutool:*`、不引入短信厂商重型 SDK**；全部能力基于 JDK 17 标准库（`MessageDigest`、`javax.crypto.Mac`、`Base64`）+ Starter 既有 `MultiAuthHttpExecutor` 实现，下游宿主项目（如 `ruoyi-springboot3`）**无需改依赖、无需写一行 Java 胶水代码**，仅改 YAML 即可切换短信供应商。

---

## 一、背景与建设目标

v1.1（Phase 6）已完成 `sms` 渠道的主体骨架（`SmsAuthAdapter` + `SmsSender` SPI + 开发期 `MockSmsSender`），当前若接入真实短信平台仍需业务侧手写 ~15 行 `SmsSender` 实现。

v1.2 通过在现有 `multi-auth-spring-boot-autoconfigure` 的 `channel/sms/` 下纯增量补充 **3 个原生内置发送器 + 1 个统一路由发送器**，实现 **全主流场景纯 YAML 零代码接入**：

| 配置值 `provider` | 适用厂商 / 平台 | 核心技术实现 |
| :--- | :--- | :--- |
| **`cmcc-mas`** | **中国移动云MAS**（`norsubmit` / `tmpsubmit`） | 纯 JDK `MD5` 计算 `mac` 签名 + `Base64` 请求体编码（对标官方 HTTP JSON 接口） |
| **`aliyun`** | **阿里云短信服务**（`SendSms`） | 纯 JDK `HmacSHA256` + `SHA-256` 实现官方 `ACS3-HMAC-SHA256`（V3 签名） |
| **`http`** | **Spug 推送、APISpace、聚合数据、内部网关** | 通用可配置 HTTP 模板 + 占位符安全转义 + 响应 JSON 业务成功码断言 |
| **`mock`** | 本地开发联调（兼容旧配置 `mock-enabled: true`） | 沿用既有 `MockSmsSender`（SLF4J 脱敏输出） |

同时收口 2 项旁路安全加固：`OutboundAuditClientInterceptor` 广播 `MultiAuthOutboundHttpEvent` 增加 `try-catch` 隔离保护；`SensitiveDataMasker` 补充短信网关常见敏感参数（`key`、`apikey`、`api_key`、`mac`、`secretkey`）脱敏规则。

---

## 二、架构红线与装配优先级设计

### 1. 工程结构与零污染红线
- **模块数量不变**：维持现有 `multi-auth-parent`、`multi-auth-spring-boot-autoconfigure`、`multi-auth-spring-boot-starter`（`multi-auth-spring-boot-starter` 依赖树保持严格 2 项，依然 **0 Hutool、0 第三方 SDK**）。
- **Enforcer 门禁零妥协**：根 [pom.xml](../pom.xml#L140-L168) 的 `bannedDependencies`（禁用 `cn.hutool:*`、`fastjson*`、`guava`）、`enforceBytecodeVersion <= 17`、`dependencyConvergence` 保持原样全部通过。
- **既有核心与下游 0 修改**：`core/*`、`security/*`、`state/*`、`web/*`、`channel/password/*`、`channel/wechat/*`、`channel/email/*`、`channel/sms/SmsAuthAdapter`、`channel/sms/MockSmsSender` 及下游 RuoYi 胶水代码 **0 行修改**。

### 2. `SmsSender` 装配优先级链（100% 向后兼容）

```mermaid
flowchart TD
    A["1. 宿主自定义 SmsSender Bean（最高优先，随时可完全接管）"] -->|未注册| B["2. 内置 RoutingSmsSender（当 provider 配置为 cmcc-mas/aliyun/http 时激活）"]
    B -->|未配置真实 provider| C["3. MockSmsSender（当 provider=mock 或 mock-enabled=true 时激活）"]
    C -->|均未启用| D["SmsAuthAdapter 静默退避（0 Bean 污染、0 启动报错）"]
```

- **向后兼容旧配置**：已配 `multi-auth.channels.sms.mock-enabled=true` 且未设 `provider` 时，依然由 `MultiAuthMockSmsAutoConfiguration` 激活 `MockSmsSender`；
- **真实供应商激活条件**：配置了 `multi-auth.channels.sms.provider`（非空且非 `mock`），或任意 `apps.<appKey>.provider` 指向真实厂商，或者 `sms.http.enabled=true` 时，由 `MultiAuthNativeSmsAutoConfiguration`（排在 `MultiAuthMockSmsAutoConfiguration` 之前）注册统一的 `RoutingSmsSender` 覆盖 `MockSmsSender`。

---

## 三、代码目录与核心设计

### 1. 文件清单（全部收敛在现有 `autoconfigure` 模块）
```text
multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/
├── autoconfigure/
│   ├── MultiAuthProperties.java                 # 扩展 SmsProperties / SmsChannelProperties（新增 provider + cmccMas/aliyun/http）
│   └── MultiAuthNativeSmsAutoConfiguration.java # 【新增】条件装配 RoutingSmsSender 与各内置 Provider
├── channel/sms/
│   ├── SmsSenderStrategy.java                   # 【新增】内置厂商接口（supports(provider) + send(appKey, phone, code, scene)）
│   ├── RoutingSmsSender.java                    # 【新增】implements SmsSender，按 appKey 解析 provider 并路由
│   ├── CmccMasSmsSender.java                    # 【新增】中国移动云MAS 纯 JDK MD5+Base64 实现
│   ├── AliyunSmsSender.java                     # 【新增】阿里云 ACS3-HMAC-SHA256 V3 纯 JDK 实现
│   ├── HttpTemplateSmsSender.java               # 【新增】通用 HTTP 模板（Spug/APISpace/聚合数据/自建网关）
│   └── SmsCryptoSupport.java                    # 【新增】包内私有纯 JDK 摘要/HMAC/Hex 工具（MD5/SHA256/HmacSHA256）
└── http/
    ├── OutboundAuditClientInterceptor.java      # 【加固】finally 中 publishEvent 增加 try-catch 隔离
    └── SensitiveDataMasker.java                 # 【加固】补充 key/apikey/api_key/mac/secretkey 脱敏正则
```
并在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 中将 `MultiAuthNativeSmsAutoConfiguration` 注册在 `MultiAuthMockSmsAutoConfiguration` 之前。

---

## 四、三大内置发送器核心协议设计

> **公共约束**：全部通过 `MultiAuthHttpExecutor.execute("sms", client -> ...)` 发请求，自动复用连接/读超时（`multi-auth.http.*`）、敏感字段脱敏与 `MultiAuthOutboundHttpEvent` 审计事件；任一厂商返回异常码或 HTTP 错误统一转为 `MultiAuthException(AuthErrorCode.THIRD_PARTY_API_ERROR, ...)`（异常信息严禁回显密钥）。

### 1. `CmccMasSmsSender`（`provider = cmcc-mas`，中国移动云MAS）
- **配置属性（`multi-auth.channels.sms.cmcc-mas.*`）**：
  - `endpoint`（默认 `https://112.35.1.155:1992/sms/tmpsubmit` 或按本地局点/协议配置；支持切换 `norsubmit` / `tmpsubmit`）
  - `ecName`（企业名称）
  - `apId`（接口账号用户名）
  - `secretKey`（接口密钥）
  - `sign`（签名编码）
  - `templateId`（模板 ID；若配了 `templateId` 且走 `tmpsubmit`，自动把 `code` 作为模板参数 JSON 数组 `["<code >"]` 发送；否则可配 `contentTemplate` 走 `norsubmit`，占位符 `{code}` / `{ttlMinutes}`）
  - `addSerial`（扩展码，默认 `""`）
  - `mode`（`TEMPLATE` 默认 / `NORMAL`）
- **签名算法（纯 JDK）**：
  - `TEMPLATE` 模式拼接：`ecName + apId + secretKey + templateId + mobiles + paramsJson + sign + addSerial`；
  - `NORMAL` 模式拼接：`ecName + apId + secretKey + mobiles + content + sign + addSerial`；
  - 对拼接串做 UTF-8 `MD5` 取 32 位小写十六进制作为 `mac`；
  - 组装完整 JSON 后整体进行 UTF-8 `Base64.getEncoder().encodeToString(...)`，以 `POST` 表单/纯文本正文发送。
- **成功判定**：解析响应 JSON 中的 `success`（`boolean`）与 `rspcod`（`"success"`），任一不满足即抛 `THIRD_PARTY_API_ERROR`。

### 2. `AliyunSmsSender`（`provider = aliyun`，阿里云短信 `SendSms`）
- **配置属性（`multi-auth.channels.sms.aliyun.*`）**：
  - `endpoint`（默认 `https://dysmsapi.aliyuncs.com`）
  - `accessKeyId`、`accessKeySecret`
  - `signName`（短信签名）
  - `templateCode`（短信模板 CODE）
  - `codeParamName`（默认 `"code"`）
  - `ttlParamName`（可选，如 `"time"`；非空时顺便传 `{ttlMinutes}`）
- **签名算法（官方 `ACS3-HMAC-SHA256`，纯 JDK `Mac` + `MessageDigest`）**：
  - 公共 Header：`x-acs-action: SendSms`、`x-acs-version: 2017-05-25`、`x-acs-date`（UTC `yyyy-MM-dd'T'HH:mm:ss'Z'`）、`x-acs-signature-nonce`（UUID）、`x-acs-content-sha256`（对空串或 JSON Body 做 SHA-256 hex）；
  - 构造 CanonicalRequest → `HMAC-SHA256(accessKeySecret, StringToSign)` 生成 `Authorization: ACS3-HMAC-SHA256 Credential=...,SignedHeaders=...,Signature=...`；
  - 将 `PhoneNumbers`、`SignName`、`TemplateCode`、`TemplateParam`（JSON）按阿里云 `SendSms` 规范以 `POST` 查询参数发送（Body 为空，SHA-256 固定为空串摘要）。
- **成功判定**：解析响应 JSON 的 `Code`，必须等于 `"OK"`，否则抛 `THIRD_PARTY_API_ERROR`。

### 3. `HttpTemplateSmsSender`（`provider = http`，Spug / APISpace / 聚合数据 / 自建网关）
- **配置属性（`multi-auth.channels.sms.http.*`）**：
  - `enabled`（默认 `false`；或当 `provider=http` 时自动激活）
  - `url`、`method`（`POST`/`GET`）、`contentType`（`application/json` / `application/x-www-form-urlencoded`）
  - `headers`（`Map<String, String>`）、`bodyTemplate`
  - `successJsonPath`（点号路径，如 `"code"`、`"error_code"`）+ `successExpectedValue`
- **安全渲染**：URL Query 与 Form 正文对变量值执行 UTF-8 URL 编码；JSON 正文对变量值执行 JSON 字符串转义，避免特殊字符破坏报文结构。

---

## 五、全场景零代码 YAML 配置参考

> **安全红线**：以下密钥全部使用 `${ENV:}` 环境变量占位符，严禁写入 Git 追踪文件中。

### 1. 中国移动云MAS
```yaml
multi-auth:
  channels:
    sms:
      enabled: true
      provider: cmcc-mas
      cmcc-mas:
        endpoint: "https://112.35.1.155:1992/sms/tmpsubmit"
        ec-name: "${CMCC_MAS_EC_NAME:}"
        ap-id: "${CMCC_MAS_AP_ID:}"
        secret-key: "${CMCC_MAS_SECRET_KEY:}"
        sign: "${CMCC_MAS_SIGN:}"
        template-id: "${CMCC_MAS_TEMPLATE_ID:}"
        mode: TEMPLATE
```

### 2. 阿里云短信
```yaml
multi-auth:
  channels:
    sms:
      enabled: true
      provider: aliyun
      aliyun:
        access-key-id: "${ALIYUN_SMS_AK:}"
        access-key-secret: "${ALIYUN_SMS_SK:}"
        sign-name: "${ALIYUN_SMS_SIGN:}"
        template-code: "${ALIYUN_SMS_TPL_CODE:}"
        code-param-name: "code"
```

### 3. Spug / APISpace / 聚合数据（`provider: http`）
```yaml
# Spug 推送平台示例（APISpace / 聚合数据只需按各自接口替换 url、headers、body-template、success-json-path）
multi-auth:
  channels:
    sms:
      enabled: true
      provider: http
      http:
        method: POST
        url: "https://push.spug.cc/send/${SPUG_TEMPLATE_CODE:}"
        content-type: application/json
        body-template: '{"name":"登录验证码","code":"{code}","targets":"{phone}"}'
        success-json-path: "code"
        success-expected-value: "200"
```

*(支持多 `appKey` 混用：例如全局 `provider: cmcc-mas`，同时在 `multi-auth.channels.sms.apps.marketing.provider: http` 单独为某业务线切换为 HTTP 通道。)*

---

## 六、测试验证矩阵与验收命令

### 1. 核心必测用例
1. **官方签名确定性测试（Golden Test）**：使用固定 `Clock` / 固定时间戳 + 已知测试 AK/SK，断言 `AliyunSmsSender`（`ACS3-HMAC-SHA256`）及 `CmccMasSmsSender`（`MD5 + Base64`）生成的签名与规范结果逐字节一致（确保与云厂商官方校验完全匹配）。
2. **HTTP 出站模拟测试（`MockRestServiceServer` + `MockMvc`）**：
   - 验证 `cmcc-mas`、`aliyun`、Spug、APISpace、聚合数据均能端到端完成 `POST /auth/challenge/send` → `POST /auth/login`（含 Redis 60s 冷却与 5 次错码销毁）；
   - 验证平台返回 HTTP 200 但业务失败码时精准抛出 `THIRD_PARTY_API_ERROR`。
3. **装配优先级与退避测试（`ApplicationContextRunner`）**：
   - 验证 `自定义 SmsSender > RoutingSmsSender > MockSmsSender > 静默退避`；
   - 验证按 `appKey` 路由不同 `provider` 互不干扰。
4. **旁路事件安全加固测试（`MultiAuthHttpExecutorTest`）**：
   - 模拟下游 `@EventListener` 抛出 `RuntimeException`，确认外呼主流程仍正常返回结果、仅打印告警日志；
   - 验证 `SensitiveDataMasker` 对 `key=`、`mac`、`secretKey` 等字段正确打码为 `***`。

### 2. 验收命令（Windows PowerShell 5.1）
```powershell
# 1. 全量构建、单测与 Enforcer 门禁（必须 0 hutool、字节码 <= 17、依赖收敛全绿）
Set-Location "g:\java\multi-auth-spring-boot-starter"; & "C:\apache-maven-3.9.9\bin\mvn.cmd" -s D:/env/maven/settings.xml clean test install

# 2. 复查 multi-auth-spring-boot-starter 传递依赖树纯净度
Set-Location "g:\java\multi-auth-spring-boot-starter"; & "C:\apache-maven-3.9.9\bin\mvn.cmd" -s D:/env/maven/settings.xml -pl multi-auth-spring-boot-starter dependency:tree

# 3. 核查 OCP 保护范围 0 行修改
Set-Location "g:\java\multi-auth-spring-boot-starter"; git diff --stat HEAD -- "multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/core" "multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/security" "multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/state" "multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/web" "multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/channel/password" "multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/channel/wechat" "multi-auth-spring-boot-autoconfigure/src/main/java/com/xzmobile/platform/multiauth/channel/email"
```

---

## 七、下游 RuoYi 零改造接入效果

实施完成后，`ruoyi-springboot3` **不改 `pom.xml`、不加任何第三方依赖、不改任何 Java 胶水代码**，只需在 `application-local.yml` 或配置中心填入对应厂商的 `provider` 与密钥参数，即可直接启用中国移动云MAS / 阿里云 / Spug / APISpace / 聚合数据短信验证码登录。
