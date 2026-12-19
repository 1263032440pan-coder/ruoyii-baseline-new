package com.szh.system.service;

import com.szh.common.core.domain.dto.SqlQueryExecuteDto;
import com.szh.common.core.domain.dto.SqlQueryWriteAuthDto;
import com.szh.common.core.domain.vo.SqlQueryColumnVo;
import com.szh.common.core.domain.vo.SqlQueryPreviewVo;
import com.szh.common.core.domain.vo.SqlQueryResultVo;
import com.szh.common.core.domain.vo.SqlQueryTableDesignVo;
import com.szh.common.core.domain.vo.SqlQueryTableDdlVo;
import com.szh.common.core.domain.vo.SqlQueryTableVo;
import com.szh.common.core.domain.vo.SqlQueryTransactionStatusVo;
import com.szh.common.core.domain.vo.SqlQueryWriteAuthVo;

import java.util.List;

/**
 * 数据库 SQL 查询 Service 接口（Admin 专用）。
 */
public interface ISqlQueryService {

    /**
     * 查询当前数据源预览信息。
     *
     * @return 预览 VO
     */
    SqlQueryPreviewVo preview();

    /**
     * 查询全部业务表清单。
     *
     * @return 表清单
     */
    List<SqlQueryTableVo> listTables();

    /**
     * 查询指定表的列信息。
     *
     * @param tableName 表名
     * @return 列清单
     */
    List<SqlQueryColumnVo> listColumns(String tableName);

    /**
     * 查询指定表结构设计信息（列编辑用）。
     *
     * @param tableName 表名
     * @return 表结构设计
     */
    SqlQueryTableDesignVo getTableDesign(String tableName);

    /**
     * 导出指定表的 DDL 脚本。
     *
     * @param tableName 表名
     * @return DDL 文本
     */
    SqlQueryTableDdlVo exportTableDdl(String tableName);

    /**
     * 写权限密码授权。
     *
     * @param request  密码请求
     * @param username 当前用户名
     * @return 授权状态
     */
    SqlQueryWriteAuthVo authorizeWrite(SqlQueryWriteAuthDto request, String username);

    /**
     * 查询当前用户写权限授权状态。
     *
     * @param username 当前用户名
     * @return 授权状态
     */
    SqlQueryWriteAuthVo getWriteAuthStatus(String username);

    /**
     * 执行 SQL 语句。
     *
     * @param request  执行请求
     * @param username 当前用户名
     * @return 执行结果
     */
    SqlQueryResultVo execute(SqlQueryExecuteDto request, String username);

    /**
     * 查询当前用户 JDBC 会话事务状态。
     *
     * @param username 当前用户名
     * @return 事务状态
     */
    SqlQueryTransactionStatusVo getTransactionStatus(String username);

    /**
     * 提交当前用户 JDBC 会话事务。
     *
     * @param username 当前用户名
     * @return 执行结果
     */
    SqlQueryResultVo commit(String username);

    /**
     * 回滚当前用户 JDBC 会话事务。
     *
     * @param username 当前用户名
     * @return 执行结果
     */
    SqlQueryResultVo rollback(String username);
}
