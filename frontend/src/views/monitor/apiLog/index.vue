<template>
  <div class="app-container api-log-page">
    <el-form :model="queryParams" ref="queryRef" :inline="true" v-show="showSearch" label-width="80px">
      <el-form-item label="请求路径" prop="requestUri">
        <el-input
          v-model="queryParams.requestUri"
          placeholder="请输入请求路径"
          clearable
          style="width: 240px"
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="请求方式" prop="httpMethod">
        <el-select v-model="queryParams.httpMethod" placeholder="全部" clearable style="width: 140px">
          <el-option label="GET" value="GET" />
          <el-option label="POST" value="POST" />
          <el-option label="PUT" value="PUT" />
          <el-option label="DELETE" value="DELETE" />
          <el-option label="PATCH" value="PATCH" />
        </el-select>
      </el-form-item>
      <el-form-item label="操作人员" prop="operName">
        <el-input
          v-model="queryParams.operName"
          placeholder="请输入操作人员"
          clearable
          style="width: 180px"
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="请求时间" style="width: 308px">
        <el-date-picker
          v-model="dateRange"
          value-format="YYYY-MM-DD HH:mm:ss"
          type="daterange"
          range-separator="-"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          :default-time="[new Date(2000, 1, 1, 0, 0, 0), new Date(2000, 1, 1, 23, 59, 59)]"
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
        <el-button icon="Refresh" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-row :gutter="10" class="mb8">
      <el-col :span="1.5">
        <el-button
          type="danger"
          plain
          icon="Delete"
          :disabled="multiple"
          @click="handleDelete"
          v-hasPermi="['monitor:apiLog:remove']"
        >删除</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button
          type="danger"
          plain
          icon="Delete"
          @click="handleClean"
          v-hasPermi="['monitor:apiLog:remove']"
        >清空</el-button>
      </el-col>
      <right-toolbar v-model:showSearch="showSearch" @queryTable="getList" />
    </el-row>

    <div class="status-filter-bar">
      <el-radio-group v-model="statusTab" size="small" @change="handleStatusTabChange">
        <el-radio-button label="all">全部</el-radio-button>
        <el-radio-button label="0">成功</el-radio-button>
        <el-radio-button label="1">失败</el-radio-button>
      </el-radio-group>
    </div>

    <el-table
      v-loading="loading"
      :data="logList"
      highlight-current-row
      @row-click="handleRowClick"
      @selection-change="handleSelectionChange"
    >
      <el-table-column type="selection" width="50" align="center" />
      <el-table-column label="日志编号" prop="logId" width="100" align="center" />
      <el-table-column label="请求方式" prop="httpMethod" width="90" align="center">
        <template #default="{ row }">
          <el-tag :type="methodTagType(row.httpMethod)" size="small">{{ row.httpMethod }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="请求路径" prop="requestUri" min-width="260" show-overflow-tooltip />
      <el-table-column label="操作人员" prop="operName" width="130" align="center" show-overflow-tooltip />
      <el-table-column label="IP地址" prop="operIp" width="140" align="center" show-overflow-tooltip />
      <el-table-column label="HTTP" prop="httpStatus" width="80" align="center" />
      <el-table-column label="状态" prop="status" width="80" align="center">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'success' : 'danger'" size="small">
            {{ row.status === 0 ? '成功' : '失败' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="耗时(ms)" prop="costTime" width="100" align="center" />
      <el-table-column label="请求时间" prop="operTime" width="170" align="center" />
      <el-table-column label="操作" align="center" width="100" class-name="small-padding fixed-width">
        <template #default="{ row }">
          <el-button link type="primary" icon="View" @click.stop="openDetail(row)" v-hasPermi="['monitor:apiLog:query']">详细</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination
      v-show="total > 0"
      :total="total"
      v-model:page="queryParams.pageNum"
      v-model:limit="queryParams.pageSize"
      @pagination="getList"
    />

    <el-drawer
      v-model="detailVisible"
      :title="detailTitle"
      size="720px"
      append-to-body
      destroy-on-close
    >
      <template v-if="detail">
        <el-descriptions :column="2" border size="small" class="detail-desc">
          <el-descriptions-item label="日志编号">{{ detail.logId }}</el-descriptions-item>
          <el-descriptions-item label="请求方式">{{ detail.httpMethod }}</el-descriptions-item>
          <el-descriptions-item label="请求路径" :span="2">{{ detail.requestUri }}</el-descriptions-item>
          <el-descriptions-item label="操作人员">{{ detail.operName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="IP地址">{{ detail.operIp || '-' }}</el-descriptions-item>
          <el-descriptions-item label="HTTP状态">{{ detail.httpStatus }}</el-descriptions-item>
          <el-descriptions-item label="业务状态">
            <el-tag :type="detail.status === 0 ? 'success' : 'danger'" size="small">
              {{ detail.status === 0 ? '成功' : '失败' }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="耗时">{{ detail.costTime }} ms</el-descriptions-item>
          <el-descriptions-item label="请求时间">{{ detail.operTime }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.errorMsg" label="异常信息" :span="2">
            <span class="error-text">{{ detail.errorMsg }}</span>
          </el-descriptions-item>
        </el-descriptions>

        <api-log-json-panel
          :request-param="detail.requestParam"
          :response-body="detail.responseBody"
        />
      </template>
    </el-drawer>
  </div>
</template>

<script setup name="ApiLog">
import { computed, getCurrentInstance, ref } from 'vue'
import { listApiLog, getApiLog, delApiLog, cleanApiLog } from '@/api/monitor/apiLog'
import ApiLogJsonPanel from './components/ApiLogJsonPanel.vue'

const { proxy } = getCurrentInstance()

const logList = ref([])
const loading = ref(true)
const showSearch = ref(true)
const total = ref(0)
const ids = ref([])
const multiple = ref(true)
const dateRange = ref([])
const detailVisible = ref(false)
const detail = ref(null)
const statusTab = ref('all')

const queryParams = ref({
  pageNum: 1,
  pageSize: 10,
  requestUri: undefined,
  httpMethod: undefined,
  operName: undefined,
  status: undefined
})

const detailTitle = computed(() => {
  if (!detail.value) return '接口日志详情'
  return `${detail.value.httpMethod || ''} ${detail.value.requestUri || ''}`.trim()
})

function methodTagType(method) {
  const map = { GET: 'success', POST: 'primary', PUT: 'warning', DELETE: 'danger', PATCH: 'info' }
  return map[method] || 'info'
}

function getList() {
  loading.value = true
  listApiLog(proxy.addDateRange(queryParams.value, dateRange.value)).then(res => {
    logList.value = res.rows || []
    total.value = res.total || 0
  }).finally(() => {
    loading.value = false
  })
}

function handleQuery() {
  queryParams.value.pageNum = 1
  getList()
}

function resetQuery() {
  dateRange.value = []
  proxy.resetForm('queryRef')
  handleQuery()
}

function handleStatusTabChange(tabName) {
  queryParams.value.status = tabName === 'all' ? undefined : Number(tabName)
  handleQuery()
}

function handleSelectionChange(selection) {
  ids.value = selection.map(item => item.logId)
  multiple.value = !selection.length
}

function handleRowClick(row, _column, event) {
  if (event?.target?.closest?.('.el-checkbox')) return
  openDetail(row)
}

function openDetail(row) {
  getApiLog(row.logId).then(res => {
    detail.value = res.data
    detailVisible.value = true
  })
}

function handleDelete(row) {
  const logIds = row?.logId ? [row.logId] : ids.value
  proxy.$modal.confirm('是否确认删除选中的接口日志？').then(() => {
    return delApiLog(logIds.join(','))
  }).then(() => {
    getList()
    proxy.$modal.msgSuccess('删除成功')
  }).catch(() => {})
}

function handleClean() {
  proxy.$modal.confirm('是否确认清空全部接口日志？此操作不可恢复。').then(() => {
    return cleanApiLog()
  }).then(() => {
    getList()
    proxy.$modal.msgSuccess('清空成功')
  }).catch(() => {})
}

getList()
</script>

<style scoped lang="scss">
.api-log-page {
  --panel-bg: rgba(255, 255, 255, 0.96);
  --panel-border: #dbe4ef;
  --panel-shadow: 0 16px 36px rgba(15, 23, 42, 0.08);
  --ink-strong: #24344d;
  --ink-muted: #72839a;
  --tab-default-bg: #f5f7fb;
  --tab-default-border: #d5dfeb;
  --tab-blue: #2f80ed;
  --tab-blue-soft: #eaf3ff;
  --tab-green: #2f9e44;
  --tab-green-soft: #edf9f0;
  --tab-red: #d9485f;
  --tab-red-soft: #fff1f3;

  min-height: calc(100vh - 110px);
  padding: 14px;
  background:
    radial-gradient(circle at top right, rgba(47, 128, 237, 0.08), transparent 24%),
    linear-gradient(180deg, #f7f9fc 0%, #edf3f8 100%);

  :deep(> .el-form) {
    display: grid;
    grid-template-columns: minmax(260px, 1.45fr) minmax(150px, 0.85fr) minmax(210px, 1fr) minmax(340px, 1.7fr) auto;
    grid-template-areas:
      "path method operator time actions";
    gap: 0 18px;
    align-items: end;
    margin-bottom: 18px;
    padding: 20px 22px 6px;
    border: 1px solid var(--panel-border);
    border-radius: 18px;
    background:
      linear-gradient(135deg, rgba(244, 248, 255, 0.98) 0%, rgba(255, 255, 255, 0.98) 54%),
      var(--panel-bg);
    box-shadow: var(--panel-shadow);
  }

  :deep(> .el-form .el-form-item) {
    margin-right: 0;
    margin-bottom: 14px;
  }

  :deep(> .el-form .el-form-item__content) {
    width: 100%;
  }

  :deep(> .el-form .el-form-item:nth-child(1)) { grid-area: path; }
  :deep(> .el-form .el-form-item:nth-child(2)) { grid-area: method; }
  :deep(> .el-form .el-form-item:nth-child(3)) { grid-area: operator; }
  :deep(> .el-form .el-form-item:nth-child(4)) { grid-area: time; width: 100% !important; }
  :deep(> .el-form .el-form-item:nth-child(5)) {
    grid-area: actions;
    display: flex;
    align-self: end;
    justify-content: flex-end;
  }

  :deep(> .el-form .el-form-item:nth-child(4) .el-form-item__content) {
    width: 100%;
  }

  :deep(> .el-form .el-form-item:nth-child(4) .el-date-editor) {
    width: 100% !important;
  }

  :deep(> .el-form .el-form-item__label) {
    padding-bottom: 8px;
    font-size: 13px;
    line-height: 1.2;
    font-weight: 700;
    color: var(--ink-strong);
  }

  :deep(> .el-form .el-input),
  :deep(> .el-form .el-select),
  :deep(> .el-form .el-date-editor) {
    width: 100% !important;
  }

  :deep(> .el-form .el-input__wrapper),
  :deep(> .el-form .el-select__wrapper),
  :deep(> .el-form .el-date-editor.el-input__wrapper) {
    min-height: 42px;
    border-radius: 12px;
    box-shadow: 0 0 0 1px #d7e1ed inset;
    background: rgba(255, 255, 255, 0.92);
  }

  :deep(> .el-form .el-button) {
    min-width: 108px;
    height: 42px;
    border-radius: 12px;
    font-weight: 700;
  }

  :deep(> .el-form .el-form-item:nth-child(5) .el-form-item__content) {
    display: flex;
    align-items: center;
    gap: 12px;
    flex-wrap: wrap;
    justify-content: flex-end;
  }

  :deep(> .mb8) {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 16px;
    margin-bottom: 12px !important;
    padding: 0 4px;
  }

  :deep(> .mb8 .el-col) {
    flex: 0 0 auto;
    max-width: none;
  }

  :deep(> .mb8 .el-button) {
    min-width: 92px;
    height: 40px;
    border-radius: 12px;
    font-weight: 700;
  }

  .status-filter-bar {
    display: flex;
    align-items: center;
    gap: 10px;
    flex-wrap: wrap;
    margin-bottom: 14px;
    padding: 4px 2px 10px;
  }

  :deep(.status-filter-bar .el-radio-group) {
    display: flex;
    gap: 10px;
    flex-wrap: wrap;
  }

  :deep(.status-filter-bar .el-radio-button__inner) {
    min-width: 86px;
    height: 38px;
    padding: 0 18px;
    border: 1px solid var(--tab-default-border) !important;
    border-radius: 999px !important;
    background: var(--tab-default-bg);
    color: #526377;
    font-size: 14px;
    font-weight: 700;
    line-height: 36px;
    box-shadow: none !important;
    transition: all 0.2s ease;
  }

  :deep(.status-filter-bar .el-radio-button:first-child .el-radio-button__inner),
  :deep(.status-filter-bar .el-radio-button:last-child .el-radio-button__inner) {
    border-radius: 999px !important;
  }

  :deep(.status-filter-bar .el-radio-button__original-radio:checked + .el-radio-button__inner) {
    background: var(--tab-blue-soft);
    border-color: var(--tab-blue) !important;
    color: var(--tab-blue);
    box-shadow: 0 10px 20px rgba(47, 128, 237, 0.12);
  }

  :deep(.status-filter-bar .el-radio-button:nth-child(2) .el-radio-button__original-radio:checked + .el-radio-button__inner) {
    background: var(--tab-green-soft);
    border-color: var(--tab-green) !important;
    color: var(--tab-green);
    box-shadow: 0 10px 20px rgba(47, 158, 68, 0.12);
  }

  :deep(.status-filter-bar .el-radio-button:nth-child(3) .el-radio-button__original-radio:checked + .el-radio-button__inner) {
    background: var(--tab-red-soft);
    border-color: var(--tab-red) !important;
    color: var(--tab-red);
    box-shadow: 0 10px 20px rgba(217, 72, 95, 0.12);
  }

  :deep(.el-table) {
    border: 1px solid var(--panel-border);
    border-radius: 18px;
    overflow: hidden;
    background: var(--panel-bg);
    box-shadow: var(--panel-shadow);
    --el-table-header-bg-color: #f6f8fb;
    --el-table-row-hover-bg-color: #f5f9ff;
  }

  :deep(.el-table th.el-table__cell) {
    color: #43546c;
    font-weight: 700;
  }

  :deep(.el-table__body tr) {
    cursor: pointer;
  }

  :deep(.el-pagination) {
    margin-top: 16px;
    padding: 0 4px;
  }

  .detail-desc {
    margin-bottom: 16px;
  }

  .error-text {
    color: #dc2626;
    word-break: break-all;
  }

  @media (max-width: 1460px) {
    :deep(> .el-form) {
      grid-template-columns: minmax(0, 1.25fr) minmax(0, 0.95fr) minmax(0, 1fr);
      grid-template-areas:
        "path path method"
        "operator time time"
        "actions actions actions";
    }

    :deep(> .el-form .el-form-item:nth-child(5)) {
      justify-content: flex-start;
    }

    :deep(> .el-form .el-form-item:nth-child(5) .el-form-item__content) {
      justify-content: flex-start;
    }
  }

  @media (max-width: 1120px) {
    :deep(> .el-form) {
      grid-template-columns: repeat(2, minmax(0, 1fr));
      grid-template-areas:
        "path path"
        "method operator"
        "time time"
        "actions actions";
    }

    :deep(> .mb8) {
      flex-wrap: wrap;
    }
  }

  @media (max-width: 768px) {
    padding: 10px;

    :deep(> .el-form) {
      grid-template-columns: 1fr;
      grid-template-areas:
        "path"
        "method"
        "operator"
        "time"
        "actions";
      padding: 16px 16px 4px;
      border-radius: 14px;
    }

    :deep(> .el-form .el-form-item:nth-child(5)) {
      flex-wrap: wrap;
    }

    :deep(> .el-form .el-form-item:nth-child(5) .el-button) {
      flex: 1 1 140px;
    }

    :deep(.el-table) {
      border-radius: 14px;
    }
  }
}
</style>
