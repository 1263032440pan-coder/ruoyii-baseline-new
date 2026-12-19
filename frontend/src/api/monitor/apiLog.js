import request from '@/utils/request'

// 查询接口日志列表
export function listApiLog(query) {
  return request({
    url: '/monitor/apiLog/list',
    method: 'get',
    params: query
  })
}

// 查询接口日志详细
export function getApiLog(logId) {
  return request({
    url: '/monitor/apiLog/' + logId,
    method: 'get'
  })
}

// 删除接口日志
export function delApiLog(logIds) {
  return request({
    url: '/monitor/apiLog/' + logIds,
    method: 'delete'
  })
}

// 清空接口日志
export function cleanApiLog() {
  return request({
    url: '/monitor/apiLog/clean',
    method: 'delete'
  })
}
