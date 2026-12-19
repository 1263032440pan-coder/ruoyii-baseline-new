package com.szh.common.constant;

/**
 * 数据库 SQL 查询工具常量。
 */
public final class SqlQueryConstants {

    private SqlQueryConstants() {
    }

    /** Redis 写权限授权 key 前缀，完整 key = 前缀 + username。 */
    public static final String WRITE_AUTH_KEY_PREFIX = "sql_query:write:";

    /** SQL 执行类型：查询。 */
    public static final String SQL_TYPE_QUERY = "QUERY";

    /** SQL 执行类型：DML（INSERT/UPDATE/DELETE）。 */
    public static final String SQL_TYPE_DML = "DML";

    /** SQL 执行类型：DDL（CREATE/ALTER/DROP 等）。 */
    public static final String SQL_TYPE_DDL = "DDL";

    /** SQL 执行类型：批量（多条语句）。 */
    public static final String SQL_TYPE_BATCH = "BATCH";

    /** SQL 执行类型：事务控制（COMMIT / ROLLBACK）。 */
    public static final String SQL_TYPE_TXN = "TXN";

    /** 写权限 Redis 缓存值：已授权标记。 */
    public static final String WRITE_AUTH_VALUE = "1";

    /** SQL 摘要日志最大长度。 */
    public static final int SQL_LOG_MAX_LENGTH = 500;

    /** 拒绝原因：功能未启用。 */
    public static final String MSG_DISABLED = "SQL 查询功能未启用";

    /** 拒绝原因：SQL 为空。 */
    public static final String MSG_SQL_EMPTY = "SQL 不能为空";

    /** 拒绝原因：批量语句超限。 */
    public static final String MSG_BATCH_TOO_MANY = "单次最多执行 %d 条 SQL 语句";

    /** SQL 摘要展示最大长度。 */
    public static final int SQL_PREVIEW_MAX_LENGTH = 200;

    /** 拒绝原因：禁止 MERGE。 */
    public static final String MSG_MERGE_FORBIDDEN = "禁止执行 MERGE INTO 语句";

    /** 拒绝原因：写操作未授权。 */
    public static final String MSG_WRITE_UNAUTHORIZED = "写操作需先通过右上角「写权限授权」输入密码";

    /** 拒绝原因：密码错误。 */
    public static final String MSG_WRITE_PASSWORD_WRONG = "写权限密码错误";

    /** 拒绝原因：写密码未配置。 */
    public static final String MSG_WRITE_PASSWORD_NOT_CONFIGURED = "写权限密码未配置，请联系管理员";

    /** 提交成功说明。 */
    public static final String MSG_COMMIT_SUCCESS = "事务已提交";

    /** 回滚成功说明。 */
    public static final String MSG_ROLLBACK_SUCCESS = "事务已回滚";

    /** DDL 隐式提交提示后缀。 */
    public static final String MSG_DDL_IMPLICIT_COMMIT = "（DDL 可能导致隐式提交）";

    /** 拒绝原因：表不存在。 */
    public static final String MSG_TABLE_NOT_FOUND = "表不存在：%s";
}
