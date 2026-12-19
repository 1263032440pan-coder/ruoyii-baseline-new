package com.szh.common.core.domain.dto;

import lombok.Data;

/**
 * 索引列信息行。
 */
@Data
public class DbExportIndexColumnRow {

    /** 索引名。 */
    private String indexName;

    /** 列名。 */
    private String columnName;

    /** 列顺序。 */
    private Integer columnPosition;

    /** 是否唯一索引：UNIQUE/NONUNIQUE。 */
    private String uniqueness;
}
