/** MySQL identifier validation. */
const IDENTIFIER_PATTERN = /^[A-Za-z_][A-Za-z0-9_]*$/

/** Escape a MySQL string literal. */
export function escapeMysqlStringLiteral(value) {
  return String(value ?? '').replace(/\\/g, '\\\\').replace(/'/g, "''")
}

export function formatColumnTypeDisplay(column) {
  if (!column) {
    return 'varchar(255)'
  }
  if (column.dataTypeDisplay) {
    return String(column.dataTypeDisplay).trim()
  }
  const rawType = String(column.dataType || 'varchar').toLowerCase()
  const length = column.dataLength
  const precision = column.dataPrecision
  const scale = column.dataScale

  if (rawType.includes('timestamp') || rawType === 'date' || rawType === 'datetime' || rawType === 'time') {
    return rawType
  }
  if (rawType.includes('text') || rawType === 'long') {
    return rawType.includes('text') ? rawType : 'text'
  }
  if (rawType.includes('blob') || rawType === 'binary' || rawType === 'varbinary') {
    return rawType
  }
  if (rawType === 'decimal' || rawType === 'numeric') {
    if (precision != null && Number(precision) > 0) {
      if (scale != null && Number(scale) > 0) {
        return `${rawType}(${precision},${scale})`
      }
      return `${rawType}(${precision})`
    }
    return rawType
  }
  if (['int', 'integer', 'bigint', 'tinyint', 'smallint', 'mediumint', 'float', 'double'].includes(rawType)) {
    return rawType
  }
  if (length != null && Number(length) > 0) {
    if (['varchar', 'char', 'binary', 'varbinary'].includes(rawType)) {
      return `${rawType}(${length})`
    }
  }
  return rawType || 'varchar(255)'
}

function normalizeNullable(nullable) {
  return String(nullable || 'Y').toUpperCase() === 'N' ? 'N' : 'Y'
}

function arraysEqual(left, right) {
  if (!left || !right || left.length !== right.length) {
    return false
  }
  return left.every((item, index) => item === right[index])
}

function assertIdentifier(name, label) {
  const value = String(name || '').trim()
  if (!IDENTIFIER_PATTERN.test(value)) {
    throw new Error(`${label}不合法：${name}`)
  }
  return value
}

function quoteIdentifier(name) {
  return `\`${String(name).replace(/`/g, '``')}\``
}

function buildColumnDefinition(column, columnName) {
  let definition = `${quoteIdentifier(columnName)} ${formatColumnTypeDisplay(column)}`
  definition += normalizeNullable(column.nullable) === 'N' ? ' NOT NULL' : ' NULL'
  if (column.columnComment != null && column.columnComment !== '') {
    definition += ` COMMENT '${escapeMysqlStringLiteral(column.columnComment)}'`
  }
  return definition
}

export function buildColumnDesignChangeSqlList({
  tableName,
  originalColumns,
  editedColumns,
  originalPrimaryKeyColumns
}) {
  if (!tableName || !editedColumns?.length) {
    return []
  }
  assertIdentifier(tableName, '表名')

  const safeTableName = quoteIdentifier(tableName.trim())
  const originalMap = new Map(
    (originalColumns || []).map(item => [item.originColumnName || item.columnName, item])
  )

  const renamePairs = []
  for (const edited of editedColumns) {
    const originName = edited.originColumnName || edited.columnName
    const original = originalMap.get(originName)
    if (!original) {
      continue
    }
    const newName = assertIdentifier(edited.columnName, '列名')
    if (original.columnName !== newName) {
      renamePairs.push({ from: original.columnName, to: newName })
    }
  }

  const sqlList = []
  for (const pair of renamePairs) {
    sqlList.push(`ALTER TABLE ${safeTableName} RENAME COLUMN ${quoteIdentifier(pair.from)} TO ${quoteIdentifier(pair.to)}`)
  }

  function resolveCurrentName(originPhysicalName) {
    let currentName = originPhysicalName
    for (const pair of renamePairs) {
      if (pair.from === currentName) {
        currentName = pair.to
      }
    }
    return currentName
  }

  for (const edited of editedColumns) {
    const originName = edited.originColumnName || edited.columnName
    const original = originalMap.get(originName)
    if (!original) {
      continue
    }
    const currentName = resolveCurrentName(original.columnName)
    const newType = formatColumnTypeDisplay(edited)
    const oldType = formatColumnTypeDisplay(original)
    const newNullable = normalizeNullable(edited.nullable)
    const oldNullable = normalizeNullable(original.nullable)
    const oldComment = original.columnComment ?? ''
    const newComment = edited.columnComment ?? ''
    if (newType.toUpperCase() !== oldType.toUpperCase() || newNullable !== oldNullable || oldComment !== newComment) {
      sqlList.push(`ALTER TABLE ${safeTableName} MODIFY COLUMN ${buildColumnDefinition(edited, currentName)}`)
    }
  }

  const newPrimaryKeyColumns = editedColumns
    .filter(item => item.primaryKey)
    .map(item => {
      const originName = item.originColumnName || item.columnName
      const original = originalMap.get(originName)
      return resolveCurrentName(original?.columnName || item.columnName)
    })

  const oldPrimaryKeyColumns = [...(originalPrimaryKeyColumns || [])]
  if (!arraysEqual(newPrimaryKeyColumns, oldPrimaryKeyColumns)) {
    if (oldPrimaryKeyColumns.length) {
      sqlList.push(`ALTER TABLE ${safeTableName} DROP PRIMARY KEY`)
    }
    if (newPrimaryKeyColumns.length) {
      newPrimaryKeyColumns.forEach(col => assertIdentifier(col, '主键列名'))
      sqlList.push(`ALTER TABLE ${safeTableName} ADD PRIMARY KEY (${newPrimaryKeyColumns.map(quoteIdentifier).join(', ')})`)
    }
  }

  return sqlList
}
