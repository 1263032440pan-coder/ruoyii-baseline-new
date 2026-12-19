package com.szh.common.core.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * SQL 查询结果列元数据 VO。
 */
@Data
@Schema(description = "SQL 查询结果列元数据")
public class SqlQueryResultColumnVo {

    /** 列名（别名优先）。 */
    @Schema(description = "列名", example = "config_key")
    private String name;

    /** JDBC 类型名称。 */
    @Schema(description = "JDBC 类型名称", example = "VARCHAR")
    private String typeName;

    /** 列注释（来自数据字典，表达式列可能为空）。 */
    @Schema(description = "列注释", example = "参数键名")
    private String comment;
}
