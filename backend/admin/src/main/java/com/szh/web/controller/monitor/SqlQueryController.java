package com.szh.web.controller.monitor;

import com.szh.common.annotation.Log;
import com.szh.common.core.controller.BaseController;
import com.szh.common.core.domain.AjaxResult;
import com.szh.common.core.domain.dto.SqlQueryExecuteDto;
import com.szh.common.core.domain.dto.SqlQueryWriteAuthDto;
import com.szh.common.core.domain.vo.SqlQueryColumnVo;
import com.szh.common.core.domain.vo.SqlQueryPreviewVo;
import com.szh.common.core.domain.vo.SqlQueryResultVo;
import com.szh.common.core.domain.vo.SqlQueryTableDesignVo;
import com.szh.common.core.domain.vo.SqlQueryTableDdlVo;
import com.szh.common.core.domain.vo.SqlQueryTableVo;
import com.szh.common.core.domain.vo.SqlQueryTransactionStatusVo;
import com.szh.common.core.domain.vo.SqlQueryWriteAuthVo;
import com.szh.common.enums.BusinessType;
import com.szh.system.service.ISqlQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 数据库 SQL 查询 Controller（仅 admin 可访问）。
 *
 * <p>用途：在当前应用 MySQL 数据源上执行 SQL 查询与受控写操作。</p>
 *
 * <p>调用链路：前端 monitor/sqlQuery -> /monitor/sqlQuery/* -> SqlQueryService -> JDBC 会话。</p>
 *
 * <p>易错点：写操作需先 authorize-write；默认 manual commit，需 COMMIT 或点提交；SELECT 默认最多 100 行（页面可调）。</p>
 *
 * <p>请求示例（查询）：POST /monitor/sqlQuery/execute
 * {"sql":"SELECT config_key, config_value FROM sys_config LIMIT 10","maxRows":100}</p>
 *
 * <p>响应示例：{"code":200,"data":{"sqlType":"QUERY","rowCount":10,"transactionPending":false,...}}</p>
 */
@Tag(name = "数据库SQL查询", description = "Admin 专用 MySQL 查询工具")
@RestController
@RequestMapping("/monitor/sqlQuery")
public class SqlQueryController extends BaseController {

    @Autowired
    private ISqlQueryService sqlQueryService;

    /**
     * 查询当前数据源预览信息。
     */
    @Operation(summary = "数据源预览", description = "返回当前连接的数据源类型、schema、表数量、行数限制等，仅 admin 可访问")
    @ApiResponse(responseCode = "200", description = "成功",
            content = @Content(schema = @Schema(implementation = SqlQueryPreviewVo.class)))
    @PreAuthorize("@ss.hasOpsRole()")
    @GetMapping("/preview")
    public AjaxResult preview() {
        return success(sqlQueryService.preview());
    }

    /**
     * 查询全部表清单。
     */
    @Operation(summary = "表清单", description = "返回当前 schema 下全部表名及注释，仅 admin 可访问")
    @ApiResponse(responseCode = "200", description = "成功")
    @PreAuthorize("@ss.hasOpsRole()")
    @GetMapping("/tables")
    public AjaxResult listTables() {
        List<SqlQueryTableVo> tables = sqlQueryService.listTables();
        return success(tables);
    }

    /**
     * 查询指定表的列信息。
     */
    @Operation(summary = "列信息", description = "返回指定表的列名、类型、注释，仅 admin 可访问")
    @ApiResponse(responseCode = "200", description = "成功")
    @Parameter(name = "tableName", description = "表名", example = "sys_config", required = true)
    @PreAuthorize("@ss.hasOpsRole()")
    @GetMapping("/columns/{tableName}")
    public AjaxResult listColumns(@PathVariable("tableName") String tableName) {
        List<SqlQueryColumnVo> columns = sqlQueryService.listColumns(tableName);
        return success(columns);
    }

    /**
     * 查询指定表结构设计信息（Navicat 风格列编辑）。
     */
    @Operation(summary = "表结构设计", description = "返回列名、类型、可空、主键、注释及主键约束名，仅 admin 可访问")
    @ApiResponse(responseCode = "200", description = "成功",
            content = @Content(schema = @Schema(implementation = SqlQueryTableDesignVo.class)))
    @Parameter(name = "tableName", description = "表名", example = "sys_config", required = true)
    @PreAuthorize("@ss.hasOpsRole()")
    @GetMapping("/design/{tableName}")
    public AjaxResult getTableDesign(@PathVariable("tableName") String tableName) {
        SqlQueryTableDesignVo design = sqlQueryService.getTableDesign(tableName);
        return success(design);
    }

    /**
     * 导出指定表的 DDL 脚本。
     */
    @Operation(summary = "导出表DDL", description = "返回指定表的 MySQL CREATE TABLE + 注释 + 索引脚本，仅 admin 可访问")
    @ApiResponse(responseCode = "200", description = "成功",
            content = @Content(schema = @Schema(implementation = SqlQueryTableDdlVo.class)))
    @Parameter(name = "tableName", description = "表名", example = "sys_config", required = true)
    @PreAuthorize("@ss.hasOpsRole()")
    @GetMapping("/ddl/{tableName}")
    public AjaxResult exportTableDdl(@PathVariable("tableName") String tableName) {
        SqlQueryTableDdlVo ddl = sqlQueryService.exportTableDdl(tableName);
        return success(ddl);
    }

    /**
     * 写权限密码授权。
     */
    @Operation(summary = "写权限授权", description = "输入写权限密码后，可在有效期内执行非 SELECT SQL，仅 admin 可访问")
    @ApiResponse(responseCode = "200", description = "成功",
            content = @Content(schema = @Schema(implementation = SqlQueryWriteAuthVo.class)))
    @Log(title = "SQL写权限授权", businessType = BusinessType.GRANT)
    @PreAuthorize("@ss.hasOpsRole()")
    @PostMapping("/authorize-write")
    public AjaxResult authorizeWrite(@RequestBody @Validated SqlQueryWriteAuthDto request) {
        SqlQueryWriteAuthVo vo = sqlQueryService.authorizeWrite(request, getUsername());
        return success(vo);
    }

    /**
     * 查询写权限授权状态。
     */
    @Operation(summary = "写权限状态", description = "查询当前用户写权限是否有效及剩余时间，仅 admin 可访问")
    @ApiResponse(responseCode = "200", description = "成功",
            content = @Content(schema = @Schema(implementation = SqlQueryWriteAuthVo.class)))
    @PreAuthorize("@ss.hasOpsRole()")
    @GetMapping("/write-auth/status")
    public AjaxResult writeAuthStatus() {
        return success(sqlQueryService.getWriteAuthStatus(getUsername()));
    }

    /**
     * 查询 JDBC 会话事务状态。
     */
    @Operation(summary = "事务状态", description = "查询当前用户 SQL 会话是否存在未提交变更及空闲剩余时间，仅 admin 可访问")
    @ApiResponse(responseCode = "200", description = "成功",
            content = @Content(schema = @Schema(implementation = SqlQueryTransactionStatusVo.class)))
    @PreAuthorize("@ss.hasOpsRole()")
    @GetMapping("/transaction/status")
    public AjaxResult transactionStatus() {
        return success(sqlQueryService.getTransactionStatus(getUsername()));
    }

    /**
     * 提交当前 JDBC 会话事务。
     */
    @Operation(summary = "提交事务", description = "提交当前用户 SQL 会话中未提交的 DML 变更，需写权限授权，仅 admin 可访问")
    @ApiResponse(responseCode = "200", description = "成功",
            content = @Content(schema = @Schema(implementation = SqlQueryResultVo.class)))
    @Log(title = "SQL事务提交", businessType = BusinessType.OTHER)
    @PreAuthorize("@ss.hasOpsRole()")
    @PostMapping("/commit")
    public AjaxResult commit() {
        SqlQueryResultVo result = sqlQueryService.commit(getUsername());
        return success(result);
    }

    /**
     * 回滚当前 JDBC 会话事务。
     */
    @Operation(summary = "回滚事务", description = "回滚当前用户 SQL 会话中未提交的变更，仅 admin 可访问")
    @ApiResponse(responseCode = "200", description = "成功",
            content = @Content(schema = @Schema(implementation = SqlQueryResultVo.class)))
    @Log(title = "SQL事务回滚", businessType = BusinessType.OTHER)
    @PreAuthorize("@ss.hasOpsRole()")
    @PostMapping("/rollback")
    public AjaxResult rollback() {
        SqlQueryResultVo result = sqlQueryService.rollback(getUsername());
        return success(result);
    }

    /**
     * 执行 SQL 语句。
     */
    @Operation(summary = "执行SQL", description = "执行单条或多条 SQL（分号分隔，共用 JDBC 会话）；写操作需先授权；默认不自动提交，仅 admin 可访问")
    @ApiResponse(responseCode = "200", description = "成功",
            content = @Content(schema = @Schema(implementation = SqlQueryResultVo.class)))
    @Log(title = "SQL查询执行", businessType = BusinessType.OTHER)
    @PreAuthorize("@ss.hasOpsRole()")
    @PostMapping("/execute")
    public AjaxResult execute(@RequestBody @Validated SqlQueryExecuteDto request) {
        SqlQueryResultVo result = sqlQueryService.execute(request, getUsername());
        return success(result);
    }
}
