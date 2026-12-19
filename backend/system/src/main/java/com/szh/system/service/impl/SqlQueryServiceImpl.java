package com.szh.system.service.impl;

import com.szh.common.config.SqlQueryProperties;
import com.szh.common.constant.SqlQueryConstants;
import com.szh.common.core.domain.dto.DbExportColumnRow;
import com.szh.common.core.domain.dto.DbExportConstraintColumnRow;
import com.szh.common.core.domain.dto.DbExportIndexColumnRow;
import com.szh.common.core.domain.dto.DbExportTableRow;
import com.szh.common.core.domain.dto.SqlQueryExecuteDto;
import com.szh.common.core.domain.dto.SqlQueryWriteAuthDto;
import com.szh.common.core.domain.vo.SqlQueryColumnVo;
import com.szh.common.core.domain.vo.SqlQueryPreviewVo;
import com.szh.common.core.domain.vo.SqlQueryResultColumnVo;
import com.szh.common.core.domain.vo.SqlQueryResultVo;
import com.szh.common.core.domain.vo.SqlQueryStatementResultVo;
import com.szh.common.core.domain.vo.SqlQueryTableDesignVo;
import com.szh.common.core.domain.vo.SqlQueryTableDdlVo;
import com.szh.common.core.domain.vo.SqlQueryTableVo;
import com.szh.common.core.domain.vo.SqlQueryTransactionStatusVo;
import com.szh.common.core.domain.vo.SqlQueryWriteAuthVo;
import com.szh.common.core.redis.RedisCache;
import com.szh.common.exception.ServiceException;
import com.szh.common.utils.StringUtils;
import com.szh.system.service.ISqlQueryService;
import com.szh.system.service.support.DatasourceMetadataHelper;
import com.szh.system.service.support.SqlQueryConnectionSupport;
import com.szh.system.service.support.SqlQuerySessionManager;
import com.szh.system.service.support.SqlQuerySqlClassifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 数据库 SQL 查询 Service 实现（Admin 专用）。
 * <p>复用当前应用 MySQL DataSource，会话级 manual commit。</p>
 */
@Service
public class SqlQueryServiceImpl implements ISqlQueryService {

    private static final Logger log = LoggerFactory.getLogger(SqlQueryServiceImpl.class);

    /** 表名白名单校验：字母数字下划线。 */
    private static final Pattern TABLE_NAME_PATTERN = Pattern.compile("^[A-Za-z0-9_]+$");

    /** 日期格式化。 */
    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    /** 表浏览器后置分组：若依 sys_ 与 Quartz qrtz_ 表。 */
    private static final int TABLE_SORT_GROUP_NORMAL = 0;
    private static final int TABLE_SORT_GROUP_FRAMEWORK = 1;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private RedisCache redisCache;

    @Autowired
    private SqlQueryProperties sqlQueryProperties;

    @Autowired
    private SqlQuerySessionManager sqlQuerySessionManager;

    /**
     * 查询当前数据源预览信息。
     */
    @Override
    public SqlQueryPreviewVo preview() {
        assertEnabled();
        SqlQueryPreviewVo vo = new SqlQueryPreviewVo();
        try (Connection connection = dataSource.getConnection()) {
            String driverName = connection.getMetaData().getDriverName();
            vo.setDriverName(driverName);
            vo.setDatasourceType(DatasourceMetadataHelper.resolveDatasourceType(driverName));
            vo.setJdbcUrlMasked(DatasourceMetadataHelper.maskJdbcUrl(connection.getMetaData().getURL()));
        } catch (SQLException ex) {
            throw new ServiceException("读取数据源信息失败：" + ex.getMessage());
        }
        vo.setCurrentSchema(resolveCurrentSchema());
        vo.setTableCount(loadAllTables().size());
        vo.setDefaultMaxRows(sqlQueryProperties.getDefaultMaxRows());
        vo.setMaxRowsCap(sqlQueryProperties.getMaxRowsCap());
        vo.setQueryTimeoutSeconds(sqlQueryProperties.getQueryTimeoutSeconds());
        return vo;
    }

    /**
     * 查询全部业务表清单。
     */
    @Override
    public List<SqlQueryTableVo> listTables() {
        assertEnabled();
        return loadAllTables().stream()
                .map(this::toTableVo)
                .sorted(Comparator
                        .comparingInt((SqlQueryTableVo table) -> resolveTableSortGroup(table.getTableName()))
                        .thenComparing(SqlQueryTableVo::getTableName, String.CASE_INSENSITIVE_ORDER))
                .collect(Collectors.toList());
    }

    /**
     * 查询指定表的列信息。
     */
    @Override
    public List<SqlQueryColumnVo> listColumns(String tableName) {
        assertEnabled();
        validateTableName(tableName);
        List<DbExportColumnRow> columns = loadTableColumns(tableName);
        Set<String> primaryKeyColumns = loadPrimaryKeyColumnNames(tableName);
        return columns.stream().map(row -> toColumnVo(row, primaryKeyColumns)).collect(Collectors.toList());
    }

    /**
     * 查询表结构设计（含主键约束名与列精度信息）。
     */
    @Override
    public SqlQueryTableDesignVo getTableDesign(String tableName) {
        assertEnabled();
        validateTableName(tableName);
        List<DbExportColumnRow> columns = loadTableColumns(tableName);
        List<DbExportConstraintColumnRow> constraints = loadTableConstraints(tableName);
        Set<String> primaryKeyColumns = loadPrimaryKeyColumnNames(tableName);
        String primaryKeyConstraintName = resolvePrimaryKeyConstraintName(constraints);
        SqlQueryTableDesignVo designVo = new SqlQueryTableDesignVo();
        designVo.setTableName(tableName);
        designVo.setPrimaryKeyConstraintName(primaryKeyConstraintName);
        designVo.setPrimaryKeyColumns(new ArrayList<>(primaryKeyColumns));
        designVo.setColumns(columns.stream()
                .map(row -> toColumnVo(row, primaryKeyColumns))
                .collect(Collectors.toList()));
        return designVo;
    }

    /**
     * 导出指定表的 DDL 脚本（建表 + 注释 + 索引）。
     */
    @Override
    public SqlQueryTableDdlVo exportTableDdl(String tableName) {
        assertEnabled();
        validateTableName(tableName);
        DbExportTableRow table = loadTableRow(tableName);
        List<DbExportColumnRow> columns = loadTableColumns(tableName);
        if (columns == null || columns.isEmpty()) {
            throw new ServiceException("表无列信息或不存在：" + tableName);
        }
        List<DbExportConstraintColumnRow> constraints = loadTableConstraints(tableName);
        List<DbExportIndexColumnRow> indexes = loadTableIndexes(tableName);
        String ddlScript = buildMysqlTableDdl(table, columns, constraints, indexes);
        SqlQueryTableDdlVo vo = new SqlQueryTableDdlVo();
        vo.setTableName(tableName);
        vo.setDdlScript(ddlScript);
        log.info("[SQL查询] 导出表 DDL tableName={} length={}", tableName, ddlScript.length());
        return vo;
    }

    /**
     * 写权限密码授权。
     */
    @Override
    public SqlQueryWriteAuthVo authorizeWrite(SqlQueryWriteAuthDto request, String username) {
        assertEnabled();
        if (StringUtils.isEmpty(sqlQueryProperties.getWritePassword())) {
            throw new ServiceException(SqlQueryConstants.MSG_WRITE_PASSWORD_NOT_CONFIGURED);
        }
        if (!constantTimeEquals(sqlQueryProperties.getWritePassword(), request.getPassword())) {
            log.warn("[SQL查询] 写权限授权失败 username={}", username);
            throw new ServiceException(SqlQueryConstants.MSG_WRITE_PASSWORD_WRONG);
        }
        String cacheKey = buildWriteAuthKey(username);
        redisCache.setCacheObject(cacheKey, SqlQueryConstants.WRITE_AUTH_VALUE,
                sqlQueryProperties.getWriteAuthTtlMinutes(), TimeUnit.MINUTES);
        log.info("[SQL查询] 写权限授权成功 username={} ttlMinutes={}", username,
                sqlQueryProperties.getWriteAuthTtlMinutes());
        return buildWriteAuthVo(cacheKey);
    }

    /**
     * 查询当前用户写权限授权状态。
     */
    @Override
    public SqlQueryWriteAuthVo getWriteAuthStatus(String username) {
        assertEnabled();
        return buildWriteAuthVo(buildWriteAuthKey(username));
    }

    /**
     * 查询当前用户 JDBC 会话事务状态。
     */
    @Override
    public SqlQueryTransactionStatusVo getTransactionStatus(String username) {
        assertEnabled();
        return sqlQuerySessionManager.getTransactionStatus(username);
    }

    /**
     * 提交当前用户 JDBC 会话事务。
     */
    @Override
    public SqlQueryResultVo commit(String username) {
        assertEnabled();
        if (!hasWriteAuth(username)) {
            throw new ServiceException(SqlQueryConstants.MSG_WRITE_UNAUTHORIZED);
        }
        long startMs = System.currentTimeMillis();
        try {
            sqlQuerySessionManager.commit(username);
            SqlQueryResultVo result = buildTxnResult(SqlQueryConstants.MSG_COMMIT_SUCCESS);
            result.setExecutionMs(System.currentTimeMillis() - startMs);
            fillTransactionState(result, username);
            log.info("[SQL查询] 手动提交 username={} costMs={}", username, result.getExecutionMs());
            return result;
        } catch (SQLException ex) {
            log.warn("[SQL查询] 手动提交失败 username={} reason={}", username, ex.getMessage());
            throw new ServiceException("事务提交失败：" + ex.getMessage());
        }
    }

    /**
     * 回滚当前用户 JDBC 会话事务。
     */
    @Override
    public SqlQueryResultVo rollback(String username) {
        assertEnabled();
        long startMs = System.currentTimeMillis();
        try {
            sqlQuerySessionManager.rollback(username);
            SqlQueryResultVo result = buildTxnResult(SqlQueryConstants.MSG_ROLLBACK_SUCCESS);
            result.setExecutionMs(System.currentTimeMillis() - startMs);
            fillTransactionState(result, username);
            log.info("[SQL查询] 手动回滚 username={} costMs={}", username, result.getExecutionMs());
            return result;
        } catch (SQLException ex) {
            log.warn("[SQL查询] 手动回滚失败 username={} reason={}", username, ex.getMessage());
            throw new ServiceException("事务回滚失败：" + ex.getMessage());
        }
    }

    /**
     * 执行 SQL 语句（支持分号分隔的多条 SQL 顺序执行，共用 JDBC 会话）。
     */
    @Override
    public SqlQueryResultVo execute(SqlQueryExecuteDto request, String username) {
        assertEnabled();
        String rawSql = request.getSql();
        if (StringUtils.isEmpty(rawSql)) {
            throw new ServiceException(SqlQueryConstants.MSG_SQL_EMPTY);
        }
        String sqlWithoutComments = SqlQuerySqlClassifier.stripComments(rawSql);
        if (SqlQuerySqlClassifier.containsMergeInto(sqlWithoutComments)) {
            throw new ServiceException(SqlQueryConstants.MSG_MERGE_FORBIDDEN);
        }
        List<String> statementList = SqlQuerySqlClassifier.splitStatements(sqlWithoutComments);
        if (statementList.isEmpty()) {
            throw new ServiceException(SqlQueryConstants.MSG_SQL_EMPTY);
        }
        int maxBatchStatements = sqlQueryProperties.getMaxBatchStatements();
        if (statementList.size() > maxBatchStatements) {
            throw new ServiceException(String.format(SqlQueryConstants.MSG_BATCH_TOO_MANY, maxBatchStatements));
        }
        int effectiveMaxRows = resolveEffectiveMaxRows(request.getMaxRows());
        List<String> normalizedStatements = new ArrayList<>(statementList.size());
        boolean requiresWriteAuth = false;
        for (String statement : statementList) {
            String normalizedSql = SqlQuerySqlClassifier.normalize(statement);
            if (StringUtils.isEmpty(normalizedSql)) {
                throw new ServiceException(SqlQueryConstants.MSG_SQL_EMPTY);
            }
            normalizedStatements.add(normalizedSql);
            if (SqlQuerySqlClassifier.isCommit(normalizedSql)
                    || (!SqlQuerySqlClassifier.isReadOnly(normalizedSql)
                    && !SqlQuerySqlClassifier.isRollback(normalizedSql))) {
                requiresWriteAuth = true;
            }
        }
        if (requiresWriteAuth && !hasWriteAuth(username)) {
            throw new ServiceException(SqlQueryConstants.MSG_WRITE_UNAUTHORIZED);
        }
        long startMs = System.currentTimeMillis();
        log.info("[SQL查询] 开始执行 username={} statementCount={} maxRows={} sql={}",
                username, normalizedStatements.size(), effectiveMaxRows,
                abbreviateSql(normalizedStatements.get(0)));
        try {
            SqlQueryResultVo result = normalizedStatements.size() == 1
                    ? executeSingle(normalizedStatements.get(0), username, effectiveMaxRows)
                    : executeBatch(normalizedStatements, username, effectiveMaxRows);
            result.setExecutionMs(System.currentTimeMillis() - startMs);
            fillTransactionState(result, username);
            log.info("[SQL查询] 执行完成 username={} sqlType={} statementCount={} rowCount={} pending={} costMs={}",
                    username, result.getSqlType(), result.getStatementCount(), result.getRowCount(),
                    result.getTransactionPending(), result.getExecutionMs());
            return result;
        } catch (ServiceException ex) {
            throw ex;
        } catch (SQLException ex) {
            log.warn("[SQL查询] 执行失败 username={} reason={}", username, ex.getMessage());
            throw new ServiceException("SQL 执行失败：" + ex.getMessage());
        }
    }

    /**
     * 执行单条 SQL。
     */
    private SqlQueryResultVo executeSingle(String normalizedSql, String username, int maxRows) throws SQLException {
        if (SqlQuerySqlClassifier.isCommit(normalizedSql)) {
            return executeCommitStatement(username);
        }
        if (SqlQuerySqlClassifier.isRollback(normalizedSql)) {
            return executeRollbackStatement(username);
        }
        String sqlType = SqlQuerySqlClassifier.resolveSqlType(normalizedSql);
        SqlQueryResultVo result;
        if (SqlQuerySqlClassifier.isReadOnly(normalizedSql)) {
            result = executeQuery(username, normalizedSql, maxRows);
        } else {
            result = executeWrite(username, normalizedSql, sqlType);
        }
        result.setSqlType(sqlType);
        result.setBatchMode(false);
        result.setStatementCount(1);
        result.setSuccessCount(1);
        return result;
    }

    /**
     * 顺序执行多条 SQL，任一条失败则中断并返回具体序号与原因。
     */
    private SqlQueryResultVo executeBatch(List<String> normalizedStatements, String username, int maxRows)
            throws SQLException {
        List<SqlQueryStatementResultVo> statementResults = new ArrayList<>(normalizedStatements.size());
        int successCount = 0;
        SqlQueryStatementResultVo lastQueryStatement = null;
        for (int index = 0; index < normalizedStatements.size(); index++) {
            String normalizedSql = normalizedStatements.get(index);
            int statementNo = index + 1;
            String sqlType = SqlQuerySqlClassifier.resolveSqlType(normalizedSql);
            long statementStartMs = System.currentTimeMillis();
            SqlQueryStatementResultVo statementResult = new SqlQueryStatementResultVo();
            statementResult.setStatementIndex(statementNo);
            statementResult.setSqlPreview(buildSqlPreview(normalizedSql));
            statementResult.setSqlType(sqlType);
            try {
                SqlQueryResultVo singleResult = executeSingle(normalizedSql, username, maxRows);
                statementResult.setSuccess(true);
                statementResult.setRowCount(singleResult.getRowCount());
                statementResult.setExecutionMs(System.currentTimeMillis() - statementStartMs);
                statementResult.setMessage(singleResult.getMessage());
                statementResult.setTruncated(singleResult.getTruncated());
                statementResult.setColumns(singleResult.getColumns());
                statementResult.setRows(singleResult.getRows());
                statementResults.add(statementResult);
                successCount++;
                if (SqlQueryConstants.SQL_TYPE_QUERY.equals(sqlType)) {
                    lastQueryStatement = statementResult;
                }
            } catch (SQLException ex) {
                log.warn("[SQL查询] 批量执行失败 username={} statementIndex={} reason={}",
                        username, statementNo, ex.getMessage());
                throw new ServiceException(String.format("第 %d/%d 条 SQL 执行失败：%s",
                        statementNo, normalizedStatements.size(), ex.getMessage()));
            }
        }
        SqlQueryResultVo batchResult = new SqlQueryResultVo();
        batchResult.setSqlType(SqlQueryConstants.SQL_TYPE_BATCH);
        batchResult.setBatchMode(true);
        batchResult.setStatementCount(normalizedStatements.size());
        batchResult.setSuccessCount(successCount);
        batchResult.setStatementResults(statementResults);
        batchResult.setMessage(String.format("共 %d 条 SQL 全部执行成功", successCount));
        if (lastQueryStatement != null) {
            batchResult.setColumns(lastQueryStatement.getColumns());
            batchResult.setRows(lastQueryStatement.getRows());
            batchResult.setRowCount(lastQueryStatement.getRowCount());
            batchResult.setTruncated(lastQueryStatement.getTruncated());
        } else {
            int affectedTotal = statementResults.stream()
                    .map(SqlQueryStatementResultVo::getRowCount)
                    .filter(count -> count != null && count > 0)
                    .mapToInt(Integer::intValue)
                    .sum();
            batchResult.setRowCount(affectedTotal);
        }
        return batchResult;
    }

    /**
     * 执行 SELECT 类查询（使用用户 JDBC 会话连接）。
     */
    private SqlQueryResultVo executeQuery(String username, String sql, int maxRows) throws SQLException {
        SqlQueryResultVo vo = new SqlQueryResultVo();
        Map<String, String> columnCommentCache = new HashMap<>(64);
        Connection connection = sqlQuerySessionManager.borrowConnection(username);
        try (Statement statement = SqlQueryConnectionSupport.createConfiguredStatement(connection, sqlQueryProperties)) {
            statement.setMaxRows(maxRows + 1);
            try (ResultSet rs = statement.executeQuery(sql)) {
                ResultSetMetaData metaData = rs.getMetaData();
                int columnCount = metaData.getColumnCount();
                List<SqlQueryResultColumnVo> columns = new ArrayList<>(columnCount);
                for (int i = 1; i <= columnCount; i++) {
                    SqlQueryResultColumnVo columnVo = new SqlQueryResultColumnVo();
                    columnVo.setName(metaData.getColumnLabel(i));
                    columnVo.setTypeName(metaData.getColumnTypeName(i));
                    columnVo.setComment(resolveResultColumnComment(metaData, i, columnCommentCache));
                    columns.add(columnVo);
                }
                vo.setColumns(columns);
                List<Map<String, Object>> rows = new ArrayList<>();
                int count = 0;
                while (rs.next()) {
                    count++;
                    if (count > maxRows) {
                        vo.setTruncated(true);
                        break;
                    }
                    Map<String, Object> row = new LinkedHashMap<>(columnCount);
                    for (int i = 1; i <= columnCount; i++) {
                        row.put(metaData.getColumnLabel(i), convertCellValue(rs, i, metaData.getColumnTypeName(i)));
                    }
                    rows.add(row);
                }
                vo.setRows(rows);
                vo.setRowCount(rows.size());
                vo.setTruncated(Boolean.TRUE.equals(vo.getTruncated()));
            }
        }
        return vo;
    }

    /**
     * 执行写操作 SQL（DML/DDL，不自动提交）。
     */
    private SqlQueryResultVo executeWrite(String username, String sql, String sqlType) throws SQLException {
        SqlQueryResultVo vo = new SqlQueryResultVo();
        Connection connection = sqlQuerySessionManager.borrowConnection(username);
        try (Statement statement = SqlQueryConnectionSupport.createConfiguredStatement(connection, sqlQueryProperties)) {
            boolean hasResultSet = statement.execute(sql);
            if (hasResultSet) {
                throw new ServiceException("写操作 SQL 不应返回结果集，请使用 SELECT 查询");
            }
            int affected = statement.getUpdateCount();
            vo.setRowCount(Math.max(affected, 0));
            if (SqlQueryConstants.SQL_TYPE_DML.equals(sqlType)) {
                vo.setMessage("影响 " + affected + " 行（未提交，请执行 COMMIT 或点击提交）");
                sqlQuerySessionManager.markPendingChanges(username);
            } else {
                vo.setMessage("DDL 执行成功 " + SqlQueryConstants.MSG_DDL_IMPLICIT_COMMIT);
                sqlQuerySessionManager.clearPendingChanges(username);
            }
        }
        return vo;
    }

    /**
     * 执行 COMMIT 语句。
     */
    private SqlQueryResultVo executeCommitStatement(String username) throws SQLException {
        sqlQuerySessionManager.commit(username);
        return buildTxnResult(SqlQueryConstants.MSG_COMMIT_SUCCESS);
    }

    /**
     * 执行 ROLLBACK 语句。
     */
    private SqlQueryResultVo executeRollbackStatement(String username) throws SQLException {
        sqlQuerySessionManager.rollback(username);
        return buildTxnResult(SqlQueryConstants.MSG_ROLLBACK_SUCCESS);
    }

    /**
     * 构建事务控制语句结果。
     */
    private SqlQueryResultVo buildTxnResult(String message) {
        SqlQueryResultVo vo = new SqlQueryResultVo();
        vo.setSqlType(SqlQueryConstants.SQL_TYPE_TXN);
        vo.setMessage(message);
        vo.setRowCount(0);
        vo.setBatchMode(false);
        vo.setStatementCount(1);
        vo.setSuccessCount(1);
        return vo;
    }

    /**
     * 填充事务 pending 状态到结果 VO。
     */
    private void fillTransactionState(SqlQueryResultVo result, String username) {
        result.setTransactionPending(sqlQuerySessionManager.isPending(username));
    }

    /**
     * 解析有效 maxRows（未传则用 default，上限 maxRowsCap）。
     */
    private int resolveEffectiveMaxRows(Integer requestMaxRows) {
        int cap = sqlQueryProperties.getMaxRowsCap();
        int defaultRows = sqlQueryProperties.getDefaultMaxRows();
        if (requestMaxRows == null) {
            return defaultRows;
        }
        return Math.max(1, Math.min(requestMaxRows, cap));
    }

    /**
     * 转换单元格值为前端可展示的类型。
     */
    private Object convertCellValue(ResultSet rs, int columnIndex, String typeName) throws SQLException {
        Object value = rs.getObject(columnIndex);
        if (value == null || rs.wasNull()) {
            return null;
        }
        if (value instanceof Clob clob) {
            return readClob(clob);
        }
        if (value instanceof Blob blob) {
            long length = blob.length();
            if (length > 1024) {
                return "[BLOB " + length + " bytes]";
            }
            byte[] bytes = blob.getBytes(1, (int) length);
            return "[BLOB " + bytes.length + " bytes]";
        }
        if (value instanceof Timestamp timestamp) {
            return DATE_FORMAT.format(timestamp);
        }
        if (value instanceof Date date) {
            return DATE_FORMAT.format(date);
        }
        if (value instanceof byte[] bytes) {
            if (bytes.length > 256) {
                return "[BINARY " + bytes.length + " bytes]";
            }
            return new String(bytes);
        }
        return value;
    }

    /**
     * 读取 CLOB 内容（超长截断）。
     */
    private String readClob(Clob clob) throws SQLException {
        long length = clob.length();
        if (length > 4000) {
            return clob.getSubString(1, 4000) + "...[CLOB truncated]";
        }
        return clob.getSubString(1, (int) length);
    }

    private List<DbExportTableRow> loadAllTables() {
        String sql = """
                SELECT table_name, table_comment, table_rows
                FROM information_schema.tables
                WHERE table_schema = ?
                  AND table_type = 'BASE TABLE'
                ORDER BY table_name
                """;
        List<DbExportTableRow> rows = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, resolveCurrentSchema(connection));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    DbExportTableRow row = new DbExportTableRow();
                    row.setTableName(rs.getString("table_name"));
                    row.setTableComment(rs.getString("table_comment"));
                    row.setNumRows(rs.getLong("table_rows"));
                    if (rs.wasNull()) {
                        row.setNumRows(null);
                    }
                    rows.add(row);
                }
            }
        } catch (SQLException ex) {
            throw new ServiceException("读取 MySQL 表清单失败：" + ex.getMessage());
        }
        if (rows.isEmpty()) {
            rows.addAll(loadTablesByJdbcMetadata());
        }
        return rows;
    }

    private List<DbExportTableRow> loadTablesByJdbcMetadata() {
        List<DbExportTableRow> rows = new ArrayList<>();
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            String catalog = connection.getCatalog();
            try (ResultSet rs = metaData.getTables(catalog, null, "%", new String[]{"TABLE"})) {
                while (rs.next()) {
                    DbExportTableRow row = new DbExportTableRow();
                    row.setTableName(rs.getString("TABLE_NAME"));
                    row.setTableComment(rs.getString("REMARKS"));
                    rows.add(row);
                }
            }
        } catch (SQLException ex) {
            throw new ServiceException("读取 JDBC 表清单失败：" + ex.getMessage());
        }
        return rows;
    }

    private List<DbExportColumnRow> loadTableColumns(String tableName) {
        String sql = """
                SELECT column_name, data_type, character_maximum_length, numeric_precision,
                       numeric_scale, is_nullable, column_default, ordinal_position,
                       column_comment, column_type
                FROM information_schema.columns
                WHERE table_schema = ?
                  AND table_name = ?
                ORDER BY ordinal_position
                """;
        List<DbExportColumnRow> rows = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, resolveCurrentSchema(connection));
            ps.setString(2, tableName);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    DbExportColumnRow row = new DbExportColumnRow();
                    row.setColumnName(rs.getString("column_name"));
                    row.setDataType(rs.getString("column_type"));
                    row.setDataLength(getNullableLong(rs, "character_maximum_length"));
                    row.setDataPrecision(getNullableLong(rs, "numeric_precision"));
                    row.setDataScale(getNullableLong(rs, "numeric_scale"));
                    row.setNullable("YES".equalsIgnoreCase(rs.getString("is_nullable")) ? "Y" : "N");
                    row.setDataDefault(rs.getString("column_default"));
                    row.setColumnId(rs.getInt("ordinal_position"));
                    row.setColumnComment(rs.getString("column_comment"));
                    rows.add(row);
                }
            }
        } catch (SQLException ex) {
            throw new ServiceException("读取 MySQL 列信息失败：" + ex.getMessage());
        }
        return rows;
    }

    private String resolveCurrentSchema() {
        try (Connection connection = dataSource.getConnection()) {
            return resolveCurrentSchema(connection);
        } catch (SQLException ex) {
            throw new ServiceException("读取 schema 失败：" + ex.getMessage());
        }
    }

    private String resolveCurrentSchema(Connection connection) throws SQLException {
        String catalog = connection.getCatalog();
        if (StringUtils.isNotEmpty(catalog)) {
            return catalog;
        }
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT DATABASE()")) {
            if (rs.next()) {
                return rs.getString(1);
            }
        }
        return "";
    }

    /**
     * 校验表名格式，防止注入。
     */
    private void validateTableName(String tableName) {
        if (StringUtils.isEmpty(tableName) || !TABLE_NAME_PATTERN.matcher(tableName).matches()) {
            throw new ServiceException("非法表名：" + tableName);
        }
    }

    /**
     * 校验功能是否启用。
     */
    private void assertEnabled() {
        if (!sqlQueryProperties.isEnabled()) {
            throw new ServiceException(SqlQueryConstants.MSG_DISABLED);
        }
    }

    /**
     * 判断用户是否已授权写操作。
     */
    private boolean hasWriteAuth(String username) {
        return Boolean.TRUE.equals(redisCache.hasKey(buildWriteAuthKey(username)));
    }

    /**
     * 构建写权限 Redis key。
     */
    private String buildWriteAuthKey(String username) {
        return SqlQueryConstants.WRITE_AUTH_KEY_PREFIX + username;
    }

    /**
     * 构建写权限授权状态 VO。
     */
    private SqlQueryWriteAuthVo buildWriteAuthVo(String cacheKey) {
        SqlQueryWriteAuthVo vo = new SqlQueryWriteAuthVo();
        long remaining = redisCache.getExpire(cacheKey);
        boolean authorized = remaining > 0;
        vo.setAuthorized(authorized);
        vo.setRemainingSeconds(authorized ? remaining : 0L);
        if (authorized) {
            vo.setExpireAt(new Date(System.currentTimeMillis() + remaining * 1000L));
        }
        return vo;
    }

    /**
     * 常量时间字符串比较，降低时序攻击风险。
     */
    private boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) {
            return false;
        }
        byte[] expectedBytes = expected.getBytes();
        byte[] actualBytes = actual.getBytes();
        if (expectedBytes.length != actualBytes.length) {
            return false;
        }
        int result = 0;
        for (int i = 0; i < expectedBytes.length; i++) {
            result |= expectedBytes[i] ^ actualBytes[i];
        }
        return result == 0;
    }

    /**
     * 构建单条 SQL 摘要，供批量结果展示。
     */
    private String buildSqlPreview(String sql) {
        if (sql.length() <= SqlQueryConstants.SQL_PREVIEW_MAX_LENGTH) {
            return sql;
        }
        return sql.substring(0, SqlQueryConstants.SQL_PREVIEW_MAX_LENGTH) + "...";
    }

    /**
     * 截断 SQL 用于日志输出。
     */
    private String abbreviateSql(String sql) {
        if (sql.length() <= SqlQueryConstants.SQL_LOG_MAX_LENGTH) {
            return sql;
        }
        return sql.substring(0, SqlQueryConstants.SQL_LOG_MAX_LENGTH) + "...";
    }

    /**
     * 解析表浏览器排序分组：业务表在前，若依 sys_ 与 Quartz qrtz_ 在后。
     */
    private int resolveTableSortGroup(String tableName) {
        if (StringUtils.isEmpty(tableName)) {
            return TABLE_SORT_GROUP_NORMAL;
        }
        String lowerName = tableName.toLowerCase(Locale.ROOT);
        if (lowerName.startsWith("sys_") || lowerName.startsWith("qrtz_")) {
            return TABLE_SORT_GROUP_FRAMEWORK;
        }
        return TABLE_SORT_GROUP_NORMAL;
    }

    /**
     * 解析查询结果列注释：优先按 JDBC 元数据中的表名+列名查数据字典。
     */
    private String resolveResultColumnComment(ResultSetMetaData metaData, int columnIndex,
                                              Map<String, String> commentCache) throws SQLException {
        String tableName = metaData.getTableName(columnIndex);
        String columnName = metaData.getColumnName(columnIndex);
        if (StringUtils.isEmpty(tableName) || StringUtils.isEmpty(columnName)) {
            return null;
        }
        String cacheKey = buildColumnCommentCacheKey(tableName, columnName);
        if (commentCache.containsKey(cacheKey)) {
            return commentCache.get(cacheKey);
        }
        loadTableColumnCommentsIntoCache(tableName, commentCache);
        return commentCache.get(cacheKey);
    }

    /**
     * 加载指定表全部列注释到缓存。
     */
    private void loadTableColumnCommentsIntoCache(String tableName, Map<String, String> commentCache) {
        if (StringUtils.isEmpty(tableName) || !TABLE_NAME_PATTERN.matcher(tableName).matches()) {
            return;
        }
        List<DbExportColumnRow> columns = loadTableColumns(tableName);
        for (DbExportColumnRow column : columns) {
            commentCache.put(buildColumnCommentCacheKey(tableName, column.getColumnName()),
                    column.getColumnComment());
        }
    }

    /**
     * 构建列注释缓存 key（表名+列名统一大写）。
     */
    private String buildColumnCommentCacheKey(String tableName, String columnName) {
        return tableName.toUpperCase(Locale.ROOT) + "." + columnName.toUpperCase(Locale.ROOT);
    }

    /**
     * 表行转 VO。
     */
    private SqlQueryTableVo toTableVo(DbExportTableRow row) {
        SqlQueryTableVo vo = new SqlQueryTableVo();
        vo.setTableName(row.getTableName());
        vo.setTableComment(row.getTableComment());
        return vo;
    }

    private List<DbExportConstraintColumnRow> loadTableConstraints(String tableName) {
        String sql = """
                SELECT tc.constraint_name, tc.constraint_type, kcu.column_name, kcu.ordinal_position
                FROM information_schema.table_constraints tc
                JOIN information_schema.key_column_usage kcu
                  ON tc.constraint_schema = kcu.constraint_schema
                 AND tc.table_name = kcu.table_name
                 AND tc.constraint_name = kcu.constraint_name
                WHERE tc.table_schema = ?
                  AND tc.table_name = ?
                ORDER BY tc.constraint_name, kcu.ordinal_position
                """;
        List<DbExportConstraintColumnRow> rows = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, resolveCurrentSchema(connection));
            ps.setString(2, tableName);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    DbExportConstraintColumnRow row = new DbExportConstraintColumnRow();
                    row.setConstraintName(rs.getString("constraint_name"));
                    row.setConstraintType(toCompactConstraintType(rs.getString("constraint_type")));
                    row.setColumnName(rs.getString("column_name"));
                    row.setPosition(rs.getInt("ordinal_position"));
                    rows.add(row);
                }
            }
        } catch (SQLException ex) {
            throw new ServiceException("读取 MySQL 约束失败：" + ex.getMessage());
        }
        return rows;
    }

    private List<DbExportIndexColumnRow> loadTableIndexes(String tableName) {
        String sql = """
                SELECT index_name, column_name, seq_in_index, non_unique
                FROM information_schema.statistics
                WHERE table_schema = ?
                  AND table_name = ?
                  AND index_name <> 'PRIMARY'
                ORDER BY index_name, seq_in_index
                """;
        List<DbExportIndexColumnRow> rows = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, resolveCurrentSchema(connection));
            ps.setString(2, tableName);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    DbExportIndexColumnRow row = new DbExportIndexColumnRow();
                    row.setIndexName(rs.getString("index_name"));
                    row.setColumnName(rs.getString("column_name"));
                    row.setColumnPosition(rs.getInt("seq_in_index"));
                    row.setUniqueness(rs.getInt("non_unique") == 0 ? "UNIQUE" : "NONUNIQUE");
                    rows.add(row);
                }
            }
        } catch (SQLException ex) {
            throw new ServiceException("读取 MySQL 索引失败：" + ex.getMessage());
        }
        return rows;
    }

    /**
     * 按表名加载表元数据行。
     */
    private DbExportTableRow loadTableRow(String tableName) {
        return loadAllTables().stream()
                .filter(row -> tableName.equalsIgnoreCase(row.getTableName()))
                .findFirst()
                .orElseThrow(() -> new ServiceException(String.format(SqlQueryConstants.MSG_TABLE_NOT_FOUND, tableName)));
    }

    /**
     * 加载表主键列名（按约束列顺序）。
     */
    private Set<String> loadPrimaryKeyColumnNames(String tableName) {
        List<DbExportConstraintColumnRow> constraints = loadTableConstraints(tableName);
        if (constraints == null || constraints.isEmpty()) {
            return java.util.Collections.emptySet();
        }
        return constraints.stream()
                .filter(item -> "P".equalsIgnoreCase(item.getConstraintType()))
                .sorted(Comparator.comparing(item -> item.getPosition() == null ? 0 : item.getPosition()))
                .map(DbExportConstraintColumnRow::getColumnName)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 列行转 VO。
     */
    private SqlQueryColumnVo toColumnVo(DbExportColumnRow row, Set<String> primaryKeyColumns) {
        SqlQueryColumnVo vo = new SqlQueryColumnVo();
        vo.setColumnName(row.getColumnName());
        vo.setDataType(row.getDataType());
        vo.setDataLength(row.getDataLength());
        vo.setDataPrecision(row.getDataPrecision());
        vo.setDataScale(row.getDataScale());
        vo.setColumnId(row.getColumnId());
        vo.setNullable(row.getNullable());
        vo.setColumnComment(row.getColumnComment());
        vo.setPrimaryKey(primaryKeyColumns != null && primaryKeyColumns.contains(row.getColumnName()));
        return vo;
    }

    /**
     * 解析主键约束名。
     */
    private String resolvePrimaryKeyConstraintName(List<DbExportConstraintColumnRow> constraints) {
        if (constraints == null || constraints.isEmpty()) {
            return null;
        }
        return constraints.stream()
                .filter(item -> "P".equalsIgnoreCase(item.getConstraintType()))
                .map(DbExportConstraintColumnRow::getConstraintName)
                .filter(StringUtils::isNotEmpty)
                .findFirst()
                .orElse(null);
    }

    private Long getNullableLong(ResultSet rs, String columnLabel) throws SQLException {
        long value = rs.getLong(columnLabel);
        return rs.wasNull() ? null : value;
    }

    private String toCompactConstraintType(String mysqlConstraintType) {
        if ("PRIMARY KEY".equalsIgnoreCase(mysqlConstraintType)) {
            return "P";
        }
        if ("UNIQUE".equalsIgnoreCase(mysqlConstraintType)) {
            return "U";
        }
        if ("FOREIGN KEY".equalsIgnoreCase(mysqlConstraintType)) {
            return "R";
        }
        return "C";
    }

    private String buildMysqlTableDdl(DbExportTableRow table, List<DbExportColumnRow> columns,
                                      List<DbExportConstraintColumnRow> constraints,
                                      List<DbExportIndexColumnRow> indexes) {
        StringBuilder ddl = new StringBuilder();
        ddl.append("CREATE TABLE `").append(escapeIdentifier(table.getTableName())).append("` (\n");
        List<String> definitions = new ArrayList<>();
        for (DbExportColumnRow column : columns) {
            StringBuilder definition = new StringBuilder();
            definition.append("  `").append(escapeIdentifier(column.getColumnName())).append("` ")
                    .append(column.getDataType());
            if ("N".equalsIgnoreCase(column.getNullable())) {
                definition.append(" NOT NULL");
            }
            if (column.getDataDefault() != null) {
                definition.append(" DEFAULT ").append(column.getDataDefault());
            }
            if (StringUtils.isNotEmpty(column.getColumnComment())) {
                definition.append(" COMMENT '").append(escapeSqlString(column.getColumnComment())).append("'");
            }
            definitions.add(definition.toString());
        }

        List<String> primaryKeys = constraints.stream()
                .filter(item -> "P".equalsIgnoreCase(item.getConstraintType()))
                .sorted(Comparator.comparing(item -> item.getPosition() == null ? 0 : item.getPosition()))
                .map(DbExportConstraintColumnRow::getColumnName)
                .collect(Collectors.toList());
        if (!primaryKeys.isEmpty()) {
            definitions.add("  PRIMARY KEY (" + joinQuotedColumns(primaryKeys) + ")");
        }

        indexes.stream()
                .collect(Collectors.groupingBy(DbExportIndexColumnRow::getIndexName, LinkedHashMap::new, Collectors.toList()))
                .forEach((indexName, indexColumns) -> {
                    indexColumns.sort(Comparator.comparing(item -> item.getColumnPosition() == null ? 0 : item.getColumnPosition()));
                    String prefix = indexColumns.stream().anyMatch(item -> "UNIQUE".equalsIgnoreCase(item.getUniqueness()))
                            ? "  UNIQUE KEY "
                            : "  KEY ";
                    definitions.add(prefix + "`" + escapeIdentifier(indexName) + "` (" +
                            joinQuotedColumns(indexColumns.stream()
                                    .map(DbExportIndexColumnRow::getColumnName)
                                    .collect(Collectors.toList())) + ")");
                });

        ddl.append(String.join(",\n", definitions));
        ddl.append("\n)");
        if (StringUtils.isNotEmpty(table.getTableComment())) {
            ddl.append(" COMMENT='").append(escapeSqlString(table.getTableComment())).append("'");
        }
        ddl.append(";\n");
        return ddl.toString();
    }

    private String joinQuotedColumns(List<String> columns) {
        return columns.stream()
                .map(column -> "`" + escapeIdentifier(column) + "`")
                .collect(Collectors.joining(", "));
    }

    private String escapeIdentifier(String identifier) {
        return identifier == null ? "" : identifier.replace("`", "``");
    }

    private String escapeSqlString(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("'", "''");
    }
}
