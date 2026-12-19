# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目概述

基于若依（RuoYi）的企业级 Spring Boot 3 管理系统，使用多模块 Maven 架构。核心特性包括统一的 `project.name` 配置隔离、Redis 自动前缀、EOS 对象存储集成、公司 Maven 私服依赖。

**技术栈**: Java 17 · Spring Boot 3.2.0 · MyBatis 3.0.5 · MySQL 8 · Redis · Spring Security + JWT · Quartz · Knife4j (OpenAPI 3)

## 模块架构

```
xzmobile (根 POM)
├── admin       Web 服务入口，包含启动类、Controller、配置
├── framework   框架核心：Security、拦截器、数据源、日志
├── system      系统模块：用户、角色、菜单、部门等（domain + mapper + service）
├── common      通用工具：Redis 封装、工具类、核心领域对象、EOS 客户端
├── quartz      定时任务模块
└── generator   代码生成器
```

**依赖关系**: `admin` → `framework` + `system` + `quartz` + `generator` → `common`

## 常用命令

### 编译与启动

```bash
# 编译 admin 模块及其依赖
mvn -pl admin -am -DskipTests compile

# 启动应用（默认 dev 环境）
mvn -pl admin spring-boot:run

# 指定环境启动
mvn -pl admin spring-boot:run -Dspring-boot.run.profiles=test

# 打包（会在 admin/target/ 生成可执行 JAR）
mvn -pl admin -am clean package -DskipTests
```

### 测试

```bash
# 运行单个模块的测试
mvn -pl system test

# 运行单个测试类
mvn -pl admin -Dtest=DemoControllerTest test

# 运行单个测试方法
mvn -pl admin -Dtest=DemoControllerTest#testRedisPrefixDemo test
```

### 数据库

```bash
# 初始化数据库（首次）
mysql -h <host> -P <port> -u <user> -p <database> < sql/初始化sql/ry_20250522.sql
mysql -h <host> -P <port> -u <user> -p <database> < sql/quartz.sql

# Flyway 迁移脚本位置
# admin/src/main/resources/db/migration/
```

### 代码生成

应用启动后访问：`http://localhost:8080/{project.name}/tool/gen`

## 核心配置约定

### project.name 隔离

新项目必须修改 `admin/src/main/resources/application.yml`：

```yaml
project:
  name: your_project_name  # 仅用小写字母、数字、连字符
```

此配置会自动影响：
- `spring.application.name`
- Redis key 前缀：`${project.name}:`
- EOS bucket：`${project.name}`
- 日志目录：`/home/xzmobile/logs/${project.name}/`
- 本地上传路径：`D:/${project.name}/uploadPath`

### 环境配置

各环境数据库和 Redis 配置位于：
- `admin/src/main/resources/application-dev.yml`
- `admin/src/main/resources/application-test.yml`
- `admin/src/main/resources/application-prod.yml`

启动前会校验关键配置，值包含 `请填写` 时会拒绝启动并打印提示。

## 包结构约定

### Controller 分组（admin 模块）

```
com.xzmobile.web.controller
├── business/     新业务接口优先放这里（自动归入 Swagger "business" 分组）
├── system/       系统管理接口（用户、角色、菜单、部门、字典）
├── monitor/      监控接口（日志、缓存、在线用户、服务器信息、SQL 查询工具）
└── common/       通用接口（文件上传、验证码）
```

### System 模块标准结构

```
com.xzmobile.system
├── domain/       实体类（对应数据库表）
├── mapper/       MyBatis Mapper 接口
├── service/      业务逻辑（接口 + impl）
└── dto/          数据传输对象（请求/响应 VO 建议放 admin 模块）
```

### Common 模块关键包

```
com.xzmobile.common
├── annotation/   自定义注解（@Log、@DataScope、@RateLimiter 等）
├── config/       通用配置（Redis、Jackson、线程池）
├── constant/     常量（CacheConstants、UserConstants）
├── core/
│   ├── controller/   BaseController（分页、响应封装）
│   ├── domain/       AjaxResult、TableDataInfo、BaseEntity
│   ├── redis/        RedisCache 封装（已自动添加 project.name 前缀）
│   └── page/         分页工具
├── enums/        枚举（BusinessStatus、DataSourceType）
├── eos/          EOS 对象存储客户端
├── exception/    自定义异常
├── filter/       通用过滤器
└── utils/        工具类（StringUtils、DateUtils、HttpUtils 等）
```

## 开发规范

### 新增业务接口

1. **Controller** 放在 `admin/src/main/java/com/xzmobile/web/controller/business/`
2. **Domain / Mapper / Service** 优先放在 `system` 模块；复杂业务可考虑独立模块
3. 使用 OpenAPI 3 注解：
   ```java
   @Tag(name = "用户管理")
   @RestController
   @RequestMapping("/business/user")
   public class UserController extends BaseController {
   
       @Operation(summary = "查询用户列表")
       @GetMapping("/list")
       public TableDataInfo list(UserQuery query) {
           startPage();
           List<UserVO> list = userService.selectUserList(query);
           return getDataTable(list);
       }
   }
   ```

### Redis 使用

框架已封装 `RedisCache`（自动添加 `${project.name}:` 前缀），注入即用：

```java
@Autowired
private RedisCache redisCache;

// 代码使用逻辑 key（不带项目前缀）
redisCache.setCacheObject("user:token:abc", token, 30, TimeUnit.MINUTES);

// Redis 实际 key 自动变为：your_project_name:user:token:abc
```

**重要**: 不要手动拼接项目前缀，框架会自动处理。

### 分页查询

继承 `BaseController` 后调用 `startPage()` 自动启用 PageHelper：

```java
public TableDataInfo list(UserQuery query) {
    startPage();  // 自动从 request 获取 pageNum/pageSize
    List<UserVO> list = userService.selectUserList(query);
    return getDataTable(list);  // 封装为 {total, rows} 结构
}
```

### 权限控制

使用 `@PreAuthorize` 注解：

```java
@PreAuthorize("@ss.hasPermi('system:user:list')")
@GetMapping("/list")
public TableDataInfo list(UserQuery query) {
    // ...
}
```

权限字符串需在系统菜单管理中配置。

### 日志记录

使用 `@Log` 注解（已集成到公司 ELK）：

```java
@Log(title = "用户管理", businessType = BusinessType.INSERT)
@PostMapping
public AjaxResult add(@Validated @RequestBody User user) {
    return toAjax(userService.insertUser(user));
}
```

## 接口文档与调试

**Knife4j 访问地址**: `http://localhost:8080/{project.name}/doc.html`

**开发环境调试 token**（需 `swagger.dev-token.enabled=true`）:
```bash
curl http://localhost:8080/{project.name}/swagger/dev/issue-token?username=admin
```

返回值已包含 `Bearer ` 前缀，直接复制到 Knife4j 右上角"文档管理-全局参数设置"的 `Authorization` 中。

**生产环境务必关闭**: `swagger.dev-token.enabled: false`

## 文件上传

### Multipart 上传

```http
POST /{project.name}/common/upload
Content-Type: multipart/form-data

file=@avatar.jpg
businessDir=avatar
```

### Base64 上传

```http
POST /{project.name}/common/upload/base64
Content-Type: application/json

{
  "base64": "data:image/png;base64,...",
  "fileName": "avatar.png",
  "contentType": "image/png",
  "businessDir": "avatar"
}
```

返回 `url` 为公网永久访问地址。存储位置由 `file-storage.type` 决定（`ruoyi` 或 `eos`）。

**测试页面**: `http://localhost:8080/{project.name}/eos-upload-test.html`

## 数据库默认账号

初始化脚本执行后的默认账号（见 `sql/初始化sql/ry_20250522.sql`）:

- 登录账号: `admin` 或 `ry`
- 默认密码: `7k#mQx9!vLp2nRw8@Hj`

## Maven 私服（首次必做）

公司内部依赖（如 `logging-spring-boot-starter`）托管在 Nexus 私服。开发机配置步骤：

1. 连接 14楼会议室 WIFI
2. 执行 `docs/maven-nexus/从EOS一键配置Maven私服.bat`
3. 配置 IDE/命令行的 Maven User settings 为 `D:/env/maven/settings.xml`

详见 [docs/maven-nexus/README.md](docs/maven-nexus/README.md)

## ELK 日志（生产环境）

测试/生产环境部署时，日志默认写入 `/data/logs/<env>/<project.name>/`，需配置 Filebeat 采集。

- 应用名只用字母、数字、点、下划线、连字符（不要用中文）
- 业务机执行 `docs/elk/从EOS安装Filebeat.sh`（每台一次）
- Docker 部署挂载 `/data/logs:/data/logs`
- Kibana 查询: `https://36.150.215.20:15601/app/dashboards#/view/application-logs-dashboard`

详见 [docs/elk/README.md](docs/elk/README.md)

## 重要接口

| 路径 | 说明 |
|------|------|
| `/demo/user/redis-prefix` | 验证 Redis 前缀是否正确 |
| `/monitor/server` | 服务器监控信息 |
| `/monitor/cache` | 缓存监控 |
| `/monitor/online` | 在线用户列表 |
| `/common/upload` | 文件上传 |
| `/captchaImage` | 验证码 |

## 注意事项

1. **启动失败**: 检查配置中是否还有 `请填写xxx`；检查数据库/Redis 连接
2. **Maven 依赖下载失败**: 确认私服配置正确，或检查网络连接
3. **Redis key 重复**: 多项目共享 Redis 时确保 `project.name` 唯一
4. **EOS 上传 403**: 检查 `eos.access-key` 和 `eos.secret-key` 配置
5. **Swagger 无法调试**: 先获取开发 token 并填入全局参数
6. **分页不生效**: 确认 Controller 继承 `BaseController` 且调用了 `startPage()`

## 相关文档

- [README.md](README.md) - 完整使用说明与配置清单
- [docs/maven-nexus/README.md](docs/maven-nexus/README.md) - Maven 私服配置
- [docs/elk/README.md](docs/elk/README.md) - ELK 日志接入
- [docs/eos-upload.md](docs/eos-upload.md) - EOS 对象存储详细说明
