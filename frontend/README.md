# RuoYi-Vue3-Clean-Version

基于 **Vue 3**、**Vite**、**Element Plus**、**Pinia** 的中后台管理前端，采用前后端分离架构，适合作为企业内部系统或二次开发的基础工程。

## 技术栈

| 类别     | 技术 |
| -------- | ---- |
| 框架     | [Vue 3](https://cn.vuejs.org/) |
| 构建     | [Vite](https://cn.vitejs.dev/) |
| UI       | [Element Plus](https://element-plus.org/zh-CN/) |
| 路由     | Vue Router 4 |
| 状态     | Pinia |
| HTTP     | Axios（统一封装见 `src/utils/request.js`） |

## 快速开始

```bash
# 克隆本仓库后进入项目根目录
cd RuoYi-Vue3-Clean-Version

# 安装依赖（任选其一）
npm install
# 或
yarn --registry=https://registry.npmmirror.com

# 本地开发（默认端口见 vite.config.js，一般为 80）
npm run dev
# 或
yarn dev
```

构建与预览：

```bash
npm run build:stage    # 测试/预发环境
npm run build:prod     # 生产环境
npm run preview        # 本地预览构建结果
```

本地访问地址以终端输出为准（配置为 80 端口时一般为 `http://localhost`）。

**说明：** 本仓库为前端项目，需配合兼容的后端接口使用；接口根地址、代理等请在 `.env.development`、`.env.production` 等环境文件中配置，勿在业务代码中硬编码域名。

## 功能概览

1. 用户管理：系统用户与基础配置  
2. 部门管理：组织机构树与数据权限相关展示  
3. 岗位管理：用户职务配置  
4. 菜单管理：菜单、操作权限与按钮标识  
5. 角色管理：菜单权限与数据范围  
6. 字典管理：常用固定数据维护  
7. 参数管理：动态参数配置  
8. 通知公告：公告发布与维护  
9. 操作日志：正常与异常操作记录  
10. 登录日志：登录行为与异常查询  
11. 在线用户：活跃用户状态  
12. 定时任务：任务调度与执行日志  
13. 代码生成：前后端代码生成与下载  
14. 系统接口：API 文档  
15. 服务监控：CPU、内存、磁盘等  
16. 缓存监控：缓存信息与命令统计  
17. 表单构建器：拖拽生成表单相关代码  
18. 数据源监控：连接池与 SQL 分析辅助  

具体菜单与权限以实际路由、后端返回为准。

## 开发与协作规范

团队约定见仓库根目录 **[前端开发规范.md](./前端开发规范.md)**，开发前建议通读。以下为与本项目最相关的摘要：

### 目录与分层

- `src/api/`：按业务模块拆分接口封装，与后端模块对应；统一走 `request`，勿各处新建 Axios 实例。  
- `src/views/`：页面与路由对应；单文件过长时再拆同目录子组件。  
- `src/components/`：两处以上复用再提升为全局组件。  
- `src/router/`：路由集中维护，动态路由与权限逻辑固定在一处。  
- `src/utils/`：工具、请求封装、常量等。

### 编码习惯（节选）

- 变量/函数/JS 文件：**小驼峰**；Vue 单文件组件：**PascalCase**；常量：**全大写下划线**。  
- `api` 层函数名建议：`listXxx`、`getXxx`、`addXxx`、`updateXxx`、`delXxx`。  
- 列表页统一约定查询、分页、loading 等命名（如 `queryParams`、`loading`、`total`）。  
- 样式以组件 **scoped** 为主；全局样式经 `assets/styles` 等统一入口引入。  
- 表单校验、身份证/手机号规则、表格脱敏与长文本省略等要求见规范正文 **第四、八节**。

### 环境与安全

- 接口地址、上传地址等放在 `.env.*`，通过 Vite 的 `import.meta.env` 读取。  
- 勿将密钥、数据库账号等机密写入前端仓库或环境文件（前端构建会暴露非机密配置）。

### Git 与分支

- 提交信息推荐：`类型: 简短中文描述`，例如 `feat: 用户管理增加重置密码`（类型见规范中的 `feat` / `fix` / `docs` 等表）。  
- 分支：`main` 为稳定线；功能用 `feature/xxx`，修复用 `fix/xxx`，紧急修复可用 `hotfix/xxx`。  
- 合并尽量走 Merge Request，并做一次 Code Review（规范末尾附有最小检查单）。

更细的 **无障碍、表格展示、Code Review 清单** 等以 **[前端开发规范.md](./前端开发规范.md)** 为准。

## 开源协议

本项目代码以 **MIT** 协议开源，详见根目录 `LICENSE`。
