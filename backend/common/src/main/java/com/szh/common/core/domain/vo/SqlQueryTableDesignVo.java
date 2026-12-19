package com.szh.common.core.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * SQL 查询工具表结构设计 VO（列信息编辑）。
 */
@Data
@Schema(description = "SQL 查询工具表结构设计")
public class SqlQueryTableDesignVo {

    /** 表名。 */
    @Schema(description = "表名", example = "sys_config")
    private String tableName;

    /** 主键约束名（无则 null）。 */
    @Schema(description = "主键约束名", example = "pk_sys_config")
    private String primaryKeyConstraintName;

    /** 主键列名列表（按约束顺序）。 */
    @Schema(description = "主键列名列表")
    private List<String> primaryKeyColumns = new ArrayList<>();

    /** 列清单。 */
    @Schema(description = "列清单")
    private List<SqlQueryColumnVo> columns = new ArrayList<>();
}
