package com.szh.system.service.support;

import com.szh.common.config.SqlQueryProperties;
import com.szh.common.core.domain.vo.SqlQueryTransactionStatusVo;
import com.szh.common.exception.ServiceException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SQL 查询 JDBC 会话管理器（按用户维护单连接、manual commit 模式）。
 */
@Component
public class SqlQuerySessionManager {

    private static final Logger log = LoggerFactory.getLogger(SqlQuerySessionManager.class);

    @Autowired
    private DataSource dataSource;

    @Autowired
    private SqlQueryProperties sqlQueryProperties;

    /** 用户 -> 会话。 */
    private final Map<String, SqlQuerySession> sessions = new ConcurrentHashMap<>();

    /**
     * 获取或创建用户 JDBC 会话连接。
     *
     * @param username 用户名
     * @return 可用连接
     */
    public Connection borrowConnection(String username) throws SQLException {
        evictExpiredSessions();
        SqlQuerySession session = sessions.computeIfAbsent(username, key -> new SqlQuerySession());
        synchronized (session.lock) {
            if (!SqlQueryConnectionSupport.isConnectionValid(session.connection)) {
                closeSessionConnection(session);
                session.connection = SqlQueryConnectionSupport.openSessionConnection(dataSource, sqlQueryProperties);
                session.pendingChanges = false;
                log.info("[SQL查询] 创建 JDBC 会话 username={}", username);
            }
            session.lastAccessTime = System.currentTimeMillis();
            return session.connection;
        }
    }

    /**
     * 标记当前会话存在未提交写变更。
     */
    public void markPendingChanges(String username) {
        SqlQuerySession session = sessions.get(username);
        if (session == null) {
            return;
        }
        synchronized (session.lock) {
            session.pendingChanges = true;
            session.lastAccessTime = System.currentTimeMillis();
        }
    }

    /**
     * 清除未提交变更标记（提交/回滚/DDL 隐式提交后）。
     */
    public void clearPendingChanges(String username) {
        SqlQuerySession session = sessions.get(username);
        if (session == null) {
            return;
        }
        synchronized (session.lock) {
            session.pendingChanges = false;
            session.lastAccessTime = System.currentTimeMillis();
        }
    }

    /**
     * 是否存在未提交变更。
     */
    public boolean isPending(String username) {
        SqlQuerySession session = sessions.get(username);
        return session != null && session.pendingChanges;
    }

    /**
     * 提交当前用户会话事务。
     */
    public void commit(String username) throws SQLException {
        SqlQuerySession session = sessions.get(username);
        if (session == null || session.connection == null) {
            throw new ServiceException("当前无活跃 SQL 会话，请先执行 SQL");
        }
        synchronized (session.lock) {
            ensureConnectionAlive(session, username);
            session.connection.commit();
            session.pendingChanges = false;
            session.lastAccessTime = System.currentTimeMillis();
            log.info("[SQL查询] 事务提交 username={}", username);
        }
    }

    /**
     * 回滚当前用户会话事务。
     */
    public void rollback(String username) throws SQLException {
        SqlQuerySession session = sessions.get(username);
        if (session == null || session.connection == null) {
            return;
        }
        synchronized (session.lock) {
            if (!SqlQueryConnectionSupport.isConnectionValid(session.connection)) {
                closeSessionConnection(session);
                sessions.remove(username);
                return;
            }
            session.connection.rollback();
            session.pendingChanges = false;
            session.lastAccessTime = System.currentTimeMillis();
            log.info("[SQL查询] 事务回滚 username={}", username);
        }
    }

    /**
     * 查询事务状态。
     */
    public SqlQueryTransactionStatusVo getTransactionStatus(String username) {
        evictExpiredSessions();
        SqlQueryTransactionStatusVo vo = new SqlQueryTransactionStatusVo();
        SqlQuerySession session = sessions.get(username);
        if (session == null || session.connection == null
                || !SqlQueryConnectionSupport.isConnectionValid(session.connection)) {
            vo.setPending(false);
            vo.setSessionActive(false);
            vo.setIdleSecondsRemaining(0L);
            return vo;
        }
        synchronized (session.lock) {
            vo.setPending(session.pendingChanges);
            vo.setSessionActive(true);
            long idleMillis = Math.max(0L, System.currentTimeMillis() - session.lastAccessTime);
            long idleLimitMillis = (long) sqlQueryProperties.getSessionIdleMinutes() * 60_000L;
            long remainMillis = Math.max(0L, idleLimitMillis - idleMillis);
            vo.setIdleSecondsRemaining(remainMillis / 1000L);
        }
        return vo;
    }

    /**
     * 关闭并移除用户会话（页面离开或空闲超时）。
     */
    public void closeSession(String username) {
        SqlQuerySession session = sessions.remove(username);
        if (session == null) {
            return;
        }
        synchronized (session.lock) {
            closeSessionConnection(session);
        }
        log.info("[SQL查询] 关闭 JDBC 会话 username={}", username);
    }

    /**
     * 应用关闭时清理全部会话。
     */
    @PreDestroy
    public void destroyAllSessions() {
        for (String username : sessions.keySet()) {
            try {
                rollback(username);
            } catch (Exception ex) {
                log.warn("[SQL查询] 销毁会话回滚失败 username={} reason={}", username, ex.getMessage());
            }
            closeSession(username);
        }
    }

    /**
     * 清理空闲超时会话。
     */
    private void evictExpiredSessions() {
        long idleLimitMillis = (long) sqlQueryProperties.getSessionIdleMinutes() * 60_000L;
        long now = System.currentTimeMillis();
        for (Map.Entry<String, SqlQuerySession> entry : sessions.entrySet()) {
            SqlQuerySession session = entry.getValue();
            synchronized (session.lock) {
                if (session.lastAccessTime > 0 && now - session.lastAccessTime > idleLimitMillis) {
                    String username = entry.getKey();
                    try {
                        if (SqlQueryConnectionSupport.isConnectionValid(session.connection)) {
                            session.connection.rollback();
                        }
                    } catch (SQLException ex) {
                        log.warn("[SQL查询] 空闲超时回滚失败 username={} reason={}", username, ex.getMessage());
                    }
                    closeSessionConnection(session);
                    sessions.remove(username);
                    log.info("[SQL查询] 空闲超时会话已释放 username={}", username);
                }
            }
        }
    }

    /**
     * 确保连接可用，否则重建。
     */
    private void ensureConnectionAlive(SqlQuerySession session, String username) throws SQLException {
        if (SqlQueryConnectionSupport.isConnectionValid(session.connection)) {
            return;
        }
        closeSessionConnection(session);
        session.connection = SqlQueryConnectionSupport.openSessionConnection(dataSource, sqlQueryProperties);
        session.pendingChanges = false;
        log.info("[SQL查询] 重建 JDBC 会话 username={}", username);
    }

    /**
     * 关闭会话内连接并重置状态。
     */
    private void closeSessionConnection(SqlQuerySession session) {
        SqlQueryConnectionSupport.closeQuietly(session.connection);
        session.connection = null;
        session.pendingChanges = false;
    }

    /**
     * 单用户 JDBC 会话状态。
     */
    private static final class SqlQuerySession {

        /** 会话互斥锁。 */
        private final Object lock = new Object();

        /** JDBC 连接。 */
        private Connection connection;

        /** 是否存在未提交写变更。 */
        private volatile boolean pendingChanges;

        /** 最后访问时间戳。 */
        private volatile long lastAccessTime = System.currentTimeMillis();
    }
}
