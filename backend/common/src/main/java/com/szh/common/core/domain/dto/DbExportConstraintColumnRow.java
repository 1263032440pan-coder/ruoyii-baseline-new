package com.szh.common.core.domain.dto;

import lombok.Data;

/**
 * 约束列信息行（主键等）。
 */
@Data
public class DbExportConstraintColumnRow {

    /** 约束名。 */
    private String constraintName;

    /** 约束类型：P/U/R/C。 */
    private String constraintType;

    /** 列名。 */
    private String columnName;

    /** 列在约束中的顺序。 */
    private Integer position;
}
