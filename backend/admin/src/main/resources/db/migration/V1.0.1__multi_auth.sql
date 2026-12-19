-- ----------------------------
-- Phase 4: 多渠道认证扩展迁移（不修改 sys_user 表结构）
-- ----------------------------

-- 1. 多渠道/第三方身份绑定表
create table if not exists sys_user_auth
(
    auth_id     bigint(20)   not null auto_increment comment '主键ID',
    user_id     bigint(20)   not null comment '关联 sys_user.user_id',
    channel     varchar(32)  not null comment '认证渠道（wechat-mp/sms/email 等）',
    app_key     varchar(64)  not null default 'default' comment '应用标识',
    open_id     varchar(128) not null comment '渠道主体唯一标识',
    union_id    varchar(128) default null comment '开放平台联合ID',
    nickname    varchar(100) default null comment '渠道昵称',
    avatar      varchar(500) default null comment '渠道头像',
    raw_json    text         comment '渠道原始扩展属性JSON',
    bind_time   datetime     default current_timestamp comment '绑定时间',
    create_time datetime     default current_timestamp comment '创建时间',
    update_time datetime     default current_timestamp on update current_timestamp comment '更新时间',
    primary key (auth_id),
    unique key uk_channel_app_open (channel, app_key, open_id),
    key idx_user_id (user_id),
    key idx_union_id (channel, union_id)
) engine = innodb comment = '多渠道认证身份绑定表';

-- 2. 幂等保障默认外部部门存在（适配 SysUser.deptId @NotNull 约束）
create table if not exists sys_dept
(
    dept_id     bigint(20)  not null auto_increment comment '部门id',
    parent_id   bigint(20)  default 0 comment '父部门id',
    ancestors   varchar(50) default '' comment '祖级列表',
    dept_name   varchar(30) default '' comment '部门名称',
    order_num   int(4)      default 0 comment '显示顺序',
    leader      varchar(20) default null comment '负责人',
    phone       varchar(11) default null comment '联系电话',
    email       varchar(50) default null comment '邮箱',
    status      char(1)     default '0' comment '部门状态（0正常 1停用）',
    del_flag    char(1)     default '0' comment '删除标志（0代表存在 2代表删除）',
    create_by   varchar(64) default '' comment '创建者',
    create_time datetime    comment '创建时间',
    update_by   varchar(64) default '' comment '更新者',
    update_time datetime    comment '更新时间',
    primary key (dept_id)
) engine = innodb auto_increment = 201 comment = '部门表';

insert ignore into sys_dept (
    dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email,
    status, del_flag, create_by, create_time, update_by, update_time
) values (
    200, 100, '0,100', '外部注册用户', 99, 'system', null, null,
    '0', '0', 'system', sysdate(), '', null
);

-- 3. 幂等插入默认外部普通角色（无后台管理菜单及 /doc.html 权限）
insert ignore into sys_role (
    role_id, role_name, role_key, role_sort, data_scope,
    menu_check_strictly, dept_check_strictly, status, del_flag,
    create_by, create_time, update_by, update_time, remark
) values (
    200, '外部注册用户', 'external_user', 99, '5',
    1, 1, '0', '0',
    'system', sysdate(), '', null, '多渠道认证默认外部角色'
);

-- 4. 幂等扩展 sys_logininfor.login_channel 字段
set @col_exists := (
    select count(1)
    from information_schema.COLUMNS
    where TABLE_SCHEMA = database()
      and TABLE_NAME = 'sys_logininfor'
      and COLUMN_NAME = 'login_channel'
);
set @ddl_stmt := if(
    @col_exists = 0,
    'alter table sys_logininfor add column login_channel varchar(32) default ''password'' comment ''登录渠道'' after msg',
    'select 1'
);
prepare stmt from @ddl_stmt;
execute stmt;
deallocate prepare stmt;
