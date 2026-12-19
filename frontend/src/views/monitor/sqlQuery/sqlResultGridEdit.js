/**
 * 结果集网格编辑：解析表名、生成 UPDATE/DELETE SQL。
 */

/** 从 SELECT 语句解析单表名（简单 FROM 匹配）。 */
export function parseTableNameFromSelectSql(sql) {
  if (!sql) return ''
  const normalized = sql.replace(/\s+/g, ' ').trim()
  const match = normalized.match(/\bFROM\s+([A-Za-z0-9_]+)/i)
  return match ? match[1] : ''
}

/** 按分号拆分多条 SQL（管理端场景，不处理字符串内分号）。 */
export function splitSqlStatements(sql) {
  if (!sql) return []
  return sql
    .split(';')
    .map(part => part.trim())
    .filter(part => part.length > 0)
}

/** 从列元数据提取主键列名。 */
export function extractPrimaryKeyColumns(columnMetaList) {
  if (!columnMetaList?.length) return []
  const pk = columnMetaList
    .filter(col => col.primaryKey)
    .map(col => col.columnName)
  if (pk.length) return pk
  const idCol = columnMetaList.find(col => /^id$/i.test(col.columnName))
  return idCol ? [idCol.columnName] : []
}

/** 判断两值是否相等（用于变更检测）。 */
export function isCellValueEqual(a, b) {
  if (a == null && b == null) return true
  if (a == null || b == null) return false
  return String(a) === String(b)
}

/** 按主键列生成行唯一键（与结果表 row-key 一致）。 */
export function buildGridRowKey(pkColumns, row) {
  if (!pkColumns?.length || !row) return ''
  return pkColumns.map(col => row[col]).join('::')
}

/**
 * 从网格编辑差异构建未提交展示态（单元格新值 + 待删行主键）。
 * 用于保存后退出编辑模式，仍在列表中高亮未落库变更。
 */
export function buildPendingGridChanges({ pkColumns, originalRows, editedRows, deletedRows }) {
  const cellChanges = {}
  const deletedRowKeys = []

  for (const row of deletedRows || []) {
    const rowKey = buildGridRowKey(pkColumns, row)
    if (rowKey) {
      deletedRowKeys.push(rowKey)
    }
  }

  const originalMap = new Map()
  for (const row of originalRows || []) {
    const rowKey = buildGridRowKey(pkColumns, row)
    if (rowKey) {
      originalMap.set(rowKey, row)
    }
  }

  for (const newRow of editedRows || []) {
    const rowKey = buildGridRowKey(pkColumns, newRow)
    const original = originalMap.get(rowKey)
    if (!original) continue
    const changedCols = {}
    for (const colName of Object.keys(newRow)) {
      if (pkColumns.includes(colName)) continue
      if (!isCellValueEqual(original[colName], newRow[colName])) {
        changedCols[colName] = newRow[colName]
      }
    }
    if (Object.keys(changedCols).length) {
      cellChanges[rowKey] = changedCols
    }
  }

  return { cellChanges, deletedRowKeys }
}

/** 合并两次网格保存产生的未提交展示态。 */
export function mergePendingGridChanges(existing, incoming) {
  const base = existing || { cellChanges: {}, deletedRowKeys: [] }
  const next = incoming || { cellChanges: {}, deletedRowKeys: [] }
  const cellChanges = { ...base.cellChanges }
  for (const [rowKey, cols] of Object.entries(next.cellChanges || {})) {
    cellChanges[rowKey] = { ...(cellChanges[rowKey] || {}), ...cols }
  }
  const deletedSet = new Set([...(base.deletedRowKeys || []), ...(next.deletedRowKeys || [])])
  for (const rowKey of Object.keys(next.cellChanges || {})) {
    deletedSet.delete(rowKey)
  }
  return {
    cellChanges,
    deletedRowKeys: [...deletedSet]
  }
}

/** SQL 字面量转义。 */
export function formatSqlLiteral(value, typeName) {
  if (value == null || value === '') {
    return 'NULL'
  }
  const upperType = (typeName || '').toUpperCase()
  if (/INT|NUMBER|DECIMAL|NUMERIC|FLOAT|DOUBLE|REAL|BIT/.test(upperType)) {
    const num = Number(value)
    if (!Number.isNaN(num)) {
      return String(num)
    }
  }
  const text = String(value).replace(/'/g, "''")
  return `'${text}'`
}

/** 构建 WHERE 条件（主键定位）。 */
function buildWhereSql(pkColumns, row, columnTypeMap) {
  const parts = pkColumns.map(col => {
    const val = row[col]
    if (val == null || val === '') {
      throw new Error(`主键列 ${col} 为空，无法生成 SQL`)
    }
    const typeName = columnTypeMap?.[col]
    return `${col} = ${formatSqlLiteral(val, typeName)}`
  })
  return parts.join(' AND ')
}

/** 生成 UPDATE 语句（仅变更列）。 */
export function buildUpdateSql(tableName, pkColumns, originalRow, newRow, columns, columnTypeMap) {
  const setParts = []
  for (const col of columns || []) {
    const name = col.name || col.columnName
    if (pkColumns.includes(name)) continue
    if (!isCellValueEqual(originalRow[name], newRow[name])) {
      const typeName = col.typeName || columnTypeMap?.[name]
      setParts.push(`${name} = ${formatSqlLiteral(newRow[name], typeName)}`)
    }
  }
  if (!setParts.length) return ''
  const where = buildWhereSql(pkColumns, originalRow, columnTypeMap)
  return `UPDATE ${tableName} SET ${setParts.join(', ')} WHERE ${where}`
}

/** 生成 DELETE 语句。 */
export function buildDeleteSql(tableName, pkColumns, row, columnTypeMap) {
  const where = buildWhereSql(pkColumns, row, columnTypeMap)
  return `DELETE FROM ${tableName} WHERE ${where}`
}

/** 汇总网格变更 SQL。 */
export function buildGridChangeSqlList({
  tableName,
  pkColumns,
  columns,
  columnTypeMap,
  originalRows,
  editedRows,
  deletedRows
}) {
  const sqlList = []
  const originalMap = new Map()
  originalRows.forEach((row, index) => {
    const key = pkColumns.map(c => row[c]).join('\0')
    originalMap.set(key, { row, index })
  })

  for (const deleted of deletedRows || []) {
    sqlList.push(buildDeleteSql(tableName, pkColumns, deleted, columnTypeMap))
  }

  for (const newRow of editedRows || []) {
    const key = pkColumns.map(c => newRow[c]).join('\0')
    const original = originalMap.get(key)?.row
    if (!original) continue
    const updateSql = buildUpdateSql(tableName, pkColumns, original, newRow, columns, columnTypeMap)
    if (updateSql) sqlList.push(updateSql)
  }
  return sqlList
}
