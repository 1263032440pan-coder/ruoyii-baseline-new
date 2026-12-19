package com.szh.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 数据库 SQL 查询工具配置项（Admin 专用）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "platform.sql-query")
public class SqlQueryProperties {

    /** 是否启用 SQL 查询功能。 */
    private boolean enabled = true;

    /** SELECT 默认返回行数（页面初始值）。 */
    private int defaultMaxRows = 100;

    /** SELECT 单次请求最大返回行数上限（防滥用）。 */
    private int maxRowsCap = 1000;

    /** SQL 执行超时秒数（默认 2 小时，适配长耗时 DDL/批处理）。 */
    private int queryTimeoutSeconds = 7200;

    /** 写权限授权有效期（分钟）。 */
    private int writeAuthTtlMinutes = 30;

    /** 写权限授权密码（仅后端配置，禁止写死在前端）。 */
    private String writePassword = "";

    /** 单次允许提交的最大 SQL 条数（分号分隔）。 */
    private int maxBatchStatements = 50;

    /** JDBC 会话空闲超时（分钟），超时自动回滚并释放连接。 */
    private int sessionIdleMinutes = 30;
}
