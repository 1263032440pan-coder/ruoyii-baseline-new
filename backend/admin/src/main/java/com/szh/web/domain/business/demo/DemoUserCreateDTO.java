package com.szh.web.domain.business.demo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;

/**
 * Demo：新增用户入参。
 *
 * @author admin
 */
@Getter
@Setter
@Schema(description = "新增 Demo 用户（入参 DTO）")
public class DemoUserCreateDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotBlank(message = "登录账号不能为空")
    @Schema(description = "登录账号", requiredMode = Schema.RequiredMode.REQUIRED, example = "zhangsan", defaultValue = "zhangsan")
    private String userName;

    @Schema(description = "用户昵称（可空则默认与账号相同）", example = "张三", defaultValue = "张三")
    private String nickName;

    @NotBlank(message = "初始密码不能为空")
    @Schema(description = "初始密码（入库前会使用系统加密算法处理）", requiredMode = Schema.RequiredMode.REQUIRED, example = "Test@123456", defaultValue = "Test@123456")
    private String password;

    @Schema(description = "手机号", example = "13800000000", defaultValue = "13800000000")
    private String phonenumber;

    @Schema(description = "部门 ID（可空则不写入）", example = "103", defaultValue = "103")
    private Long deptId;
}
