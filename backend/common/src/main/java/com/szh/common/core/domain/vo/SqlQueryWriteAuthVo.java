package com.szh.common.core.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.Date;

/**
 * SQL 写权限授权状态 VO。
 */
@Data
@Schema(description = "SQL 写权限授权状态")
public class SqlQueryWriteAuthVo {

    /** 是否已授权写操作。 */
    @Schema(description = "是否已授权", example = "true")
    private Boolean authorized;

    /** 授权过期时间。 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Schema(description = "授权过期时间", example = "2026-06-14 15:30:00")
    private Date expireAt;

    /** 剩余有效秒数。 */
    @Schema(description = "剩余有效秒数", example = "1800")
    private Long remainingSeconds;
}
