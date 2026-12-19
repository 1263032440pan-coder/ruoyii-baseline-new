package com.szh.common.core.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * SQL 查询执行请求 DTO。
 */
@Data
@Schema(description = "SQL 查询执行请求")
public class SqlQueryExecuteDto {

    /** 待执行的 SQL 语句（支持分号分隔多条）。 */
    @NotBlank(message = "SQL 不能为空")
    @Schema(description = "待执行的 SQL 语句", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "SELECT config_key, config_value FROM sys_config LIMIT 10")
    private String sql;

    /** SELECT 最大返回行数（可选，未传则用服务端 defaultMaxRows，上限 maxRowsCap）。 */
    @Schema(description = "SELECT 最大返回行数", example = "100")
    private Integer maxRows;
}
