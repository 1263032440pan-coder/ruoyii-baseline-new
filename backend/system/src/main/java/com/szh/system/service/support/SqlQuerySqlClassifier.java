package com.szh.system.service.support;

import com.szh.common.utils.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * SQL 语句分类与安全校验工具。
 * <p>用于区分只读查询与写操作，并拦截危险语法。</p>
 */
public final class SqlQuerySqlClassifier {

    /** 写操作关键字（语句开头匹配）。 */
    private static final Pattern WRITE_START_PATTERN = Pattern.compile(
            "^\\s*(INSERT|UPDATE|DELETE|MERGE|CREATE|ALTER|DROP|TRUNCATE|GRANT|REVOKE|CALL|EXEC|EXECUTE)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** 只读查询关键字（语句开头匹配）。 */
    private static final Pattern READ_START_PATTERN = Pattern.compile(
            "^\\s*(SELECT|WITH|EXPLAIN)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** COMMIT 语句匹配。 */
    private static final Pattern COMMIT_PATTERN = Pattern.compile(
            "^\\s*COMMIT(\\s+WORK)?\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** ROLLBACK 语句匹配。 */
    private static final Pattern ROLLBACK_PATTERN = Pattern.compile(
            "^\\s*ROLLBACK(\\s+WORK)?\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private SqlQuerySqlClassifier() {
    }

    /**
     * 判定 SQL 是否为只读查询。
     *
     * @param normalizedSql 已规范化 SQL
     * @return true 表示只读
     */
    public static boolean isReadOnly(String normalizedSql) {
        return READ_START_PATTERN.matcher(normalizedSql).find()
                && !WRITE_START_PATTERN.matcher(normalizedSql).find();
    }

    /**
     * 判定 SQL 执行类型。
     *
     * @param normalizedSql 已规范化 SQL
     * @return QUERY / DML / DDL
     */
    public static String resolveSqlType(String normalizedSql) {
        if (isCommit(normalizedSql) || isRollback(normalizedSql)) {
            return com.szh.common.constant.SqlQueryConstants.SQL_TYPE_TXN;
        }
        String upper = normalizedSql.trim().toUpperCase(Locale.ROOT);
        if (upper.startsWith("SELECT") || upper.startsWith("WITH") || upper.startsWith("EXPLAIN")) {
            return com.szh.common.constant.SqlQueryConstants.SQL_TYPE_QUERY;
        }
        if (upper.startsWith("INSERT") || upper.startsWith("UPDATE") || upper.startsWith("DELETE")) {
            return com.szh.common.constant.SqlQueryConstants.SQL_TYPE_DML;
        }
        return com.szh.common.constant.SqlQueryConstants.SQL_TYPE_DDL;
    }

    /**
     * 规范化 SQL：去首尾空白、去掉末尾分号。
     *
     * @param sql 原始 SQL
     * @return 规范化后的 SQL
     */
    public static String normalize(String sql) {
        if (StringUtils.isEmpty(sql)) {
            return "";
        }
        String trimmed = sql.trim();
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        return trimmed;
    }

    /**
     * 去除单行与多行注释，便于安全校验。
     *
     * @param sql 原始 SQL
     * @return 去注释后的 SQL
     */
    public static String stripComments(String sql) {
        if (StringUtils.isEmpty(sql)) {
            return "";
        }
        String noBlock = sql.replaceAll("/\\*[\\s\\S]*?\\*/", " ");
        StringBuilder sb = new StringBuilder();
        boolean inSingleQuote = false;
        for (int i = 0; i < noBlock.length(); i++) {
            char c = noBlock.charAt(i);
            if (c == '\'') {
                sb.append(c);
                if (i + 1 < noBlock.length() && noBlock.charAt(i + 1) == '\'') {
                    sb.append('\'');
                    i++;
                    continue;
                }
                inSingleQuote = !inSingleQuote;
                continue;
            }
            if (!inSingleQuote && c == '-' && i + 1 < noBlock.length() && noBlock.charAt(i + 1) == '-') {
                while (i < noBlock.length() && noBlock.charAt(i) != '\n') {
                    i++;
                }
                sb.append(' ');
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    /**
     * 按分号拆分多条 SQL（忽略单引号字符串内的分号）。
     *
     * @param sqlWithoutComments 去注释后的 SQL
     * @return 非空语句列表
     */
    public static List<String> splitStatements(String sqlWithoutComments) {
        List<String> statements = new ArrayList<>();
        if (StringUtils.isEmpty(sqlWithoutComments)) {
            return statements;
        }
        boolean inSingleQuote = false;
        int start = 0;
        for (int i = 0; i < sqlWithoutComments.length(); i++) {
            char c = sqlWithoutComments.charAt(i);
            if (c == '\'') {
                if (i + 1 < sqlWithoutComments.length() && sqlWithoutComments.charAt(i + 1) == '\'') {
                    i++;
                    continue;
                }
                inSingleQuote = !inSingleQuote;
                continue;
            }
            if (!inSingleQuote && c == ';') {
                appendStatementSegment(statements, sqlWithoutComments.substring(start, i));
                start = i + 1;
            }
        }
        appendStatementSegment(statements, sqlWithoutComments.substring(start));
        return statements;
    }

    /**
     * 追加非空语句片段。
     */
    private static void appendStatementSegment(List<String> statements, String segment) {
        String trimmed = segment == null ? "" : segment.trim();
        if (!trimmed.isEmpty()) {
            statements.add(trimmed);
        }
    }

    /**
     * 校验是否包含多条语句（分号分隔）。
     *
     * @param sqlWithoutComments 去注释后的 SQL
     * @return true 表示含多条语句
     */
    public static boolean hasMultipleStatements(String sqlWithoutComments) {
        if (StringUtils.isEmpty(sqlWithoutComments)) {
            return false;
        }
        boolean inSingleQuote = false;
        for (int i = 0; i < sqlWithoutComments.length(); i++) {
            char c = sqlWithoutComments.charAt(i);
            if (c == '\'') {
                if (i + 1 < sqlWithoutComments.length() && sqlWithoutComments.charAt(i + 1) == '\'') {
                    i++;
                    continue;
                }
                inSingleQuote = !inSingleQuote;
                continue;
            }
            if (!inSingleQuote && c == ';') {
                String rest = sqlWithoutComments.substring(i + 1).trim();
                if (!rest.isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 是否为 COMMIT 语句。
     */
    public static boolean isCommit(String normalizedSql) {
        return normalizedSql != null && COMMIT_PATTERN.matcher(normalizedSql).matches();
    }

    /**
     * 是否为 ROLLBACK 语句。
     */
    public static boolean isRollback(String normalizedSql) {
        return normalizedSql != null && ROLLBACK_PATTERN.matcher(normalizedSql).matches();
    }

    /**
     * 是否为事务控制语句（COMMIT / ROLLBACK）。
     */
    public static boolean isTransactionControl(String normalizedSql) {
        return isCommit(normalizedSql) || isRollback(normalizedSql);
    }

    /**
     * 是否包含 MERGE INTO（项目规范禁止）。
     */
    public static boolean containsMergeInto(String sqlWithoutComments) {
        return Pattern.compile("\\bMERGE\\s+INTO\\b", Pattern.CASE_INSENSITIVE)
                .matcher(sqlWithoutComments).find();
    }
}
