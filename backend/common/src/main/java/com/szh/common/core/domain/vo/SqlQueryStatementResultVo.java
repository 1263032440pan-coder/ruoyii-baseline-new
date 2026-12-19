package com.szh.common.core.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 批量 SQL 执行时单条语句的结果 VO。
 */
@Data
@Schema(description = "单条 SQL 执行结果")
public class SqlQueryStatementResultVo {

    /** 语句序号（从 1 开始）。 */
    @Schema(description = "语句序号", example = "1")
    private Integer statementIndex;

    /** SQL 摘要（用于前端展示）。 */
    @Schema(description = "SQL 摘要", example = "ALTER TABLE t_m_pm_arch_checklist_section ADD module_step NUMBER(1)")
    private String sqlPreview;

    /** SQL 执行类型：QUERY / DML / DDL。 */
    @Schema(description = "SQL 执行类型", example = "DDL")
    private String sqlType;

    /** 是否执行成功。 */
    @Schema(description = "是否成功", example = "true")
    private Boolean success;

    /** 失败原因（仅 success=false 时有值）。 */
    @Schema(description = "失败原因")
    private String errorMessage;

    /** 返回/影响行数。 */
    @Schema(description = "返回/影响行数", example = "0")
    private Integer rowCount;

    /** 单条语句耗时（毫秒）。 */
    @Schema(description = "单条耗时毫秒", example = "12")
    private Long executionMs;

    /** 执行结果说明（DML/DDL 成功信息）。 */
    @Schema(description = "执行结果说明", example = "DDL 执行成功")
    private String message;

    /** 是否因 maxRows 截断（仅 QUERY）。 */
    @Schema(description = "是否截断", example = "false")
    private Boolean truncated;

    /** 结果列定义（仅 QUERY 有值）。 */
    @Schema(description = "结果列定义")
    private List<SqlQueryResultColumnVo> columns = new ArrayList<>();

    /** 结果行数据（仅 QUERY 有值）。 */
    @Schema(description = "结果行数据")
    private List<Map<String, Object>> rows = new ArrayList<>();
}
