package com.szh.common.core.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * SQL 查询工具数据源预览 VO。
 */
@Data
@Schema(description = "SQL 查询工具数据源预览")
public class SqlQueryPreviewVo {

    /** 当前 JDBC 驱动名称。 */
    @Schema(description = "JDBC 驱动名称", example = "H2 JDBC Driver")
    private String driverName;

    /** 数据源类型标签：MySQL / Other。 */
    @Schema(description = "数据源类型", example = "H2")
    private String datasourceType;

    /** 当前连接 schema。 */
    @Schema(description = "当前 schema", example = "project_manager")
    private String currentSchema;

    /** 可查询表数量。 */
    @Schema(description = "可查询表数量", example = "85")
    private Integer tableCount;

    /** JDBC URL（脱敏后）。 */
    @Schema(description = "JDBC URL（脱敏）")
    private String jdbcUrlMasked;

    /** SELECT 默认返回行数（页面初始值）。 */
    @Schema(description = "SELECT 默认返回行数", example = "100")
    private Integer defaultMaxRows;

    /** SELECT 单次请求最大返回行数上限。 */
    @Schema(description = "SELECT 最大返回行数上限", example = "1000")
    private Integer maxRowsCap;

    /** SQL 执行超时秒数。 */
    @Schema(description = "SQL 执行超时秒数", example = "7200")
    private Integer queryTimeoutSeconds;
}
