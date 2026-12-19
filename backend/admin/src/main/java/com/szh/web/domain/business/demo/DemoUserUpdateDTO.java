package com.szh.web.domain.business.demo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;

/**
 * Demo：修改用户基本信息入参。
 *
 * @author admin
 */
@Getter
@Setter
@Schema(description = "修改 Demo 用户（入参 DTO）")
public class DemoUserUpdateDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotNull(message = "用户ID不能为空")
    @Schema(description = "用户 ID", requiredMode = Schema.RequiredMode.REQUIRED, example = "2", defaultValue = "2")
    private Long userId;

    @Schema(description = "昵称", example = "演示昵称", defaultValue = "演示昵称")
    private String nickName;

    @Schema(description = "手机号", example = "13900000000", defaultValue = "13900000000")
    private String phonenumber;

    @Schema(description = "若填写则重置密码并已加密入库；空表示不改密码", example = "", defaultValue = "")
    private String password;
}
