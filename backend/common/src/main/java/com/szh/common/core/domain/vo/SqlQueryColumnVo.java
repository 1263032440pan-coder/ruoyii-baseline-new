package com.szh.common.core.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * SQL 查询工具列信息 VO。
 */
@Data
@Schema(description = "SQL 查询工具列信息")
public class SqlQueryColumnVo {

    /** 列名。 */
    @Schema(description = "列名", example = "config_key")
    private String columnName;

    /** 数据类型。 */
    @Schema(description = "数据类型", example = "varchar(100)")
    private String dataType;

    /** 字符长度。 */
    @Schema(description = "字符长度", example = "100")
    private Long dataLength;

    /** 数值精度。 */
    @Schema(description = "数值精度", example = "10")
    private Long dataPrecision;

    /** 数值小数位。 */
    @Schema(description = "数值小数位", example = "2")
    private Long dataScale;

    /** 列顺序。 */
    @Schema(description = "列顺序", example = "1")
    private Integer columnId;

    /** 是否可空：Y/N。 */
    @Schema(description = "是否可空", example = "N")
    private String nullable;

    /** 列注释。 */
    @Schema(description = "列注释", example = "参数键名")
    private String columnComment;

    /** 是否主键列（用于结果集网格编辑定位行）。 */
    @Schema(description = "是否主键列", example = "true")
    private Boolean primaryKey;
}
