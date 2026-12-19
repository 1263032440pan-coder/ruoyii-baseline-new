<template>
  <div class="app-container sql-query-page">
    <!-- Workbench 主体 -->
    <div class="workbench">
      <!-- 左侧表浏览器（可折叠） -->
      <div class="sidebar" :class="{ collapsed: sidebarCollapsed }">
        <div class="sidebar-header">
          <template v-if="!sidebarCollapsed">
            <el-icon><Grid /></el-icon>
            <span class="sidebar-title">表浏览器</span>
          </template>
          <el-button
            class="sidebar-toggle"
            link
            :title="sidebarCollapsed ? '展开表浏览器' : '折叠表浏览器'"
            @click="sidebarCollapsed = !sidebarCollapsed"
          >
            <el-icon><DArrowLeft v-if="!sidebarCollapsed" /><DArrowRight v-else /></el-icon>
          </el-button>
        </div>
        <template v-if="!sidebarCollapsed">
          <el-input
            v-model="tableFilter"
            placeholder="搜索表名..."
            clearable
            prefix-icon="Search"
            size="small"
            class="table-filter"
          />
          <div class="table-list-scroll">
            <div
              v-for="item in filteredTables"
              :key="item.tableName"
              class="table-item"
              :class="{ active: selectedTable === item.tableName }"
              @click="handleTableClick(item)"
              @contextmenu.prevent="showTableContextMenu($event, item)"
            >
              <div
                class="table-name copyable-text"
                @selectstart.prevent
                @dblclick.prevent="handleCopyDblClick($event, item.tableName)"
              >{{ item.tableName }}</div>
              <div v-if="item.tableComment" class="table-comment">{{ item.tableComment }}</div>
            </div>
            <el-empty v-if="!filteredTables.length" description="暂无表" :image-size="48" />
          </div>
        </template>
      </div>

      <!-- 表浏览器右键菜单 -->
      <teleport to="body">
        <div
          v-if="tableContextMenu.visible"
          class="table-context-menu"
          :style="{ left: `${tableContextMenu.x}px`, top: `${tableContextMenu.y}px` }"
          @click.stop
          @contextmenu.prevent
        >
          <div class="table-context-menu-item" @click="handleContextMenuQuery">
            <el-icon><VideoPlay /></el-icon> 查询前 {{ rowLimit }} 行
          </div>
          <div class="table-context-menu-item" @click="handleContextMenuFillSql">
            <el-icon><EditPen /></el-icon> 填充 SELECT 到编辑器
          </div>
          <div class="table-context-menu-item" @click="handleContextMenuColumns">
            <el-icon><List /></el-icon> 列信息
          </div>
          <div class="table-context-menu-item" @click="handleContextMenuExportDdl">
            <el-icon><Document /></el-icon> 导出表 DDL
          </div>
          <div class="table-context-menu-item" @click="handleContextMenuCopyName">
            <el-icon><CopyDocument /></el-icon> 复制表名
          </div>
        </div>
      </teleport>

      <!-- 结果集单元格右键：快速筛选 -->
      <teleport to="body">
        <div
          v-if="resultCellContextMenu.visible"
          class="table-context-menu result-cell-context-menu"
          :style="{ left: `${resultCellContextMenu.x}px`, top: `${resultCellContextMenu.y}px` }"
          @click.stop
          @contextmenu.prevent
        >
          <div class="table-context-menu-item table-context-menu-caption">
            筛选 · {{ resultCellContextMenu.columnName }}
          </div>
          <div class="table-context-menu-divider" />
          <div
            v-for="item in buildResultCellFilterMenuItems(resultCellContextMenu)"
            :key="item.key"
            class="table-context-menu-item"
            @click="handleResultCellQuickFilter(item.operator, item.likePattern)"
          >
            <el-icon><Filter /></el-icon> {{ item.label }}
          </div>
          <div class="table-context-menu-divider" />
          <div class="table-context-menu-item" @click="handleResultCellCopyValue">
            <el-icon><CopyDocument /></el-icon> 复制单元格值
          </div>
        </div>
      </teleport>

      <!-- 右侧编辑与结果 -->
      <div ref="mainPanelRef" class="main-panel">
        <!-- SQL 编辑器（可拖拽调整高度） -->
        <div class="editor-wrap" :style="{ height: `${editorPanelHeight}px` }">
          <el-card shadow="hover" class="editor-card">
            <template #header>
              <div class="card-header editor-card-header">
                <div class="card-header-left">
                  <el-icon><EditPen /></el-icon>
                  <span>SQL 编辑器</span>
                  <el-switch
                    v-model="darkEditor"
                    inline-prompt
                    active-text="暗"
                    inactive-text="亮"
                    size="small"
                    style="margin-left: 12px"
                  />
                </div>
                <div class="toolbar-wrap">
                  <div class="toolbar-meta-block">
                    <el-button size="small" @click="toggleSystemSidebar">
                      <el-icon><Menu /></el-icon> 菜单
                    </el-button>
                    <div class="toolbar-meta">
                      <el-tag v-if="preview.datasourceType" type="info" effect="plain" size="small">
                        {{ preview.datasourceType }}
                      </el-tag>
                      <el-tag v-if="preview.currentSchema" effect="plain" size="small">
                        {{ preview.currentSchema }}
                      </el-tag>
                      <span class="toolbar-meta-text">{{ preview.tableCount ?? '-' }} 表</span>
                      <span class="toolbar-meta-row-limit row-limit-wrap">
                        最多
                        <el-input-number
                          v-model="rowLimit"
                          :min="1"
                          :max="preview.maxRowsCap ?? 1000"
                          :step="10"
                          size="small"
                          controls-position="right"
                          class="row-limit-input"
                          @change="persistRowLimit"
                        />
                        行
                      </span>
                      <el-button
                        class="sql-action-btn sql-action-btn--execute editor-toolbar-execute-btn"
                        size="small"
                        type="primary"
                        :loading="executing"
                        @click="handleExecute()"
                      >
                        <el-icon><VideoPlay /></el-icon> 执行 (F8)
                      </el-button>
                      <el-tag
                        v-if="transactionStatus.pending"
                        type="warning"
                        effect="dark"
                        size="small"
                      >
                        未提交
                      </el-tag>
                    </div>
                  </div>
                  <div class="toolbar-actions-right">
                    <el-button
                      :type="writeAuth.authorized ? 'success' : 'warning'"
                      size="small"
                      @click="openWriteAuthDialog"
                    >
                      <el-icon><Lock /></el-icon>
                      {{
                        writeAuth.authorized
                          ? `已授权 · ${formatRemaining(writeAuth.remainingSeconds)}`
                          : '写权限'
                      }}
                    </el-button>
                    <el-popover
                      ref="historyPopoverRef"
                      placement="bottom-end"
                      :width="560"
                      trigger="click"
                      teleported
                      popper-class="sql-history-popper"
                    >
                      <template #reference>
                        <el-button size="small">
                          历史<el-icon class="el-icon--right"><ArrowDown /></el-icon>
                        </el-button>
                      </template>
                      <div class="sql-history-panel">
                        <el-empty v-if="!sqlHistory.length" description="暂无历史" :image-size="48" />
                        <div
                          v-for="(h, i) in sqlHistory"
                          :key="i"
                          class="sql-history-item"
                          :title="h"
                          @click="selectHistorySql(h)"
                        >
                          {{ h }}
                        </div>
                      </div>
                    </el-popover>
                    <el-button size="small" @click="handleFormat">
                      <el-icon><MagicStick /></el-icon> 格式化
                    </el-button>
                    <el-button size="small" @click="handleClear">
                      <el-icon><Delete /></el-icon> 清空
                    </el-button>
                  </div>
                </div>
              </div>
            </template>
            <div
              ref="editorRef"
              class="sql-editor"
              :style="{ '--cm-font-size': `${editorFontSize}px` }"
            />
          </el-card>
          <!-- 双击复制：编辑器区域居中提示，不遮挡下方结果集 -->
          <transition name="sql-copy-toast-fade">
            <div v-if="copyToastVisible" class="sql-copy-toast-wrap">
              <div class="sql-copy-toast">
                <div class="sql-copy-toast-header">
                  <el-icon class="sql-copy-toast-icon"><SuccessFilled /></el-icon>
                  <span class="sql-copy-toast-title">已复制到剪贴板</span>
                </div>
                <div class="sql-copy-toast-body">
                  <pre class="sql-copy-toast-content">{{ copyToastContent }}</pre>
                </div>
              </div>
            </div>
          </transition>
        </div>
        <div
          class="panel-resizer"
          title="拖拽调整 SQL 编辑器高度"
          @mousedown.prevent="onEditorResizeStart"
        >
          <span class="panel-resizer-line" />
        </div>

        <!-- 结果区（全量向下展开，无表格内滚动条） -->
        <el-card shadow="hover" class="result-card">
          <template #header>
            <div class="card-header result-card-header">
              <div class="card-header-left result-header-main">
                <el-icon><DataLine /></el-icon>
                <span>执行结果</span>
                <template v-if="executing">
                  <el-tag size="small" type="warning" effect="plain" class="result-tag">
                    执行中 {{ formatExecuteElapsed(executeElapsedSec) }}
                  </el-tag>
                </template>
                <template v-else-if="result.executionMs != null">
                  <el-tag size="small" type="info" effect="plain" class="result-tag">
                    {{ result.executionMs }} ms
                  </el-tag>
                  <el-tag v-if="result.batchMode" size="small" type="success" effect="plain" class="result-tag">
                    {{ result.successCount }}/{{ result.statementCount }} 条成功
                  </el-tag>
                  <el-tag v-if="result.rowCount != null" size="small" effect="plain" class="result-tag">
                    {{ result.rowCount }} 行
                  </el-tag>
                  <el-tag v-if="result.truncated" size="small" type="warning" effect="plain" class="result-tag">
                    已截断
                  </el-tag>
                  <el-tag v-if="result.sqlType" size="small" effect="plain" class="result-tag">
                    {{ result.sqlType }}
                  </el-tag>
                </template>
                <div v-if="resultTabs.length" class="result-inline-tabs">
                  <span
                    v-for="tab in resultTabs"
                    :key="tab.key"
                    class="result-inline-tab"
                    :class="{ active: activeResultTab === tab.key }"
                    @click="switchResultTab(tab.key)"
                  >{{ buildResultTabLabel(tab) }}</span>
                </div>
                <el-popover
                  v-if="activeQueryTab && !isResultEditMode(activeQueryTab.key)"
                  v-model:visible="resultFilterPopoverVisible"
                  placement="top-start"
                  :fallback-placements="['top-start', 'top', 'top-end']"
                  :offset="8"
                  :width="520"
                  trigger="click"
                  popper-class="result-filter-popover"
                >
                  <template #reference>
                    <el-button
                      size="small"
                      class="result-filter-trigger"
                      :class="{ 'is-filter-active': activeResultFilterActive }"
                      :type="activeResultFilterActive ? 'primary' : 'default'"
                      plain
                      title="筛选"
                    >
                      <el-icon><Filter /></el-icon>
                    </el-button>
                  </template>
                  <div class="result-filter-panel">
                    <el-input
                      v-model="activeResultFilterText"
                      size="small"
                      clearable
                      class="result-filter-input"
                      :class="{ 'is-filter-error': activeResultFilterError }"
                      :placeholder="buildResultFilterPlaceholder(activeQueryTab)"
                      @clear="clearActiveResultFilter"
                    />
                    <div class="result-filter-panel-meta">
                      <el-tag
                        v-if="activeResultFilterActive"
                        size="small"
                        type="info"
                        effect="plain"
                        class="result-filter-count"
                      >
                        {{ activeResultFilterStats.filtered }} / {{ activeResultFilterStats.total }} 行
                      </el-tag>
                      <span v-if="activeResultFilterError" class="result-filter-error">{{ activeResultFilterError }}</span>
                      <span v-else class="result-filter-tip">支持 =、LIKE、IS NULL，可用 AND / OR 组合</span>
                    </div>
                    <div v-if="activeFilteredSql" class="result-filter-sql-block">
                      <el-input
                        :model-value="activeFilteredSql"
                        type="textarea"
                        :rows="3"
                        readonly
                        resize="none"
                        class="result-filter-sql-preview"
                      />
                      <div class="result-filter-sql-actions">
                        <el-button size="small" type="primary" plain @click="copyActiveFilteredSql">
                          <el-icon><CopyDocument /></el-icon> 复制完整 SQL
                        </el-button>
                        <el-button size="small" @click="fillActiveFilteredSqlToEditor">
                          填充到编辑器
                        </el-button>
                      </div>
                    </div>
                  </div>
                </el-popover>
              </div>
              <div class="result-header-right">
                <div class="result-header-actions">
                  <div v-if="activeQueryTab" class="result-grid-actions">
                    <template v-if="!isResultEditMode(activeQueryTab.key)">
                      <el-button
                        class="sql-action-btn sql-action-btn--edit"
                        size="small"
                        type="warning"
                        :disabled="!canEditResultGrid(activeQueryTab)"
                        @click="enterResultEditMode(activeQueryTab)"
                      >
                        <el-icon><Edit /></el-icon> 编辑
                      </el-button>
                    </template>
                    <template v-else>
                      <el-button size="small" type="primary" @click="openGridSavePreview">
                        保存
                      </el-button>
                      <el-button size="small" @click="cancelResultEditMode(activeQueryTab)">
                        取消
                      </el-button>
                      <el-button
                        size="small"
                        type="danger"
                        :disabled="!hasSelectedResultRows(activeQueryTab)"
                        @click="deleteSelectedResultRows(activeQueryTab)"
                      >
                        <el-icon><Delete /></el-icon> 删除选中
                      </el-button>
                    </template>
                  </div>
                  <div class="result-primary-actions">
                    <el-button
                      class="sql-action-btn sql-action-btn--commit"
                      size="small"
                      type="success"
                      :disabled="!transactionStatus.pending"
                      :loading="committing"
                      @click="handleCommit"
                    >
                      <el-icon><Select /></el-icon> 提交
                    </el-button>
                    <el-button
                      class="sql-action-btn sql-action-btn--rollback"
                      size="small"
                      type="danger"
                      plain
                      :disabled="!transactionStatus.sessionActive"
                      :loading="rollingBack"
                      @click="handleRollback"
                    >
                      <el-icon><RefreshLeft /></el-icon> 回滚
                    </el-button>
                    <el-button
                      class="sql-action-btn sql-action-btn--execute"
                      size="small"
                      type="primary"
                      :loading="executing"
                      @click="handleExecute()"
                    >
                      <el-icon><VideoPlay /></el-icon> 执行 (F8)
                    </el-button>
                  </div>
                </div>
                <el-button
                  class="result-column-info-btn"
                  size="small"
                  :disabled="!selectedTable"
                  :loading="columnsLoading"
                  @click="openColumnDrawer()"
                >
                  <el-icon><List /></el-icon> 列信息
                </el-button>
              </div>
            </div>
          </template>

          <div
            class="result-body"
            v-loading="executing"
            :element-loading-text="executingLoadingText"
            element-loading-background="rgba(255, 255, 255, 0.85)"
          >
            <el-alert v-if="executeError" :title="executeError" type="error" show-icon :closable="true" @close="executeError = ''" />

            <el-collapse v-if="result.batchMode && result.statementResults?.length" class="batch-collapse">
              <el-collapse-item title="批量执行摘要" name="summary">
                <div class="batch-summary-title">{{ result.message }}</div>
                <el-table :data="result.statementResults" size="small" stripe border class="batch-table">
                  <el-table-column prop="statementIndex" label="#" width="48" align="center" />
                  <el-table-column prop="sqlType" label="类型" width="72" align="center" />
                  <el-table-column prop="sqlPreview" label="SQL 摘要" min-width="240" show-overflow-tooltip />
                  <el-table-column prop="message" label="结果" min-width="120" show-overflow-tooltip />
                  <el-table-column prop="executionMs" label="耗时(ms)" width="88" align="right" />
                </el-table>
              </el-collapse-item>
            </el-collapse>

            <template v-if="activeResultTab && resultTabs.length">
              <template v-for="tab in resultTabs" :key="tab.key">
                <template v-if="activeResultTab === tab.key">
                  <template v-if="tab.sqlType === 'QUERY'">
                    <div v-if="tab.columns?.length" class="result-table-panel">
                      <div class="result-table-wrap">
                        <div class="result-table-body">
                          <el-table
                            :data="getTableDisplayRows(tab)"
                            :row-key="getResultTableRowKey(tab)"
                            stripe
                            border
                            size="small"
                            class="result-table"
                            :class="{ 'is-edit-mode': isResultEditMode(tab.key) }"
                            :style="{ minWidth: `${getResultTableMinWidth(tab)}px` }"
                            @selection-change="rows => handleResultSelectionChange(tab, rows)"
                          >
                            <template #empty>
                              <span class="result-empty-hint">查询无结果（0 行）</span>
                            </template>
                            <el-table-column
                              v-if="isResultEditMode(tab.key)"
                              type="selection"
                              width="42"
                              align="center"
                              class-name="result-selection-column"
                              header-class-name="result-selection-column"
                            />
                            <el-table-column
                              v-for="col in getVisibleColumns(tab)"
                              :key="col.name"
                              :prop="col.name"
                              v-bind="getResultColumnProps(tab, col)"
                            >
                              <template #header>
                                <ResultTableOverflowText
                                  :text="col.name"
                                  :tooltip-content="buildColumnHeaderTitle(col)"
                                  :show-after="400"
                                  :ellipsis="false"
                                  text-class="result-col-header"
                                  @dblcopy="(text, event) => handleCopyDblClick(event, text)"
                                />
                              </template>
                              <template #default="{ row }">
                                <div
                                  class="result-cell-wrap"
                                  @contextmenu.prevent="showResultCellContextMenu($event, tab, col.name, row[col.name])"
                                >
                                  <el-input
                                    v-if="isResultEditMode(tab.key) && !isGridPkColumn(tab, col.name)"
                                    v-model="row[col.name]"
                                    size="small"
                                    class="grid-edit-input"
                                    :class="{ 'is-pending-cell-input': isResultCellDirtyInEdit(tab, row, col.name) }"
                                  />
                                  <ResultTableOverflowText
                                    v-else
                                    :text="formatCellDisplay(row[col.name])"
                                    :text-class="[
                                      'copyable-cell',
                                      { 'is-pending-cell': isResultCellPending(tab, row, col.name) }
                                    ]"
                                    @dblcopy="(text, event) => handleCopyDblClick(event, text)"
                                  />
                                </div>
                              </template>
                            </el-table-column>
                          </el-table>
                        </div>
                      </div>
                    </div>
                    <el-empty v-else description="查询无结果" :image-size="56" />
                  </template>
                  <div v-else class="statement-result-card">
                    <el-result
                      :icon="tab.success === false ? 'error' : 'success'"
                      :title="tab.message || '执行完成'"
                      :sub-title="buildStatementSubTitle(tab)"
                    />
                  </div>
                </template>
              </template>
            </template>

            <el-empty
              v-else-if="!executing && !executeError"
              :description="`输入 SQL 执行，支持分号分隔多条语句；或点击左侧表名自动查询前 ${rowLimit} 行`"
              :image-size="72"
            />
          </div>
        </el-card>
      </div>
    </div>

    <!-- 列信息抽屉 -->
    <el-drawer
      v-model="columnDrawerVisible"
      :title="selectedTable ? `${selectedTable} 列信息` : '列信息'"
      direction="rtl"
      :size="columnDrawerSize"
      append-to-body
      class="column-drawer"
      @close="cancelColumnInfoEditMode"
    >
      <div class="column-drawer-toolbar">
        <template v-if="!columnInfoEditMode">
          <el-button
            class="sql-action-btn sql-action-btn--edit"
            size="small"
            type="warning"
            @click="enterColumnInfoEditMode"
          >
            <el-icon><Edit /></el-icon> 编辑
          </el-button>
        </template>
        <template v-else>
          <el-button size="small" type="primary" @click="openColumnDesignSavePreview">
            保存
          </el-button>
          <el-button size="small" @click="cancelColumnInfoEditMode">
            取消
          </el-button>
        </template>
      </div>
      <el-table
        v-loading="columnsLoading"
        :data="columnInfoEditMode ? editableColumnList : columnList"
        size="small"
        stripe
        class="column-info-table"
        height="calc(100vh - 168px)"
      >
        <el-table-column prop="columnName" label="列名" :min-width="columnNameColWidth">
          <template #default="{ row }">
            <el-input
              v-if="columnInfoEditMode"
              v-model="row.columnName"
              size="small"
              placeholder="列名"
            />
            <span
              v-else
              class="copyable-text"
              @dblclick.prevent="handleCopyDblClick($event, row.columnName)"
            >{{ row.columnName }}</span>
          </template>
        </el-table-column>
        <el-table-column label="类型" :min-width="columnTypeColWidth">
          <template #default="{ row }">
            <el-input
              v-if="columnInfoEditMode"
              v-model="row.dataTypeDisplay"
              size="small"
              placeholder="如 varchar(100)"
            />
            <span v-else>{{ row.dataTypeDisplay || formatColumnTypeDisplay(row) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="可空" :width="columnNullableColWidth" align="center">
          <template #default="{ row }">
            <el-select
              v-if="columnInfoEditMode"
              v-model="row.nullable"
              size="small"
              style="width: 56px"
            >
              <el-option label="Y" value="Y" />
              <el-option label="N" value="N" />
            </el-select>
            <span v-else>{{ row.nullable || 'Y' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="主键" width="56" align="center">
          <template #default="{ row }">
            <el-checkbox v-if="columnInfoEditMode" v-model="row.primaryKey" />
            <el-tag v-else-if="row.primaryKey" size="small" type="danger" effect="plain">PK</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="columnComment" label="注释" :min-width="columnCommentColWidth">
          <template #default="{ row }">
            <el-input
              v-if="columnInfoEditMode"
              v-model="row.columnComment"
              size="small"
              placeholder="列注释"
            />
            <span v-else>{{ row.columnComment }}</span>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!columnsLoading && !columnList.length" description="暂无列信息" />
    </el-drawer>

    <!-- 结果集 / 列注释保存：预览 SQL -->
    <el-dialog
      v-model="gridSqlPreviewVisible"
      :title="sqlPreviewMode === 'columnDesign' ? '预览表结构变更 SQL' : '预览变更 SQL'"
      width="720px"
      append-to-body
      class="grid-sql-preview-dialog"
    >
      <el-alert
        :title="sqlPreviewMode === 'columnDesign'
          ? '确认后将执行表结构 DDL（重命名/类型/可空/主键/注释），请在结果区点击「提交」使变更落库'
          : '确认后将执行以下 SQL（未提交），请在结果区点击「提交」后数据才会落库'"
        type="warning"
        show-icon
        :closable="false"
        style="margin-bottom: 12px"
      />
      <el-input
        v-model="gridSqlPreviewText"
        type="textarea"
        :rows="14"
        readonly
        class="grid-sql-preview-text"
      />
      <template #footer>
        <el-button @click="gridSqlPreviewVisible = false">取消</el-button>
        <el-button type="primary" :loading="executing" @click="confirmSqlPreviewSave">确认执行</el-button>
      </template>
    </el-dialog>

    <!-- 表 DDL 预览 -->
    <el-dialog
      v-model="tableDdlDialogVisible"
      :title="tableDdlTableName ? `${tableDdlTableName} DDL` : '表 DDL'"
      width="760px"
      append-to-body
      class="table-ddl-preview-dialog"
    >
      <el-input
        v-model="tableDdlText"
        v-loading="tableDdlLoading"
        type="textarea"
        :rows="16"
        readonly
        class="table-ddl-preview-text"
      />
      <template #footer>
        <el-button @click="tableDdlDialogVisible = false">关闭</el-button>
        <el-button @click="copyTableDdlText">复制 DDL</el-button>
        <el-button type="primary" @click="applyTableDdlToEditor">写入编辑器</el-button>
      </template>
    </el-dialog>

    <!-- 写权限授权弹窗 -->
    <el-dialog v-model="writeAuthDialogVisible" title="写权限授权" width="420px" append-to-body>
      <el-alert
        title="非 SELECT 类 SQL（INSERT/UPDATE/DELETE/DDL）需输入写权限密码后方可执行"
        type="warning"
        show-icon
        :closable="false"
        style="margin-bottom: 16px"
      />
      <el-form @submit.prevent="submitWriteAuth">
        <el-form-item label="授权密码">
          <el-input
            v-model="writePasswordInput"
            type="password"
            show-password
            placeholder="请输入写权限密码"
            @keyup.enter="submitWriteAuth"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="writeAuthDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="authorizing" @click="submitWriteAuth">确认授权</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="SqlQuery">
import { ElMessage } from 'element-plus'
import {
  Lock, Grid, EditPen, ArrowDown, MagicStick, Delete, VideoPlay,
  List, DataLine, DArrowLeft, DArrowRight, SuccessFilled, Menu, Edit,
  Select, RefreshLeft, Document, CopyDocument, Filter
} from '@element-plus/icons-vue'
import { EditorView, keymap, lineNumbers, highlightActiveLine, placeholder } from '@codemirror/view'
import { EditorState, Compartment, Prec } from '@codemirror/state'
import { oneDark } from '@codemirror/theme-one-dark'
import { defaultKeymap, indentWithTab, history, historyKeymap } from '@codemirror/commands'
import { completionKeymap, acceptCompletion } from '@codemirror/autocomplete'
import {
  createSqlLanguageSupport,
  createSqlAutocompleteExtensionForTables
} from './sqlEditorCompletion'
import {
  parseTableNameFromSelectSql,
  splitSqlStatements,
  extractPrimaryKeyColumns,
  buildGridChangeSqlList,
  buildGridRowKey,
  buildPendingGridChanges,
  mergePendingGridChanges,
  isCellValueEqual
} from './sqlResultGridEdit'
import { resolveResultColumnProps } from './sqlResultColumnWidth'
import {
  appendFilterCondition,
  applyResultFilterRows,
  buildFilteredSelectSql,
  buildQuickFilterCondition,
  createFilterMatcher
} from './sqlResultFilter'
import { buildColumnDesignChangeSqlList, formatColumnTypeDisplay } from './sqlColumnDesignEdit'
import ResultTableOverflowText from './ResultTableOverflowText.vue'
import {
  previewSqlQuery, listSqlQueryTables, listSqlQueryColumns, getSqlQueryTableDesign, exportSqlQueryTableDdl,
  authorizeSqlQueryWrite, getSqlQueryWriteAuthStatus, executeSqlQuery,
  getSqlQueryTransactionStatus, commitSqlQueryTransaction, rollbackSqlQueryTransaction
} from '@/api/monitor/sqlQuery'
import useAppStore from '@/store/modules/app'
import Cookies from 'js-cookie'

const { proxy } = getCurrentInstance()
const appStore = useAppStore()

const HISTORY_KEY = 'sql_query_history'
const ROW_LIMIT_KEY = 'sql_query_max_rows'
const MAX_HISTORY = 20

const preview = ref({})
const tables = ref([])
const tableFilter = ref('')
const selectedTable = ref('')
const columnList = ref([])
const columnCache = ref({})
const result = ref({})
const executing = ref(false)
const executeError = ref('')
const executeElapsedSec = ref(0)
const activeResultTab = ref('')
const rowLimit = ref(100)
const transactionStatus = ref({ pending: false, sessionActive: false, idleSecondsRemaining: 0 })
const committing = ref(false)
const rollingBack = ref(false)
const darkEditor = ref(true)
const writeAuth = ref({ authorized: false, remainingSeconds: 0 })
const writeAuthDialogVisible = ref(false)
const writePasswordInput = ref('')
const authorizing = ref(false)
const sqlHistory = ref([])
const sidebarCollapsed = ref(false)
const columnDrawerVisible = ref(false)
const columnInfoEditMode = ref(false)
const editableColumnList = ref([])
const originalColumnList = ref([])
/** 表设计元数据（主键约束名与列）。 */
const tableDesignMeta = ref({ primaryKeyConstraintName: '', primaryKeyColumns: [] })
const originalTableDesignMeta = ref({ primaryKeyConstraintName: '', primaryKeyColumns: [] })
const sqlPreviewMode = ref('grid')
const columnsLoading = ref(false)
const copyToastVisible = ref(false)
const copyToastContent = ref('')
/** 结果集网格编辑：各 Tab 是否处于编辑模式。 */
const resultEditModeMap = ref({})
/** 编辑中的行副本（tabKey -> rows）。 */
const editableRowsMap = ref({})
/** 进入编辑时的原始行（tabKey -> rows）。 */
const originalRowsMap = ref({})
/** 待删除行（tabKey -> rows，按主键生成 DELETE）。 */
const deletedRowsMap = ref({})
/** 执行时的源 SQL（tabKey -> sql）。 */
const tabSourceSqlMap = ref({})
/** 解析出的表名（tabKey -> tableName）。 */
const tabTableNameMap = ref({})
/** 主键列（tabKey -> column names）。 */
const tabPkColumnsMap = ref({})
/** 列类型（tabKey -> { colName: dataType }）。 */
const tabColumnTypeMap = ref({})
/** 表格多选（tabKey -> selected rows）。 */
const resultSelectionMap = ref({})
/** 未提交事务下的结果集展示覆盖（tabKey -> { cellChanges, deletedRowKeys }）。 */
const pendingGridChangesMap = ref({})
/** 结果集客户端筛选表达式（tabKey -> filter expr）。 */
const resultFilterMap = ref({})
/** 结果集筛选面板是否展开。 */
const resultFilterPopoverVisible = ref(false)
const gridSqlPreviewVisible = ref(false)
const gridSqlPreviewText = ref('')
const tableDdlDialogVisible = ref(false)
const tableDdlLoading = ref(false)
const tableDdlText = ref('')
const tableDdlTableName = ref('')
const tableContextMenu = reactive({
  visible: false,
  x: 0,
  y: 0,
  table: null
})
/** 结果集单元格右键菜单状态。 */
const resultCellContextMenu = reactive({
  visible: false,
  x: 0,
  y: 0,
  tabKey: '',
  columnName: '',
  cellValue: null
})
const editorPanelHeight = ref(340)
const editorFontSize = ref(15)

const EDITOR_HEIGHT_MIN = 120
const EDITOR_HEIGHT_PREFERRED_MAX = 480
const EDITOR_HEIGHT_RATIO = 0.42
const RESULT_MIN_HEIGHT = 200
const PANEL_RESIZER_HEIGHT = 10
const EDITOR_FONT_MIN = 10
const EDITOR_FONT_MAX = 28
const PAGE_TITLE = '数据库'

const editorRef = ref(null)
const mainPanelRef = ref(null)
const historyPopoverRef = ref(null)
const sqlConfigCompartment = new Compartment()
const sqlAutocompleteCompartment = new Compartment()
let editorView = null
let authPollTimer = null
let executeElapsedTimer = null
let editorWheelHandler = null
let editorResizing = false
let editorResizeStartY = 0
let editorResizeStartHeight = 0
let columnPrefetchToken = 0
/** 进入页面前侧栏是否展开，用于离开时恢复。 */
/** 本页是否成功触发浏览器全屏，离开时仅在此情况下 exit。 */
let windowResizeTimer = null
let copyToastTimer = null
/** 编辑器尚未初始化时，暂存待写入的 SQL。 */
let pendingEditorSql = ''

const filteredTables = computed(() => {
  const kw = tableFilter.value.trim().toLowerCase()
  const list = !kw
    ? tables.value
    : tables.value.filter(t =>
      t.tableName.toLowerCase().includes(kw) ||
      (t.tableComment && t.tableComment.toLowerCase().includes(kw))
    )
  return sortTableList(list)
})

/** 估算文本在表格中的显示宽度（12px 字号）。 */
function estimateTextWidth(text, fontSize = 12) {
  if (!text) return 0
  let width = 0
  for (const ch of text) {
    width += ch.charCodeAt(0) > 255 ? fontSize + 2 : Math.ceil(fontSize * 0.65)
  }
  return width
}

/** 根据列数据计算各列最小宽度。 */
const columnDrawerLayout = computed(() => {
  const list = columnInfoEditMode.value && editableColumnList.value.length
    ? editableColumnList.value
    : columnList.value
  const editing = columnInfoEditMode.value
  const nameWidth = Math.max(
    editing ? 140 : 120,
    ...list.map(col => estimateTextWidth(col.columnName) + (editing ? 36 : 28)),
    0
  )
  const typeWidth = Math.max(
    editing ? 132 : 88,
    ...list.map(col => estimateTextWidth(col.dataTypeDisplay || col.dataType) + (editing ? 36 : 20)),
    0
  )
  const commentWidth = Math.max(
    editing ? 200 : 180,
    ...list.map(col => estimateTextWidth(col.columnComment) + (editing ? 36 : 36)),
    0
  )
  const drawerWidth = nameWidth + typeWidth + 56 + 56 + commentWidth + 56
  const maxWidth = typeof window !== 'undefined' ? window.innerWidth * 0.92 : 1400
  return {
    nameWidth,
    typeWidth,
    commentWidth,
    drawerWidth: Math.min(Math.max(drawerWidth, editing ? 720 : 480), maxWidth)
  }
})

const columnNameColWidth = computed(() => columnDrawerLayout.value.nameWidth)
const columnTypeColWidth = computed(() => columnDrawerLayout.value.typeWidth)
const columnNullableColWidth = computed(() => (columnInfoEditMode.value ? 72 : 56))
const columnCommentColWidth = computed(() => columnDrawerLayout.value.commentWidth)
const columnDrawerSize = computed(() => `${columnDrawerLayout.value.drawerWidth}px`)

/** 构建 Navicat 风格结果 Tab 列表。 */
const resultTabs = computed(() => {
  if (result.value.batchMode && result.value.statementResults?.length) {
    return result.value.statementResults.map(item => ({
      key: String(item.statementIndex),
      label: buildResultTabLabel(item),
      sqlType: item.sqlType,
      columns: item.columns || [],
      rows: item.rows || [],
      message: item.message,
      rowCount: item.rowCount,
      executionMs: item.executionMs,
      success: item.success,
      sqlPreview: item.sqlPreview
    }))
  }
  if (result.value.sqlType) {
    return [{
      key: '1',
      label: buildResultTabLabel({
        statementIndex: 1,
        sqlType: result.value.sqlType,
        sqlPreview: '',
        rowCount: result.value.rowCount
      }),
      sqlType: result.value.sqlType,
      columns: result.value.columns || [],
      rows: result.value.rows || [],
      message: result.value.message,
      rowCount: result.value.rowCount,
      executionMs: result.value.executionMs,
      success: true,
      sqlPreview: ''
    }]
  }
  return []
})

/** 当前激活且为 QUERY 的结果 Tab。 */
const activeQueryTab = computed(() => {
  const tab = resultTabs.value.find(item => item.key === activeResultTab.value)
  if (!tab || tab.sqlType !== 'QUERY') {
    return null
  }
  return tab
})

/** 当前 Tab 筛选表达式（可编辑）。 */
const activeResultFilterText = computed({
  get() {
    const tab = activeQueryTab.value
    if (!tab) {
      return ''
    }
    return resultFilterMap.value[tab.key] || ''
  },
  set(value) {
    const tab = activeQueryTab.value
    if (!tab) {
      return
    }
    const next = { ...resultFilterMap.value }
    const trimmed = (value || '').trim()
    if (trimmed) {
      next[tab.key] = value
    } else {
      delete next[tab.key]
    }
    resultFilterMap.value = next
  }
})

/** 当前 Tab 是否已启用筛选。 */
const activeResultFilterActive = computed(() => Boolean(activeResultFilterText.value.trim()))

/** 当前 Tab 筛选语法错误。 */
const activeResultFilterError = computed(() => {
  const tab = activeQueryTab.value
  if (!tab || !activeResultFilterActive.value) {
    return ''
  }
  const columnNames = (tab.columns || []).map(item => item.name)
  return createFilterMatcher(activeResultFilterText.value, columnNames).error
})

/** 当前 Tab 筛选行数统计。 */
const activeResultFilterStats = computed(() => {
  const tab = activeQueryTab.value
  if (!tab) {
    return { total: 0, filtered: 0 }
  }
  const sourceRows = getResultSourceRows(tab)
  const columnNames = (tab.columns || []).map(item => item.name)
  const filteredRows = applyResultFilterRows(
    sourceRows,
    activeResultFilterText.value,
    columnNames
  ).rows
  return {
    total: sourceRows.length,
    filtered: filteredRows.length
  }
})

/** 当前 Tab 合并筛选条件后的完整 SELECT SQL。 */
const activeFilteredSql = computed(() => {
  const tab = activeQueryTab.value
  if (!tab || !activeResultFilterActive.value || activeResultFilterError.value) {
    return ''
  }
  const sourceSql = tabSourceSqlMap.value[tab.key]
  if (!sourceSql?.trim()) {
    return ''
  }
  return buildFilteredSelectSql(sourceSql, activeResultFilterText.value)
})

/** 结果区 loading 文案（含已等待秒数）。 */
const executingLoadingText = computed(() => {
  const timeoutSec = preview.value.queryTimeoutSeconds ?? 7200
  return `SQL 执行中，已等待 ${formatExecuteElapsed(executeElapsedSec.value)}（超时上限 ${formatTimeoutLimit(timeoutSec)}）...`
})

/** 若依 sys_ 与 Quartz qrtz_ 表置后，便于优先浏览业务表。 */
function resolveTableSortGroup(tableName) {
  const lowerName = (tableName || '').toLowerCase()
  if (lowerName.startsWith('sys_') || lowerName.startsWith('qrtz_')) {
    return 1
  }
  return 0
}

function sortTableList(list) {
  return [...list].sort((a, b) => {
    const groupDiff = resolveTableSortGroup(a.tableName) - resolveTableSortGroup(b.tableName)
    if (groupDiff !== 0) return groupDiff
    return a.tableName.localeCompare(b.tableName, undefined, { sensitivity: 'base' })
  })
}

function formatRemaining(seconds) {
  if (!seconds || seconds <= 0) return '0 分钟'
  const min = Math.ceil(seconds / 60)
  return min + ' 分钟'
}

/** 格式化执行等待时长（秒 -> 分秒文案）。 */
function formatExecuteElapsed(seconds) {
  if (!seconds || seconds <= 0) return '0 秒'
  if (seconds < 60) return `${seconds} 秒`
  const minutes = Math.floor(seconds / 60)
  const remainSec = seconds % 60
  return remainSec ? `${minutes} 分 ${remainSec} 秒` : `${minutes} 分钟`
}

/** 格式化超时上限文案。 */
function formatTimeoutLimit(seconds) {
  const value = seconds ?? 7200
  if (value < 60) return `${value} 秒`
  if (value % 60 === 0) return `${value / 60} 分钟`
  return `${value} 秒`
}

function cacheTableColumns(tableName, columns, refreshCompletion = true) {
  if (!tableName) return
  columnCache.value = {
    ...columnCache.value,
    [tableName]: columns || []
  }
  if (refreshCompletion) {
    reconfigureSqlCompletions()
  }
}

async function fetchAndCacheTableColumns(tableName) {
  if (columnCache.value[tableName]?.length) {
    return columnCache.value[tableName]
  }
  const res = await listSqlQueryColumns(tableName)
  const columns = res.data || []
  cacheTableColumns(tableName, columns)
  return columns
}

function reconfigureSqlCompletions() {
  if (!editorView) return
  editorView.dispatch({
    effects: [
      sqlConfigCompartment.reconfigure(
        createSqlLanguageSupport(
          tables.value,
          columnCache.value,
          preview.value.currentSchema,
          fetchAndCacheTableColumns
        )
      ),
      sqlAutocompleteCompartment.reconfigure(
        createSqlAutocompleteExtensionForTables(
          tables.value,
          columnCache.value,
          fetchAndCacheTableColumns
        )
      )
    ]
  })
}

/** 后台分批预加载列信息，便于 SELECT / WHERE 字段补全。 */
async function prefetchAllTableColumns() {
  const token = ++columnPrefetchToken
  const pendingTables = tables.value.filter(item => !columnCache.value[item.tableName]?.length)
  const concurrency = 6
  let cursor = 0
  let loadedCount = 0

  async function worker() {
    while (cursor < pendingTables.length) {
      if (token !== columnPrefetchToken) return
      const table = pendingTables[cursor++]
      try {
        const res = await listSqlQueryColumns(table.tableName)
        if (token !== columnPrefetchToken) return
        cacheTableColumns(table.tableName, res.data || [], false)
        loadedCount += 1
        if (loadedCount % concurrency === 0 || loadedCount === pendingTables.length) {
          reconfigureSqlCompletions()
        }
      } catch {
        // 单表失败不影响其它表补全
      }
    }
  }

  if (!pendingTables.length) return
  await Promise.all(
    Array.from({ length: Math.min(concurrency, pendingTables.length) }, () => worker())
  )
  if (token === columnPrefetchToken && loadedCount > 0) {
    reconfigureSqlCompletions()
  }
}

function applyEditorFontSize() {
  if (!editorRef.value) return
  editorRef.value.style.setProperty('--cm-font-size', `${editorFontSize.value}px`)
}

function handleEditorWheel(event) {
  if (!event.ctrlKey) return
  event.preventDefault()
  event.stopPropagation()
  const step = event.deltaY < 0 ? 1 : -1
  editorFontSize.value = Math.min(EDITOR_FONT_MAX, Math.max(EDITOR_FONT_MIN, editorFontSize.value + step))
  applyEditorFontSize()
}

function bindEditorWheelZoom() {
  unbindEditorWheelZoom()
  if (!editorRef.value) return
  editorWheelHandler = handleEditorWheel
  editorRef.value.addEventListener('wheel', editorWheelHandler, { passive: false })
}

function unbindEditorWheelZoom() {
  if (editorRef.value && editorWheelHandler) {
    editorRef.value.removeEventListener('wheel', editorWheelHandler)
  }
  editorWheelHandler = null
}

/** 根据主面板可用高度计算编辑器最大高度。 */
function getEditorHeightMax(available) {
  const panelHeight = available > 0 ? available : 600
  return Math.max(EDITOR_HEIGHT_MIN, panelHeight - RESULT_MIN_HEIGHT - PANEL_RESIZER_HEIGHT)
}

/** 按可用空间同步编辑器高度，保证结果区默认可见。 */
function syncEditorPanelHeight() {
  if (editorResizing) return
  const available = mainPanelRef.value?.clientHeight ?? 0
  if (available <= 0) return
  const maxHeight = getEditorHeightMax(available)
  const preferred = Math.round(available * EDITOR_HEIGHT_RATIO)
  const target = Math.min(
    Math.max(preferred, EDITOR_HEIGHT_MIN),
    Math.min(EDITOR_HEIGHT_PREFERRED_MAX, maxHeight)
  )
  editorPanelHeight.value = target
}

function onWindowResize() {
  if (windowResizeTimer) return
  windowResizeTimer = setTimeout(() => {
    windowResizeTimer = null
    syncEditorPanelHeight()
  }, 150)
}

function onEditorResizeMove(event) {
  if (!editorResizing) return
  const delta = event.clientY - editorResizeStartY
  const available = mainPanelRef.value?.clientHeight ?? 600
  const maxHeight = getEditorHeightMax(available)
  editorPanelHeight.value = Math.min(
    maxHeight,
    Math.max(EDITOR_HEIGHT_MIN, editorResizeStartHeight + delta)
  )
}

function onEditorResizeEnd() {
  editorResizing = false
  document.removeEventListener('mousemove', onEditorResizeMove)
  document.removeEventListener('mouseup', onEditorResizeEnd)
  window.removeEventListener('blur', onEditorResizeEnd)
  document.body.style.cursor = ''
  document.body.style.userSelect = ''
}

function onEditorResizeStart(event) {
  editorResizing = true
  editorResizeStartY = event.clientY
  editorResizeStartHeight = editorPanelHeight.value
  document.addEventListener('mousemove', onEditorResizeMove)
  document.addEventListener('mouseup', onEditorResizeEnd)
  window.addEventListener('blur', onEditorResizeEnd)
  document.body.style.cursor = 'row-resize'
  document.body.style.userSelect = 'none'
}

function getEditorSql() {
  return editorView ? editorView.state.doc.toString() : ''
}

/** 执行时优先取编辑器选中片段，无选中则取全文。 */
function getEditorSqlForExecute() {
  if (!editorView) {
    return ''
  }
  const { from, to } = editorView.state.selection.main
  if (from !== to) {
    return editorView.state.doc.sliceString(from, to)
  }
  return editorView.state.doc.toString()
}

function setEditorSql(text) {
  const sql = text ?? ''
  if (!editorView) {
    pendingEditorSql = sql
    return
  }
  pendingEditorSql = ''
  editorView.dispatch({
    changes: { from: 0, to: editorView.state.doc.length, insert: sql }
  })
}

/** 将焦点移入 SQL 编辑器，便于继续编辑或快捷键执行。 */
function focusEditor() {
  if (!editorView) {
    return
  }
  editorView.focus()
}

function runExecuteFromEditor() {
  handleExecute()
  return true
}

/** Tab：有补全弹层时选中当前项，否则缩进。 */
function tabCompletionOrIndent(view) {
  return acceptCompletion(view) || indentWithTab(view)
}

/** 排除 Tab，改由 tabCompletionOrIndent 统一处理。 */
const editorCompletionKeymap = completionKeymap.filter(binding => binding.key !== 'Tab')

function initEditor() {
  if (!editorRef.value) return
  const extensions = [
    lineNumbers(),
    highlightActiveLine(),
    history(),
    sqlConfigCompartment.of(
      createSqlLanguageSupport(
        tables.value,
        columnCache.value,
        preview.value.currentSchema,
        fetchAndCacheTableColumns
      )
    ),
    sqlAutocompleteCompartment.of(
      createSqlAutocompleteExtensionForTables(
        tables.value,
        columnCache.value,
        fetchAndCacheTableColumns
      )
    ),
    placeholder('输入 SQL，选中片段后 F8/Ctrl+Enter 仅执行选中，Ctrl+Space 补全'),
    EditorView.lineWrapping,
    Prec.highest(keymap.of([
      { key: 'Tab', run: tabCompletionOrIndent },
      { key: 'Ctrl-Enter', run: runExecuteFromEditor },
      { key: 'Mod-Enter', run: runExecuteFromEditor },
      { key: 'F8', run: runExecuteFromEditor }
    ])),
    EditorView.domEventHandlers({
      keydown(event) {
        if ((event.ctrlKey || event.metaKey) && event.key === 'Enter') {
          event.preventDefault()
          handleExecute()
          return true
        }
        if (event.key === 'F8') {
          event.preventDefault()
          handleExecute()
          return true
        }
        return false
      }
    }),
    keymap.of([
      ...historyKeymap,
      ...editorCompletionKeymap,
      ...defaultKeymap
    ]),
    EditorView.updateListener.of(() => {})
  ]
  if (darkEditor.value) {
    extensions.push(oneDark)
  }
  editorView = new EditorView({
    state: EditorState.create({
      doc: '',
      extensions
    }),
    parent: editorRef.value
  })
  applyEditorFontSize()
  bindEditorWheelZoom()
  if (pendingEditorSql) {
    const sql = pendingEditorSql
    pendingEditorSql = ''
    editorView.dispatch({
      changes: { from: 0, to: editorView.state.doc.length, insert: sql }
    })
  }
}

function rebuildEditorTheme() {
  if (!editorRef.value) return
  const sql = getEditorSql()
  unbindEditorWheelZoom()
  editorView?.destroy()
  editorView = null
  initEditor()
  setEditorSql(sql)
}

watch(darkEditor, () => {
  rebuildEditorTheme()
})

function loadPreview() {
  previewSqlQuery().then(res => {
    preview.value = res.data || {}
    if (!localStorage.getItem(ROW_LIMIT_KEY)) {
      rowLimit.value = preview.value.defaultMaxRows ?? 100
    }
    reconfigureSqlCompletions()
  }).catch(() => {
    proxy.$modal.msgError('加载数据源信息失败，请确认已使用 admin 账号登录')
  })
}

function loadTables() {
  listSqlQueryTables().then(res => {
    tables.value = sortTableList(res.data || [])
    reconfigureSqlCompletions()
    prefetchAllTableColumns()
    if (!tables.value.length) {
      proxy.$modal.msgWarning('未读取到数据库表，请检查当前连接库名和账号权限')
    }
  }).catch(err => {
    proxy.$modal.msgError(resolveExecuteError(err) || '加载表清单失败')
  })
}

function loadWriteAuthStatus() {
  getSqlQueryWriteAuthStatus().then(res => {
    writeAuth.value = res.data || { authorized: false, remainingSeconds: 0 }
  })
}

function loadTransactionStatus() {
  getSqlQueryTransactionStatus().then(res => {
    transactionStatus.value = res.data || { pending: false, sessionActive: false, idleSecondsRemaining: 0 }
  }).catch(() => {
    transactionStatus.value = { pending: false, sessionActive: false, idleSecondsRemaining: 0 }
  })
}

function loadRowLimitFromStorage() {
  try {
    const raw = localStorage.getItem(ROW_LIMIT_KEY)
    if (raw) {
      const parsed = Number.parseInt(raw, 10)
      if (!Number.isNaN(parsed) && parsed > 0) {
        rowLimit.value = parsed
      }
    }
  } catch {
    // ignore
  }
}

function persistRowLimit() {
  const cap = preview.value.maxRowsCap ?? 1000
  if (!rowLimit.value || rowLimit.value < 1) {
    rowLimit.value = preview.value.defaultMaxRows ?? 100
  }
  rowLimit.value = Math.min(rowLimit.value, cap)
  localStorage.setItem(ROW_LIMIT_KEY, String(rowLimit.value))
}

function buildResultTabLabel(item) {
  const index = item.statementIndex ?? 1
  const type = item.sqlType || 'SQL'
  const preview = (item.sqlPreview || '').replace(/\s+/g, ' ').trim()
  const shortPreview = preview.length > 18 ? `${preview.slice(0, 18)}…` : preview
  if (shortPreview) {
    return `#${index} ${type} · ${shortPreview}`
  }
  if (item.rowCount != null && type === 'QUERY') {
    return `#${index} ${type} · ${item.rowCount} 行`
  }
  return `#${index} ${type}`
}

function buildStatementSubTitle(tab) {
  const parts = []
  if (tab.rowCount != null) {
    parts.push(`${tab.rowCount} 行`)
  }
  if (tab.executionMs != null) {
    parts.push(`${tab.executionMs} ms`)
  }
  return parts.join(' · ')
}

function isResultEditMode(tabKey) {
  return Boolean(resultEditModeMap.value[tabKey])
}

function canEditResultGrid(tab) {
  if (!tab || tab.sqlType !== 'QUERY' || !tab.columns?.length) {
    return false
  }
  const tableName = tabTableNameMap.value[tab.key]
  const pkCols = tabPkColumnsMap.value[tab.key]
  return tableName && pkCols?.length > 0
}

function isGridPkColumn(tab, colName) {
  return (tabPkColumnsMap.value[tab.key] || []).includes(colName)
}

/** 获取结果 Tab 源行（含未提交变更，不含客户端筛选）。 */
function getResultSourceRows(tab) {
  if (isResultEditMode(tab.key) && editableRowsMap.value[tab.key]) {
    return editableRowsMap.value[tab.key]
  }
  const pkCols = tabPkColumnsMap.value[tab.key] || []
  const pending = pendingGridChangesMap.value[tab.key]
  let rows = tab.rows || []
  if (!pending) {
    return rows
  }
  const deletedSet = new Set(pending.deletedRowKeys || [])
  return rows
    .filter(row => !deletedSet.has(buildGridRowKey(pkCols, row)))
    .map(row => {
      const rowKey = buildGridRowKey(pkCols, row)
      const cellChanges = pending.cellChanges?.[rowKey]
      return cellChanges ? { ...row, ...cellChanges } : row
    })
}

function getTableDisplayRows(tab) {
  const sourceRows = getResultSourceRows(tab)
  if (isResultEditMode(tab.key)) {
    return sourceRows
  }
  const filterExpr = resultFilterMap.value[tab.key]
  if (!filterExpr?.trim()) {
    return sourceRows
  }
  const columnNames = (tab.columns || []).map(item => item.name)
  return applyResultFilterRows(sourceRows, filterExpr, columnNames).rows
}

/** 筛选输入框占位提示。 */
function buildResultFilterPlaceholder(tab) {
  const sampleCol = tab?.columns?.[0]?.name || 'column_name'
  return `筛选条件，如 ${sampleCol} = 'value'，支持 AND / OR`
}

function clearActiveResultFilter() {
  activeResultFilterText.value = ''
}

/** 复制合并筛选条件后的完整 SQL。 */
function copyActiveFilteredSql() {
  const sql = activeFilteredSql.value
  if (!sql) {
    proxy.$modal.msgWarning('暂无完整 SQL 可复制，请确认已执行查询且筛选条件有效')
    return
  }
  copyTextToClipboard(sql)
}

/** 将合并筛选后的 SQL 写入编辑器。 */
function fillActiveFilteredSqlToEditor() {
  const sql = activeFilteredSql.value
  if (!sql) {
    proxy.$modal.msgWarning('暂无完整 SQL 可填充，请确认已执行查询且筛选条件有效')
    return
  }
  setEditorSql(sql)
  resultFilterPopoverVisible.value = false
  nextTick(() => focusEditor())
}

/** 构建单元格右键快速筛选菜单项。 */
function buildResultCellFilterMenuItems(menuState) {
  const columnName = menuState.columnName || 'column'
  const cellValue = menuState.cellValue
  const displayValue = formatCellDisplay(cellValue)
  const isEmpty = cellValue == null || displayValue === ''
  const preview = isEmpty ? '空' : (displayValue.length > 24 ? `${displayValue.slice(0, 24)}…` : displayValue)

  const items = [
    { key: 'eq', label: `等于 ${preview}`, operator: '=', likePattern: null, disabled: isEmpty },
    { key: 'ne', label: `不等于 ${preview}`, operator: '<>', likePattern: null, disabled: isEmpty },
    { key: 'contains', label: `包含 ${preview}`, operator: 'LIKE', likePattern: `%${displayValue}%`, disabled: isEmpty },
    { key: 'not-contains', label: `不包含 ${preview}`, operator: 'NOT LIKE', likePattern: `%${displayValue}%`, disabled: isEmpty },
    { key: 'starts', label: `开头是 ${preview}`, operator: 'LIKE', likePattern: `${displayValue}%`, disabled: isEmpty },
    { key: 'ends', label: `结尾是 ${preview}`, operator: 'LIKE', likePattern: `%${displayValue}`, disabled: isEmpty },
    { key: 'null', label: '为空', operator: 'IS NULL', likePattern: null, disabled: !isEmpty },
    { key: 'not-null', label: '不为空', operator: 'IS NOT NULL', likePattern: null, disabled: isEmpty }
  ]
  return items.filter(item => !item.disabled)
}

/** 显示结果集单元格右键菜单。 */
function showResultCellContextMenu(event, tab, columnName, cellValue) {
  if (isResultEditMode(tab.key)) {
    return
  }
  hideTableContextMenu()
  resultCellContextMenu.visible = true
  resultCellContextMenu.x = event.clientX
  resultCellContextMenu.y = event.clientY
  resultCellContextMenu.tabKey = tab.key
  resultCellContextMenu.columnName = columnName
  resultCellContextMenu.cellValue = cellValue
}

/** 关闭结果集单元格右键菜单。 */
function hideResultCellContextMenu() {
  resultCellContextMenu.visible = false
  resultCellContextMenu.tabKey = ''
  resultCellContextMenu.columnName = ''
  resultCellContextMenu.cellValue = null
}

/** 应用单元格右键快速筛选。 */
function handleResultCellQuickFilter(operator, likePattern) {
  const tabKey = resultCellContextMenu.tabKey
  const columnName = resultCellContextMenu.columnName
  const cellValue = resultCellContextMenu.cellValue
  hideResultCellContextMenu()
  if (!tabKey || !columnName) {
    return
  }
  let condition = ''
  if (operator === 'IS NULL' || operator === 'IS NOT NULL') {
    condition = buildQuickFilterCondition(columnName, operator)
  } else if (operator === 'LIKE' || operator === 'NOT LIKE') {
    condition = buildQuickFilterCondition(columnName, operator, likePattern)
  } else {
    condition = buildQuickFilterCondition(columnName, operator, cellValue)
  }
  const currentExpr = resultFilterMap.value[tabKey] || ''
  resultFilterMap.value = {
    ...resultFilterMap.value,
    [tabKey]: appendFilterCondition(currentExpr, condition)
  }
  resultFilterPopoverVisible.value = true
}

/** 复制单元格值。 */
function handleResultCellCopyValue() {
  const value = resultCellContextMenu.cellValue
  hideResultCellContextMenu()
  copyTextToClipboard(value)
}

/** 未提交事务下，单元格是否属于待落库变更。 */
function isResultCellPending(tab, row, colName) {
  if (!transactionStatus.value.pending) {
    return false
  }
  const pending = pendingGridChangesMap.value[tab.key]
  if (!pending?.cellChanges) {
    return false
  }
  const pkCols = tabPkColumnsMap.value[tab.key] || []
  const rowKey = buildGridRowKey(pkCols, row)
  return pending.cellChanges[rowKey]?.[colName] !== undefined
}

/** 编辑模式下，单元格相对进入编辑时的值是否已修改。 */
function isResultCellDirtyInEdit(tab, row, colName) {
  if (!isResultEditMode(tab.key)) {
    return false
  }
  const pkCols = tabPkColumnsMap.value[tab.key] || []
  const rowKey = buildGridRowKey(pkCols, row)
  const original = (originalRowsMap.value[tab.key] || []).find(item => buildGridRowKey(pkCols, item) === rowKey)
  if (!original) {
    return false
  }
  return !isCellValueEqual(original[colName], row[colName])
}

function clearPendingGridChanges(tabKey) {
  if (tabKey) {
    const next = { ...pendingGridChangesMap.value }
    delete next[tabKey]
    pendingGridChangesMap.value = next
    return
  }
  pendingGridChangesMap.value = {}
}

/** 网格保存成功后，将本次编辑差异合并进未提交展示态。 */
function applyPendingGridChangesFromEdit(tab) {
  const pkCols = tabPkColumnsMap.value[tab.key] || []
  const incoming = buildPendingGridChanges({
    pkColumns: pkCols,
    originalRows: originalRowsMap.value[tab.key] || [],
    editedRows: editableRowsMap.value[tab.key] || [],
    deletedRows: deletedRowsMap.value[tab.key] || []
  })
  const merged = mergePendingGridChanges(pendingGridChangesMap.value[tab.key], incoming)
  if (!Object.keys(merged.cellChanges || {}).length && !(merged.deletedRowKeys || []).length) {
    clearPendingGridChanges(tab.key)
    return
  }
  pendingGridChangesMap.value = {
    ...pendingGridChangesMap.value,
    [tab.key]: merged
  }
}

/** 刷新指定结果 Tab 的查询行数据（提交/回滚后同步列表）。 */
function updateResultTabRows(tabKey, data) {
  if (!data || data.sqlType !== 'QUERY') {
    return
  }
  if (result.value.batchMode && result.value.statementResults?.length) {
    const stmt = result.value.statementResults.find(item => String(item.statementIndex) === tabKey)
    if (stmt) {
      stmt.rows = data.rows || []
      stmt.rowCount = data.rowCount
    }
  } else {
    result.value.rows = data.rows || []
    result.value.rowCount = data.rowCount
  }
}

/** 重新执行当前 QUERY Tab 的源 SQL，清除未提交展示覆盖。 */
function refreshActiveQueryResult() {
  const tab = activeQueryTab.value
  if (!tab) {
    clearPendingGridChanges()
    return Promise.resolve()
  }
  const sql = tabSourceSqlMap.value[tab.key]
  if (!sql?.trim()) {
    clearPendingGridChanges(tab.key)
    return Promise.resolve()
  }
  return executeSqlQuery({ sql, maxRows: rowLimit.value }).then(res => {
    updateResultTabRows(tab.key, res.data)
    clearPendingGridChanges(tab.key)
    refreshTransactionStateFromResult(res.data)
  }).catch(err => {
    showExecuteError(resolveExecuteError(err))
  })
}

function getResultTableRowKey(tab) {
  const pkCols = tabPkColumnsMap.value[tab.key] || []
  return (row) => {
    if (pkCols.length) {
      return buildGridRowKey(pkCols, row)
    }
    return JSON.stringify(row)
  }
}

function handleResultSelectionChange(tab, rows) {
  resultSelectionMap.value[tab.key] = rows || []
}

function hasSelectedResultRows(tab) {
  return (resultSelectionMap.value[tab.key] || []).length > 0
}

function clearGridEditState() {
  resultEditModeMap.value = {}
  editableRowsMap.value = {}
  originalRowsMap.value = {}
  deletedRowsMap.value = {}
  resultSelectionMap.value = {}
  pendingGridChangesMap.value = {}
  resultFilterMap.value = {}
  tabSourceSqlMap.value = {}
  tabTableNameMap.value = {}
  tabPkColumnsMap.value = {}
  tabColumnTypeMap.value = {}
}

function prepareTabGridMeta(tabKey, sql, sqlType) {
  if (sqlType !== 'QUERY') {
    return
  }
  const tableName = parseTableNameFromSelectSql(sql)
  if (!tableName) {
    return
  }
  tabTableNameMap.value[tabKey] = tableName
  listSqlQueryColumns(tableName).then(res => {
    const meta = res.data || []
    const pkCols = extractPrimaryKeyColumns(meta)
    tabPkColumnsMap.value[tabKey] = pkCols
    const typeMap = {}
    meta.forEach(col => {
      typeMap[col.columnName] = col.dataType
    })
    tabColumnTypeMap.value[tabKey] = typeMap
  }).catch(() => {
    tabPkColumnsMap.value[tabKey] = []
  })
}

function bindResultGridContext(executedStatements, resultData) {
  clearGridEditState()
  if (!resultData) {
    return
  }
  if (resultData.batchMode && resultData.statementResults?.length) {
    resultData.statementResults.forEach(stmt => {
      const key = String(stmt.statementIndex)
      const sql = executedStatements[stmt.statementIndex - 1] || stmt.sqlPreview || ''
      tabSourceSqlMap.value[key] = sql
      prepareTabGridMeta(key, sql, stmt.sqlType)
    })
    return
  }
  if (resultData.sqlType) {
    const sql = executedStatements[0] || ''
    tabSourceSqlMap.value['1'] = sql
    prepareTabGridMeta('1', sql, resultData.sqlType)
  }
}

async function enterResultEditMode(tab) {
  if (!writeAuth.value.authorized) {
    proxy.$modal.msgWarning('编辑结果集需先授权写权限')
    openWriteAuthDialog()
    return
  }
  if (!canEditResultGrid(tab)) {
    proxy.$modal.msgWarning('仅支持可解析表名且存在主键的单表 SELECT 结果编辑')
    return
  }
  resultEditModeMap.value[tab.key] = true
  const displayRows = getTableDisplayRows(tab)
  originalRowsMap.value[tab.key] = JSON.parse(JSON.stringify(displayRows))
  editableRowsMap.value[tab.key] = JSON.parse(JSON.stringify(displayRows))
  deletedRowsMap.value[tab.key] = []
  resultSelectionMap.value[tab.key] = []
}

function cancelResultEditMode(tab) {
  if (!tab) {
    return
  }
  resultEditModeMap.value[tab.key] = false
  delete editableRowsMap.value[tab.key]
  delete originalRowsMap.value[tab.key]
  delete deletedRowsMap.value[tab.key]
  delete resultSelectionMap.value[tab.key]
}

function deleteSelectedResultRows(tab) {
  const selected = resultSelectionMap.value[tab.key] || []
  if (!selected.length) {
    return
  }
  const pkCols = tabPkColumnsMap.value[tab.key] || []
  const editable = editableRowsMap.value[tab.key] || []
  const deleted = deletedRowsMap.value[tab.key] || []
  const deleteKeys = new Set(selected.map(row => pkCols.map(c => row[c]).join('\0')))
  selected.forEach(row => deleted.push({ ...row }))
  editableRowsMap.value[tab.key] = editable.filter(row =>
    !deleteKeys.has(pkCols.map(c => row[c]).join('\0'))
  )
  deletedRowsMap.value[tab.key] = deleted
  resultSelectionMap.value[tab.key] = []
}

function openGridSavePreview() {
  const tab = activeQueryTab.value
  if (!tab) {
    return
  }
  try {
    const sqlList = buildGridChangeSqlList({
      tableName: tabTableNameMap.value[tab.key],
      pkColumns: tabPkColumnsMap.value[tab.key],
      columns: tab.columns,
      columnTypeMap: tabColumnTypeMap.value[tab.key],
      originalRows: originalRowsMap.value[tab.key] || [],
      editedRows: editableRowsMap.value[tab.key] || [],
      deletedRows: deletedRowsMap.value[tab.key] || []
    })
    if (!sqlList.length) {
      proxy.$modal.msgWarning('没有可保存的变更')
      return
    }
    sqlPreviewMode.value = 'grid'
    gridSqlPreviewText.value = sqlList.join(';\n')
    gridSqlPreviewVisible.value = true
  } catch (err) {
    proxy.$modal.msgError(err.message || '生成 SQL 失败')
  }
}

function confirmGridSave() {
  const tab = activeQueryTab.value
  const sql = gridSqlPreviewText.value.trim()
  if (!sql || !tab) {
    return
  }
  gridSqlPreviewVisible.value = false
  executing.value = true
  executeError.value = ''
  startExecuteTimer()
  executeSqlQuery({ sql, maxRows: rowLimit.value }).then(res => {
    refreshTransactionStateFromResult(res.data)
    applyPendingGridChangesFromEdit(tab)
    cancelResultEditMode(tab)
    proxy.$modal.msgSuccess('变更 SQL 已执行，请点击结果区「提交」使数据落库')
  }).catch(err => {
    showExecuteError(resolveExecuteError(err))
  }).finally(() => {
    executing.value = false
    stopExecuteTimer()
    sqlPreviewMode.value = 'grid'
  })
}

function switchResultTab(tabKey) {
  if (activeResultTab.value === tabKey) {
    return
  }
  const current = resultTabs.value.find(item => item.key === activeResultTab.value)
  if (current && isResultEditMode(current.key)) {
    proxy.$modal.msgWarning('请先保存或取消当前结果集的编辑')
    return
  }
  resultFilterPopoverVisible.value = false
  activeResultTab.value = tabKey
}

/** 获取当前结果 Tab 应展示的全部列。 */
function getVisibleColumns(tab) {
  return tab.columns || []
}

/** 按列名与行数据计算列宽（短列固定 width，长列 min-width）。 */
function getResultColumnProps(tab, col) {
  return resolveResultColumnProps(col.name, getTableDisplayRows(tab), formatCellDisplay)
}

/** 汇总结果表最小宽度，用于触发横向滚动。 */
function getResultTableMinWidth(tab) {
  let totalWidth = isResultEditMode(tab.key) ? 42 : 0
  for (const col of tab.columns || []) {
    const props = getResultColumnProps(tab, col)
    totalWidth += props.width || props.minWidth || 80
  }
  return totalWidth
}

/** 列头 tooltip：列名 + 类型 + 注释。 */
function buildColumnHeaderTitle(col) {
  const parts = [col.name]
  if (col.typeName) {
    parts.push(col.typeName)
  }
  if (col.comment) {
    parts.push(col.comment)
  }
  parts.push('双击复制列名')
  return parts.join(' · ')
}

/** 清除浏览器文本选中态，避免双击复制时出现蓝色选区。 */
function clearTextSelection() {
  const selection = window.getSelection?.()
  if (selection?.removeAllRanges) {
    selection.removeAllRanges()
    return
  }
  if (document.selection?.empty) {
    document.selection.empty()
  }
}

/** 双击复制入口：阻止默认选中与 tooltip 干扰。 */
function handleCopyDblClick(event, value) {
  event.preventDefault()
  event.stopPropagation()
  clearTextSelection()
  copyTextToClipboard(value)
}

/** 单元格展示值。 */
function formatCellDisplay(value) {
  if (value == null) {
    return ''
  }
  return String(value)
}

/** 复制提示中展示的内容摘要（过长截断）。 */
function formatCopyToastPreview(text) {
  if (!text) {
    return '（空）'
  }
  const maxLen = 600
  if (text.length > maxLen) {
    return `${text.slice(0, maxLen)}…`
  }
  return text
}

/** 屏幕中央展示「已复制」及复制内容。 */
function showCopySuccessToast(text) {
  copyToastContent.value = formatCopyToastPreview(text)
  copyToastVisible.value = true
  if (copyToastTimer) {
    clearTimeout(copyToastTimer)
  }
  const duration = text && text.length > 80 ? 2200 : 1600
  copyToastTimer = setTimeout(() => {
    copyToastVisible.value = false
    copyToastTimer = null
  }, duration)
}

/** 双击复制到剪贴板。 */
async function copyTextToClipboard(value) {
  const text = value == null ? '' : String(value)
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text)
    } else {
      copyTextByFallback(text)
    }
    clearTextSelection()
    showCopySuccessToast(text)
  } catch {
    try {
      copyTextByFallback(text)
      clearTextSelection()
      showCopySuccessToast(text)
    } catch {
      ElMessage.error({ message: '复制失败', duration: 1500 })
    }
  }
}

/** 剪贴板降级方案。 */
function copyTextByFallback(text) {
  const textarea = document.createElement('textarea')
  textarea.value = text
  textarea.style.position = 'fixed'
  textarea.style.opacity = '0'
  document.body.appendChild(textarea)
  textarea.select()
  document.execCommand('copy')
  document.body.removeChild(textarea)
}

function startAuthPolling() {
  stopAuthPolling()
  loadWriteAuthStatus()
  loadTransactionStatus()
  authPollTimer = setInterval(() => {
    loadWriteAuthStatus()
    loadTransactionStatus()
  }, 30000)
}

function stopAuthPolling() {
  if (authPollTimer) {
    clearInterval(authPollTimer)
    authPollTimer = null
  }
}

function buildTableSelectSql(tableName) {
  const maxRows = rowLimit.value || preview.value.defaultMaxRows || 100
  return `SELECT * FROM ${tableName} LIMIT ${maxRows};`
}

function loadTableColumns(tableName) {
  columnsLoading.value = true
  return listSqlQueryColumns(tableName).then(res => {
    columnList.value = res.data || []
    cacheTableColumns(tableName, columnList.value)
    return columnList.value
  }).finally(() => {
    columnsLoading.value = false
  })
}

/** 加载表结构设计（列信息抽屉 / 结构编辑）。 */
function loadTableDesign(tableName) {
  columnsLoading.value = true
  return getSqlQueryTableDesign(tableName).then(res => {
    const design = res.data || {}
    tableDesignMeta.value = {
      primaryKeyConstraintName: design.primaryKeyConstraintName || '',
      primaryKeyColumns: design.primaryKeyColumns || []
    }
    columnList.value = (design.columns || []).map(col => ({
      ...col,
      dataTypeDisplay: formatColumnTypeDisplay(col)
    }))
    cacheTableColumns(tableName, columnList.value)
    return columnList.value
  }).finally(() => {
    columnsLoading.value = false
  })
}

/** 点击左侧表名：自动填充 SELECT 模板并执行查询。 */
function handleTableClick(item) {
  selectedTable.value = item.tableName
  const sql = buildTableSelectSql(item.tableName)
  setEditorSql(sql)
  nextTick(() => focusEditor())
  loadTableColumns(item.tableName)
  handleExecute(sql)
}

function openColumnDrawer(tableName) {
  const targetTable = tableName || selectedTable.value
  if (!targetTable) {
    proxy.$modal.msgWarning('请先在左侧选择一张表')
    return
  }
  selectedTable.value = targetTable
  cancelColumnInfoEditMode()
  loadTableDesign(targetTable).then(() => {
    columnDrawerVisible.value = true
  })
}

/** 进入列信息编辑模式（列名、类型、可空、主键、注释）。 */
function enterColumnInfoEditMode() {
  if (!writeAuth.value.authorized) {
    proxy.$modal.msgWarning('编辑表结构需先授权写权限')
    openWriteAuthDialog()
    return
  }
  if (!columnList.value.length) {
    proxy.$modal.msgWarning('暂无列信息可编辑')
    return
  }
  originalTableDesignMeta.value = JSON.parse(JSON.stringify(tableDesignMeta.value))
  originalColumnList.value = JSON.parse(JSON.stringify(
    columnList.value.map(col => ({
      ...col,
      originColumnName: col.columnName,
      dataTypeDisplay: col.dataTypeDisplay || formatColumnTypeDisplay(col)
    }))
  ))
  editableColumnList.value = JSON.parse(JSON.stringify(originalColumnList.value))
  columnInfoEditMode.value = true
}

/** 取消列信息编辑。 */
function cancelColumnInfoEditMode() {
  columnInfoEditMode.value = false
  editableColumnList.value = []
  originalColumnList.value = []
  originalTableDesignMeta.value = { primaryKeyConstraintName: '', primaryKeyColumns: [] }
}

function openColumnDesignSavePreview() {
  if (!selectedTable.value) {
    return
  }
  try {
    const sqlList = buildColumnDesignChangeSqlList({
      tableName: selectedTable.value,
      originalColumns: originalColumnList.value,
      editedColumns: editableColumnList.value,
      originalPrimaryKeyColumns: originalTableDesignMeta.value.primaryKeyColumns,
      primaryKeyConstraintName: originalTableDesignMeta.value.primaryKeyConstraintName
    })
    if (!sqlList.length) {
      proxy.$modal.msgWarning('没有可保存的变更')
      return
    }
    sqlPreviewMode.value = 'columnDesign'
    gridSqlPreviewText.value = sqlList.join(';\n')
    gridSqlPreviewVisible.value = true
  } catch (err) {
    proxy.$modal.msgError(err.message || '生成 SQL 失败')
  }
}

function confirmSqlPreviewSave() {
  if (sqlPreviewMode.value === 'columnDesign') {
    confirmColumnDesignSave()
    return
  }
  confirmGridSave()
}

function confirmColumnDesignSave() {
  const sql = gridSqlPreviewText.value.trim()
  if (!sql || !selectedTable.value) {
    return
  }
  gridSqlPreviewVisible.value = false
  executing.value = true
  executeError.value = ''
  startExecuteTimer()
  executeSqlQuery({ sql, maxRows: rowLimit.value }).then(res => {
    refreshTransactionStateFromResult(res.data)
    return loadTableDesign(selectedTable.value)
  }).then(() => {
    cancelColumnInfoEditMode()
    proxy.$modal.msgSuccess('表结构变更 SQL 已执行，请在结果区点击「提交」使变更落库')
  }).catch(err => {
    showExecuteError(resolveExecuteError(err))
  }).finally(() => {
    executing.value = false
    stopExecuteTimer()
    sqlPreviewMode.value = 'grid'
  })
}

/** 显示表浏览器右键菜单。 */
function showTableContextMenu(event, item) {
  hideResultCellContextMenu()
  tableContextMenu.visible = true
  tableContextMenu.x = event.clientX
  tableContextMenu.y = event.clientY
  tableContextMenu.table = item
}

/** 关闭表浏览器右键菜单。 */
function hideTableContextMenu() {
  tableContextMenu.visible = false
  tableContextMenu.table = null
}

/** 关闭所有右键菜单。 */
function hideAllContextMenus() {
  hideTableContextMenu()
  hideResultCellContextMenu()
}

function handleContextMenuQuery() {
  const item = tableContextMenu.table
  hideTableContextMenu()
  if (item) {
    handleTableClick(item)
  }
}

function handleContextMenuFillSql() {
  const item = tableContextMenu.table
  hideTableContextMenu()
  if (!item) {
    return
  }
  selectedTable.value = item.tableName
  setEditorSql(buildTableSelectSql(item.tableName))
  nextTick(() => focusEditor())
}

function handleContextMenuColumns() {
  const item = tableContextMenu.table
  hideTableContextMenu()
  if (!item) {
    return
  }
  openColumnDrawer(item.tableName)
}

function handleContextMenuExportDdl() {
  const item = tableContextMenu.table
  hideTableContextMenu()
  if (!item) {
    return
  }
  openTableDdlDialog(item.tableName)
}

function handleContextMenuCopyName() {
  const item = tableContextMenu.table
  hideTableContextMenu()
  if (!item) {
    return
  }
  copyTextToClipboard(item.tableName)
}

/** 打开表 DDL 预览弹窗。 */
function openTableDdlDialog(tableName) {
  selectedTable.value = tableName
  tableDdlTableName.value = tableName
  tableDdlText.value = ''
  tableDdlDialogVisible.value = true
  tableDdlLoading.value = true
  exportSqlQueryTableDdl(tableName).then(res => {
    tableDdlText.value = res.data?.ddlScript || ''
  }).catch(() => {
    tableDdlDialogVisible.value = false
  }).finally(() => {
    tableDdlLoading.value = false
  })
}

function copyTableDdlText() {
  if (!tableDdlText.value) {
    proxy.$modal.msgWarning('暂无 DDL 内容')
    return
  }
  copyTextToClipboard(tableDdlText.value)
}

function applyTableDdlToEditor() {
  if (!tableDdlText.value?.trim()) {
    proxy.$modal.msgWarning('暂无 DDL 内容')
    return
  }
  setEditorSql(tableDdlText.value)
  tableDdlDialogVisible.value = false
  nextTick(() => focusEditor())
}

function loadHistoryFromStorage() {
  try {
    const raw = sessionStorage.getItem(HISTORY_KEY)
    sqlHistory.value = raw ? JSON.parse(raw) : []
  } catch {
    sqlHistory.value = []
  }
}

function saveHistory(sql) {
  const trimmed = sql.trim()
  if (!trimmed) return
  const list = sqlHistory.value.filter(s => s !== trimmed)
  list.unshift(trimmed)
  sqlHistory.value = list.slice(0, MAX_HISTORY)
  sessionStorage.setItem(HISTORY_KEY, JSON.stringify(sqlHistory.value))
}

function loadHistorySql(sql) {
  setEditorSql(sql)
}

function selectHistorySql(sql) {
  loadHistorySql(sql)
  historyPopoverRef.value?.hide?.()
}

function handleFormat() {
  const sql = getEditorSql()
  const formatted = sql
    .replace(/\s+/g, ' ')
    .replace(/\s*,\s*/g, ',\n  ')
    .replace(/\bFROM\b/gi, '\nFROM')
    .replace(/\bWHERE\b/gi, '\nWHERE')
    .replace(/\bORDER BY\b/gi, '\nORDER BY')
    .replace(/\bGROUP BY\b/gi, '\nGROUP BY')
    .trim()
  setEditorSql(formatted)
}

function handleClear() {
  setEditorSql('')
  result.value = {}
  executeError.value = ''
  activeResultTab.value = ''
  selectedTable.value = ''
  columnList.value = []
}

function startExecuteTimer() {
  stopExecuteTimer()
  executeElapsedSec.value = 0
  executeElapsedTimer = setInterval(() => {
    executeElapsedSec.value += 1
  }, 1000)
}

function stopExecuteTimer() {
  if (executeElapsedTimer) {
    clearInterval(executeElapsedTimer)
    executeElapsedTimer = null
  }
}

function resolveExecuteError(err) {
  if (!err) return 'SQL 执行失败'
  if (typeof err === 'string') return err
  return err.message || err.msg || 'SQL 执行失败'
}

function showExecuteError(message) {
  executeError.value = message
  proxy.$modal.alertError(message)
}

function syncActiveResultTab() {
  const tabs = resultTabs.value
  if (!tabs.length) {
    activeResultTab.value = ''
    return
  }
  activeResultTab.value = tabs[tabs.length - 1].key
}

function refreshTransactionStateFromResult(data) {
  if (data && typeof data.transactionPending === 'boolean') {
    transactionStatus.value = {
      ...transactionStatus.value,
      pending: data.transactionPending,
      sessionActive: true
    }
  } else {
    loadTransactionStatus()
  }
}

function handleCommit() {
  committing.value = true
  let commitMessage = '事务已提交'
  commitSqlQueryTransaction().then(res => {
    refreshTransactionStateFromResult(res.data)
    commitMessage = res.data?.message || commitMessage
    return refreshActiveQueryResult()
  }).then(() => {
    proxy.$modal.msgSuccess(commitMessage)
  }).catch(err => {
    showExecuteError(resolveExecuteError(err))
  }).finally(() => {
    committing.value = false
  })
}

function handleRollback() {
  rollingBack.value = true
  let rollbackMessage = '事务已回滚'
  rollbackSqlQueryTransaction().then(res => {
    refreshTransactionStateFromResult(res.data)
    rollbackMessage = res.data?.message || rollbackMessage
    return refreshActiveQueryResult()
  }).then(() => {
    proxy.$modal.msgSuccess(rollbackMessage)
  }).catch(err => {
    showExecuteError(resolveExecuteError(err))
  }).finally(() => {
    rollingBack.value = false
  })
}

function handleExecute(sqlOverride) {
  const sql = (sqlOverride || getEditorSqlForExecute()).trim()
  if (!sql) {
    proxy.$modal.msgWarning('请输入 SQL')
    return
  }
  const executedStatements = splitSqlStatements(sql)
  executing.value = true
  executeError.value = ''
  result.value = {}
  activeResultTab.value = ''
  clearGridEditState()
  startExecuteTimer()
  executeSqlQuery({ sql, maxRows: rowLimit.value }).then(res => {
    result.value = res.data || {}
    saveHistory(sql)
    syncActiveResultTab()
    bindResultGridContext(executedStatements, res.data)
    refreshTransactionStateFromResult(res.data)
    if (result.value.batchMode) {
      proxy.$modal.msgSuccess(result.value.message || '批量 SQL 执行成功')
    } else if (result.value.message && result.value.sqlType !== 'QUERY') {
      proxy.$modal.msgSuccess(result.value.message)
    }
  }).catch(err => {
    showExecuteError(resolveExecuteError(err))
  }).finally(() => {
    executing.value = false
    stopExecuteTimer()
  })
}

function openWriteAuthDialog() {
  writePasswordInput.value = ''
  writeAuthDialogVisible.value = true
}

function submitWriteAuth() {
  if (!writePasswordInput.value) {
    proxy.$modal.msgWarning('请输入密码')
    return
  }
  authorizing.value = true
  authorizeSqlQueryWrite({ password: writePasswordInput.value }).then(res => {
    writeAuth.value = res.data || {}
    writeAuthDialogVisible.value = false
    proxy.$modal.msgSuccess('写权限授权成功')
  }).finally(() => {
    authorizing.value = false
  })
}

/** 进入页：尝试浏览器全屏（与顶部全屏按钮同款）。 */
async function enterBrowserFullscreenMode() {
  nextTick(() => syncEditorPanelHeight())
}

/** 离开页：若由本页触发的全屏则退出，不影响用户在其他页手动开启的全屏。 */
async function exitBrowserFullscreenMode() {
  if (false) {
    try {
      await Promise.resolve()
    } catch {
      // 退出全屏失败可忽略
    }
  }
}

/** 进入页：浏览器标题改为「数据库」。 */
function applyPageTitle() {
  document.title = PAGE_TITLE
}

/** 进入页：记录侧栏状态并收起，扩大 SQL 工作台可视区域。 */
function enterImmersiveSidebar() {
  nextTick(() => syncEditorPanelHeight())
}

/** 离开页：恢复进入前的侧栏展开状态。 */
function restoreSidebarLayout() {
  nextTick(() => syncEditorPanelHeight())
}

/** 进入页沉浸模式：隐藏顶栏 + 标题 + 侧栏 + 浏览器全屏 + 编辑器分屏。 */
function activatePageImmersiveMode() {
  applyPageTitle()
  nextTick(() => {
    syncEditorPanelHeight()
    nextTick(() => syncEditorPanelHeight())
  })
}

/** 离开页：恢复顶栏、浏览器全屏与侧栏。 */
function deactivatePageImmersiveMode() {
  nextTick(() => syncEditorPanelHeight())
}

/** 展开/收起系统侧栏（顶栏隐藏时无汉堡按钮）。 */
function toggleSystemSidebar() {
  appStore.sidebar.opened = !appStore.sidebar.opened
  appStore.sidebar.withoutAnimation = false
  if (appStore.sidebar.opened) {
    Cookies.set('sidebarStatus', 1)
  } else {
    Cookies.set('sidebarStatus', 0)
  }
}

onMounted(() => {
  loadRowLimitFromStorage()
  loadPreview()
  loadTables()
  loadHistoryFromStorage()
  startAuthPolling()
  window.addEventListener('resize', onWindowResize)
  document.addEventListener('click', hideAllContextMenus)
  activatePageImmersiveMode()
  nextTick(() => initEditor())
})

onActivated(() => {
  activatePageImmersiveMode()
})

onDeactivated(() => {
  deactivatePageImmersiveMode()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onWindowResize)
  document.removeEventListener('click', hideAllContextMenus)
  if (windowResizeTimer) {
    clearTimeout(windowResizeTimer)
    windowResizeTimer = null
  }
  if (copyToastTimer) {
    clearTimeout(copyToastTimer)
    copyToastTimer = null
  }
  copyToastVisible.value = false
  deactivatePageImmersiveMode()
  stopAuthPolling()
  stopExecuteTimer()
  unbindEditorWheelZoom()
  onEditorResizeEnd()
  if (transactionStatus.value.pending || transactionStatus.value.sessionActive) {
    rollbackSqlQueryTransaction().catch(() => {})
  }
  editorView?.destroy()
})
</script>

<style scoped lang="scss">
.sql-query-page {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  padding: 4px 6px;
  overflow: hidden;
  box-sizing: border-box;

  .workbench {
    display: flex;
    gap: 8px;
    flex: 1;
    min-height: 0;
    overflow: hidden;
    align-items: stretch;
  }

  .sidebar {
    width: 200px;
    flex-shrink: 0;
    height: 100%;
    background: #fff;
    border-radius: 8px;
    box-shadow: 0 2px 12px rgba(0, 0, 0, 0.06);
    display: flex;
    flex-direction: column;
    overflow: hidden;
    transition: width 0.2s ease;

    &.collapsed {
      width: 36px;
    }
  }

  .sidebar-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 4px;
    padding: 8px 10px;
    font-weight: 600;
    font-size: 12px;
    border-bottom: 1px solid #f0f0f0;
    background: #fafafa;
    min-height: 36px;
    flex-shrink: 0;
  }

  .sidebar.collapsed .sidebar-header {
    justify-content: center;
    padding: 8px 4px;
  }

  .sidebar-title {
    flex: 1;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .sidebar-toggle {
    padding: 4px;
    margin: 0;
    color: #606266;
  }

  .table-filter {
    margin: 8px;
    width: calc(100% - 16px);
    flex-shrink: 0;
  }

  .table-list-scroll {
    flex: 1;
    min-height: 0;
    overflow-y: auto;
    overflow-x: hidden;
    padding: 0 6px 8px;
  }

  .table-item {
    padding: 6px 8px;
    border-radius: 6px;
    cursor: pointer;
    margin-bottom: 2px;
    transition: background 0.15s;

    &:hover {
      background: #f0f7ff;
    }

    &.active {
      background: #e6f4ff;
      border-left: 3px solid #409eff;
    }
  }

  .table-name {
    font-size: 12px;
    font-weight: 500;
    font-family: Consolas, Monaco, 'Courier New', monospace;
    color: #303133;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .copyable-text {
    cursor: copy;
    user-select: none;
    -webkit-user-select: none;
  }

  .table-comment {
    font-size: 11px;
    color: #909399;
    margin-top: 1px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .main-panel {
    flex: 1;
    min-width: 0;
    height: 100%;
    display: flex;
    flex-direction: column;
    overflow: hidden;
  }

  .editor-wrap {
    flex-shrink: 0;
    min-height: 100px;
    position: relative;
  }

  .editor-card {
    height: 100%;
    border-radius: 8px;
    display: flex;
    flex-direction: column;

    :deep(.el-card__header) {
      flex-shrink: 0;
      padding: 8px 12px;
    }

    :deep(.el-card__body) {
      flex: 1;
      min-height: 0;
      padding-top: 8px;
      padding-bottom: 8px;
    }
  }

  .editor-card-header {
    flex-wrap: nowrap;
    align-items: center;
    gap: 10px;

    .card-header-left {
      flex-shrink: 0;
      white-space: nowrap;
    }
  }

  .toolbar-wrap {
    flex: 1;
    min-width: 0;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
  }

  .toolbar-meta-block {
    display: flex;
    flex-wrap: nowrap;
    align-items: center;
    gap: 6px;
    min-width: 0;
    flex: 1;
    overflow-x: auto;
    overflow-y: hidden;
  }

  .toolbar-actions-right {
    display: inline-flex;
    flex-wrap: nowrap;
    align-items: center;
    gap: 6px;
    flex-shrink: 0;
    margin-left: auto;
  }

  .toolbar-meta {
    display: flex;
    align-items: center;
    gap: 6px;
    flex-wrap: nowrap;
    flex-shrink: 0;
    white-space: nowrap;
  }

  .result-header-actions {
    display: inline-flex;
    flex-wrap: nowrap;
    flex-shrink: 0;
    align-items: center;
    gap: 0;
  }

  .result-grid-actions {
    display: flex;
    gap: 6px;
    flex-wrap: nowrap;
    flex-shrink: 0;
    align-items: center;
    padding: 4px 10px;
    border-radius: 8px;
    background: linear-gradient(180deg, #fffbf0 0%, #fff7e6 100%);
    border: 1px solid #f3d19e;
  }

  .result-primary-actions {
    display: inline-flex;
    flex-wrap: nowrap;
    flex-shrink: 0;
    align-items: center;
    gap: 6px;
    margin-left: 20px;
    padding-left: 16px;
    border-left: 2px solid #e4e7ed;
  }

  .sql-action-btn {
    min-width: 0;
    padding: 0 12px;
    font-size: 13px;
    font-weight: 600;
    letter-spacing: 0.01em;

    :deep(.el-icon) {
      font-size: 14px;
    }
  }

  .sql-action-btn--execute {
    box-shadow: 0 1px 6px rgba(64, 158, 255, 0.32);

    &:not(.is-disabled):hover {
      box-shadow: 0 2px 10px rgba(64, 158, 255, 0.42);
    }
  }

  .sql-action-btn--commit:not(.is-disabled) {
    box-shadow: 0 1px 6px rgba(103, 194, 58, 0.28);
  }

  .sql-action-btn--rollback:not(.is-disabled) {
    font-weight: 700;
  }

  .sql-action-btn--edit {
    min-width: 72px;
    padding: 0 16px;
    font-size: 14px;
    font-weight: 700;

    :deep(.el-icon) {
      font-size: 16px;
    }

    &:not(.is-disabled) {
      box-shadow: 0 2px 12px rgba(230, 162, 60, 0.45);
    }

    &:not(.is-disabled):hover {
      box-shadow: 0 3px 14px rgba(230, 162, 60, 0.55);
    }
  }

  .panel-resizer {
    flex-shrink: 0;
    height: 10px;
    cursor: row-resize;
    display: flex;
    align-items: center;
    justify-content: center;
    user-select: none;

    &:hover .panel-resizer-line,
    &:active .panel-resizer-line {
      background: #409eff;
    }
  }

  .panel-resizer-line {
    width: 48px;
    height: 4px;
    border-radius: 2px;
    background: #dcdfe6;
    transition: background 0.15s;
  }

  .result-card {
    flex: 1;
    min-height: 0;
    border-radius: 8px;
    display: flex;
    flex-direction: column;
    overflow: hidden;

    :deep(.el-card__body) {
      flex: 1;
      min-height: 120px;
      overflow: hidden;
      display: flex;
      flex-direction: column;
    }
  }

  .result-body {
    flex: 1;
    min-height: 120px;
    overflow-y: auto;
    overflow-x: hidden;
    position: relative;
  }

  .batch-summary {
    margin-bottom: 12px;
  }

  .batch-summary-title {
    margin-bottom: 8px;
    font-size: 13px;
    color: #606266;
  }

  .batch-table {
    width: 100%;
  }

  .batch-collapse {
    margin-bottom: 10px;
  }

  .result-tabs {
    :deep(.el-tabs__content) {
      padding: 8px 0 0;
    }
  }

  .result-card-header {
    align-items: center;
    flex-wrap: nowrap;
    gap: 12px;
  }

  .result-header-main {
    flex: 1;
    flex-wrap: nowrap;
    align-items: center;
    gap: 6px 8px;
    min-width: 0;
    overflow: hidden;
  }

  .result-header-right {
    display: inline-flex;
    flex-wrap: nowrap;
    align-items: center;
    gap: 12px;
    flex-shrink: 0;
    margin-left: auto;
  }

  .result-column-info-btn {
    flex-shrink: 0;
  }

  .result-inline-tabs {
    display: flex;
    flex-wrap: nowrap;
    gap: 6px;
    margin-left: 4px;
    min-width: 0;
    overflow-x: auto;
    scrollbar-width: none;

    &::-webkit-scrollbar {
      display: none;
    }
  }

  .result-inline-tab {
    padding: 2px 10px;
    font-size: 12px;
    line-height: 20px;
    border-radius: 4px;
    background: #f4f4f5;
    color: #606266;
    cursor: pointer;
    border: 1px solid #e4e7ed;
    max-width: 220px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;

    &.active {
      background: #ecf5ff;
      color: #409eff;
      border-color: #b3d8ff;
      font-weight: 600;
    }

    &:hover {
      color: #409eff;
    }
  }

  .result-filter-trigger {
    flex-shrink: 0;
    min-width: 28px;
    padding: 0 8px;
    margin-left: 2px;

    &.is-filter-active {
      box-shadow: 0 0 0 1px #b3d8ff inset;
    }
  }

  .result-cell-wrap {
    width: 100%;
    min-height: 100%;
  }

  .grid-edit-input {
    :deep(.el-input__wrapper) {
      padding: 0 6px;
    }

    &.is-pending-cell-input :deep(.el-input__wrapper) {
      background: #fdf6ec;
      box-shadow: 0 0 0 1px #e6a23c inset;
    }
  }

  .is-pending-cell {
    margin: 0 -8px;
    padding: 0 8px;
    background: #fdf6ec;
    box-shadow: inset 3px 0 0 #e6a23c;
    color: #b88230;
    font-weight: 500;
  }

  .result-table.is-edit-mode {
    :deep(.copyable-cell) {
      cursor: default;
    }

    :deep(th.result-selection-column),
    :deep(td.result-selection-column) {
      position: sticky;
      left: 0;
      z-index: 2;
      background: var(--el-bg-color, #fff);
    }

    :deep(th.result-selection-column) {
      z-index: 3;
      background: var(--el-table-header-bg-color, #f5f7fa);
    }

    :deep(.el-table__body tr.el-table__row--striped td.result-selection-column) {
      background: var(--el-fill-color-lighter, #fafafa);
    }
  }

  .statement-result-card {
    padding: 8px 0;
  }

  .row-limit-wrap {
    display: inline-flex;
    align-items: center;
    gap: 6px;
  }

  .row-limit-input {
    width: 92px;
  }

  .card-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    flex-wrap: wrap;
  }

  .card-header-left {
    display: flex;
    align-items: center;
    gap: 8px;
    font-weight: 600;
  }

  .toolbar-meta-text {
    font-size: 12px;
    color: #606266;
    white-space: nowrap;
  }

  .toolbar-meta-row-limit {
    font-size: 12px;
    color: #606266;
  }

  .editor-toolbar-execute-btn {
    margin-left: 4px;
    flex-shrink: 0;
  }

  .sql-editor {
    height: 100%;
    border-radius: 6px;
    overflow: hidden;
    border: 1px solid #e4e7ed;

    :deep(.cm-editor) {
      height: 100%;
      font-size: var(--cm-font-size, 14px);
      font-family: 'Consolas', 'Monaco', 'Courier New', monospace;
    }

    :deep(.cm-scroller) {
      height: 100%;
      overflow: auto;
    }

    :deep(.cm-content),
    :deep(.cm-line) {
      font-size: var(--cm-font-size, 14px);
    }

    :deep(.cm-placeholder) {
      color: #909399;
      font-style: normal;
    }
  }

  :deep(.cm-tooltip.cm-tooltip-autocomplete) {
    z-index: 3000;
    border: 1px solid #c5cad3;
    border-radius: 4px;
    box-shadow: 0 6px 18px rgba(0, 0, 0, 0.14);
    background: #fff !important;
    color: #303133;
    font-size: 13px;
    min-width: 360px;
    max-height: 320px;
    overflow: auto;
    padding: 4px 0;

    > ul {
      font-family: 'Segoe UI', 'Microsoft YaHei', sans-serif;
    }

    > ul > li {
      padding: 0 !important;
      line-height: normal !important;
    }

    > ul > li[aria-selected] {
      background: #e8f4ff !important;
      color: #1d6fd3 !important;
    }

    .navicat-cm-completion-item {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 6px 12px;
      min-height: 30px;
      cursor: default;
    }

    .navicat-cm-completion-icon {
      flex-shrink: 0;
      width: 18px;
      height: 18px;
      border-radius: 3px;
      font-size: 11px;
      font-weight: 700;
      line-height: 18px;
      text-align: center;
      color: #fff;
      background: #909399;
    }

    .navicat-cm-completion-icon[data-kind='table'] {
      background: #409eff;
    }

    .navicat-cm-completion-icon[data-kind='column'] {
      background: #67c23a;
    }

    .navicat-cm-completion-icon[data-kind='keyword'] {
      background: #e6a23c;
    }

    .navicat-cm-completion-label {
      flex: 0 1 auto;
      font-weight: 600;
      color: #303133;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
      max-width: 180px;
    }

    .navicat-cm-completion-detail {
      flex: 1;
      text-align: right;
      font-size: 12px;
      color: #909399;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }

    li[aria-selected] .navicat-cm-completion-label {
      color: #1d6fd3;
    }

    li[aria-selected] .navicat-cm-completion-detail {
      color: #5a9fe8;
    }

    .cm-completionDetail,
    .cm-completionIcon {
      display: none;
    }
  }

  .result-tag {
    margin-left: 4px;
  }

  .result-empty-hint {
    font-size: 13px;
    color: #909399;
    line-height: 40px;
  }

  .result-table-panel {
    width: 100%;
  }

  .result-table-wrap {
    width: 100%;
  }

  .result-table-body {
    width: 100%;
    max-width: 100%;
    overflow-x: auto;
    overflow-y: hidden;
    -webkit-overflow-scrolling: touch;
    overscroll-behavior-x: contain;
    touch-action: pan-x pan-y;
    scrollbar-width: thin;
  }

  .result-table {
    width: max-content;
    min-width: 100%;

    :deep(.el-table__body-wrapper) {
      overflow: visible;
    }

    :deep(.el-table__header table),
    :deep(.el-table__body table) {
      table-layout: fixed;
    }

    :deep(.el-table__header th) {
      vertical-align: middle;
      padding: 2px 0;
      height: 28px;
    }

    :deep(.el-table__header .cell) {
      padding: 0 10px;
      line-height: 24px;
      overflow: visible;
    }

    :deep(.el-table__body td) {
      padding: 2px 0;
    }

    :deep(.el-table__body .cell) {
      padding: 0 8px;
      line-height: 22px;
      user-select: none;
      -webkit-user-select: none;
    }
  }

  .result-col-header {
    display: inline-block;
    width: auto;
    max-width: none;
    font-size: 12px;
    font-weight: 600;
    color: #303133;
    line-height: 22px;
    white-space: nowrap;
    overflow: visible;
    text-overflow: clip;
    vertical-align: middle;
  }

  .copyable-cell {
    display: block;
    width: 100%;
    max-width: 100%;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    line-height: 22px;
    cursor: copy;
    user-select: none;
    -webkit-user-select: none;
  }

  .dml-message {
    padding: 12px 0;
  }
}
</style>

<style lang="scss">
/* 列信息抽屉挂载到 body，需全局样式 */
.column-drawer {
  .el-drawer__body {
    padding-top: 8px;
  }

  .column-drawer-toolbar {
    display: flex;
    gap: 8px;
    margin-bottom: 10px;
  }

  .column-info-table {
    width: 100%;

    .el-table__header th,
    .el-table__body td {
      vertical-align: top;
    }

    .cell {
      white-space: normal;
      word-break: break-word;
      line-height: 1.5;
    }
  }
}

/* 历史 Popover 挂载到 body，需全局样式 */
.sql-history-popper {
  padding: 4px 0 !important;

  .sql-history-panel {
    max-height: 320px;
    overflow-y: auto;
  }

  .sql-history-item {
    padding: 8px 14px;
    font-size: 12px;
    line-height: 1.45;
    font-family: Consolas, Monaco, 'Courier New', monospace;
    cursor: pointer;
    border-bottom: 1px solid #f0f0f0;
    word-break: break-all;
    color: #303133;

    &:hover {
      background: #f0f7ff;
      color: #409eff;
    }

    &:last-child {
      border-bottom: none;
    }
  }
}

/* 结果筛选 Popover 挂载到 body，需全局样式 */
.result-filter-popover {
  padding: 10px 12px !important;

  .result-filter-panel {
    display: flex;
    flex-direction: column;
    gap: 8px;
  }

  .result-filter-panel-meta {
    display: flex;
    align-items: center;
    gap: 8px;
    min-height: 22px;
  }

  .result-filter-input {
    width: 100%;

    &.is-filter-error .el-input__wrapper {
      box-shadow: 0 0 0 1px #f56c6c inset;
    }
  }

  .result-filter-count {
    flex-shrink: 0;
    white-space: nowrap;
  }

  .result-filter-error {
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    font-size: 12px;
    color: #f56c6c;
  }

  .result-filter-tip {
    flex: 1;
    min-width: 0;
    font-size: 12px;
    color: #909399;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }

  .result-filter-sql-block {
    display: flex;
    flex-direction: column;
    gap: 8px;
    padding-top: 4px;
    border-top: 1px dashed #e4e7ed;
  }

  .result-filter-sql-preview textarea {
    font-family: Consolas, Monaco, 'Courier New', monospace;
    font-size: 12px;
    line-height: 1.5;
  }

  .result-filter-sql-actions {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
  }
}

.grid-sql-preview-dialog {
  .grid-sql-preview-text textarea {
    font-family: Consolas, Monaco, 'Courier New', monospace;
    font-size: 13px;
    line-height: 1.5;
  }
}

.table-ddl-preview-dialog {
  .table-ddl-preview-text textarea {
    font-family: Consolas, Monaco, 'Courier New', monospace;
    font-size: 13px;
    line-height: 1.5;
  }
}

.table-context-menu {
  position: fixed;
  z-index: 10050;
  min-width: 188px;
  padding: 6px 0;
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.12);
}

.table-context-menu-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 14px;
  font-size: 13px;
  color: #303133;
  cursor: pointer;
  white-space: nowrap;

  .el-icon {
    font-size: 15px;
    color: #606266;
  }

  &:hover {
    background: #f0f7ff;
    color: #409eff;

    .el-icon {
      color: #409eff;
    }
  }
}

.table-context-menu-caption {
  font-size: 12px;
  font-weight: 600;
  color: #909399;
  cursor: default;

  &:hover {
    background: transparent;
    color: #909399;
  }
}

.table-context-menu-divider {
  height: 1px;
  margin: 4px 0;
  background: #ebeef5;
}

.result-cell-context-menu {
  min-width: 220px;
}

/* 双击复制成功：SQL 编辑器区域水平垂直居中，不遮挡下方结果集 */
.sql-copy-toast-wrap {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  z-index: 20;
  pointer-events: none;
}

.sql-copy-toast {
  min-width: 240px;
  max-width: min(420px, calc(100vw - 48px));
  padding: 14px 16px 12px;
  background: linear-gradient(145deg, rgba(15, 23, 42, 0.94) 0%, rgba(30, 41, 59, 0.92) 100%);
  color: #fff;
  border-radius: 12px;
  box-shadow:
    0 10px 32px rgba(0, 0, 0, 0.28),
    0 0 0 1px rgba(255, 255, 255, 0.08) inset;
  backdrop-filter: blur(10px);
}

.sql-copy-toast-header {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.sql-copy-toast-icon {
  font-size: 22px;
  color: #95d475;
  flex-shrink: 0;
}

.sql-copy-toast-title {
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.02em;
  line-height: 1.2;
}

.sql-copy-toast-body {
  padding: 10px 12px;
  background: rgba(0, 0, 0, 0.35);
  border: 1px solid rgba(255, 255, 255, 0.1);
  border-radius: 8px;
  max-height: 96px;
  overflow: auto;
}

.sql-copy-toast-content {
  margin: 0;
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 14px;
  font-weight: 400;
  line-height: 1.55;
  color: #e2e8f0;
  white-space: pre-wrap;
  word-break: break-all;
}

.sql-copy-toast-fade-enter-active,
.sql-copy-toast-fade-leave-active {
  transition: opacity 0.2s ease;
}

.sql-copy-toast-fade-enter-active .sql-copy-toast,
.sql-copy-toast-fade-leave-active .sql-copy-toast {
  transition: transform 0.2s ease, opacity 0.2s ease;
}

.sql-copy-toast-fade-enter-from,
.sql-copy-toast-fade-leave-to {
  opacity: 0;
}

.sql-copy-toast-fade-enter-from .sql-copy-toast,
.sql-copy-toast-fade-leave-to .sql-copy-toast {
  transform: scale(0.92);
  opacity: 0;
}
</style>
