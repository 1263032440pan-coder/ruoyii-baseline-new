package com.szh.framework.config.properties;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * HikariCP 配置属性
 *
 * @author admin
 */
@Configuration
public class HikariProperties {
    @Value("${spring.datasource.hikari.minimum-idle}")
    private int minimumIdle;

    @Value("${spring.datasource.hikari.maximum-pool-size}")
    private int maximumPoolSize;

    @Value("${spring.datasource.hikari.connection-timeout}")
    private long connectionTimeout;

    @Value("${spring.datasource.hikari.idle-timeout}")
    private long idleTimeout;

    @Value("${spring.datasource.hikari.max-lifetime}")
    private long maxLifetime;

    @Value("${spring.datasource.hikari.connection-test-query}")
    private String connectionTestQuery;

    public HikariDataSource dataSource(HikariDataSource datasource) {
        /** 配置最小空闲连接数 */
        datasource.setMinimumIdle(minimumIdle);

        /** 配置最大连接池数量 */
        datasource.setMaximumPoolSize(maximumPoolSize);

        /** 配置连接超时时间 */
        datasource.setConnectionTimeout(connectionTimeout);

        /** 配置空闲连接超时时间 */
        datasource.setIdleTimeout(idleTimeout);

        /** 配置连接最大存活时间 */
        datasource.setMaxLifetime(maxLifetime);

        /** 配置连接测试查询 */
        datasource.setConnectionTestQuery(connectionTestQuery);

        return datasource;
    }
}

