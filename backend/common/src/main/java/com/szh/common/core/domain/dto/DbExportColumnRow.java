package com.szh.common.core.domain.dto;

import lombok.Data;

/**
 * 数据字典列定义行。
 */
@Data
public class DbExportColumnRow {

    /** 列名。 */
    private String columnName;

    /** 数据类型。 */
    private String dataType;

    /** 字符长度。 */
    private Long dataLength;

    /** 数值精度。 */
    private Long dataPrecision;

    /** 数值小数位。 */
    private Long dataScale;

    /** 是否可空：Y/N。 */
    private String nullable;

    /** 默认值表达式。 */
    private String dataDefault;

    /** 列顺序。 */
    private Integer columnId;

    /** 列注释。 */
    private String columnComment;
}
