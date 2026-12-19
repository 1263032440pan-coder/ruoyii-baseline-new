-- 运维（YW）角色：接口日志 + 数据库工具菜单、权限及默认运维账号
-- 可重复执行。仅 yw 运维角色可访问，admin 超级管理员亦不可访问。

drop table if exists sys_api_log;
create table sys_api_log
(
    log_id           bigint      not null auto_increment comment '主键',
    request_uri      varchar(512) default '' comment '请求URI（含context-path），不含域名',
    http_method      varchar(16) default '' comment 'HTTP方法',
    request_param    mediumtext comment '请求入参汇总(JSON)：queryString、parameters、body',
    response_body    mediumtext comment '响应体（非文本响应可能省略）',
    http_status      int         default 0 comment 'HTTP状态码',
    status           tinyint     default 0 comment '调用状态（0正常 1异常）',
    error_msg        varchar(2000) default '' comment '异常摘要',
    oper_name        varchar(64) default '' comment '登录用户名（匿名为空）',
    oper_ip          varchar(128) default '' comment '客户端IP',
    cost_time        bigint      default 0 comment '服务端耗时毫秒',
    oper_time        datetime comment '写入时间',
    primary key (log_id),
    key idx_sys_api_log_ot (oper_time),
    key idx_sys_api_log_uri (request_uri(191))
) engine = innodb
  auto_increment = 1 comment = '全局接口调试日志';


drop table if exists sys_third_api_log;
create table sys_third_api_log
(
    log_id           bigint       not null auto_increment comment '主键',
    provider_code    varchar(64)  default '' comment '第三方标识/渠道编码',
    api_alias        varchar(128) default '' comment '内部命名，便于检索',
    request_url      varchar(1024) default '' comment '完整请求URL（可含查询串）',
    http_method      varchar(16)  default '' comment 'HTTP方法',
    request_headers  mediumtext comment '请求头（可选）',
    request_body     mediumtext comment '请求体',
    response_body    mediumtext comment '响应体',
    http_status      int default 0 comment 'HTTP状态码',
    status           tinyint default 0 comment '调用状态（0成功 1失败）',
    error_msg        varchar(2000) default '' comment '失败原因摘要',
    biz_trace        varchar(128) default '' comment '业务侧追踪号（可选）',
    cost_time        bigint default 0 comment '耗时毫秒',
    invoke_time      datetime comment '调用时间',
    primary key (log_id),
    key idx_third_invoke (invoke_time),
    key idx_third_provider (provider_code)
) engine = innodb
  auto_increment = 1 comment = '第三方接口调用日志';


insert into sys_config (config_name, config_key, config_value, config_type, create_by, create_time, remark)
values ('全局接口调试日志入库开关',
        'sys.api.log.enabled',
        'false',
        'Y',
        'admin',
        sysdate(),
        'true 时将所有 HTTP 接口的 URI、入参、出参与耗时异步写入 sys_api_log；生产按需开启便于排查'),

       ('第三方接口日志入库开关',
        'sys.third.api.log.enabled',
        'false',
        'Y',
        'admin',
        sysdate(),
        'true 时将通过 ThirdApiLogRecorder 提交的第三方调用详情异步写入 sys_third_api_log；业务按需调用 Recorder 不打断主流程');

-- ----------------------------
-- 1、运维角色
-- ----------------------------
INSERT INTO sys_role (
    role_id, role_name, role_key, role_sort, data_scope,
    menu_check_strictly, dept_check_strictly, status, del_flag,
    create_by, create_time, remark
)
SELECT
    100, '运维', 'yw', 3, '1',
    1, 1, '0', '0',
    'admin', NOW(), '运维专用角色：接口日志、数据库工具'
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM sys_role WHERE role_key = 'yw'
);

SET @yw_role_id := (
    SELECT MIN(role_id) FROM sys_role WHERE role_key = 'yw'
);

-- ----------------------------
-- 2、默认运维用户 yw（密码：mDFq=R3WyMP2gbkt）
-- ----------------------------
INSERT INTO sys_user (
    user_id, dept_id, user_name, nick_name, user_type, email, phonenumber,
    sex, avatar, password, status, del_flag, login_ip, login_date,
    pwd_update_date, create_by, create_time, remark
)
SELECT
    100, 107, 'yw', '运维', '00', 'yw@local', '',
    '0', '',
    '$2a$10$7fUZK6ajQmlXJcYLIkjiA.vOa3y8ropHrWpRUOTgQs7zjqfvaKQEu',
    '0', '0', '127.0.0.1', NOW(),
    NOW(), 'admin', NOW(), '默认运维账号，仅拥有运维角色权限'
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM sys_user WHERE user_name = 'yw'
);

SET @yw_user_id := (
    SELECT MIN(user_id) FROM sys_user WHERE user_name = 'yw'
);

INSERT INTO sys_user_role (user_id, role_id)
SELECT @yw_user_id, @yw_role_id
FROM DUAL
WHERE @yw_user_id IS NOT NULL
  AND @yw_role_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM sys_user_role
      WHERE user_id = @yw_user_id AND role_id = @yw_role_id
  );

-- ----------------------------
-- 3、菜单：接口日志
-- ----------------------------
SET @monitor_parent_id := (
    SELECT MIN(menu_id)
    FROM sys_menu
    WHERE path = 'monitor'
      AND menu_type = 'M'
      AND status = '0'
);

INSERT INTO sys_menu (
    menu_name, parent_id, order_num, path, component, query, route_name,
    is_frame, is_cache, menu_type, visible, status, perms, icon,
    create_by, create_time, remark
)
SELECT
    '接口日志', @monitor_parent_id, 9, 'apiLog', 'monitor/apiLog/index', NULL, '',
    1, 0, 'C', '0', '0', 'monitor:apiLog:list', 'log',
    'admin', NOW(), '统一 API 接口日志查询，仅运维角色可访问'
FROM DUAL
WHERE @monitor_parent_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM sys_menu
      WHERE perms = 'monitor:apiLog:list' AND menu_type = 'C'
  );

SET @api_log_menu_id := (
    SELECT MIN(menu_id) FROM sys_menu
    WHERE perms = 'monitor:apiLog:list' AND menu_type = 'C'
);

INSERT INTO sys_menu (
    menu_name, parent_id, order_num, path, component, query, route_name,
    is_frame, is_cache, menu_type, visible, status, perms, icon,
    create_by, create_time, remark
)
SELECT '接口日志查询', @api_log_menu_id, 1, '#', '', NULL, '',
    1, 0, 'F', '0', '0', 'monitor:apiLog:query', '#',
    'admin', NOW(), ''
FROM DUAL
WHERE @api_log_menu_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM sys_menu
      WHERE perms = 'monitor:apiLog:query' AND menu_type = 'F'
  );

INSERT INTO sys_menu (
    menu_name, parent_id, order_num, path, component, query, route_name,
    is_frame, is_cache, menu_type, visible, status, perms, icon,
    create_by, create_time, remark
)
SELECT '接口日志删除', @api_log_menu_id, 2, '#', '', NULL, '',
    1, 0, 'F', '0', '0', 'monitor:apiLog:remove', '#',
    'admin', NOW(), ''
FROM DUAL
WHERE @api_log_menu_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM sys_menu
      WHERE perms = 'monitor:apiLog:remove' AND menu_type = 'F'
  );

-- ----------------------------
-- 4、菜单：数据库工具
-- ----------------------------
INSERT INTO sys_menu (
    menu_name, parent_id, order_num, path, component, query, route_name,
    is_frame, is_cache, menu_type, visible, status, perms, icon,
    create_by, create_time, remark
)
SELECT
    '数据库工具', @monitor_parent_id, 8, 'sqlQuery', 'monitor/sqlQuery/index', NULL, '',
    1, 0, 'C', '0', '0', 'monitor:sqlQuery:list', 'search',
    'admin', NOW(), 'SQL 操作工具，仅运维角色可访问，写操作需密码授权'
FROM DUAL
WHERE @monitor_parent_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM sys_menu
      WHERE perms = 'monitor:sqlQuery:list' AND menu_type = 'C'
  );

SET @sql_query_menu_id := (
    SELECT MIN(menu_id) FROM sys_menu
    WHERE perms = 'monitor:sqlQuery:list' AND menu_type = 'C'
);

INSERT INTO sys_menu (
    menu_name, parent_id, order_num, path, component, query, route_name,
    is_frame, is_cache, menu_type, visible, status, perms, icon,
    create_by, create_time, remark
)
SELECT '执行SQL', @sql_query_menu_id, 1, '#', '', NULL, '',
    1, 0, 'F', '0', '0', 'monitor:sqlQuery:execute', '#',
    'admin', NOW(), ''
FROM DUAL
WHERE @sql_query_menu_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM sys_menu
      WHERE perms = 'monitor:sqlQuery:execute' AND menu_type = 'F'
  );

INSERT INTO sys_menu (
    menu_name, parent_id, order_num, path, component, query, route_name,
    is_frame, is_cache, menu_type, visible, status, perms, icon,
    create_by, create_time, remark
)
SELECT '写权限授权', @sql_query_menu_id, 2, '#', '', NULL, '',
    1, 0, 'F', '0', '0', 'monitor:sqlQuery:write', '#',
    'admin', NOW(), ''
FROM DUAL
WHERE @sql_query_menu_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM sys_menu
      WHERE perms = 'monitor:sqlQuery:write' AND menu_type = 'F'
  );

-- ----------------------------
-- 5、撤销 admin 对上述菜单的授权
-- ----------------------------
UPDATE sys_menu
SET remark = '统一 API 接口日志查询，仅运维角色可访问'
WHERE perms = 'monitor:apiLog:list' AND menu_type = 'C';

UPDATE sys_menu
SET remark = 'SQL 操作工具，仅运维角色可访问，写操作需密码授权'
WHERE perms = 'monitor:sqlQuery:list' AND menu_type = 'C';

DELETE rm
FROM sys_role_menu rm
JOIN sys_role r ON r.role_id = rm.role_id
JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE r.role_key = 'admin'
  AND m.perms IN (
      'monitor:apiLog:list', 'monitor:apiLog:query', 'monitor:apiLog:remove',
      'monitor:sqlQuery:list', 'monitor:sqlQuery:execute', 'monitor:sqlQuery:write'
  );

-- ----------------------------
-- 6、仅授予 yw 运维角色（含系统监控目录以便路由展示）
-- ----------------------------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT @yw_role_id, m.menu_id
FROM sys_menu m
WHERE @yw_role_id IS NOT NULL
  AND m.status = '0'
  AND (
      (m.path = 'monitor' AND m.menu_type = 'M')
      OR m.perms IN (
          'monitor:apiLog:list', 'monitor:apiLog:query', 'monitor:apiLog:remove',
          'monitor:sqlQuery:list', 'monitor:sqlQuery:execute', 'monitor:sqlQuery:write'
      )
  )
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_menu rm
      WHERE rm.role_id = @yw_role_id AND rm.menu_id = m.menu_id
  );
