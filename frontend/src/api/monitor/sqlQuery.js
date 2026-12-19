import request from '@/utils/request'

/** 查询数据源预览信息。 */
export function previewSqlQuery() {
  return request({
    url: '/monitor/sqlQuery/preview',
    method: 'get'
  })
}

/** 查询全部表清单。 */
export function listSqlQueryTables() {
  return request({
    url: '/monitor/sqlQuery/tables',
    method: 'get'
  })
}

/** 查询指定表列信息。 */
export function listSqlQueryColumns(tableName) {
  return request({
    url: '/monitor/sqlQuery/columns/' + encodeURIComponent(tableName),
    method: 'get'
  })
}

/** 查询指定表结构设计（列编辑）。 */
export function getSqlQueryTableDesign(tableName) {
  return request({
    url: '/monitor/sqlQuery/design/' + encodeURIComponent(tableName),
    method: 'get'
  })
}

/** 导出指定表 DDL 脚本。 */
export function exportSqlQueryTableDdl(tableName) {
  return request({
    url: '/monitor/sqlQuery/ddl/' + encodeURIComponent(tableName),
    method: 'get'
  })
}

/** 写权限授权。 */
export function authorizeSqlQueryWrite(data) {
  return request({
    url: '/monitor/sqlQuery/authorize-write',
    method: 'post',
    data
  })
}

/** 查询写权限状态。 */
export function getSqlQueryWriteAuthStatus() {
  return request({
    url: '/monitor/sqlQuery/write-auth/status',
    method: 'get'
  })
}

/** 执行 SQL。 */
export function executeSqlQuery(data) {
  return request({
    url: '/monitor/sqlQuery/execute',
    method: 'post',
    data
  })
}

/** 查询事务状态。 */
export function getSqlQueryTransactionStatus() {
  return request({
    url: '/monitor/sqlQuery/transaction/status',
    method: 'get'
  })
}

/** 提交事务。 */
export function commitSqlQueryTransaction() {
  return request({
    url: '/monitor/sqlQuery/commit',
    method: 'post'
  })
}

/** 回滚事务。 */
export function rollbackSqlQueryTransaction() {
  return request({
    url: '/monitor/sqlQuery/rollback',
    method: 'post'
  })
}
