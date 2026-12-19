# Maven 私服（开发机）

连接 **14楼会议室 WIFI** 后，双击本目录：

```text
从EOS一键配置Maven私服.bat
```

脚本从 EOS 下载配置并安装，成功看到 `result=success`。

然后：

1. 新开终端
2. IDE → Maven → User settings file → `D:/env/maven/settings.xml`
3. 或命令行：`mvn -s D:/env/maven/settings.xml ...`

| 项 | 值 |
|---|---|
| 私服 | `https://36.150.215.20:18081/repository/maven-public/` |
| settings | `D:/env/maven/settings.xml`（不改 `%USERPROFILE%\.m2`） |
| 本地仓库 | `D:/env/maven/company-repository` |

常见问题：超时 → 检查 WIFI；`PKIX` / `401` → 重新跑 BAT。
