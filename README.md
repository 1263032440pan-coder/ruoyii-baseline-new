# RuoYi Baseline (Multi-Auth 4-Channel Integration)

本项目整合了改造后的 RuoYi 基线后端与 Vue 3 前端，支持 **4 类登录渠道** 及 **已登录账号多渠道绑定管理**：

- `password`：账号密码登录（保留原生 `/login` + 统一 `/auth/password/login`）
- `wechat-mp`：微信公众号 OAuth2 登录
- `sms`：短信验证码登录（`cmcc-mas` / `aliyun` / `http` / `mock`）
- `email`：邮箱验证码登录（基于 `spring-boot-starter-mail`）
- 个人中心「登录方式绑定」：支持查询 / 绑定 / 解绑（含最后 1 种方式防锁死保护）

## 目录结构

- `backend/`：Spring Boot 3 后端（Maven 多模块，依赖 `multi-auth-spring-boot-starter`）
- `frontend/`：Vue 3 + Vite + Element Plus 前端

## 安全与配置说明

所有敏感配置（数据库密码、Redis 密码、EOS 密钥、SMTP 授权码、微信 AppSecret、短信平台密钥等）均已脱敏为环境变量占位符。本地联调请自行创建未跟踪的 `backend/admin/src/main/resources/application-local.yml` 或通过环境变量注入。
