package com.szh.system.service.support;

import com.szh.common.utils.StringUtils;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;

/**
 * 数据源类型识别与 JDBC URL 脱敏工具。
 */
public final class DatasourceMetadataHelper {

    private DatasourceMetadataHelper() {
    }

    /**
     * 判断当前连接是否为 H2 驱动。
     */
    public static boolean isH2Driver(Connection connection) throws SQLException {
        String driverName = connection.getMetaData().getDriverName();
        return driverName != null && driverName.toUpperCase(Locale.ROOT).contains("H2");
    }

    /**
     * 解析数据源类型标签。
     */
    public static String resolveDatasourceType(String driverName) {
        String upper = driverName != null ? driverName.toUpperCase(Locale.ROOT) : "";
        if (upper.contains("MYSQL") || upper.contains("MARIADB")) {
            return "MySQL";
        }
        return "Other";
    }

    /**
     * JDBC URL 脱敏（隐藏 password 参数）。
     */
    public static String maskJdbcUrl(String jdbcUrl) {
        if (StringUtils.isEmpty(jdbcUrl)) {
            return "";
        }
        return jdbcUrl.replaceAll("(?i)(password=)[^&]*", "$1***");
    }
}
