package com.szh.common.core.page;

import io.swagger.v3.oas.annotations.media.Schema;

import java.io.Serializable;
import java.util.List;

/**
 * 表格分页数据对象
 *
 * @param <T> rows 列表元素类型；具体接口在 Controller 方法上声明为 {@code TableDataInfo<XxxVO>} 以便 Swagger 展示行元素结构
 * @author ruoyi
 */
@Schema(description = "分页列表统一返回：含总条数、当前页数据及状态码；rows 元素类型由泛型参数 T 决定")
public class TableDataInfo<T> implements Serializable
{
    private static final long serialVersionUID = 1L;

    /** 总记录数 */
    @Schema(description = "符合条件的总记录数", example = "100")
    private long total;

    /** 列表数据 */
    @Schema(description = "当前页数据列表")
    private List<T> rows;

    /** 消息状态码 */
    @Schema(description = "业务状态码，200 表示成功", example = "200")
    private int code;

    /** 消息内容 */
    @Schema(description = "提示信息")
    private String msg;

    /**
     * 表格数据对象
     */
    public TableDataInfo()
    {
    }

    /**
     * 分页
     *
     * @param list 列表数据
     * @param total 总记录数
     */
    @SuppressWarnings("unchecked")
    public TableDataInfo(List<? extends T> list, long total)
    {
        this.rows = (List<T>) list;
        this.total = total;
    }

    public long getTotal()
    {
        return total;
    }

    public void setTotal(long total)
    {
        this.total = total;
    }

    public List<T> getRows()
    {
        return rows;
    }

    @SuppressWarnings("unchecked")
    public void setRows(List<? extends T> rows)
    {
        this.rows = (List<T>) rows;
    }

    public int getCode()
    {
        return code;
    }

    public void setCode(int code)
    {
        this.code = code;
    }

    public String getMsg()
    {
        return msg;
    }

    public void setMsg(String msg)
    {
        this.msg = msg;
    }
}
