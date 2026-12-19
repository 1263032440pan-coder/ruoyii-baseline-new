# 项目接入 ELK

前置：开发机已配好 [Maven 私服](../maven-nexus/README.md)；看 Kibana 需连 **14楼会议室 WIFI**。

| 用途 | 地址 |
|---|---|
| Kibana | `https://36.150.215.20:15601/app/dashboards#/view/application-logs-dashboard` |
| Filebeat 上报 | `36.150.215.20:15044/TCP` |

## 1. 引入依赖

启动模块（本框架为 `admin`）加入：

```xml
<dependency>
    <groupId>com.xzmobile.platform</groupId>
    <artifactId>logging-spring-boot-starter</artifactId>
</dependency>
```

本框架父 POM 已做版本管理，一般不必写 `<version>`。新项目若无 dependencyManagement，需自行指定版本（当前见根 `pom.xml` 的 `logging-starter.version`）。

## 2. 最简配置

同时满足下面两项时，**不必**再写 `company.logging`：

1. 已配置 `project.name`（会落到 `spring.application.name`）
2. 部署使用 `test` 或 `prod` Spring Profile

```yaml
project:
  name: order-service   # 只用字母数字._-，勿用中文
```

日志目录：`/data/logs/<test|prod>/<服务名>/`  
本地 `dev` 等非 `test`/`prod` Profile 不接入 ELK。

## 3. 可选配置

没有特殊需求不要整段复制：

```yaml
company:
  logging:
    # test/prod 才进入 ELK。一般跟随活动 Profile，
    # 也可在服务器设 DEPLOYMENT_ENVIRONMENT
    environment: prod
    root: /data/logs
    service-version: 1.0.0
    # 中文展示名（Kibana 等）；project.name 仍须英文标识
    service-display-name: "【自研案例平台】"
    rolling:
      max-file-size: 100MB
      max-history: 7
      total-size-cap: 2GB
    heartbeat:
      enabled: true
      interval: 60s
```

## 4. 业务机装 Filebeat（每台一次）

```bash
scp docs/elk/从EOS安装Filebeat.sh root@<服务器IP>:/root/
sudo bash /root/从EOS安装Filebeat.sh
```

脚本从 EOS 下载安装包；成功看到 `result=success`。已有 `company-filebeat.service` 可跳过。

Docker 需挂载：`-v /data/logs:/data/logs`

## 5. 验证

```bash
sudo bash /data/filebeat/ops/verify-filebeat.sh
ls /data/logs/prod/<服务名>/
```

Kibana KQL 示例：`service.name : "order-service" and deployment.environment : "prod"`
