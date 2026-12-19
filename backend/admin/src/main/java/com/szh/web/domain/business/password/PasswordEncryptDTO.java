package com.szh.web.domain.business.password;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;

@Getter
@Setter
@Schema(description = "密码加密请求（入参 DTO）")
public class PasswordEncryptDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotBlank(message = "password must not be blank")
    @Schema(description = "明文密码", requiredMode = Schema.RequiredMode.REQUIRED, example = "Test@123456")
    private String password;
}
