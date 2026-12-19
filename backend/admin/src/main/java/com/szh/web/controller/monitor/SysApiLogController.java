package com.szh.web.controller.monitor;

import com.szh.common.annotation.Log;
import com.szh.common.core.controller.BaseController;
import com.szh.common.core.domain.AjaxResult;
import com.szh.common.core.page.TableDataInfo;
import com.szh.common.enums.BusinessType;
import com.szh.system.domain.SysApiLog;
import com.szh.system.service.ISysApiLogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * API 接口日志记录。
 *
 * @author admin
 */
@RestController
@RequestMapping("/monitor/apiLog")
public class SysApiLogController extends BaseController {
    @Autowired
    private ISysApiLogService apiLogService;

    @PreAuthorize("@ss.hasOpsRole()")
    @GetMapping("/list")
    public TableDataInfo list(SysApiLog apiLog) {
        startPage();
        List<SysApiLog> list = apiLogService.selectApiLogList(apiLog);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasOpsRole()")
    @GetMapping("/{logId}")
    public AjaxResult getInfo(@PathVariable Long logId) {
        return success(apiLogService.selectApiLogById(logId));
    }

    @Log(title = "接口日志", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasOpsRole()")
    @DeleteMapping("/{logIds}")
    public AjaxResult remove(@PathVariable Long[] logIds) {
        return toAjax(apiLogService.deleteApiLogByIds(logIds));
    }

    @Log(title = "接口日志", businessType = BusinessType.CLEAN)
    @PreAuthorize("@ss.hasOpsRole()")
    @DeleteMapping("/clean")
    public AjaxResult clean() {
        apiLogService.cleanApiLog();
        return success();
    }
}
