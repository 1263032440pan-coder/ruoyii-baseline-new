package com.szh.framework.config;

import com.szh.common.enums.DataSourceType;
import com.szh.common.utils.spring.SpringUtils;
import com.szh.framework.config.properties.HikariProperties;
import com.szh.framework.datasource.DynamicDataSource;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import javax.sql.DataSource;
import java.util.HashMap;
import java.util.Map;

/**
 * HikariCP 配置多数据源
 *
 * @author admin
 */
@Configuration
public class HikariConfig {
    @Bean
    @ConfigurationProperties("spring.datasource.hikari.master")
    public DataSource masterDataSource(HikariProperties hikariProperties) {
        HikariDataSource dataSource = new HikariDataSource();
        return hikariProperties.dataSource(dataSource);
    }

    @Bean
    @ConfigurationProperties("spring.datasource.hikari.slave")
    @ConditionalOnProperty(prefix = "spring.datasource.hikari.slave", name = "enabled", havingValue = "true")
    public DataSource slaveDataSource(HikariProperties hikariProperties) {
        HikariDataSource dataSource = new HikariDataSource();
        return hikariProperties.dataSource(dataSource);
    }

    @Bean(name = "dynamicDataSource")
    @Primary
    public DynamicDataSource dataSource(DataSource masterDataSource) {
        Map<Object, Object> targetDataSources = new HashMap<>();
        targetDataSources.put(DataSourceType.MASTER.name(), masterDataSource);
        setDataSource(targetDataSources, DataSourceType.SLAVE.name(), "slaveDataSource");
        return new DynamicDataSource(masterDataSource, targetDataSources);
    }

    /**
     * 设置数据源
     *
     * @param targetDataSources 备选数据源集合
     * @param sourceName        数据源名称
     * @param beanName          bean名称
     */
    public void setDataSource(Map<Object, Object> targetDataSources, String sourceName, String beanName) {
        try {
            DataSource dataSource = SpringUtils.getBean(beanName);
            targetDataSources.put(sourceName, dataSource);
        } catch (Exception e) {
        }
    }
}

