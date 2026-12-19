package com.szh.web.domain.business.demo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;

/**
 * Demo 用户展示 VO（不包含密码）。
 *
 * @author admin
 */
@Getter
@Setter
@Schema(description = "Demo 用户信息（出参 VO）")
public class DemoUserVO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "用户ID")
    private Long userId;

    @Schema(description = "登录账号", example = "zhangsan")
    private String userName;

    @Schema(description = "用户昵称", example = "张三")
    private String nickName;

    @Schema(description = "手机号", example = "13800000000")
    private String phonenumber;
}
