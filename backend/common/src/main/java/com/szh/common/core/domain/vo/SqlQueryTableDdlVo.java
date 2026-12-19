package com.szh.common.core.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * SQL 查询工具单表 DDL 导出 VO。
 */
@Data
@Schema(description = "SQL 查询工具单表 DDL 导出结果")
public class SqlQueryTableDdlVo {

    /** 表名。 */
    @Schema(description = "表名", example = "sys_config")
    private String tableName;

    /** 表 DDL 脚本（MySQL CREATE TABLE + 注释 + 索引）。 */
    @Schema(description = "表 DDL 脚本", example = "CREATE TABLE sys_config (...);")
    private String ddlScript;
}
