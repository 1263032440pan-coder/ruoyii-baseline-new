# EOS 上传工具使用说明

## 存储规则

EOS 存储分为 bucket 和 object key 两层：

```text
bucket：项目维度，默认 eos.bucket=${project.name}
objectKey：目录维度，由 eos.profile-dir、businessDir、日期和文件名组成
```

最终路径格式：

```text
{eos.profile-dir}/{businessDir}/{yyyyMMdd}/{uuid}.{ext}
```

示例：

```text
bucket: demo
objectKey: local/avatar/20260518/ce92ebae9e2c4e239b39b764b9353a5d.png
url: https://demo.eos.ecso.jsxz-1.cmecloud.cn/local/avatar/20260518/ce92ebae9e2c4e239b39b764b9353a5d.png
```

注意：

- `project.name` 体现在 bucket 中。
- `eos.profile-dir` 是 object key 第一段目录。
- `businessDir` 是业务目录，例如 `avatar`、`product`、`contract/pdf`。
- `businessDir` 不要包含项目名，也不要包含 `eos.profile-dir`。

## 配置

公共 EOS 配置在 `admin/src/main/resources/application.yml`：

```yaml
eos:
  enabled: true
  default-business-dir: common
  endpoint: https://eos.ecso.jsxz-1.cmecloud.cn
  presigner-endpoint: https://eos.ecso.jsxz-1.cmecloud.cn
  region: jsxz1
  access-key: ***
  secret-key: ***
  bucket: ${project.name}
  auto-create-bucket: true
  public-read-bucket-policy: true
  path-style-access: true
  public-object-url-prefix: https://${eos.bucket}.eos.ecso.jsxz-1.cmecloud.cn
  upload-object-acl: none
  presigned-url-duration-seconds: 604800
  http-connection-timeout-seconds: 30
  http-socket-timeout-seconds: 120
```

每个环境单独配置 `eos.profile-dir`：

```yaml
eos:
  profile-dir: local
```

如果 dev/test 要共用目录：

```yaml
eos:
  profile-dir: shared
```

## 通过若依默认接口上传

推荐使用统一接口：

```http
POST /common/upload
Content-Type: multipart/form-data

file=@avatar.jpg
businessDir=avatar
```

当配置为 EOS 时：

```yaml
file-storage:
  type: eos
```

`/common/upload` 会自动走 EOS 上传。

若未传 `businessDir`，使用：

```yaml
eos:
  default-business-dir: common
```

## Base64 上传

Base64 上传同样使用若依通用文件上传 Controller，并根据 `file-storage.type` 选择实际存储系统：

```http
POST /common/upload/base64
Content-Type: application/json
```

请求体：

```json
{
  "base64": "data:image/png;base64,...",
  "fileName": "avatar.png",
  "contentType": "image/png",
  "businessDir": "avatar"
}
```

## 下载和删除

统一下载接口：

```text
GET /common/download?fileName={objectKey}
GET /common/download/resource?resource={objectKey}
```

当 `file-storage.type=eos` 时，`fileName` 或 `resource` 按 EOS object key 下载。

删除参数沿用若依：

```text
GET /common/download?fileName={objectKey}&delete=true
```

## 自动建桶和公网 URL

上传前工具会按 `eos.bucket` 检查 bucket：

- `eos.auto-create-bucket: true` 时，bucket 不存在会自动创建。
- `eos.public-read-bucket-policy: true` 时，会自动写入 bucket policy，允许公网 `GetObject`。
- `eos.public-object-url-prefix` 配置后，上传返回永久公网 URL。
- `eos.upload-object-acl: none` 表示不对单个对象设置 ACL，公开读权限交给 bucket policy 管理。

如果云账号策略禁止 API 建桶或禁止写 bucket policy，需要手动建桶并授权。

## 测试页面

启动后访问：

```text
http://localhost:8080/eos-upload-test.html
```

普通文件上传使用：

```text
POST /common/upload
```

因此可以通过 `file-storage.type` 测试 `ruoyi`、`eos` 或客户自定义存储。

Base64 上传使用：

```text
POST /common/upload/base64
```
