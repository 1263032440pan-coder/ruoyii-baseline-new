package com.szh.common.core.domain.dto;

import lombok.Data;

/**
 * 数据字典表清单行。
 */
@Data
public class DbExportTableRow {

    /** 表名。 */
    private String tableName;

    /** 表注释。 */
    private String tableComment;

    /** 估算行数（user_tables.num_rows，可能为空）。 */
    private Long numRows;
}
