# 05. Phase 5（v1.0）：纯净裸 Spring Boot 3.2.0 项目零改包解耦验收

> **执行前置必读**：开始本阶段前，必须已阅读 [00-全局上下文与架构红线.md](00-全局上下文与架构红线.md)，且 Phase 1 ~ Phase 4 已完成。

---

## 一、阶段定位与严格边界

- **工作目录**：新建独立验证工程 `g:\java\multi-auth-bare-demo`（与 RuoYi 物理隔离，不含一行若依代码）。
- **核心目标**：以最严苛的“跨生态裸工程接入”视角，在 **`g:\java\multi-auth-spring-boot-starter` 源码 0 行修改** 的前提下，验证任何标准 Spring Boot 3.2.0 项目仅引入 Starter + 编写 ~50 行最简 SPI 实现，即可通过默认开启的 `multi-auth.web.enabled=true` 开箱跑通多渠道注册与登录，且与宿主自定义 Bean 100% 零冲突。

---

## 二、详细开发与验证任务清单

### 任务 1：搭建纯净 Spring Boot 3.2.0 裸工程

1. 创建 `g:\java\multi-auth-bare-demo\pom.xml`：
   - `<parent>` 直接继承官方 `org.springframework.boot:spring-boot-starter-parent:3.2.0`（`<java.version>17</java.version>`）；
   - `<dependencies>` **仅引入 4 项**：
     - `org.springframework.boot:spring-boot-starter-web`
     - `org.springframework.boot:spring-boot-starter-data-redis`
     - `com.xzmobile.platform:multi-auth-spring-boot-starter:1.0.0-SNAPSHOT`
     - `org.springframework.boot:spring-boot-starter-test` (`scope=test`)
   - **刻意不引入** Spring Security、不引入 MyBatis、不建任何部门表/班级表/角色表！

---

### 任务 2：用 ~50 行代码实现扁平用户与极简 SPI

1. **极简扁平用户对象**：`record BareUser(String id, String username, String nickname, String passwordHash) {}`（完全没有 `deptId`、`roleId` 等任何组织架构字段）。
2. **实现 3 个 SPI Bean**（内存 `ConcurrentHashMap` 存储）：
   - `BareUserResolver implements AuthUserResolver<BareUser>`；
   - `BareTokenIssuer implements AuthTokenIssuer<BareUser, Map<String, Object>>`（故意返回 `Map<String, Object>` 而非 `String`，验证泛型 `<T>` 对任意宿主返回格式的包容性！）；
   - `BarePasswordAuthenticator implements PasswordAuthenticator<BareUser>`。
3. **保持 `multi-auth.web.enabled` 默认不配（即默认 `true`）**：**不写任何认证 Controller**，完全依赖 Starter 自动装配暴露的 `/auth/**` 端点。

---

### 任务 3：刻意制造“第三方冲突探测陷阱”做抗冲突实测

在 `multi-auth-bare-demo` 中主动放入以下宿主组件，实测 Starter 是否真正满足零冲突铁律：
1. **宿主裸 `@Bean RestClient` + `@Autowired RestClient` 注入点**：验证不会与 Starter 内部的 `MultiAuthHttpExecutor` 发生 `NoUniqueBeanDefinitionException`；
2. **宿主自己的全局 `@RestControllerAdvice` + 宿主业务 `OrderController`（故意抛业务异常返回宿主自定义错误结构 `{"bizErr": 9001}`）**：
   - 验证访问 `/order/boom` 时走的是**宿主自己的异常处理器**（未被 Starter 的 `MultiAuthExceptionHandler` 抢夺）；
   - 访问 `/auth/login` 密码错误时走的是 **Starter 限域异常处理器**。

---

## 三、验收命令与硬性通过标准

```powershell
# 1. 先确认 Starter 仓库自 Phase 3 定型后 0 行修改
Set-Location "g:\java\multi-auth-spring-boot-starter"; git status

# 2. 运行裸工程全部集成测试
Set-Location "g:\java\multi-auth-bare-demo"; & "C:\apache-maven-3.9.9\bin\mvn.cmd" -s D:/env/maven/settings.xml clean test
```

### 硬性通过清单
- [ ] `g:\java\multi-auth-spring-boot-starter` 源码 **0 行修改**；
- [ ] 裸工程零自写认证 Controller 直接跑通 `/auth/register`（账号密码注册）、`/auth/login`（账号密码登录）、`/auth/oauth/url`（生成微信授权地址）与回调模拟登录，成功返回 `Map<String, Object>` 形态的自定义 Token；
- [ ] 宿主裸 `@Autowired RestClient` 正常启动零冲突；
- [ ] 宿主 `/order/boom` 异常与 `/auth/**` 异常互不越界干扰。

---

## 四、关联 RTM 追踪项（验收后更新 [00-全局上下文与架构红线.md](00-全局上下文与架构红线.md)）

- 最终闭环完成项：`REQ-ARCH-02`、`REQ-ARCH-03`、`REQ-ARCH-07`、`REQ-VER-01`（至此 **v1.0 全部里程碑 100% 闭环**！）。
