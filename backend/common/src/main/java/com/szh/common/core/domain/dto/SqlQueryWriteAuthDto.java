package com.szh.common.core.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * SQL 写权限授权请求 DTO。
 */
@Data
@Schema(description = "SQL 写权限授权请求")
public class SqlQueryWriteAuthDto {

    /** 写权限授权密码。 */
    @NotBlank(message = "密码不能为空")
    @Schema(description = "写权限授权密码", requiredMode = Schema.RequiredMode.REQUIRED)
    private String password;
}
