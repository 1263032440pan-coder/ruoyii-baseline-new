package com.szh.web.controller.business;

import com.szh.common.constant.UserConstants;
import com.szh.common.core.controller.BaseController;
import com.szh.common.core.domain.AjaxResult;
import com.szh.common.core.domain.entity.SysUser;
import com.szh.common.core.page.TableDataInfo;
import com.szh.common.core.redis.RedisCache;
import com.szh.common.utils.DateUtils;
import com.szh.common.utils.SecurityUtils;
import com.szh.common.utils.StringUtils;
import com.szh.common.utils.password.PasswordStrengthUtils;
import com.szh.system.service.ISysUserService;
import com.szh.web.domain.business.demo.DemoUserCreateDTO;
import com.szh.web.domain.business.demo.DemoUserPageQueryDTO;
import com.szh.web.domain.business.demo.DemoUserUpdateDTO;
import com.szh.web.domain.business.demo.DemoUserVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Demo 模块示例：数据源为数据库表 sys_user，分页封装与 {@code /system/user} 对齐。
 *
 * @author admin
 */
@Tag(name = "Demo ")
@Validated
@RestController
@RequestMapping("/demo/user")
public class DemoController extends BaseController {

    private final ISysUserService userService;
    private final RedisCache redisCache;

    public DemoController(ISysUserService userService, RedisCache redisCache) {
        this.userService = userService;
        this.redisCache = redisCache;
    }

    @Operation(summary = "分页查询用户列表")
    @GetMapping("/list")
    public TableDataInfo<DemoUserVO> list(DemoUserPageQueryDTO query) {
        SysUser condition = new SysUser();
        if (query != null && StringUtils.isNotEmpty(query.getUserName())) {
            condition.setUserName(query.getUserName());
        }
        startPage();
        List<SysUser> rows = userService.selectUserList(condition);
        return getDataTable(rows, this::toVo);
    }

    @Operation(summary = "用户详情")
    @Parameters({
            @Parameter(name = "userId", in = ParameterIn.PATH, schema = @Schema(defaultValue = "1", example = "1", type = "integer", format = "int64"))
    })
    @GetMapping("/{userId}")
    public AjaxResult<DemoUserVO> getUser(@PathVariable Long userId) {
        SysUser user = userService.selectUserById(userId);
        if (user == null) {
            return AjaxResult.error("用户不存在");
        }
        return AjaxResult.success(toVo(user));
    }

    @Operation(summary = "新增用户（入库 sys_user）")
    @PostMapping("/save")
    public AjaxResult<Void> save(@Valid @RequestBody DemoUserCreateDTO dto) {
        String createPwdReason = PasswordStrengthUtils.validatePassword(dto.getPassword(), dto.getUserName());
        if (createPwdReason != null) {
            return AjaxResult.error(createPwdReason);
        }
        SysUser user = new SysUser();
        user.setUserName(dto.getUserName());
        user.setNickName(StringUtils.isNotEmpty(dto.getNickName()) ? dto.getNickName() : dto.getUserName());
        user.setPassword(SecurityUtils.encryptPassword(dto.getPassword()));
        if (dto.getPhonenumber() != null && !dto.getPhonenumber().isEmpty()) {
            user.setPhonenumber(dto.getPhonenumber());
        }
        if (dto.getDeptId() != null && dto.getDeptId() != 0L) {
            user.setDeptId(dto.getDeptId());
        }
        user.setSex("2");
        user.setStatus(UserConstants.NORMAL);
        user.setPwdUpdateDate(DateUtils.getNowDate());
        user.setCreateBy(getUsername());

        if (!userService.checkUserNameUnique(user)) {
            return AjaxResult.error("账号已存在");
        }
        if (StringUtils.isNotBlank(dto.getPhonenumber()) && !userService.checkPhoneUnique(user)) {
            return AjaxResult.error("手机号已存在");
        }
        return userService.insertUser(user) > 0 ? AjaxResult.<Void>success() : AjaxResult.error();
    }

    @Operation(summary = "更新用户昵称/手机号/可选密码（不重置角色绑定）")
    @PutMapping("/update")
    public AjaxResult<Void> update(@Valid @RequestBody DemoUserUpdateDTO dto) {
        SysUser exist = userService.selectUserById(dto.getUserId());
        if (exist == null) {
            return AjaxResult.error("用户不存在");
        }
        if (StringUtils.isNotBlank(dto.getPhonenumber())) {
            SysUser uniqPhone = new SysUser();
            uniqPhone.setUserId(exist.getUserId());
            uniqPhone.setPhonenumber(dto.getPhonenumber());
            if (!userService.checkPhoneUnique(uniqPhone)) {
                return AjaxResult.error("手机号已被占用");
            }
            exist.setPhonenumber(dto.getPhonenumber());
        }
        if (StringUtils.isNotBlank(dto.getNickName())) {
            exist.setNickName(dto.getNickName());
        }
        if (StringUtils.isNotBlank(dto.getPassword())) {
            String updatePwdReason = PasswordStrengthUtils.validatePassword(dto.getPassword(), exist.getUserName());
            if (updatePwdReason != null) {
                return AjaxResult.error(updatePwdReason);
            }
            exist.setPassword(SecurityUtils.encryptPassword(dto.getPassword()));
            exist.setPwdUpdateDate(DateUtils.getNowDate());
        }
        exist.setUpdateBy(getUsername());
        return userService.updateUserProfile(exist) > 0 ? AjaxResult.<Void>success() : AjaxResult.error();
    }

    @Operation(summary = "逻辑删除用户")
    @Parameters({
            @Parameter(name = "userId", in = ParameterIn.PATH, schema = @Schema(defaultValue = "2", example = "2", type = "integer", format = "int64"))
    })
    @DeleteMapping("/{userId}")
    public AjaxResult<Void> remove(@PathVariable Long userId) {
        if (SecurityUtils.isAdmin(userId)) {
            return AjaxResult.error("不允许操作超级管理员账号");
        }
        if (Objects.equals(userId, getUserId())) {
            return AjaxResult.error("不能删除当前登录用户");
        }
        return userService.deleteUserById(userId) > 0 ? AjaxResult.<Void>success() : AjaxResult.error();
    }

    @Operation(summary = "Redis隐式前缀验证-保存key")
    @PostMapping("/redis-prefix/save")
    public AjaxResult<Void> saveRedisPrefixKey(
            @RequestParam(defaultValue = "test") String key,
            @RequestParam(required = false) String value,
            @RequestParam(defaultValue = "10") Integer timeoutMinutes) {
        String logicalKey = normalizeDemoRedisKey(key);
        String cacheValue = StringUtils.isBlank(value) ? "ok-" + System.currentTimeMillis() : value;
        int timeout = timeoutMinutes == null || timeoutMinutes <= 0 ? 10 : timeoutMinutes;

        redisCache.setCacheObject(logicalKey, cacheValue, timeout, TimeUnit.MINUTES);
        return AjaxResult.success();
    }

    @Operation(summary = "Redis隐式前缀验证-获取key")
    @GetMapping("/redis-prefix/get")
    public AjaxResult<String> getRedisPrefixKey(
            @RequestParam(defaultValue = "test") String key) {
        String logicalKey = normalizeDemoRedisKey(key);
        return AjaxResult.success(redisCache.getCacheObject(logicalKey));
    }

    private DemoUserVO toVo(SysUser u) {
        DemoUserVO vo = new DemoUserVO();
        vo.setUserId(u.getUserId());
        vo.setUserName(u.getUserName());
        vo.setNickName(u.getNickName());
        vo.setPhonenumber(u.getPhonenumber());
        return vo;
    }

    private String normalizeDemoRedisKey(String key) {
        return StringUtils.isBlank(key) ? "demo:redis-prefix:check" : key.trim();
    }
}
