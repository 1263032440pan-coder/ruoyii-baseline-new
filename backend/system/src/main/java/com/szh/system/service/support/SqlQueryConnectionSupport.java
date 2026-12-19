package com.szh.system.service.support;

import com.szh.common.config.SqlQueryProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * SQL 查询 JDBC 连接辅助工具（会话超时、Statement 创建）。
 */
public final class SqlQueryConnectionSupport {

    private static final Logger log = LoggerFactory.getLogger(SqlQueryConnectionSupport.class);

    private SqlQueryConnectionSupport() {
    }

    /**
     * 创建用于 SQL 查询会话的连接（autoCommit=false）。
     *
     * @param dataSource         数据源
     * @param sqlQueryProperties 配置
     * @return 已配置会话的连接
     */
    public static Connection openSessionConnection(DataSource dataSource, SqlQueryProperties sqlQueryProperties)
            throws SQLException {
        Connection connection = dataSource.getConnection();
        try {
            applySessionQueryTimeout(connection, sqlQueryProperties);
            connection.setAutoCommit(false);
            return connection;
        } catch (SQLException ex) {
            closeQuietly(connection);
            throw ex;
        }
    }

    /**
     * 创建已配置超时的 Statement。
     */
    public static Statement createConfiguredStatement(Connection connection, SqlQueryProperties sqlQueryProperties)
            throws SQLException {
        Statement statement = connection.createStatement();
        statement.setQueryTimeout(sqlQueryProperties.getQueryTimeoutSeconds());
        return statement;
    }

    /**
     * MySQL uses JDBC Statement queryTimeout here. Vendor-specific session settings are intentionally avoided.
     */
    public static void applySessionQueryTimeout(Connection connection, SqlQueryProperties sqlQueryProperties)
            throws SQLException {
        // No-op for MySQL. Query timeout is set on each Statement.
    }

    /**
     * 静默关闭连接。
     */
    public static void closeQuietly(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (SQLException ex) {
            log.debug("[SQL查询] 关闭连接异常 reason={}", ex.getMessage());
        }
    }

    /**
     * 判断连接是否仍可用。
     */
    public static boolean isConnectionValid(Connection connection) {
        if (connection == null) {
            return false;
        }
        try {
            return !connection.isClosed() && connection.isValid(2);
        } catch (SQLException ex) {
            return false;
        }
    }
}
