package com.szh.framework.security.multiauth;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 宿主侧多渠道注册默认归属配置（部门与普通外部角色）。
 */
@Component
@ConfigurationProperties(prefix = "platform.multi-auth")
public class RuoyiMultiAuthProperties {

    /**
     * 新注册外部用户默认归属部门 ID（满足 SysUser.deptId @NotNull 约束）
     */
    private Long defaultDeptId = 200L;

    /**
     * 新注册外部用户默认赋予的角色 ID 列表
     */
    private List<Long> defaultRoleIds = new ArrayList<>(List.of(200L));

    public Long getDefaultDeptId() {
        return defaultDeptId;
    }

    public void setDefaultDeptId(Long defaultDeptId) {
        this.defaultDeptId = defaultDeptId;
    }

    public List<Long> getDefaultRoleIds() {
        return defaultRoleIds;
    }

    public void setDefaultRoleIds(List<Long> defaultRoleIds) {
        this.defaultRoleIds = defaultRoleIds != null ? defaultRoleIds : new ArrayList<>();
    }
}
