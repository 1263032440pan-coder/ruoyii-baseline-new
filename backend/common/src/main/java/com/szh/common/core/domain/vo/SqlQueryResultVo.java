package com.szh.common.core.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * SQL 查询执行结果 VO。
 */
@Data
@Schema(description = "SQL 查询执行结果")
public class SqlQueryResultVo {

    /** SQL 执行类型：QUERY / DML / DDL。 */
    @Schema(description = "SQL 执行类型", example = "QUERY")
    private String sqlType;

    /** 结果列定义（仅 QUERY 有值）。 */
    @Schema(description = "结果列定义")
    private List<SqlQueryResultColumnVo> columns = new ArrayList<>();

    /** 结果行数据（仅 QUERY 有值，每行 key 为列名）。 */
    @Schema(description = "结果行数据")
    private List<Map<String, Object>> rows = new ArrayList<>();

    /** 实际返回行数（QUERY）或影响行数（DML）。 */
    @Schema(description = "返回/影响行数", example = "10")
    private Integer rowCount;

    /** 执行耗时（毫秒）。 */
    @Schema(description = "执行耗时毫秒", example = "35")
    private Long executionMs;

    /** 是否因 maxRows 截断。 */
    @Schema(description = "是否截断", example = "false")
    private Boolean truncated;

    /** 执行结果说明（DML/DDL 成功信息）。 */
    @Schema(description = "执行结果说明", example = "影响 1 行")
    private String message;

    /** 是否为批量执行（多条 SQL）。 */
    @Schema(description = "是否批量执行", example = "false")
    private Boolean batchMode;

    /** 批量执行语句总数。 */
    @Schema(description = "批量语句总数", example = "3")
    private Integer statementCount;

    /** 批量执行成功条数。 */
    @Schema(description = "批量成功条数", example = "3")
    private Integer successCount;

    /** 批量执行各条语句明细。 */
    @Schema(description = "批量执行明细")
    private List<SqlQueryStatementResultVo> statementResults = new ArrayList<>();

    /** 当前会话是否存在未提交变更（autoCommit=false 模式）。 */
    @Schema(description = "是否存在未提交变更", example = "false")
    private Boolean transactionPending;
}
