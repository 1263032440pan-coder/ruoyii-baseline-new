# 公司 Spring Boot 基础框架使用说明

这是公司后端项目基础框架。新项目拉取后，优先完成 `project.name`、数据库、Redis、EOS 等基础配置，再开始业务开发。

框架已约定：

- `project.name` 是项目唯一名称，只需要配置一次。
- Redis key 会自动使用 `${project.name}:` 作为隐式前缀。
- 日志目录会自动使用 `${project.name}` 作为下级目录。
- EOS 对象存储 bucket 默认使用 `${project.name}`。
- 启动时会检查关键配置，仍包含 `请填写` 时只打印提示并退出，不继续连接数据库或 Redis。
- 内部依赖通过公司 **Maven 私服** 下载；集中日志通过 **ELK** 接入。二者说明分开存放：
  - 私服：[docs/maven-nexus/README.md](docs/maven-nexus/README.md)
  - ELK：[docs/elk/README.md](docs/elk/README.md)

## 快速开始

0. **开发机配置 Maven 私服**（首次必做，与业务代码无关）

   连接 14楼会议室 WIFI，双击 [docs/maven-nexus/从EOS一键配置Maven私服.bat](docs/maven-nexus/从EOS一键配置Maven私服.bat)，成功后把 IDE / 命令行的 Maven User settings 指到 `D:/env/maven/settings.xml`。详见 [docs/maven-nexus/README.md](docs/maven-nexus/README.md)。

1. 修改 [application.yml](admin/src/main/resources/application.yml)：

```yaml
project:
  name: your_project_name
```

2. 修改当前环境配置，例如开发环境 [application-dev.yml](admin/src/main/resources/application-dev.yml)：

```yaml
db:
  master:
    name: your_db_name
    username: your_db_user
    password: your_db_password
    ip: 127.0.0.1
    port: 3306

rds:
  ip: 127.0.0.1
  port: 6379
  database: 0
  password:
```

3. 按需修改激活环境：

```yaml
spring:
  profiles:
    active: dev
```

4. 编译或启动：

```bash
mvn -pl admin -am -DskipTests compile
mvn -pl admin spring-boot:run
```

## 启动前配置校验

启动时会校验以下配置项：

```text
project.name
db.master.name
db.master.username
db.master.password
db.master.ip
db.master.port
rds.ip
rds.port
rds.database
rds.password
```

只要值中包含 `请填写`，应用会打印待修改配置并退出启动流程。例如：

```text
启动配置未完成，请先修改以下配置项
 - project.name = 请填写项目名称
 - db.master.name = 请填写开发环境数据库名
...
请在 application.yml 或当前激活环境的 application-*.yml 中填写真实项目、数据库和 Redis 配置后再启动。
```


## Maven 私服

公司内部制品（含日志 Starter）托管在 Nexus。开发机需单独配置，**不要与 ELK 步骤混在一起**。

| 项 | 说明 |
|---|---|
| 说明文档 | [docs/maven-nexus/README.md](docs/maven-nexus/README.md) |
| 一键脚本 | [docs/maven-nexus/从EOS一键配置Maven私服.bat](docs/maven-nexus/从EOS一键配置Maven私服.bat) |
| settings | `D:/env/maven/settings.xml`（不覆盖用户目录下原有 `.m2/settings.xml`） |
| 本地仓库 | `D:/env/maven/company-repository` |
| 私服地址 | `https://36.150.215.20:18081/repository/maven-public/` |

配置完成后，本框架 `admin` 模块中的 `logging-spring-boot-starter` 等私服依赖即可正常解析。

## 集中日志 ELK

与私服配置相互独立。框架已引入 `logging-spring-boot-starter`；`test`/`prod` 部署且 `project.name` 合法时，默认写入 `/data/logs/<env>/<project.name>/`。

说明与 Filebeat 一键脚本：[docs/elk/README.md](docs/elk/README.md)

- 应用名只用字母、数字、点、下划线、连字符，**不要用中文**
- 业务机执行 `docs/elk/从EOS安装Filebeat.sh`（每台一次）
- Docker 挂载 `/data/logs:/data/logs`
- Kibana：`https://36.150.215.20:15601/app/dashboards#/view/application-logs-dashboard`（需 14楼会议室 WIFI）

## project.name 约定

`project.name` 是本框架的核心隔离配置。新项目只需要改一次：

```yaml
project:
  name: your_project_name
```

它会被用于：

- `spring.application.name`
- `xzmobile.name`
- 本地上传目录：`D:/${project.name}/uploadPath`
- Redis key 前缀：`${project.name}:`
- Spring Cache key 前缀：`${project.name}:`
- EOS bucket：`${spring.application.name}`
- 日志目录：`${LOG_PATH}/${project.name}`

不要使用中文、空格或特殊符号作为项目名。建议使用小写字母、数字、中划线，例如：

```text
mall-service
crm-api
finance-admin
```

## 数据库配置

数据库连接配置在各环境文件中：

- 开发环境：[application-dev.yml](admin/src/main/resources/application-dev.yml)
- 测试环境：[application-test.yml](admin/src/main/resources/application-test.yml)
- 生产环境：[application-prod.yml](admin/src/main/resources/application-prod.yml)

需要修改：

```yaml
db:
  master:
    name: your_db_name
    username: your_db_user
    password: your_db_password
    ip: your_db_host
    port: 3306
```

主配置文件会统一拼接 JDBC：

```yaml
spring:
  datasource:
    hikari:
      master:
        jdbc-url: jdbc:mysql://${db.master.ip}:${db.master.port}/${db.master.name}?...
        username: ${db.master.username}
        password: ${db.master.password}
```

### 数据库脚本

新建数据库后，需要先执行初始化脚本。推荐手动执行以下脚本，顺序不要颠倒：

```text
1. sql/初始化sql/ry_20250522.sql
2. sql/quartz.sql
```

说明：

- `sql/初始化sql/ry_20250522.sql`：系统基础表、菜单、角色、字典、参数等初始化数据。
- `sql/quartz.sql`：定时任务框架使用的 `QRTZ_*` 表。
- `admin/src/main/resources/db/migration/V1.0.0__init.sql` 是 Flyway 初始化脚本，内容对应系统主表初始化；如果你选择使用 Flyway 初始化主表，也仍需确认 `sql/quartz.sql` 已执行。

默认账号与密码（初始化脚本执行后）：

- 登录账号：`admin` 或 `ry`
- 默认密码：`7k#mQx9!vLp2nRw8@Hj`
- 用户 Excel 导入 / 系统参数「账号初始密码」（`sys.user.initPassword`）：`7k#mQx9!vLp2nRw8@Hj`

示例：

```bash
mysql -h your_db_host -P 3306 -u your_db_user -p your_db_name < sql/初始化sql/ry_20250522.sql
mysql -h your_db_host -P 3306 -u your_db_user -p your_db_name < sql/quartz.sql
```

## 配置加密

框架内置了配置项加密功能，用于保护敏感配置数据（如用户默认密码、数据库密码等）在数据库中的安全存储。

### 技术方案

- **加密算法**：AES-256-GCM（认证加密，防篡改）
- **加密格式**：`{AES}IV:密文`（Base64 编码，自动识别）
- **存储方式**：数据库和缓存中存储密文，业务层自动解密

### 快速使用

1. **生成 AES 密钥**

```bash
cd common
mvn exec:java -Dexec.mainClass="com.xzmobile.common.utils.sign.AesKeyGenerator"
```

工具会输出一个 256 位的 AES 密钥。

2. **配置密钥**

编辑 `application.yml` 或通过环境变量：

```yaml
config:
  encryption-enabled: true
  aes-key: ${CONFIG_AES_KEY:}
```

生产环境建议使用环境变量：

```bash
export CONFIG_AES_KEY=your_generated_key
```

3. **加密数据库配置**

**方式一：数据库直接存密文（推荐）**

运行 SQL 生成器生成密钥和加密 SQL：

```bash
cd common
mvn exec:java -Dexec.mainClass="com.xzmobile.common.utils.sign.ConfigEncryptionSqlGenerator"
```

工具会输出：
- AES 密钥（配置到 application.yml）
- SQL 更新语句（执行到数据库）

执行生成的 SQL 更新数据库，启动应用即可自动解密。

参考：[docs/数据库配置直接加密方案.md](docs/数据库配置直接加密方案.md)

**方式二：通过接口迁移明文配置**

如果数据库中已有明文配置，可通过接口加密：

```http
POST /system/config/encryptConfigs
Authorization: Bearer {token}
```

或在 Knife4j 文档中找到「系统配置控制器」> `POST /system/config/encryptConfigs` 执行。

参考：[docs/快速加密数据库明文配置.md](docs/快速加密数据库明文配置.md)

### 加密白名单

默认加密的配置项（可在 `SysConfigServiceImpl` 中扩展）：

- `sys.user.initPassword`：用户默认密码

### 业务使用

```java
// 获取配置（自动解密）
String initPassword = configService.selectConfigByKey("sys.user.initPassword");

// 判断配置是否需要加密
boolean encrypted = configService.isEncryptedConfig("sys.user.initPassword");
```

### 相关文档

- **数据库直接加密**：[docs/数据库配置直接加密方案.md](docs/数据库配置直接加密方案.md)（推荐）
- **接口迁移加密**：[docs/快速加密数据库明文配置.md](docs/快速加密数据库明文配置.md)
- **详细使用指南**：[docs/配置加密使用指南.md](docs/配置加密使用指南.md)
- **实现总结**：[docs/配置加密功能实现总结.md](docs/配置加密功能实现总结.md)

## Redis 配置与隐式前缀

Redis 连接配置在各环境文件中：

```yaml
rds:
  ip: your_redis_host
  port: 6379
  database: 0
  password: your_redis_password
```

Redis key 前缀在 [application.yml](admin/src/main/resources/application.yml) 中统一配置：

```yaml
spring:
  data:
    redis:
      key-prefix: "${project.name}:"
  cache:
    redis:
      key-prefix: "${project.name}:"
      use-key-prefix: true
```

业务代码不需要手动拼前缀。比如代码里写：

```text
login_tokens:abc
```

Redis 中实际 key 会自动变成：

```text
your_project_name:login_tokens:abc
```

如果传入的 key 已经带了项目前缀，不会重复添加。

### Redis 前缀验证接口

启动后可访问：

```http
GET /demo/user/redis-prefix
```

返回中重点看：

```json
{
  "logicalKeyUsedByCode": "demo:redis-prefix:...",
  "expectedRedisKey": "your_project_name:demo:redis-prefix:...",
  "keysFoundByLogicalPattern": [
    "your_project_name:demo:redis-prefix:..."
  ]
}
```

代码使用的是不带项目前缀的逻辑 key，Redis 实际存储的是带 `${project.name}:` 的真实 key。

## 国产 Swagger / Knife4j 接口文档

项目已集成 Knife4j 4.5.0（基于 SpringDoc OpenAPI 3），作为国产 Swagger 增强文档界面使用。启动成功后控制台会打印访问地址。

### 访问入口

默认本地地址：

```text
http://localhost:8080/doc.html
```

OpenAPI 原始文档地址：

```text
http://localhost:8080/v3/api-docs
```

如果修改了端口或上下文路径，以实际配置为准：

```yaml
server:
  port: 8080
  servlet:
    context-path: /
```

例如 `context-path: /api` 时，Knife4j 地址为：

```text
http://localhost:8080/api/doc.html
```

### 接口分组

接口分组在 [SwaggerConfig.java](admin/src/main/java/com/xzmobile/web/core/config/SwaggerConfig.java) 中维护：

```text
business：业务接口，扫描 com.xzmobile.web.controller.business
ruoyi：若依内置接口，扫描 system / monitor / common / quartz / generator
```

新增业务 Controller 时，优先放在 `com.xzmobile.web.controller.business` 包下，这样会自动进入 `business` 分组。

### 开发环境调试 token

开发环境默认开启免密签发 JWT，方便在 Knife4j 页面直接调试需要登录的接口：

```yaml
swagger:
  dev-token:
    enabled: true
```

获取 token：

```http
GET /swagger/dev/issue-token?username=admin
```

返回值已包含 `Bearer ` 前缀。复制返回内容，在 Knife4j 右上角“Authorize”或“文档管理-全局参数”中填入：

```text
Authorization: Bearer xxxxxx
```

生产环境必须关闭：

```yaml
swagger:
  dev-token:
    enabled: false
```

### 鉴权与放行规则

以下文档资源已在 Spring Security 中放行，可以未登录访问：

```text
/doc.html
/webjars/**
/swagger-ui.html
/swagger-ui/**
/v3/api-docs/**
/swagger/dev/**（仅在 swagger.dev-token.enabled=true 时可用）
```

业务接口默认会在 OpenAPI 中追加 `Authorization` 请求头。调试接口前先填入 token，否则会返回未登录或无权限。

### 常用注解写法

Controller 使用 OpenAPI 3 注解，不再使用 Swagger 2 的 `@Api`、`@ApiOperation`：

```java
@Tag(name = "示例接口")
@RestController
@RequestMapping("/demo/user")
public class DemoController {

    @Operation(summary = "查询用户详情")
    @GetMapping("/{id}")
    public AjaxResult<UserVO> getUser(@Parameter(description = "用户ID") @PathVariable Long id) {
        return AjaxResult.success();
    }
}
```

DTO 字段建议补充 `@Schema`，Knife4j 会在请求参数和响应模型中展示说明与示例：

```java
@Schema(description = "用户名称", example = "admin")
private String userName;
```

GET 查询接口可以直接使用 POJO 入参。项目已配置：

```yaml
springdoc:
  default-flat-param-object: true
```

因此普通查询对象会按 query 参数展开，一般不需要额外添加 `@ParameterObject`。

### 返回模型说明

框架已对常用返回类型做了文档增强：

```text
AjaxResult<T>：展示 code / msg / data，并尽量推断 data 的真实结构
TableDataInfo：展示 total / rows 等分页返回结构
```

业务接口建议声明明确的泛型返回值，例如：

```java
public AjaxResult<UserVO> detail(Long id)
public AjaxResult<List<UserVO>> list(UserQuery query)
```

不要长期使用裸 `AjaxResult` 或 `Object` 返回值，否则 Knife4j 无法准确生成响应模型。

### 开关配置

通用配置在 [application.yml](admin/src/main/resources/application.yml)：

```yaml
springdoc:
  api-docs:
    path: /v3/api-docs
  swagger-ui:
    enabled: true
    path: /swagger-ui.html
    persist-authorization: true

knife4j:
  enable: true
  setting:
    language: zh_cn
    enable-swagger-models: true
```

各环境的 `swagger.dev-token.enabled` 单独控制开发辅助 token。测试和生产环境保持 `false`。

## EOS 对象存储

EOS 通用上传配置在 [application.yml](admin/src/main/resources/application.yml)：

```yaml
eos:
  enabled: true
  endpoint: https://eos.ecso.jsxz-1.cmecloud.cn
  presigner-endpoint: https://eos.ecso.jsxz-1.cmecloud.cn
  region: jsxz-1
  access-key: 请填写 EOS AccessKey
  secret-key: 请填写 EOS SecretKey
  bucket: ${spring.application.name}
  auto-create-bucket: true
  public-read-bucket-policy: true
  path-style-access: true
  public-object-url-prefix: https://${eos.bucket}.eos.ecso.jsxz-1.cmecloud.cn
  upload-object-acl: none
  presigned-url-duration-seconds: 604800
```

### Bucket 规则

默认：

```yaml
eos:
  bucket: ${spring.application.name}
```

而：

```yaml
spring:
  application:
    name: ${project.name}
```

所以新项目的 EOS bucket 默认就是 `project.name`。

例如：

```yaml
project:
  name: mall-service
```

则：

```text
bucket = mall-service
```

### 目录规则

对象 key 规则：

```text
{eos.profile-dir}/{businessDir}/{yyyyMMdd}/{uuid}.{ext}
```

示例：

```text
local/avatar/20260515/2f5a...jpg
prod/goods/main-image/20260515/8c1b...png
```

禁止把项目名放进对象 key。项目名只作为 bucket 使用，不允许出现：

```text
mall-service/prod/avatar/a.jpg
mall-service/dev/goods/a.png
```

也不要由业务代码手动传 `dev`、`test`、`prod`，第一段目录统一由 `eos.profile-dir` 配置决定。

### 上传接口

Multipart 上传使用若依通用接口，并根据 `file-storage.type` 选择实际存储系统：

```http
POST /common/upload
Content-Type: multipart/form-data

file=@avatar.jpg
businessDir=avatar
```

Base64 上传：

```http
POST /common/upload/base64
Content-Type: application/json
```

```json
{
  "base64": "data:image/png;base64,...",
  "fileName": "avatar.png",
  "contentType": "image/png",
  "businessDir": "avatar"
}
```

返回中的 `url` 是公网永久访问 URL，格式类似：

```text
https://mall-service.eos.ecso.jsxz-1.cmecloud.cn/local/avatar/20260515/{uuid}.jpg
```

### 测试页面

启动后访问：

```text
http://localhost:8080/eos-upload-test.html
```

页面支持：

- 普通文件上传
- Base64 上传
- TXT、JSON、SVG、PNG、PDF 示例
- 手动填写 `Authorization` token
- 开发环境获取调试 token

更完整说明见 [docs/eos-upload.md](docs/eos-upload.md)。

## 日志路径

日志配置文件是 [logback-spring.xml](admin/src/main/resources/logback-spring.xml)，通过 Spring 配置读取 `project.name`：

```xml
<springProperty scope="context" name="projectName" source="project.name" defaultValue="xzmobile"/>
<property name="log.path" value="${LOG_PATH:-/home/xzmobile/logs}/${projectName}"/>
```

默认日志路径：

```text
/home/xzmobile/logs/${project.name}/
```

如果启动时设置：

```bash
LOG_PATH=/data/logs
```

则日志路径为：

```text
/data/logs/${project.name}/
```

日志文件包括：

```text
sys-info.log
sys-error.log
sys-user.log
```

例如：

```yaml
project:
  name: mall-service
```

最终日志目录：

```text
/home/xzmobile/logs/mall-service/
```

## 新项目配置清单

拿到框架后，至少检查以下内容：

- 开发机已配置 Maven 私服（`docs/maven-nexus`），IDE/命令行使用 `D:/env/maven/settings.xml`
- 修改 `project.name`（勿用中文）
- 修改当前环境的数据库配置
- 修改当前环境的 Redis 配置
- 检查 `spring.profiles.active`
- 配置 EOS endpoint、region、access-key、secret-key
- 确认 EOS bucket 是否使用 `${spring.application.name}`
- 确认 `LOG_PATH` 是否需要按服务器目录调整
- 测试/生产接入 ELK 时按 `docs/elk` 完成 Filebeat 与验证
- 启动并确认没有 `请填写xxx` 提示
- 调用 `/demo/user/redis-prefix` 验证 Redis 隐式前缀
- 打开 `/doc.html` 验证 Knife4j 接口文档和调试 token
- 打开 `/eos-upload-test.html` 验证文件上传

## 常用命令

编译：

```bash
mvn -pl admin -am -DskipTests compile
```

启动：

```bash
mvn -pl admin spring-boot:run
```

指定环境启动：

```bash
mvn -pl admin spring-boot:run -Dspring-boot.run.profiles=dev
```
