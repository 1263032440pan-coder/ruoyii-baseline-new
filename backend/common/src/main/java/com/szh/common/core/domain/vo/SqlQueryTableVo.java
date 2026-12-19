package com.szh.common.core.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * SQL 查询工具表信息 VO。
 */
@Data
@Schema(description = "SQL 查询工具表信息")
public class SqlQueryTableVo {

    /** 表名。 */
    @Schema(description = "表名", example = "sys_config")
    private String tableName;

    /** 表注释。 */
    @Schema(description = "表注释", example = "参数配置表")
    private String tableComment;
}
