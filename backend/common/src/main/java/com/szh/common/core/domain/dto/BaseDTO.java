package com.szh.common.core.domain.dto;

import com.szh.common.core.page.TableSupport;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;

/**
 * 列表分页、排序等与若依一致的 QueryString 字段（参见 {@link TableSupport}）。
 * <p>
 * 需要分页/排序条件的业务 Query DTO 请继承该类；其它入参 VO 按需继承或直接定义。
 *
 * @author admin
 */
@Getter
@Setter
public abstract class BaseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 参见 {@link TableSupport#PAGE_NUM} */
    @Schema(description = "页码（与若依同名请求参数 pageNum）", example = "1", defaultValue = "1")
    private Integer pageNum;

    /** 参见 {@link TableSupport#PAGE_SIZE} */
    @Schema(description = "每页条数 pageSize", example = "10", defaultValue = "10")
    private Integer pageSize;

    /** 参见 {@link TableSupport#ORDER_BY_COLUMN} */
    @Schema(description = "排序列（驼峰字段名）orderByColumn", example = "userId", defaultValue = "userId")
    private String orderByColumn;

    /** 参见 {@link TableSupport#IS_ASC} */
    @Schema(description = "升序 asc / 倒序 desc，参数名 isAsc", example = "desc", defaultValue = "desc")
    private String isAsc;

    /** 参见 {@link TableSupport#REASONABLE} */
    @Schema(description = "合理化分页 reasonable", example = "true", defaultValue = "true")
    private String reasonable;
}
