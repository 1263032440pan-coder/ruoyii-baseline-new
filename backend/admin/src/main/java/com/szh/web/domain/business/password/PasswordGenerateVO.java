package com.szh.web.domain.business.password;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.io.Serializable;

@Getter
@AllArgsConstructor
@Schema(description = "密码生成/加密结果（出参 VO）")
public class PasswordGenerateVO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "明文密码")
    private final String plainPassword;

    @Schema(description = "BCrypt 加密后的密码")
    private final String encryptedPassword;
}
