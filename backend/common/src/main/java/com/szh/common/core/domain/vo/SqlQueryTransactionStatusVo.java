package com.szh.common.core.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * SQL 查询工具 JDBC 会话事务状态 VO。
 */
@Data
@Schema(description = "SQL 查询会话事务状态")
public class SqlQueryTransactionStatusVo {

    /** 是否存在未提交的写变更。 */
    @Schema(description = "是否存在未提交变更", example = "false")
    private Boolean pending;

    /** 当前用户是否持有活跃 JDBC 会话连接。 */
    @Schema(description = "会话是否活跃", example = "true")
    private Boolean sessionActive;

    /** 会话空闲剩余秒数（超时后将自动回滚并释放连接）。 */
    @Schema(description = "空闲剩余秒数", example = "1800")
    private Long idleSecondsRemaining;
}
