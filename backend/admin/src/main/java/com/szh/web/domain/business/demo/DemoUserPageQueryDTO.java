package com.szh.web.domain.business.demo;

import com.szh.common.core.domain.dto.BaseDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * Demo 用户列表查询：继承 {@link BaseDTO} 获得分页排序字段，仅补充业务条件。
 *
 * @author admin
 */
@Getter
@Setter
@Schema(description = "Demo 用户列表查询（Query DTO）")
public class DemoUserPageQueryDTO extends BaseDTO {

    private static final long serialVersionUID = 1L;

    @Schema(description = "登录账号模糊匹配（Swagger 默认填 admin）", requiredMode = Schema.RequiredMode.NOT_REQUIRED, example = "admin", defaultValue = "admin")
    private String userName;
}
